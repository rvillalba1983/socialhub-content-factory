package com.socialhub.publishing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.platform.DomainException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class PublicationTest {

    private static Publication at(PublicationStatus status) {
        return Publication.builder().id("p").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel")
                .title("Prueba").scheduledOn(LocalDate.of(2026, 11, 2)).scheduledTime(LocalTime.of(19, 0))
                .status(status)
                .confirmation(status == PublicationStatus.PUBLISHED ? "Vista de Publer" : null)
                .build();
    }

    @Test
    void followsTheEditorialFlow() {
        Publication p = at(PublicationStatus.IDEA);
        p.moveTo(PublicationStatus.PROPOSAL);
        p.moveTo(PublicationStatus.IN_PRODUCTION);
        p.moveTo(PublicationStatus.DRAFT);
        p.moveTo(PublicationStatus.IN_REVIEW);
        p.moveTo(PublicationStatus.APPROVED);
        p.moveTo(PublicationStatus.SCHEDULED);
        p.moveTo(PublicationStatus.PUBLISHING);
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISHING);
    }

    @Test
    void cannotSkipSteps() {
        assertThatThrownBy(() -> at(PublicationStatus.IDEA).moveTo(PublicationStatus.SCHEDULED))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> at(PublicationStatus.PUBLISHED).moveTo(PublicationStatus.CANCELLED))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void aPendingDeletionInPublerFreezesTheTextAndTheCancellation() {
        Publication p = at(PublicationStatus.CANCELLED);
        p.flag(Publication.PENDING_REMOVAL_FLAG);
        assertThat(p.removalPending()).isTrue();
        assertThatThrownBy(() -> p.setTexts("Texto nuevo", null)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> p.changeStatus(PublicationStatus.IDEA, Instant.now(), Duration.ofHours(6)))
                .isInstanceOf(DomainException.class);

        // Cuando Claude ya ha borrado la entrada, vuelve a poder cambiarse
        p.flag("Cancelada en Publer");
        assertThat(p.removalPending()).isFalse();
        p.setTexts("Texto nuevo", null);
        p.changeStatus(PublicationStatus.IDEA, Instant.now(), Duration.ofHours(6));
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.IDEA);
    }

    @Test
    void aPendingDeletionInPublerBlocksRescheduleUntilItIsDone() {
        Publication p = at(PublicationStatus.APPROVED);
        p.flag(Publication.PENDING_REMOVAL_FLAG);
        assertThatThrownBy(() -> p.checkReschedule(LocalDate.of(2026, 11, 3), LocalTime.of(19, 0), Instant.now(), Duration.ofHours(6)))
                .isInstanceOf(DomainException.class).hasMessageContaining("borrado pendiente");
    }

    @Test
    void neverBecomesPublishedWithoutConfirmation() {
        Publication p = at(PublicationStatus.PUBLISHING);
        assertThatThrownBy(() -> p.moveTo(PublicationStatus.PUBLISHED)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> p.confirmPublished(" ", null, Instant.now())).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> at(PublicationStatus.SCHEDULED).confirmPublished("123", null, Instant.now()))
                .isInstanceOf(DomainException.class);

        p.confirmPublished("17890", null, Instant.parse("2026-10-26T18:00:00Z"));
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISHED);
        assertThat(p.getConfirmation()).contains("17890");
    }

    @Test
    void aPublishedPublicationCannotBeLoadedWithoutConfirmation() {
        assertThatThrownBy(() -> Publication.builder().id("p").promotionId("promo").platform(Platform.TIKTOK)
                .type("Vídeo").title("x").scheduledOn(LocalDate.of(2026, 11, 2)).scheduledTime(LocalTime.NOON)
                .status(PublicationStatus.PUBLISHED).build())
                .isInstanceOf(IllegalArgumentException.class);
    }

    // 2 nov 2026, 12:00 en Madrid (UTC+1): la publicación de prueba es a las 19:00, 7 horas después
    private static final java.time.Duration SIX = java.time.Duration.ofHours(6);
    private static final java.time.Duration HALF_HOUR = java.time.Duration.ofMinutes(30);
    private static final Instant NOON = Instant.parse("2026-11-02T11:00:00Z");

    private static Publication.Details details(LocalTime time) {
        return new Publication.Details(Platform.TIKTOK, "Reel", "Nuevo", LocalDate.of(2026, 11, 2), time,
                "Europe/Madrid", "Publer", " ", "Texto", "#poesia");
    }

    @Test
    void schedulingNeedsSixHoursOfMargin() {
        Publication p = at(PublicationStatus.APPROVED);
        p.changeStatus(PublicationStatus.SCHEDULED, NOON, SIX);
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.SCHEDULED);

        Publication late = at(PublicationStatus.APPROVED);
        assertThatThrownBy(() -> late.changeStatus(PublicationStatus.SCHEDULED, NOON.plusSeconds(3600 + 1), SIX))
                .isInstanceOf(DomainException.class).hasMessageContaining("6 horas");
        // Ya programada: no se cambia nada (la vía tiene esta versión); para cambiarla se vuelve a «Aprobada»
        assertThatThrownBy(() -> p.edit(details(LocalTime.of(20, 0)), NOON)).isInstanceOf(DomainException.class)
                .hasMessageContaining("vuelve a «Aprobada»");
        assertThatThrownBy(() -> p.setTexts("Otro", null)).isInstanceOf(DomainException.class);
        p.changeStatus(PublicationStatus.APPROVED, NOON, SIX);
        p.edit(details(LocalTime.of(20, 0)), NOON);
        assertThat(p.getPlatform()).isEqualTo(Platform.TIKTOK);
        assertThat(p.getNote()).isNull();
    }

    @Test
    void theMarginIsTheOneGivenNotAFixedSixHours() {
        // La publicación es a las 18:00 UTC: con 30 minutos de margen vale ahora = 16:00 UTC y no vale 17:40 UTC
        Publication p = at(PublicationStatus.APPROVED);
        p.changeStatus(PublicationStatus.SCHEDULED, NOON.plusSeconds(3600 * 5), HALF_HOUR);
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.SCHEDULED);
        Publication tooLate = at(PublicationStatus.APPROVED);
        assertThatThrownBy(() -> tooLate.changeStatus(PublicationStatus.SCHEDULED, NOON.plusSeconds(3600 * 6 + 40 * 60), HALF_HOUR))
                .isInstanceOf(DomainException.class).hasMessageContaining("30 minutos");
    }

    @Test
    void publishingStatesAreNeverSetByHand() {
        assertThatThrownBy(() -> at(PublicationStatus.SCHEDULED).changeStatus(PublicationStatus.PUBLISHING, NOON, SIX))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> at(PublicationStatus.PUBLISHING).changeStatus(PublicationStatus.PUBLISHED, NOON, SIX))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> at(PublicationStatus.PUBLISHED).edit(details(LocalTime.NOON), NOON))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void newPublicationsStartBeforeReview() {
        assertThat(Publication.create("x", "promo", details(LocalTime.NOON), PublicationStatus.DRAFT, false).getStatus())
                .isEqualTo(PublicationStatus.DRAFT);
        assertThatThrownBy(() -> Publication.create("x", "promo", details(LocalTime.NOON), PublicationStatus.SCHEDULED, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Publication.Details(Platform.TIKTOK, "Reel", "T", LocalDate.of(2026, 11, 2),
                LocalTime.NOON, "Marte/Olympus", "Publer", null, null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theHistoryNamesWhoChangedEachStatus() {
        Publication p = at(PublicationStatus.APPROVED);
        p.changeStatus(PublicationStatus.SCHEDULED, Instant.parse("2026-10-01T00:00:00Z"), HALF_HOUR);
        p.moveTo(PublicationStatus.PUBLISHING);
        List<Publication.StatusChange> changes = p.drainPendingChanges();
        assertThat(changes).extracting(Publication.StatusChange::actor)
                .containsExactly(Publication.ACTOR_RAUL, Publication.ACTOR_SOCIALHUB);
        assertThat(changes.get(0).from()).isEqualTo(PublicationStatus.APPROVED);
        assertThat(changes.get(0).to()).isEqualTo(PublicationStatus.SCHEDULED);
        assertThat(p.drainPendingChanges()).isEmpty();
    }

    @Test
    void aCancelledPublicationTheNetworkAlreadyPublishedBecomesPublished() {
        Publication p = at(PublicationStatus.CANCELLED);
        p.publishedDespiteCancel("17890", "https://www.tiktok.com/@elde_lito/video/1", Instant.parse("2026-11-24T18:06:00Z"));
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISHED);
        assertThat(p.getConfirmation()).contains("https://www.tiktok.com/@elde_lito/video/1");
        List<Publication.StatusChange> changes = p.drainPendingChanges();
        assertThat(changes).hasSize(1);
        assertThat(changes.get(0).from()).isEqualTo(PublicationStatus.CANCELLED);
        assertThat(changes.get(0).to()).isEqualTo(PublicationStatus.PUBLISHED);
        assertThat(changes.get(0).actor()).isEqualTo(Publication.ACTOR_CLAUDE);
    }

    @Test
    void onlyACancelledOneBecomesPublishedThisWayAndOnlyWithProofFromTheNetwork() {
        assertThatThrownBy(() -> at(PublicationStatus.SCHEDULED).publishedDespiteCancel("17890", null, Instant.now()))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> at(PublicationStatus.CANCELLED).publishedDespiteCancel(" ", null, Instant.now()))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void reschedulingAScheduledPublicationNeedsTheMarginAndKeepsItScheduled() {
        Publication p = at(PublicationStatus.SCHEDULED);
        Instant now = Instant.parse("2026-10-01T07:50:00Z");
        // 10:00 en Madrid son las 08:00Z: solo quedan 10 minutos de margen
        assertThatThrownBy(() -> p.reschedule(LocalDate.of(2026, 10, 1), LocalTime.of(10, 0), now, HALF_HOUR))
                .isInstanceOf(DomainException.class).hasMessageContaining("al menos a");
        assertThat(p.getScheduledOn()).isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(p.drainPendingChanges()).isEmpty();

        p.reschedule(LocalDate.of(2026, 11, 3), LocalTime.of(20, 0), now, HALF_HOUR);
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.SCHEDULED);
        assertThat(p.getScheduledOn()).isEqualTo(LocalDate.of(2026, 11, 3));
        assertThat(p.getScheduledTime()).isEqualTo(LocalTime.of(20, 0));
        List<Publication.StatusChange> changes = p.drainPendingChanges();
        assertThat(changes).hasSize(1);
        assertThat(changes.get(0).from()).isEqualTo(PublicationStatus.SCHEDULED);
        assertThat(changes.get(0).to()).isEqualTo(PublicationStatus.SCHEDULED);
        assertThat(changes.get(0).actor()).isEqualTo(Publication.ACTOR_RAUL);
        assertThat(changes.get(0).reason()).contains("2026-11-02").contains("2026-11-03");
    }

    @Test
    void anApprovedPublicationChangesDateWithoutMarginAndAPublishedOneNever() {
        Publication p = at(PublicationStatus.APPROVED);
        p.reschedule(LocalDate.of(2026, 10, 2), LocalTime.of(9, 0), Instant.parse("2026-10-01T23:59:00Z"), HALF_HOUR);
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.APPROVED);
        assertThat(p.getScheduledOn()).isEqualTo(LocalDate.of(2026, 10, 2));
        assertThatThrownBy(() -> at(PublicationStatus.PUBLISHED).reschedule(LocalDate.of(2026, 10, 2), LocalTime.of(9, 0),
                Instant.parse("2026-10-01T23:59:00Z"), HALF_HOUR)).isInstanceOf(DomainException.class);
    }

    @Test
    void hasMarginSaysWhetherThereIsTimeLeftForTheMargin() {
        Publication p = at(PublicationStatus.APPROVED);
        // 2 de noviembre a las 19:00 en Madrid son las 18:00Z
        assertThat(p.hasMargin(Instant.parse("2026-11-02T17:00:00Z"), HALF_HOUR)).isTrue();
        assertThat(p.hasMargin(Instant.parse("2026-11-02T17:45:00Z"), HALF_HOUR)).isFalse();
    }
}
