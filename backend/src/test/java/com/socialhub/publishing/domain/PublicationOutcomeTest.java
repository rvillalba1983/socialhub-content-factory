package com.socialhub.publishing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.publishing.domain.PublicationOutcome.Result;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

class PublicationOutcomeTest {

    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

    private static Instant at(String local) { return LocalDateTime.parse(local).atZone(MADRID).toInstant(); }

    private static Publication pub(PublicationStatus status, String flag) {
        // Programada el 25 nov a las 19:00
        boolean published = status == PublicationStatus.PUBLISHED;
        return Publication.builder().id("p").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("Poema")
                .scheduledOn(LocalDate.parse("2026-11-25")).scheduledTime(LocalTime.of(19, 0)).timezone("Europe/Madrid")
                .status(status).route("Publer").flag(flag).confirmation(published ? "https://ig/p/1" : null)
                .publishedAt(published ? at("2026-11-25T19:02:00") : null).build();
    }

    private static PublishJob job(PublishJob.Status status, String route, String lastError, String url) {
        return new PublishJob("p", status, 0, route, null, List.of(), null, url, null, 1, lastError, null, null, null, List.of(),
                at("2026-11-20T10:00:00"), at("2026-11-20T10:00:00"), 0);
    }

    private static PublicationOutcome of(Publication p, PublishJob job, List<ExternalCalendarItem> ext, String now) {
        return PublicationOutcome.of(p, job, ext, at(now)).orElseThrow();
    }

    @Test
    void cancelledHasNoOutcome() {
        var cancelled = pub(PublicationStatus.DRAFT, null);
        cancelled.moveTo(PublicationStatus.CANCELLED);
        assertThat(PublicationOutcome.of(cancelled, null, List.of(), at("2026-11-25T20:00:00"))).isEmpty();
    }

    @Test
    void publishedShowsRealTimeRouteAndLink() {
        var o = of(pub(PublicationStatus.PUBLISHED, null), job(PublishJob.Status.PUBLISHED, "API oficial", null, "https://ig/p/1"),
                List.of(), "2026-11-25T20:00:00");
        assertThat(o.result()).isEqualTo(Result.PUBLISHED);
        assertThat(o.at()).isEqualTo(at("2026-11-25T19:02:00"));
        assertThat(o.atSource()).isEqualTo(PublicationOutcome.AtSource.CONFIRMATION);
        assertThat(o.route()).isEqualTo("API oficial");
        assertThat(o.url()).isEqualTo("https://ig/p/1");
    }

    @Test
    void calendarTimeWinsAndLateCalendarTimeIsDelayed() {
        var item = new ExternalCalendarItem(ExternalCalendarSource.PUBLER, Platform.INSTAGRAM,
                at("2026-11-25T19:40:00"), ExternalCalendarStatus.PUBLISHED, null, "https://x", null, "p");
        var o = of(pub(PublicationStatus.PUBLISHED, null), job(PublishJob.Status.PUBLISHED, "Publer", null, null), List.of(item),
                "2026-11-25T21:00:00");
        assertThat(o.result()).isEqualTo(Result.DELAYED);
        assertThat(o.at()).isEqualTo(at("2026-11-25T19:40:00"));
        assertThat(o.atSource()).isEqualTo(PublicationOutcome.AtSource.CALENDAR);
        assertThat(o.url()).isEqualTo("https://x");
        assertThat(o.reason()).contains("40 min");
    }

    @Test
    void publishedWithDelayFlagIsDelayed() {
        var o = of(pub(PublicationStatus.PUBLISHED, PublicationOutcome.DELAY_PREFIX + "2 h de retraso: SocialHub no estaba abierto"),
                job(PublishJob.Status.PUBLISHED, "API oficial", null, "https://ig"), List.of(), "2026-11-25T22:00:00");
        assertThat(o.result()).isEqualTo(Result.DELAYED);
        assertThat(o.needsAttention()).isTrue();
    }

    @Test
    void errorIsFailedWithReasonAndAdvice() {
        var o = of(pub(PublicationStatus.PUBLISH_ERROR, null), job(PublishJob.Status.FAILED, "Publer", "Publer rechazó el vídeo", null),
                List.of(), "2026-11-25T20:00:00");
        assertThat(o.result()).isEqualTo(Result.FAILED);
        assertThat(o.reason()).isEqualTo("Publer rechazó el vídeo");
        assertThat(o.advice()).isNotBlank();
        // Con duda, el consejo es mirar en la red
        var doubt = of(pub(PublicationStatus.PUBLISH_ERROR, PublicationOutcome.DOUBT_PREFIX + "se cortó"),
                job(PublishJob.Status.FAILED, "API oficial", null, null), List.of(), "2026-11-25T20:00:00");
        assertThat(doubt.advice()).contains("Mira en la red");
    }

