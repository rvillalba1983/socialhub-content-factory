package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.platform.DomainException;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PublishingQueries.DuplicateRef;
import com.socialhub.publishing.PublishingQueries.Insight;
import com.socialhub.publishing.PublishingQueries.MoveReason;
import com.socialhub.publishing.application.EngineHarness.InMemoryJobs;
import com.socialhub.publishing.application.EngineHarness.InMemoryPublications;
import com.socialhub.publishing.application.EngineHarness.MutableClock;
import com.socialhub.publishing.domain.DuplicateDetector;
import com.socialhub.publishing.domain.ExternalCalendarItem;
import com.socialhub.publishing.domain.ExternalCalendarRepository;
import com.socialhub.publishing.domain.ExternalCalendarSource;
import com.socialhub.publishing.domain.ExternalCalendarState;
import com.socialhub.publishing.domain.ExternalCalendarStatus;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationOutcome.Result;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.settings.FixedMargin;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Lo que se ve de cada publicación además de sus datos (resultado, duplicados, mover a la siguiente hora libre) y la
 * lectura que se guarda dos segundos. Sin Spring ni base de datos.
 */
class PublicationInsightsUnitTest {

    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    /** Ahora: 1 dic 2026, 11:00 en Madrid. */
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    static final class External implements ExternalCalendarRepository {
        final Map<String, List<ExternalCalendarItem>> byBrand = new HashMap<>();
        final List<String> asked = new ArrayList<>();
        final List<Instant[]> bounds = new ArrayList<>();

        @Override public void replace(String brandId, ExternalCalendarSource source, Instant from, Instant to, List<ExternalCalendarItem> items, Instant seenAt) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ExternalCalendarItem> between(String brandId, Instant from, Instant to) {
            asked.add(brandId);
            bounds.add(new Instant[] {from, to});
            return byBrand.getOrDefault(brandId, List.of()).stream().filter(i -> !i.at().isBefore(from) && !i.at().isAfter(to)).toList();
        }

        @Override public Optional<ExternalCalendarState> state(String brandId, ExternalCalendarSource source) { throw new UnsupportedOperationException(); }
        @Override public List<ExternalCalendarState> states(String brandId) { throw new UnsupportedOperationException(); }
        @Override public void saveState(String brandId, ExternalCalendarState state) { throw new UnsupportedOperationException(); }
    }

    private final MutableClock clock = new MutableClock(NOW);
    private final InMemoryPublications publications = new InMemoryPublications();
    private final InMemoryJobs jobs = new InMemoryJobs();
    private final External external = new External();
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final Map<String, LocalDate> endsOn = new HashMap<>();
    private Duration margin = Duration.ofMinutes(30);
    private Duration tiktokMargin = Duration.ofHours(8);

    private PublicationInsights insights() {
        return new PublicationInsights(publications, jobs, external, promotions, FixedMargin.of(margin, tiktokMargin), clock);
    }

