package com.socialhub.pieces.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.JsonContracts;
import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.pieces.ApprovedTemplate;
import com.socialhub.pieces.ApprovedTemplates;
import com.socialhub.pieces.PieceOrders;
import com.socialhub.pieces.domain.BrandLook;
import com.socialhub.pieces.domain.LoadedSpec;
import com.socialhub.pieces.domain.PieceFiles;
import com.socialhub.pieces.domain.PromoSpec;
import com.socialhub.production.AiTask;
import com.socialhub.production.ProductionAiTasks;
import com.socialhub.production.ProductionAiTasks.Cover;
import com.socialhub.production.ProductionAiTasks.Covering;
import com.socialhub.production.ProductionTasks;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.PublicationCitations;
import com.socialhub.publishing.PublishingQueries;
import com.socialhub.publishing.PublishingQueries.AwaitingContent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** El encargo de spec por lotes: qué publicaciones piden spec, qué cubre cada encargo y qué se hace con el resultado. */
class WeeklySpecHandlerUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @TempDir Path orders;

    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final BrandLooks looks = mock(BrandLooks.class);
    private final PublishingQueries publications = mock(PublishingQueries.class);
    private final ProductionTasks production = mock(ProductionTasks.class);
    private final ProductionAiTasks aiTasks = mock(ProductionAiTasks.class);
    private final PieceOrders pieceOrders = mock(PieceOrders.class);
    private final SpecReader reader = mock(SpecReader.class);
    private final PiecePublications piecePublications = mock(PiecePublications.class);
    private final PieceGenerator generator = mock(PieceGenerator.class);
    private final ApprovedTemplates approved = mock(ApprovedTemplates.class);
    private final GenerationSetups setups = mock(GenerationSetups.class);
    private final PublicationCitations citations = mock(PublicationCitations.class);
    private final JsonContracts contracts = mock(JsonContracts.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final WeeklySpecHandler handler = new WeeklySpecHandler(promotions, looks, publications, production, aiTasks,
            pieceOrders, reader, piecePublications, generator, approved, setups, citations, contracts, json,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private static AwaitingContent pending(String id, String at) {
        return new AwaitingContent(id, "Título " + id, Instant.parse(at));
    }

    private static AiTask task(String id, List<String> inputs) {
        return new AiTask(id, "AI_WEEKLY_SPEC", "promo", "T", "G", inputs, 1, "SONNET", NOW, false, List.of());
    }

    private void covering(Covering... covers) {
        when(aiTasks.coveringAiTasks("AI_WEEKLY_SPEC", "promo")).thenReturn(List.of(covers));
    }

    private void awaiting(AwaitingContent... items) {
        when(publications.awaitingContent("promo")).thenReturn(List.of(items));
    }

    private AiJob job(String... inputs) {
        return new AiJob("job-1", AiRequestType.WEEKLY_SPEC, "promo", "brand", "Spec", "Meta", List.of(inputs), Instant.parse("2026-12-01T08:00:00Z"));
    }

    @BeforeEach
    void setUp() {
        when(aiTasks.coveringAiTasks(anyString(), anyString())).thenReturn(List.of());
        when(publications.awaitingContent(anyString())).thenReturn(List.of());
        when(promotions.brandOf("promo")).thenReturn("brand");
        when(approved.of(anyString())).thenReturn(List.of());
        when(looks.of("promo")).thenReturn(new BrandLook("#B22222", null));
        when(looks.cover("promo")).thenReturn(Optional.empty());
        when(promotions.visualStyleOf("promo")).thenReturn("");
        when(promotions.folderMap("promo")).thenReturn(Map.of("material", "/m"));
        when(publications.forAi(anyCollection())).thenReturn(List.of());
    }

    // ------------------------------------------------------------------ cuándo toca pedirlo

    @Test
    void theTypeIsWeeklySpecAndTheConstantsAreTheDocumentedOnes() {
        assertThat(handler.type()).isEqualTo(AiRequestType.WEEKLY_SPEC);
        assertThat(WeeklySpecHandler.MIN_BATCH).isEqualTo(3);
        assertThat(WeeklySpecHandler.SOON).isEqualTo(Duration.ofDays(3));
        assertThat(WeeklySpecHandler.RETRY_LOT_AFTER).isEqualTo(Duration.ofHours(24));
        assertThat(WeeklySpecHandler.MAX_AUTO_SPECS).isEqualTo(3);
        assertThat(WeeklySpecHandler.UNKNOWN_PIECES_AFTER).isEqualTo(Duration.ofHours(24));
        assertThat(WeeklySpecHandler.SPECS).isEqualTo("specs-de-claude");
    }

    @Test
    void itIsDueWithThreeOrMoreOrWhenTheNearestIsInLessThanThreeDays() {
        Instant far = NOW.plus(Duration.ofDays(10));
        assertThat(WeeklySpecHandler.due(List.of(), NOW)).isFalse();
        assertThat(WeeklySpecHandler.due(List.of(far, far), NOW)).isFalse();
        assertThat(WeeklySpecHandler.due(List.of(far, far, far), NOW)).isTrue();
        assertThat(WeeklySpecHandler.due(List.of(far, far, far, far), NOW)).isTrue();
        assertThat(WeeklySpecHandler.due(List.of(far, NOW.plus(Duration.ofDays(3)).minusSeconds(1)), NOW)).isTrue();
        assertThat(WeeklySpecHandler.due(List.of(NOW.plus(Duration.ofDays(3)), far), NOW)).isFalse();
        assertThat(WeeklySpecHandler.due(List.of(far, NOW.plus(Duration.ofDays(1))), NOW)).isTrue();
    }

    @Test
    void theAutomaticBatchIsEmptyWhenItIsNotDue() {
        awaiting(pending("a", "2026-12-20T10:00:00Z"), pending("b", "2026-12-21T10:00:00Z"));
        assertThat(handler.autoOrderBatch("promo", NOW)).isEmpty();
    }

    @Test
    void theAutomaticBatchHoldsTheIdsOfAllThePendingOnesInOrder() {
        awaiting(pending("a", "2026-12-20T10:00:00Z"), pending("b", "2026-12-21T10:00:00Z"), pending("c", "2026-12-22T10:00:00Z"));
        assertThat(handler.autoOrderBatch("promo", NOW)).containsExactly("a", "b", "c");
    }

    @Test
    void aPublicationInThePastIsNotPending() {
        awaiting(pending("pasada", "2026-12-01T09:59:59Z"), pending("ahora", "2026-12-01T10:00:00Z"), pending("futura", "2026-12-01T10:00:01Z"));
        assertThat(handler.pending("promo", NOW)).extracting(AwaitingContent::id).containsExactly("futura");
    }

    @Test
    void anOpenOrCompletedSpecCoversItsPublications() {
        awaiting(pending("a", "2026-12-02T10:00:00Z"), pending("b", "2026-12-02T11:00:00Z"), pending("c", "2026-12-02T12:00:00Z"));
        covering(new Covering(task("t1", List.of("a")), Cover.OPEN, NOW, null),
                new Covering(task("t2", List.of("b")), Cover.DONE, NOW, "spec guardado · piezas encargadas (tarea 77)"));
        when(production.isFinished("77")).thenReturn(false);
        assertThat(handler.pending("promo", NOW)).extracting(AwaitingContent::id).containsExactly("c");
    }

    @Test
    void aCompletedSpecWhosePiecesAreFinishedNoLongerCoversWhatStillHasNoPieces() {
        awaiting(pending("b", "2026-12-02T11:00:00Z"));
        covering(new Covering(task("t2", List.of("b")), Cover.DONE, NOW, "ok (tarea 77)"));
        when(production.isFinished("77")).thenReturn(true);
        assertThat(handler.pending("promo", NOW)).extracting(AwaitingContent::id).containsExactly("b");
    }

    @Test
    void withoutTheNumberOfThePiecesTaskACompletedSpecCoversForTwentyFourHours() {
        awaiting(pending("b", "2026-12-02T11:00:00Z"));
        covering(new Covering(task("t2", List.of("b")), Cover.DONE, NOW.minus(Duration.ofHours(24)).plusSeconds(1), "sin número"));
        assertThat(handler.pending("promo", NOW)).isEmpty();
        covering(new Covering(task("t2", List.of("b")), Cover.DONE, NOW.minus(Duration.ofHours(24)), null));
        assertThat(handler.pending("promo", NOW)).isEmpty();
        covering(new Covering(task("t2", List.of("b")), Cover.DONE, NOW.minus(Duration.ofHours(24)).minusSeconds(1), null));
        assertThat(handler.pending("promo", NOW)).extracting(AwaitingContent::id).containsExactly("b");
    }

    @Test
    void anOldSpecWithADateCoversTheWholeWeekMondayToSunday() {
        // 2026-11-30 es lunes; 2026-12-06 domingo; 2026-12-07 lunes siguiente
        awaiting(pending("lunes", "2026-12-01T10:00:00Z"), pending("domingo", "2026-12-06T22:30:00Z"), pending("siguiente", "2026-12-07T10:00:00Z"));
        covering(new Covering(task("old", List.of("2026-12-03")), Cover.OPEN, NOW, null));
        assertThat(handler.pending("promo", NOW)).extracting(AwaitingContent::id).containsExactly("siguiente");
    }

    @Test
    void aSundayLateAtNightInSpainStillBelongsToThatWeek() {
        // 2026-12-06T23:30Z es ya lunes 7 en Madrid (UTC+1): cae en la semana siguiente
        awaiting(pending("noche", "2026-12-06T23:30:00Z"));
        covering(new Covering(task("old", List.of("2026-12-03")), Cover.OPEN, NOW, null));
        assertThat(handler.pending("promo", NOW)).extracting(AwaitingContent::id).containsExactly("noche");
    }

    @Test
    void aPublicationPutBackThreeTimesIsLeftForManualOrdering() {
        awaiting(pending("a", "2026-12-20T10:00:00Z"), pending("b", "2026-12-21T10:00:00Z"), pending("c", "2026-12-22T10:00:00Z"));
        Covering done1 = new Covering(task("t1", List.of("a")), Cover.DONE, NOW, "ok (tarea 1)");
        Covering done2 = new Covering(task("t2", List.of("a")), Cover.DONE, NOW, "ok (tarea 2)");
        Covering done3 = new Covering(task("t3", List.of("a")), Cover.DONE, NOW, "ok (tarea 3)");
        when(production.isFinished(anyString())).thenReturn(true);
        covering(done1, done2);
        assertThat(handler.autoOrderBatch("promo", NOW)).containsExactly("a", "b", "c");
        covering(done1, done2, done3);
        assertThat(handler.autoOrderBatch("promo", NOW)).isEmpty(); // quedan 2: no toca
        assertThat(handler.pending("promo", NOW)).extracting(AwaitingContent::id).containsExactly("a", "b", "c");
        assertThat(handler.gaps("promo", NOW)).extracting(WeeklySpecHandler.Gap::publicationId).containsExactly("a", "b", "c");
    }

    @Test
    void theSameLotThatJustFailedIsNotAskedAgainBeforeTwentyFourHours() {
        awaiting(pending("a", "2026-12-20T10:00:00Z"), pending("b", "2026-12-21T10:00:00Z"), pending("c", "2026-12-22T10:00:00Z"));
        covering(new Covering(task("f", List.of("c", "a", "b")), Cover.FAILED, NOW.minus(Duration.ofHours(24)).plusSeconds(1), null));
        assertThat(handler.autoOrderBatch("promo", NOW)).isEmpty();
        covering(new Covering(task("f", List.of("c", "a", "b")), Cover.FAILED, NOW.minus(Duration.ofHours(24)), null));
        assertThat(handler.autoOrderBatch("promo", NOW)).containsExactly("a", "b", "c");
        covering(new Covering(task("f", List.of("a", "b")), Cover.FAILED, NOW, null));
        assertThat(handler.autoOrderBatch("promo", NOW)).containsExactly("a", "b", "c");
        covering(new Covering(task("f", List.of()), Cover.FAILED, NOW, null));
        assertThat(handler.autoOrderBatch("promo", NOW)).containsExactly("a", "b", "c");
        // un lote con una fecha mezclada (encargo antiguo completado) sigue siendo el mismo lote
        covering(new Covering(task("f", List.of("a", "b", "c", "2026-12-01")), Cover.FAILED, NOW, null));
        assertThat(handler.autoOrderBatch("promo", NOW)).isEmpty();
    }

    @Test
    void aFailedLotDoesNotCoverItsPublications() {
        awaiting(pending("a", "2026-12-20T10:00:00Z"));
        covering(new Covering(task("f", List.of("a")), Cover.FAILED, NOW, null));
        assertThat(handler.pending("promo", NOW)).extracting(AwaitingContent::id).containsExactly("a");
    }

    // ------------------------------------------------------------------ datos de entrada del encargo

    @Test
    void anOrderWithPublicationsKeepsThemAndOneWithOnlyDatesTakesTheCurrentPending() {
        awaiting(pending("a", "2026-12-20T10:00:00Z"));
        assertThat(handler.completeInputs("promo", List.of("x", "y"))).containsExactly("x", "y");
        assertThat(handler.completeInputs("promo", List.of("x", "2026-12-01"))).containsExactly("x", "2026-12-01");
        assertThat(handler.completeInputs("promo", List.of("2026-12-01"))).containsExactly("a");
        assertThat(handler.completeInputs("promo", List.of())).containsExactly("a");
    }

    @Test
    void anEmptyOrderIsRejectedWithTheReason() {
        assertThatThrownBy(() -> handler.validateOrder("promo", List.of())).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No hay publicaciones pendientes de contenido");
    }

    @Test
    void aPublicationOfAnotherPromotionOrAlreadyInAnOpenSpecIsRejected() {
        when(publications.belongsTo("promo", "a")).thenReturn(true);
        when(publications.belongsTo("promo", "ajena")).thenReturn(false);
        covering(new Covering(task("t1", List.of("a")), Cover.OPEN, NOW, null));
        assertThatThrownBy(() -> handler.validateOrder("promo", List.of("ajena"))).hasMessage("«ajena» no es una publicación de esta promoción");
        assertThatThrownBy(() -> handler.validateOrder("promo", List.of("a"))).hasMessage("La publicación «a» ya está en otro spec pedido o en curso");
        when(publications.belongsTo("promo", "libre")).thenReturn(true);
        handler.validateOrder("promo", List.of("libre"));
    }

    @Test
    void aCompletedSpecDoesNotBlockOrderingAgain() {
        when(publications.belongsTo("promo", "a")).thenReturn(true);
        covering(new Covering(task("t1", List.of("a")), Cover.DONE, NOW, null));
        handler.validateOrder("promo", List.of("a"));
    }

    @Test
    void theDueDateIsTheNearestOfTheLotOrOfTheCurrentPendingForOldOrders() {
        when(publications.earliestScheduled(List.of("a", "b"))).thenReturn(Optional.of(Instant.parse("2026-12-03T10:00:00Z")));
        assertThat(handler.contentDueAt(job("a", "b"))).isEqualTo(Instant.parse("2026-12-03T10:00:00Z"));
        when(publications.earliestScheduled(List.of("a"))).thenReturn(Optional.empty());
        assertThat(handler.contentDueAt(job("a"))).isNull();
        awaiting(pending("x", "2026-12-09T10:00:00Z"), pending("y", "2026-12-04T10:00:00Z"));
        assertThat(handler.contentDueAt(job("2026-12-01"))).isEqualTo(Instant.parse("2026-12-04T10:00:00Z"));
        awaiting();
        assertThat(handler.contentDueAt(job("2026-12-01"))).isNull();
    }

    @Test
    void anOldOrderDoesNotCountItsOwnTaskAsCoveringTheCurrentPending() {
        awaiting(pending("x", "2026-12-09T10:00:00Z"));
        covering(new Covering(task("job-1", List.of("x")), Cover.OPEN, NOW, null));
        assertThat(handler.contentDueAt(job("2026-12-01"))).isEqualTo(Instant.parse("2026-12-09T10:00:00Z"));
    }

    @Test
    void anOrderIsObsoleteWhenNoPublicationOfTheLotRemains() {
        when(publications.forAi(List.of("a"))).thenReturn(List.of(Map.of("id", "a")));
        assertThat(handler.obsolete(job("a"))).isFalse();
        when(publications.forAi(List.of("b"))).thenReturn(List.of());
        assertThat(handler.obsolete(job("b"))).isTrue();
        awaiting();
        when(publications.forAi(List.of())).thenReturn(List.of());
        assertThat(handler.obsolete(job("2026-12-01"))).isTrue();
        awaiting(pending("x", "2026-12-09T10:00:00Z"));
        when(publications.forAi(List.of("x"))).thenReturn(List.of(Map.of("id", "x")));
        assertThat(handler.obsolete(job("2026-12-01"))).isFalse();
    }

    @Test
    void theInputsCarryTheFoldersThePublicationsAndTheRules() {
        when(publications.forAi(List.of("a"))).thenReturn(List.of(Map.of("id", "a")));
        Map<String, Object> inputs = handler.inputs(job("a"));
        assertThat(inputs.get("folders")).isEqualTo(Map.of("material", "/m"));
        assertThat(inputs.get("publications")).isEqualTo(List.of(Map.of("id", "a")));
        assertThat(inputs.get("expected_outputs").toString()).contains("promo-spec.v1", "«publicacion»", "«folders»");
        assertThat(inputs.get("missing_material_note")).isEqualTo(WeeklySpecHandler.MISSING_MATERIAL_NOTE);
        assertThat(inputs.get("format_note")).isEqualTo(WeeklySpecHandler.FORMAT_NOTE);
        assertThat(inputs).doesNotContainKeys("brand_cover", "visual_style", "brand_templates", "brand_templates_rule", "brand_color_missing");
    }

    @Test
    void theCoverTheVisualStyleAndTheMissingColourAreAddedOnlyWhenTheyApply() {
        when(looks.cover("promo")).thenReturn(Optional.of(Path.of("/x/portada.png")));
        when(promotions.visualStyleOf("promo")).thenReturn("otoño");
        when(looks.of("promo")).thenReturn(new BrandLook(null, null));
        Map<String, Object> inputs = handler.inputs(job("a"));
        assertThat(inputs.get("brand_cover")).isEqualTo(Path.of("/x/portada.png").toString());
        assertThat(inputs.get("visual_style")).isEqualTo("otoño");
        assertThat(inputs.get("brand_color_missing")).isEqualTo(WeeklySpecHandler.NO_COLOR_NOTE);
        when(promotions.visualStyleOf("promo")).thenReturn("  ");
        assertThat(handler.inputs(job("a"))).doesNotContainKey("visual_style");
    }

    @Test
    void theApprovedTemplatesAreListedWithoutTheirSvg() {
        when(approved.of("brand")).thenReturn(List.of(new ApprovedTemplate("t1", "cita", "Cita", "<svg/>", null,
                List.of("texto"), List.of("autor"), List.of("logo"), "4:5", 1080, 1350)));
        Map<String, Object> inputs = handler.inputs(job("a"));
        @SuppressWarnings("unchecked") List<Map<String, Object>> list = (List<Map<String, Object>>) inputs.get("brand_templates");
        assertThat(list).singleElement().isEqualTo(Map.of("id", "t1", "piece", "cita", "name", "Cita", "ratio", "4:5",
                "required_fields", List.of("texto"), "optional_fields", List.of("autor"), "fixed_fields", List.of("logo"),
                "illustration_below", false));
        assertThat(inputs.get("brand_templates_rule")).isEqualTo(WeeklySpecHandler.TEMPLATES_RULE);
        assertThat(inputs).doesNotContainKey("brand_templates_note");
    }

    @Test
    void tooManyTemplatesAreNotSentAndSayWhy() {
        ApprovedTemplate big = new ApprovedTemplate("t", "cita", "x".repeat(WeeklySpecHandler.MAX_TEMPLATES_BYTES + 1), "<svg/>", null,
                List.of(), List.of(), List.of(), "4:5", 1, 1);
        when(approved.of("brand")).thenReturn(List.of(big));
        Map<String, Object> inputs = handler.inputs(job("a"));
        assertThat(inputs).doesNotContainKeys("brand_templates", "brand_templates_rule");
        assertThat(inputs.get("brand_templates_note").toString()).contains("demasiadas plantillas");
        assertThat(WeeklySpecHandler.MAX_TEMPLATES_BYTES).isEqualTo(512 * 1024);
    }

    // ------------------------------------------------------------------ resultado

    private JsonNode parse(String text) { return json.readTree(text); }

    private void validSpec() {
        when(contracts.validate(eq(JsonContracts.PROMO_SPEC), any())).thenReturn(List.of());
        when(promotions.ordersFolder("promo")).thenReturn(Optional.of(orders.toString()));
        when(promotions.driveFolders("promo")).thenReturn(List.of(orders.toString()));
        when(reader.load(anyString(), any())).thenAnswer(i -> new LoadedSpec(Path.of(i.getArgument(0).toString()),
                new PromoSpec(null, null, null, List.of()), mock(PieceFiles.class)));
        when(pieceOrders.order(eq("promo"), anyString())).thenReturn("task-9");
    }

    @Test
    void aMissingSpecIsRejected() {
        assertThatThrownBy(() -> handler.apply(job("a"), parse("{}"), parse("{}"))).hasMessage("Falta el spec («outputs.spec»)");
        assertThatThrownBy(() -> handler.apply(job("a"), parse("{\"spec\":[]}"), parse("{}"))).hasMessage("Falta el spec («outputs.spec»)");
    }

    @Test
    void aSpecThatBreaksTheContractIsRejectedWithItsErrors() {
        when(contracts.validate(eq(JsonContracts.PROMO_SPEC), any())).thenReturn(List.of("e1", "e2"));
        assertThatThrownBy(() -> handler.apply(job("a"), parse("{\"spec\":{}}"), parse("{}")))
                .hasMessage("El spec no cumple promo-spec.v1: e1; e2");
    }

    @Test
    void theSpecIsSavedChecksAndOrderedAndTheSummaryIsAppended() throws IOException {
        validSpec();
        String result = handler.apply(job("a"), parse("{\"spec\":{\"piezas\":[{\"publicacion\":\"a\"}]},\"summary\":\"  Listo  \"}"), parse("{}"));
        Path file = orders.resolve("specs-de-claude").resolve("spec-2026-12-01.json");
        assertThat(file).exists();
        assertThat(json.readTree(Files.readString(file)).path("piezas")).hasSize(1);
        assertThat(result).isEqualTo("spec guardado en " + file + " · piezas encargadas (tarea task-9) · Listo");
        verify(piecePublications).check(eq("promo"), any());
        verify(generator).checkTemplates(any(), any(), any());
        verify(pieceOrders).order("promo", file.toString());
    }

    @Test
    void withoutSummaryNothingIsAppendedAndASecondSpecOfTheSameDayIsNumbered() {
        validSpec();
        handler.apply(job("a"), parse("{\"spec\":{\"piezas\":[]}}"), parse("{}"));
        String second = handler.apply(job("a"), parse("{\"spec\":{\"piezas\":[]},\"summary\":5}"), parse("{}"));
        assertThat(second).endsWith("(tarea task-9)").contains("spec-2026-12-01_2.json");
        String third = handler.apply(job("a"), parse("{\"spec\":{\"piezas\":[]}}"), parse("{}"));
        assertThat(third).contains("spec-2026-12-01_3.json");
    }

    @Test
    void theFileNameUsesTheCreationDayInSpainOrTodayWhenUnknown() {
        validSpec();
        AiJob late = new AiJob("j", AiRequestType.WEEKLY_SPEC, "promo", "b", "T", "G", List.of("a"), Instant.parse("2026-11-30T23:30:00Z"));
        assertThat(handler.apply(late, parse("{\"spec\":{\"piezas\":[]}}"), parse("{}"))).contains("spec-2026-12-01.json");
        AiJob older = new AiJob("j", AiRequestType.WEEKLY_SPEC, "promo", "b", "T", "G", List.of("a"), Instant.parse("2026-11-28T12:00:00Z"));
        assertThat(handler.apply(older, parse("{\"spec\":{\"piezas\":[]}}"), parse("{}"))).contains("spec-2026-11-28.json");
        AiJob unknown = new AiJob("j", AiRequestType.WEEKLY_SPEC, "promo", "b", "T", "G", List.of("a"), Instant.EPOCH);
        assertThat(handler.apply(unknown, parse("{\"spec\":{\"piezas\":[]}}"), parse("{}"))).contains("spec-2026-12-01_2.json");
    }

    @Test
    void piecesOfPublicationsOutsideTheLotAreDiscardedAndReported() throws IOException {
        validSpec();
        String body = "{\"spec\":{\"piezas\":[{\"publicacion\":\"a\"},{\"publicacion\":\"otra\"},{\"nombre\":\"sin id\"},{\"publicacion\":\" a \"}]}}";
        String result = handler.apply(job("a"), parse(body), parse("{}"));
        assertThat(result).contains(" · aviso: 1 pieza descartada por no ser de las publicaciones de este encargo");
        JsonNode saved = json.readTree(Files.readString(orders.resolve("specs-de-claude").resolve("spec-2026-12-01.json")));
        assertThat(saved.path("piezas")).hasSize(3);
    }

    @Test
    void severalDiscardedPiecesUseThePlural() {
        validSpec();
        String body = "{\"spec\":{\"piezas\":[{\"publicacion\":\"a\"},{\"publicacion\":\"x\"},{\"publicacion\":\"y\"}]}}";
        assertThat(handler.apply(job("a"), parse(body), parse("{}"))).contains("aviso: 2 piezas descartadas por no ser");
    }

    @Test
    void ifNoPieceBelongsToTheLotTheSpecIsRejected() {
        validSpec();
        assertThatThrownBy(() -> handler.apply(job("a"), parse("{\"spec\":{\"piezas\":[{\"publicacion\":\"otra\"}]}}"), parse("{}")))
                .hasMessage("Ninguna pieza del spec es de las publicaciones de este encargo");
        verify(pieceOrders, never()).order(anyString(), anyString());
    }

    @Test
    void anOldOrderWithOnlyDatesDoesNotFilterAnyPiece() throws IOException {
        validSpec();
        String result = handler.apply(job("2026-12-01"), parse("{\"spec\":{\"piezas\":[{\"publicacion\":\"cualquiera\"}]}}"), parse("{}"));
        assertThat(result).doesNotContain("aviso");
    }

    @Test
    void withoutAnOrdersFolderTheSpecCannotBeSaved() {
        validSpec();
        when(promotions.ordersFolder("promo")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> handler.apply(job("a"), parse("{\"spec\":{\"piezas\":[]}}"), parse("{}")))
                .hasMessage("La promoción no tiene carpeta de «Encargos»");
    }

    @Test
    void aFolderThatCannotBeCreatedFailsTheSave() throws IOException {
        validSpec();
        Path blocked = Files.writeString(orders.resolve("archivo"), "x");
        when(promotions.ordersFolder("promo")).thenReturn(Optional.of(blocked.toString()));
        assertThatThrownBy(() -> handler.apply(job("a"), parse("{\"spec\":{\"piezas\":[]}}"), parse("{}")))
                .isInstanceOf(IllegalStateException.class).hasMessageStartingWith("No se pudo guardar el spec: ");
    }

    @Test
    void aSpecThatCannotBeOrderedIsKeptAsRejectedAndTheReasonIsGiven() throws IOException {
        validSpec();
        doThrow(new IllegalArgumentException("pieza mala")).when(piecePublications).check(anyString(), any());
        assertThatThrownBy(() -> handler.apply(job("a"), parse("{\"spec\":{\"piezas\":[]}}"), parse("{}")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("El spec no se puede encargar: pieza mala");
        Path dir = orders.resolve("specs-de-claude");
        assertThat(dir.resolve("spec-2026-12-01.json")).doesNotExist();
        assertThat(dir.resolve("spec-2026-12-01.rechazado")).exists();
        verify(pieceOrders, never()).order(anyString(), anyString());
        assertThatThrownBy(() -> handler.apply(job("a"), parse("{\"spec\":{\"piezas\":[]}}"), parse("{}"))).isInstanceOf(IllegalArgumentException.class);
        assertThat(dir.resolve("spec-2026-12-01_2.rechazado")).exists();
        assertThat(dir.resolve("spec-2026-12-01.rechazado")).exists();
    }

    @Test
    void aTemplateProblemFoundWhenCheckingTheKitAlsoRejectsTheSpec() {
        validSpec();
        doThrow(new IllegalArgumentException("plantilla desconocida")).when(generator).checkTemplates(any(), any(), any());
        assertThatThrownBy(() -> handler.apply(job("a"), parse("{\"spec\":{\"piezas\":[]}}"), parse("{}")))
                .hasMessage("El spec no se puede encargar: plantilla desconocida");
    }

    @Test
    void theCitationsOfEachPieceAreDeclaredOnTheirPublicationWithoutDuplicates() {
        validSpec();
        String cita = "{\"text\":\"verso\",\"source_file\":\"libro.pdf\",\"location\":\"p. 3\"}";
        String body = "{\"spec\":{\"piezas\":[{\"publicacion\":\"a\",\"citations\":[" + cita + "]},"
                + "{\"publicacion\":\"a\",\"citations\":[" + cita + ",{\"text\":\"otro\",\"source_file\":\"libro.pdf\"}]},"
                + "{\"publicacion\":\"b\",\"citations\":[]},{\"publicacion\":\"c\"},{\"citations\":[" + cita + "]}]}}";
        handler.apply(job("a", "b", "c"), parse(body), parse("{}"));
        verify(citations).declare("a", List.of(new PublicationCitations.Declared("verso", "libro.pdf", "p. 3"),
                new PublicationCitations.Declared("otro", "libro.pdf", null)));
        verify(citations).declare("b", List.of());
        verify(citations, never()).declare(eq("c"), any());
    }
}