    @Test
    void beforeItsTimeOrWithinTheGraceItIsPending() {
        var scheduled = pub(PublicationStatus.SCHEDULED, null);
        var j = job(PublishJob.Status.SCHEDULED, "Publer", null, null);
        assertThat(of(scheduled, j, List.of(), "2026-11-25T18:00:00").result()).isEqualTo(Result.PENDING);
        assertThat(of(scheduled, j, List.of(), "2026-11-25T19:10:00").result()).isEqualTo(Result.PENDING);
    }

    @Test
    void pastItsTimeWithAnOpenJobIsDelayedAndWhileCheckingItIsUnconfirmed() {
        var scheduled = pub(PublicationStatus.PUBLISHING, null);
        var delayed = of(scheduled, job(PublishJob.Status.SCHEDULED, "Publer", null, null), List.of(), "2026-11-25T20:00:00");
        assertThat(delayed.result()).isEqualTo(Result.DELAYED);
        var checking = of(scheduled, job(PublishJob.Status.CHECKING, "Publer", null, null), List.of(), "2026-11-25T20:00:00");
        assertThat(checking.result()).isEqualTo(Result.UNCONFIRMED);
        assertThat(checking.route()).isEqualTo("Publer");
    }

    @Test
    void pastItsTimeWithoutAnyJobIsUnconfirmed() {
        var o = of(pub(PublicationStatus.APPROVED, null), null, List.of(), "2026-11-25T20:00:00");
        assertThat(o.result()).isEqualTo(Result.UNCONFIRMED);
        assertThat(o.at()).isNull();
    }

    @Test
    void manualRouteIsShownAsManual() {
        var o = of(pub(PublicationStatus.SCHEDULED, null), job(PublishJob.Status.MANUAL, "A mano", null, null), List.of(),
                "2026-11-25T18:00:00");
        assertThat(o.route()).isEqualTo("Manual");
    }

    // ---- Fase 15 (bloque 3a): razones, consejos, vía y márgenes exactos

    private static PublishJob jobWithFile(PublishJob.Status status, String route, String lastError, String manualFile) {
        return new PublishJob("p", status, 0, route, null, List.of(), null, null, null, 1, lastError, manualFile, null, null,
                List.of(), at("2026-11-20T10:00:00"), at("2026-11-20T10:00:00"), 0);
    }

    private static ExternalCalendarItem external(ExternalCalendarSource source, ExternalCalendarStatus status, String when,
                                                 String url) {
        return new ExternalCalendarItem(source, Platform.INSTAGRAM, at(when), status, null, url, null, "p");
    }

    @Test
    void durationsAreShownAsMinutesOrHours() {
        assertThat(PublicationOutcome.human(Duration.ZERO)).isEqualTo("0 min");
        assertThat(PublicationOutcome.human(Duration.ofMinutes(59))).isEqualTo("59 min");
        assertThat(PublicationOutcome.human(Duration.ofMinutes(60))).isEqualTo("1 h");
        assertThat(PublicationOutcome.human(Duration.ofMinutes(125))).isEqualTo("2 h 5 min");
        assertThat(PublicationOutcome.human(Duration.ofMinutes(-5))).isEqualTo("0 min");
    }

    @Test
    void onlyAFailureOrADelayAsksForAttention() {
        for (Result result : Result.values()) {
            var outcome = new PublicationOutcome(result, null, null, null, null, null, null);
            assertThat(outcome.needsAttention()).as(result.name()).isEqualTo(result == Result.FAILED || result == Result.DELAYED);
        }
        assertThat(Result.PUBLISHED.label()).isEqualTo("Publicada");
        assertThat(Result.FAILED.label()).isEqualTo("Falló");
        assertThat(Result.DELAYED.label()).isEqualTo("Retrasada");
        assertThat(Result.PENDING.label()).isEqualTo("Pendiente");
        assertThat(Result.UNCONFIRMED.label()).isEqualTo("Sin confirmar");
        assertThat(Result.valueOf("FAILED")).isSameAs(Result.FAILED);
    }

