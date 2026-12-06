package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.socialhub.platform.DomainException;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.publishing.PublishRouteId;
import com.socialhub.publishing.application.EngineHarness.Route;
import com.socialhub.publishing.application.PublishRoute.Outcome;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFile;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.publishing.domain.PublishJob.Status;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** El motor sin Spring: lo que pasa al programar (vías, retención, reintento, a mano), al quitarla y al llegar resultados. */
class PublishingEngineRoutesTest {

    private final EngineHarness h = new EngineHarness();

    // ------------------------------------------------------------------ Programar: probar las vías

    @Test
    void theFirstRouteThatSchedulesItWins() {
        Route publer = h.route(PublishRouteId.PUBLER);
        Route publora = h.route(PublishRouteId.PUBLORA);
        Publication p = h.scheduledIn(Duration.ofDays(3));

        h.engine().start(p);

        PublishJob job = h.job("p1");
        assertThat(job.getStatus()).isEqualTo(Status.SCHEDULED);
        assertThat(job.getRoute()).isEqualTo("Publer");
        assertThat(job.getExternalId()).isEqualTo("ext-PUBLER");
        assertThat(publer.calls).containsExactly("schedule");
        assertThat(publora.calls).isEmpty();
        assertThat(h.jobs.saves).isEqualTo(1);
    }

    @Test
    void routesAreTriedInTheOrderOfTheirIdWhateverTheOrderTheyWereGiven() {
        Route publora = h.route(PublishRouteId.PUBLORA);
        Route official = h.route(PublishRouteId.OFFICIAL);
        Route publer = h.route(PublishRouteId.PUBLER);
        assertThat(h.engine().routes()).extracting(PublishRoute::id)
                .containsExactly(PublishRouteId.OFFICIAL, PublishRouteId.PUBLER, PublishRouteId.PUBLORA);
        assertThat(official).isNotNull();
        assertThat(publer).isNotNull();
        assertThat(publora).isNotNull();
    }

    @Test
    void aRouteThatDoesNotApplyIsSkippedSilently() {
        Route official = h.route(PublishRouteId.OFFICIAL);
        official.applies = false;
        Route publer = h.route(PublishRouteId.PUBLER);
        h.engine().start(h.scheduledIn(Duration.ofDays(3)));
        PublishJob job = h.job("p1");
        assertThat(job.getRoute()).isEqualTo("Publer");
        assertThat(official.calls).isEmpty();
        assertThat(job.getLog()).noneMatch(line -> line.contains("API oficial"));
        assertThat(publer.calls).containsExactly("schedule");
    }

    @Test
    void anUnconfiguredRouteOrOneThatIsTooLateIsLeftBehindWithItsReason() {
        Route official = h.route(PublishRouteId.OFFICIAL);
        official.configured = false;
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.lastBefore = Duration.ofDays(5);
        Route publora = h.route(PublishRouteId.PUBLORA);

        h.engine().start(h.scheduledIn(Duration.ofDays(3)));

        PublishJob job = h.job("p1");
        assertThat(job.getRoute()).isEqualTo("Publora");
        assertThat(job.getLog()).anyMatch(l -> l.endsWith("API oficial: no configurada"))
                .anyMatch(l -> l.endsWith("Publer: ya no da tiempo"));
        assertThat(official.calls).isEmpty();
        assertThat(publer.calls).isEmpty();
        assertThat(publora.calls).containsExactly("schedule");
    }

    @Test
    void theLastMomentIsExclusive() {
        Route publer = h.route(PublishRouteId.PUBLER);
        Publication p = h.scheduledIn(Duration.ofHours(10));
        publer.lastBefore = Duration.ofHours(10);
        h.engine().start(p);
        assertThat(h.job("p1").getLog()).anyMatch(l -> l.endsWith("Publer: ya no da tiempo"));
        assertThat(publer.calls).isEmpty();
    }

    @Test
    void aRouteThatThrowsCountsAsFailedWithItsMessageOrItsName() {
        Route official = h.route(PublishRouteId.OFFICIAL);
        official.schedule = p -> { throw new IllegalStateException("boom"); };
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> { throw new IllegalArgumentException(); };
        Route publora = h.route(PublishRouteId.PUBLORA);

        Publication p = h.scheduledIn(Duration.ofDays(3));
        h.engine().start(p);

        PublishJob job = h.job("p1");
        assertThat(job.getLog()).anyMatch(l -> l.endsWith("API oficial: boom"))
                .anyMatch(l -> l.endsWith("Publer: java.lang.IllegalArgumentException"));
        assertThat(p.getFlag()).isEqualTo("API oficial: boom: se sigue por otra vía");
        assertThat(job.getRoute()).isEqualTo("Publora");
        assertThat(publora.calls).containsExactly("schedule");
    }

