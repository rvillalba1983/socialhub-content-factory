package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiContextProvider;
import com.socialhub.ai.AiHeldOrders;
import com.socialhub.ai.AiSettings;
import com.socialhub.ai.AiTypeHandler;
import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequest;
import com.socialhub.ai.domain.AiRequestRepository;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.ai.domain.ClaudeModel;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.production.AiTask;
import com.socialhub.production.ProductionAiTasks;
import com.socialhub.promotion.PromotionQueries;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Salida de los encargos a Claude hacia Drive (sin Spring): qué se retiene, qué se bloquea y qué archivo se escribe. */
class AiDispatcherUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final AiRequestType TYPE = AiRequestType.CAPTIONS;

    @TempDir Path orders;

    private final ProductionAiTasks production = mock(ProductionAiTasks.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final AiSettings settings = mock(AiSettings.class);
    private final AiRequestRepository requests = mock(AiRequestRepository.class);
    private final AiHandlers handlers = mock(AiHandlers.class);
    private final AiTypeHandler handler = mock(AiTypeHandler.class);
    private final AiContextProvider context = mock(AiContextProvider.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final HeldOrders held = new HeldOrders();
    private final JsonMapper json = JsonMapper.builder().build();
    private AiDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        when(promotions.brandOf("promo")).thenReturn("b1");
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.of(orders.toString()));
        when(settings.dailyLimit()).thenReturn(10);
        when(settings.usedToday()).thenReturn(0L);
        when(settings.model(any())).thenReturn(ClaudeModel.SONNET);
        when(handlers.of(any())).thenReturn(Optional.empty());
        when(context.context(anyString(), anyString())).thenReturn(Map.of());
        when(production.queuedAiTasks()).thenReturn(List.of());
        when(production.blockedAiTasks()).thenReturn(List.of());
        dispatcher = new AiDispatcher(production, promotions, settings, requests, json, Clock.fixed(NOW, ZoneOffset.UTC),
                new TransactionTemplate(mock(PlatformTransactionManager.class)), handlers, List.of(context), held, new AiUrgentRule(48), events);
    }

    private static AiTask task(String id, AiRequestType type, int attempt, String model) {
        return new AiTask(id, type.taskType(), "promo", "Título " + id, "Meta " + id, List.of("i1", "i2"), attempt, model, NOW.minusSeconds(100), false);
    }

    private int run(AiTask... tasks) {
        when(production.queuedAiTasks()).thenReturn(List.of(tasks));
        return dispatcher.dispatchQueued();
    }

    private JsonNode written(String relative) throws IOException {
        return json.readTree(Files.readString(orders.resolve(relative)));
    }

    // ---- Lo que se retiene

    @Test
    void aTaskOfAnUnknownTypeIsKeptQueuedWithTheReason() {
        var unknown = new AiTask("t1", "AI_NO_EXISTE", "promo", "Título", "Meta", List.of(), 1, "SONNET", NOW);
        assertThat(run(unknown)).isZero();
        verify(production).keepQueued("t1", "Tipo de encargo desconocido: AI_NO_EXISTE");
        assertThat(held.current()).hasSize(1);
        var item = held.current().getFirst();
        assertThat(item.taskId()).isEqualTo("t1");
        assertThat(item.stationId()).isEqualTo("gen");
        assertThat(item.title()).isEqualTo("Título");
        assertThat(item.type()).isNull();
        assertThat(item.reason()).isEqualTo("Tipo de encargo desconocido: AI_NO_EXISTE");
    }

    @Test
    void aTaskWithoutPromotionIsKeptQueuedWithItsStation() {
        var general = new AiTask("t1", TYPE.taskType(), null, "Título", "Meta", List.of(), 1, "SONNET", NOW);
        assertThat(run(general)).isZero();
        String reason = "El encargo no tiene promoción: no se sabe a qué marca enviarlo.";
        verify(production).keepQueued("t1", reason);
        var item = held.current().getFirst();
        assertThat(item.stationId()).isEqualTo(TYPE.stationId());
        assertThat(item.type()).isEqualTo(TYPE);
        assertThat(item.reason()).isEqualTo(reason);
        assertThat(item.promotionId()).isNull();
    }

    @Test
    void anObsoleteOrderIsWithdrawnAndItsModuleIsToldWithoutLeavingAnything() {
        when(handlers.of(TYPE)).thenReturn(Optional.of(handler));
        when(handler.obsolete(any())).thenReturn(true);
        assertThat(run(task("t1", TYPE, 1, "SONNET"))).isZero();
        String why = "Retirada: ya no hacía falta enviarla";
        verify(production).withdrawAi("t1", why);
        verify(handler).onCancelled(any(AiJob.class), eq(why));
        verify(production, never()).keepQueued(anyString(), anyString());
        verify(production, never()).delegateToAi(anyString(), anyString(), anyString());
        assertThat(held.current()).isEmpty();
    }

    @Test
    void aBrandWithoutAnOrdersFolderKeepsTheTaskQueued() {
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.empty());
        assertThat(run(task("t1", TYPE, 1, "SONNET"))).isZero();
        verify(production).keepQueued("t1", "La marca no tiene carpeta de «Encargos». Indícala o créala en Marcas → Carpetas de Drive.");
        assertThat(held.current()).hasSize(1);
    }

    @Test
    void anUnavailableFolderBlocksTheTaskWithoutHoldingIt() {
        String missing = orders.resolve("no-existe").toString();
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.of(missing));
        assertThat(run(task("t1", TYPE, 1, "SONNET"))).isZero();
        verify(production).blockQueued("t1", "La carpeta de «Encargos» (" + missing + ") no está disponible en este "
                + "ordenador. ¿Está abierto Google Drive para ordenador? Saldrá sola cuando aparezca.", missing);
        assertThat(held.current()).isEmpty();
        assertThat(held.stalledProposals()).isEmpty();
    }

    @Test
    void anUnavailableFolderStallsTheProposalsOfAPromotion() {
        String missing = orders.resolve("no-existe").toString();
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.of(missing));
        run(task("t1", AiRequestType.WEEKLY_PROPOSALS, 1, "SONNET"));
        assertThat(held.stalledProposals()).containsExactly(new AiHeldOrders.Stalled("promo", AiHeldOrders.Cause.DRIVE_UNAVAILABLE, 0));
    }

    @Test
    void theDailyLimitKeepsTheTaskQueuedAndStallsItsProposals() {
        when(settings.dailyLimit()).thenReturn(5);
        when(settings.usedToday()).thenReturn(5L);
        assertThat(run(task("t1", AiRequestType.WEEKLY_PROPOSALS, 1, "SONNET"))).isZero();
        verify(production).keepQueued("t1", "Límite diario de encargos a Claude alcanzado (5). Sale mañana, o sube el límite en «Claude».");
        assertThat(held.stalledProposals()).containsExactly(new AiHeldOrders.Stalled("promo", AiHeldOrders.Cause.DAILY_LIMIT, 5));
        verify(production, never()).delegateToAi(anyString(), anyString(), anyString());
    }

    @Test
    void oneBelowTheDailyLimitStillGoesOut() {
        when(settings.dailyLimit()).thenReturn(5);
        when(settings.usedToday()).thenReturn(4L);
        assertThat(run(task("t1", TYPE, 1, "SONNET"))).isEqualTo(1);
    }

    @Test
    void typesThatDoNotCountInTheDailyLimitGoOutEvenWhenItIsReached() {
        when(settings.dailyLimit()).thenReturn(5);
        when(settings.usedToday()).thenReturn(9L);
        assertThat(run(task("t1", AiRequestType.PUBLER_SCHEDULE, 1, "SONNET"))).isEqualTo(1);
    }

    @Test
    void theStallsOfOtherTypesAreNotRecorded() {
        when(settings.dailyLimit()).thenReturn(5);
        when(settings.usedToday()).thenReturn(5L);
        run(task("t1", TYPE, 1, "SONNET"));
        assertThat(held.stalledProposals()).isEmpty();
    }

    @Test
    void aFailureWhileSendingKeepsTheTaskQueuedAndTheNextOneStillGoesOut() {
        when(promotions.brandOf("promo")).thenThrow(new IllegalStateException("se cayó")).thenReturn("b1");
        assertThat(run(task("t1", TYPE, 1, "SONNET"), task("t2", TYPE, 1, "SONNET"))).isEqualTo(1);
        verify(production).keepQueued("t1", "No se ha podido dejar en Drive: se cayó. Se vuelve a intentar en el siguiente envío.");
        verify(production).delegateToAi(eq("t2"), anyString(), anyString());
    }

    // ---- Lo que sale

    @Test
    void aTaskGoesOutAsAnAtomicFileAndIsDelegatedToClaude() throws IOException {
        assertThat(run(task("t1", TYPE, 1, "HAIKU"))).isEqualTo(1);
        assertThat(orders.resolve("para-claude/t1-1.json")).exists();
        assertThat(orders.resolve("de-claude")).isDirectory();
        try (var files = Files.list(orders.resolve("para-claude"))) {
            assertThat(files.map(f -> f.getFileName().toString())).containsExactly("t1-1.json");
        }
        ArgumentCaptor<AiRequest> saved = ArgumentCaptor.forClass(AiRequest.class);
        verify(requests).save(saved.capture());
        AiRequest sent = saved.getValue();
        assertThat(sent.taskId()).isEqualTo("t1");
        assertThat(sent.brandId()).isEqualTo("b1");
        assertThat(sent.promotionId()).isEqualTo("promo");
        assertThat(sent.type()).isEqualTo(TYPE);
        assertThat(sent.model()).isEqualTo(ClaudeModel.HAIKU);
        assertThat(sent.attempt()).isEqualTo(1);
        assertThat(sent.status()).isEqualTo(AiRequest.Status.SENT);
        assertThat(sent.requestPath()).isEqualTo(orders.resolve("para-claude/t1-1.json").toString());
        assertThat(sent.sentAt()).isEqualTo(NOW);
        verify(production).delegateToAi("t1", "HAIKU", "Encargada a Claude Haiku (intento 1): espera su resultado en «de-claude».");
        assertThat(written("para-claude/t1-1.json").path("idempotencyKey").asString()).isEqualTo(sent.id().value());
    }

    @Test
    void theRequestFileCarriesTheContractFields() throws IOException {
        when(promotions.rulesFor("promo")).thenReturn(List.of("regla de la promoción"));
        run(task("t1", TYPE, 1, "SONNET"));
        JsonNode file = written("para-claude/t1-1.json");
        assertThat(file.path("contract").asString()).isEqualTo("socialhub.task-request");
        assertThat(file.path("version").asInt()).isEqualTo(1);
        assertThat(file.path("taskId").asString()).isEqualTo("t1");
        assertThat(file.path("brand").asString()).isEqualTo("b1");
        assertThat(file.path("promotion").asString()).isEqualTo("promo");
        assertThat(file.path("type").asString()).isEqualTo(TYPE.contractType());
        assertThat(file.path("goal").asString()).isEqualTo("Meta t1");
        assertThat(file.path("inputs").path("title").asString()).isEqualTo("Título t1");
        assertThat(file.path("inputs").path("items").size()).isEqualTo(2);
        assertThat(file.path("model").asString()).isEqualTo("sonnet");
        assertThat(file.path("origin").asString()).isEqualTo("auto");
        assertThat(file.path("urgent").asBoolean()).isFalse();
        assertThat(file.has("deadline")).isFalse();
        assertThat(file.path("rules").get(0).asString()).isEqualTo("regla de la promoción");
        assertThat(file.path("rules").size()).isEqualTo(1 + AiStandingRules.forType(TYPE).size());
        assertThat(file.path("inputs").has("brand_identity")).isFalse();
        assertThat(file.path("inputs").has("human_answers")).isFalse();
    }

    @Test
    void anOrderByHandIsMarkedManualAndUrgent() throws IOException {
        run(new AiTask("t1", TYPE.taskType(), "promo", "T", "G", List.of("i"), 1, "SONNET", NOW, true));
        JsonNode file = written("para-claude/t1-1.json");
        assertThat(file.path("origin").asString()).isEqualTo("manual");
        assertThat(file.path("urgent").asBoolean()).isTrue();
        ArgumentCaptor<AiRequest> saved = ArgumentCaptor.forClass(AiRequest.class);
        verify(requests).save(saved.capture());
        assertThat(saved.getValue().urgent()).isTrue();
    }

    @Test
    void aTypeThatRunsOnThePcGoesToItsOwnFolder() {
        run(task("t1", AiRequestType.PUBLER_SCHEDULE, 1, "SONNET"));
        assertThat(orders.resolve("para-claude-pc/t1-1.json")).exists();
        assertThat(orders.resolve("para-claude/t1-1.json")).doesNotExist();
    }

    @Test
    void thePublerOrderDoesNotCarryTheWorkTitle() throws IOException {
        run(task("t1", AiRequestType.PUBLER_SCHEDULE, 1, "SONNET"));
        JsonNode file = written("para-claude-pc/t1-1.json");
        assertThat(file.path("goal").asString()).isEqualTo(AiDispatcher.PUBLER_GOAL);
        assertThat(file.path("inputs").path("title").asString()).isEqualTo(AiRequestType.PUBLER_SCHEDULE.label());
    }

    @Test
    void theIdentityTheContextsAndTheHandlerAddTheirInputs() throws IOException {
        when(promotions.identityForAi("promo")).thenReturn(Map.of("nombre", "El DeLito", "call_to_action", "Compra el libro"));
        when(context.context("promo", "b1")).thenReturn(Map.of("memoria", "editorial"));
        when(handlers.of(TYPE)).thenReturn(Optional.of(handler));
        when(handler.inputs(any())).thenReturn(Map.of("extra", 7));
        run(task("t1", TYPE, 1, "SONNET"));
        JsonNode inputs = written("para-claude/t1-1.json").path("inputs");
        assertThat(inputs.path("brand_identity").path("nombre").asString()).isEqualTo("El DeLito");
        assertThat(inputs.path("memoria").asString()).isEqualTo("editorial");
        assertThat(inputs.path("extra").asInt()).isEqualTo(7);
        // Reglas de escritura (llamada a la acción) y habilidades propias del tipo
        assertThat(inputs.has("call_to_action_options")).isTrue();
        assertThat(inputs.has("call_to_action_rule")).isTrue();
        assertThat(inputs.path("skills").size()).isPositive();
        assertThat(inputs.path("skills_note").asString()).isEqualTo(AiSkills.NOTE);
    }

    @Test
    void aTypeWithoutSkillsOrWritingRulesAddsNeitherToItsInputs() throws IOException {
        when(promotions.identityForAi("promo")).thenReturn(Map.of("call_to_action", "Compra el libro"));
        run(task("t1", AiRequestType.WEEKLY_PROPOSALS, 1, "SONNET"));
        JsonNode inputs = written("para-claude/t1-1.json").path("inputs");
        assertThat(inputs.has("skills")).isFalse();
        assertThat(inputs.has("skills_note")).isFalse();
        assertThat(inputs.has("call_to_action_rule")).isFalse();
    }

    @Test
    void theAnswersOfRaulAreSentOldestFirst() throws IOException {
        var answers = List.of(new AiTask.HumanAnswer("¿P1?", "R1", NOW.minusSeconds(500)), new AiTask.HumanAnswer("¿P2?", "R2", NOW.minusSeconds(100)));
        run(new AiTask("t1", TYPE.taskType(), "promo", "T", "G", List.of("i"), 2, "SONNET", NOW, false, answers));
        JsonNode sent = written("para-claude/t1-2.json").path("inputs").path("human_answers");
        assertThat(sent.size()).isEqualTo(2);
        assertThat(sent.get(0).path("question").asString()).isEqualTo("¿P1?");
        assertThat(sent.get(0).path("answer").asString()).isEqualTo("R1");
        assertThat(sent.get(0).path("answered_at").asString()).isEqualTo(NOW.minusSeconds(500).toString());
        assertThat(sent.get(1).path("question").asString()).isEqualTo("¿P2?");
    }

    @Test
    void theDeadlineOfTheHandlerGoesInTheFileAndMakesItUrgentWhenItIsNear() throws IOException {
        when(handlers.of(TYPE)).thenReturn(Optional.of(handler));
        when(handler.inputs(any())).thenReturn(Map.of());
        when(handler.deadline(any())).thenReturn(NOW.plusSeconds(60));
        run(task("t1", TYPE, 1, "SONNET"));
        assertThat(written("para-claude/t1-1.json").path("deadline").asString()).isEqualTo(NOW.plusSeconds(60).toString());
    }

    @Test
    void contentDueSoonMakesTheOrderUrgent() throws IOException {
        when(handlers.of(TYPE)).thenReturn(Optional.of(handler));
        when(handler.inputs(any())).thenReturn(Map.of());
        when(handler.contentDueAt(any())).thenReturn(NOW.plusSeconds(60));
        run(task("t1", TYPE, 1, "SONNET"));
        assertThat(written("para-claude/t1-1.json").path("urgent").asBoolean()).isTrue();
    }

    @Test
    void aFileThatAlreadyExistsIsNotOverwritten() throws IOException {
        Files.createDirectories(orders.resolve("para-claude"));
        Files.writeString(orders.resolve("para-claude/t1-1.json"), "viejo");
        Files.writeString(orders.resolve("para-claude/t1-1_2.json"), "viejo2");
        run(task("t1", TYPE, 1, "SONNET"));
        assertThat(orders.resolve("para-claude/t1-1_3.json")).exists();
        assertThat(Files.readString(orders.resolve("para-claude/t1-1.json"))).isEqualTo("viejo");
        assertThat(Files.readString(orders.resolve("para-claude/t1-1_2.json"))).isEqualTo("viejo2");
    }

    @Test
    void theFirstTwoAttemptsKeepTheModelAndTheThirdGoesUpOneLevel() {
        when(settings.model(TYPE)).thenReturn(ClaudeModel.SONNET);
        run(task("a", TYPE, 2, "HAIKU"), task("b", TYPE, 3, "HAIKU"), task("c", TYPE, 3, "OPUS"), task("d", TYPE, 4, "SONNET"));
        verify(production).delegateToAi(eq("a"), eq("HAIKU"), anyString());
        verify(production).delegateToAi(eq("b"), eq("OPUS"), anyString());
        verify(production).delegateToAi(eq("c"), eq("OPUS"), anyString());
        verify(production).delegateToAi(eq("d"), eq("OPUS"), anyString());
    }

    @Test
    void aFailureWhileSavingRemovesTheFileAndKeepsTheTaskQueued() throws IOException {
        org.mockito.Mockito.doThrow(new IllegalStateException("la sustituyeron")).when(requests).save(any());
        assertThat(run(task("t1", TYPE, 1, "SONNET"))).isZero();
        assertThat(orders.resolve("para-claude/t1-1.json")).doesNotExist();
        verify(production).keepQueued("t1", "No se ha podido dejar en Drive: la sustituyeron. Se vuelve a intentar en el siguiente envío.");
        verify(production, never()).delegateToAi(anyString(), anyString(), anyString());
    }

    @Test
    void aRetryTellsTheHandlerWhereTheLastRequestWas() {
        when(handlers.of(TYPE)).thenReturn(Optional.of(handler));
        when(handler.inputs(any())).thenReturn(Map.of());
        var before = AiRequest.sent(com.socialhub.ai.domain.AiRequestId.random(), "t1", "b1", "promo", TYPE, ClaudeModel.SONNET, 1,
                "/drive/t1-1.json", NOW.minusSeconds(900), false);
        when(requests.ofTask("t1")).thenReturn(List.of(before));
        run(task("t1", TYPE, 2, "SONNET"));
        ArgumentCaptor<AiJob> job = ArgumentCaptor.forClass(AiJob.class);
        verify(handler).inputs(job.capture());
        assertThat(job.getValue().requestPath()).isEqualTo("/drive/t1-1.json");
        assertThat(job.getValue().brandId()).isEqualTo("b1");
        assertThat(job.getValue().taskId()).isEqualTo("t1");
    }

    @Test
    void aFirstSendHasNoPreviousRequestPath() {
        when(handlers.of(TYPE)).thenReturn(Optional.of(handler));
        when(handler.inputs(any())).thenReturn(Map.of());
        run(task("t1", TYPE, 1, "SONNET"));
        ArgumentCaptor<AiJob> job = ArgumentCaptor.forClass(AiJob.class);
        verify(handler).inputs(job.capture());
        assertThat(job.getValue().requestPath()).isNull();
    }

    // ---- Propuestas bloqueadas por Drive

    private ProductionAiTasks.BlockedAi blocked(AiRequestType type, String promotion, String waitingFor) {
        var t = new AiTask("b1", type.taskType(), promotion, "T", "G", List.of(), 1, "SONNET", NOW);
        return new ProductionAiTasks.BlockedAi(t, waitingFor);
    }

    @Test
    void proposalsBlockedByAMissingFolderKeepTheirReasonOnLaterRounds() {
        String missing = orders.resolve("no-existe").toString();
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.of(missing));
        when(production.blockedAiTasks()).thenReturn(List.of(blocked(AiRequestType.WEEKLY_PROPOSALS, "promo", missing)));
        dispatcher.dispatchQueued();
        assertThat(held.stalledProposals()).containsExactly(new AiHeldOrders.Stalled("promo", AiHeldOrders.Cause.DRIVE_UNAVAILABLE, 0));
    }

    @Test
    void blockedTasksThatDoNotMatchAreNotStalled() {
        String missing = orders.resolve("no-existe").toString();
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.of(missing));
        when(production.blockedAiTasks()).thenReturn(List.of(
                blocked(AiRequestType.WEEKLY_PROPOSALS, null, missing),
                blocked(TYPE, "promo", missing),
                blocked(AiRequestType.WEEKLY_PROPOSALS, "promo", "/otra/carpeta")));
        dispatcher.dispatchQueued();
        assertThat(held.stalledProposals()).isEmpty();
    }

    @Test
    void blockedProposalsWhoseFolderIsBackAreNotStalled() {
        when(production.blockedAiTasks()).thenReturn(List.of(blocked(AiRequestType.WEEKLY_PROPOSALS, "promo", orders.toString())));
        dispatcher.dispatchQueued();
        assertThat(held.stalledProposals()).isEmpty();
    }

    @Test
    void aFailureCheckingABlockedTaskDoesNotStopTheRest() {
        String missing = orders.resolve("no-existe").toString();
        when(promotions.brandOf("promo")).thenThrow(new IllegalStateException("x")).thenReturn("b1");
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.of(missing));
        when(production.blockedAiTasks()).thenReturn(List.of(
                blocked(AiRequestType.WEEKLY_PROPOSALS, "promo", missing), blocked(AiRequestType.WEEKLY_PROPOSALS, "promo", missing)));
        dispatcher.dispatchQueued();
        assertThat(held.stalledProposals()).hasSize(1);
    }

    // ---- Avisos a la pantalla

    @Test
    void theScreenIsToldOnlyWhenWhatIsHeldChanges() {
        var unknown = new AiTask("t1", "AI_NO_EXISTE", "promo", "Título", "Meta", List.of(), 1, "SONNET", NOW);
        run(unknown);
        verify(events, times(1)).publishEvent(isA(FactoryChanged.class));
        run(unknown);
        verify(events, times(1)).publishEvent(isA(FactoryChanged.class));
        run();
        verify(events, times(2)).publishEvent(isA(FactoryChanged.class));
    }

    @Test
    void nothingHeldAndNothingChangedSendsNoEvent() {
        run();
        verify(events, never()).publishEvent(isA(FactoryChanged.class));
    }
}