    @Test
    void theRouteComesFromTheJobThenFromWhatTheCalendarReadAndNetworkReadingsDoNotCount() {
        var scheduled = pub(PublicationStatus.SCHEDULED, null);
        String now = "2026-11-25T18:00:00";
        assertThat(of(scheduled, job(PublishJob.Status.SCHEDULED, "Publora", null, null), List.of(), now).route()).isEqualTo("Publora");
        assertThat(of(scheduled, job(PublishJob.Status.SCHEDULED, "A mano", null, null), List.of(), now).route()).isEqualTo("Manual");
        assertThat(of(scheduled, null, List.of(), now).route()).isNull();
        assertThat(of(scheduled, job(PublishJob.Status.SCHEDULED, null, null, null), List.of(), now).route()).isNull();

        var viaPubler = external(ExternalCalendarSource.PUBLER, ExternalCalendarStatus.PUBLISHED, "2026-11-25T17:00:00", null);
        assertThat(of(scheduled, null, List.of(viaPubler), now).route()).isEqualTo("Publer");
        var viaNetwork = external(ExternalCalendarSource.NETWORK, ExternalCalendarStatus.PUBLISHED, "2026-11-25T17:00:00", null);
        assertThat(of(scheduled, null, List.of(viaNetwork), now).route()).isNull();
        // Un apunte que solo está programado fuera no dice por dónde salió
        var onlyScheduled = external(ExternalCalendarSource.PUBLER, ExternalCalendarStatus.SCHEDULED, "2026-11-25T19:00:00", null);
        assertThat(of(scheduled, null, List.of(onlyScheduled), now).route()).isNull();
        assertThat(of(scheduled, null, List.of(onlyScheduled), now).result()).isEqualTo(Result.PENDING);
    }

    @Test
    void theFailureReasonIsTheJobErrorThenTheFlagThenWhatOutsideSaysThenAGenericOne() {
        var failedJob = job(PublishJob.Status.FAILED, "Publer", "Publer rechazó el vídeo", null);
        assertThat(of(pub(PublicationStatus.PUBLISH_ERROR, "Aviso"), failedJob, List.of(), "2026-11-25T20:00:00").reason())
                .isEqualTo("Publer rechazó el vídeo");
        var noError = job(PublishJob.Status.FAILED, "Publer", null, null);
        assertThat(of(pub(PublicationStatus.SCHEDULED, "Aviso"), noError, List.of(), "2026-11-25T18:00:00").reason())
                .isEqualTo("Aviso");
        var failedOutside = external(ExternalCalendarSource.PUBLORA, ExternalCalendarStatus.FAILED, "2026-11-25T19:00:00", null);
        var outside = of(pub(PublicationStatus.SCHEDULED, null), null, List.of(failedOutside), "2026-11-25T18:00:00");
        assertThat(outside.result()).isEqualTo(Result.FAILED);
        assertThat(outside.reason()).isEqualTo("Publora la marca como fallida");
        assertThat(outside.at()).isNull();
        assertThat(outside.url()).isNull();
        assertThat(of(pub(PublicationStatus.PUBLISH_ERROR, null), null, List.of(), "2026-11-25T20:00:00").reason())
                .isEqualTo("Error de publicación");
        // Un trabajo caído basta, aunque la publicación aún figure como programada
        assertThat(of(pub(PublicationStatus.SCHEDULED, null), noError, List.of(), "2026-11-25T18:00:00").result())
                .isEqualTo(Result.FAILED);
    }

    @Test
    void theFailureAdviceDependsOnDoubtAndOnHavingAManualFile() {
        var plain = of(pub(PublicationStatus.PUBLISH_ERROR, null), job(PublishJob.Status.FAILED, "Publer", "x", null), List.of(),
                "2026-11-25T20:00:00");
        assertThat(plain.advice()).isEqualTo("Corrige el motivo y vuelve a programarla, o publícala tú a mano");
        var withFile = of(pub(PublicationStatus.PUBLISH_ERROR, null), jobWithFile(PublishJob.Status.FAILED, "Publer", "x", "LEEME.txt"),
                List.of(), "2026-11-25T20:00:00");
        assertThat(withFile.advice()).isEqualTo(
                "Publícala tú a mano (hay un LEEME con los pasos) o cámbiale la hora y vuelve a programarla");
        var doubt = of(pub(PublicationStatus.PUBLISH_ERROR, PublicationOutcome.DOUBT_PREFIX + "se cortó"),
                jobWithFile(PublishJob.Status.FAILED, "Publer", "x", "LEEME.txt"), List.of(), "2026-11-25T20:00:00");
        assertThat(doubt.advice()).isEqualTo("Mira en la red si ya está publicada antes de volver a programarla");
        var notDoubt = of(pub(PublicationStatus.PUBLISH_ERROR, "Otra cosa"), job(PublishJob.Status.FAILED, "Publer", "x", null),
                List.of(), "2026-11-25T20:00:00");
        assertThat(notDoubt.advice()).doesNotContain("Mira en la red");
    }

