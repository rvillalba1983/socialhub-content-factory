package com.socialhub.production.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.socialhub.platform.DomainException;
import com.socialhub.production.domain.events.ProductionEvents.ReviewApproved;
import com.socialhub.production.domain.events.ProductionEvents.SwitchedToManual;
import com.socialhub.production.domain.events.ProductionEvents.TaskCancelledByHand;
import com.socialhub.production.domain.events.ProductionEvents.TaskInterrupted;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TaskTest {

    private static final Instant NOW = Instant.parse("2026-10-26T10:00:00Z");

    private static Task task(TaskStatus status, Agent agent, boolean human, String type, int attempts, Set<String> deps) {
        return Task.builder()
                .id("t").stationId("gen").promotionId("promo").type(type).title("Tarea").status(status)
                .progress(status == TaskStatus.RUNNING ? 50 : 0).agent(agent)
                .error(status == TaskStatus.FAILED ? "falló" : null).human(human).attempts(attempts).maxAttempts(2)
                .steps(List.of(new TaskStep("Uno", StepState.DONE),
                        new TaskStep("Dos", status == TaskStatus.FAILED ? StepState.FAILED : StepState.PENDING)))
                .checks(List.of(new TaskCheck("Comprobación", false)))
                .dependsOn(deps)
                .build();
    }

    private static Task task(TaskStatus status) {
        return task(status, Agent.ai(AiModel.SONNET), false, "GENERIC", 1, Set.of());
    }

    @Test
    void runningTaskCanBePausedAndResumed() {
        Task t = task(TaskStatus.RUNNING);
        t.execute(TaskCommandType.PAUSE, null, NOW);
        assertThat(t.getStatus()).isEqualTo(TaskStatus.WAITING);
        assertThat(t.isPaused()).isTrue();
        assertThat(t.allowedCommands()).contains(TaskCommandType.RESUME).doesNotContain(TaskCommandType.PAUSE);

        t.execute(TaskCommandType.RESUME, null, NOW);
        // Vuelve a la cola: el motor la retoma
        assertThat(t.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(t.isPaused()).isFalse();
        assertThat(t.pendingNotices()).containsExactly(new TaskInterrupted("t"));
        assertThat(t.newHistory()).extracting(TaskHistoryEntry::message).containsExactly("Pausada", "Reanudada");
        assertThat(t.getHistory()).hasSize(2);
    }

    @Test
    void commandsNotAllowedInTheCurrentStateAreRejected() {
        Task completed = task(TaskStatus.COMPLETED);
        assertThatThrownBy(() -> completed.execute(TaskCommandType.PAUSE, null, NOW))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("Completada");
        Task blocked = task(TaskStatus.BLOCKED);
        assertThatThrownBy(() -> blocked.execute(TaskCommandType.RUN_NOW, null, NOW)).isInstanceOf(DomainException.class);
        Task cancelled = task(TaskStatus.CANCELLED);
        assertThatThrownBy(() -> cancelled.execute(TaskCommandType.CHANGE_AGENT, AiModel.OPUS, NOW))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void retriesAreLimited() {
        Task t = task(TaskStatus.FAILED);
        assertThat(t.allowedCommands()).contains(TaskCommandType.RETRY);
        t.execute(TaskCommandType.RETRY, null, NOW);
        assertThat(t.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(t.getAttempts()).isEqualTo(2);
        assertThat(t.getError()).isNull();
        assertThat(t.getSteps().get(1).state()).isEqualTo(StepState.PENDING);

        Task exhausted = task(TaskStatus.FAILED, Agent.ai(AiModel.SONNET), false, "GENERIC", 2, Set.of());
        assertThat(exhausted.allowedCommands()).doesNotContain(TaskCommandType.RETRY)
                .contains(TaskCommandType.SWITCH_TO_MANUAL);
        assertThatThrownBy(() -> exhausted.execute(TaskCommandType.RETRY, null, NOW)).isInstanceOf(DomainException.class);
    }

    @Test
    void switchingToManualHandsTheTaskToRaul() {
        Task t = task(TaskStatus.FAILED, new Agent(AgentKind.BROWSER, "Publer · Chrome"), false, "GENERIC", 1, Set.of());
        t.execute(TaskCommandType.SWITCH_TO_MANUAL, null, NOW);
        assertThat(t.getStatus()).isEqualTo(TaskStatus.WAITING);
        assertThat(t.isHuman()).isTrue();
        assertThat(t.getAgent()).isEqualTo(Agent.raul());
        assertThat(t.pendingNotices()).containsExactly(new SwitchedToManual("t", "promo"));
    }

    @Test
    void cancellingByHandTellsTheOthersButRetiringAnOrderDoesNot() {
        Task byHand = task(TaskStatus.QUEUED, Agent.ai(AiModel.SONNET), false, "AI_PUBLER_CANCEL", 1, Set.of());
        byHand.execute(TaskCommandType.CANCEL, null, NOW);
        assertThat(byHand.pendingNotices()).containsExactly(new TaskCancelledByHand("t", "AI_PUBLER_CANCEL", List.of()));

        Task retired = task(TaskStatus.QUEUED, Agent.ai(AiModel.SONNET), false, "AI_PUBLER_CANCEL", 1, Set.of());
        retired.withdraw("Retirada: ya no hacía falta", NOW);
        assertThat(retired.getStatus()).isEqualTo(TaskStatus.CANCELLED);
        assertThat(retired.pendingNotices()).isEmpty();
    }

    @Test
    void approvingAReviewCompletesItAndNotifiesPublishing() {
        Task review = task(TaskStatus.WAITING, Agent.raul(), true, Task.TYPE_REVIEW, 1, Set.of());
        assertThat(review.allowedCommands()).contains(TaskCommandType.APPROVE).doesNotContain(TaskCommandType.MARK_DONE);
        review.execute(TaskCommandType.APPROVE, null, NOW);
        assertThat(review.getStatus()).isEqualTo(TaskStatus.COMPLETED);
        assertThat(review.getChecks()).allMatch(TaskCheck::passed);
        assertThat(review.pendingNotices()).containsExactly(new ReviewApproved("t", "promo"));
    }

    @Test
    void humanTaskThatIsNotAReviewIsMarkedDone() {
        Task t = task(TaskStatus.WAITING, Agent.raul(), true, "GENERIC", 1, Set.of());
        assertThat(t.allowedCommands()).contains(TaskCommandType.MARK_DONE)
                .doesNotContain(TaskCommandType.APPROVE, TaskCommandType.CHANGE_AGENT);
        t.execute(TaskCommandType.MARK_DONE, null, NOW);
        assertThat(t.getStatus()).isEqualTo(TaskStatus.COMPLETED);
    }

    @Test
    void blockedTaskIsQueuedOnlyWhenAllDependenciesAreCompleted() {
        Task t = task(TaskStatus.BLOCKED, Agent.ai(AiModel.OPUS), false, "GENERIC", 1, Set.of("a", "b"));
        assertThat(t.unblockIfReady(Set.of("a"), NOW)).isFalse();
        assertThat(t.getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(t.unblockIfReady(Set.of("a", "b"), NOW)).isTrue();
        assertThat(t.getStatus()).isEqualTo(TaskStatus.QUEUED);
    }

    @Test
    void progressCompletesTheTask() {
        Task t = task(TaskStatus.RUNNING);
        t.advance(30, NOW);
        assertThat(t.getStatus()).isEqualTo(TaskStatus.RUNNING);
        assertThat(t.getProgress()).isEqualTo(80);
        assertThat(t.getSteps().get(1).state()).isEqualTo(StepState.IN_PROGRESS);
        t.advance(30, NOW);
        assertThat(t.getStatus()).isEqualTo(TaskStatus.COMPLETED);
        assertThat(t.getProgress()).isEqualTo(100);
        assertThat(t.getSteps()).allMatch(s -> s.state() == StepState.DONE);
    }

    @Test
    void queuedTasksStartFromTheQueueOnly() {
        Task queued = task(TaskStatus.QUEUED);
        queued.startFromQueue(NOW);
        assertThat(queued.getStatus()).isEqualTo(TaskStatus.RUNNING);
        assertThat(queued.getStartedAt()).isEqualTo(NOW);
        assertThatThrownBy(() -> task(TaskStatus.WAITING).startFromQueue(NOW)).isInstanceOf(DomainException.class);
    }

    @Test
    void changingTheAgentNeedsAModel() {
        Task t = task(TaskStatus.QUEUED);
        t.execute(TaskCommandType.CHANGE_AGENT, AiModel.OPUS, NOW);
        assertThat(t.getAgent()).isEqualTo(Agent.ai(AiModel.OPUS));
        assertThat(t.getAgent().name()).isEqualTo("Opus");
        assertThatThrownBy(() -> t.execute(TaskCommandType.CHANGE_AGENT, null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyWaitingTasksCanBePaused() {
        assertThatThrownBy(() -> Task.builder().id("t").stationId("gen").title("x").status(TaskStatus.RUNNING)
                .paused(true).agent(Agent.raul()).build())
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theEngineFinishesOrFailsARun() {
        Task ok = task(TaskStatus.RUNNING);
        ok.reportProgress(150);
        assertThat(ok.getProgress()).isEqualTo(99);
        ok.finishRun("5 piezas", NOW);
        assertThat(ok.getStatus()).isEqualTo(TaskStatus.COMPLETED);
        assertThat(ok.getResult()).isEqualTo("5 piezas");

        Task ko = task(TaskStatus.RUNNING);
        ko.execute(TaskCommandType.PAUSE, null, NOW);
        ko.execute(TaskCommandType.RESUME, null, NOW);
        ko.startFromQueue(NOW);
        ko.failRun("FFmpeg terminó con código 1", NOW);
        assertThat(ko.getStatus()).isEqualTo(TaskStatus.FAILED);
        assertThat(ko.getError()).isEqualTo("FFmpeg terminó con código 1");
        assertThat(ko.allowedCommands()).contains(TaskCommandType.RETRY);
        assertThatThrownBy(() -> ko.finishRun("tarde", NOW)).isInstanceOf(DomainException.class);
    }

    @Test
    void cancellingARunningTaskInterruptsIt() {
        Task t = task(TaskStatus.RUNNING);
        t.execute(TaskCommandType.CANCEL, null, NOW);
        assertThat(t.pendingNotices()).containsExactly(new TaskInterrupted("t"), new TaskCancelledByHand("t", "GENERIC", List.of()));
        Task queued = task(TaskStatus.QUEUED);
        queued.execute(TaskCommandType.CANCEL, null, NOW);
        // Una en cola no se interrumpe: solo avisa de que se ha cancelado a mano
        assertThat(queued.pendingNotices()).containsExactly(new TaskCancelledByHand("t", "GENERIC", List.of()));
    }

    @Test
    void aRestartPutsRunningTasksBackInTheQueueWithoutSpendingAnAttempt() {
        Task t = task(TaskStatus.RUNNING);
        assertThat(t.recoverAfterRestart(NOW)).isTrue();
        assertThat(t.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(t.getAttempts()).isEqualTo(1);
        assertThat(task(TaskStatus.WAITING).recoverAfterRestart(NOW)).isFalse();
    }

    @Test
    void periodicChecksAreRequeued() {
        Task t = task(TaskStatus.FAILED);
        assertThat(t.requeue(NOW)).isTrue();
        assertThat(t.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(t.getError()).isNull();
        assertThat(task(TaskStatus.RUNNING).requeue(NOW)).isFalse();
    }

    @Test
    void aMissingFolderBlocksWithoutSpendingAnAttemptAndRequeuesWhenItAppears() {
        Task t = task(TaskStatus.RUNNING);
        t.blockRun("Falta G:", "G:\\Mi unidad", NOW);
        assertThat(t.getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(t.getWaitingFor()).isEqualTo("G:\\Mi unidad");
        assertThat(t.getAttempts()).isEqualTo(1);
        assertThat(t.resourceAvailable(NOW)).isTrue();
        assertThat(t.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(t.getWaitingFor()).isNull();
        assertThat(t.resourceAvailable(NOW)).isFalse();

        // Raúl pide comprobarlo ya: vuelve a la cola (si sigue sin estar, se bloqueará otra vez)
        Task again = task(TaskStatus.RUNNING);
        again.blockRun("Falta G:", "G:", NOW);
        again.execute(TaskCommandType.RECHECK, null, NOW);
        assertThat(again.getStatus()).isEqualTo(TaskStatus.QUEUED);

        Task cancelled = task(TaskStatus.RUNNING);
        cancelled.blockRun("Falta G:", "G:", NOW);
        cancelled.execute(TaskCommandType.CANCEL, null, NOW);
        assertThat(cancelled.getWaitingFor()).isNull();
    }

    // ---- Responder a Claude

    private static Task asking(List<String> options) {
        Task t = task(TaskStatus.WAITING, Agent.ai(AiModel.SONNET), false, Task.AI_PREFIX + "research", 1, Set.of());
        t.aiNeedsHuman("¿Incluyo clubes de fuera de Granada?", options, NOW);
        return t;
    }

    @Test
    void claudeQuestionOffersAnswerAndKeepsOptions() {
        Task t = asking(List.of("Solo Granada", " También Málaga ", "Solo Granada", " "));
        assertThat(t.getQuestionOptions()).containsExactly("Solo Granada", "También Málaga");
        assertThat(t.allowedCommands()).contains(TaskCommandType.ANSWER, TaskCommandType.MARK_DONE, TaskCommandType.REMIND);
    }

    @Test
    void answeringStoresQuestionAndAnswerRequeuesWithoutSpendingAnAttempt() {
        Task t = asking(List.of("Solo Granada"));
        t.answerAi("  Solo Granada ", NOW.plusSeconds(60));
        assertThat(t.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(t.isHuman()).isFalse();
        assertThat(t.getAttempts()).isEqualTo(1);
        assertThat(t.getQuestionOptions()).isEmpty();
        assertThat(t.getHumanAnswers()).containsExactly(
                new HumanAnswer("¿Incluyo clubes de fuera de Granada?", "Solo Granada", NOW.plusSeconds(60)));
        assertThat(t.newHistory()).extracting(TaskHistoryEntry::message).contains("Raúl responde a Claude: Solo Granada");
    }

    @Test
    void answersAccumulateAcrossQuestions() {
        Task t = asking(List.of());
        t.answerAi("Sí", NOW);
        t.delegateToAi(AiModel.SONNET, "enviado", NOW);
        t.aiNeedsHuman("¿Qué verso?", NOW);
        t.answerAi("El segundo", NOW);
        assertThat(t.getHumanAnswers()).extracting(HumanAnswer::answer).containsExactly("Sí", "El segundo");
    }

    @Test
    void emptyOrUnexpectedAnswersAreRejected() {
        Task t = asking(List.of());
        assertThatThrownBy(() -> t.answerAi("   ", NOW)).isInstanceOf(DomainException.class).hasMessageContaining("Escribe una respuesta");
        assertThatThrownBy(() -> t.answerAi("x".repeat(Task.MAX_ANSWER_LENGTH + 1), NOW)).isInstanceOf(DomainException.class);
        assertThat(t.getHumanAnswers()).isEmpty();
        assertThat(t.getStatus()).isEqualTo(TaskStatus.WAITING);
        Task other = task(TaskStatus.WAITING, Agent.raul(), true, "GENERIC", 1, Set.of());
        assertThatThrownBy(() -> other.answerAi("hola", NOW)).isInstanceOf(DomainException.class);
    }

    // ---- Fase 15 (bloque 3a): matriz de órdenes y transiciones, con el texto exacto que ve Raúl

    private static Task.TaskBuilder builder(TaskStatus status) {
        return Task.builder().id("t").stationId("gen").title("Tarea").status(status).agent(Agent.ai(AiModel.SONNET))
                .attempts(1).maxAttempts(2);
    }

    private static List<String> messages(Task t) {
        return t.newHistory().stream().map(TaskHistoryEntry::message).toList();
    }

    private static Task aiOrder(TaskStatus status, boolean human) {
        return builder(status).type("AI_research").human(human).agent(human ? Agent.raul() : Agent.ai(AiModel.SONNET)).build();
    }

    @Test
    void everyStateOffersExactlyItsOwnCommands() {
        Set<TaskCommandType> ai = Set.of(TaskCommandType.CHANGE_AGENT);
        assertCommands(builder(TaskStatus.RUNNING).build(), TaskCommandType.PAUSE, TaskCommandType.CANCEL, ai);
        assertCommands(builder(TaskStatus.QUEUED).build(), TaskCommandType.RUN_NOW, TaskCommandType.CANCEL, ai);
        assertCommands(builder(TaskStatus.QUEUED).type("AI_x").build(), TaskCommandType.CANCEL, ai);
        assertCommands(builder(TaskStatus.WAITING).paused(true).build(), TaskCommandType.RESUME, TaskCommandType.CANCEL, ai);
        assertCommands(builder(TaskStatus.WAITING).build(), TaskCommandType.RUN_NOW, TaskCommandType.RESCHEDULE,
                TaskCommandType.CANCEL, ai);
        assertCommands(builder(TaskStatus.WAITING).type("AI_x").build(), TaskCommandType.CANCEL, ai);
        assertCommands(builder(TaskStatus.WAITING).type(Task.TYPE_REVIEW).human(true).agent(Agent.raul()).build(),
                TaskCommandType.APPROVE, TaskCommandType.REMIND, TaskCommandType.CANCEL, Set.of());
        assertCommands(builder(TaskStatus.WAITING).type("AI_x").human(true).agent(Agent.raul()).build(),
                TaskCommandType.ANSWER, TaskCommandType.REMIND, TaskCommandType.MARK_DONE, TaskCommandType.CANCEL, Set.of());
        assertCommands(builder(TaskStatus.WAITING).human(true).agent(Agent.raul()).build(),
                TaskCommandType.REMIND, TaskCommandType.MARK_DONE, TaskCommandType.CANCEL, Set.of());
        assertCommands(builder(TaskStatus.BLOCKED).build(), TaskCommandType.RECHECK, TaskCommandType.CANCEL, ai);
        assertCommands(builder(TaskStatus.FAILED).build(), TaskCommandType.RETRY, TaskCommandType.SWITCH_TO_MANUAL,
                TaskCommandType.CANCEL, ai);
        assertCommands(builder(TaskStatus.FAILED).type("AI_x").build(), TaskCommandType.RETRY, TaskCommandType.CANCEL, ai);
        assertCommands(builder(TaskStatus.FAILED).type("AI_x").attempts(2).build(), TaskCommandType.CANCEL, ai);
        assertCommands(builder(TaskStatus.COMPLETED).build(), TaskCommandType.RERUN, Set.of());
        assertCommands(builder(TaskStatus.IDLE).build(), TaskCommandType.START, TaskCommandType.DISCARD, ai);
        assertCommands(builder(TaskStatus.CANCELLED).build(), TaskCommandType.REOPEN, Set.of());
    }

    /** El último argumento es el conjunto extra que se añade cuando el agente es una IA. */
    private static void assertCommands(Task t, Object... expectedAndExtra) {
        Set<TaskCommandType> expected = EnumSet.noneOf(TaskCommandType.class);
        for (Object o : expectedAndExtra) {
            if (o instanceof TaskCommandType c) expected.add(c);
            else {
                @SuppressWarnings("unchecked")
                Set<TaskCommandType> extra = (Set<TaskCommandType>) o;
                if (t.getAgent().isAi()) expected.addAll(extra);
            }
        }
        assertThat(t.allowedCommands()).as(t.getStatus() + " " + t.getType()).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    void availableCommandsCarryTheLabelAndAskForConfirmationOnlyWhenIrreversible() {
        Task t = builder(TaskStatus.QUEUED).build();
        assertThat(t.availableCommands()).containsExactlyInAnyOrder(
                new AvailableCommand(TaskCommandType.RUN_NOW, "Ejecutar ahora", false),
                new AvailableCommand(TaskCommandType.CANCEL, "Cancelar", true),
                new AvailableCommand(TaskCommandType.CHANGE_AGENT, "Cambiar agente", false));
        for (TaskCommandType type : TaskCommandType.values()) {
            assertThat(type.needsConfirmation()).as(type.name())
                    .isEqualTo(type == TaskCommandType.CANCEL || type == TaskCommandType.DISCARD);
            assertThat(type.label()).isNotBlank();
        }
    }

    @Test
    void everyCommandLeavesItsStateReasonAndHistoryLine() {
        Task pause = builder(TaskStatus.RUNNING).build();
        pause.execute(TaskCommandType.PAUSE, null, NOW);
        assertThat(pause.getReason()).isEqualTo("Pausada por ti.");

        Task resume = builder(TaskStatus.WAITING).paused(true).build();
        resume.execute(TaskCommandType.RESUME, null, NOW);
        assertThat(resume.getReason()).isEqualTo("Reanudada: en cola.");
        assertThat(messages(resume)).containsExactly("Reanudada");

        Task cancel = builder(TaskStatus.QUEUED).build();
        cancel.execute(TaskCommandType.CANCEL, null, NOW);
        assertThat(cancel.getStatus()).isEqualTo(TaskStatus.CANCELLED);
        assertThat(cancel.getReason()).isEqualTo("Cancelada por ti.");
        assertThat(messages(cancel)).containsExactly("Cancelada");

        Task discard = builder(TaskStatus.IDLE).build();
        discard.execute(TaskCommandType.DISCARD, null, NOW);
        assertThat(discard.getStatus()).isEqualTo(TaskStatus.CANCELLED);
        assertThat(discard.getReason()).isEqualTo("Descartada por ti.");
        assertThat(messages(discard)).containsExactly("Descartada");
        assertThat(discard.pendingNotices()).containsExactly(new TaskCancelledByHand("t", "GENERIC", List.of()));

        Task retry = builder(TaskStatus.FAILED).error("x").build();
        retry.execute(TaskCommandType.RETRY, null, NOW);
        assertThat(retry.getReason()).isEqualTo("Reintento 2 de 2: en cola.");
        assertThat(messages(retry)).containsExactly("Reintento 2 de 2");

        Task manual = builder(TaskStatus.FAILED).error("x").promotionId("promo").build();
        manual.execute(TaskCommandType.SWITCH_TO_MANUAL, null, NOW);
        assertThat(manual.getError()).isNull();
        assertThat(manual.getReason()).startsWith("Publicación manual: LEEME preparado");
        assertThat(messages(manual)).containsExactly("Pasada a manual con LEEME");

        Task start = builder(TaskStatus.IDLE).build();
        start.execute(TaskCommandType.START, null, NOW);
        assertThat(start.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(start.getReason()).isEqualTo("Aprobada: en cola.");
        assertThat(messages(start)).containsExactly("Aprobada e iniciada");

        Task reopen = builder(TaskStatus.CANCELLED).build();
        reopen.execute(TaskCommandType.REOPEN, null, NOW);
        assertThat(reopen.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(reopen.getReason()).isEqualTo("Reactivada: en cola.");
        assertThat(messages(reopen)).containsExactly("Reactivada");

        Task done = builder(TaskStatus.WAITING).human(true).agent(Agent.raul()).build();
        done.execute(TaskCommandType.MARK_DONE, null, NOW);
        assertThat(done.getResult()).isEqualTo("Hecho por Raúl.");
        assertThat(messages(done)).containsExactly("Marcada como hecha");

        Task review = builder(TaskStatus.WAITING).type(Task.TYPE_REVIEW).human(true).agent(Agent.raul()).build();
        review.execute(TaskCommandType.APPROVE, null, NOW);
        assertThat(review.getResult()).isEqualTo("Aprobada. Pasa a programación.");
        assertThat(messages(review)).containsExactly("Aprobada por Raúl");

        Task later = builder(TaskStatus.WAITING).build();
        later.execute(TaskCommandType.RESCHEDULE, null, NOW);
        assertThat(later.getStatus()).isEqualTo(TaskStatus.WAITING);
        assertThat(messages(later)).containsExactly("Reprogramada un día después");

        Task remind = builder(TaskStatus.WAITING).human(true).agent(Agent.raul()).build();
        remind.execute(TaskCommandType.REMIND, null, NOW);
        assertThat(remind.getStatus()).isEqualTo(TaskStatus.WAITING);
        assertThat(messages(remind)).containsExactly("Aviso preparado para Raúl");
    }

    @Test
    void runNowStartsRunningWithAtLeastThreePercent() {
        Task fresh = builder(TaskStatus.QUEUED).steps(List.of(new TaskStep("Uno", StepState.PENDING))).build();
        fresh.execute(TaskCommandType.RUN_NOW, null, NOW);
        assertThat(fresh.getStatus()).isEqualTo(TaskStatus.RUNNING);
        assertThat(fresh.getProgress()).isEqualTo(3);
        assertThat(messages(fresh)).containsExactly("Ejecución adelantada");

        Task advanced = builder(TaskStatus.QUEUED).progress(40).build();
        advanced.execute(TaskCommandType.RUN_NOW, null, NOW);
        assertThat(advanced.getProgress()).isEqualTo(40);
    }

    @Test
    void rerunStartsOverFromTheBeginning() {
        Task t = builder(TaskStatus.COMPLETED).progress(100).result("5 piezas")
                .steps(List.of(new TaskStep("Uno", StepState.DONE), new TaskStep("Dos", StepState.DONE))).build();
        t.execute(TaskCommandType.RERUN, null, NOW);
        assertThat(t.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(t.getProgress()).isZero();
        assertThat(t.getResult()).isNull();
        assertThat(t.getReason()).isEqualTo("Relanzada: en cola.");
        assertThat(t.getSteps()).extracting(TaskStep::state).containsOnly(StepState.PENDING);
        assertThat(messages(t)).containsExactly("Ejecución relanzada");
    }

    @Test
    void retryOnlyReopensTheFailedSteps() {
        Task t = builder(TaskStatus.FAILED).steps(List.of(new TaskStep("Uno", StepState.DONE),
                new TaskStep("Dos", StepState.FAILED), new TaskStep("Tres", StepState.PENDING))).build();
        t.execute(TaskCommandType.RETRY, null, NOW);
        assertThat(t.getSteps()).extracting(TaskStep::state)
                .containsExactly(StepState.DONE, StepState.PENDING, StepState.PENDING);
    }

    @Test
    void recheckWithoutAMissingResourceOnlyLeavesATrace() {
        Task t = builder(TaskStatus.BLOCKED).build();
        t.execute(TaskCommandType.RECHECK, null, NOW);
        assertThat(t.getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(messages(t)).containsExactly("Comprobado: la dependencia sigue pendiente");

        Task folder = builder(TaskStatus.BLOCKED).waitingFor("G:").build();
        folder.execute(TaskCommandType.RECHECK, null, NOW);
        assertThat(folder.getReason()).isEqualTo("Comprobando de nuevo: en cola.");
        assertThat(messages(folder)).containsExactly("Comprobación pedida por Raúl: en cola");
    }

    @Test
    void changingTheAgentKeepsWhatABlockedTaskWaitsFor() {
        Task t = builder(TaskStatus.RUNNING).build();
        t.blockRun("Falta G:", "G:\\Mi unidad", NOW);
        t.execute(TaskCommandType.CHANGE_AGENT, AiModel.OPUS, NOW);
        assertThat(t.getWaitingFor()).isEqualTo("G:\\Mi unidad");
        assertThat(messages(t)).containsExactly("Bloqueada: Falta G:", "Agente cambiado de Claude Sonnet a Claude Opus");
    }

    @Test
    void answeringThroughExecuteNeedsTheTextAndAPausedTaskSaysSo() {
        Task asking = aiOrder(TaskStatus.WAITING, true);
        assertThatThrownBy(() -> asking.execute(TaskCommandType.ANSWER, null, NOW))
                .isInstanceOf(DomainException.class).hasMessageContaining("hace falta el texto");
        Task paused = builder(TaskStatus.WAITING).paused(true).build();
        assertThatThrownBy(() -> paused.execute(TaskCommandType.PAUSE, null, NOW))
                .isInstanceOf(DomainException.class)
                .hasMessage("No se puede «Pausar» una tarea en estado «En espera · pausada».");
    }

    @Test
    void withdrawingLeavesItsOwnReasonAndInterruptsARunningTask() {
        Task running = builder(TaskStatus.RUNNING).build();
        running.withdraw("Sustituida por otra", NOW);
        assertThat(running.getReason()).isEqualTo("Sustituida por otra");
        assertThat(messages(running)).containsExactly("Sustituida por otra");
        assertThat(running.pendingNotices()).containsExactly(new TaskInterrupted("t"));

        Task paused = builder(TaskStatus.WAITING).paused(true).build();
        paused.withdraw("Ya no hace falta", NOW);
        assertThat(paused.isPaused()).isFalse();

        Task completed = builder(TaskStatus.COMPLETED).build();
        assertThatThrownBy(() -> completed.withdraw("tarde", NOW)).isInstanceOf(DomainException.class)
                .hasMessage("No se puede retirar una tarea en estado «Completada».");
    }

    @Test
    void unblockNeedsDependenciesAndTheBlockedState() {
        Task noDeps = builder(TaskStatus.BLOCKED).build();
        assertThat(noDeps.unblockIfReady(Set.of("a"), NOW)).isFalse();
        Task queued = builder(TaskStatus.QUEUED).dependsOn(Set.of("a")).build();
        assertThat(queued.unblockIfReady(Set.of("a"), NOW)).isFalse();
        Task ready = builder(TaskStatus.BLOCKED).dependsOn(Set.of("a")).build();
        assertThat(ready.unblockIfReady(Set.of("a"), NOW)).isTrue();
        assertThat(ready.getReason()).isEqualTo("Dependencia resuelta: en cola.");
        assertThat(messages(ready)).containsExactly("Dependencia resuelta");
    }

    // ---- Constructor

    @Test
    void theConstructorAppliesDefaultsAndCopiesWhatItReceives() {
        Task t = Task.builder().id("t").stationId("gen").title("x").status(TaskStatus.QUEUED).agent(Agent.raul())
                .attempts(0).maxAttempts(0).build();
        assertThat(t.getType()).isEqualTo("GENERIC");
        assertThat(t.getGoal()).isEmpty();
        assertThat(t.getInputs()).isEmpty();
        assertThat(t.getAttempts()).isEqualTo(1);
        assertThat(t.getMaxAttempts()).isEqualTo(1);
        assertThat(t.getDependsOn()).isEmpty();
        assertThat(t.getQuestionOptions()).isEmpty();
        assertThat(t.getHistory()).isEmpty();
        assertThat(t.getHumanAnswers()).isEmpty();
        assertThat(t.getChecks()).isEmpty();
        assertThat(t.getSteps()).isEmpty();

        ArrayList<TaskStep> steps = new ArrayList<>(List.of(new TaskStep("Uno", StepState.PENDING)));
        ArrayList<TaskCheck> checks = new ArrayList<>(List.of(new TaskCheck("Revisión", true)));
        Task copy = builder(TaskStatus.QUEUED).goal("Meta").inputs(List.of("a", "b")).steps(steps).checks(checks)
                .dependsOn(Set.of("x", "y")).questionOptions(List.of("Sí")).build();
        steps.clear();
        checks.clear();
        assertThat(copy.getGoal()).isEqualTo("Meta");
        assertThat(copy.getInputs()).containsExactly("a", "b");
        assertThat(copy.getSteps()).hasSize(1);
        assertThat(copy.getChecks()).containsExactly(new TaskCheck("Revisión", true));
        assertThat(copy.getDependsOn()).containsExactlyInAnyOrder("x", "y");
        assertThat(copy.getQuestionOptions()).containsExactly("Sí");
        assertThatThrownBy(() -> copy.getSteps().add(new TaskStep("Dos", StepState.PENDING)))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> copy.getChecks().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void onlyABlockedTaskKeepsWhatItWaitsFor() {
        assertThat(builder(TaskStatus.BLOCKED).waitingFor("G:").build().getWaitingFor()).isEqualTo("G:");
        assertThat(builder(TaskStatus.QUEUED).waitingFor("G:").build().getWaitingFor()).isNull();
    }

    // ---- Cola y ejecución

    @Test
    void startingFromTheQueueKeepsTheProgressUnlessItWasFinished() {
        Task partial = builder(TaskStatus.QUEUED).progress(40).reason("en cola").build();
        partial.startFromQueue(NOW);
        assertThat(partial.getProgress()).isEqualTo(40);
        assertThat(partial.getReason()).isNull();
        assertThat(messages(partial)).containsExactly("En ejecución");

        Task finished = builder(TaskStatus.QUEUED).progress(100).build();
        finished.startFromQueue(NOW);
        assertThat(finished.getProgress()).isZero();

        assertThatThrownBy(() -> builder(TaskStatus.WAITING).build().startFromQueue(NOW))
                .isInstanceOf(DomainException.class).hasMessage("Solo se puede arrancar una tarea en cola");
    }

    @Test
    void startingMarksTheFirstUnfinishedStepUnlessOneIsAlreadyInProgress() {
        Task fresh = builder(TaskStatus.QUEUED).steps(List.of(new TaskStep("Uno", StepState.DONE),
                new TaskStep("Dos", StepState.PENDING), new TaskStep("Tres", StepState.PENDING))).build();
        fresh.startFromQueue(NOW);
        assertThat(fresh.getSteps()).extracting(TaskStep::state)
                .containsExactly(StepState.DONE, StepState.IN_PROGRESS, StepState.PENDING);

        Task busy = builder(TaskStatus.QUEUED).steps(List.of(new TaskStep("Uno", StepState.PENDING),
                new TaskStep("Dos", StepState.IN_PROGRESS))).build();
        busy.startFromQueue(NOW);
        assertThat(busy.getSteps()).extracting(TaskStep::state).containsExactly(StepState.PENDING, StepState.IN_PROGRESS);
    }

    @Test
    void finishingARunClearsWhatWasPending() {
        Task t = builder(TaskStatus.RUNNING).reason("algo").build();
        t.finishRun("Listo", NOW);
        assertThat(t.getProgress()).isEqualTo(100);
        assertThat(t.getReason()).isNull();
        assertThat(t.isHuman()).isFalse();
        assertThat(messages(t)).containsExactly("Completada");
        assertThatThrownBy(() -> builder(TaskStatus.QUEUED).build().finishRun("x", NOW))
                .isInstanceOf(DomainException.class).hasMessage("Solo termina una tarea en progreso");
    }

    @Test
    void completingAnyWayMarksEveryStepAsDone() {
        List<TaskStep> pending = List.of(new TaskStep("Uno", StepState.PENDING), new TaskStep("Dos", StepState.FAILED));
        Task finished = builder(TaskStatus.RUNNING).steps(pending).build();
        finished.finishRun("Listo", NOW);
        assertThat(finished.getSteps()).extracting(TaskStep::state).containsOnly(StepState.DONE);
        Task byClaude = aiOrderWithSteps(pending);
        byClaude.aiCompleted("Listo", NOW);
        assertThat(byClaude.getSteps()).extracting(TaskStep::state).containsOnly(StepState.DONE);
        Task byHand = builder(TaskStatus.WAITING).human(true).agent(Agent.raul()).steps(pending).build();
        byHand.execute(TaskCommandType.MARK_DONE, null, NOW);
        assertThat(byHand.getSteps()).extracting(TaskStep::state).containsOnly(StepState.DONE);
    }

    private static Task aiOrderWithSteps(List<TaskStep> steps) {
        return builder(TaskStatus.WAITING).type("AI_research").steps(steps).build();
    }

    @Test
    void aFailedRunMarksOnlyTheStepThatWasRunning() {
        Task t = builder(TaskStatus.RUNNING).reason("algo").steps(List.of(new TaskStep("Uno", StepState.DONE),
                new TaskStep("Dos", StepState.IN_PROGRESS), new TaskStep("Tres", StepState.PENDING))).build();
        t.failRun("FFmpeg falló", NOW);
        assertThat(t.getReason()).isNull();
        assertThat(t.getSteps()).extracting(TaskStep::state)
                .containsExactly(StepState.DONE, StepState.FAILED, StepState.PENDING);
        assertThat(messages(t)).containsExactly("Error: FFmpeg falló");
        assertThatThrownBy(() -> builder(TaskStatus.QUEUED).build().failRun("x", NOW))
                .isInstanceOf(DomainException.class).hasMessage("Solo falla una tarea en progreso");
    }

    @Test
    void progressAdvancesStepByStepAndNeverGoesBack() {
        Task t = builder(TaskStatus.RUNNING).steps(List.of(new TaskStep("Uno", StepState.PENDING),
                new TaskStep("Dos", StepState.PENDING), new TaskStep("Tres", StepState.DONE))).build();
        t.advance(40, NOW);
        // 40 % con tres pasos: el primero está hecho, el segundo en curso; el tercero ya hecho no retrocede
        assertThat(t.getSteps()).extracting(TaskStep::state)
                .containsExactly(StepState.DONE, StepState.IN_PROGRESS, StepState.DONE);
        t.advance(-30, NOW);
        assertThat(t.getProgress()).isEqualTo(40);
        assertThatThrownBy(() -> builder(TaskStatus.QUEUED).build().advance(1, NOW))
                .isInstanceOf(DomainException.class).hasMessage("Solo avanza una tarea en progreso");
    }

    @Test
    void advancingNeverTurnsAFailedStepIntoAPendingOne() {
        Task t = builder(TaskStatus.RUNNING).steps(List.of(new TaskStep("Uno", StepState.PENDING),
                new TaskStep("Dos", StepState.PENDING), new TaskStep("Tres", StepState.FAILED))).build();
        t.advance(10, NOW);
        assertThat(t.getSteps()).extracting(TaskStep::state)
                .containsExactly(StepState.IN_PROGRESS, StepState.PENDING, StepState.FAILED);
    }

    @Test
    void reachingTheEndKeepsAnExistingResultOrWritesADefaultOne() {
        Task withResult = builder(TaskStatus.RUNNING).progress(90).result("5 piezas").build();
        withResult.advance(10, NOW);
        assertThat(withResult.getResult()).isEqualTo("5 piezas");
        assertThat(messages(withResult)).containsExactly("Completada");

        Task without = builder(TaskStatus.RUNNING).progress(90).build();
        without.advance(50, NOW);
        assertThat(without.getResult()).isEqualTo("Completada.");
        assertThat(without.getProgress()).isEqualTo(100);

        Task noSteps = builder(TaskStatus.RUNNING).progress(10).build();
        noSteps.advance(20, NOW);
        assertThat(noSteps.getProgress()).isEqualTo(30);
        assertThat(noSteps.getSteps()).isEmpty();
    }

    @Test
    void reportedProgressIsIgnoredUnlessRunningAndNeverNegative() {
        Task running = builder(TaskStatus.RUNNING).progress(10).build();
        running.reportProgress(-5);
        assertThat(running.getProgress()).isZero();
        running.reportProgress(42);
        assertThat(running.getProgress()).isEqualTo(42);
        Task queued = builder(TaskStatus.QUEUED).progress(10).build();
        queued.reportProgress(80);
        assertThat(queued.getProgress()).isEqualTo(10);
    }

    @Test
    void blockingNeedsARunningOrQueuedTaskAndRestartsItsProgress() {
        Task queued = builder(TaskStatus.QUEUED).progress(30).build();
        queued.blockRun("Falta G:", "G:", NOW);
        assertThat(queued.getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(queued.getProgress()).isZero();
        assertThat(queued.getReason()).isEqualTo("Falta G:");
        assertThat(messages(queued)).containsExactly("Bloqueada: Falta G:");

        Task running = builder(TaskStatus.RUNNING).steps(List.of(new TaskStep("Uno", StepState.DONE),
                new TaskStep("Dos", StepState.IN_PROGRESS))).build();
        running.blockRun("Falta G:", "G:", NOW);
        assertThat(running.getSteps()).extracting(TaskStep::state).containsExactly(StepState.DONE, StepState.PENDING);

        assertThatThrownBy(() -> builder(TaskStatus.WAITING).build().blockRun("x", "G:", NOW))
                .isInstanceOf(DomainException.class).hasMessage("Solo se bloquea una tarea en progreso o en cola");
    }

    @Test
    void theFolderComingBackLeavesATraceAndOnlyAppliesToBlockedTasks() {
        Task t = builder(TaskStatus.RUNNING).build();
        t.blockRun("Falta G:", "G:\\Mi unidad", NOW);
        assertThat(t.resourceAvailable(NOW.plusSeconds(5))).isTrue();
        assertThat(t.getReason()).isEqualTo("Carpeta disponible de nuevo: en cola.");
        assertThat(messages(t)).containsExactly("Bloqueada: Falta G:", "Carpeta disponible de nuevo: G:\\Mi unidad");
        assertThat(builder(TaskStatus.BLOCKED).build().resourceAvailable(NOW)).isFalse();
    }

    @Test
    void theLogAddsALineToTheHistory() {
        Task t = builder(TaskStatus.RUNNING).build();
        t.log("Renderizando pieza 2", NOW);
        assertThat(t.getHistory()).containsExactly(new TaskHistoryEntry(NOW, "Renderizando pieza 2"));
        assertThat(messages(t)).containsExactly("Renderizando pieza 2");
    }

    @Test
    void requeueingStartsOverButNotWhileTheTaskIsInTheQueue() {
        Task t = builder(TaskStatus.FAILED).attempts(2).progress(60).result("viejo").error("falló")
                .steps(List.of(new TaskStep("Uno", StepState.DONE), new TaskStep("Dos", StepState.FAILED))).build();
        assertThat(t.requeue(NOW)).isTrue();
        assertThat(t.getAttempts()).isEqualTo(1);
        assertThat(t.getProgress()).isZero();
        assertThat(t.getResult()).isNull();
        assertThat(t.getReason()).isEqualTo("En cola.");
        assertThat(t.getSteps()).extracting(TaskStep::state).containsOnly(StepState.PENDING);
        assertThat(messages(t)).containsExactly("En cola de nuevo");

        assertThat(builder(TaskStatus.QUEUED).build().requeue(NOW)).isFalse();
        Task paused = builder(TaskStatus.WAITING).paused(true).build();
        assertThat(paused.requeue(NOW)).isTrue();
        assertThat(paused.isPaused()).isFalse();
    }

    @Test
    void recoveringAfterARestartExplainsWhy() {
        Task t = builder(TaskStatus.RUNNING).build();
        assertThat(t.recoverAfterRestart(NOW)).isTrue();
        assertThat(t.getReason()).isEqualTo("Recuperada tras reiniciar SocialHub: en cola.");
        assertThat(messages(t)).containsExactly("Recuperada tras reiniciar SocialHub");
    }

    @Test
    void lastChangeIsTheLastHistoryLineOrTheEpoch() {
        Task t = builder(TaskStatus.QUEUED).build();
        assertThat(t.lastChangeAt()).isEqualTo(Instant.EPOCH);
        t.log("uno", NOW);
        t.log("dos", NOW.plusSeconds(30));
        assertThat(t.lastChangeAt()).isEqualTo(NOW.plusSeconds(30));
    }

    @Test
    void clearingWhatIsPendingKeepsTheHistory() {
        Task t = builder(TaskStatus.RUNNING).build();
        t.execute(TaskCommandType.CANCEL, null, NOW);
        t.clearPending();
        assertThat(t.newHistory()).isEmpty();
        assertThat(t.pendingNotices()).isEmpty();
        assertThat(t.getHistory()).hasSize(1);
    }

    // ---- Encargos a Claude

    @Test
    void anOrderToClaudeIsRecognisedByItsTypePrefix() {
        assertThat(builder(TaskStatus.QUEUED).type("AI_research").build().isAiRequest()).isTrue();
        assertThat(builder(TaskStatus.QUEUED).type("RESEARCH").build().isAiRequest()).isFalse();
    }

    @Test
    void delegatingToClaudeWaitsForTheResultAndNotesAModelChange() {
        Task same = builder(TaskStatus.QUEUED).type("AI_x").human(true).build();
        same.delegateToAi(AiModel.SONNET, "Enviado a Claude", NOW);
        assertThat(same.getStatus()).isEqualTo(TaskStatus.WAITING);
        assertThat(same.isHuman()).isFalse();
        assertThat(same.getStartedAt()).isEqualTo(NOW);
        assertThat(same.getReason()).isEqualTo("Enviado a Claude");
        assertThat(messages(same)).containsExactly("Enviado a Claude");

        Task other = builder(TaskStatus.QUEUED).type("AI_x").build();
        other.delegateToAi(AiModel.OPUS, "Enviado a Claude", NOW);
        assertThat(other.getAgent()).isEqualTo(Agent.ai(AiModel.OPUS));
        assertThat(messages(other)).containsExactly("Modelo para este intento: Claude Opus", "Enviado a Claude");

        assertThatThrownBy(() -> builder(TaskStatus.WAITING).type("AI_x").build().delegateToAi(AiModel.SONNET, "x", NOW))
                .isInstanceOf(DomainException.class).hasMessage("Solo se encarga a Claude un encargo en cola");
        assertThatThrownBy(() -> builder(TaskStatus.QUEUED).build().delegateToAi(AiModel.SONNET, "x", NOW))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void anOrderStaysQueuedWithAVisibleReasonAndOnlyLeavesATraceWhenItChanges() {
        Task t = builder(TaskStatus.QUEUED).type("AI_x").build();
        assertThat(t.keepQueued("Límite diario alcanzado", NOW)).isTrue();
        assertThat(t.getReason()).isEqualTo("Límite diario alcanzado");
        assertThat(t.keepQueued("Límite diario alcanzado", NOW)).isFalse();
        assertThat(messages(t)).containsExactly("Límite diario alcanzado");
        assertThat(builder(TaskStatus.WAITING).type("AI_x").build().keepQueued("otro", NOW)).isFalse();
    }

    @Test
    void claudeFinishingStoresTheResult() {
        Task t = aiOrder(TaskStatus.WAITING, false);
        t.aiCompleted("3 clubes", NOW);
        assertThat(t.getStatus()).isEqualTo(TaskStatus.COMPLETED);
        assertThat(t.getResult()).isEqualTo("3 clubes");
        assertThat(messages(t)).containsExactly("Resultado de Claude recibido");
    }

    @Test
    void claudeFailingClosesTheQuestionAndKeepsTheError() {
        Task t = builder(TaskStatus.WAITING).type("AI_x").human(true).reason("pregunta").build();
        t.aiFailed("Contrato roto", NOW);
        assertThat(t.getStatus()).isEqualTo(TaskStatus.FAILED);
        assertThat(t.isHuman()).isFalse();
        assertThat(t.getError()).isEqualTo("Contrato roto");
        assertThat(t.getReason()).isNull();
        assertThat(messages(t)).containsExactly("Error de Claude: Contrato roto");
    }

    @Test
    void claudeAskingForHelpKeepsAtMostSixDistinctOptions() {
        Task t = aiOrder(TaskStatus.WAITING, false);
        t.aiNeedsHuman("¿Cuál?", List.of("a", "b", "c", "d", "e", "f", "g", "h"), NOW);
        assertThat(t.isHuman()).isTrue();
        assertThat(t.getReason()).isEqualTo("¿Cuál?");
        assertThat(t.getQuestionOptions()).containsExactly("a", "b", "c", "d", "e", "f");
        assertThat(messages(t)).containsExactly("Claude pide a Raúl: ¿Cuál?");

        Task plain = aiOrder(TaskStatus.WAITING, false);
        plain.aiNeedsHuman("¿Seguro?", NOW);
        assertThat(plain.getQuestionOptions()).isEmpty();
    }

    @Test
    void claudeOnlyAnswersATaskThatIsWaitingForIt() {
        String message = "La tarea no está esperando un resultado de Claude";
        Task paused = builder(TaskStatus.WAITING).type("AI_x").paused(true).build();
        assertThatThrownBy(() -> paused.aiCompleted("x", NOW)).isInstanceOf(DomainException.class).hasMessage(message);
        assertThatThrownBy(() -> paused.aiFailed("x", NOW)).isInstanceOf(DomainException.class).hasMessage(message);
        assertThatThrownBy(() -> paused.aiNeedsHuman("x", NOW)).isInstanceOf(DomainException.class).hasMessage(message);
        Task generic = builder(TaskStatus.WAITING).build();
        assertThatThrownBy(() -> generic.aiCompleted("x", NOW)).isInstanceOf(DomainException.class);
        Task running = builder(TaskStatus.RUNNING).type("AI_x").build();
        assertThatThrownBy(() -> running.aiCompleted("x", NOW)).isInstanceOf(DomainException.class);
    }

    @Test
    void waitingForClaudeDependsOnWhoHasTheBall() {
        Task waiting = aiOrder(TaskStatus.WAITING, false);
        assertThat(waiting.isAwaitingAiResult()).isTrue();
        assertThat(waiting.isWaitingForAi()).isTrue();

        // Claude ya pidió ayuda: sigue esperando su resultado, pero ahora la pelota la tiene Raúl
        Task asked = aiOrder(TaskStatus.WAITING, true);
        assertThat(asked.isAwaitingAiResult()).isTrue();
        assertThat(asked.isWaitingForAi()).isFalse();

        assertThat(builder(TaskStatus.WAITING).type("AI_x").paused(true).build().isAwaitingAiResult()).isFalse();
        assertThat(builder(TaskStatus.QUEUED).type("AI_x").build().isAwaitingAiResult()).isFalse();
        assertThat(builder(TaskStatus.WAITING).build().isAwaitingAiResult()).isFalse();
        assertThat(builder(TaskStatus.WAITING).build().isWaitingForAi()).isFalse();
    }

    @Test
    void anAnswerHasALimitAndAGenericQuestionWhenClaudeGaveNone() {
        Task limit = aiOrder(TaskStatus.WAITING, true);
        limit.answerAi("x".repeat(Task.MAX_ANSWER_LENGTH), NOW);
        assertThat(limit.getStatus()).isEqualTo(TaskStatus.QUEUED);

        Task noQuestion = aiOrder(TaskStatus.WAITING, true);
        noQuestion.answerAi("Sí", NOW);
        assertThat(noQuestion.getHumanAnswers()).containsExactly(new HumanAnswer("Claude necesita que lo revises.", "Sí", NOW));

        Task blank = builder(TaskStatus.WAITING).type("AI_x").human(true).agent(Agent.raul()).reason("  ").build();
        blank.answerAi("Sí", NOW);
        assertThat(blank.getHumanAnswers().getFirst().question()).isEqualTo("Claude necesita que lo revises.");
    }

    @Test
    void answeringLeavesTheOrderAsAManualRequestReadyToGoBackToClaude() {
        Task t = builder(TaskStatus.WAITING).type("AI_x").human(true).agent(Agent.raul()).reason("¿Cuál?").error("viejo").build();
        t.answerAi("Esta", NOW);
        assertThat(t.isManual()).isTrue();
        assertThat(t.getError()).isNull();
        assertThat(t.getReason()).isEqualTo("Respuesta enviada: el encargo vuelve a Claude en cola.");
        assertThatThrownBy(() -> t.answerAi("otra", NOW)).isInstanceOf(DomainException.class);
        Task paused = builder(TaskStatus.WAITING).type("AI_x").human(true).paused(true).build();
        assertThatThrownBy(() -> paused.answerAi("x", NOW)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> aiOrder(TaskStatus.WAITING, true).answerAi(null, NOW))
                .isInstanceOf(DomainException.class).hasMessageContaining("Escribe una respuesta");
    }

    @Test
    void onlyAnOrderToClaudeCanBeMarkedAsManual() {
        Task ai = builder(TaskStatus.QUEUED).type("AI_x").build();
        ai.markManual();
        assertThat(ai.isManual()).isTrue();
        Task generic = builder(TaskStatus.QUEUED).build();
        generic.markManual();
        assertThat(generic.isManual()).isFalse();
    }

    @Test
    void anOrderThatFailedIsRetriedByItselfWhileAttemptsRemain() {
        assertThat(builder(TaskStatus.FAILED).type("AI_x").build().canAutoRetry()).isTrue();
        assertThat(builder(TaskStatus.FAILED).type("AI_x").attempts(2).build().canAutoRetry()).isFalse();
        assertThat(builder(TaskStatus.FAILED).build().canAutoRetry()).isFalse();
        assertThat(builder(TaskStatus.QUEUED).type("AI_x").build().canAutoRetry()).isFalse();

        Task t = builder(TaskStatus.FAILED).type("AI_x").error("falló").build();
        t.autoRetry(NOW);
        assertThat(t.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(t.getAttempts()).isEqualTo(2);
        assertThat(messages(t)).containsExactly("Reintento 2 de 2", "Reintentado por SocialHub sin esperar a Raúl");
        assertThatThrownBy(() -> t.autoRetry(NOW)).isInstanceOf(DomainException.class).hasMessage("No se puede reintentar solo");
    }

    @Test
    void countsGroupTheStatesAndAddWaitingToQueued() {
        TaskCounts counts = TaskCounts.of(List.of(builder(TaskStatus.RUNNING).build(), builder(TaskStatus.QUEUED).build(),
                builder(TaskStatus.WAITING).build(), builder(TaskStatus.BLOCKED).build(), builder(TaskStatus.FAILED).build(),
                builder(TaskStatus.COMPLETED).build(), builder(TaskStatus.IDLE).build(), builder(TaskStatus.CANCELLED).build(),
                builder(TaskStatus.CANCELLED).build()));
        assertThat(counts).isEqualTo(new TaskCounts(9, 1, 2, 1, 1, 1, 1, 2));
        assertThat(TaskCounts.of(List.of())).isEqualTo(new TaskCounts(0, 0, 0, 0, 0, 0, 0, 0));
    }
}