    /** Dos marcas: «promo-a» y «promo-a2» son de «ba»; «promo-b» es de «bb»; «promo-huerfana» no existe para las consultas. */
    private void promotionsExist() {
        List<PromotionQueries.PromotionRef> refs = List.of(
                new PromotionQueries.PromotionRef("promo-a", "ba", "A", "ACTIVE", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 31)),
                new PromotionQueries.PromotionRef("promo-a2", "ba", "A2", "ACTIVE", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 31)),
                new PromotionQueries.PromotionRef("promo-b", "bb", "B", "ACTIVE", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 31)));
        when(promotions.promotionRefs()).thenReturn(refs);
        when(promotions.brandOf(anyString())).thenAnswer(i -> refs.stream().filter(r -> r.id().equals(i.getArgument(0)))
                .map(PromotionQueries.PromotionRef::brandId).findFirst().orElse(null));
        when(promotions.datesOf(anyString())).thenAnswer(i -> new PromotionQueries.Dates(LocalDate.of(2026, 11, 1), endsOn.get((String) i.getArgument(0))));
    }

    private Publication pub(String id, String promotion, Platform platform, String local, PublicationStatus status) {
        return pub(id, promotion, platform, local, status, "Europe/Madrid");
    }

    private Publication pub(String id, String promotion, Platform platform, String local, PublicationStatus status, String zone) {
        LocalDateTime when = LocalDateTime.parse(local);
        Publication p = Publication.builder().id(id).promotionId(promotion).platform(platform).type("Reel").title("Título " + id)
                .scheduledOn(when.toLocalDate()).scheduledTime(when.toLocalTime()).timezone(zone).status(status).caption("Texto " + id)
                .confirmation(status == PublicationStatus.PUBLISHED ? "Vista" : null).build();
        publications.put(p);
        return p;
    }

    private Optional<MoveReason> move(PublicationInsights insights, String id) { return insights.all().get(id).move(); }

    // ------------------------------------------------------------------ Qué publicaciones entran

    @Test
    void theBrandOfEachPromotionComesFromTheQueries() {
        promotionsExist();

        assertThat(insights().brandsByPromotion()).containsOnly(Map.entry("promo-a", "ba"), Map.entry("promo-a2", "ba"), Map.entry("promo-b", "bb"));
    }

    @Test
    void onlyThePublicationsOfKnownPromotionsAreReadAndEachOneGetsItsInsight() {
        promotionsExist();
        pub("p1", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.APPROVED);
        pub("p2", "promo-b", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.APPROVED);
        pub("lost", "promo-huerfana", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.APPROVED);
        PublicationInsights insights = insights();

        assertThat(insights.all()).containsOnlyKeys("p1", "p2");
        assertThat(insights.publicationsRead()).extracting(Publication::getId).containsExactlyInAnyOrder("p1", "p2");
        assertThat(insights.brandsRead()).containsOnly(Map.entry("promo-a", "ba"), Map.entry("promo-a2", "ba"), Map.entry("promo-b", "bb"));
    }

    // ------------------------------------------------------------------ Resultado

    @Test
    void theOutcomeUsesTheJobOfThatPublicationAndNotOneOfAnother() {
        promotionsExist();
        pub("failed", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.SCHEDULED);
        pub("fine", "promo-a", Platform.INSTAGRAM, "2026-12-06T10:00", PublicationStatus.SCHEDULED);
        jobs.put(new PublishJob("failed", PublishJob.Status.FAILED, 0, "Publer", null, List.of(), null, null, null, 1, "Error de red", null,
                null, null, List.of(), NOW, NOW, 0));

        Map<String, Insight> all = insights().all();

        assertThat(all.get("failed").outcome().orElseThrow().result()).isEqualTo(Result.FAILED);
        assertThat(all.get("failed").outcome().orElseThrow().reason()).isEqualTo("Error de red");
        assertThat(all.get("fine").outcome().orElseThrow().result()).isEqualTo(Result.PENDING);
    }

    @Test
    void aCancelledPublicationHasNoOutcome() {
        promotionsExist();
        pub("c1", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.CANCELLED);

        assertThat(insights().all().get("c1").outcome()).isEmpty();
    }

    @Test
    void whatWasReadFromOutsideCountsOnlyForThePublicationItIsAssociatedWith() {
        promotionsExist();
        pub("due", "promo-a", Platform.INSTAGRAM, "2026-12-01T08:00", PublicationStatus.SCHEDULED);
        pub("other", "promo-a", Platform.INSTAGRAM, "2026-12-01T09:00", PublicationStatus.SCHEDULED);
        Instant scheduled = LocalDateTime.parse("2026-12-01T08:00").atZone(MADRID).toInstant();
        external.byBrand.put("ba", List.of(
                new ExternalCalendarItem(ExternalCalendarSource.PUBLER, Platform.INSTAGRAM, scheduled, ExternalCalendarStatus.FAILED, "t",
                        null, "e1", "due"),
                new ExternalCalendarItem(ExternalCalendarSource.PUBLER, Platform.INSTAGRAM, scheduled, ExternalCalendarStatus.FAILED, "t",
                        null, "e2", null)));

        Map<String, Insight> all = insights().all();

        assertThat(all.get("due").outcome().orElseThrow().result()).isEqualTo(Result.FAILED);
        assertThat(all.get("due").outcome().orElseThrow().reason()).isEqualTo("Publer la marca como fallida");
        // Lo que no está asociado a ninguna publicación no se reparte
        assertThat(all.get("other").outcome().orElseThrow().result()).isEqualTo(Result.UNCONFIRMED);
    }

    @Test
    void theOutsideCalendarIsOnlyAskedForPublicationsAlreadyDueOrPublishedAndWithTheirOwnRange() {
        promotionsExist();
        pub("future", "promo-a", Platform.INSTAGRAM, "2026-12-03T10:00", PublicationStatus.SCHEDULED);
        PublicationInsights insights = insights();
        insights.all();
        assertThat(external.asked).isEmpty();

        // Un minuto después de su hora (el reloj marca 11:00 en Madrid) todavía no cuenta; exactamente a su hora, sí
        publications.byId.clear();
        pub("minute-later", "promo-a", Platform.INSTAGRAM, "2026-12-01T11:01", PublicationStatus.SCHEDULED);
        insights().all();
        assertThat(external.asked).isEmpty();
        publications.byId.clear();
        pub("exact", "promo-a", Platform.INSTAGRAM, "2026-12-01T11:00", PublicationStatus.SCHEDULED);
        insights().all();
        assertThat(external.asked).containsExactly("ba");

        // Una ya publicada se consulta aunque su hora sea futura
        external.asked.clear();
        external.bounds.clear();
        publications.byId.clear();
        pub("published-early", "promo-a", Platform.INSTAGRAM, "2026-12-09T10:00", PublicationStatus.PUBLISHED);
        insights().all();
        assertThat(external.asked).containsExactly("ba");
        Instant early = LocalDateTime.parse("2026-12-09T10:00").atZone(MADRID).toInstant();
        assertThat(external.bounds).singleElement().satisfies(b -> {
            assertThat(b[0]).isEqualTo(early.minus(Duration.ofDays(1)));
            assertThat(b[1]).isEqualTo(early.plus(Duration.ofDays(2)));
        });

        external.asked.clear();
        external.bounds.clear();
        publications.byId.clear();
        pub("past", "promo-a", Platform.INSTAGRAM, "2026-11-30T08:00", PublicationStatus.PUBLISHED);
        pub("past-b", "promo-b", Platform.INSTAGRAM, "2026-11-29T08:00", PublicationStatus.SCHEDULED);
        pub("later", "promo-a", Platform.INSTAGRAM, "2026-12-01T09:00", PublicationStatus.PUBLISH_ERROR);
        pub("not-yet", "promo-a", Platform.INSTAGRAM, "2026-12-09T09:00", PublicationStatus.APPROVED);
        insights().all();

        // Una vez por marca, de un día antes de la primera a dos días después de la última de las ya pasadas
        assertThat(external.asked).containsExactlyInAnyOrder("ba", "bb");
        Instant first = LocalDateTime.parse("2026-11-29T08:00").atZone(MADRID).toInstant();
        Instant last = LocalDateTime.parse("2026-12-01T09:00").atZone(MADRID).toInstant();
        assertThat(external.bounds).allSatisfy(b -> {
            assertThat(b[0]).isEqualTo(first.minus(Duration.ofDays(1)));
            assertThat(b[1]).isEqualTo(last.plus(Duration.ofDays(2)));
        });
    }

    // ------------------------------------------------------------------ Duplicados

    @Test
    void publicationsOfTheSameBrandNetworkDayTypeAndTitleWarnAboutEachOther() {
        promotionsExist();
        Publication a = pub("a", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.APPROVED);
        publications.put(Publication.builder().id("b").promotionId("promo-a2").platform(Platform.INSTAGRAM).type("Reel").title("TÍTULO a")
                .scheduledOn(a.getScheduledOn()).scheduledTime(LocalTime.of(18, 0)).status(PublicationStatus.DRAFT).caption("Otro texto").build());
        publications.put(Publication.builder().id("c").promotionId("promo-a").platform(Platform.INSTAGRAM).type("Reel").title("Título a")
                .scheduledOn(a.getScheduledOn()).scheduledTime(LocalTime.of(20, 0)).status(PublicationStatus.IN_REVIEW).caption("Y otro").build());
        // Misma cosa pero de otra marca: no es duplicado
        publications.put(Publication.builder().id("other-brand").promotionId("promo-b").platform(Platform.INSTAGRAM).type("Reel").title("Título a")
                .scheduledOn(a.getScheduledOn()).scheduledTime(LocalTime.of(10, 0)).status(PublicationStatus.APPROVED).caption("Distinto").build());

        Map<String, Insight> all = insights().all();

        assertThat(all.get("a").duplicates()).containsExactly(new DuplicateRef("b", DuplicateDetector.Reason.SAME_TITLE),
                new DuplicateRef("c", DuplicateDetector.Reason.SAME_TITLE));
        assertThat(all.get("b").duplicates()).containsExactly(new DuplicateRef("a", DuplicateDetector.Reason.SAME_TITLE),
                new DuplicateRef("c", DuplicateDetector.Reason.SAME_TITLE));
        assertThat(all.get("c").duplicates()).extracting(DuplicateRef::publicationId).containsExactly("a", "b");
        assertThat(all.get("other-brand").duplicates()).isEmpty();
    }

    @Test
    void theSameTimeAndTextAlsoWarns() {
        promotionsExist();
        publications.put(Publication.builder().id("x").promotionId("promo-a").platform(Platform.TIKTOK).type("Reel").title("Uno")
                .scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.of(9, 0)).status(PublicationStatus.APPROVED).caption("Mismo texto").build());
        publications.put(Publication.builder().id("y").promotionId("promo-a").platform(Platform.TIKTOK).type("Reel").title("Dos")
                .scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.of(9, 0)).status(PublicationStatus.APPROVED).caption("mismo  TEXTO").build());

        Map<String, Insight> all = insights().all();

        assertThat(all.get("x").duplicates()).containsExactly(new DuplicateRef("y", DuplicateDetector.Reason.SAME_TIME_AND_TEXT));
        assertThat(all.get("y").duplicates()).containsExactly(new DuplicateRef("x", DuplicateDetector.Reason.SAME_TIME_AND_TEXT));
    }

    // ------------------------------------------------------------------ Mover: cuándo hace falta

    @Test
    void onlyPublicationsStillOnTheirWayCanNeedToBeMoved() {
        promotionsExist();
        // Todas dentro del margen (dentro de 10 minutos); pierde el margen antes de que se compruebe ningún choque
        for (PublicationStatus status : PublicationStatus.values()) {
            pub("s-" + status.name(), "promo-a", Platform.INSTAGRAM, "2026-12-01T11:10", status);
        }
        PublicationInsights insights = insights();

        for (PublicationStatus status : PublicationStatus.values()) {
            boolean movable = PublicationInsights.MOVABLE.contains(status);
            assertThat(move(insights, "s-" + status.name())).as(status.name())
                    .isEqualTo(movable ? Optional.of(MoveReason.LOST_MARGIN) : Optional.empty());
        }
        assertThat(PublicationInsights.MOVABLE).containsExactlyInAnyOrder(PublicationStatus.IN_PRODUCTION, PublicationStatus.DRAFT,
                PublicationStatus.IN_REVIEW, PublicationStatus.APPROVED, PublicationStatus.PUBLISH_ERROR);
    }

    @Test
    void aPublicationInsideTheMarginIsLostAndOneRightAtTheMarginIsNot() {
        promotionsExist();
        pub("inside", "promo-a", Platform.INSTAGRAM, "2026-12-01T11:29", PublicationStatus.APPROVED);
        pub("exact", "promo-a", Platform.TIKTOK, "2026-12-01T19:00", PublicationStatus.APPROVED);
        pub("outside", "promo-a", Platform.INSTAGRAM, "2026-12-01T13:00", PublicationStatus.APPROVED);

        // 11:00 + 30 min = 11:30: las 11:29 se pierden y las 13:00 no; en TikTok el margen es de 8 horas: 11:00 + 8 h = 19:00
        PublicationInsights insights = insights();
        assertThat(move(insights, "inside")).contains(MoveReason.LOST_MARGIN);
        assertThat(move(insights, "outside")).isEmpty();
        assertThat(move(insights, "exact")).isEmpty();

        publications.put(Publication.builder().id("exact").promotionId("promo-a").platform(Platform.TIKTOK).type("Reel").title("T")
                .scheduledOn(LocalDate.of(2026, 12, 1)).scheduledTime(LocalTime.of(18, 59)).status(PublicationStatus.APPROVED).caption("C").build());
        clock.advance(Duration.ofSeconds(3));
        assertThat(move(insights(), "exact")).contains(MoveReason.LOST_MARGIN);
    }

    @Test
    void theMarginDependsOnTheNetworkOfEachPublication() {
        promotionsExist();
        pub("insta", "promo-a", Platform.INSTAGRAM, "2026-12-01T14:00", PublicationStatus.APPROVED);
        pub("tiktok", "promo-a", Platform.TIKTOK, "2026-12-01T14:00", PublicationStatus.APPROVED);

        PublicationInsights insights = insights();

        assertThat(move(insights, "insta")).isEmpty();
        assertThat(move(insights, "tiktok")).contains(MoveReason.LOST_MARGIN);
    }

    @Test
    void anotherPublicationOfTheSameBrandAndNetworkLessThanHalfAnHourAwayClashes() {
        promotionsExist();
        pub("a", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.APPROVED);
        pub("near", "promo-a2", Platform.INSTAGRAM, "2026-12-05T10:29", PublicationStatus.APPROVED);
        pub("exact", "promo-a", Platform.INSTAGRAM, "2026-12-05T12:00", PublicationStatus.APPROVED);
        pub("exact-other", "promo-a", Platform.INSTAGRAM, "2026-12-05T12:30", PublicationStatus.APPROVED);
        pub("before", "promo-a", Platform.INSTAGRAM, "2026-12-05T15:00", PublicationStatus.APPROVED);
        pub("before-other", "promo-a", Platform.INSTAGRAM, "2026-12-05T14:31", PublicationStatus.PUBLISHED);

        PublicationInsights insights = insights();

        assertThat(move(insights, "a")).contains(MoveReason.CLASH);
        assertThat(move(insights, "near")).contains(MoveReason.CLASH);
        // A justo 30 minutos no chocan
        assertThat(move(insights, "exact")).isEmpty();
        assertThat(move(insights, "exact-other")).isEmpty();
        // Por detrás también, y cuenta una ya publicada
        assertThat(move(insights, "before")).contains(MoveReason.CLASH);
    }

    @Test
    void cancelledPublicationsOtherNetworksAndOtherBrandsDoNotClash() {
        promotionsExist();
        pub("a", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.APPROVED);
        pub("cancelled", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:05", PublicationStatus.CANCELLED);
        pub("tiktok", "promo-a", Platform.TIKTOK, "2026-12-05T10:05", PublicationStatus.APPROVED);
        pub("brand-b", "promo-b", Platform.INSTAGRAM, "2026-12-05T10:05", PublicationStatus.APPROVED);

        assertThat(move(insights(), "a")).isEmpty();
    }

    @Test
    void lostMarginWinsOverAClash() {
        promotionsExist();
        pub("a", "promo-a", Platform.INSTAGRAM, "2026-12-01T11:10", PublicationStatus.APPROVED);
        pub("b", "promo-a", Platform.INSTAGRAM, "2026-12-01T11:20", PublicationStatus.APPROVED);

        assertThat(move(insights(), "a")).contains(MoveReason.LOST_MARGIN);
    }

    // ------------------------------------------------------------------ La lectura que se guarda dos segundos

    @Test
    void theReadingIsKeptForTwoSecondsAndThenRedone() {
        promotionsExist();
        pub("a", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.APPROVED);
        PublicationInsights insights = insights();

        Map<String, Insight> first = insights.all();
        clock.advance(Duration.ofMillis(1999));
        assertThat(insights.all()).isSameAs(first);
        assertThat(insights.publicationsRead()).isSameAs(insights.publicationsRead());
        verify(promotions, times(1)).promotionRefs();

        clock.advance(Duration.ofMillis(1));
        Map<String, Insight> second = insights.all();
        assertThat(second).isNotSameAs(first);
        verify(promotions, times(2)).promotionRefs();
    }

    @Test
    void ifTheClockGoesBackTheReadingIsRedone() {
        promotionsExist();
        PublicationInsights insights = insights();
        insights.all();
        clock.advance(Duration.ofSeconds(1));
        insights.all();
        verify(promotions, times(1)).promotionRefs();

        clock.set(NOW.minusSeconds(1));
        insights.all();
        verify(promotions, times(2)).promotionRefs();
    }

    @Test
    void whenTheFactoryChangesTheReadingIsDiscarded() {
        promotionsExist();
        pub("a", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.APPROVED);
        PublicationInsights insights = insights();
        assertThat(insights.all()).containsOnlyKeys("a");

        pub("b", "promo-a", Platform.INSTAGRAM, "2026-12-06T10:00", PublicationStatus.APPROVED);
        assertThat(insights.all()).containsOnlyKeys("a");
        insights.on(new FactoryChanged("publication", "b"));
        assertThat(insights.all()).containsOnlyKeys("a", "b");
    }

    // ------------------------------------------------------------------ La siguiente hora libre

    @Test
    void aScheduledOrPublishedPublicationCannotBeMovedAndTheMessageSaysWhy() {
        promotionsExist();
        Publication scheduled = pub("s", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.SCHEDULED);
        Publication published = pub("p", "promo-a", Platform.INSTAGRAM, "2026-12-05T12:00", PublicationStatus.PUBLISHED);
        PublicationInsights insights = insights();

        assertThatThrownBy(() -> insights.proposal(scheduled)).isInstanceOf(DomainException.class)
                .hasMessage("Está programada: su fecha se cambia con «Cambiar fecha», en su ficha (si ya está en Publer, ahí te dirá qué hacer antes).");
        assertThatThrownBy(() -> insights.proposal(published)).isInstanceOf(DomainException.class)
                .hasMessage("No se puede mover una publicación «" + PublicationStatus.PUBLISHED.label() + "».");
    }

    @Test
    void aPublicationWithMarginAndNoClashDoesNotNeedToMove() {
        promotionsExist();
        Publication p = pub("a", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.APPROVED);
        // No cuentan: la misma, una cancelada, otra red ni otra marca
        pub("cancelled", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:05", PublicationStatus.CANCELLED);
        pub("tiktok", "promo-a", Platform.TIKTOK, "2026-12-05T10:05", PublicationStatus.APPROVED);
        pub("brand-b", "promo-b", Platform.INSTAGRAM, "2026-12-05T10:05", PublicationStatus.APPROVED);

        assertThatThrownBy(() -> insights().proposal(p)).isInstanceOf(DomainException.class)
                .hasMessage("No hace falta moverla: tiene margen y no choca con otra publicación.");
    }

    @Test
    void aClashingPublicationGetsTheNextFreeQuarterAfterTheOtherOne() {
        promotionsExist();
        pub("first", "promo-a2", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.SCHEDULED);
        Publication p = pub("second", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:10", PublicationStatus.DRAFT);
        endsOn.put("promo-a", LocalDate.of(2026, 12, 5));

        var proposal = insights().proposal(p);

        assertThat(proposal.publicationId()).isEqualTo("second");
        assertThat(proposal.reason()).isEqualTo(MoveReason.CLASH);
        assertThat(proposal.currentDay()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(proposal.currentTime()).isEqualTo(LocalTime.of(10, 10));
        assertThat(proposal.newDay()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(proposal.newTime()).isEqualTo(LocalTime.of(10, 30));
        assertThat(proposal.timezone()).isEqualTo("Europe/Madrid");
        assertThat(proposal.changesDay()).isFalse();
        assertThat(proposal.promotionEndsOn()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(proposal.afterPromotionEnd()).isFalse();
        assertThat(proposal.marginMinutes()).isEqualTo(30);
    }

    @Test
    void aPublicationThatLostItsMarginStartsLookingFromNowPlusTheMargin() {
        promotionsExist();
        Publication p = pub("a", "promo-a", Platform.INSTAGRAM, "2026-12-01T09:00", PublicationStatus.APPROVED);

        var proposal = insights().proposal(p);

        // 11:00 + 30 min = 11:30, que ya es un cuarto de hora
        assertThat(proposal.reason()).isEqualTo(MoveReason.LOST_MARGIN);
        assertThat(proposal.newDay()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(proposal.newTime()).isEqualTo(LocalTime.of(11, 30));
        assertThat(proposal.changesDay()).isFalse();
        assertThat(proposal.promotionEndsOn()).isNull();
        assertThat(proposal.afterPromotionEnd()).isFalse();

        // Con otro margen, otro punto de partida y se dice cuál se usó
        margin = Duration.ofMinutes(100);
        var longer = insights().proposal(p);
        assertThat(longer.newTime()).isEqualTo(LocalTime.of(12, 45));
        assertThat(longer.marginMinutes()).isEqualTo(100);
    }

    @Test
    void theMarginOfTheProposalIsTheOneOfItsNetwork() {
        promotionsExist();
        Publication tiktok = pub("t", "promo-a", Platform.TIKTOK, "2026-12-01T12:00", PublicationStatus.APPROVED);

        var proposal = insights().proposal(tiktok);

        // 11:00 + 8 h = 19:00
        assertThat(proposal.marginMinutes()).isEqualTo(480);
        assertThat(proposal.newTime()).isEqualTo(LocalTime.of(19, 0));
    }

    @Test
    void aSlotAfterMidnightChangesTheDayAndOneAfterTheEndOfThePromotionIsFlagged() {
        promotionsExist();
        pub("late", "promo-a2", Platform.INSTAGRAM, "2026-12-05T23:45", PublicationStatus.SCHEDULED);
        Publication p = pub("p", "promo-a", Platform.INSTAGRAM, "2026-12-05T23:50", PublicationStatus.APPROVED);

        endsOn.put("promo-a", LocalDate.of(2026, 12, 6));
        var onTheLastDay = insights().proposal(p);
        assertThat(onTheLastDay.newDay()).isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(onTheLastDay.newTime()).isEqualTo(LocalTime.of(0, 15));
        assertThat(onTheLastDay.changesDay()).isTrue();
        assertThat(onTheLastDay.afterPromotionEnd()).isFalse();

        endsOn.put("promo-a", LocalDate.of(2026, 12, 5));
        assertThat(insights().proposal(p).afterPromotionEnd()).isTrue();
    }

    @Test
    void theProposalIsCalculatedInTheTimeZoneOfThePublication() {
        promotionsExist();
        pub("first", "promo-a2", Platform.INSTAGRAM, "2026-12-05T10:00", PublicationStatus.SCHEDULED, "America/New_York");
        Publication p = pub("second", "promo-a", Platform.INSTAGRAM, "2026-12-05T10:10", PublicationStatus.DRAFT, "America/New_York");

        var proposal = insights().proposal(p);

        assertThat(proposal.timezone()).isEqualTo("America/New_York");
        assertThat(proposal.newDay()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(proposal.newTime()).isEqualTo(LocalTime.of(10, 30));
    }
}
