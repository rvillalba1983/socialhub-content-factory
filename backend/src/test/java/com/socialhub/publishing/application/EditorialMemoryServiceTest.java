package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.promotion.PromotionQueries;
import com.socialhub.promotion.PromotionQueries.DecisionRef;
import com.socialhub.publishing.domain.EditorialCorrection;
import com.socialhub.publishing.domain.EditorialMemoryKind;
import com.socialhub.publishing.domain.EditorialMemoryRepository;
import com.socialhub.publishing.domain.EditorialRejection;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.RejectionReason;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * La memoria editorial de una marca: qué publicaciones entran como «ya hechas» (de sus promociones, en la ventana de
 * ocho semanas y en un estado que cuenta), lo que viaja a Claude y cómo se acorta. Sin Spring: los puertos son mocks.
 */
class EditorialMemoryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final String BRAND = "el-delito";

    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final PublicationRepository publications = mock(PublicationRepository.class);
    private final EditorialMemoryRepository memory = mock(EditorialMemoryRepository.class);
    private final List<Publication> all = new ArrayList<>();
    private final List<EditorialRejection> rejections = new ArrayList<>();
    private final List<EditorialCorrection> corrections = new ArrayList<>();
    private final List<DecisionRef> decisions = new ArrayList<>();
    private EditorialMemoryService service;

    @BeforeEach
    void setUp() {
        service = new EditorialMemoryService(promotions, publications, memory, Clock.fixed(NOW, ZoneId.of("UTC")));
        when(promotions.promotionIdsOf(BRAND)).thenReturn(List.of("mia", "otra-mia"));
        when(promotions.decisionRefs(BRAND)).thenAnswer(i -> decisions);
        when(publications.findAll()).thenAnswer(i -> all);
        when(memory.rejections(anyString(), anyInt())).thenAnswer(i -> rejections.stream().limit((int) i.getArgument(1)).toList());
        when(memory.corrections(anyString(), anyInt())).thenAnswer(i -> corrections.stream().limit((int) i.getArgument(1)).toList());
    }

    private static Publication publication(String id, String promotion, PublicationStatus status, LocalDate on, LocalTime at) {
        return Publication.builder().id(id).promotionId(promotion).platform(Platform.INSTAGRAM).type("Post").title("Título " + id)
                .scheduledOn(on).scheduledTime(at).status(status).confirmation("https://instagram.com/p/x").hashtags("").build();
    }

    private static Publication done(String id, LocalDate on) {
        return publication(id, "mia", PublicationStatus.PUBLISHED, on, LocalTime.NOON);
    }

    private static EditorialRejection rejection(String id, EditorialMemoryKind kind, String note, String content) {
        return new EditorialRejection(BRAND, "mia", id, kind, RejectionReason.TONE, note, "Rechazo " + id, content, NOW);
    }

    private static EditorialCorrection correction(String beforeCaption, String afterCaption, String beforeTags, String afterTags) {
        return new EditorialCorrection(BRAND, "mia", "p", beforeCaption, afterCaption, beforeTags, afterTags, NOW);
    }

    private static List<String> ids(List<Publication> list) {
        return list.stream().map(Publication::getId).toList();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> memoryOf() {
        return (Map<String, Object>) service.context("mia", BRAND).get("editorial_memory");
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> section(String name) {
        return (List<Map<String, Object>>) memoryOf().get(name);
    }

    // ------------------------------------------------------------------ Qué cuenta como publicado

    @Test
    void onlyThePublicationsOfThePromotionsOfTheBrandCount() {
        all.add(done("mia", TODAY));
        all.add(publication("de-otra-marca", "ajena", PublicationStatus.PUBLISHED, TODAY, LocalTime.NOON));
        all.add(publication("de-la-segunda", "otra-mia", PublicationStatus.PUBLISHED, TODAY.minusDays(1), LocalTime.NOON));

        assertThat(ids(service.snapshot(BRAND).published())).containsExactly("mia", "de-la-segunda");
    }

    @Test
    void onlyTheStatusesThatMeanDoneCount() {
        for (PublicationStatus status : PublicationStatus.values()) {
            all.add(publication(status.name(), "mia", status, TODAY, LocalTime.NOON));
        }

        assertThat(ids(service.snapshot(BRAND).published()))
                .containsExactlyInAnyOrder("APPROVED", "SCHEDULED", "PUBLISHING", "PUBLISHED");
    }

    @Test
    void theWindowIsEightWeeksAndItsFirstDayStillCounts() {
        LocalDate edge = TODAY.minusWeeks(EditorialMemoryService.WEEKS);
        all.add(done("limite", edge));
        all.add(done("un-dia-antes", edge.minusDays(1)));
        all.add(done("un-dia-despues", edge.plusDays(1)));

        assertThat(ids(service.snapshot(BRAND).published())).containsExactlyInAnyOrder("limite", "un-dia-despues");
    }

    @Test
    void theNewestComeFirstByDateAndThenByTime() {
        all.add(publication("vieja", "mia", PublicationStatus.PUBLISHED, TODAY.minusDays(3), LocalTime.of(20, 0)));
        all.add(publication("hoy-manana", "mia", PublicationStatus.PUBLISHED, TODAY, LocalTime.of(9, 0)));
        all.add(publication("hoy-tarde", "mia", PublicationStatus.PUBLISHED, TODAY, LocalTime.of(18, 0)));
        all.add(publication("ayer", "mia", PublicationStatus.PUBLISHED, TODAY.minusDays(1), LocalTime.of(12, 0)));

        assertThat(ids(service.snapshot(BRAND).published())).containsExactly("hoy-tarde", "hoy-manana", "ayer", "vieja");
    }

    @Test
    void theSnapshotCarriesTheDecisionsTheRejectionsAndTheCorrectionsOfTheBrand() {
        decisions.add(new DecisionRef(1, "Sin emojis", NOW));
        rejections.add(rejection("r", EditorialMemoryKind.TEXT, null, null));
        corrections.add(correction("a", "b", null, null));

        var snapshot = service.snapshot(BRAND);

        assertThat(snapshot.decisions()).isEqualTo(decisions);
        assertThat(snapshot.rejections()).isEqualTo(rejections);
        assertThat(snapshot.corrections()).isEqualTo(corrections);
    }

    @Test
    void theSnapshotAsksForTheLastTwentyRejectionsAndCorrections() {
        service.snapshot(BRAND);

        verify(memory).rejections(BRAND, EditorialMemoryService.LIMIT);
        verify(memory).corrections(BRAND, EditorialMemoryService.LIMIT);
        assertThat(EditorialMemoryService.LIMIT).isEqualTo(20);
        assertThat(EditorialMemoryService.WEEKS).isEqualTo(8);
    }

    // ------------------------------------------------------------------ Lo que viaja a Claude

    @Test
    void withNothingInTheMemoryNothingTravels() {
        assertThat(service.context("mia", BRAND)).isEmpty();
    }

    @Test
    void anyOneOfTheFourPartsIsEnoughForSomethingToTravel() {
        decisions.add(new DecisionRef(1, "Sin emojis", NOW));
        assertThat(service.context("mia", BRAND)).containsKey("editorial_memory");
        decisions.clear();

        rejections.add(rejection("r", EditorialMemoryKind.TEXT, null, null));
        assertThat(service.context("mia", BRAND)).containsKey("editorial_memory");
        rejections.clear();

        corrections.add(correction("a", "b", null, null));
        assertThat(service.context("mia", BRAND)).containsKey("editorial_memory");
        corrections.clear();

        all.add(done("p", TODAY));
        assertThat(service.context("mia", BRAND)).containsKey("editorial_memory");
        all.clear();

        assertThat(service.context("mia", BRAND)).isEmpty();
    }

    @Test
    void aMemoryWithOnlyCleanupRejectionsIsEmpty() {
        rejections.add(rejection("limpia", EditorialMemoryKind.PUBLICATION, "Limpieza antes de la prueba de cero", null));

        assertThat(service.context("mia", BRAND)).isEmpty();
    }

    @Test
    void theMemoryHasItsFourSectionsInOrder() {
        decisions.add(new DecisionRef(1, "Sin emojis", NOW));

        assertThat(memoryOf().keySet()).containsExactly("decisions", "published_last_8_weeks", "rejections", "corrections");
        assertThat(memoryOf().get("decisions")).isEqualTo(List.of("Sin emojis"));
    }

    @Test
    void theDecisionsTravelAsTheirTexts() {
        decisions.add(new DecisionRef(1, "Sin emojis", NOW));
        decisions.add(new DecisionRef(2, "Tono cercano", NOW));

        assertThat(memoryOf().get("decisions")).isEqualTo(List.of("Sin emojis", "Tono cercano"));
    }

    @Test
    void thePublishedOnesTravelWithTheirDataAndAShortenedCaption() {
        all.add(Publication.builder().id("p").promotionId("mia").platform(Platform.TIKTOK).type("Vídeo").title("Mi vídeo")
                .scheduledOn(TODAY).scheduledTime(LocalTime.NOON).status(PublicationStatus.SCHEDULED).caption("Texto corto").hashtags("").build());

        var sent = section("published_last_8_weeks");

        assertThat(sent).hasSize(1);
        assertThat(sent.getFirst()).containsExactly(
                Map.entry("date", "2026-12-10"), Map.entry("platform", "TIKTOK"), Map.entry("type", "Vídeo"),
                Map.entry("title", "Mi vídeo"), Map.entry("status", "SCHEDULED"), Map.entry("caption", "Texto corto"));
    }

    @Test
    void aPublishedOneWithoutCaptionTravelsWithoutIt() {
        all.add(Publication.builder().id("p").promotionId("mia").platform(Platform.INSTAGRAM).type("Post").title("Sin texto")
                .scheduledOn(TODAY).scheduledTime(LocalTime.NOON).status(PublicationStatus.PUBLISHED).confirmation("https://instagram.com/p/x").hashtags("").build());

        assertThat(section("published_last_8_weeks").getFirst()).doesNotContainKey("caption");
    }

    @Test
    void aCaptionOfThreeHundredCharactersTravelsWholeAndALongerOneIsCut() {
        all.add(Publication.builder().id("justa").promotionId("mia").platform(Platform.INSTAGRAM).type("Post").title("t")
                .scheduledOn(TODAY).scheduledTime(LocalTime.NOON).status(PublicationStatus.PUBLISHED).caption("a".repeat(300)).confirmation("https://instagram.com/p/x").hashtags("").build());
        all.add(Publication.builder().id("larga").promotionId("mia").platform(Platform.INSTAGRAM).type("Post").title("t")
                .scheduledOn(TODAY.minusDays(1)).scheduledTime(LocalTime.NOON).status(PublicationStatus.PUBLISHED).caption("b".repeat(301)).confirmation("https://instagram.com/p/x").hashtags("").build());

        var sent = section("published_last_8_weeks");

        assertThat(sent.get(0).get("caption")).isEqualTo("a".repeat(300));
        assertThat(sent.get(1).get("caption")).isEqualTo("b".repeat(300) + "…");
    }

    @Test
    void aTextRejectionTravelsAsADiscardedTextWithItsReasonNoteAndContent() {
        rejections.add(rejection("r", EditorialMemoryKind.TEXT, "Demasiado solemne", "Contenido del texto"));

        var sent = section("rejections");

        assertThat(sent).hasSize(1);
        assertThat(sent.getFirst()).containsExactly(
                Map.entry("what", "texto descartado"), Map.entry("title", "Rechazo r"), Map.entry("reason", "Tono"),
                Map.entry("note", "Demasiado solemne"), Map.entry("content", "Contenido del texto"));
    }

    @Test
    void aPublicationRejectionTravelsAsACancelledOneAndWithoutNoteOrContentLeavesThemOut() {
        rejections.add(rejection("r", EditorialMemoryKind.PUBLICATION, null, null));

        var sent = section("rejections").getFirst();

        assertThat(sent).containsEntry("what", "publicación cancelada").doesNotContainKeys("note", "content");
    }

    @Test
    void aRejectionWithOnlyAContentOrOnlyANoteKeepsJustThatOne() {
        rejections.add(rejection("a", EditorialMemoryKind.TEXT, null, "Solo contenido"));
        rejections.add(rejection("b", EditorialMemoryKind.TEXT, "Solo nota", null));

        var sent = section("rejections");

        assertThat(sent.get(0)).containsEntry("content", "Solo contenido").doesNotContainKey("note");
        assertThat(sent.get(1)).containsEntry("note", "Solo nota").doesNotContainKey("content");
    }

    @Test
    void theContentOfARejectionIsCutAtThreeHundredCharacters() {
        rejections.add(rejection("a", EditorialMemoryKind.TEXT, null, "c".repeat(300)));
        rejections.add(rejection("b", EditorialMemoryKind.TEXT, null, "d".repeat(301)));

        var sent = section("rejections");

        assertThat(sent.get(0).get("content")).isEqualTo("c".repeat(300));
        assertThat(sent.get(1).get("content")).isEqualTo("d".repeat(300) + "…");
    }

    @Test
    void theRejectionsAreTheTwentyMostRecentOnesThatAreNotACleanup() {
        for (int i = 0; i < 30; i++) rejections.add(rejection("real-" + i, EditorialMemoryKind.TEXT, "Nota " + i, null));

        var sent = section("rejections");

        assertThat(sent).hasSize(20);
        assertThat(sent.getFirst().get("title")).isEqualTo("Rechazo real-0");
        assertThat(sent.getLast().get("title")).isEqualTo("Rechazo real-19");
        verify(memory).rejections(BRAND, EditorialMemoryService.LIMIT * 5);
    }

    @Test
    void aMassCleanupRightBeforeDoesNotPushTheRealRejectionsOut() {
        for (int i = 0; i < 25; i++) rejections.add(rejection("limpia-" + i, EditorialMemoryKind.PUBLICATION, "Limpieza antes de la prueba de cero", null));
        for (int i = 0; i < 22; i++) rejections.add(rejection("real-" + i, EditorialMemoryKind.TEXT, "Nota " + i, null));

        var sent = section("rejections");

        assertThat(sent).hasSize(20);
        assertThat(sent.getFirst().get("title")).isEqualTo("Rechazo real-0");
        assertThat(sent.getLast().get("title")).isEqualTo("Rechazo real-19");
    }

    @Test
    void theCorrectionsTravelWithClaudesAndRaulsCaptionAndHashtags() {
        corrections.add(correction("antes", "después", "#a", "#b"));

        var sent = section("corrections");

        assertThat(sent).hasSize(1);
        assertThat(sent.getFirst()).containsExactly(
                Map.entry("claude_caption", "antes"), Map.entry("raul_caption", "después"),
                Map.entry("claude_hashtags", "#a"), Map.entry("raul_hashtags", "#b"));
    }

    @Test
    void aCorrectionLeavesOutWhatIsMissingAndCutsTheRestAtSixHundred() {
        corrections.add(correction(null, "x".repeat(600), null, "y".repeat(601)));

        var sent = section("corrections").getFirst();

        assertThat(sent).containsOnlyKeys("raul_caption", "raul_hashtags");
        assertThat(sent.get("raul_caption")).isEqualTo("x".repeat(600));
        assertThat(sent.get("raul_hashtags")).isEqualTo("y".repeat(600) + "…");
    }

    @Test
    void eachCorrectionFieldGoesUnderItsOwnKey() {
        corrections.add(correction("a", null, null, null));
        corrections.add(correction(null, "b", null, null));
        corrections.add(correction(null, null, "c", null));
        corrections.add(correction(null, null, null, "d"));

        var sent = section("corrections");

        assertThat(sent.get(0)).isEqualTo(Map.of("claude_caption", "a"));
        assertThat(sent.get(1)).isEqualTo(Map.of("raul_caption", "b"));
        assertThat(sent.get(2)).isEqualTo(Map.of("claude_hashtags", "c"));
        assertThat(sent.get(3)).isEqualTo(Map.of("raul_hashtags", "d"));
    }

    // ------------------------------------------------------------------ Limpieza masiva

    @Test
    void aCleanupNoteIsRecognisedWithoutAccentsCaseOrSpaces() {
        assertThat(EditorialMemoryService.massCleanup(rejection("a", EditorialMemoryKind.TEXT, "  LÍMPIEZA general", null))).isTrue();
        assertThat(EditorialMemoryService.massCleanup(rejection("b", EditorialMemoryKind.TEXT, "Una limpieza", null))).isFalse();
        assertThat(EditorialMemoryService.massCleanup(rejection("c", EditorialMemoryKind.TEXT, "", null))).isFalse();
    }
}