    @Test
    void thePendingWindowEndsExactlyFifteenMinutesAfterItsTime() {
        var scheduled = pub(PublicationStatus.SCHEDULED, null);
        var j = job(PublishJob.Status.SCHEDULED, "Publer", null, null);
        var pending = of(scheduled, j, List.of(), "2026-11-25T19:14:59");
        assertThat(pending.result()).isEqualTo(Result.PENDING);
        assertThat(pending.at()).isNull();
        assertThat(pending.reason()).isNull();
        assertThat(pending.advice()).isNull();
        assertThat(of(scheduled, j, List.of(), "2026-11-25T19:15:00").result()).isEqualTo(Result.DELAYED);
    }

    @Test
    void whileCheckingItSaysSoWithTheRouteWhenThereIsOne() {
        var scheduled = pub(PublicationStatus.PUBLISHING, null);
        var withRoute = of(scheduled, job(PublishJob.Status.CHECKING, "Publer", null, null), List.of(), "2026-11-25T20:00:00");
        assertThat(withRoute.reason()).isEqualTo("Pasó su hora (25/11 19:00) y aún no se ha podido confirmar en Publer");
        assertThat(withRoute.advice()).isEqualTo("SocialHub la sigue comprobando. Si quieres, mira tú en la red si ya salió");
        var noRoute = of(scheduled, job(PublishJob.Status.CHECKING, null, null, null), List.of(), "2026-11-25T20:00:00");
        assertThat(noRoute.reason()).isEqualTo("Pasó su hora (25/11 19:00) y aún no se ha podido confirmar");
    }

    @Test
    void anOpenJobPastItsTimeIsDelayedWithTheJobErrorOrAnExplanation() {
        var scheduled = pub(PublicationStatus.SCHEDULED, null);
        String late = "2026-11-25T20:00:00";
        var waiting = of(scheduled, job(PublishJob.Status.SCHEDULED, "Publer", null, null), List.of(), late);
        assertThat(waiting.result()).isEqualTo(Result.DELAYED);
        assertThat(waiting.reason()).isEqualTo("Su hora (25/11 19:00) ya pasó y todavía no ha salido");
        assertThat(waiting.advice()).isEqualTo("Cámbiale la hora (puedes moverla a la siguiente hora libre) o publícala tú a mano");

        var withError = of(scheduled, job(PublishJob.Status.SCHEDULED, "Publer", "Sin cuota", null), List.of(), late);
        assertThat(withError.reason()).isEqualTo("Sin cuota");

        var manual = of(scheduled, job(PublishJob.Status.MANUAL, "A mano", null, null), List.of(), late);
        assertThat(manual.reason()).isEqualTo("Ninguna vía pudo programarla a tiempo y su hora (25/11 19:00) ya pasó");
        assertThat(manual.advice()).isEqualTo("Publícala tú a mano con el LEEME");
        var manualFile = of(scheduled, jobWithFile(PublishJob.Status.MANUAL, "A mano", null, "LEEME.txt"), List.of(), late);
        assertThat(manualFile.advice()).isEqualTo("Publícala tú a mano con el LEEME (LEEME.txt)");
        var manualWithError = of(scheduled, jobWithFile(PublishJob.Status.MANUAL, "A mano", "Sin vías", null), List.of(), late);
        assertThat(manualWithError.reason()).isEqualTo("Sin vías");
    }

    @Test
    void withoutAnOpenJobPastItsTimeItIsUnconfirmed() {
        var scheduled = pub(PublicationStatus.SCHEDULED, null);
        String late = "2026-11-25T20:00:00";
        var closedJob = job(PublishJob.Status.CANCELLED, "Publer", null, null);
        for (var o : List.of(of(scheduled, closedJob, List.of(), late), of(scheduled, null, List.of(), late))) {
            assertThat(o.result()).isEqualTo(Result.UNCONFIRMED);
            assertThat(o.reason()).isEqualTo("No hay confirmación de que saliera a su hora (25/11 19:00)");
            assertThat(o.advice()).isEqualTo("Si ya la publicaste a mano, ponla en su estado; si no, muévela a la siguiente hora libre");
        }
    }

