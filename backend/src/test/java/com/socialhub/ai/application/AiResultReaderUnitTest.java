package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiTypeHandler;
import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequest;
import com.socialhub.ai.domain.AiRequestId;
import com.socialhub.ai.domain.AiRequestRepository;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.ai.domain.AiResultFile;
import com.socialhub.ai.domain.AiResultFileRepository;
import com.socialhub.ai.domain.ClaudeModel;
import com.socialhub.production.AiTask;
import com.socialhub.production.ProductionAiTasks;
import com.socialhub.promotion.PromotionQueries;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Lectura de los resultados de Claude (sin Spring): qué se lee, qué se ignora y qué hace cada estado con la tarea que esperaba. */
class AiResultReaderUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String TASK = "t1";

    @TempDir Path orders;

    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final ProductionAiTasks production = mock(ProductionAiTasks.class);
    private final AiRequestRepository requests = mock(AiRequestRepository.class);
    private final AiResultFileRepository files = mock(AiResultFileRepository.class);
    private final ResultValidator validator = mock(ResultValidator.class);
    private final AiHandlers handlers = mock(AiHandlers.class);
    private final AiTypeHandler handler = mock(AiTypeHandler.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final TransactionTemplate transactions = new TransactionTemplate(mock(PlatformTransactionManager.class));
    private AiResultReader reader;
    private Path dir;
    private final AiRequest request = AiRequest.sent(new AiRequestId("r1"), TASK, "b1", "promo", AiRequestType.CAPTIONS,
            ClaudeModel.SONNET, 1, "req.json", NOW.minusSeconds(600), false);
    private final AiTask task = new AiTask(TASK, "socialhub.captions", "promo", "Título", "Meta", List.of("in"), 1, "SONNET", NOW.minusSeconds(900),
            false, List.of());

    @BeforeEach
    void setUp() throws IOException {
        dir = Files.createDirectory(orders.resolve(AiFolders.FROM_CLAUDE));
        when(promotions.brandIds()).thenReturn(List.of("b1"));
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.of(orders.toString()));
        when(validator.validate(any())).thenReturn(List.of());
        when(requests.latestWaitingOf(TASK)).thenReturn(Optional.of(request));
        when(requests.latestNeedsHumanOf(anyString())).thenReturn(Optional.empty());
        when(requests.latestWithdrawnOf(anyString())).thenReturn(Optional.empty());
        when(production.awaitingAiResult(TASK)).thenReturn(Optional.of(task));
        when(production.waitingAiTask(TASK)).thenReturn(Optional.of(task));
        when(production.aiTask(TASK)).thenReturn(Optional.of(task));
        when(handlers.of(any())).thenReturn(Optional.empty());
        when(handler.apply(any(), any(), any())).thenReturn("aplicado");
        reader = new AiResultReader(promotions, production, requests, files, validator, json, clock, transactions, handlers);
    }

    private Path write(String name, String content, Instant modified) throws IOException {
        Path file = dir.resolve(name);
        Files.writeString(file, content);
        Files.setLastModifiedTime(file, FileTime.from(modified));
        return file;
    }

    /** Un resultado de Claude para la tarea, ya asentado, leído con una pasada. */
    private int read(String status, String extra) throws IOException {
        write("result.json", "{\"taskId\":\"" + TASK + "\",\"status\":\"" + status + "\"" + (extra.isEmpty() ? "" : "," + extra) + "}",
                NOW.minusSeconds(10));
        return reader.readAll();
    }

    private AiRequest saved() {
        ArgumentCaptor<AiRequest> captor = ArgumentCaptor.forClass(AiRequest.class);
        verify(requests).save(captor.capture());
        return captor.getValue();
    }

    private AiResultFile recorded() {
        ArgumentCaptor<AiResultFile> captor = ArgumentCaptor.forClass(AiResultFile.class);
        verify(files).save(captor.capture());
        return captor.getValue();
    }

    private void withHandler(AiRequestType type) {
        when(handlers.of(type)).thenReturn(Optional.of(handler));
    }

    // ---- Qué archivos se leen

    @Test
    void aBrandWithoutAnOrdersFolderOrWithAMissingOneIsSkipped() throws IOException {
        write("a.json", "{}", NOW.minusSeconds(10));
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.empty());
        assertThat(reader.readAll()).isZero();
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.of(orders.resolve("no-existe").toString()));
        assertThat(reader.readAll()).isZero();
        verify(files, never()).save(any());
    }

    @Test
    void aBrandWithoutItsFromClaudeFolderIsSkipped() throws IOException {
        Path other = Files.createDirectory(orders.resolve("otra"));
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.of(other.toString()));
        assertThat(reader.readAll()).isZero();
        verify(files, never()).save(any());
    }

    @Test
    void everyBrandIsReadNotJustTheFirst() throws IOException {
        Path second = Files.createDirectories(orders.resolve("marca2").resolve(AiFolders.FROM_CLAUDE));
        when(promotions.brandIds()).thenReturn(List.of("b0", "b1", "b2"));
        when(promotions.brandOrdersFolder("b0")).thenReturn(Optional.empty());
        when(promotions.brandOrdersFolder("b2")).thenReturn(Optional.of(orders.resolve("marca2").toString()));
        write("uno.json", "no es json", NOW.minusSeconds(10));
        Files.writeString(second.resolve("dos.json"), "tampoco");
        Files.setLastModifiedTime(second.resolve("dos.json"), FileTime.from(NOW.minusSeconds(10)));
        assertThat(reader.readAll()).isEqualTo(2);
    }

    @Test
    void onlyJsonFilesAreReadInAlphabeticalOrderIgnoringCaseOfTheExtension() throws IOException {
        write("b.json", "mal", NOW.minusSeconds(10));
        write("a.JSON", "mal", NOW.minusSeconds(10));
        write("c.txt", "mal", NOW.minusSeconds(10));
        Files.createDirectory(dir.resolve("d.json"));
        assertThat(reader.readAll()).isEqualTo(2);
        InOrder order = Mockito.inOrder(files);
        ArgumentCaptor<AiResultFile> captor = ArgumentCaptor.forClass(AiResultFile.class);
        order.verify(files, Mockito.times(2)).save(captor.capture());
        assertThat(captor.getAllValues()).extracting(f -> Path.of(f.path()).getFileName().toString()).containsExactly("a.JSON", "b.json");
    }

    @Test
    void aFileStillSettlingIsLeftForLaterButOneQuietForThreeSecondsIsRead() throws IOException {
        write("quieto.json", "mal", NOW.minusSeconds(3));
        write("reciente.json", "mal", NOW.minusSeconds(3).plusMillis(1));
        assertThat(reader.readAll()).isEqualTo(1);
        assertThat(recorded().path()).endsWith("quieto.json");
    }

    @Test
    void aFileAlreadyReadWithThatDateIsNotReadAgain() throws IOException {
        Path file = write("viejo.json", "mal", NOW.minusSeconds(10));
        when(files.alreadyRead(eq(file.toString()), any())).thenReturn(true);
        assertThat(reader.readAll()).isZero();
        verify(files, never()).save(any());
    }

    // ---- Archivos que no valen

    @Test
    void aFileOverTwoMegabytesIsRejectedWithoutBeingParsed() throws IOException {
        write("grande.json", "{\"taskId\":\"x\"}" + " ".repeat((int) AiResultReader.MAX_BYTES), NOW.minusSeconds(10));
        reader.readAll();
        AiResultFile record = recorded();
        assertThat(record.outcome()).isEqualTo("INVALID");
        assertThat(record.note()).isEqualTo("Pasa de 2 MB");
        assertThat(record.requestId()).isNull();
        verify(validator, never()).validate(any());
    }

    @Test
    void aFileOfExactlyTwoMegabytesIsStillRead() throws IOException {
        String body = "{\"taskId\":\"\"}";
        write("justo.json", body + " ".repeat((int) AiResultReader.MAX_BYTES - body.length()), NOW.minusSeconds(10));
        reader.readAll();
        assertThat(recorded().note()).doesNotContain("2 MB");
        verify(validator).validate(any());
    }

    @Test
    void textThatIsNotJsonIsRecordedAsInvalid() throws IOException {
        write("roto.json", "{ esto no", NOW.minusSeconds(10));
        reader.readAll();
        AiResultFile record = recorded();
        assertThat(record.outcome()).isEqualTo("INVALID");
        assertThat(record.note()).startsWith("No es un JSON válido: ");
        assertThat(record.readAt()).isEqualTo(NOW);
    }

    @Test
    void anErrorWhileProcessingIsRecordedAndTheNextFileIsStillRead() throws IOException {
        write("a.json", "{\"taskId\":\"" + TASK + "\",\"status\":\"completed\"}", NOW.minusSeconds(10));
        write("b.json", "mal", NOW.minusSeconds(10));
        when(validator.validate(any())).thenThrow(new IllegalStateException("se rompió"));
        assertThat(reader.readAll()).isEqualTo(2);
        ArgumentCaptor<AiResultFile> captor = ArgumentCaptor.forClass(AiResultFile.class);
        verify(files, Mockito.times(2)).save(captor.capture());
        assertThat(captor.getAllValues().get(0).note()).isEqualTo("Error al procesarlo: se rompió");
        assertThat(captor.getAllValues().get(0).outcome()).isEqualTo("INVALID");
    }

    @Test
    void theNoteOfARecordIsCutAtTwoThousandCharacters() throws IOException {
        when(validator.validate(any())).thenReturn(List.of("x".repeat(3000)));
        read("completed", "");
        assertThat(recorded().note()).hasSize(2000);
    }

    // ---- No cumple el contrato

    @Test
    void aResultThatBreaksTheContractFailsTheTaskItWasWaitingFor() throws IOException {
        withHandler(AiRequestType.CAPTIONS);
        when(validator.validate(any())).thenReturn(List.of("e1", "e2", "e3", "e4", "e5", "e6", "e7"));
        read("completed", "");
        String detail = "No cumple el contrato task-result.v1: e1; e2; e3; e4; e5";
        verify(handler).onFailed(any(AiJob.class), eq("Resultado no válido: " + detail));
        AiRequest answer = saved();
        assertThat(answer.status()).isEqualTo(AiRequest.Status.INVALID);
        assertThat(answer.error()).isEqualTo(detail);
        verify(production).aiFailed(TASK, "Resultado no válido (result.json): " + detail);
        AiResultFile record = recorded();
        assertThat(record.outcome()).isEqualTo("INVALID");
        assertThat(record.requestId()).isEqualTo("r1");
        assertThat(record.note()).isEqualTo(detail);
    }

    @Test
    void aResultThatBreaksTheContractOfNoWaitingTaskIsOnlyRecorded() throws IOException {
        when(production.waitingAiTask(TASK)).thenReturn(Optional.empty());
        when(validator.validate(any())).thenReturn(List.of("e1"));
        read("completed", "");
        verify(requests, never()).save(any());
        verify(production, never()).aiFailed(anyString(), anyString());
        AiResultFile record = recorded();
        assertThat(record.outcome()).isEqualTo("INVALID");
        assertThat(record.requestId()).isNull();
        assertThat(record.note()).isEqualTo("No cumple el contrato task-result.v1: e1");
    }

    @Test
    void aResultThatBreaksTheContractWithoutAnyRequestIsOnlyRecorded() throws IOException {
        when(requests.latestWaitingOf(TASK)).thenReturn(Optional.empty());
        when(validator.validate(any())).thenReturn(List.of("e1"));
        read("completed", "");
        verify(production, never()).aiFailed(anyString(), anyString());
        assertThat(recorded().requestId()).isNull();
    }

    // ---- A qué tarea corresponde

    @Test
    void aResultWithoutATaskIdIsIgnored() throws IOException {
        write("sin.json", "{\"status\":\"completed\"}", NOW.minusSeconds(10));
        reader.readAll();
        verify(requests, never()).latestWaitingOf(anyString());
        AiResultFile record = recorded();
        assertThat(record.outcome()).isEqualTo("IGNORED");
        assertThat(record.note()).isEqualTo("Ninguna tarea espera este resultado ()");
        assertThat(record.requestId()).isNull();
    }

    @Test
    void aResultOfATaskNobodyWaitsForIsIgnoredWithItsRequestWhenThereIsOne() throws IOException {
        when(production.awaitingAiResult(TASK)).thenReturn(Optional.empty());
        read("completed", "");
        AiResultFile record = recorded();
        assertThat(record.outcome()).isEqualTo("IGNORED");
        assertThat(record.note()).isEqualTo("Ninguna tarea espera este resultado (t1)");
        assertThat(record.requestId()).isEqualTo("r1");
        verify(requests, never()).save(any());
    }

    @Test
    void whenNoRequestIsWaitingButTheTaskAwaitsAResultTheOneThatAskedForHelpIsUsed() throws IOException {
        AiRequest asked = request.answered(AiRequest.Status.NEEDS_HUMAN, "antes.json", NOW.minusSeconds(100), 5, null, null, "duda");
        when(requests.latestWaitingOf(TASK)).thenReturn(Optional.empty());
        when(requests.latestNeedsHumanOf(TASK)).thenReturn(Optional.of(asked));
        read("completed", "");
        assertThat(saved().status()).isEqualTo(AiRequest.Status.COMPLETED);
        assertThat(recorded().requestId()).isEqualTo("r1");
    }

    @Test
    void theRequestThatAskedForHelpIsNotLookedUpWhileAnotherIsWaiting() throws IOException {
        read("completed", "");
        verify(requests, never()).latestNeedsHumanOf(anyString());
    }

    @Test
    void theRequestThatAskedForHelpIsNotLookedUpWhenNoTaskAwaitsAResult() throws IOException {
        when(requests.latestWaitingOf(TASK)).thenReturn(Optional.empty());
        when(production.awaitingAiResult(TASK)).thenReturn(Optional.empty());
        read("completed", "");
        verify(requests, never()).latestNeedsHumanOf(anyString());
    }

    // ---- completed

    @Test
    void aCompletedResultIsAppliedByTheHandlerOfItsTypeWithTheWarningsAppended() throws IOException {
        withHandler(AiRequestType.CAPTIONS);
        read("completed", "\"outputs\":{\"x\":1},\"warnings\":[\"w1\",\"w2\"]");
        ArgumentCaptor<AiJob> job = ArgumentCaptor.forClass(AiJob.class);
        ArgumentCaptor<JsonNode> outputs = ArgumentCaptor.forClass(JsonNode.class);
        verify(handler).apply(job.capture(), outputs.capture(), any());
        assertThat(job.getValue().taskId()).isEqualTo(TASK);
        assertThat(job.getValue().promotionId()).isEqualTo("promo");
        assertThat(job.getValue().brandId()).isEqualTo("b1");
        assertThat(job.getValue().title()).isEqualTo("Título");
        assertThat(job.getValue().goal()).isEqualTo("Meta");
        assertThat(job.getValue().inputs()).containsExactly("in");
        assertThat(job.getValue().requestPath()).isEqualTo("req.json");
        assertThat(outputs.getValue().path("x").asInt()).isEqualTo(1);
        verify(production).aiCompleted(TASK, "aplicado · Avisos: w1 · w2");
        assertThat(saved().status()).isEqualTo(AiRequest.Status.COMPLETED);
        AiResultFile record = recorded();
        assertThat(record.outcome()).isEqualTo("APPLIED");
        assertThat(record.note()).isEqualTo("completed");
    }

    @Test
    void aCompletedResultWithoutWarningsKeepsTheHandlerTextAsIs() throws IOException {
        withHandler(AiRequestType.CAPTIONS);
        read("completed", "\"warnings\":[]");
        verify(production).aiCompleted(TASK, "aplicado");
    }

    @Test
    void withoutAHandlerTheSummaryOfTheResultIsUsed() throws IOException {
        read("completed", "\"outputs\":{\"summary\":\"  Hecho  \"},\"warnings\":[\"w\"]");
        verify(production).aiCompleted(TASK, "Hecho · Avisos: w");
    }

    @Test
    void aRequestWithoutPromotionAlsoUsesTheSummary() throws IOException {
        withHandler(AiRequestType.CAPTIONS);
        AiRequest general = new AiRequest(request.id(), TASK, "b1", null, AiRequestType.CAPTIONS, ClaudeModel.SONNET, 1,
                AiRequest.Status.SENT, "req.json", null, request.sentAt(), null, null, null, null, null, false);
        when(requests.latestWaitingOf(TASK)).thenReturn(Optional.of(general));
        read("completed", "\"outputs\":{\"summary\":\"Resumen\"}");
        verify(handler, never()).apply(any(), any(), any());
        verify(production).aiCompleted(TASK, "Resumen");
    }

    @Test
    void theSummaryFallsBackToTheSpanishFieldAndThenToTheFileName() {
        Path file = Path.of("/x/res.json");
        assertThat(AiResultReader.summary(json.readTree("{\"outputs\":{\"resumen\":\"En español\"}}"), file)).isEqualTo("En español");
        assertThat(AiResultReader.summary(json.readTree("{\"outputs\":{\"summary\":\"  \",\"resumen\":\"Otro\"}}"), file)).isEqualTo("Otro");
        assertThat(AiResultReader.summary(json.readTree("{\"outputs\":{\"summary\":5}}"), file)).isEqualTo("Resultado de Claude: res.json");
        assertThat(AiResultReader.summary(json.readTree("{\"warnings\":[\"a\",\"b\"]}"), file))
                .isEqualTo("Resultado de Claude: res.json · Avisos: a · b");
    }

    @Test
    void aHandlerThatRejectsTheResultFailsTheTask() throws IOException {
        withHandler(AiRequestType.CAPTIONS);
        when(handler.apply(any(), any(), any())).thenThrow(new IllegalArgumentException("falta algo"));
        read("completed", "");
        verify(handler).onFailed(any(AiJob.class), eq("El resultado no sirve: falta algo"));
        AiRequest answer = saved();
        assertThat(answer.status()).isEqualTo(AiRequest.Status.INVALID);
        assertThat(answer.error()).isEqualTo("El resultado no sirve: falta algo");
        verify(production).aiFailed(TASK, "El resultado no sirve: falta algo (result.json)");
        verify(production, never()).aiCompleted(anyString(), anyString());
    }

    @Test
    void aHandlerInAnIllegalStateAlsoFailsTheTask() throws IOException {
        withHandler(AiRequestType.CAPTIONS);
        when(handler.apply(any(), any(), any())).thenThrow(new IllegalStateException("estado"));
        read("completed", "");
        verify(production).aiFailed(TASK, "El resultado no sirve: estado (result.json)");
    }

    @Test
    void theTimesOfTheAgentAreKeptAndTheDurationIsTheDifference() throws IOException {
        read("completed", "\"startedAt\":\"2026-12-01T11:00:00Z\",\"finishedAt\":\"2026-12-01T11:00:05+00:00\","
                + "\"agent\":{\"runtime\":\"cowork\",\"model\":\"sonnet-5\"}");
        AiRequest answer = saved();
        assertThat(answer.finishedAt()).isEqualTo(Instant.parse("2026-12-01T11:00:05Z"));
        assertThat(answer.durationMs()).isEqualTo(5000);
        assertThat(answer.runtime()).isEqualTo("cowork");
        assertThat(answer.resultModel()).isEqualTo("sonnet-5");
        assertThat(answer.resultPath()).endsWith("result.json");
    }

    @Test
    void withoutTheTimesOfTheAgentTheClockAndTheSendTimeAreUsed() throws IOException {
        read("completed", "");
        AiRequest answer = saved();
        assertThat(answer.finishedAt()).isEqualTo(NOW);
        assertThat(answer.durationMs()).isEqualTo(600_000);
        assertThat(answer.runtime()).isNull();
        assertThat(answer.resultModel()).isNull();
    }

    @Test
    void aStartWithoutFinishUsesNowForTheEndAndAFinishWithoutStartUsesTheSendTime() throws IOException {
        read("completed", "\"startedAt\":\"2026-12-01T11:59:00Z\"");
        assertThat(saved().durationMs()).isEqualTo(60_000);
    }

    @Test
    void aFinishWithoutStartCountsFromTheSendTime() throws IOException {
        read("completed", "\"finishedAt\":\"2026-12-01T11:55:00Z\"");
        AiRequest answer = saved();
        assertThat(answer.finishedAt()).isEqualTo(Instant.parse("2026-12-01T11:55:00Z"));
        assertThat(answer.durationMs()).isEqualTo(300_000);
    }

    @Test
    void timesThatAreNotDatesAreIgnored() throws IOException {
        read("completed", "\"startedAt\":\"ayer\",\"finishedAt\":7");
        AiRequest answer = saved();
        assertThat(answer.finishedAt()).isEqualTo(NOW);
        assertThat(answer.durationMs()).isEqualTo(600_000);
    }

    // ---- failed

    @Test
    void aFailedResultFailsTheTaskWithTheReasonOfClaude() throws IOException {
        withHandler(AiRequestType.CAPTIONS);
        read("failed", "\"error\":\"  No pude abrir el libro  \"");
        verify(handler).onFailed(any(AiJob.class), eq("No pude abrir el libro"));
        assertThat(saved().status()).isEqualTo(AiRequest.Status.FAILED);
        assertThat(saved().error()).isEqualTo("No pude abrir el libro");
        verify(production).aiFailed(TASK, "No pude abrir el libro");
        assertThat(recorded().note()).isEqualTo("failed");
    }

    @Test
    void aFailedResultWithoutAReasonSaysSo() throws IOException {
        read("failed", "\"error\":\"   \"");
        verify(production).aiFailed(TASK, "Claude no indica el motivo");
    }

    @Test
    void aTypeWithoutHandlerIsNotToldAboutAFailure() throws IOException {
        read("failed", "\"error\":\"x\"");
        verify(handler, never()).onFailed(any(), anyString());
    }

    @Test
    void aFailureOfARequestWithoutPromotionDoesNotReachTheHandler() throws IOException {
        withHandler(AiRequestType.CAPTIONS);
        AiRequest general = new AiRequest(request.id(), TASK, "b1", null, AiRequestType.CAPTIONS, ClaudeModel.SONNET, 1,
                AiRequest.Status.SENT, "req.json", null, request.sentAt(), null, null, null, null, null, false);
        when(requests.latestWaitingOf(TASK)).thenReturn(Optional.of(general));
        read("failed", "\"error\":\"x\"");
        verify(handler, never()).onFailed(any(), anyString());
    }

    @Test
    void theHandlerIsNotToldWhenTheTaskIsNoLongerAwaitingTheResult() throws IOException {
        withHandler(AiRequestType.CAPTIONS);
        // Solo la primera consulta (la de «¿alguien espera?») ve la tarea; la del aviso al manejador ya no
        when(production.awaitingAiResult(TASK)).thenReturn(Optional.of(task), Optional.empty());
        read("failed", "\"error\":\"x\"");
        verify(handler, never()).onFailed(any(), anyString());
    }

    // ---- needs_human

    @Test
    void anyOtherStatusPassesTheQuestionToRaulWithTheOptions() throws IOException {
        read("needs_human", "\"error\":\"¿Cuál prefieres?\",\"options\":[\"Sí\",\"No\"]");
        assertThat(saved().status()).isEqualTo(AiRequest.Status.NEEDS_HUMAN);
        assertThat(saved().error()).isEqualTo("¿Cuál prefieres?");
        verify(production).aiNeedsHuman(TASK, "¿Cuál prefieres?", List.of("Sí", "No"));
        assertThat(recorded().note()).isEqualTo("needs_human");
    }

    @Test
    void withoutAReasonTheWarningsAreTheQuestion() throws IOException {
        read("needs_human", "\"warnings\":[\"uno\",\"dos\"]");
        verify(production).aiNeedsHuman(TASK, "uno · dos", List.of());
    }

    @Test
    void withNeitherReasonNorWarningsRaulIsAskedToReview() throws IOException {
        read("needs_human", "");
        verify(production).aiNeedsHuman(TASK, "Claude necesita que lo revises.", List.of());
        assertThat(saved().error()).isEmpty();
    }

    @Test
    void aTypeThatReportsHelpIsToldThatClaudeAsked() throws IOException {
        AiRequest schedule = new AiRequest(request.id(), TASK, "b1", "promo", AiRequestType.PUBLER_SCHEDULE, ClaudeModel.SONNET, 1,
                AiRequest.Status.SENT, "req.json", null, request.sentAt(), null, null, null, null, null, false);
        when(requests.latestWaitingOf(TASK)).thenReturn(Optional.of(schedule));
        withHandler(AiRequestType.PUBLER_SCHEDULE);
        read("needs_human", "\"error\":\"duda\"");
        verify(handler).onFailed(any(AiJob.class), eq("Claude pide ayuda: duda"));
    }

    @Test
    void aTypeThatDoesNotReportHelpIsNotTold() throws IOException {
        withHandler(AiRequestType.CAPTIONS);
        read("needs_human", "\"error\":\"duda\"");
        verify(handler, never()).onFailed(any(), anyString());
    }

    // ---- Resultados tardíos

    private void aWithdrawnRequestWithAHandler(String notice) {
        AiRequest withdrawn = request.withdrawn(NOW.minusSeconds(60), "ya no hace falta");
        when(requests.latestWaitingOf(TASK)).thenReturn(Optional.empty());
        when(production.awaitingAiResult(TASK)).thenReturn(Optional.empty());
        when(requests.latestWithdrawnOf(TASK)).thenReturn(Optional.of(withdrawn));
        withHandler(AiRequestType.CAPTIONS);
        when(handler.late(any(), any(), any())).thenReturn(notice);
    }

    @Test
    void aLateCompletedResultOfAWithdrawnRequestIsHandedToItsHandler() throws IOException {
        aWithdrawnRequestWithAHandler("Borra el borrador de Publer");
        read("completed", "\"outputs\":{\"k\":2}");
        ArgumentCaptor<AiJob> job = ArgumentCaptor.forClass(AiJob.class);
        ArgumentCaptor<JsonNode> outputs = ArgumentCaptor.forClass(JsonNode.class);
        verify(handler).late(job.capture(), outputs.capture(), any());
        assertThat(job.getValue().taskId()).isEqualTo(TASK);
        assertThat(job.getValue().manual()).isFalse();
        assertThat(outputs.getValue().path("k").asInt()).isEqualTo(2);
        AiRequest answer = saved();
        assertThat(answer.status()).isEqualTo(AiRequest.Status.WITHDRAWN);
        assertThat(answer.error()).isEqualTo("Resultado tardío de un encargo retirado: Borra el borrador de Publer");
        AiResultFile record = recorded();
        assertThat(record.outcome()).isEqualTo("APPLIED");
        assertThat(record.note()).isEqualTo("Tardío: Borra el borrador de Publer");
        assertThat(record.requestId()).isEqualTo("r1");
        verify(production, never()).aiCompleted(anyString(), anyString());
    }

    @Test
    void aLateResultTheHandlerHasNothingToSayAboutIsIgnored() throws IOException {
        aWithdrawnRequestWithAHandler(null);
        read("completed", "");
        verify(requests, never()).save(any());
        AiResultFile record = recorded();
        assertThat(record.outcome()).isEqualTo("IGNORED");
        assertThat(record.note()).isEqualTo("Ninguna tarea espera este resultado (t1)");
    }

    @Test
    void onlyACompletedResultCanBeLate() throws IOException {
        aWithdrawnRequestWithAHandler("aviso");
        read("failed", "\"error\":\"x\"");
        verify(handler, never()).late(any(), any(), any());
        assertThat(recorded().outcome()).isEqualTo("IGNORED");
    }

    @Test
    void aWithdrawnRequestWithoutPromotionIsNotHandedToAHandler() throws IOException {
        AiRequest withdrawn = new AiRequest(request.id(), TASK, "b1", null, AiRequestType.CAPTIONS, ClaudeModel.SONNET, 1,
                AiRequest.Status.WITHDRAWN, "req.json", null, request.sentAt(), NOW, null, null, null, "x", false);
        aWithdrawnRequestWithAHandler("aviso");
        when(requests.latestWithdrawnOf(TASK)).thenReturn(Optional.of(withdrawn));
        read("completed", "");
        verify(handler, never()).late(any(), any(), any());
        assertThat(recorded().outcome()).isEqualTo("IGNORED");
    }

    @Test
    void aLateResultWithoutAHandlerOrWithoutTheTaskIsIgnored() throws IOException {
        aWithdrawnRequestWithAHandler("aviso");
        when(handlers.of(AiRequestType.CAPTIONS)).thenReturn(Optional.empty());
        read("completed", "");
        assertThat(recorded().outcome()).isEqualTo("IGNORED");
    }

    @Test
    void aLateResultWhoseTaskIsGoneIsIgnored() throws IOException {
        aWithdrawnRequestWithAHandler("aviso");
        when(production.aiTask(TASK)).thenReturn(Optional.empty());
        read("completed", "");
        verify(handler, never()).late(any(), any(), any());
        assertThat(recorded().outcome()).isEqualTo("IGNORED");
    }

    @Test
    void aLateResultIsNotLookedForWhenARequestIsWaiting() throws IOException {
        read("completed", "");
        verify(requests, never()).latestWithdrawnOf(anyString());
    }

    // ---- Opciones

    @Test
    void theOptionsAreCleanedDeduplicatedCutAndLimited() {
        String longOption = "x".repeat(130);
        JsonNode result = json.readTree("{\"options\":[\" Sí \",\"\",\"  \",5,\"Sí\",\"" + longOption + "\",\"a\",\"b\",\"c\",\"d\",\"e\",\"f\"]}");
        List<String> options = AiResultReader.options(result);
        assertThat(options).hasSize(AiStandingRules.MAX_OPTIONS);
        assertThat(options.get(0)).isEqualTo("Sí");
        assertThat(options.get(1)).isEqualTo("x".repeat(119) + "…").hasSize(AiResultReader.MAX_OPTION_LENGTH);
        assertThat(options.subList(2, options.size())).containsExactly("a", "b", "c", "d");
    }

    @Test
    void anOptionOfExactlyTheMaximumLengthIsKept() {
        String exact = "y".repeat(AiResultReader.MAX_OPTION_LENGTH);
        assertThat(AiResultReader.options(json.readTree("{\"options\":[\"" + exact + "\"]}"))).containsExactly(exact);
    }

    @Test
    void withoutOptionsTheListIsEmpty() {
        assertThat(AiResultReader.options(json.readTree("{}"))).isEmpty();
        assertThat(new ArrayList<>(AiResultReader.options(json.readTree("{\"options\":\"no\"}")))).isEmpty();
    }
}
