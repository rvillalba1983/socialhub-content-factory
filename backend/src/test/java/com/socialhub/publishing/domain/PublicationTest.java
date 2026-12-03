package com.socialhub.publishing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.platform.DomainException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    // ---- Fase 15 (bloque 3a): textos, ediciones, confirmaciones y altas

    private static final Instant NOW = Instant.parse("2026-10-26T10:00:00Z");

    private static Publication.PublicationBuilder builder(PublicationStatus status) {
        return Publication.builder().id("p").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel")
                .title("Prueba").scheduledOn(LocalDate.of(2026, 11, 2)).scheduledTime(LocalTime.of(19, 0)).status(status);
    }

    private static Publication.Details details(String caption, String hashtags) {
        return new Publication.Details(Platform.INSTAGRAM, " Reel ", " Título ", LocalDate.of(2026, 12, 1),
                LocalTime.of(20, 30), "Europe/Madrid", " Publer ", "  ", caption, hashtags);
    }

    @Test
    void discardingTheTextReturnsWhatWasDiscardedAndClearsTheProposal() {
        Publication both = builder(PublicationStatus.DRAFT).caption("Texto").hashtags("#a #b").aiCaption("Texto")
                .aiHashtags("#a #b").build();
        assertThat(both.discardTexts()).isEqualTo("Texto\n#a #b");
        assertThat(both.getCaption()).isNull();
        assertThat(both.getHashtags()).isNull();
        assertThat(both.getAiCaption()).isNull();
        assertThat(both.getAiHashtags()).isNull();

        assertThat(builder(PublicationStatus.DRAFT).caption("Solo texto").build().discardTexts()).isEqualTo("Solo texto");
        assertThat(builder(PublicationStatus.DRAFT).hashtags("#a").build().discardTexts()).isEqualTo("#a");

        assertThatThrownBy(() -> builder(PublicationStatus.DRAFT).build().discardTexts())
                .isInstanceOf(DomainException.class).hasMessage("No hay texto que descartar.");
        assertThatThrownBy(() -> builder(PublicationStatus.SCHEDULED).caption("x").build().discardTexts())
                .isInstanceOf(DomainException.class);
    }

    @Test
    void ownTextIsAnythingThatIsNotTheUntouchedProposalFromClaude() {
        assertThat(builder(PublicationStatus.DRAFT).build().hasOwnText()).isFalse();
        assertThat(builder(PublicationStatus.DRAFT).caption("a").aiCaption("a").build().hasOwnText()).isFalse();
        assertThat(builder(PublicationStatus.DRAFT).hashtags("#a").aiHashtags("#a").build().hasOwnText()).isFalse();
        assertThat(builder(PublicationStatus.DRAFT).caption("a").aiCaption("a").hashtags("#a").aiHashtags("#a").build()
                .hasOwnText()).isFalse();
        assertThat(builder(PublicationStatus.DRAFT).caption("a").build().hasOwnText()).isTrue();
        assertThat(builder(PublicationStatus.DRAFT).caption("b").aiCaption("a").build().hasOwnText()).isTrue();
        assertThat(builder(PublicationStatus.DRAFT).hashtags("#b").aiHashtags("#a").build().hasOwnText()).isTrue();
        assertThat(builder(PublicationStatus.DRAFT).caption("a").aiCaption("a").hashtags("#b").aiHashtags("#a").build()
                .hasOwnText()).isTrue();
    }

    @Test
    void aPreviousTextExistsWhenEitherPartWasKept() {
        assertThat(builder(PublicationStatus.DRAFT).build().hasPreviousText()).isFalse();
        assertThat(builder(PublicationStatus.DRAFT).previousCaption("a").build().hasPreviousText()).isTrue();
        assertThat(builder(PublicationStatus.DRAFT).previousHashtags("#a").build().hasPreviousText()).isTrue();
    }

    @Test
    void claudeProposalsAreStoredCleanAndAsTheProposalToCompareLater() {
        Publication p = builder(PublicationStatus.DRAFT).build();
        p.proposeTexts("  Texto de Claude ", " #uno ");
        assertThat(p.getCaption()).isEqualTo("Texto de Claude");
        assertThat(p.getAiCaption()).isEqualTo("Texto de Claude");
        assertThat(p.getHashtags()).isEqualTo("#uno");
        assertThat(p.getAiHashtags()).isEqualTo("#uno");
        p.proposeTexts("   ", null);
        assertThat(p.getCaption()).isNull();
        assertThat(p.getAiCaption()).isNull();
        assertThat(p.getAiHashtags()).isNull();
    }

    @Test
    void askingClaudeForTheTextKeepsRaulsTextToRecoverIt() {
        Publication own = builder(PublicationStatus.DRAFT).caption("Mío").hashtags("#mio").build();
        own.replaceWithAiTexts("De Claude", "#claude");
        assertThat(own.getCaption()).isEqualTo("De Claude");
        assertThat(own.getAiCaption()).isEqualTo("De Claude");
        assertThat(own.getPreviousCaption()).isEqualTo("Mío");
        assertThat(own.getPreviousHashtags()).isEqualTo("#mio");
        assertThat(own.hasPreviousText()).isTrue();

        // Si lo que había era la propuesta de Claude sin tocar, no hay nada de Raúl que guardar
        Publication untouched = builder(PublicationStatus.DRAFT).caption("Claude 1").aiCaption("Claude 1").build();
        untouched.replaceWithAiTexts("Claude 2", null);
        assertThat(untouched.hasPreviousText()).isFalse();
        assertThat(untouched.getCaption()).isEqualTo("Claude 2");

        Publication empty = builder(PublicationStatus.DRAFT).build();
        empty.replaceWithAiTexts("Claude", null);
        assertThat(empty.hasPreviousText()).isFalse();

        assertThatThrownBy(() -> builder(PublicationStatus.SCHEDULED).caption("Mío").build().replaceWithAiTexts("x", null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void aRefusedReplacementLeavesNoTraceOfRaulsText() {
        Publication scheduled = builder(PublicationStatus.SCHEDULED).caption("Mío").hashtags("#mio").build();
        assertThatThrownBy(() -> scheduled.replaceWithAiTexts("De Claude", "#claude")).isInstanceOf(DomainException.class);
        assertThat(scheduled.hasPreviousText()).isFalse();
        assertThat(scheduled.getCaption()).isEqualTo("Mío");
        assertThat(scheduled.getAiCaption()).isNull();
    }

    @Test
    void recoveringThePreviousTextDropsClaudesProposal() {
        Publication p = builder(PublicationStatus.DRAFT).caption("Mío").hashtags("#mio").build();
        p.replaceWithAiTexts("De Claude", "#claude");
        p.restorePreviousText();
        assertThat(p.getCaption()).isEqualTo("Mío");
        assertThat(p.getHashtags()).isEqualTo("#mio");
        assertThat(p.getAiCaption()).isNull();
        assertThat(p.getAiHashtags()).isNull();
        assertThat(p.hasPreviousText()).isFalse();
        assertThatThrownBy(p::restorePreviousText).isInstanceOf(DomainException.class)
                .hasMessage("No hay un texto anterior que recuperar.");
    }

    @Test
    void editingUpdatesEveryFieldCleanedUp() {
        Publication p = builder(PublicationStatus.DRAFT).note("vieja").build();
        assertThat(p.edit(details("  Texto ", " #a "), NOW)).isNull();
        assertThat(p.getType()).isEqualTo("Reel");
        assertThat(p.getTitle()).isEqualTo("Título");
        assertThat(p.getRoute()).isEqualTo("Publer");
        assertThat(p.getScheduledOn()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(p.getScheduledTime()).isEqualTo(LocalTime.of(20, 30));
        assertThat(p.getTimezone()).isEqualTo("Europe/Madrid");
        assertThat(p.getNote()).isNull();
        assertThat(p.getCaption()).isEqualTo("Texto");
        assertThat(p.getHashtags()).isEqualTo("#a");
    }

    @Test
    void correctingClaudesTextReportsWhatItProposedAndWhatRemained() {
        Publication p = builder(PublicationStatus.DRAFT).caption("Claude").aiCaption("Claude").hashtags("#c")
                .aiHashtags("#c").build();
        Publication.TextCorrection correction = p.edit(details("Raúl", "#c"), NOW);
        assertThat(correction).isEqualTo(new Publication.TextCorrection("Claude", "Raúl", "#c", "#c"));
        assertThat(p.getAiCaption()).isNull();
        assertThat(p.getAiHashtags()).isNull();

        Publication onlyHashtags = builder(PublicationStatus.DRAFT).caption("Claude").aiCaption("Claude").hashtags("#c")
                .aiHashtags("#c").build();
        assertThat(onlyHashtags.edit(details("Claude", "#otro"), NOW))
                .isEqualTo(new Publication.TextCorrection("Claude", "Claude", "#c", "#otro"));

        Publication onlyAiHashtags = builder(PublicationStatus.DRAFT).hashtags("#c").aiHashtags("#c").build();
        assertThat(onlyAiHashtags.edit(details(null, "#d"), NOW))
                .isEqualTo(new Publication.TextCorrection(null, null, "#c", "#d"));
    }

    @Test
    void savingWithoutTouchingTheTextIsNotACorrection() {
        Publication p = builder(PublicationStatus.DRAFT).caption("Claude").aiCaption("Claude").build();
        assertThat(p.edit(details("Claude", null), NOW)).isNull();
        assertThat(p.getAiCaption()).isEqualTo("Claude");

        Publication noProposal = builder(PublicationStatus.DRAFT).caption("Mío").build();
        assertThat(noProposal.edit(details("Otro", null), NOW)).isNull();
    }

    @Test
    void editingIsRefusedWhileItIsScheduledPublishedOrBeingDeleted() {
        for (PublicationStatus status : List.of(PublicationStatus.SCHEDULED, PublicationStatus.PUBLISHING)) {
            Publication p = builder(status).build();
            assertThatThrownBy(() -> p.edit(details("x", null), NOW)).isInstanceOf(DomainException.class);
        }
        Publication published = builder(PublicationStatus.PUBLISHED).confirmation("Vista").build();
        assertThatThrownBy(() -> published.edit(details("x", null), NOW)).isInstanceOf(DomainException.class)
                .hasMessageContaining("ya está publicada");
        Publication removing = builder(PublicationStatus.CANCELLED).flag(Publication.PENDING_REMOVAL_FLAG).build();
        assertThatThrownBy(() -> removing.edit(details("x", null), NOW)).isInstanceOf(DomainException.class)
                .hasMessageContaining("borrado pendiente");
        assertThatThrownBy(() -> builder(PublicationStatus.SCHEDULED).build().setSound(PublicationSound.NONE))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void confirmingStoresTheProofAndLeavesTheHistoryLine() {
        Publication byId = builder(PublicationStatus.PUBLISHING).build();
        byId.confirmPublished("ig-123", null, NOW);
        assertThat(byId.getStatus()).isEqualTo(PublicationStatus.PUBLISHED);
        assertThat(byId.getExternalId()).isEqualTo("ig-123");
        assertThat(byId.getConfirmation()).isEqualTo("ID externo ig-123");
        assertThat(byId.getPublishedAt()).isEqualTo(NOW);
        assertThat(byId.drainPendingChanges()).containsExactly(new Publication.StatusChange(null,
                PublicationStatus.PUBLISHING, PublicationStatus.PUBLISHED, Publication.ACTOR_SOCIALHUB, null));

        Publication byView = builder(PublicationStatus.PUBLISHING).build();
        byView.confirmPublished(null, "Vista de Publer", NOW);
        assertThat(byView.getExternalId()).isNull();
        assertThat(byView.getConfirmation()).isEqualTo("Vista de Publer");

        Publication blankId = builder(PublicationStatus.PUBLISHING).build();
        blankId.confirmPublished("  ", "Vista", NOW);
        assertThat(blankId.getConfirmation()).isEqualTo("Vista");

        Publication blankView = builder(PublicationStatus.PUBLISHING).build();
        blankView.confirmPublished("ig-1", "  ", NOW);
        assertThat(blankView.getConfirmation()).isEqualTo("ID externo ig-1");
    }

    @Test
    void confirmingNeedsPublishingAndSomeProof() {
        assertThatThrownBy(() -> builder(PublicationStatus.SCHEDULED).build().confirmPublished("x", null, NOW))
                .isInstanceOf(DomainException.class).hasMessage("Solo se confirma una publicación que se está publicando.");
        Publication p = builder(PublicationStatus.PUBLISHING).build();
        assertThatThrownBy(() -> p.confirmPublished(null, null, NOW)).isInstanceOf(DomainException.class)
                .hasMessage("Falta la confirmación de la plataforma.");
        assertThatThrownBy(() -> p.confirmPublished(" ", " ", NOW)).isInstanceOf(DomainException.class);
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.PUBLISHING);
    }

    @Test
    void whatTheNetworkReadsIsStoredWhenACancelledOneWasPublishedAnyway() {
        Publication byUrl = builder(PublicationStatus.CANCELLED).build();
        byUrl.publishedDespiteCancel(null, "https://ig/p/1", NOW);
        assertThat(byUrl.getExternalId()).isNull();
        assertThat(byUrl.getConfirmation()).isEqualTo("https://ig/p/1");
        assertThat(byUrl.getPublishedAt()).isEqualTo(NOW);
        assertThat(byUrl.drainPendingChanges()).containsExactly(new Publication.StatusChange(null,
                PublicationStatus.CANCELLED, PublicationStatus.PUBLISHED, Publication.ACTOR_CLAUDE,
                "Publicada en la red; estaba cancelada en SocialHub"));

        Publication byId = builder(PublicationStatus.CANCELLED).build();
        byId.publishedDespiteCancel("ig-9", " ", NOW);
        assertThat(byId.getExternalId()).isEqualTo("ig-9");
        assertThat(byId.getConfirmation()).isEqualTo("ID externo ig-9");

        Publication both = builder(PublicationStatus.CANCELLED).build();
        both.publishedDespiteCancel(" ", "https://ig/p/2", NOW);
        assertThat(both.getConfirmation()).isEqualTo("https://ig/p/2");
        assertThatThrownBy(() -> builder(PublicationStatus.CANCELLED).build().publishedDespiteCancel(" ", null, NOW))
                .isInstanceOf(DomainException.class).hasMessage("Falta el identificador o el enlace que da la red.");
        assertThatThrownBy(() -> builder(PublicationStatus.IDEA).build().publishedDespiteCancel("x", null, NOW))
                .isInstanceOf(DomainException.class).hasMessage("Solo una cancelada pasa a publicada por lo que lee la red.");
    }

    @Test
    void creatingCleansTheDetailsAndLeavesTheFirstHistoryLine() {
        Publication.Details d = new Publication.Details(Platform.INSTAGRAM, " Reel ", " Título ", LocalDate.of(2026, 12, 1),
                LocalTime.of(20, 30), "Europe/Madrid", " Publer ", " nota ", " Texto ", "  ");
        Publication p = Publication.create("p1", "promo", d, PublicationStatus.IDEA, true);
        assertThat(p.getId()).isEqualTo("p1");
        assertThat(p.getPromotionId()).isEqualTo("promo");
        assertThat(p.getType()).isEqualTo("Reel");
        assertThat(p.getTitle()).isEqualTo("Título");
        assertThat(p.getRoute()).isEqualTo("Publer");
        assertThat(p.getNote()).isEqualTo("nota");
        assertThat(p.getCaption()).isEqualTo("Texto");
        assertThat(p.getHashtags()).isNull();
        assertThat(p.getFlag()).isNull();
        assertThat(p.isDemo()).isTrue();
        assertThat(p.getVersion()).isZero();
        assertThat(p.getSound()).isEqualTo(PublicationSound.NONE);
        assertThat(p.getStatus()).isEqualTo(PublicationStatus.IDEA);
        assertThat(p.drainPendingChanges()).containsExactly(new Publication.StatusChange(null, null,
                PublicationStatus.IDEA, Publication.ACTOR_RAUL, "Alta"));
        assertThat(p.drainPendingChanges()).isEmpty();
    }

    @Test
    void aNewPublicationCanStartInAnyStateBeforeReviewButNotLater() {
        Publication.Details d = details(null, null);
        for (PublicationStatus status : Publication.INITIAL) {
            assertThat(Publication.create("p", "promo", d, status, false).getStatus()).isEqualTo(status);
        }
        assertThat(Publication.INITIAL).containsExactlyInAnyOrder(PublicationStatus.IDEA, PublicationStatus.PROPOSAL,
                PublicationStatus.IN_PRODUCTION, PublicationStatus.DRAFT);
        assertThatThrownBy(() -> Publication.create("p", "promo", d, PublicationStatus.IN_REVIEW, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void defaultsAreMadridTimeThroughPublerWithoutSound() {
        Publication p = builder(PublicationStatus.IDEA).build();
        assertThat(p.getTimezone()).isEqualTo("Europe/Madrid");
        assertThat(p.getRoute()).isEqualTo("Publer");
        assertThat(p.getSound()).isEqualTo(PublicationSound.NONE);
    }

    @Test
    void detailsRejectWhatIsMissingOrInvalid() {
        LocalDate d = LocalDate.of(2026, 12, 1);
        LocalTime t = LocalTime.of(20, 0);
        assertThatThrownBy(() -> new Publication.Details(Platform.INSTAGRAM, " ", "T", d, t, "Europe/Madrid", "Publer", null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Falta el tipo de publicación");
        assertThatThrownBy(() -> new Publication.Details(Platform.INSTAGRAM, "Reel", " ", d, t, "Europe/Madrid", "Publer", null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Falta el título");
        assertThatThrownBy(() -> new Publication.Details(Platform.INSTAGRAM, "Reel", "T", d, t, "Marte/Olimpo", "Publer", null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Zona horaria no válida: Marte/Olimpo");
        assertThatThrownBy(() -> new Publication.Details(Platform.INSTAGRAM, "Reel", "T", d, t, "Europe/Madrid", " ", null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Falta la vía de publicación");
        assertThatThrownBy(() -> new Publication.Details(null, "Reel", "T", d, t, "Europe/Madrid", "Publer", null, null, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void everyAllowedTransitionIsTheOnesOfTheEditorialFlow() {
        java.util.Map<PublicationStatus, java.util.Set<PublicationStatus>> allowed = Map.ofEntries(
                Map.entry(PublicationStatus.IDEA, Set.of(PublicationStatus.PROPOSAL, PublicationStatus.CANCELLED)),
                Map.entry(PublicationStatus.PROPOSAL, Set.of(PublicationStatus.IN_PRODUCTION, PublicationStatus.IDEA, PublicationStatus.CANCELLED)),
                Map.entry(PublicationStatus.IN_PRODUCTION, Set.of(PublicationStatus.DRAFT, PublicationStatus.CANCELLED)),
                Map.entry(PublicationStatus.DRAFT, Set.of(PublicationStatus.IN_REVIEW, PublicationStatus.IN_PRODUCTION, PublicationStatus.CANCELLED)),
                Map.entry(PublicationStatus.IN_REVIEW, Set.of(PublicationStatus.APPROVED, PublicationStatus.DRAFT, PublicationStatus.CANCELLED)),
                Map.entry(PublicationStatus.APPROVED, Set.of(PublicationStatus.SCHEDULED, PublicationStatus.IN_REVIEW, PublicationStatus.CANCELLED)),
                Map.entry(PublicationStatus.SCHEDULED, Set.of(PublicationStatus.PUBLISHING, PublicationStatus.APPROVED, PublicationStatus.CANCELLED)),
                Map.entry(PublicationStatus.PUBLISHING, Set.of(PublicationStatus.PUBLISHED, PublicationStatus.PUBLISH_ERROR)),
                Map.entry(PublicationStatus.PUBLISH_ERROR, Set.of(PublicationStatus.SCHEDULED, PublicationStatus.APPROVED, PublicationStatus.CANCELLED)),
                Map.entry(PublicationStatus.PUBLISHED, Set.<PublicationStatus>of()),
                Map.entry(PublicationStatus.CANCELLED, Set.of(PublicationStatus.IDEA)));
        for (PublicationStatus from : PublicationStatus.values()) {
            for (PublicationStatus to : PublicationStatus.values()) {
                assertThat(from.canMoveTo(to)).as(from + " → " + to).isEqualTo(allowed.get(from).contains(to));
            }
        }
        assertThat(PublicationStatus.PUBLISH_ERROR.label()).isEqualTo("Error de publicación");
        assertThat(PublicationStatus.valueOf("IN_REVIEW").label()).isEqualTo("Pendiente de revisión");
    }
}
