package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.platform.NotFoundException;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PubloraConnection;
import com.socialhub.publishing.PublishRouteId;
import com.socialhub.publishing.PublishingQueries.DuplicateGroup;
import com.socialhub.publishing.PublishingQueries.Insight;
import com.socialhub.publishing.PublishingQueries.Network;
import com.socialhub.publishing.PublishingQueries.PublishAlert;
import com.socialhub.publishing.PublishingQueries.SlotProposal;
import com.socialhub.publishing.PublishingQueries.Unroutable;
import com.socialhub.publishing.PublishingQueries.WithoutMargin;
import com.socialhub.publishing.application.EngineHarness.InMemoryJobs;
import com.socialhub.publishing.domain.MetricsEntry;
import com.socialhub.publishing.domain.MetricsRepository;
import com.socialhub.publishing.domain.MetricsStatus;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFile;
import com.socialhub.publishing.domain.PublicationFileRepository;
import com.socialhub.publishing.domain.PublicationFilter;
import com.socialhub.publishing.domain.PublicationOutcome;
import com.socialhub.publishing.domain.PublicationOutcome.Result;
import com.socialhub.publishing.domain.PublicationPage;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationSound;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PromotionMetricsReport;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.settings.FixedMargin;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Las consultas de publicaciones: avisos de «Necesita atención», duplicados, huecos de margen, vías, métricas y los
 * datos para los encargos a Claude. Sin Spring ni base de datos.
 */
class PublishingQueriesServiceUnitTest {

    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    /** Ahora: 1 dic 2026, 11:00 en Madrid. */
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    static final class Publications implements PublicationRepository {
        final Map<String, Publication> byId = new LinkedHashMap<>();
        final Map<String, List<Publication.StatusChange>> history = new HashMap<>();
        final List<Object[]> finds = new ArrayList<>();
        final List<PublicationStatus> countAsked = new ArrayList<>();
        PublicationPage page = new PublicationPage(List.of(), 0, 0, 0);
        Map<String, Long> counts = Map.of();

        @Override public PublicationPage find(PublicationFilter filter, long offset, int limit) {
            finds.add(new Object[] {filter, offset, limit});
            return page;
        }
        @Override public List<Publication> findAll() { return List.copyOf(byId.values()); }
        @Override public List<Publication> findFlagged() { return byId.values().stream().filter(p -> p.getFlag() != null).toList(); }
        @Override public Map<String, Long> countByPromotion(PublicationStatus status) {
            countAsked.add(status);
            return counts;
        }
        @Override public List<Publication> findByPromotionAndStatus(String promotionId, PublicationStatus status) {
            return byId.values().stream().filter(p -> p.getPromotionId().equals(promotionId) && p.getStatus() == status).toList();
        }
        @Override public List<Publication> findFlagged(String promotionId) { throw new UnsupportedOperationException(); }
        @Override public Optional<Publication> findById(String id) { return Optional.ofNullable(byId.get(id)); }
        @Override public boolean exists(String id) { return byId.containsKey(id); }
        @Override public Publication save(Publication publication) { throw new UnsupportedOperationException(); }
        @Override public List<Publication.StatusChange> historyOf(String publicationId) { return history.getOrDefault(publicationId, List.of()); }
    }

    static final class Files implements PublicationFileRepository {
        final Map<String, List<PublicationFile>> byPublication = new HashMap<>();

        @Override public List<PublicationFile> files(String publicationId) { return byPublication.getOrDefault(publicationId, List.of()); }
        @Override public Set<String> withFiles(Collection<String> ids) {
            return ids.stream().filter(id -> !byPublication.getOrDefault(id, List.of()).isEmpty()).collect(Collectors.toSet());
        }
        @Override public boolean add(String publicationId, PublicationFile file) { throw new UnsupportedOperationException(); }
        @Override public boolean remove(String publicationId, String path) { throw new UnsupportedOperationException(); }
    }

    static final class Metrics implements MetricsRepository {
        final Map<String, MetricsEntry> byPublication = new LinkedHashMap<>();

        @Override public Optional<MetricsEntry> find(String publicationId) { return Optional.ofNullable(byPublication.get(publicationId)); }
        @Override public List<MetricsEntry> all() { return List.copyOf(byPublication.values()); }
        @Override public void save(MetricsEntry metrics) { throw new UnsupportedOperationException(); }
    }

    private final Publications publications = new Publications();
    private final Files files = new Files();
    private final InMemoryJobs jobs = new InMemoryJobs();
    private final Metrics metrics = new Metrics();
    private final PubloraService publora = mock(PubloraService.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final PublicationInsights insights = mock(PublicationInsights.class);
    private final List<PublishRoute> routes = new ArrayList<>();
    private Duration margin = Duration.ofMinutes(30);
    private Duration tiktokMargin = Duration.ofHours(8);

    private PublishingQueriesService service() {
        return new PublishingQueriesService(publications, files, jobs, List.copyOf(routes), metrics, publora, promotions, insights,
                FixedMargin.of(margin, tiktokMargin));
    }

    private Publication pub(String id, String promotion, Platform platform, String local, PublicationStatus status) {
        return pub(id, promotion, platform, local, status, null);
    }

    private Publication pub(String id, String promotion, Platform platform, String local, PublicationStatus status, String flag) {
        LocalDateTime when = LocalDateTime.parse(local);
        Publication p = Publication.builder().id(id).promotionId(promotion).platform(platform).type("Reel").title("Título " + id)
                .scheduledOn(when.toLocalDate()).scheduledTime(when.toLocalTime()).status(status).caption("Texto " + id).flag(flag)
                .confirmation(status == PublicationStatus.PUBLISHED ? "Vista" : null).build();
        publications.byId.put(id, p);
        return p;
    }

    private static Instant madrid(String local) { return LocalDateTime.parse(local).atZone(MADRID).toInstant(); }

    // ------------------------------------------------------------------ Publicaciones sin vía de Publora

    @Test
    void publicationsOnTheirWayInTheDatesThatPubloraCannotPublishAreListed() {
        pub("ok", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.APPROVED);
        pub("no-key", "promo", Platform.TIKTOK, "2026-12-11T10:00", PublicationStatus.DRAFT);
        pub("first-day", "promo", Platform.INSTAGRAM, "2026-12-08T10:00", PublicationStatus.IN_REVIEW);
        pub("last-day", "promo", Platform.INSTAGRAM, "2026-12-15T23:00", PublicationStatus.IN_PRODUCTION);
        when(publora.gap("brand", Platform.INSTAGRAM)).thenReturn(PubloraConnection.Gap.NONE);
        when(publora.gap("brand", Platform.TIKTOK)).thenReturn(PubloraConnection.Gap.NO_ACCOUNT);

        List<Unroutable> result = service().withoutPubloraRoute(LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 15), id -> "brand");

        assertThat(result).containsExactly(new Unroutable("promo", LocalDate.of(2026, 12, 11), "TikTok", PubloraConnection.Gap.NO_ACCOUNT));
    }

