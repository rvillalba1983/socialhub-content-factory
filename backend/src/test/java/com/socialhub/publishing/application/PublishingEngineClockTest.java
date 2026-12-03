package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.publishing.PublishRouteId;
import com.socialhub.publishing.application.EngineHarness.Route;
import com.socialhub.publishing.application.PublishRoute.Outcome;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.publishing.domain.PublishJob.Status;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** El reloj del motor sin Spring: qué hace cada vuelta según la hora, la comprobación y la publicación por la API oficial. */
class PublishingEngineClockTest {

    private final EngineHarness h = new EngineHarness();

    private PublishJob put(Status status, String route, int routeIndex, String taskId, Instant nextTryAt, Instant updatedAt) {
        PublishJob job = new PublishJob("p1", status, routeIndex, route, taskId, List.of(), null, null, nextTryAt, 1, null, null,
                null, null, List.of("25/11 19:00 · Programada por Raúl: empieza la publicación"), updatedAt, updatedAt, 0);
        h.jobs.put(job);
        return job;
    }

    private PublishJob put(Status status, String route, int routeIndex, String taskId) {
        return put(status, route, routeIndex, taskId, null, h.clock.instant());
    }

    // ------------------------------------------------------------------ Vuelta general

    @Test
    void aRoundCountsOnlyWhatChangedAndIgnoresFinishedJobsAndMissingPublications() {
        h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofDays(3));
        put(Status.PUBLISHED, "Publer", 0, null);
        assertThat(h.engine().tick()).isZero();
        h.jobs.byPublication.clear();
        put(Status.SCHEDULED, "Publer", 0, null);
        h.publications.byId.clear();
        assertThat(h.engine().tick()).isZero();
        assertThat(h.jobs.saves).isZero();
    }

    @Test
    void aFailureWithOnePublicationDoesNotStopTheRest() {
        Route publer = h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofDays(3));
        put(Status.WORKING, null, 0, null);
        h.jobs.failOnSave = new IllegalStateException("base de datos caída");
        assertThat(h.engine().tick()).isZero();
        assertThat(publer.calls).containsExactly("schedule");
    }

    @Test
    void theClockMethodNeverThrowsWhateverGoesWrong() {
        h.jobs.failOnList = new IllegalStateException("sin base de datos");
        h.engine().run();
        h.jobs.failOnList = null;
        h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofDays(3));
        put(Status.WORKING, null, 0, null);
        h.engine().run();
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.SCHEDULED);
    }

    // ------------------------------------------------------------------ Probando una vía

    @Test
    void aWorkingJobWithoutATaskTriesTheRoutes() {
        Route publer = h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofDays(3));
        put(Status.WORKING, null, 0, null);

        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(h.job("p1").getStatus()).isEqualTo(Status.SCHEDULED);
        assertThat(publer.calls).containsExactly("schedule");
        assertThat(h.publications.saves).isEqualTo(1);
        assertThat(h.jobs.saves).isEqualTo(1);
        assertThat(h.events).containsExactly(new FactoryChanged("publication", "p1"));
    }

    @Test
    void aWorkingJobWaitingForClaudeIsLeftAloneUntilTheLastMomentOfItsRoute() {
        h.route(PublishRouteId.PUBLER).lastBefore = Duration.ofMinutes(30);
        h.route(PublishRouteId.PUBLORA).lastBefore = Duration.ofMinutes(5);
        h.scheduledIn(Duration.ofHours(2));
        put(Status.WORKING, "Publer", 0, "t-1");

        assertThat(h.engine().tick()).isZero();
        assertThat(h.jobs.saves).isZero();

        // Justo en el último momento (la hora menos 30 minutos) ya no se espera
        h.clock.advance(Duration.ofMinutes(90));
        assertThat(h.engine().tick()).isEqualTo(1);
        PublishJob job = h.job("p1");
        assertThat(job.isLate("t-1")).isTrue();
        assertThat(job.getLog()).anyMatch(l -> l.endsWith("Publer: Claude no lo hizo a tiempo; se sigue por otra vía"));
        assertThat(job.getRoute()).isEqualTo("Publora");
        assertThat(job.getStatus()).isEqualTo(Status.SCHEDULED);
    }

    @Test
    void aJobWaitingOnARouteThatNoLongerExistsDoesNothing() {
        h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofHours(2));
        put(Status.WORKING, "Publer", 7, "t-1");
        assertThat(h.engine().tick()).isZero();
    }

    @Test
    void whenTheOfficialRouteWaitsForPublicLinksTooLongItGivesWayToTheNextRoute() {
        Route official = h.route(PublishRouteId.OFFICIAL);
        official.lastBefore = Duration.ofMinutes(30);
        official.cutoffBefore = Duration.ofHours(8);
        Route publer = h.route(PublishRouteId.PUBLER);
        Publication p = h.scheduledIn(Duration.ofDays(3));
        h.orders.urgent = Optional.of(true);
        // Enviado hace dos días: la recogida que le tocaba pasó hace mucho
        put(Status.WORKING, "API oficial", 0, "t-1", null, h.clock.instant().minus(Duration.ofDays(2)));

        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(p.getFlag()).isEqualTo("API oficial: Claude no ha recogido el encargo de los enlaces públicos: se sigue por otra vía");
        PublishJob job = h.job("p1");
        assertThat(job.isLate("t-1")).isTrue();
        assertThat(job.getRoute()).isEqualTo("Publer");
        assertThat(official.calls).contains("cleanup");
        assertThat(publer.calls).contains("schedule");
    }

    @Test
    void anOfficialOrderThatIsNotOverdueIsWaitedFor() {
        h.route(PublishRouteId.OFFICIAL);
        h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofDays(3));
        h.orders.urgent = Optional.of(true);
        put(Status.WORKING, "API oficial", 0, "t-1");
        assertThat(h.engine().tick()).isZero();
        // Sin dato de urgencia, la calcula por su límite
        h.orders.urgent = Optional.empty();
        assertThat(h.engine().tick()).isZero();
        assertThat(h.jobs.saves).isZero();
    }

    @Test
    void theOfficialOrderPastTheLastMomentFlagsThePublicLinksThatDidNotArrive() {
        Route official = h.route(PublishRouteId.OFFICIAL);
        official.lastBefore = Duration.ofHours(3);
        h.route(PublishRouteId.PUBLER);
        Publication p = h.scheduledIn(Duration.ofHours(2));
        put(Status.WORKING, "API oficial", 0, "t-1");
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(p.getFlag()).isEqualTo("API oficial: los enlaces públicos de las imágenes no llegaron a tiempo: se sigue por otra vía");
        assertThat(official.calls).contains("cleanup");
    }

    // ------------------------------------------------------------------ Esperas

    @Test
    void aHeldJobIsTriedAgainOnlyOnceItsWaitIsOver() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.Held("Falta la cuenta");
        h.scheduledIn(Duration.ofDays(3));
        put(Status.HELD, "Publer", 0, null, null, h.clock.instant());
        assertThat(h.engine().tick()).isZero();
        h.edit("p1", j -> j.hold("Falta la cuenta", h.clock.instant().plusSeconds(60), h.clock.instant()));
        assertThat(h.engine().tick()).isZero();
        assertThat(publer.calls).isEmpty();

        h.clock.advance(Duration.ofSeconds(60));
        // Sigue retenida por lo mismo: no se guarda ni se avisa
        assertThat(h.engine().tick()).isZero();
        assertThat(publer.calls).containsExactly("schedule");
        assertThat(h.jobs.saves).isZero();
        assertThat(h.events).isEmpty();
    }

    @Test
    void aHeldJobWhoseReasonChangesIsSavedAndAnnounced() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.Held("Plan lleno");
        h.scheduledIn(Duration.ofDays(3));
        put(Status.HELD, "Publer", 0, null, h.clock.instant(), h.clock.instant());
        h.edit("p1", j -> j.hold("Falta la cuenta", h.clock.instant(), h.clock.instant()));

        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(h.job("p1").getLastError()).isEqualTo("Plan lleno");
        assertThat(h.jobs.saves).isEqualTo(1);
        assertThat(h.events).hasSize(1);
    }

    @Test
    void aHeldJobThatNowSchedulesIsSavedBecauseItChanged() {
        h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofDays(3));
        put(Status.HELD, "Publer", 0, null, h.clock.instant(), h.clock.instant());
        h.edit("p1", j -> j.hold("Falta la cuenta", h.clock.instant(), h.clock.instant()));
        h.publications.byId.get("p1").flag("Retenida: Falta la cuenta");
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.SCHEDULED);
        assertThat(h.job("p1").getNextTryAt()).isNull();
        assertThat(h.publications.byId.get("p1").getFlag()).isNull();
    }

    @Test
    void aJobWaitingToRetryStartsAgainAtItsTimeAndCountsTheAttempt() {
        Route publer = h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofDays(3));
        put(Status.RETRY_WAIT, null, 0, null, h.clock.instant().plusSeconds(60), h.clock.instant());
        assertThat(h.engine().tick()).isZero();
        assertThat(publer.calls).isEmpty();
        h.clock.advance(Duration.ofSeconds(60));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getAttempts()).isEqualTo(2);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.SCHEDULED);

        h.jobs.byPublication.clear();
        put(Status.RETRY_WAIT, null, 0, null, null, h.clock.instant());
        assertThat(h.engine().tick()).isZero();
    }

    // ------------------------------------------------------------------ La hora de publicar

    @Test
    void nothingHappensBeforeTheTimeAndAtTheTimeItMovesToPublishingOnce() {
        h.route(PublishRouteId.PUBLER);
        Publication p = h.scheduledIn(Duration.ofMinutes(10));
        put(Status.SCHEDULED, "Publer", 0, null);
        assertThat(h.engine().tick()).isZero();
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.SCHEDULED);
        h.clock.advance(Duration.ofMinutes(9));
        assertThat(h.engine().tick()).isZero();

        h.clock.advance(Duration.ofMinutes(1));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISHING);
        assertThat(h.job("p1").getLog().getLast()).endsWith("Publicando: es la hora");
        int lines = h.job("p1").getLog().size();
        h.clock.advance(Duration.ofMinutes(5));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getLog()).hasSize(lines);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.SCHEDULED);
    }

    @Test
    void fifteenMinutesAfterTheTimeTheRouteIsAskedAndWithoutAnAnswerClaudeIsAskedToCheck() {
        Route publer = h.route(PublishRouteId.PUBLER);
        Publication p = h.scheduledIn(Duration.ofMinutes(10));
        put(Status.SCHEDULED, "Publer", 0, null);
        h.clock.advance(Duration.ofMinutes(24));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.SCHEDULED);

        h.clock.advance(Duration.ofMinutes(1));
        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(publer.calls).containsExactly("check");
        PublishJob job = h.job("p1");
        assertThat(job.getStatus()).isEqualTo(Status.CHECKING);
        assertThat(job.getTaskId()).isEqualTo("task-1");
        assertThat(h.orders.submitted).containsExactly("PUBLISH_CHECK · Comprobar publicación: Poema · [p1]");
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISHING);
    }

    @Test
    void aManualOneGetsTwoHoursBeforeItIsChecked() {
        h.route(PublishRouteId.PUBLER);
        Publication p = h.scheduledIn(Duration.ofMinutes(10));
        put(Status.MANUAL, "A mano", 0, null);
        h.clock.advance(Duration.ofMinutes(10 + 119));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.MANUAL);
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISHING);
        h.clock.advance(Duration.ofMinutes(1));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.CHECKING);
        assertThat(h.orders.submitted).hasSize(1);
    }

    // ------------------------------------------------------------------ Comprobar

    private Route checkingScenario(Outcome outcome) {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.check = p -> Optional.of(outcome);
        h.publicationAt(Duration.ofMinutes(-20), PublicationStatus.PUBLISHING);
        put(Status.SCHEDULED, "Publer", 0, null);
        return publer;
    }

    @Test
    void aRouteThatSeesItPublishedConfirmsItAndCleansUp() {
        Route publer = checkingScenario(new Outcome.Published("ig-1", "https://ig/p/1"));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.publications.byId.get("p1").getStatus()).isEqualTo(PublicationStatus.PUBLISHED);
        assertThat(h.publications.byId.get("p1").getConfirmation()).isEqualTo("https://ig/p/1");
        PublishJob job = h.job("p1");
        assertThat(job.getStatus()).isEqualTo(Status.PUBLISHED);
        assertThat(job.getUrl()).isEqualTo("https://ig/p/1");
        assertThat(publer.calls).containsExactly("check", "cleanup");
        assertThat(job.getLog()).anyMatch(l -> l.endsWith("Hora de publicación: se comprueba (Publer)"));
    }

    @Test
    void aRouteThatKnowsClaudeIsOnItKeepsTheJobCheckingWithThatTask() {
        checkingScenario(new Outcome.Pending("t-5"));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.CHECKING);
        assertThat(h.job("p1").getTaskId()).isEqualTo("t-5");
        assertThat(h.orders.submitted).isEmpty();
    }

    @Test
    void aRouteThatSaysItFailedLeavesAnErrorWithItsReason() {
        checkingScenario(new Outcome.Failed("La red la rechazó"));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.FAILED);
        assertThat(h.publications.byId.get("p1").getStatus()).isEqualTo(PublicationStatus.PUBLISH_ERROR);
        assertThat(h.publications.byId.get("p1").getFlag()).isEqualTo("Error de publicación: La red la rechazó");
        assertThat(h.job("p1").getLog()).anyMatch(l -> l.endsWith("Hora de publicación: se comprueba (Publer)"));
    }

    @Test
    void aRouteThatStillSeesItScheduledPastItsTimeIsAnError() {
        checkingScenario(new Outcome.Scheduled("x", null));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getLastError()).isEqualTo("Sigue programada en Publer pasada la hora");
        assertThat(h.job("p1").getLog()).anyMatch(l -> l.endsWith("Hora de publicación: se comprueba (Publer)"));
    }

    @Test
    void whenTheAnswerIsNotYetOrAnythingElseUnexpectedTheJobWaitsAndChecksLater() {
        for (Outcome outcome : List.<Outcome>of(new Outcome.NotYet("aún no"), new Outcome.Held("x"), new Outcome.Doubt("y"))) {
            EngineHarness local = new EngineHarness();
            Route publer = local.route(PublishRouteId.PUBLER);
            publer.check = p -> Optional.of(outcome);
            local.publicationAt(Duration.ofMinutes(-20), PublicationStatus.PUBLISHING);
            local.jobs.put(new PublishJob("p1", Status.SCHEDULED, 0, "Publer", null, List.of(), null, null, null, 1, null, null, null,
                    null, List.of(), local.clock.instant(), local.clock.instant(), 0));
            assertThat(local.engine().tick()).isEqualTo(1);
            assertThat(local.job("p1").getStatus()).as(outcome.toString()).isEqualTo(Status.CHECKING);
            assertThat(local.job("p1").getTaskId()).isNull();
            assertThat(local.orders.submitted).isEmpty();

            // La siguiente vuelta no vuelve a preguntar hasta pasados 5 minutos
            local.clock.advance(Duration.ofMinutes(4));
            assertThat(local.engine().tick()).isZero();
            local.clock.advance(Duration.ofMinutes(1));
            assertThat(local.engine().tick()).isEqualTo(1);
            assertThat(publer.calls).containsExactly("check", "check");

            // Y cada comprobación vuelve a contar sus 5 minutos desde ella misma
            local.clock.advance(Duration.ofMinutes(4));
            assertThat(local.engine().tick()).as(outcome + " (tercera)").isZero();
            local.clock.advance(Duration.ofMinutes(1));
            assertThat(local.engine().tick()).isEqualTo(1);
            assertThat(publer.calls).containsExactly("check", "check", "check");
        }
    }

    @Test
    void aRouteThatBreaksWhileCheckingCountsAsNotYetWithItsMessage() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.check = p -> { throw new IllegalStateException("sin red"); };
        h.publicationAt(Duration.ofMinutes(-20), PublicationStatus.PUBLISHING);
        put(Status.SCHEDULED, "Publer", 0, null);
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.CHECKING);
        assertThat(h.orders.submitted).isEmpty();
    }

    @Test
    void aCheckWhileAClaudeTaskIsPendingWaitsForItsAnswerAndGivesUpAfterADay() {
        h.route(PublishRouteId.PUBLER);
        Publication p = h.publicationAt(Duration.ofMinutes(-20), PublicationStatus.PUBLISHING);
        put(Status.CHECKING, "Publer", 0, "t-1", null, h.clock.instant().minus(Duration.ofHours(3)));
        assertThat(h.engine().tick()).isZero();

        h.clock.advance(Duration.ofHours(24).minusMinutes(21));
        assertThat(h.engine().tick()).isZero();
        h.clock.advance(Duration.ofMinutes(1));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.FAILED);
        assertThat(h.job("p1").getLastError()).isEqualTo("No llegó la comprobación en 24 h");
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISH_ERROR);
    }

    @Test
    void theDayOfWaitingCountsFromWhenSocialHubStartedToPublishIfThatWasLater() {
        h.route(PublishRouteId.PUBLER);
        h.publicationAt(Duration.ofMinutes(-20), PublicationStatus.PUBLISHING);
        Instant late = h.clock.instant().plus(Duration.ofHours(2));
        h.jobs.put(new PublishJob("p1", Status.CHECKING, 0, "Publer", "t-1", List.of(), null, null, null, 1, null, null, late, null,
                List.of(), h.clock.instant(), h.clock.instant(), 0));
        h.clock.advance(Duration.ofHours(24).plusMinutes(10));
        assertThat(h.engine().tick()).isZero();
        h.clock.advance(Duration.ofHours(2));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.FAILED);
    }

    // ------------------------------------------------------------------ Los errores según la vía

    @Test
    void ifTheOfficialRouteAlreadyHasMetasIdentifierAFailureIsADoubtNotAnError() {
        Route official = h.route(PublishRouteId.OFFICIAL);
        official.check = p -> Optional.of(new Outcome.Failed("no aparece"));
        Publication p = h.publicationAt(Duration.ofMinutes(-20), PublicationStatus.PUBLISHING);
        h.jobs.put(new PublishJob("p1", Status.CHECKING, 0, "API oficial", null, List.of(), "17890", null, null, 1, null, null,
                h.clock.instant().minusSeconds(3600), null, List.of("inicio"), h.clock.instant().minus(Duration.ofMinutes(10)),
                h.clock.instant().minus(Duration.ofMinutes(10)), 0));

        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(p.getFlag()).isEqualTo("Revisar antes de reintentar: Meta la publicó con el identificador 17890 pero no se pudo "
                + "confirmar (no aparece). Mira en Instagram si ya está publicada antes de volver a programarla");
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISH_ERROR);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.FAILED);
    }

    // ------------------------------------------------------------------ API oficial: corte previo

    private Route official(Duration publicationIn) {
        Route official = h.route(PublishRouteId.OFFICIAL);
        official.publishesAtTime = true;
        h.route(PublishRouteId.PUBLER);
        h.scheduledIn(publicationIn);
        return official;
    }

    private PublishJob officialJob(Instant preflightAt, Instant publishStartedAt) {
        PublishJob job = new PublishJob("p1", Status.SCHEDULED, 0, "API oficial", null, List.of(), null, null, null, 1, null, null,
                publishStartedAt, preflightAt, List.of("25/11 19:00 · Programada"), h.clock.instant(), h.clock.instant(), 0);
        h.jobs.put(job);
        return job;
    }

    @Test
    void beforeTheCutoffTheOfficialRouteIsLeftAlone() {
        Route official = official(Duration.ofHours(20));
        officialJob(null, null);
        assertThat(h.engine().tick()).isZero();
        assertThat(official.calls).isEmpty();
    }

    @Test
    void atTheCutoffEverythingIsCheckedOnceAndGoodNewsIsRecorded() {
        Route official = official(Duration.ofHours(8));
        officialJob(null, null);

        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(official.calls).containsExactly("preflight");
        assertThat(h.job("p1").getPreflightAt()).isEqualTo(h.clock.instant());
        assertThat(h.events).containsExactly(new FactoryChanged("publication", "p1"));

        // Ya comprobado: no se repite
        assertThat(h.engine().tick()).isZero();
        assertThat(official.calls).containsExactly("preflight");
    }

    @Test
    void ifTheCutoffCheckFindsAProblemTheJobGivesWayToTheNextRouteWithTheReason() {
        Route official = official(Duration.ofHours(8));
        official.preflight = p -> new Outcome.Failed("Falta el enlace de la imagen");
        Publication p = h.publications.byId.get("p1");
        officialJob(null, null);

        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(p.getFlag()).isEqualTo("API oficial: Falta el enlace de la imagen: se sigue por otra vía");
        PublishJob job = h.job("p1");
        assertThat(job.getRoute()).isEqualTo("Publer");
        assertThat(job.getStatus()).isEqualTo(Status.SCHEDULED);
        assertThat(official.calls).containsExactly("preflight", "cleanup");
    }

    @Test
    void aCutoffCheckThatThrowsOrAnswersSomethingElseIsAProblemToo() {
        Route official = official(Duration.ofHours(8));
        official.preflight = p -> { throw new IllegalStateException("sin clave"); };
        Publication p = h.publications.byId.get("p1");
        officialJob(null, null);
        h.engine().tick();
        assertThat(p.getFlag()).isEqualTo("API oficial: sin clave: se sigue por otra vía");

        EngineHarness other = new EngineHarness();
        Route o = other.route(PublishRouteId.OFFICIAL);
        o.publishesAtTime = true;
        o.preflight = x -> new Outcome.NotYet("luego");
        other.route(PublishRouteId.PUBLER);
        Publication q = other.scheduledIn(Duration.ofHours(8));
        other.jobs.put(new PublishJob("p1", Status.SCHEDULED, 0, "API oficial", null, List.of(), null, null, null, 1, null, null, null,
                null, List.of(), other.clock.instant(), other.clock.instant(), 0));
        other.engine().tick();
        assertThat(q.getFlag()).isEqualTo("API oficial: comprobación no válida: se sigue por otra vía");
    }

    // ------------------------------------------------------------------ API oficial: a la hora

    @Test
    void atTheTimeSocialHubPublishesItselfAndConfirmsWithTheLink() {
        Route official = official(Duration.ofMinutes(5));
        official.publish = p -> new Outcome.Published("ig-1", "https://ig/p/1");
        officialJob(h.clock.instant(), null);
        Publication p = h.publications.byId.get("p1");
        h.clock.advance(Duration.ofMinutes(5));

        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(official.calls).containsExactly("publish", "cleanup");
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISHED);
        assertThat(p.getConfirmation()).isEqualTo("https://ig/p/1");
        assertThat(p.getFlag()).isNull();
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.PUBLISHED);
        assertThat(h.job("p1").getPublishStartedAt()).isEqualTo(h.clock.instant());
        assertThat(h.events).hasSize(2);
    }

    @Test
    void ifMetaGivesTheIdentifierButNoLinkItStaysCheckingUntilItIsConfirmed() {
        Route official = official(Duration.ofMinutes(5));
        official.publish = p -> new Outcome.Published("ig-1", null);
        officialJob(h.clock.instant(), null);
        h.clock.advance(Duration.ofMinutes(5));

        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(h.job("p1").getStatus()).isEqualTo(Status.CHECKING);
        assertThat(h.job("p1").getExternalId()).isEqualTo("ig-1");
        assertThat(h.publications.byId.get("p1").getStatus()).isEqualTo(PublicationStatus.PUBLISHING);

        EngineHarness other = new EngineHarness();
        Route o = other.route(PublishRouteId.OFFICIAL);
        o.publishesAtTime = true;
        o.publish = x -> new Outcome.Published(null, null);
        other.scheduledIn(Duration.ofMinutes(5));
        other.jobs.put(new PublishJob("p1", Status.SCHEDULED, 0, "API oficial", null, List.of(), null, null, null, 1, null, null, null,
                other.clock.instant(), List.of(), other.clock.instant(), other.clock.instant(), 0));
        other.clock.advance(Duration.ofMinutes(5));
        other.engine().tick();
        assertThat(other.job("p1").getExternalId()).isNull();
        assertThat(other.job("p1").getStatus()).isEqualTo(Status.CHECKING);
    }

    @Test
    void aWarningFromTheRouteIsAddedToTheFlagAndALateStartIsAnnounced() {
        Route official = official(Duration.ofMinutes(5));
        official.publish = p -> new Outcome.Published("ig-1", "https://ig/p/1", "El sonido hay que comprobarlo");
        officialJob(h.clock.instant(), null);
        Publication p = h.publications.byId.get("p1");
        h.clock.advance(Duration.ofMinutes(5 + 135));

        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(p.getFlag()).isEqualTo("Publicada con 2 h 15 min de retraso: SocialHub no estaba abierto a su hora"
                + " · El sonido hay que comprobarlo");
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISHED);

        EngineHarness other = new EngineHarness();
        Route o = other.route(PublishRouteId.OFFICIAL);
        o.publishesAtTime = true;
        o.publish = x -> new Outcome.Published("ig-1", "https://ig/p/1", "Aviso");
        Publication q = other.scheduledIn(Duration.ofMinutes(5));
        other.jobs.put(new PublishJob("p1", Status.SCHEDULED, 0, "API oficial", null, List.of(), null, null, null, 1, null, null, null,
                other.clock.instant(), List.of(), other.clock.instant(), other.clock.instant(), 0));
        other.clock.advance(Duration.ofMinutes(5 + 9));
        other.engine().tick();
        assertThat(q.getFlag()).isEqualTo("Aviso");
    }

    @Test
    void aDelayOfTenMinutesIsAnnouncedAndNineIsNot() {
        for (int minutes : new int[] {9, 10}) {
            EngineHarness local = new EngineHarness();
            Route o = local.route(PublishRouteId.OFFICIAL);
            o.publishesAtTime = true;
            o.publish = x -> new Outcome.Published("ig-1", "https://ig/p/1");
            Publication p = local.scheduledIn(Duration.ofMinutes(5));
            local.jobs.put(new PublishJob("p1", Status.SCHEDULED, 0, "API oficial", null, List.of(), null, null, null, 1, null, null,
                    null, local.clock.instant(), List.of(), local.clock.instant(), local.clock.instant(), 0));
            local.clock.advance(Duration.ofMinutes(5 + minutes));
            local.engine().tick();
            if (minutes < 10) assertThat(p.getFlag()).isNull();
            else assertThat(p.getFlag()).isEqualTo("Publicada con 10 min de retraso: SocialHub no estaba abierto a su hora");
        }
    }

    @Test
    void ifItFailsAtTheTimeForSureThereIsNoOtherRouteAndRaulGetsAFileToPublishByHand(@TempDir Path folder) {
        when(h.promotions.folderMap("promo")).thenReturn(Map.of("APPROVED", folder.toString()));
        Route official = official(Duration.ofMinutes(5));
        official.publish = p -> new Outcome.Failed("Meta rechazó el vídeo");
        officialJob(h.clock.instant(), null);
        Publication p = h.publications.byId.get("p1");
        h.clock.advance(Duration.ofMinutes(5));

        assertThat(h.engine().tick()).isEqualTo(1);

        Path leeme = folder.resolve("LEEME-publicar-a-mano-p1.txt");
        assertThat(leeme).exists();
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISH_ERROR);
        assertThat(p.getFlag()).isEqualTo("API oficial: Meta rechazó el vídeo. La hora ya pasó: publícala tú cuanto antes o cámbiale"
                + " la fecha (LEEME: " + leeme + ")");
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.FAILED);
        assertThat(h.job("p1").getLastError()).startsWith("Meta rechazó el vídeo. La hora ya pasó");
        assertThat(official.calls).containsExactly("publish", "cleanup");
    }

    @Test
    void ifItIsNotKnownWhetherItWasPublishedItIsNeitherRetriedNorMoved() {
        Route official = official(Duration.ofMinutes(5));
        official.publish = p -> new Outcome.Doubt("tiempo agotado");
        officialJob(h.clock.instant(), null);
        Publication p = h.publications.byId.get("p1");
        h.clock.advance(Duration.ofMinutes(5));

        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(p.getFlag()).isEqualTo("Revisar antes de reintentar: tiempo agotado. Mira en Instagram si ya está publicada "
                + "antes de volver a programarla");
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISH_ERROR);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.FAILED);
        assertThat(official.calls).containsExactly("publish", "cleanup");
    }

    @Test
    void aRouteThatBreaksWhilePublishingOrAnswersSomethingUnexpectedIsADoubt() {
        Route official = official(Duration.ofMinutes(5));
        official.publish = p -> { throw new IllegalStateException("se cortó"); };
        officialJob(h.clock.instant(), null);
        Publication p = h.publications.byId.get("p1");
        h.clock.advance(Duration.ofMinutes(5));
        h.engine().tick();
        assertThat(p.getFlag()).startsWith("Revisar antes de reintentar: error inesperado al publicar: se cortó. ");

        EngineHarness other = new EngineHarness();
        Route o = other.route(PublishRouteId.OFFICIAL);
        o.publishesAtTime = true;
        o.publish = x -> new Outcome.Scheduled("x", null);
        Publication q = other.scheduledIn(Duration.ofMinutes(5));
        other.jobs.put(new PublishJob("p1", Status.SCHEDULED, 0, "API oficial", null, List.of(), null, null, null, 1, null, null, null,
                other.clock.instant(), List.of(), other.clock.instant(), other.clock.instant(), 0));
        other.clock.advance(Duration.ofMinutes(5));
        other.engine().tick();
        assertThat(q.getFlag()).startsWith("Revisar antes de reintentar: respuesta inesperada de la API oficial. ");
    }

    @Test
    void ifSocialHubWasClosedWhilePublishingItDoesNotTryAgainBecauseItCouldDuplicate() {
        Route official = official(Duration.ofMinutes(5));
        officialJob(h.clock.instant(), h.clock.instant().minusSeconds(30));
        Publication p = h.publications.byId.get("p1");
        h.clock.advance(Duration.ofMinutes(5));

        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(official.calls).doesNotContain("publish");
        assertThat(p.getFlag()).startsWith("Revisar antes de reintentar: SocialHub se cerró o se cortó mientras la publicaba por la "
                + "API oficial: no se sabe si Instagram la publicó. ");
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.FAILED);
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISH_ERROR);
        assertThat(official.calls).containsExactly("cleanup");
        assertThat(h.events).containsExactly(new FactoryChanged("publication", "p1"));
        assertThat(h.jobs.saves).isEqualTo(1);
        assertThat(h.publications.saves).isEqualTo(1);
    }

    @Test
    void aScheduledOfficialJobWithoutItsRouteFollowsTheNormalPathAndGetsChecked() {
        h.scheduledIn(Duration.ofMinutes(5));
        officialJob(null, null);
        h.clock.advance(Duration.ofMinutes(5));
        // No hay ninguna vía registrada: la vuelta oficial no la toca y la normal la pasa a «publicando» a su hora
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.publications.byId.get("p1").getStatus()).isEqualTo(PublicationStatus.PUBLISHING);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.SCHEDULED);
        h.clock.advance(Duration.ofMinutes(15));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.CHECKING);
        assertThat(h.orders.submitted).hasSize(1);
    }

    @Test
    void aWorkingJobWhoseRouteIndexIsPastTheLastRouteGoesToWaitForARetry() {
        h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofDays(3));
        put(Status.WORKING, "Publer", 1, null);
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.RETRY_WAIT);
    }

    // ------------------------------------------------------------------ Lo que se ve desde fuera del motor

    @Test
    void theJobOfAPublicationCanBeLookedUp() {
        h.route(PublishRouteId.PUBLER);
        put(Status.WORKING, null, 0, null);
        assertThat(h.engine().job("p1")).isPresent();
        assertThat(h.engine().job("p1").get().getStatus()).isEqualTo(Status.WORKING);
        assertThat(h.engine().job("zz")).isEmpty();
    }

    @Test
    void aHeldOneCanBeSentBackToTheFirstRoute() {
        Route publer = h.route(PublishRouteId.PUBLER);
        h.route(PublishRouteId.PUBLORA);
        h.scheduledIn(Duration.ofDays(3));
        put(Status.HELD, "Publora", 1, null, h.clock.instant(), h.clock.instant());

        assertThat(h.engine().moveHeld("p1", PublishRouteId.PUBLER)).isTrue();

        assertThat(h.job("p1").getRoute()).isEqualTo("Publer");
        assertThat(publer.calls).containsExactly("schedule");
    }

    @Test
    void whenAnOrderFailsTheScreenIsToldWhetherTheJobWasWorkingOrChecking() {
        h.route(PublishRouteId.PUBLER);
        h.route(PublishRouteId.PUBLORA);
        h.scheduledIn(Duration.ofDays(3));
        put(Status.WORKING, "Publer", 0, "t-1");
        h.engine().routeFailed("p1", "t-1", "no pudo");
        assertThat(h.events).containsExactly(new FactoryChanged("publication", "p1"));
        assertThat(h.jobs.saves).isEqualTo(1);
        assertThat(h.publications.saves).isEqualTo(1);
    }

    @Test
    void ifTheCheckOrderFailsBeforeTheHourWasMarkedItStillEndsInAnError() {
        h.route(PublishRouteId.PUBLER);
        Publication p = h.scheduledIn(Duration.ofDays(3));
        put(Status.CHECKING, "Publer", 0, "t-1");

        h.engine().routeFailed("p1", "t-1", "sin respuesta");

        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISH_ERROR);
        assertThat(p.getFlag()).isEqualTo("Error de publicación: No se pudo comprobar: sin respuesta");
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.FAILED);
    }

    @Test
    void anAnswerToACheckIsSavedAndAnnounced() {
        Route publer = h.route(PublishRouteId.PUBLER);
        h.publicationAt(Duration.ofMinutes(-20), PublicationStatus.PUBLISHING);
        put(Status.CHECKING, "Publer", 0, "t-1");

        h.engine().checked("p1", "t-1", true, "ig-1", "https://ig/p/1", "");

        assertThat(h.events).containsExactly(new FactoryChanged("publication", "p1"));
        assertThat(h.jobs.saves).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.PUBLISHED);
        assertThat(publer.calls).containsExactly("cleanup");
    }

    // ------------------------------------------------------------------ Cuándo se da por no recogido el encargo de enlaces

    @Test
    void withoutAUrgencyFromTheOrderItIsWorkedOutFromTheLastMomentAndAFarDeadlineWaitsForTheNightPass() {
        h.route(PublishRouteId.OFFICIAL);
        h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofDays(3));
        h.orders.urgent = Optional.empty();
        put(Status.WORKING, "API oficial", 0, "t-1");
        // 16:30 en Madrid: la pasada de las 15:30 no hace los encargos que no son urgentes, y la completa es a las 20:30
        h.clock.advance(Duration.ofHours(5).plusMinutes(30));
        assertThat(h.engine().tick()).isZero();
        // Pasada la completa y su margen (21:00) ya se da por no recogido
        h.clock.advance(Duration.ofHours(4).plusMinutes(31));
        assertThat(h.engine().tick()).isEqualTo(1);
    }

    @Test
    void withoutAUrgencyFromTheOrderANearDeadlineCountsThePassOfThatAfternoon() {
        Route official = h.route(PublishRouteId.OFFICIAL);
        official.lastBefore = Duration.ofMinutes(30);
        h.route(PublishRouteId.PUBLER);
        Publication p = h.scheduledIn(Duration.ofHours(8).plusMinutes(30));
        h.orders.urgent = Optional.empty();
        put(Status.WORKING, "API oficial", 0, "t-1");
        // 16:30 en Madrid: el encargo es urgente (no llega a la pasada de las 20:30), así que la de las 15:30 ya lo debía recoger
        h.clock.advance(Duration.ofHours(5).plusMinutes(30));
        assertThat(h.engine().tick()).isEqualTo(1);
        assertThat(p.getFlag()).isEqualTo("API oficial: Claude no ha recogido el encargo de los enlaces públicos: se sigue por otra vía");
    }
}