    @Test
    void aRouteAnswerThatDoesNotFitSchedulingIsAnUnexpectedAnswer() {
        Route official = h.route(PublishRouteId.OFFICIAL);
        official.schedule = p -> new Outcome.Published("x", null);
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.NotYet("luego");
        Route publora = h.route(PublishRouteId.PUBLORA);
        publora.schedule = p -> new Outcome.Doubt("duda");

        h.engine().start(h.scheduledIn(Duration.ofDays(3)));

        assertThat(h.job("p1").getLog()).filteredOn(l -> l.endsWith("respuesta inesperada al programar")).hasSize(3);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.RETRY_WAIT);
    }

    @Test
    void aRouteThatLeavesAnOrderToClaudeKeepsTheJobWaitingForIt() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.Pending("t-1");
        h.engine().start(h.scheduledIn(Duration.ofDays(3)));
        PublishJob job = h.job("p1");
        assertThat(job.getStatus()).isEqualTo(Status.WORKING);
        assertThat(job.getTaskId()).isEqualTo("t-1");
        assertThat(job.getLog().getLast()).endsWith("Publer: encargo a Claude t-1");
    }

    @Test
    void aRouteThatHoldsLeavesTheReasonAsAFlagOnlyIfThereIsNoOtherIncident() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.Held("Falta la cuenta");
        Publication free = h.scheduledIn(Duration.ofDays(3));
        h.engine().start(free);
        PublishJob job = h.job("p1");
        assertThat(job.getStatus()).isEqualTo(Status.HELD);
        assertThat(job.getNextTryAt()).isEqualTo(h.clock.instant().plus(PublishingEngine.HELD_RETRY));
        assertThat(free.getFlag()).isEqualTo("Retenida: Falta la cuenta");
        assertThat(publer.calls).containsExactly("schedule");

        Publication other = h.scheduledIn(Duration.ofDays(3));
        other.flag("Otra incidencia");
        h.engine().start(other);
        assertThat(other.getFlag()).isEqualTo("Otra incidencia");
    }

    @Test
    void startingAgainReplacesTheOldJobKeepingItsVersionAndClearsTheEnginesOwnFlags() {
        Route publer = h.route(PublishRouteId.PUBLER);
        Publication p = h.scheduledIn(Duration.ofDays(3));
        p.flag("Error de publicación: algo");
        h.jobs.put(new PublishJob("p1", Status.FAILED, 0, "Publer", null, List.of(), null, null, null, 3, "algo", null, null, null,
                List.of(), h.clock.instant(), h.clock.instant(), 5));

        h.engine().start(p);

        assertThat(p.getFlag()).isNull();
        assertThat(h.job("p1").getVersion()).isEqualTo(5);
        assertThat(h.job("p1").getAttempts()).isEqualTo(1);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.SCHEDULED);
        assertThat(publer.calls).containsExactly("schedule");

        Publication mine = h.scheduledIn(Duration.ofDays(3));
        mine.flag("Nota de Raúl");
        h.engine().start(mine);
        assertThat(mine.getFlag()).isEqualTo("Nota de Raúl");
    }

    @Test
    void anOfficialRouteThatPublishesAtTimeCountsTheCheckAsDoneOnlyAfterTheCutoff() {
        Route official = h.route(PublishRouteId.OFFICIAL);
        official.publishesAtTime = true;
        Publication near = h.scheduledIn(Duration.ofHours(5));
        h.engine().start(near);
        assertThat(h.job("p1").getPreflightAt()).isEqualTo(h.clock.instant());

        Publication far = h.scheduledIn(Duration.ofHours(20));
        h.engine().start(far);
        assertThat(h.job("p1").getPreflightAt()).isNull();
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.SCHEDULED);

        official.publishesAtTime = false;
        Publication notAtTime = h.scheduledIn(Duration.ofHours(5));
        h.engine().start(notAtTime);
        assertThat(h.job("p1").getPreflightAt()).isNull();
    }

    // ------------------------------------------------------------------ Si ninguna vía llega: reintento o a mano

    @Test
    void ifEveryRouteFailsItTriesAgainInAnHourWhileTheMarginAllowsIt() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.Failed("Publer caído");
        Publication p = h.scheduledIn(Duration.ofHours(5));

        h.engine().start(p);

        PublishJob job = h.job("p1");
        assertThat(job.getStatus()).isEqualTo(Status.RETRY_WAIT);
        assertThat(job.getNextTryAt()).isEqualTo(h.clock.instant().plus(PublishingEngine.RETRY));
        assertThat(job.getLastError()).isEqualTo("Publer caído");
        assertThat(p.getFlag()).isNull();
    }

    @Test
    void theRetryStopsWhereTheNextTryWouldNoLongerLeaveTheMargin() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.Failed("caído");
        // Dentro de 90 minutos con margen de 30: el reintento (a +60) llega justo al margen: ya no cabe
        Publication p = h.scheduledIn(Duration.ofMinutes(90));
        h.engine().start(p);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.MANUAL);
        // Con 91 minutos sí cabe
        EngineHarness other = new EngineHarness();
        Route r = other.route(PublishRouteId.PUBLER);
        r.schedule = x -> new Outcome.Failed("caído");
        other.engine().start(other.scheduledIn(Duration.ofMinutes(91)));
        assertThat(other.job("p1").getStatus()).isEqualTo(Status.RETRY_WAIT);
    }

    @Test
    void theMarginForTheRetryIsTheOneOfTheNetworkOfThePublication() {
        h.margin = Duration.ofHours(2);
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.Failed("caído");
        h.engine().start(h.scheduledIn(Duration.ofHours(3)));
        // Reintento a +1 h; la hora menos 2 h de margen es +1 h: no cabe
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.MANUAL);
    }

    @Test
    void withoutAFolderTheManualFallbackSaysSoAndKeepsTheFlag(@TempDir Path none) {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.Failed("caído");
        Publication p = h.scheduledIn(Duration.ofMinutes(40));

        h.engine().start(p);

        PublishJob job = h.job("p1");
        assertThat(job.getStatus()).isEqualTo(Status.MANUAL);
        assertThat(job.getRoute()).isEqualTo("A mano");
        assertThat(job.getManualFile()).isEqualTo("(sin carpeta de Drive: no se pudo escribir el LEEME)");
        assertThat(p.getFlag()).isEqualTo("Publicación manual con LEEME: (sin carpeta de Drive: no se pudo escribir el LEEME)");
        assertThat(none).isDirectory();
    }

    @Test
    void theManualFileIsWrittenInTheApprovedFolderWithEverythingNeededToPublishByHand(@TempDir Path approved,
                                                                                         @TempDir Path generated) throws Exception {
        when(h.promotions.folderMap("promo")).thenReturn(Map.of("APPROVED", approved.toString(), "GENERATED", generated.toString()));
        Route official = h.route(PublishRouteId.OFFICIAL);
        official.schedule = p -> new Outcome.Failed("sin clave");
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.Failed("caído");
        Publication p = h.scheduledIn(Duration.ofMinutes(40));
        h.files.add("p1", new PublicationFile("G:/aprobados/poema.mp4", PublicationFile.Origin.SPEC, Instant.EPOCH));

        h.engine().start(p);

        Path leeme = approved.resolve("LEEME-publicar-a-mano-p1.txt");
        assertThat(leeme).exists();
        assertThat(generated.resolve("LEEME-publicar-a-mano-p1.txt")).doesNotExist();
        String text = Files.readString(leeme);
        assertThat(text).startsWith("PUBLICAR A MANO · Poema\n\n")
                .contains("Ninguna vía pudo programarla con el margen mínimo de publicación (30 minutos). Publícala tú a su hora.")
                .contains("Red: INSTAGRAM · Reel\n")
                .contains("(hora de España)")
                .contains("Publicación en SocialHub: p1\n")
                .contains("Archivos, por orden:\n- G:/aprobados/poema.mp4\n")
                .contains("Texto:\nTexto\n\n#a\n")
                .contains("Qué falló:\n")
                .contains("API oficial: sin clave")
                .contains("Publer: caído")
                .contains("Cuando esté publicada, SocialHub lo comprobará 2 h después de la hora.");
        assertThat(h.job("p1").getManualFile()).isEqualTo(leeme.toString());
        assertThat(p.getFlag()).isEqualTo("Publicación manual con LEEME: " + leeme
                + " · API oficial: sin clave: se sigue por otra vía");
    }

    @Test
    void theManualFileGoesToTheGeneratedFolderOrTheFirstOneThereIsAndSaysWhenItCannotBeWritten(@TempDir Path generated,
                                                                                                @TempDir Path other) throws Exception {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.Failed("caído");

        when(h.promotions.folderMap("promo")).thenReturn(Map.of("GENERATED", generated.toString(), "OTHER", other.toString()));
        h.engine().start(h.scheduledIn(Duration.ofMinutes(40)));
        assertThat(generated.resolve("LEEME-publicar-a-mano-p1.txt")).exists();

        when(h.promotions.folderMap("promo")).thenReturn(Map.of("OTHER", other.toString()));
        h.engine().start(h.scheduledIn(Duration.ofMinutes(40)));
        assertThat(other.resolve("LEEME-publicar-a-mano-p1.txt")).exists();

        String missing = other.resolve("no-existe").toString();
        when(h.promotions.folderMap("promo")).thenReturn(Map.of("APPROVED", missing));
        h.engine().start(h.scheduledIn(Duration.ofMinutes(40)));
        assertThat(h.job("p1").getManualFile()).isEqualTo("(no se encuentra la carpeta " + missing + ": no se pudo escribir el LEEME)");

        when(h.promotions.folderMap("promo")).thenReturn(Map.of("APPROVED", "\0raro"));
        h.engine().start(h.scheduledIn(Duration.ofMinutes(40)));
        assertThat(h.job("p1").getManualFile()).startsWith("(no se pudo escribir el LEEME en \0raro: ");
    }

    @Test
    void aManualFileWithoutTextOrHashtagsSaysSo(@TempDir Path folder) throws Exception {
        when(h.promotions.folderMap("promo")).thenReturn(Map.of("APPROVED", folder.toString()));
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.Failed("caído");
        Publication bare = Publication.builder().id("p1").promotionId("promo").platform(com.socialhub.publishing.domain.Platform.TIKTOK)
                .type("Vídeo").title("Sin texto").scheduledOn(java.time.LocalDate.of(2026, 12, 1))
                .scheduledTime(java.time.LocalTime.of(11, 40)).status(PublicationStatus.SCHEDULED).build();
        h.publications.put(bare);

        h.engine().start(bare);

        String text = Files.readString(folder.resolve("LEEME-publicar-a-mano-p1.txt"));
        assertThat(text).contains("Texto:\n(sin texto)\n").doesNotContain("#").contains("Red: TIKTOK · Vídeo");
    }

    // ------------------------------------------------------------------ Sacarla de «Programada»

    private Publication scheduledWithJob(Status status, String route, String taskId, Route... routes) {
        Publication p = h.scheduledIn(Duration.ofDays(3));
        h.jobs.put(new PublishJob("p1", status, 0, route, taskId, List.of(), null, null, null, 1, null, null, null, null,
                List.of(), h.clock.instant(), h.clock.instant(), 0));
        return p;
    }

    @Test
    void stoppingAJobThatAlreadyEndedOrNeverExistedDoesNothing() {
        Route publer = h.route(PublishRouteId.PUBLER);
        Publication p = scheduledWithJob(Status.PUBLISHED, "Publer", null);
        h.engine().stop(p, "motivo");
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.PUBLISHED);
        assertThat(h.jobs.saves).isZero();
        assertThat(publer.calls).isEmpty();
        h.jobs.byPublication.clear();
        h.engine().stop(p, "motivo");
        assertThat(h.jobs.saves).isZero();
    }

    @Test
    void stoppingAJobStillWorkingWithdrawsThePendingOrderAndCleansUp() {
        Route publer = h.route(PublishRouteId.PUBLER);
        Route publora = h.route(PublishRouteId.PUBLORA);
        Publication p = scheduledWithJob(Status.WORKING, "Publer", "t-1");

        h.engine().stop(p, "Raúl la sacó");

        assertThat(h.job("p1").getStatus()).isEqualTo(Status.CANCELLED);
        assertThat(h.job("p1").isLate("t-1")).isTrue();
        assertThat(publer.calls).containsExactly("withdrawPending", "cleanup");
        assertThat(publora.calls).containsExactly("cleanup");
        assertThat(h.jobs.saves).isEqualTo(1);
        assertThat(h.job("p1").getLog().getLast()).endsWith("Raúl la sacó");
    }

    @Test
    void ifWithdrawingThePendingOrderFailsItIsNotedAndTheRestGoesOn() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.failOnWithdraw = new IllegalStateException("sin carpeta");
        Publication p = scheduledWithJob(Status.WORKING, "Publer", "t-1");

        h.engine().stop(p, "motivo");

        assertThat(h.job("p1").getLog()).anyMatch(l -> l.endsWith("Publer: no se pudo retirar el encargo pendiente (sin carpeta)"));
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.CANCELLED);
        assertThat(h.jobs.saves).isEqualTo(1);
    }

    @Test
    void aJobWithoutAKnownRouteJustCancels() {
        Route publer = h.route(PublishRouteId.PUBLER);
        Publication p = scheduledWithJob(Status.WORKING, null, null);
        h.engine().stop(p, "motivo");
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.CANCELLED);
        assertThat(publer.calls).containsExactly("cleanup");
    }

    @Test
    void stoppingAScheduledJobRemovesItFromTheRouteWhenItCan() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.unschedule = (p, j) -> true;
        Publication p = scheduledWithJob(Status.SCHEDULED, "Publer", null);

        h.engine().stop(p, "motivo");

        assertThat(publer.calls).containsExactly("unschedule", "cleanup");
        assertThat(h.job("p1").getLog().getLast()).endsWith("Quitada de Publer");
        assertThat(p.getFlag()).isNull();
    }

    @Test
    void ifTheRouteCannotRemoveItItAsksForTheRemovalAndFlagsItAsPending() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.requestRemoval = (p, j) -> true;
        Publication p = scheduledWithJob(Status.SCHEDULED, "Publer", null);

        h.engine().stop(p, "motivo");

        assertThat(publer.calls).containsExactly("unschedule", "requestRemoval", "cleanup");
        assertThat(p.getFlag()).isEqualTo(Publication.PENDING_REMOVAL_FLAG);
        assertThat(h.job("p1").getLog().getLast())
                .endsWith("Sigue programada en Publer: se ha pedido a Claude que la borre allí");
    }

    @Test
    void ifNobodyCanRemoveItRaulIsToldToDoItByHand() {
        Route publer = h.route(PublishRouteId.PUBLER);
        Publication p = scheduledWithJob(Status.SCHEDULED, "Publer", null);

        h.engine().stop(p, "motivo");

        assertThat(p.getFlag()).isEqualTo("Estaba programada en Publer: bórrala allí a mano");
        assertThat(h.job("p1").getLog().getLast()).endsWith("Sigue programada en Publer: hay que borrarla allí a mano");
        assertThat(publer.calls).doesNotContain("withdrawPending");
    }

    @Test
    void routeErrorsWhileRemovingAreNotedAndTheStopContinues() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.unschedule = (p, j) -> { throw new IllegalStateException("sin red"); };
        publer.requestRemoval = (p, j) -> { throw new IllegalStateException("sin Drive"); };
        Publication p = scheduledWithJob(Status.SCHEDULED, "Publer", null);

        h.engine().stop(p, "motivo");

        assertThat(h.job("p1").getLog()).anyMatch(l -> l.endsWith("Publer: no se pudo quitar (sin red)"))
                .anyMatch(l -> l.endsWith("Publer: no se pudo pedir que la quiten (sin Drive)"))
                .anyMatch(l -> l.endsWith("Sigue programada en Publer: hay que borrarla allí a mano"));
        assertThat(p.getFlag()).isEqualTo("Estaba programada en Publer: bórrala allí a mano");
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.CANCELLED);
    }

    @Test
    void aScheduledJobWhoseRouteIsGoneStillGetsTheByHandNotice() {
        Publication p = scheduledWithJob(Status.SCHEDULED, "Publer", null);
        h.engine().stop(p, "motivo");
        assertThat(p.getFlag()).isEqualTo("Estaba programada en Publer: bórrala allí a mano");
    }

    @Test
    void theHeldFlagDisappearsWhenItIsStoppedButOtherFlagsStay() {
        h.route(PublishRouteId.PUBLER);
        Publication held = scheduledWithJob(Status.HELD, "Publer", null);
        held.flag("Retenida: Falta la cuenta");
        h.engine().stop(held, "motivo");
        assertThat(held.getFlag()).isNull();

        Publication other = scheduledWithJob(Status.HELD, "Publer", null);
        other.flag("Otra incidencia");
        h.engine().stop(other, "motivo");
        assertThat(other.getFlag()).isEqualTo("Otra incidencia");
    }

    @Test
    void aRouteThatFailsToCleanUpDoesNotStopTheOthers() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.failOnCleanup = new IllegalStateException("disco lleno");
        Route publora = h.route(PublishRouteId.PUBLORA);
        Publication p = scheduledWithJob(Status.WORKING, "Publer", null);
        h.engine().stop(p, "motivo");
        assertThat(publora.calls).contains("cleanup");
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.CANCELLED);
    }

    // ------------------------------------------------------------------ Mandar ya a otra vía una retenida

    @Test
    void sendingAHeldOneElsewhereNeedsAHeldJobAnExistingRouteAndThePublication() {
        Route publer = h.route(PublishRouteId.PUBLER);
        h.route(PublishRouteId.PUBLORA);
        Publication p = scheduledWithJob(Status.HELD, "Publer", null);
        assertThat(h.engine().moveHeld("p1", PublishRouteId.OFFICIAL)).isFalse();
        assertThat(h.engine().moveHeld("nope", PublishRouteId.PUBLORA)).isFalse();
        h.jobs.put(new PublishJob("p1", Status.WORKING, 0, "Publer", null, List.of(), null, null, null, 1, null, null, null, null,
                List.of(), h.clock.instant(), h.clock.instant(), 0));
        assertThat(h.engine().moveHeld("p1", PublishRouteId.PUBLORA)).isFalse();
        assertThat(h.jobs.saves).isZero();
        assertThat(h.publications.saves).isZero();
        assertThat(publer.calls).isEmpty();
        assertThat(p).isNotNull();

        h.jobs.byPublication.clear();
        scheduledWithJob(Status.HELD, "Publer", null);
        h.publications.byId.clear();
        assertThat(h.engine().moveHeld("p1", PublishRouteId.PUBLORA)).isFalse();
    }

    @Test
    void sendingAHeldOneElsewhereSavesBothAndTellsTheScreen() {
        h.route(PublishRouteId.PUBLER);
        Route publora = h.route(PublishRouteId.PUBLORA);
        scheduledWithJob(Status.HELD, "Publer", null);

        assertThat(h.engine().moveHeld("p1", PublishRouteId.PUBLORA)).isTrue();

        assertThat(h.job("p1").getRoute()).isEqualTo("Publora");
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.SCHEDULED);
        assertThat(publora.calls).containsExactly("schedule");
        assertThat(h.publications.saves).isEqualTo(1);
        assertThat(h.jobs.saves).isEqualTo(1);
        assertThat(h.events).containsExactly(new FactoryChanged("publication", "p1"));
    }

    // ------------------------------------------------------------------ Lo que dicen las vías

    @Test
    void scheduledByARouteStoresItAndAnswersWithTheDate() {
        Publication p = scheduledWithJob(Status.WORKING, "Publer", "t-1");
        String answer = h.engine().scheduled("p1", "t-1", "ext-9", "https://x");
        assertThat(answer).startsWith("Programada en Publer para el ").endsWith(" " + hourOf(p));
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.SCHEDULED);
        assertThat(h.job("p1").getExternalId()).isEqualTo("ext-9");
        assertThat(h.jobs.saves).isEqualTo(1);
        assertThat(h.events).containsExactly(new FactoryChanged("publication", "p1"));
    }

    private static String hourOf(Publication p) {
        return String.format("%02d:%02d", p.getScheduledTime().getHour(), p.getScheduledTime().getMinute());
    }

    @Test
    void anOrderThatArrivesLateOrForAnotherTaskLeavesAWarningInsteadOfSchedulingIt() {
        Publication p = scheduledWithJob(Status.WORKING, "Publer", "t-1");
        String other = h.engine().scheduled("p1", "t-0", "ext", null);
        String expected = "Posible duplicado: se programó tarde o ya no hacía falta (t-0). Revisa Publer y bórrala allí si sobra";
        assertThat(other).isEqualTo(expected);
        assertThat(p.getFlag()).isEqualTo(expected);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.WORKING);
        assertThat(h.job("p1").getLog().getLast()).endsWith(expected);
        assertThat(h.publications.saves).isEqualTo(1);
        assertThat(h.events).containsExactly(new FactoryChanged("publication", "p1"));

        h.edit("p1", j -> j.cancel("fuera", h.clock.instant()));
        assertThat(h.engine().scheduled("p1", "t-1", "ext", null)).isEqualTo(
                "Posible duplicado: se programó tarde o ya no hacía falta (t-1). Revisa Publer y bórrala allí si sobra");
    }

    @Test
    void scheduledForAPublicationWithoutAJobIsAnError() {
        h.scheduledIn(Duration.ofDays(3));
        assertThatThrownBy(() -> h.engine().scheduled("p1", "t", null, null)).isInstanceOf(IllegalStateException.class)
                .hasMessage("No hay publicación en marcha para p1");
        assertThatThrownBy(() -> h.engine().checked("p1", "t", true, null, null, "")).isInstanceOf(IllegalStateException.class)
                .hasMessage("No hay publicación en marcha para p1");
    }

    @Test
    void lateReturnsNothingWithoutAPublicationAndOtherwiseFlagsIt() {
        assertThat(h.engine().late("p1", "t-3")).isNull();
        Publication p = h.scheduledIn(Duration.ofDays(3));
        String warning = h.engine().late("p1", "t-3");
        assertThat(warning).startsWith("Posible duplicado: ").contains("(t-3)");
        assertThat(p.getFlag()).isEqualTo(warning);
        assertThat(h.jobs.saves).isZero();
    }

    @Test
    void theRemovalResultsOnlyTouchTheFlagOfTheRemovalAndAlwaysLeaveANote() {
        Publication pending = scheduledWithJob(Status.CANCELLED, "Publer", null);
        pending.flag(Publication.PENDING_REMOVAL_FLAG);
        assertThat(h.engine().removedInPubler("p1")).isEqualTo("Borrada en Publer por Claude");
        assertThat(pending.getFlag()).isEqualTo("Cancelada en Publer");
        assertThat(h.job("p1").getLog().getLast()).endsWith("Borrada en Publer por Claude");
        assertThat(h.events).containsExactly(new FactoryChanged("publication", "p1"));

        Publication byHand = h.scheduledIn(Duration.ofDays(3));
        byHand.flag("Estaba programada en Publer: bórrala allí a mano");
        assertThat(h.engine().notFoundInPubler("p1")).isEqualTo("No aparece en Publer: revísalo a mano");
        assertThat(byHand.getFlag()).isEqualTo("No aparece en Publer; revísalo a mano");

        Publication unrelated = h.scheduledIn(Duration.ofDays(3));
        unrelated.flag("Otra incidencia");
        h.engine().removedInPubler("p1");
        assertThat(unrelated.getFlag()).isEqualTo("Otra incidencia");

        Publication none = h.scheduledIn(Duration.ofDays(3));
        h.engine().removedInPubler("p1");
        assertThat(none.getFlag()).isNull();
        assertThat(h.engine().removedInPubler("otra")).isNull();
    }

    @Test
    void aFailedRemovalKeepsTheByHandNoticeWithTheReasonCutAtThreeHundredCharacters() {
        Publication p = scheduledWithJob(Status.CANCELLED, "Publer", null);
        p.flag(Publication.PENDING_REMOVAL_FLAG);
        String answer = h.engine().removalFailed("p1", "x".repeat(301));
        assertThat(answer).isEqualTo("No se pudo borrar en Publer: " + "x".repeat(300) + "…");
        assertThat(p.getFlag()).isEqualTo("Estaba programada en Publer: bórrala allí a mano (" + "x".repeat(300) + "…)");

        Publication exact = h.scheduledIn(Duration.ofDays(3));
        exact.flag(Publication.PENDING_REMOVAL_FLAG);
        assertThat(h.engine().removalFailed("p1", "y".repeat(300))).isEqualTo("No se pudo borrar en Publer: " + "y".repeat(300));
    }

    @Test
    void ifTheNewScheduleWasWaitingForTheRemovalAndItFailsItIsNotScheduled() {
        Publication p = scheduledWithJob(Status.HELD, "Publer", null);
        String answer = h.engine().removalFailed("p1", "sin Chrome");
        assertThat(answer).isEqualTo("No se pudo borrar en Publer: sin Chrome. La nueva programación no se hace");
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.CANCELLED);
        assertThat(p.getFlag()).isEqualTo("Estaba programada en Publer: bórrala allí a mano (sin Chrome). No se ha programado "
                + "la nueva fecha: vuelve a programarla después.");
        assertThat(h.publications.saves).isEqualTo(1);
        assertThat(h.events).containsExactly(new FactoryChanged("publication", "p1"));
    }

    @Test
    void aCancelledOrderMovesTheJobOnOnlyIfItWasTheOneItWasWaitingFor() {
        Route publer = h.route(PublishRouteId.PUBLER);
        Route publora = h.route(PublishRouteId.PUBLORA);
        scheduledWithJob(Status.WORKING, "Publer", "t-1");
        assertThat(h.job("p1").getTaskId()).isEqualTo("t-1");

        h.engine().taskCancelled("p1", "t-0", "motivo");
        assertThat(h.job("p1").getTaskId()).isEqualTo("t-1");
        assertThat(publora.calls).isEmpty();

        h.engine().taskCancelled("p1", "t-1", "cancelado sin enviar");
        assertThat(h.job("p1").getRoute()).isEqualTo("Publora");
        assertThat(h.job("p1").getLog()).anyMatch(l -> l.endsWith("Publer: cancelado sin enviar"));
        assertThat(publora.calls).containsExactly("cleanup", "schedule");
        assertThat(publer.calls).contains("cleanup");

        h.edit("p1", j -> j.cancel("fuera", h.clock.instant()));
        h.engine().taskCancelled("p1", "t-1", "otra vez");
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.CANCELLED);
    }

    @Test
    void aRouteFailingWhileCheckingIsACheckErrorAndOtherwiseItMovesToTheNextRoute() {
        Route official = h.route(PublishRouteId.OFFICIAL);
        Route publer = h.route(PublishRouteId.PUBLER);
        Publication checking = h.publicationAt(Duration.ofMinutes(-30), PublicationStatus.PUBLISHING);
        h.jobs.put(new PublishJob("p1", Status.CHECKING, 1, "Publer", "t-1", List.of(), null, null, null, 1, null, null, null, null,
                List.of(), h.clock.instant(), h.clock.instant(), 0));

        h.engine().routeFailed("p1", "t-1", "Claude no pudo");

        assertThat(h.job("p1").getStatus()).isEqualTo(Status.FAILED);
        assertThat(h.job("p1").getLastError()).isEqualTo("No se pudo comprobar: Claude no pudo");
        assertThat(checking.getStatus()).isEqualTo(PublicationStatus.PUBLISH_ERROR);
        assertThat(checking.getFlag()).isEqualTo("Error de publicación: No se pudo comprobar: Claude no pudo");
        assertThat(official.calls).isEqualTo(List.of("cleanup"));
        assertThat(publer.calls).isEqualTo(List.of("cleanup"));
        assertThat(h.publications.saves).isEqualTo(1);
        assertThat(h.jobs.saves).isEqualTo(1);
    }

    @Test
    void anOldOrderFailingIsIgnoredAndAnOfficialFailureLeavesItsFlag() {
        h.route(PublishRouteId.OFFICIAL);
        Route publer = h.route(PublishRouteId.PUBLER);
        Publication p = scheduledWithJob(Status.WORKING, "API oficial", "t-1");
        h.engine().routeFailed("p1", "viejo", "x");
        assertThat(h.jobs.saves).isZero();
        assertThat(p.getFlag()).isNull();

        h.engine().routeFailed("p1", "t-1", "los enlaces no llegaron");
        assertThat(p.getFlag()).isEqualTo("API oficial: los enlaces no llegaron: se sigue por otra vía");
        assertThat(h.job("p1").getRoute()).isEqualTo("Publer");
        assertThat(publer.calls).containsExactly("cleanup", "schedule");

        h.engine().routeFailed("nada", "t", "x");
        assertThat(h.jobs.saves).isEqualTo(1);
    }

    @Test
    void theCheckAnswerConfirmsOrFailsOnlyTheCheckItWasWaitingFor() {
        Route publer = h.route(PublishRouteId.PUBLER);
        Publication p = h.publicationAt(Duration.ofMinutes(-30), PublicationStatus.PUBLISHING);
        h.jobs.put(new PublishJob("p1", Status.CHECKING, 1, "Publer", "t-1", List.of(), null, null, null, 1, null, null, null, null,
                List.of(), h.clock.instant(), h.clock.instant(), 0));

        assertThat(h.engine().checked("p1", "t-0", true, "e", "https://x", "")).isEqualTo("Comprobación que ya no hacía falta: no cambia nada");
        assertThat(h.engine().checked("p1", "t-1", true, "ig-1", "https://ig/p/1", ""))
                .isEqualTo("Publicada: https://ig/p/1");
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISHED);
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.PUBLISHED);
        assertThat(publer.calls).contains("cleanup");
        assertThat(h.engine().checked("p1", "t-1", true, "ig-1", "https://ig/p/1", ""))
                .isEqualTo("Comprobación que ya no hacía falta: no cambia nada");
    }

    @Test
    void aCheckWithoutALinkOrWithoutPublicationReportsWhatItFound() {
        h.route(PublishRouteId.PUBLER);
        Publication p = h.publicationAt(Duration.ofMinutes(-30), PublicationStatus.PUBLISHING);
        p.flag("Publicación manual con LEEME: (sin carpeta)");
        h.jobs.put(new PublishJob("p1", Status.CHECKING, 1, "Publer", "t-1", List.of(), null, null, null, 1, null, null, null, null,
                List.of(), h.clock.instant(), h.clock.instant(), 0));
        assertThat(h.engine().checked("p1", "t-1", true, "ig-1", null, "")).isEqualTo("Publicada");
        assertThat(p.getFlag()).isNull();

        Publication q = h.publicationAt(Duration.ofMinutes(-30), PublicationStatus.PUBLISHING);
        h.jobs.put(new PublishJob("p1", Status.CHECKING, 1, "Publer", "t-2", List.of(), null, null, null, 1, null, null, null, null,
                List.of(), h.clock.instant(), h.clock.instant(), 0));
        assertThat(h.engine().checked("p1", "t-2", false, null, null, " ")).isEqualTo(
                "No aparece publicada: Claude no la encuentra publicada");
        assertThat(q.getStatus()).isEqualTo(PublicationStatus.PUBLISH_ERROR);

        Publication r = h.publicationAt(Duration.ofMinutes(-30), PublicationStatus.PUBLISHING);
        h.jobs.put(new PublishJob("p1", Status.CHECKING, 1, "Publer", "t-3", List.of(), null, null, null, 1, null, null, null, null,
                List.of(), h.clock.instant(), h.clock.instant(), 0));
        assertThat(h.engine().checked("p1", "t-3", false, null, null, "Borrada")).isEqualTo("No aparece publicada: Borrada");
        assertThat(r.getFlag()).isEqualTo("Error de publicación: Borrada");
    }

    // ------------------------------------------------------------------ Consultas pequeñas

    @Test
    void ownFlagsAreTheOnesTheEngineWritesAndNothingElse() {
        for (String flag : List.of("Posible duplicado: x", "Estaba programada en Publer", Publication.PENDING_REMOVAL_FLAG,
                "Cancelada en Publer", "No aparece en Publer; revísalo a mano", "Error de publicación: x", "Retenida: x",
                "API oficial: x", "Revisar antes de reintentar: x", "Publicada con 2 h de retraso", "Publicación manual con LEEME: x")) {
            assertThat(PublishingEngine.ownFlag(flag)).as(flag).isTrue();
        }
        assertThat(PublishingEngine.ownFlag(null)).isFalse();
        assertThat(PublishingEngine.ownFlag("Nota de Raúl")).isFalse();
        assertThat(PublishingEngine.ownFlag("Falta elegir el sonido")).isFalse();
    }

    @Test
    void durationsAreWrittenInMinutesOrHours() {
        assertThat(PublishingEngine.human(Duration.ofMinutes(40))).isEqualTo("40 min");
        assertThat(PublishingEngine.human(Duration.ofMinutes(120))).isEqualTo("2 h");
        assertThat(PublishingEngine.human(Duration.ofMinutes(125))).isEqualTo("2 h 5 min");
        assertThat(PublishingEngine.human(Duration.ofMinutes(-3))).isEqualTo("0 min");
    }

    @Test
    void aPublicationScheduledInPublerCannotChangeItsDateBeforeBeingRemoved() {
        h.route(PublishRouteId.PUBLER);
        h.route(PublishRouteId.PUBLORA);
        scheduledWithJob(Status.SCHEDULED, "Publer", null);
        assertThatThrownBy(() -> h.engine().requireNotScheduledInPubler("p1")).isInstanceOf(DomainException.class)
                .hasMessageContaining("Está programada en Publer");

        h.jobs.put(new PublishJob("p1", Status.SCHEDULED, 0, "Publora", null, List.of(), null, null, null, 1, null, null, null, null,
                List.of(), h.clock.instant(), h.clock.instant(), 0));
        h.engine().requireNotScheduledInPubler("p1");
        h.jobs.put(new PublishJob("p1", Status.WORKING, 0, "Publer", null, List.of(), null, null, null, 1, null, null, null, null,
                List.of(), h.clock.instant(), h.clock.instant(), 0));
        h.engine().requireNotScheduledInPubler("p1");
        h.engine().requireNotScheduledInPubler("otra");
    }

    @Test
    void discardingPublicMediaCleansEveryRouteOnlyForAnExistingPublication() {
        Route publer = h.route(PublishRouteId.PUBLER);
        h.engine().discardPublicMedia("p1");
        assertThat(publer.calls).isEmpty();
        h.scheduledIn(Duration.ofDays(1));
        h.engine().discardPublicMedia("p1");
        assertThat(publer.calls).containsExactly("cleanup");
        assertThat(h.engine().job("p1")).isEqualTo(Optional.empty());
    }

    // ------------------------------------------------------------------ Casos que faltaban (mutantes vivos)

    @Test
    void aClosedJobIgnoresACancelledOrderThatStillCarriesItsTask() {
        Route publer = h.route(PublishRouteId.PUBLER);
        Route publora = h.route(PublishRouteId.PUBLORA);
        h.scheduledIn(Duration.ofDays(3));
        h.jobs.put(new PublishJob("p1", Status.PUBLISHED, 0, "Publer", "t-1", List.of(), null, null, null, 1, null, null, null, null,
                List.of(), h.clock.instant(), h.clock.instant(), 0));

        h.engine().taskCancelled("p1", "t-1", "cancelado tarde");

        assertThat(h.job("p1").getStatus()).isEqualTo(Status.PUBLISHED);
        assertThat(h.job("p1").getRoute()).isEqualTo("Publer");
        assertThat(publer.calls).isEmpty();
        assertThat(publora.calls).isEmpty();
    }

    @Test
    void aHeldJobWhoseTimeHasComeTriesItsRouteAgain() {
        Route publer = h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofDays(3));
        h.jobs.put(new PublishJob("p1", Status.HELD, 0, "Publer", null, List.of(), null, null, h.clock.instant().minusSeconds(60), 1,
                "Publer: sin cupo", null, null, null, List.of(), h.clock.instant(), h.clock.instant(), 0));

        assertThat(h.engine().tick()).isEqualTo(1);

        assertThat(publer.calls).containsExactly("schedule");
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.SCHEDULED);
        assertThat(h.job("p1").getNextTryAt()).isNull();
    }

    @Test
    void anOfficialPublicationThatFailsWhenItsTimeComesEndsInErrorAndSaysSo() {
        Route official = h.route(PublishRouteId.OFFICIAL);
        official.publishesAtTime = true;
        official.publish = x -> new Outcome.Failed("Meta rechazó la imagen");
        Publication publication = h.scheduledIn(Duration.ofHours(5));
        h.engine().start(publication);
        h.clock.set(publication.scheduledAt().plusSeconds(1));

        h.engine().tick();

        Publication after = h.publications.findById("p1").orElseThrow();
        assertThat(after.getStatus()).isEqualTo(PublicationStatus.PUBLISH_ERROR);
        assertThat(after.getFlag()).contains("La hora ya pasó");
    }
}