    @Test
    void theDatesOfThePubloraGapCheckAreInclusiveAndOnlyPublicationsOnTheirWayCount() {
        when(publora.gap(anyString(), any())).thenReturn(PubloraConnection.Gap.NO_KEY);
        pub("before", "promo", Platform.INSTAGRAM, "2026-12-07T23:59", PublicationStatus.APPROVED);
        pub("from", "promo", Platform.INSTAGRAM, "2026-12-08T00:00", PublicationStatus.APPROVED);
        pub("to", "promo", Platform.INSTAGRAM, "2026-12-15T23:59", PublicationStatus.APPROVED);
        pub("after", "promo", Platform.INSTAGRAM, "2026-12-16T00:00", PublicationStatus.APPROVED);
        for (PublicationStatus status : PublicationStatus.values()) {
            boolean onTheWay = List.of(PublicationStatus.IN_PRODUCTION, PublicationStatus.DRAFT, PublicationStatus.IN_REVIEW, PublicationStatus.APPROVED)
                    .contains(status);
            if (!onTheWay) pub("status-" + status.name(), "promo", Platform.INSTAGRAM, "2026-12-10T10:00", status);
        }

        List<Unroutable> result = service().withoutPubloraRoute(LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 15), id -> "brand");

        assertThat(result).extracting(Unroutable::scheduledOn).containsExactly(LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 15));
    }

    @Test
    void aPublicationOfAPromotionWithoutABrandIsSkippedAndTheGapIsAskedOncePerBrandAndNetwork() {
        when(publora.gap(anyString(), any())).thenReturn(PubloraConnection.Gap.DISMISSED);
        pub("a1", "promo-a", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.APPROVED);
        pub("a2", "promo-a", Platform.INSTAGRAM, "2026-12-11T10:00", PublicationStatus.APPROVED);
        pub("a3", "promo-a", Platform.TIKTOK, "2026-12-11T10:00", PublicationStatus.APPROVED);
        pub("b1", "promo-b", Platform.INSTAGRAM, "2026-12-11T10:00", PublicationStatus.APPROVED);
        pub("none", "promo-none", Platform.INSTAGRAM, "2026-12-11T10:00", PublicationStatus.APPROVED);
        Function<String, String> brandOf = id -> switch (id) {
            case "promo-a" -> "ba";
            case "promo-b" -> "bb";
            default -> null;
        };

        List<Unroutable> result = service().withoutPubloraRoute(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), brandOf);

        assertThat(result).hasSize(4).extracting(Unroutable::platform).containsExactly("Instagram", "Instagram", "TikTok", "Instagram");
        assertThat(result).allSatisfy(u -> assertThat(u.gap()).isEqualTo(PubloraConnection.Gap.DISMISSED));
        verify(publora, times(1)).gap("ba", Platform.INSTAGRAM);
        verify(publora, times(1)).gap("ba", Platform.TIKTOK);
        verify(publora, times(1)).gap("bb", Platform.INSTAGRAM);
        verify(publora, times(3)).gap(anyString(), any());
    }

    // ------------------------------------------------------------------ Sin margen

    @Test
    void publicationsOnTheirWayWithoutTheirMarginLeftAreListedByTime() {
        pub("late", "promo", Platform.INSTAGRAM, "2026-12-01T11:20", PublicationStatus.APPROVED);
        pub("early", "promo", Platform.INSTAGRAM, "2026-11-30T08:00", PublicationStatus.DRAFT);
        pub("exact", "promo", Platform.INSTAGRAM, "2026-12-01T11:30", PublicationStatus.APPROVED);
        pub("tiktok", "promo", Platform.TIKTOK, "2026-12-01T18:59", PublicationStatus.IN_REVIEW);
        pub("tiktok-ok", "promo", Platform.TIKTOK, "2026-12-01T19:00", PublicationStatus.IN_PRODUCTION);
        pub("scheduled", "promo", Platform.INSTAGRAM, "2026-12-01T11:10", PublicationStatus.SCHEDULED);
        pub("error", "promo", Platform.INSTAGRAM, "2026-12-01T11:10", PublicationStatus.PUBLISH_ERROR);

        List<WithoutMargin> result = service().withoutMargin(NOW);

        // 11:00 + 30 min = 11:30 (las 11:30 justas no); en TikTok, 11:00 + 8 h = 19:00 (las 19:00 justas no)
        assertThat(result).extracting(WithoutMargin::publicationId).containsExactly("early", "late", "tiktok");
        assertThat(result.get(1)).isEqualTo(new WithoutMargin("promo", "late", "Título late", madrid("2026-12-01T11:20"), "INSTAGRAM"));
        assertThat(result.get(2).platform()).isEqualTo("TIKTOK");
    }

    @Test
    void approvedPublicationsNobodyScheduledAreListedByTheirDeadlineWhileThereIsStillTime() {
        // Son las 11:00. Plazo para programar: Instagram, 30 min antes de su hora; TikTok, 8 h antes
        pub("late", "promo", Platform.INSTAGRAM, "2026-12-01T11:29", PublicationStatus.APPROVED);
        pub("just", "promo", Platform.INSTAGRAM, "2026-12-01T11:30", PublicationStatus.APPROVED);
        pub("instagram", "promo", Platform.INSTAGRAM, "2026-12-02T11:29", PublicationStatus.APPROVED);
        pub("day", "promo", Platform.INSTAGRAM, "2026-12-02T11:30", PublicationStatus.APPROVED);
        pub("tiktok", "promo", Platform.TIKTOK, "2026-12-02T18:00", PublicationStatus.APPROVED);
        pub("scheduled", "promo", Platform.INSTAGRAM, "2026-12-01T20:00", PublicationStatus.SCHEDULED);
        pub("review", "promo", Platform.INSTAGRAM, "2026-12-01T20:00", PublicationStatus.IN_REVIEW);

        var result = service().approvedNotScheduled(NOW, java.time.Duration.ofHours(24));

        assertThat(result).extracting(com.socialhub.publishing.PublishingQueries.NotScheduled::publicationId)
                .containsExactly("just", "tiktok", "instagram");
        assertThat(result.get(1)).isEqualTo(new com.socialhub.publishing.PublishingQueries.NotScheduled("promo", "tiktok",
                "Título tiktok", madrid("2026-12-02T18:00"), madrid("2026-12-02T10:00")));
    }

    // ------------------------------------------------------------------ Duplicados

    @Test
    void duplicateGroupsAreOnlyShownWhileSomePublicationCanStillBeDiscarded() {
        Publication a = pub("a", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.APPROVED);
        Publication b = pub("b", "promo", Platform.INSTAGRAM, "2026-12-10T18:00", PublicationStatus.PUBLISHED);
        Publication c = pub("c", "promo", Platform.TIKTOK, "2026-12-12T10:00", PublicationStatus.PUBLISHED);
        Publication d = pub("d", "promo", Platform.TIKTOK, "2026-12-12T18:00", PublicationStatus.PUBLISHED);
        // El mismo título y tipo el mismo día en la misma marca y red
        publications.byId.put("b", Publication.builder().id("b").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("Título a")
                .scheduledOn(b.getScheduledOn()).scheduledTime(b.getScheduledTime()).status(PublicationStatus.PUBLISHED).confirmation("Vista")
                .caption("Otro").build());
        publications.byId.put("d", Publication.builder().id("d").promotionId("promo").platform(Platform.TIKTOK).type("Reel").title("Título c")
                .scheduledOn(d.getScheduledOn()).scheduledTime(d.getScheduledTime()).status(PublicationStatus.PUBLISHED).confirmation("Vista")
                .caption("Y otro").build());
        when(insights.publicationsRead()).thenReturn(publications.findAll());
        when(insights.brandsRead()).thenReturn(Map.of("promo", "brand"));

        List<DuplicateGroup> groups = service().duplicateGroups();

        assertThat(PublicationStatus.PUBLISHED.canMoveTo(PublicationStatus.CANCELLED)).isFalse();
        assertThat(PublicationStatus.APPROVED.canMoveTo(PublicationStatus.CANCELLED)).isTrue();
        // Solo el de «a» y «b» (una aprobada); el de «c» y «d» ya está todo publicado
        assertThat(groups).containsExactly(new DuplicateGroup("promo", "Título a", LocalDate.of(2026, 12, 10), "Instagram", true, List.of("a", "b")));
    }

    @Test
    void theNetworkAndTheReasonOfADuplicateGroupAreReported() {
        publications.byId.put("x", Publication.builder().id("x").promotionId("promo").platform(Platform.TIKTOK).type("Reel").title("Uno")
                .scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.of(9, 0)).status(PublicationStatus.DRAFT).caption("Mismo texto").build());
        publications.byId.put("y", Publication.builder().id("y").promotionId("promo").platform(Platform.TIKTOK).type("Reel").title("Dos")
                .scheduledOn(LocalDate.of(2026, 12, 20)).scheduledTime(LocalTime.of(9, 0)).status(PublicationStatus.DRAFT).caption("mismo texto").build());
        when(insights.publicationsRead()).thenReturn(publications.findAll());
        when(insights.brandsRead()).thenReturn(Map.of("promo", "brand"));

        assertThat(service().duplicateGroups()).containsExactly(
                new DuplicateGroup("promo", "Uno", LocalDate.of(2026, 12, 20), "TikTok", false, List.of("x", "y")));
    }

    // ------------------------------------------------------------------ Delegaciones y búsquedas simples

    @Test
    void theInsightsAreTheOnesOfTheInsightsComponent() {
        Map<String, Insight> all = Map.of();
        when(insights.all()).thenReturn(all);

        assertThat(service().insights()).isSameAs(all);
    }

    @Test
    void theNextFreeSlotIsTheProposalForThatPublicationAndAnUnknownOneIsNotFound() {
        Publication p = pub("a", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.APPROVED);
        SlotProposal proposal = mock(SlotProposal.class);
        when(insights.proposal(p)).thenReturn(proposal);

        assertThat(service().nextFreeSlot("a")).isSameAs(proposal);
        assertThatThrownBy(() -> service().nextFreeSlot("nada")).isInstanceOf(NotFoundException.class).hasMessage("No existe la publicación nada");
    }

    @Test
    void theMetricsOfAPublicationAreReadOnlyIfItExists() {
        pub("a", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.PUBLISHED);
        MetricsEntry entry = new MetricsEntry("a", MetricsStatus.DONE, null, 1, NOW, NOW, 10L, 5L, 2L, 1L, 0L, 0L, null);
        metrics.byPublication.put("a", entry);

        assertThat(service().metrics("a")).contains(entry);
        assertThatThrownBy(() -> service().metrics("nada")).isInstanceOf(NotFoundException.class).hasMessage("No existe la publicación nada");
        pub("b", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.PUBLISHED);
        assertThat(service().metrics("b")).isEmpty();
    }

    @Test
    void theMetricsOfAPromotionOnlyUseItsOwnPublicationsAndNeedTheBrandToExist() {
        pub("mine", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.PUBLISHED);
        pub("pending", "promo", Platform.INSTAGRAM, "2026-12-10T12:00", PublicationStatus.PUBLISHED);
        pub("theirs", "other", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.PUBLISHED);
        metrics.byPublication.put("mine", new MetricsEntry("mine", MetricsStatus.DONE, null, 1, NOW, NOW, 10L, 5L, 2L, 1L, 0L, 0L, null));
        metrics.byPublication.put("theirs", new MetricsEntry("theirs", MetricsStatus.DONE, null, 1, NOW, NOW, 99L, 9L, 9L, 9L, 9L, 9L, null));

        PromotionMetricsReport report = service().promotionMetrics("promo");

        verify(promotions).brandOf("promo");
        assertThat(report.measured()).isEqualTo(1);
        assertThat(report.pending()).isEqualTo(1);
        assertThat(report.byNetwork().getLast().sums().views()).isEqualTo(10L);

        when(promotions.brandOf("nada")).thenThrow(new NotFoundException("No existe la promoción nada"));
        assertThatThrownBy(() -> service().promotionMetrics("nada")).isInstanceOf(NotFoundException.class);
    }

    @Test
    void theJobOfAPublicationIsReadOnlyIfItExists() {
        pub("a", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.SCHEDULED);
        PublishJob job = PublishJob.start("a", NOW, 0);
        jobs.put(job);

        assertThat(service().publishJob("a")).get().extracting(PublishJob::getPublicationId).isEqualTo("a");
        assertThat(service().publishJob("a").orElseThrow()).isNotSameAs(job);
        assertThatThrownBy(() -> service().publishJob("nada")).isInstanceOf(NotFoundException.class).hasMessage("No existe la publicación nada");
        pub("b", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.SCHEDULED);
        assertThat(service().publishJob("b")).isEmpty();
    }

    @Test
    void theRoutesAreListedByTheirOrderWithTheirLabelAndWhetherTheyAreConfigured() {
        PublishRoute publora = route(PublishRouteId.PUBLORA, false);
        PublishRoute official = route(PublishRouteId.OFFICIAL, true);
        PublishRoute publer = route(PublishRouteId.PUBLER, true);
        routes.addAll(List.of(publora, official, publer));

        assertThat(service().routes()).extracting(r -> r.id() + "/" + r.label() + "/" + r.configured())
                .containsExactly("OFFICIAL/API oficial/true", "PUBLER/Publer/true", "PUBLORA/Publora/false");
    }

    private static PublishRoute route(PublishRouteId id, boolean configured) {
        PublishRoute route = mock(PublishRoute.class);
        when(route.id()).thenReturn(id);
        when(route.configured()).thenReturn(configured);
        return route;
    }

    @Test
    void listingAndSearchingGoStraightToTheRepository() {
        Publication p = pub("a", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.APPROVED);
        PublicationFilter filter = new PublicationFilter("promo", Set.of(), null, null, null, null);
        publications.page = new PublicationPage(List.of(p), 5, 10, 11);
        publications.counts = Map.of("promo", 3L);
        Publication.StatusChange change = new Publication.StatusChange(NOW, PublicationStatus.DRAFT, PublicationStatus.APPROVED, "Raúl", null);
        publications.history.put("a", List.of(change));

        PublishingQueriesService service = service();

        assertThat(service.page(filter, 5, 10)).isSameAs(publications.page);
        assertThat(publications.finds.getFirst()).containsExactly(filter, 5L, 10);
        assertThat(service.all()).containsExactly(p);
        assertThat(service.proposalCounts()).isSameAs(publications.counts);
        assertThat(publications.countAsked).containsExactly(PublicationStatus.PROPOSAL);
        assertThat(service.find("a")).contains(p);
        assertThat(service.find("nada")).isEmpty();
        assertThat(service.statusHistory("a")).containsExactly(change);
        assertThatThrownBy(() -> service.statusHistory("nada")).isInstanceOf(NotFoundException.class).hasMessage("No existe la publicación nada");
    }

    @Test
    void theNetworkOfEachPublicationIsGivenInTheOrderAskedAndMissingOnesAreLeftOut() {
        pub("a", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.APPROVED);
        pub("b", "promo", Platform.TIKTOK, "2026-12-10T10:00", PublicationStatus.APPROVED);

        Map<String, Network> networks = service().networks(List.of("b", "nada", "a"));

        assertThat(networks).containsExactly(Map.entry("b", Network.TIKTOK), Map.entry("a", Network.INSTAGRAM));
    }

    @Test
    void aPublicationBelongsToAPromotionOnlyIfItExistsAndIsOfThatPromotion() {
        pub("a", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.APPROVED);

        assertThat(service().belongsTo("promo", "a")).isTrue();
        assertThat(service().belongsTo("other", "a")).isFalse();
        assertThat(service().belongsTo("promo", "nada")).isFalse();
    }

    @Test
    void theFilesOfAPublicationAreReadOnlyIfItExists() {
        pub("a", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.APPROVED);
        PublicationFile file = new PublicationFile("a.png", PublicationFile.Origin.values()[0], NOW, null, null);
        files.byPublication.put("a", List.of(file));

        assertThat(service().files("a")).containsExactly(file);
        assertThatThrownBy(() -> service().files("nada")).isInstanceOf(NotFoundException.class).hasMessage("No existe la publicación nada");
    }

    @Test
    void thePublicationsBetweenTwoDatesAreAskedWithThatFilterAndTheBiggestPage() {
        Publication p = pub("a", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.APPROVED);
        publications.page = new PublicationPage(List.of(p), 0, 500, 1);

        List<Publication> result = service().between("promo", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));

        assertThat(result).containsExactly(p);
        assertThat(publications.finds.getFirst()).containsExactly(
                new PublicationFilter("promo", Set.of(), null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), null), 0L, 500);
    }

    // ------------------------------------------------------------------ Datos para los encargos a Claude

    @Test
    void theApprovedOnesForTheSpecLeaveOutIdeasProposalsAndCancelledAndNeverCarryTheInternalNote() {
        for (PublicationStatus status : PublicationStatus.values()) {
            Publication p = pub("s-" + status.name(), "promo", Platform.INSTAGRAM, "2026-12-10T10:00", status);
            publications.byId.put(p.getId(), withNote(p, "nota interna"));
        }
        publications.page = new PublicationPage(List.copyOf(publications.byId.values()), 0, 500, publications.byId.size());

        List<Map<String, Object>> result = service().approvedForAi("promo", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));

        assertThat(result).extracting(m -> m.get("status")).doesNotContain("IDEA", "PROPOSAL", "CANCELLED")
                .contains("APPROVED", "SCHEDULED", "PUBLISHED", "DRAFT");
        assertThat(result).hasSize(PublicationStatus.values().length - 3).allSatisfy(m -> assertThat(m).doesNotContainKey("note"));
    }

    @Test
    void theDataForAnOrderByIdSkipsMissingAndCancelledOnesAndLeavesTheInternalNoteOut() {
        Publication a = withNote(pub("a", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.APPROVED), "para mí");
        publications.byId.put("a", a);
        pub("c", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.CANCELLED);

        List<Map<String, Object>> result = service().forAi(List.of("c", "nada", "a"));

        assertThat(result).hasSize(1);
        assertThat(result.getFirst()).containsEntry("id", "a").doesNotContainKey("note");
    }

    @Test
    void theDataForAWeekKeepsTheInternalNoteAndEveryStatus() {
        Publication a = withNote(pub("a", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.CANCELLED), "para mí");
        publications.byId.put("a", a);
        publications.page = new PublicationPage(List.of(a), 0, 500, 1);

        List<Map<String, Object>> result = service().forAi("promo", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));

        assertThat(result).hasSize(1);
        assertThat(result.getFirst()).containsEntry("note", "para mí").containsEntry("status", "CANCELLED");
    }

    private static Publication withNote(Publication p, String note) {
        return Publication.builder().id(p.getId()).promotionId(p.getPromotionId()).platform(p.getPlatform()).type(p.getType()).title(p.getTitle())
                .scheduledOn(p.getScheduledOn()).scheduledTime(p.getScheduledTime()).status(p.getStatus()).confirmation(p.getConfirmation())
                .caption(p.getCaption()).note(note).build();
    }

    @Test
    void thePublicationAsDataCarriesTheMandatoryFieldsAndOnlyTheOptionalOnesThatExist() {
        Publication bare = Publication.builder().id("bare").promotionId("promo").platform(Platform.TIKTOK).type("Carrusel").title("Sin más")
                .scheduledOn(LocalDate.of(2026, 12, 10)).scheduledTime(LocalTime.of(9, 30)).status(PublicationStatus.DRAFT).build();
        Publication full = Publication.builder().id("full").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("Todo")
                .scheduledOn(LocalDate.of(2026, 12, 11)).scheduledTime(LocalTime.of(18, 5)).status(PublicationStatus.PUBLISHED)
                .note("nota").flag("aviso").confirmation("Vista").caption("Texto").hashtags("#a #b").build();

        Map<String, Object> bareData = PublishingQueriesService.forAiWithNote(bare);
        Map<String, Object> fullData = PublishingQueriesService.forAiWithNote(full);

        assertThat(bareData).containsOnly(Map.entry("id", "bare"), Map.entry("platform", "TIKTOK"), Map.entry("type", "Carrusel"),
                Map.entry("title", "Sin más"), Map.entry("scheduled_on", "2026-12-10"), Map.entry("scheduled_time", "09:30"),
                Map.entry("status", "DRAFT"));
        assertThat(fullData).containsOnly(Map.entry("id", "full"), Map.entry("platform", "INSTAGRAM"), Map.entry("type", "Reel"),
                Map.entry("title", "Todo"), Map.entry("scheduled_on", "2026-12-11"), Map.entry("scheduled_time", "18:05"),
                Map.entry("status", "PUBLISHED"), Map.entry("note", "nota"), Map.entry("flag", "aviso"), Map.entry("confirmation", "Vista"),
                Map.entry("caption", "Texto"), Map.entry("hashtags", "#a #b"));
        assertThat(PublishingQueriesService.forAi(full)).doesNotContainKey("note").containsKey("flag");
    }

    @Test
    void aPublicationWithSoundCarriesItAsInternalDataThatIsNotPublicText() {
        Publication quiet = Publication.builder().id("q").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("T")
                .scheduledOn(LocalDate.of(2026, 12, 10)).scheduledTime(LocalTime.of(9, 0)).status(PublicationStatus.DRAFT)
                .sound(new PublicationSound(PublicationSound.Mode.NONE, null)).build();
        Publication withTrack = Publication.builder().id("t").promotionId("promo").platform(Platform.INSTAGRAM).type("Reel").title("T")
                .scheduledOn(LocalDate.of(2026, 12, 10)).scheduledTime(LocalTime.of(9, 0)).status(PublicationStatus.DRAFT)
                .sound(new PublicationSound(PublicationSound.Mode.LITOQUES_TRACK, "Canción uno")).build();

        assertThat(PublishingQueriesService.forAiWithNote(quiet)).doesNotContainKey("sound");
        assertThat(PublishingQueriesService.forAiWithNote(withTrack)).containsEntry("sound",
                Map.of("mode", "litoques_track", "track", "Canción uno", "public_text", false, "note", PublishingQueriesService.SOUND_NOTE));
    }

    // ------------------------------------------------------------------ Contenido pendiente y primera hora

    @Test
    void theOnesInProductionWithoutFilesAreListedByTime() {
        pub("late", "promo", Platform.INSTAGRAM, "2026-12-12T10:00", PublicationStatus.IN_PRODUCTION);
        pub("early", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.IN_PRODUCTION);
        pub("with-files", "promo", Platform.INSTAGRAM, "2026-12-11T10:00", PublicationStatus.IN_PRODUCTION);
        pub("draft", "promo", Platform.INSTAGRAM, "2026-12-09T10:00", PublicationStatus.DRAFT);
        pub("elsewhere", "other", Platform.INSTAGRAM, "2026-12-08T10:00", PublicationStatus.IN_PRODUCTION);
        files.byPublication.put("with-files", List.of(new PublicationFile("a.png", PublicationFile.Origin.values()[0], NOW, null, null)));

        assertThat(service().awaitingContent("promo")).containsExactly(
                new com.socialhub.publishing.PublishingQueries.AwaitingContent("early", "Título early", madrid("2026-12-10T10:00")),
                new com.socialhub.publishing.PublishingQueries.AwaitingContent("late", "Título late", madrid("2026-12-12T10:00")));
    }

    @Test
    void theEarliestTimeSkipsMissingAndCancelledPublications() {
        pub("a", "promo", Platform.INSTAGRAM, "2026-12-12T10:00", PublicationStatus.APPROVED);
        pub("b", "promo", Platform.INSTAGRAM, "2026-12-11T10:00", PublicationStatus.APPROVED);
        pub("c", "promo", Platform.INSTAGRAM, "2026-12-01T10:00", PublicationStatus.CANCELLED);

        assertThat(service().earliestScheduled(List.of("a", "nada", "b", "c"))).contains(madrid("2026-12-11T10:00"));
        assertThat(service().earliestScheduled(List.of("c", "nada"))).isEmpty();
        assertThat(service().earliestScheduled(List.of())).isEmpty();
    }

    // ------------------------------------------------------------------ Avisos de «Necesita atención»

    private void nothingElseToRead() {
        when(insights.publicationsRead()).thenReturn(publications.findAll());
        when(insights.brandsRead()).thenReturn(Map.of("promo", "brand", "other", "brand-b"));
        when(insights.all()).thenReturn(Map.of());
    }

    private PublishJob job(String publicationId, PublishJob.Status status, String error, String manualFile) {
        PublishJob job = new PublishJob(publicationId, status, 0, "Publer", null, List.of(), null, null, null, 1, error, manualFile, null, null,
                List.of(), NOW, NOW, 0);
        jobs.put(job);
        return job;
    }

    @Test
    void aJobForHandPublishingGivesAnAlertWithItsReadmeAndTheOfficialReasonIfThereIsOne() {
        pub("plain", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.APPROVED);
        pub("official", "promo", Platform.INSTAGRAM, "2026-12-10T11:00", PublicationStatus.APPROVED, PublishingEngine.OFFICIAL_FLAG + "sin permiso");
        pub("other-flag", "promo", Platform.INSTAGRAM, "2026-12-10T12:00", PublicationStatus.APPROVED, "algo suelto");
        job("plain", PublishJob.Status.MANUAL, null, "G:/leeme-plain.txt");
        job("official", PublishJob.Status.MANUAL, null, "G:/leeme-official.txt");
        job("other-flag", PublishJob.Status.MANUAL, null, "G:/leeme-otro.txt");
        job("gone", PublishJob.Status.MANUAL, null, "G:/nada.txt");
        nothingElseToRead();

        List<PublishAlert> alerts = service().publishAlerts();

        assertThat(alerts).containsExactlyInAnyOrder(
                new PublishAlert("plain", false, "Publicar a mano: Título plain", "Ninguna vía pudo programarla a tiempo. LEEME: G:/leeme-plain.txt"),
                new PublishAlert("official", false, "Publicar a mano: Título official",
                        "Ninguna vía pudo programarla a tiempo. LEEME: G:/leeme-official.txt · " + PublishingEngine.OFFICIAL_FLAG + "sin permiso"),
                new PublishAlert("other-flag", false, "Publicar a mano: Título other-flag",
                        "Ninguna vía pudo programarla a tiempo. LEEME: G:/leeme-otro.txt"));
    }

    @Test
    void aFailedJobOfAPublicationWithAPublishErrorGivesTheMostUsefulDetail() {
        pub("doubt", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.PUBLISH_ERROR, PublishingEngine.DOUBT_FLAG + "mira en Instagram");
        pub("official", "promo", Platform.INSTAGRAM, "2026-12-10T11:00", PublicationStatus.PUBLISH_ERROR, PublishingEngine.OFFICIAL_FLAG + "cuota");
        pub("error", "promo", Platform.INSTAGRAM, "2026-12-10T12:00", PublicationStatus.PUBLISH_ERROR, "Error de publicación: x");
        pub("no-error", "promo", Platform.INSTAGRAM, "2026-12-10T13:00", PublicationStatus.PUBLISH_ERROR);
        pub("not-in-error", "promo", Platform.INSTAGRAM, "2026-12-10T14:00", PublicationStatus.APPROVED);
        job("doubt", PublishJob.Status.FAILED, "ignorado", null);
        job("official", PublishJob.Status.FAILED, "ignorado", null);
        job("error", PublishJob.Status.FAILED, "Tiempo agotado", null);
        job("no-error", PublishJob.Status.FAILED, null, null);
        job("not-in-error", PublishJob.Status.FAILED, "no sale", null);
        nothingElseToRead();

        List<PublishAlert> alerts = service().publishAlerts();

        assertThat(alerts).contains(
                new PublishAlert("doubt", true, "Revisar antes de reintentar: Título doubt", PublishingEngine.DOUBT_FLAG + "mira en Instagram"),
                new PublishAlert("official", true, "Error de publicación: Título official", PublishingEngine.OFFICIAL_FLAG + "cuota"),
                new PublishAlert("error", true, "Error de publicación: Título error", "Tiempo agotado"),
                new PublishAlert("no-error", true, "Error de publicación: Título no-error", "Revisa la publicación"));
        assertThat(alerts).extracting(PublishAlert::publicationId).doesNotContain("not-in-error");
    }

    @Test
    void flaggedPublicationsGiveTheirOwnAlertAccordingToTheirFlag() {
        pub("late", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.SCHEDULED, PublishingEngine.LATE_FLAG + "x");
        pub("still", "promo", Platform.INSTAGRAM, "2026-12-11T10:00", PublicationStatus.SCHEDULED, PublishingEngine.STILL_SCHEDULED + "Publer: bórrala");
        pub("lost", "promo", Platform.INSTAGRAM, "2026-12-12T10:00", PublicationStatus.SCHEDULED, PublishingEngine.NOT_FOUND_FLAG);
        pub("removal", "promo", Platform.INSTAGRAM, "2026-12-13T10:00", PublicationStatus.CANCELLED, PublishingEngine.PENDING_REMOVAL_FLAG);
        pub("doubt", "promo", Platform.INSTAGRAM, "2026-12-14T10:00", PublicationStatus.PUBLISH_ERROR, PublishingEngine.DOUBT_FLAG + "duda");
        pub("official", "promo", Platform.INSTAGRAM, "2026-12-15T10:00", PublicationStatus.APPROVED, PublishingEngine.OFFICIAL_FLAG + "no pudo");
        pub("official-cancelled", "promo", Platform.INSTAGRAM, "2026-12-16T10:00", PublicationStatus.CANCELLED, PublishingEngine.OFFICIAL_FLAG + "no pudo");
        pub("delay", "promo", Platform.INSTAGRAM, "2026-12-17T10:00", PublicationStatus.PUBLISHED, PublishingEngine.DELAY_FLAG + "salió tarde");
        pub("attached", "promo", Platform.INSTAGRAM, "2026-12-18T10:00", PublicationStatus.SCHEDULED, PublishingEngine.SOUND_ATTACHED_FLAG);
        pub("sound", "promo", Platform.INSTAGRAM, "2026-12-19T10:00", PublicationStatus.DRAFT, "Revisa: " + PublishingEngine.SOUND_FLAG + " del reel");
        pub("other", "promo", Platform.INSTAGRAM, "2026-12-20T10:00", PublicationStatus.DRAFT, "un aviso cualquiera");
        pub("no-flag", "promo", Platform.INSTAGRAM, "2026-12-21T10:00", PublicationStatus.DRAFT);
        nothingElseToRead();

        List<PublishAlert> alerts = service().publishAlerts();

        assertThat(alerts).containsExactly(
                new PublishAlert("late", false, "Revisa la programación: Título late", PublishingEngine.LATE_FLAG + "x"),
                new PublishAlert("still", false, "Revisa la programación: Título still", PublishingEngine.STILL_SCHEDULED + "Publer: bórrala"),
                new PublishAlert("lost", false, "Revisa la programación: Título lost", PublishingEngine.NOT_FOUND_FLAG),
                new PublishAlert("removal", false, "Pendiente de borrar en Publer: Título removal", PublishingEngine.PENDING_REMOVAL_FLAG),
                new PublishAlert("doubt", true, "Revisar antes de reintentar: Título doubt", PublishingEngine.DOUBT_FLAG + "duda"),
                new PublishAlert("official", false, "La API oficial de Instagram no pudo: Título official", PublishingEngine.OFFICIAL_FLAG + "no pudo"),
                new PublishAlert("delay", false, "Publicada con retraso: Título delay", PublishingEngine.DELAY_FLAG + "salió tarde"),
                new PublishAlert("attached", false, "Comprueba el sonido: Título attached", PublishingEngine.SOUND_ATTACHED_FLAG),
                new PublishAlert("sound", false, "Falta elegir el sonido: Título sound", "Revisa: " + PublishingEngine.SOUND_FLAG + " del reel"));
    }

    @Test
    void aPublicationAlreadyAlertedThroughItsJobIsNotAlertedAgainByItsFlag() {
        pub("a", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.PUBLISH_ERROR, PublishingEngine.DOUBT_FLAG + "duda");
        job("a", PublishJob.Status.FAILED, null, null);
        nothingElseToRead();

        assertThat(service().publishAlerts()).hasSize(1);
    }

    @Test
    void twoScheduledPublicationsOfTheSameBrandAndNetworkCloserThanHalfAnHourWarnAboutTheLaterOne() {
        pub("p1", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.SCHEDULED);
        pub("p2", "promo", Platform.INSTAGRAM, "2026-12-10T10:20", PublicationStatus.SCHEDULED);
        pub("p3", "promo", Platform.INSTAGRAM, "2026-12-10T10:40", PublicationStatus.SCHEDULED);
        pub("p4", "promo", Platform.INSTAGRAM, "2026-12-10T11:10", PublicationStatus.SCHEDULED);
        pub("tiktok", "promo", Platform.TIKTOK, "2026-12-10T10:10", PublicationStatus.SCHEDULED);
        pub("other-brand", "other", Platform.INSTAGRAM, "2026-12-10T10:10", PublicationStatus.SCHEDULED);
        pub("not-scheduled", "promo", Platform.INSTAGRAM, "2026-12-10T10:05", PublicationStatus.APPROVED);
        // Insertadas al revés para comprobar que se ordenan por hora
        List<Publication> reversed = new ArrayList<>(publications.findAll());
        java.util.Collections.reverse(reversed);
        when(insights.publicationsRead()).thenReturn(reversed);
        when(insights.brandsRead()).thenReturn(Map.of("promo", "brand", "other", "brand-b"));
        when(insights.all()).thenReturn(Map.of());

        List<PublishAlert> alerts = service().publishAlerts();

        String detailOf2 = "Está a menos de 30 minutos de «Título p1», ya programada en la misma marca y red. "
                + "Ninguna se mueve sola: pasa una a «Aprobada» y reprográmala.";
        String detailOf3 = detailOf2.replace("Título p1", "Título p2");
        // «p4» queda a 30 minutos justos de «p3»: no choca
        assertThat(alerts).containsExactlyInAnyOrder(new PublishAlert("p2", false, "Choque de horario: Título p2", detailOf2),
                new PublishAlert("p3", false, "Choque de horario: Título p3", detailOf3));
    }

    @Test
    void aClashIsNotAddedForAPublicationThatAlreadyHasAnAlert() {
        pub("p1", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.SCHEDULED);
        pub("p2", "promo", Platform.INSTAGRAM, "2026-12-10T10:10", PublicationStatus.SCHEDULED, PublishingEngine.NOT_FOUND_FLAG);
        nothingElseToRead();

        List<PublishAlert> alerts = service().publishAlerts();

        assertThat(alerts).containsExactly(new PublishAlert("p2", false, "Revisa la programación: Título p2", PublishingEngine.NOT_FOUND_FLAG));
    }

    @Test
    void thePublicationsWhoseOutcomeFailedOrWasDelayedAreAlertedIfTheyHaveNoAlertYet() {
        pub("failed", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.SCHEDULED);
        pub("delayed", "promo", Platform.INSTAGRAM, "2026-12-10T12:00", PublicationStatus.SCHEDULED);
        pub("published-late", "promo", Platform.INSTAGRAM, "2026-12-10T14:00", PublicationStatus.PUBLISHED);
        pub("fine", "promo", Platform.INSTAGRAM, "2026-12-10T16:00", PublicationStatus.SCHEDULED);
        pub("already", "promo", Platform.INSTAGRAM, "2026-12-10T18:00", PublicationStatus.SCHEDULED, PublishingEngine.NOT_FOUND_FLAG);
        pub("cancelled", "promo", Platform.INSTAGRAM, "2026-12-10T20:00", PublicationStatus.CANCELLED);
        when(insights.publicationsRead()).thenReturn(publications.findAll());
        when(insights.brandsRead()).thenReturn(Map.of("promo", "brand"));
        Map<String, Insight> all = new LinkedHashMap<>();
        all.put("failed", insight(new PublicationOutcome(Result.FAILED, null, null, "Publer", null, "Se cayó", "Reprográmala")));
        all.put("delayed", insight(new PublicationOutcome(Result.DELAYED, null, null, "Publer", null, "Va tarde", "Muévela")));
        all.put("published-late", insight(new PublicationOutcome(Result.DELAYED, NOW, PublicationOutcome.AtSource.CALENDAR, "Publer", null,
                "Salió tarde", "Nada")));
        all.put("fine", insight(new PublicationOutcome(Result.PENDING, null, null, "Publer", null, null, null)));
        all.put("already", insight(new PublicationOutcome(Result.FAILED, null, null, "Publer", null, "Otra vez", "Mira")));
        all.put("cancelled", new Insight(Optional.empty(), List.of(), Optional.empty()));
        when(insights.all()).thenReturn(all);

        List<PublishAlert> alerts = service().publishAlerts();

        assertThat(alerts).containsExactlyInAnyOrder(
                new PublishAlert("failed", true, "Falló: Título failed", "Se cayó. Reprográmala"),
                new PublishAlert("delayed", false, "Retrasada: Título delayed", "Va tarde. Muévela"),
                new PublishAlert("already", false, "Revisa la programación: Título already", PublishingEngine.NOT_FOUND_FLAG));
    }

    private static Insight insight(PublicationOutcome outcome) { return new Insight(Optional.of(outcome), List.of(), Optional.empty()); }

    @Test
    void aFailedOutcomeWithATimeIsStillAlertedButADelayedOneWithATimeHasItsOwnNotice() {
        pub("failed-at", "promo", Platform.INSTAGRAM, "2026-12-10T10:00", PublicationStatus.SCHEDULED);
        when(insights.publicationsRead()).thenReturn(publications.findAll());
        when(insights.brandsRead()).thenReturn(Map.of("promo", "brand"));
        when(insights.all()).thenReturn(Map.of("failed-at",
                insight(new PublicationOutcome(Result.FAILED, NOW, PublicationOutcome.AtSource.CALENDAR, "Publer", null, "Cayó", "Sigue"))));

        assertThat(service().publishAlerts()).containsExactly(new PublishAlert("failed-at", true, "Falló: Título failed-at", "Cayó. Sigue"));
        verify(insights, never()).proposal(any());
    }
}