    @Test
    void aPublishedOneWithoutAnyTimeHasNoSource() {
        var noTime = Publication.builder().id("p").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("Poema")
                .scheduledOn(LocalDate.parse("2026-11-25")).scheduledTime(LocalTime.of(19, 0)).status(PublicationStatus.PUBLISHED)
                .confirmation("Vista").build();
        var o = of(noTime, null, List.of(), "2026-11-25T20:00:00");
        assertThat(o.result()).isEqualTo(Result.PUBLISHED);
        assertThat(o.at()).isNull();
        assertThat(o.atSource()).isNull();
        assertThat(o.url()).isNull();
        assertThat(o.route()).isNull();
        assertThat(o.reason()).isNull();
        assertThat(o.advice()).isNull();
    }

    @Test
    void theLinkIsTheJobsAndOtherwiseTheCalendarsAndTheLatestPublishedReadingWins() {
        var published = pub(PublicationStatus.PUBLISHED, null);
        var early = external(ExternalCalendarSource.PUBLER, ExternalCalendarStatus.PUBLISHED, "2026-11-25T19:01:00", "https://early");
        var latest = external(ExternalCalendarSource.PUBLER, ExternalCalendarStatus.PUBLISHED, "2026-11-25T19:05:00", "https://latest");
        assertThat(of(published, null, List.of(latest, early), "2026-11-25T20:00:00").url()).isEqualTo("https://latest");
        assertThat(of(published, null, List.of(early, latest), "2026-11-25T20:00:00").at()).isEqualTo(at("2026-11-25T19:05:00"));
        var jobWithUrl = job(PublishJob.Status.PUBLISHED, "Publer", null, "https://job");
        assertThat(of(published, jobWithUrl, List.of(latest), "2026-11-25T20:00:00").url()).isEqualTo("https://job");
        var jobWithoutUrl = job(PublishJob.Status.PUBLISHED, "Publer", null, null);
        assertThat(of(published, jobWithoutUrl, List.of(latest), "2026-11-25T20:00:00").url()).isEqualTo("https://latest");
    }

    @Test
    void aDelayOfTenMinutesOrMoreInTheCalendarIsADelayAndNineIsNot() {
        var published = pub(PublicationStatus.PUBLISHED, null);
        var nine = external(ExternalCalendarSource.PUBLER, ExternalCalendarStatus.PUBLISHED, "2026-11-25T19:09:59", null);
        assertThat(of(published, null, List.of(nine), "2026-11-25T20:00:00").result()).isEqualTo(Result.PUBLISHED);
        var ten = external(ExternalCalendarSource.PUBLER, ExternalCalendarStatus.PUBLISHED, "2026-11-25T19:10:00", null);
        var delayed = of(published, null, List.of(ten), "2026-11-25T20:00:00");
        assertThat(delayed.result()).isEqualTo(Result.DELAYED);
        assertThat(delayed.reason()).isEqualTo("Salió a las 19:10, 10 min después de su hora");
        assertThat(delayed.advice()).isEqualTo(
                "Ya está publicada: no tienes que hacer nada. Deja SocialHub abierto a la hora para que salga puntual");
        // Si la hora real es la de la confirmación de SocialHub, el retraso solo lo dice la incidencia del motor
        var lateConfirmation = Publication.builder().id("p").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel")
                .title("Poema").scheduledOn(LocalDate.parse("2026-11-25")).scheduledTime(LocalTime.of(19, 0))
                .status(PublicationStatus.PUBLISHED).confirmation("Vista").publishedAt(at("2026-11-25T21:00:00")).build();
        assertThat(of(lateConfirmation, null, List.of(), "2026-11-25T22:00:00").result()).isEqualTo(Result.PUBLISHED);
    }

    @Test
    void theEnginesDelayFlagIsShownAsTheReasonAndOtherFlagsAreIgnored() {
        String flag = PublicationOutcome.DELAY_PREFIX + "2 h de retraso";
        var delayed = of(pub(PublicationStatus.PUBLISHED, flag), null, List.of(), "2026-11-25T22:00:00");
        assertThat(delayed.result()).isEqualTo(Result.DELAYED);
        assertThat(delayed.reason()).isEqualTo(flag);
        assertThat(delayed.at()).isEqualTo(at("2026-11-25T19:02:00"));
        assertThat(delayed.atSource()).isEqualTo(PublicationOutcome.AtSource.CONFIRMATION);
        assertThat(of(pub(PublicationStatus.PUBLISHED, "Otra nota"), null, List.of(), "2026-11-25T22:00:00").result())
                .isEqualTo(Result.PUBLISHED);
    }
}
