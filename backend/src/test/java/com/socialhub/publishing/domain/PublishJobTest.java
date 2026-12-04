package com.socialhub.publishing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.publishing.domain.PublishJob.Status;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class PublishJobTest {

    /** 25 nov a las 19:00 en Madrid. */
    private static final Instant NOW = Instant.parse("2026-11-25T18:00:00Z");

    private static PublishJob job(Status status) {
        return new PublishJob("p", status, 2, "Publer", null, List.of(), null, null, null, 1, null, null, null, null,
                List.of(), NOW.minusSeconds(600), NOW.minusSeconds(300), 7);
    }

    private static PublishJob withTask(Status status, String task) {
        return new PublishJob("p", status, 2, "Publer", task, List.of(), null, null, null, 1, null, null, null, null,
                List.of(), NOW.minusSeconds(600), NOW.minusSeconds(300), 7);
    }

    // ---- Estados

    @Test
    void onlyTheStatesBeforeTheEndAreOpen() {
        for (Status status : Status.values()) {
            assertThat(status.open()).as(status.name())
                    .isEqualTo(status != Status.PUBLISHED && status != Status.FAILED && status != Status.CANCELLED);
        }
        assertThat(Status.WORKING.label()).isEqualTo("Programando");
        assertThat(Status.HELD.label()).isEqualTo("Retenida");
        assertThat(Status.RETRY_WAIT.label()).isEqualTo("Reintento pendiente");
        assertThat(Status.SCHEDULED.label()).isEqualTo("Programada");
        assertThat(Status.CHECKING.label()).isEqualTo("Comprobando");
        assertThat(Status.MANUAL.label()).isEqualTo("Publicar a mano");
        assertThat(Status.PUBLISHED.label()).isEqualTo("Publicada");
        assertThat(Status.FAILED.label()).isEqualTo("Error de publicación");
        assertThat(Status.CANCELLED.label()).isEqualTo("Cancelada");
    }

    // ---- Alta y registro

    @Test
    void aNewJobStartsWorkingOnTheFirstRouteAndKeepsTheVersion() {
        PublishJob job = PublishJob.start("p", NOW, 4);
        assertThat(job.getPublicationId()).isEqualTo("p");
        assertThat(job.getStatus()).isEqualTo(Status.WORKING);
        assertThat(job.getRouteIndex()).isZero();
        assertThat(job.getRoute()).isNull();
        assertThat(job.getTaskId()).isNull();
        assertThat(job.getAttempts()).isEqualTo(1);
        assertThat(job.getVersion()).isEqualTo(4);
        assertThat(job.getCreatedAt()).isEqualTo(NOW);
        assertThat(job.getUpdatedAt()).isEqualTo(NOW);
        assertThat(job.getLog()).containsExactly("25/11 19:00 · Programada por Raúl: empieza la publicación");
    }

    @Test
    void theLogKeepsOnlyTheLastSixtyLinesAndNotesMoveTheUpdateTime() {
        PublishJob job = PublishJob.start("p", NOW, 0);
        Instant later = NOW.plusSeconds(120);
        for (int i = 1; i <= 65; i++) job.note(later, "línea " + i);
        assertThat(job.getLog()).hasSize(60);
        assertThat(job.getLog().getFirst()).isEqualTo("25/11 19:02 · línea 6");
        assertThat(job.getLog().getLast()).isEqualTo("25/11 19:02 · línea 65");
        assertThat(job.getUpdatedAt()).isEqualTo(later);
        PublishJob touched = job;
        touched.touch(NOW.plusSeconds(500));
        assertThat(touched.getUpdatedAt()).isEqualTo(NOW.plusSeconds(500));
        assertThat(touched.getLog()).hasSize(60);
    }

    @Test
    void theLogIsACopyOfWhatWasPassedIn() {
        ArrayList<String> given = new ArrayList<>(List.of("uno"));
        ArrayList<String> late = new ArrayList<>(List.of("t1"));
        PublishJob job = new PublishJob("p", Status.WORKING, 0, null, null, late, null, null, null, 1, null, null, null, null,
                given, NOW, NOW, 0);
        given.add("dos");
        late.add("t2");
        assertThat(job.getLog()).containsExactly("uno");
        assertThat(job.isLate("t1")).isTrue();
        assertThat(job.isLate("t2")).isFalse();
    }

    // ---- Una vía tras otra

    @Test
    void tryingARouteResetsTheWaitAndTheTask() {
        PublishJob job = new PublishJob("p", Status.HELD, 0, null, "t", List.of(), null, null, NOW, 1, null, null, null, null,
                List.of(), NOW, NOW, 0);
        job.trying(1, "Publer", NOW.plusSeconds(10));
        assertThat(job.getStatus()).isEqualTo(Status.WORKING);
        assertThat(job.getRouteIndex()).isEqualTo(1);
        assertThat(job.getRoute()).isEqualTo("Publer");
        assertThat(job.getTaskId()).isNull();
        assertThat(job.getNextTryAt()).isNull();
        assertThat(job.getUpdatedAt()).isEqualTo(NOW.plusSeconds(10));
    }

    @Test
    void skippingARouteMovesOnWithoutLeavingATrace() {
        PublishJob job = withTask(Status.WORKING, "t");
        int logBefore = job.getLog().size();
        job.skipRoute();
        assertThat(job.getRouteIndex()).isEqualTo(3);
        assertThat(job.getRoute()).isNull();
        assertThat(job.getTaskId()).isNull();
        assertThat(job.getLog()).hasSize(logBefore);
    }

    @Test
    void aFailedRouteIsNotedAndTheNextOneIsTried() {
        PublishJob job = withTask(Status.WORKING, "t");
        job.routeFailed("no configurada", NOW);
        assertThat(job.getLastError()).isEqualTo("no configurada");
        assertThat(job.getRouteIndex()).isEqualTo(3);
        assertThat(job.getRoute()).isNull();
        assertThat(job.getTaskId()).isNull();
        assertThat(job.getLog()).containsExactly("25/11 19:00 · Publer: no configurada");

        PublishJob noRoute = new PublishJob("p", Status.WORKING, 0, null, null, List.of(), null, null, null, 1, null, null, null,
                null, List.of(), NOW, NOW, 0);
        noRoute.routeFailed("ya no da tiempo", NOW);
        assertThat(noRoute.getLog()).containsExactly("25/11 19:00 · Vía: ya no da tiempo");
    }

    @Test
    void abandoningATaskRemembersItAsLateAndMovesOn() {
        PublishJob job = withTask(Status.WORKING, "t-1");
        job.abandonTask("Claude no lo hizo a tiempo", NOW);
        assertThat(job.isLate("t-1")).isTrue();
        assertThat(job.getLastError()).isEqualTo("Claude no lo hizo a tiempo");
        assertThat(job.getRouteIndex()).isEqualTo(3);

        PublishJob without = job(Status.WORKING);
        without.abandonTask("sin encargo", NOW);
        assertThat(without.getLateTaskIds()).isEmpty();
        assertThat(without.getRouteIndex()).isEqualTo(3);
    }

    @Test
    void waitingForClaudeKeepsTheTask() {
        PublishJob job = job(Status.WORKING);
        job.waitingFor("t-9", NOW);
        assertThat(job.getTaskId()).isEqualTo("t-9");
        assertThat(job.getUpdatedAt()).isEqualTo(NOW);
        assertThat(job.getStatus()).isEqualTo(Status.WORKING);
    }

    // ---- Retención, reintentos y a mano

    @Test
    void holdingNotesTheReasonOnlyWhenItChanges() {
        PublishJob job = job(Status.WORKING);
        job.hold("Falta la cuenta", NOW.plusSeconds(300), NOW);
        assertThat(job.getStatus()).isEqualTo(Status.HELD);
        assertThat(job.getNextTryAt()).isEqualTo(NOW.plusSeconds(300));
        assertThat(job.getLastError()).isEqualTo("Falta la cuenta");
        assertThat(job.getLog()).containsExactly("25/11 19:00 · Publer: retenida. Falta la cuenta");

        job.hold("Falta la cuenta", NOW.plusSeconds(600), NOW.plusSeconds(300));
        assertThat(job.getLog()).hasSize(1);
        assertThat(job.getUpdatedAt()).isEqualTo(NOW.plusSeconds(300));
        assertThat(job.getNextTryAt()).isEqualTo(NOW.plusSeconds(600));

        job.hold("Plan lleno", NOW.plusSeconds(900), NOW.plusSeconds(600));
        assertThat(job.getLog()).hasSize(2);

        PublishJob noRoute = new PublishJob("p", Status.WORKING, 0, null, "t", List.of(), null, null, null, 1, null, null, null,
                null, List.of(), NOW, NOW, 0);
        noRoute.hold("Falta algo", NOW, NOW);
        assertThat(noRoute.getTaskId()).isNull();
        assertThat(noRoute.getLog()).containsExactly("25/11 19:00 · Vía: retenida. Falta algo");
    }

    @Test
    void resumingTriesTheSameRouteAgain() {
        PublishJob job = new PublishJob("p", Status.HELD, 2, "Publer", null, List.of(), null, null, NOW, 1, "motivo", null, null,
                null, List.of(), NOW, NOW, 0);
        job.resume(NOW.plusSeconds(5));
        assertThat(job.getStatus()).isEqualTo(Status.WORKING);
        assertThat(job.getNextTryAt()).isNull();
        assertThat(job.getRouteIndex()).isEqualTo(2);
        assertThat(job.getLastError()).isEqualTo("motivo");
        assertThat(job.getUpdatedAt()).isEqualTo(NOW.plusSeconds(5));
    }

    @Test
    void skippingToAnotherRouteClearsTheErrorAndLeavesATrace() {
        PublishJob job = new PublishJob("p", Status.HELD, 2, "Publer", "t", List.of(), null, null, NOW, 1, "motivo", null, null,
                null, List.of(), NOW, NOW, 0);
        job.skipTo(1, "Publora", NOW);
        assertThat(job.getStatus()).isEqualTo(Status.WORKING);
        assertThat(job.getRouteIndex()).isEqualTo(1);
        assertThat(job.getRoute()).isEqualTo("Publora");
        assertThat(job.getTaskId()).isNull();
        assertThat(job.getNextTryAt()).isNull();
        assertThat(job.getLastError()).isNull();
        assertThat(job.getLog()).containsExactly("25/11 19:00 · Pasada a Publora a petición de Raúl");
    }

    @Test
    void whenEveryRouteFailsItWaitsAndTriesAgainFromTheFirst() {
        PublishJob job = withTask(Status.WORKING, "t");
        job.retryAt(NOW.plusSeconds(3600), NOW);
        assertThat(job.getStatus()).isEqualTo(Status.RETRY_WAIT);
        assertThat(job.getRouteIndex()).isZero();
        assertThat(job.getRoute()).isNull();
        assertThat(job.getTaskId()).isNull();
        assertThat(job.getNextTryAt()).isEqualTo(NOW.plusSeconds(3600));
        assertThat(job.getLog()).containsExactly("25/11 19:00 · Ninguna vía ha funcionado: se reintenta a las 25/11 20:00");

        job.nextRound(NOW.plusSeconds(3600));
        assertThat(job.getStatus()).isEqualTo(Status.WORKING);
        assertThat(job.getAttempts()).isEqualTo(2);
        assertThat(job.getNextTryAt()).isNull();
        assertThat(job.getLog().getLast()).isEqualTo("25/11 20:00 · Reintento 2");
    }

    @Test
    void theManualFallbackKeepsTheFileAndTheManualRoute() {
        PublishJob job = new PublishJob("p", Status.RETRY_WAIT, 1, "Publer", "t", List.of(), null, null, NOW, 1, null, null, null,
                null, List.of(), NOW, NOW, 0);
        job.manual("G:/LEEME.txt", NOW);
        assertThat(job.getStatus()).isEqualTo(Status.MANUAL);
        assertThat(job.getRoute()).isEqualTo("A mano");
        assertThat(job.getTaskId()).isNull();
        assertThat(job.getNextTryAt()).isNull();
        assertThat(job.getManualFile()).isEqualTo("G:/LEEME.txt");
        assertThat(job.getLog()).containsExactly("25/11 19:00 · Sin vía a tiempo: LEEME para publicarla a mano en G:/LEEME.txt");
    }

    // ---- Programada, publicando por la API y comprobación

    @Test
    void scheduledStoresTheCleanProofAndClearsTheErrorAndTheTask() {
        PublishJob job = new PublishJob("p", Status.WORKING, 1, "Publer", "t", List.of(), null, null, null, 1, "viejo", null, null,
                null, List.of(), NOW, NOW, 0);
        job.scheduled("  ext-1 ", " https://x ", NOW);
        assertThat(job.getStatus()).isEqualTo(Status.SCHEDULED);
        assertThat(job.getTaskId()).isNull();
        assertThat(job.getExternalId()).isEqualTo("ext-1");
        assertThat(job.getUrl()).isEqualTo("https://x");
        assertThat(job.getLastError()).isNull();
        assertThat(job.getLog()).containsExactly("25/11 19:00 · Programada en Publer (ext-1)");

        PublishJob blank = job(Status.WORKING);
        blank.scheduled(" ", null, NOW);
        assertThat(blank.getExternalId()).isNull();
        assertThat(blank.getUrl()).isNull();
        assertThat(blank.getLog()).containsExactly("25/11 19:00 · Programada en Publer");
    }

    @Test
    void startingToPublishAndTheCutoffCheckLeaveTheirMarks() {
        PublishJob job = job(Status.SCHEDULED);
        job.preflightDone(NOW);
        assertThat(job.getPreflightAt()).isEqualTo(NOW);
        assertThat(job.getLog().getLast())
                .isEqualTo("25/11 19:00 · Publer: comprobado todo antes del corte (clave, cuenta, archivos y enlaces)");
        job.startPublishing(NOW.plusSeconds(60));
        assertThat(job.getPublishStartedAt()).isEqualTo(NOW.plusSeconds(60));
        assertThat(job.getLog().getLast()).isEqualTo("25/11 19:01 · Publicando por Publer: SocialHub la publica a la hora");
    }

    @Test
    void waitingForTheLinkKeepsTheMediaIdAndChecksAgainLater() {
        PublishJob job = new PublishJob("p", Status.SCHEDULED, 0, "API oficial", "t", List.of(), null, null, null, 1, "viejo", null,
                null, null, List.of(), NOW, NOW, 0);
        job.awaitingConfirmation("17890", NOW);
        assertThat(job.getStatus()).isEqualTo(Status.CHECKING);
        assertThat(job.getTaskId()).isNull();
        assertThat(job.getExternalId()).isEqualTo("17890");
        assertThat(job.getLastError()).isNull();
        assertThat(job.getLog()).containsExactly("25/11 19:00 · Meta la ha publicado (17890): falta su enlace para confirmarla");

        PublishJob empty = job(Status.SCHEDULED);
        empty.awaitingConfirmation("", NOW);
        assertThat(empty.getExternalId()).isNull();
    }

    @Test
    void checkingIsOnlyForAScheduledManualOrAlreadyCheckingJob() {
        for (Status status : List.of(Status.SCHEDULED, Status.MANUAL, Status.CHECKING)) {
            PublishJob job = job(status);
            job.checking("t-1", NOW);
            assertThat(job.getStatus()).isEqualTo(Status.CHECKING);
            assertThat(job.getTaskId()).isEqualTo("t-1");
            assertThat(job.getLog()).containsExactly("25/11 19:00 · Hora de publicación: se comprueba (Publer)");
        }
        PublishJob noRoute = new PublishJob("p", Status.SCHEDULED, 0, null, null, List.of(), null, null, null, 1, null, null, null,
                null, List.of(), NOW, NOW, 0);
        noRoute.checking(null, NOW);
        assertThat(noRoute.getLog()).containsExactly("25/11 19:00 · Hora de publicación: se comprueba");
        for (Status status : List.of(Status.WORKING, Status.HELD, Status.RETRY_WAIT, Status.PUBLISHED, Status.FAILED, Status.CANCELLED)) {
            assertThatThrownBy(() -> job(status).checking(null, NOW)).isInstanceOf(IllegalStateException.class)
                    .hasMessage("Solo se comprueba una publicación programada");
        }
    }

    @Test
    void publishedKeepsTheFirstIdentifierAndOnlyReplacesTheLinkWithAnotherOne() {
        PublishJob job = new PublishJob("p", Status.CHECKING, 0, "Publora", "t", List.of(), "grupo-1", "https://viejo", null, 1, null,
                null, null, null, List.of(), NOW, NOW, 0);
        job.published("otro", " ", NOW);
        assertThat(job.getStatus()).isEqualTo(Status.PUBLISHED);
        assertThat(job.getTaskId()).isNull();
        assertThat(job.getExternalId()).isEqualTo("grupo-1");
        assertThat(job.getUrl()).isEqualTo("https://viejo");
        assertThat(job.getLog().getLast()).isEqualTo("25/11 19:00 · Publicada: https://viejo");

        PublishJob fresh = job(Status.CHECKING);
        fresh.published(" ig-1 ", " https://ig/p/1 ", NOW);
        assertThat(fresh.getExternalId()).isEqualTo("ig-1");
        assertThat(fresh.getUrl()).isEqualTo("https://ig/p/1");

        PublishJob replaced = new PublishJob("p", Status.CHECKING, 0, "Publora", null, List.of(), null, "https://viejo", null, 1,
                null, null, null, null, List.of(), NOW, NOW, 0);
        replaced.published(null, "https://nuevo", NOW);
        assertThat(replaced.getUrl()).isEqualTo("https://nuevo");
        assertThat(replaced.getExternalId()).isNull();

        PublishJob bare = job(Status.CHECKING);
        bare.published(null, null, NOW);
        assertThat(bare.getLog()).containsExactly("25/11 19:00 · Publicada");
    }

    @Test
    void failingAndCancellingRememberThePendingTaskAsLate() {
        PublishJob failed = withTask(Status.CHECKING, "t-7");
        failed.failed("No aparece", NOW);
        assertThat(failed.getStatus()).isEqualTo(Status.FAILED);
        assertThat(failed.isLate("t-7")).isTrue();
        assertThat(failed.getTaskId()).isNull();
        assertThat(failed.getLastError()).isEqualTo("No aparece");
        assertThat(failed.getLog()).containsExactly("25/11 19:00 · Error de publicación: No aparece");
        assertThat(job(Status.CHECKING).getLateTaskIds()).isEmpty();

        PublishJob cancelled = new PublishJob("p", Status.HELD, 0, "Publer", "t-8", List.of(), null, null, NOW, 1, null, null, null,
                null, List.of(), NOW, NOW, 0);
        cancelled.cancel("Raúl la sacó", NOW);
        assertThat(cancelled.getStatus()).isEqualTo(Status.CANCELLED);
        assertThat(cancelled.isLate("t-8")).isTrue();
        assertThat(cancelled.getTaskId()).isNull();
        assertThat(cancelled.getNextTryAt()).isNull();
        assertThat(cancelled.getLog()).containsExactly("25/11 19:00 · Raúl la sacó");
    }

    @Test
    void cancellingAJobThatAlreadyEndedChangesNothing() {
        for (Status status : List.of(Status.PUBLISHED, Status.FAILED, Status.CANCELLED)) {
            PublishJob job = withTask(status, "t");
            job.cancel("tarde", NOW);
            assertThat(job.getStatus()).isEqualTo(status);
            assertThat(job.getTaskId()).isEqualTo("t");
            assertThat(job.getLog()).isEmpty();
        }
    }

    // ---- Lo que no se puede tocar cuando ya terminó

    @Test
    void aJobThatEndedRefusesEveryChange() {
        List<Consumer<PublishJob>> changes = List.of(
                j -> j.trying(0, "Publer", NOW), PublishJob::skipRoute, j -> j.startPublishing(NOW), j -> j.preflightDone(NOW),
                j -> j.awaitingConfirmation("x", NOW), j -> j.waitingFor("t", NOW), j -> j.hold("r", NOW, NOW),
                j -> j.skipTo(0, "Publer", NOW), j -> j.resume(NOW), j -> j.routeFailed("r", NOW),
                j -> j.abandonTask("r", NOW), j -> j.scheduled("e", "u", NOW), j -> j.retryAt(NOW, NOW),
                j -> j.nextRound(NOW), j -> j.manual("f", NOW));
        for (Status status : List.of(Status.PUBLISHED, Status.FAILED, Status.CANCELLED)) {
            for (int i = 0; i < changes.size(); i++) {
                int index = i;
                assertThatThrownBy(() -> changes.get(index).accept(job(status)))
                        .as(status + " cambio " + i).isInstanceOf(IllegalStateException.class)
                        .hasMessage("La publicación ya no está en marcha");
            }
        }
    }

    @Test
    void textIsSplitIntoLinesAndAnEmptyOneGivesNone() {
        assertThat(PublishJob.split("a\nb")).containsExactly("a", "b");
        assertThat(PublishJob.split("  ")).isEmpty();
        assertThat(PublishJob.split("")).isEmpty();
    }
}
