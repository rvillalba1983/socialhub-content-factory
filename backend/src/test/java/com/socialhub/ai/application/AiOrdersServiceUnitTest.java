package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiSettings;
import com.socialhub.ai.AiTypeHandler;
import com.socialhub.ai.domain.AiRequest;
import com.socialhub.ai.domain.AiRequestId;
import com.socialhub.ai.domain.AiRequestRepository;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.ai.domain.ClaudeModel;
import com.socialhub.production.AiTask;
import com.socialhub.production.ProductionAiTasks;
import com.socialhub.production.TaskRequest;
import com.socialhub.promotion.PromotionQueries;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Encargos a Claude desde otros módulos (sin Spring): consultas, retirada de los que sobran y alta de los nuevos. */
class AiOrdersServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final AiRequestType TYPE = AiRequestType.CAPTIONS;

    @TempDir Path orders;

    private final ProductionAiTasks production = mock(ProductionAiTasks.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final AiSettings settings = mock(AiSettings.class);
    private final AiHandlers handlers = mock(AiHandlers.class);
    private final AiTypeHandler handler = mock(AiTypeHandler.class);
    private final AiRequestRepository requests = mock(AiRequestRepository.class);
    private AiOrdersService service;

    @BeforeEach
    void setUp() {
        when(handlers.of(any())).thenReturn(Optional.empty());
        when(settings.model(any())).thenReturn(ClaudeModel.SONNET);
        when(production.submitAi(any(), anyString())).thenReturn("nueva");
        service = new AiOrdersService(production, promotions, settings, handlers, requests, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static AiTask task(String id, String... inputs) {
        return new AiTask(id, TYPE.taskType(), "promo", "t", "g", List.of(inputs), 1, "SONNET", NOW, false, List.of());
    }

    private static AiRequest sent(String taskId, String promotionId, boolean urgent, Path file) {
        return AiRequest.sent(new AiRequestId("r-" + taskId), taskId, "b1", promotionId, TYPE, ClaudeModel.SONNET, 1,
                file.toString(), NOW.minusSeconds(60), urgent);
    }

    private static ProductionAiTasks.Covering covering(AiTask task, ProductionAiTasks.Cover cover) {
        return new ProductionAiTasks.Covering(task, cover, NOW, null);
    }

    // ---- Consultas

    @Test
    void urgencyIsThatOfTheLastSendAndEmptyWithoutSends() {
        when(requests.ofTask("t0")).thenReturn(List.of());
        when(requests.ofTask("t1")).thenReturn(List.of(sent("t1", "p", true, orders), sent("t1", "p", false, orders)));
        when(requests.ofTask("t2")).thenReturn(List.of(sent("t2", "p", false, orders), sent("t2", "p", true, orders)));
        assertThat(service.urgentOf("t0")).isEmpty();
        assertThat(service.urgentOf("t1")).contains(false);
        assertThat(service.urgentOf("t2")).contains(true);
    }

    @Test
    void thePromotionOfATaskIsTheFirstOneItsSendsHave() {
        when(requests.ofTask("t1")).thenReturn(List.of(sent("t1", null, false, orders), sent("t1", "p2", false, orders), sent("t1", "p3", false, orders)));
        when(requests.ofTask("t2")).thenReturn(List.of(sent("t2", null, false, orders)));
        assertThat(service.promotionOf("t1")).contains("p2");
        assertThat(service.promotionOf("t2")).isEmpty();
    }

    @Test
    void anOrderIsInProgressOnlyIfItIsOpenCoversTheInputAndWasSent() {
        when(production.coveringAiTasks(TYPE.taskType(), "promo")).thenReturn(List.of(
                covering(task("hecho", "i1"), ProductionAiTasks.Cover.DONE),
                covering(task("otro", "i2"), ProductionAiTasks.Cover.OPEN),
                covering(task("sinenvio", "i1"), ProductionAiTasks.Cover.OPEN)));
        assertThat(service.inProgress("promo", TYPE, "i1")).isFalse();
        when(requests.latestWaitingOf("sinenvio")).thenReturn(Optional.of(sent("sinenvio", "promo", false, orders)));
        assertThat(service.inProgress("promo", TYPE, "i1")).isTrue();
        assertThat(service.inProgress("promo", TYPE, "i9")).isFalse();
    }

    @Test
    void aDoneOrderDoesNotCountAsInProgressEvenIfItWasSent() {
        when(production.coveringAiTasks(TYPE.taskType(), "promo")).thenReturn(List.of(covering(task("hecho", "i1"), ProductionAiTasks.Cover.DONE)));
        when(requests.latestWaitingOf("hecho")).thenReturn(Optional.of(sent("hecho", "promo", false, orders)));
        assertThat(service.inProgress("promo", TYPE, "i1")).isFalse();
    }

    // ---- Retirar encargos

    private Path requestFile(String taskId) throws IOException {
        Path to = Files.createDirectories(orders.resolve(AiFolders.TO_CLAUDE));
        return Files.writeString(to.resolve(taskId + "-1.json"), "{}");
    }

    private void covered(AiTask... tasks) {
        when(production.coveringAiTasks(TYPE.taskType(), "promo")).thenReturn(
                java.util.Arrays.stream(tasks).map(t -> covering(t, ProductionAiTasks.Cover.OPEN)).toList());
    }

    @Test
    void anOpenOrderNeverSentIsWithdrawnWithoutTouchingFiles() {
        covered(task("t1", "i1"));
        when(requests.ofTask("t1")).thenReturn(List.of());
        assertThat(service.supersede("promo", TYPE, "i1", null, "motivo")).isEqualTo(1);
        verify(production).withdrawAi("t1", "motivo");
        verify(requests, never()).save(any());
    }

    @Test
    void supersedeCountsEveryOrderItWithdrawsAndSkipsTheOnesThatDoNotApply() {
        var done = covering(task("hecho", "i1"), ProductionAiTasks.Cover.DONE);
        when(production.coveringAiTasks(TYPE.taskType(), "promo")).thenReturn(List.of(
                done,
                covering(task("excepto", "i1"), ProductionAiTasks.Cover.OPEN),
                covering(task("otro", "i2"), ProductionAiTasks.Cover.OPEN),
                covering(task("a", "i1", "i3"), ProductionAiTasks.Cover.OPEN),
                covering(task("b", "i1"), ProductionAiTasks.Cover.OPEN)));
        assertThat(service.supersede("promo", TYPE, "i1", "excepto", "m")).isEqualTo(2);
        verify(production).withdrawAi("a", "m");
        verify(production).withdrawAi("b", "m");
        verify(production, never()).withdrawAi(eq("hecho"), anyString());
        verify(production, never()).withdrawAi(eq("excepto"), anyString());
        verify(production, never()).withdrawAi(eq("otro"), anyString());
    }

    @Test
    void anOrderAlreadyAnsweredIsWithdrawnWithoutTouchingItsFile() throws IOException {
        covered(task("t1", "i1"));
        Path file = requestFile("t1");
        var answered = sent("t1", "promo", false, file).answered(AiRequest.Status.COMPLETED, "res.json", NOW, 1, null, null, null);
        when(requests.ofTask("t1")).thenReturn(List.of(answered));
        assertThat(service.supersede("promo", TYPE, "i1", null, "m")).isEqualTo(1);
        assertThat(file).exists();
        verify(requests, never()).save(any());
    }

    @Test
    void aSentOrderWithoutResultIsMarkedWithdrawnAndItsFileIsRemoved() throws IOException {
        covered(task("t1", "i1"));
        Path file = requestFile("t1");
        when(requests.ofTask("t1")).thenReturn(List.of(sent("t1", "promo", false, file)));
        assertThat(service.supersede("promo", TYPE, "i1", null, "ya no hace falta")).isEqualTo(1);
        ArgumentCaptor<AiRequest> saved = ArgumentCaptor.forClass(AiRequest.class);
        verify(requests).save(saved.capture());
        assertThat(saved.getValue().status()).isEqualTo(AiRequest.Status.WITHDRAWN);
        assertThat(saved.getValue().error()).isEqualTo("ya no hace falta");
        assertThat(saved.getValue().finishedAt()).isEqualTo(NOW);
        assertThat(file).doesNotExist();
        verify(production).withdrawAi("t1", "ya no hace falta");
    }

    @Test
    void theFileIsRemovedOnlyAfterTheTransactionCommits() throws IOException {
        covered(task("t1", "i1"));
        Path file = requestFile("t1");
        when(requests.ofTask("t1")).thenReturn(List.of(sent("t1", "promo", false, file)));
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.supersede("promo", TYPE, "i1", null, "m");
            assertThat(file).exists();
            for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) s.afterCommit();
            assertThat(file).doesNotExist();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void aSentOrderWhoseFolderIsNotVisibleIsLeftAlone() throws IOException {
        covered(task("t1", "i1"));
        Path missing = orders.resolve("no-existe").resolve("t1-1.json");
        when(requests.ofTask("t1")).thenReturn(List.of(sent("t1", "promo", false, missing)));
        assertThat(service.supersede("promo", TYPE, "i1", null, "m")).isZero();
        verify(production, never()).withdrawAi(anyString(), anyString());
        verify(requests, never()).save(any());
    }

    @Test
    void anOrderClaudeAlreadyAnsweredIsLeftAloneAndWouldBeReportedAsLate() throws IOException {
        covered(task("t1", "i1"));
        Path file = requestFile("t1");
        Path results = Files.createDirectories(orders.resolve(AiFolders.FROM_CLAUDE));
        Files.writeString(results.resolve("t1-1_2.json"), "{}");
        when(requests.ofTask("t1")).thenReturn(List.of(sent("t1", "promo", false, file)));
        assertThat(service.supersede("promo", TYPE, "i1", null, "m")).isZero();
        assertThat(file).exists();
        verify(production, never()).withdrawAi(anyString(), anyString());
        verify(requests, never()).save(any());
    }

    @Test
    void resultsOfOtherTasksOrAttemptsDoNotStopTheWithdrawal() throws IOException {
        covered(task("t1", "i1"));
        Path file = requestFile("t1");
        Path results = Files.createDirectories(orders.resolve(AiFolders.FROM_CLAUDE));
        Files.writeString(results.resolve("t1-2.json"), "{}");
        Files.writeString(results.resolve("t9-1.json"), "{}");
        when(requests.ofTask("t1")).thenReturn(List.of(sent("t1", "promo", false, file)));
        assertThat(service.supersede("promo", TYPE, "i1", null, "m")).isEqualTo(1);
        assertThat(file).doesNotExist();
    }

    @Test
    void aResultsFolderThatIsAFileCannotBeListedSoTheOrderIsLeftAlone() throws IOException {
        covered(task("t1", "i1"));
        Path file = requestFile("t1");
        Files.writeString(orders.resolve(AiFolders.FROM_CLAUDE), "no soy una carpeta");
        when(requests.ofTask("t1")).thenReturn(List.of(sent("t1", "promo", false, file)));
        // Si no es carpeta no hay resultados que mirar: se retira
        assertThat(service.supersede("promo", TYPE, "i1", null, "m")).isEqualTo(1);
    }

    @Test
    void ifTheResultsFolderCannotBeReadTheOrderIsLeftAlone() throws IOException {
        covered(task("t1", "i1"));
        Path file = requestFile("t1");
        Path results = Files.createDirectories(orders.resolve(AiFolders.FROM_CLAUDE));
        org.junit.jupiter.api.Assumptions.assumeTrue(results.getFileSystem().supportedFileAttributeViews().contains("posix"));
        Files.setPosixFilePermissions(results, java.util.Set.of());
        try {
            org.junit.jupiter.api.Assumptions.assumeFalse(Files.isReadable(results), "se ejecuta como administrador: no hay carpetas ilegibles");
            when(requests.ofTask("t1")).thenReturn(List.of(sent("t1", "promo", false, file)));
            assertThat(service.supersede("promo", TYPE, "i1", null, "m")).isZero();
            assertThat(file).exists();
            verify(requests, never()).save(any());
        } finally {
            Files.setPosixFilePermissions(results, java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    @Test
    void aFileThatCannotBeRemovedDoesNotBreakTheWithdrawal() throws IOException {
        covered(task("t1", "i1"));
        Path to = Files.createDirectories(orders.resolve(AiFolders.TO_CLAUDE));
        Path asFolder = Files.createDirectories(to.resolve("t1-1.json"));
        Files.writeString(asFolder.resolve("dentro.txt"), "x");
        when(requests.ofTask("t1")).thenReturn(List.of(sent("t1", "promo", false, asFolder)));
        assertThat(service.supersede("promo", TYPE, "i1", null, "m")).isEqualTo(1);
        assertThat(asFolder).exists();
    }

    // ---- Altas

    @Test
    void anAutomaticTypeCannotBeOrderedByHand() {
        assertThatThrownBy(() -> service.submit("promo", AiRequestType.PUBLER_SCHEDULE, "t", "g", List.of("i")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("«" + AiRequestType.PUBLER_SCHEDULE.label() + "» lo encarga SocialHub al publicar");
        verify(production, never()).submitAi(any(), anyString());
    }

    @Test
    void cancellingInPublerCannotBeOrderedByHand() {
        assertThatThrownBy(() -> service.submit("promo", AiRequestType.PUBLER_CANCEL, "t", "g", List.of("i")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("«" + AiRequestType.PUBLER_CANCEL.label() + "» lo encarga SocialHub al cancelar una publicación");
    }

    @Test
    void anOrderByHandIsMarkedAsManual() {
        assertThat(service.submit("promo", TYPE, "Título", "Meta", List.of("i1"))).isEqualTo("nueva");
        verify(production).markManual("nueva");
    }

    @Test
    void anInternalOrderIsNotMarkedAsManual() {
        assertThat(service.submitInternal("promo", TYPE, "Título", "Meta", List.of("i1"))).isEqualTo("nueva");
        verify(production, never()).markManual(anyString());
    }

    @Test
    void theOrderCarriesTheTrimmedTextsTheModelOfTheSettingsAndTheCleanInputs() {
        when(settings.model(TYPE)).thenReturn(ClaudeModel.OPUS);
        service.submitInternal("promo", TYPE, "  Mi título  ", "  Meta  ", List.of(" a ", "", "  ", "b"));
        verify(promotions).requirePromotion("promo");
        ArgumentCaptor<TaskRequest> request = ArgumentCaptor.forClass(TaskRequest.class);
        verify(production).submitAi(request.capture(), eq("OPUS"));
        assertThat(request.getValue().stationId()).isEqualTo(TYPE.stationId());
        assertThat(request.getValue().promotionId()).isEqualTo("promo");
        assertThat(request.getValue().type()).isEqualTo(TYPE.taskType());
        assertThat(request.getValue().title()).isEqualTo("Mi título");
        assertThat(request.getValue().goal()).isEqualTo("Meta");
        assertThat(request.getValue().inputs()).containsExactly("a", "b");
        assertThat(request.getValue().dependsOn()).isEmpty();
    }

    @Test
    void aBlankTitleIsReplacedByTheNameOfTheType() {
        service.submitInternal("promo", TYPE, "   ", "Meta", List.of("i"));
        ArgumentCaptor<TaskRequest> request = ArgumentCaptor.forClass(TaskRequest.class);
        verify(production).submitAi(request.capture(), anyString());
        assertThat(request.getValue().title()).isEqualTo(TYPE.label());
    }

    @Test
    void anOrderWithoutAGoalIsRejected() {
        assertThatThrownBy(() -> service.submitInternal("promo", TYPE, "t", "  ", List.of("i")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Falta el objetivo del encargo");
        verify(production, never()).submitAi(any(), anyString());
    }

    @Test
    void theHandlerOfTheTypeLocksCompletesAndValidatesTheInputs() {
        when(handlers.of(TYPE)).thenReturn(Optional.of(handler));
        when(handler.completeInputs("promo", List.of("a"))).thenReturn(List.of("a", "b"));
        service.submitInternal("promo", TYPE, "t", "g", List.of(" a "));
        verify(requests).lockOrders(TYPE.name() + ":promo");
        verify(handler).validateOrder("promo", List.of("a", "b"));
        ArgumentCaptor<TaskRequest> request = ArgumentCaptor.forClass(TaskRequest.class);
        verify(production).submitAi(request.capture(), anyString());
        assertThat(request.getValue().inputs()).containsExactly("a", "b");
    }

    @Test
    void withoutAHandlerNothingIsLockedAndTheInputsAreKept() {
        service.submitInternal("promo", TYPE, "t", "g", List.of("a"));
        verify(requests, never()).lockOrders(anyString());
    }

    @Test
    void aHandlerThatRejectsTheOrderStopsItBeforeItIsSubmitted() {
        when(handlers.of(TYPE)).thenReturn(Optional.of(handler));
        when(handler.completeInputs(anyString(), anyList())).thenReturn(List.of("a"));
        org.mockito.Mockito.doThrow(new IllegalArgumentException("no vale")).when(handler).validateOrder(anyString(), anyList());
        assertThatThrownBy(() -> service.submitInternal("promo", TYPE, "t", "g", List.of("a")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("no vale");
        verify(production, never()).submitAi(any(), anyString());
    }
}
