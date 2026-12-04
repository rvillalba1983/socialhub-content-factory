package com.socialhub.production.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.socialhub.platform.DomainException;
import com.socialhub.platform.NotFoundException;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.production.AiTask;
import com.socialhub.production.ProductionAiTasks.BlockedAi;
import com.socialhub.production.ProductionAiTasks.Cover;
import com.socialhub.production.ProductionAiTasks.Covering;
import com.socialhub.production.ProductionAiTasks.RetryableAi;
import com.socialhub.production.TaskRequest;
import com.socialhub.production.application.ProductionService.Claimed;
import com.socialhub.production.domain.Agent;
import com.socialhub.production.domain.AgentKind;
import com.socialhub.production.domain.AiModel;
import com.socialhub.production.domain.HumanAnswer;
import com.socialhub.production.domain.StatusLevel;
import com.socialhub.production.domain.Station;
import com.socialhub.production.domain.StationCommandType;
import com.socialhub.production.domain.StationRepository;
import com.socialhub.production.domain.Task;
import com.socialhub.production.domain.TaskCommandType;
import com.socialhub.production.domain.TaskFilter;
import com.socialhub.production.domain.TaskHistoryEntry;
import com.socialhub.production.domain.TaskRepository;
import com.socialhub.production.domain.TaskStatus;
import com.socialhub.production.domain.events.ProductionEvents.TaskCancelledByHand;
import com.socialhub.production.domain.events.ProductionEvents.TaskInterrupted;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/** Los casos de uso de producción sin Spring ni base de datos: réplicas en memoria de las tareas y las estaciones. */
class ProductionServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant EARLIER = NOW.minus(Duration.ofHours(2));

    private final List<Object> events = new ArrayList<>();
    private final Stations stations = new Stations();
    private final Tasks tasks = new Tasks(stations);
    private final ProductionService service =
            new ProductionService(tasks, stations, events::add, Clock.fixed(NOW, ZoneOffset.UTC));

    // ------------------------------------------------------------------ Réplicas

    static final class Stations implements StationRepository {
        final Map<String, Station> byId = new LinkedHashMap<>();
        final List<String> saves = new ArrayList<>();

        @Override public Optional<Station> findById(String id) { return Optional.ofNullable(byId.get(id)); }
        @Override public List<Station> findAll() { return List.copyOf(byId.values()); }

        @Override
        public Station save(Station station) {
            byId.put(station.getId(), station);
            saves.add(station.getId());
            return station;
        }
    }

    static final class Tasks implements TaskRepository {
        final Map<String, Task> byId = new LinkedHashMap<>();
        final List<String> saves = new ArrayList<>();
        final Stations stations;
        Set<String> claimedTypes;
        int claimedLimit = -1;

        Tasks(Stations stations) { this.stations = stations; }

        /** Como el adaptador de verdad: lo guardado es una copia y cada lectura devuelve otra nueva. */
        static Task copy(Task t) {
            return Task.builder().id(t.getId()).stationId(t.getStationId()).promotionId(t.getPromotionId()).type(t.getType())
                    .title(t.getTitle()).goal(t.getGoal()).why(t.getWhy()).inputs(t.getInputs()).status(t.getStatus())
                    .paused(t.isPaused()).progress(t.getProgress()).agent(t.getAgent()).reason(t.getReason()).error(t.getError())
                    .result(t.getResult()).human(t.isHuman()).attempts(t.getAttempts()).maxAttempts(t.getMaxAttempts())
                    .startedAt(t.getStartedAt()).steps(t.getSteps()).checks(t.getChecks()).dependsOn(t.getDependsOn())
                    .history(t.getHistory()).demo(t.isDemo()).version(t.getVersion()).waitingFor(t.getWaitingFor())
                    .manual(t.isManual()).humanAnswers(t.getHumanAnswers()).questionOptions(t.getQuestionOptions()).build();
        }

        @Override public Optional<Task> findById(String id) { return Optional.ofNullable(byId.get(id)).map(Tasks::copy); }
        @Override public List<Task> findAll(TaskFilter filter) { throw new UnsupportedOperationException(); }

        @Override
        public List<Task> findByStation(String stationId) {
            return byId.values().stream().filter(t -> t.getStationId().equals(stationId)).map(Tasks::copy).toList();
        }

        @Override
        public List<Task> findByStatusIn(Collection<TaskStatus> statuses) {
            return byId.values().stream().filter(t -> statuses.contains(t.getStatus())).map(Tasks::copy).toList();
        }

        @Override
        public List<Task> findByTypeAndPromotion(String type, String promotionId, Collection<TaskStatus> statuses) {
            return byId.values().stream().filter(t -> t.getType().equals(type) && promotionId.equals(t.getPromotionId())
                    && statuses.contains(t.getStatus())).map(Tasks::copy).toList();
        }

        @Override
        public Set<String> completedIds() {
            return byId.values().stream().filter(t -> t.getStatus() == TaskStatus.COMPLETED).map(Task::getId)
                    .collect(java.util.stream.Collectors.toSet());
        }

        @Override
        public Task save(Task task) {
            byId.put(task.getId(), copy(task));
            saves.add(task.getId());
            // Como el adaptador de verdad: lo pendiente se limpia al guardar
            task.clearPending();
            return task;
        }

        @Override
        public List<Task> claimQueued(Set<String> types, int limit) {
            claimedTypes = types;
            claimedLimit = limit;
            return byId.values().stream().filter(t -> t.getStatus() == TaskStatus.QUEUED && types.contains(t.getType()))
                    .filter(t -> stations.findById(t.getStationId()).map(Station::acceptsWork).orElse(false))
                    .limit(limit).map(Tasks::copy).toList();
        }
    }

    // ------------------------------------------------------------------ Apoyo

    private Station station(String id, boolean paused) {
        Station station = Station.builder().id(id).position(stations.byId.size()).name("Estación " + id)
                .status(paused ? StatusLevel.WAITING : StatusLevel.OK).previousStatus(paused ? StatusLevel.OK : null)
                .paused(paused).build();
        stations.byId.put(id, station);
        return station;
    }

    private Task put(String id, TaskStatus status, Consumer<Task.TaskBuilder> custom) {
        Task.TaskBuilder builder = Task.builder().id(id).stationId("gen").promotionId("promo").type("GENERIC").title("Tarea " + id)
                .status(status).agent(Agent.ai(AiModel.SONNET)).attempts(1).maxAttempts(2);
        custom.accept(builder);
        Task task = builder.build();
        tasks.byId.put(id, task);
        return task;
    }

    private Task put(String id, TaskStatus status) { return put(id, status, b -> { }); }

    private Task putAi(String id, TaskStatus status, Consumer<Task.TaskBuilder> custom) {
        return put(id, status, b -> {
            b.type("AI_DEMO").goal("Objetivo").inputs(List.of("f1")).maxAttempts(3);
            custom.accept(b);
        });
    }

    private Task putAi(String id, TaskStatus status) { return putAi(id, status, b -> { }); }

    private Task stored(String id) { return tasks.byId.get(id); }

    private static TaskHistoryEntry at(Instant when) { return new TaskHistoryEntry(when, "Creada"); }

    private static TaskRequest request(String type, List<String> dependsOn) {
        return new TaskRequest("gen", "promo", type, "Título", "Objetivo", List.of("a", "b"), dependsOn);
    }

    private static List<String> messages(Task task) { return task.getHistory().stream().map(TaskHistoryEntry::message).toList(); }

    private static RandomGenerator fixed(double value) {
        return new RandomGenerator() {
            @Override public long nextLong() { return 0; }
            @Override public double nextDouble() { return value; }
        };
    }

    // ------------------------------------------------------------------ Órdenes sobre una tarea

    @Test
    void anOrderChangesTheTaskSavesItAndTellsTheScreenAfterItsNotices() {
        station("gen", false);
        put("t1", TaskStatus.RUNNING);

        Task result = service.execute("t1", TaskCommandType.PAUSE, null);

        assertThat(result.getStatus()).isEqualTo(TaskStatus.WAITING);
        assertThat(stored("t1").isPaused()).isTrue();
        assertThat(tasks.saves).containsExactly("t1");
        assertThat(events).containsExactly(new TaskInterrupted("t1"), new FactoryChanged("task", "t1"));
    }

    @Test
    void cancellingARunningTaskInterruptsItAndAnnouncesTheCancellationInThatOrder() {
        put("t1", TaskStatus.RUNNING, b -> b.inputs(List.of("x")));
        service.execute("t1", TaskCommandType.CANCEL, null);
        assertThat(events).containsExactly(new TaskInterrupted("t1"), new TaskCancelledByHand("t1", "GENERIC", List.of("x")),
                new FactoryChanged("task", "t1"));
    }

    @Test
    void anOrderOnAnUnknownTaskIsNotFound() {
        assertThatThrownBy(() -> service.execute("nada", TaskCommandType.PAUSE, null)).isInstanceOf(NotFoundException.class)
                .hasMessage("No existe la tarea nada");
    }

    @Test
    void anOrderNotAllowedInTheStateSavesNothing() {
        put("t1", TaskStatus.COMPLETED);
        assertThatThrownBy(() -> service.execute("t1", TaskCommandType.PAUSE, null)).isInstanceOf(DomainException.class);
        assertThat(tasks.saves).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void changingTheAgentUsesTheModelGiven() {
        put("t1", TaskStatus.QUEUED);
        service.execute("t1", TaskCommandType.CHANGE_AGENT, AiModel.OPUS);
        assertThat(stored("t1").getAgent()).isEqualTo(Agent.ai(AiModel.OPUS));
    }

    @Test
    void whatRaulRetriesRerunsOrReopensByHandGoesOutAsUrgent() {
        putAi("failed", TaskStatus.FAILED, b -> b.error("falló"));
        putAi("done", TaskStatus.COMPLETED);
        putAi("cancelled", TaskStatus.CANCELLED);
        service.execute("failed", TaskCommandType.RETRY, null);
        service.execute("done", TaskCommandType.RERUN, null);
        service.execute("cancelled", TaskCommandType.REOPEN, null);
        assertThat(stored("failed").isManual()).isTrue();
        assertThat(stored("done").isManual()).isTrue();
        assertThat(stored("cancelled").isManual()).isTrue();
        assertThat(stored("failed").getStatus()).isEqualTo(TaskStatus.QUEUED);
    }

    @Test
    void otherOrdersDoNotMakeTheTaskUrgentAndAPlainTaskIsNeverUrgent() {
        putAi("queued", TaskStatus.QUEUED);
        put("failed", TaskStatus.FAILED, b -> b.error("falló"));
        service.execute("queued", TaskCommandType.CHANGE_AGENT, AiModel.OPUS);
        service.execute("failed", TaskCommandType.RETRY, null);
        assertThat(stored("queued").isManual()).isFalse();
        assertThat(stored("failed").isManual()).isFalse();
    }

    @Test
    void anOrderThatCompletesATaskReleasesTheOnesWaitingForIt() {
        put("t1", TaskStatus.WAITING, b -> b.human(true));
        put("waiting", TaskStatus.BLOCKED, b -> b.dependsOn(Set.of("t1")));
        put("other", TaskStatus.BLOCKED, b -> b.dependsOn(Set.of("t1", "nunca")));

        service.execute("t1", TaskCommandType.MARK_DONE, null);

        assertThat(stored("waiting").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(stored("other").getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(tasks.saves).containsExactly("t1", "waiting");
        assertThat(events).containsExactly(new FactoryChanged("task", "t1"), new FactoryChanged("task", "waiting"));
    }

    @Test
    void markingATaskManualOnlyAffectsClaudeOrders() {
        putAi("ai", TaskStatus.QUEUED);
        put("plain", TaskStatus.QUEUED);
        service.markManual("ai");
        service.markManual("plain");
        assertThat(stored("ai").isManual()).isTrue();
        assertThat(stored("plain").isManual()).isFalse();
        assertThat(tasks.saves).containsExactly("ai", "plain");
        assertThatThrownBy(() -> service.markManual("nada")).isInstanceOf(NotFoundException.class).hasMessage("No existe la tarea nada");
    }

    @Test
    void aTaskIsFinishedWhenCompletedFailedCancelledOrUnknown() {
        for (TaskStatus status : TaskStatus.values()) put(status.name(), status);
        for (TaskStatus status : TaskStatus.values()) {
            boolean expected = status == TaskStatus.COMPLETED || status == TaskStatus.FAILED || status == TaskStatus.CANCELLED;
            assertThat(service.isFinished(status.name())).as(status.name()).isEqualTo(expected);
        }
        assertThat(service.isFinished("no-existe")).isTrue();
    }

    @Test
    void withdrawingAnOrderCancelsItWithItsOwnReason() {
        putAi("t1", TaskStatus.QUEUED);
        service.withdrawAi("t1", "Ya no hace falta");
        assertThat(stored("t1").getStatus()).isEqualTo(TaskStatus.CANCELLED);
        assertThat(stored("t1").getReason()).isEqualTo("Ya no hace falta");
        assertThat(tasks.saves).containsExactly("t1");
        assertThat(events).containsExactly(new FactoryChanged("task", "t1"));
    }

    @Test
    void anOrderThatCannotBeWithdrawnIsRefusedAndAnUnknownOneIsNotFound() {
        putAi("t1", TaskStatus.COMPLETED);
        assertThatThrownBy(() -> service.withdrawAi("t1", "x")).isInstanceOf(DomainException.class);
        assertThat(tasks.saves).isEmpty();
        assertThatThrownBy(() -> service.withdrawAi("nada", "x")).isInstanceOf(NotFoundException.class);
    }

    // ------------------------------------------------------------------ Órdenes sobre una estación

    @Test
    void pausingAStationPausesOnlyItsRunningTasks() {
        station("gen", false);
        station("otra", false);
        put("running", TaskStatus.RUNNING);
        put("queued", TaskStatus.QUEUED);
        put("elsewhere", TaskStatus.RUNNING, b -> b.stationId("otra"));

        Station result = service.execute("gen", StationCommandType.PAUSE);

        assertThat(result.isPaused()).isTrue();
        assertThat(stations.byId.get("gen").isPaused()).isTrue();
        assertThat(stations.saves).containsExactly("gen");
        assertThat(stored("running").isPaused()).isTrue();
        assertThat(stored("queued").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(stored("elsewhere").getStatus()).isEqualTo(TaskStatus.RUNNING);
        assertThat(tasks.saves).containsExactly("running");
        assertThat(events).containsExactly(new TaskInterrupted("running"), new FactoryChanged("task", "running"),
                new FactoryChanged("station", "gen"));
    }

    @Test
    void resumingAStationPutsItsPausedTasksBackInTheQueue() {
        station("gen", true);
        put("paused", TaskStatus.WAITING, b -> b.paused(true));
        put("waiting", TaskStatus.WAITING, b -> b.human(true));
        put("running", TaskStatus.RUNNING);

        Station result = service.execute("gen", StationCommandType.RESUME);

        assertThat(result.isPaused()).isFalse();
        assertThat(stored("paused").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(stored("paused").isPaused()).isFalse();
        assertThat(stored("waiting").getStatus()).isEqualTo(TaskStatus.WAITING);
        assertThat(stored("running").getStatus()).isEqualTo(TaskStatus.RUNNING);
        assertThat(tasks.saves).containsExactly("paused");
        assertThat(events).containsExactly(new FactoryChanged("task", "paused"), new FactoryChanged("station", "gen"));
    }

    @Test
    void anOrderOnAnUnknownStationIsNotFoundAndOnTheWrongStateChangesNothing() {
        assertThatThrownBy(() -> service.execute("nada", StationCommandType.PAUSE)).isInstanceOf(NotFoundException.class)
                .hasMessage("No existe la estación nada");
        station("gen", true);
        put("running", TaskStatus.RUNNING);
        assertThatThrownBy(() -> service.execute("gen", StationCommandType.PAUSE)).isInstanceOf(DomainException.class);
        assertThat(stations.saves).isEmpty();
        assertThat(tasks.saves).isEmpty();
        assertThat(events).isEmpty();
    }

    // ------------------------------------------------------------------ Un paso del simulador

    @Test
    void aTickAdvancesRunningTasksAndStartsQueuedOnesInStationsThatAcceptWork() {
        station("gen", false);
        station("parada", true);
        put("running", TaskStatus.RUNNING, b -> b.progress(50));
        put("queued", TaskStatus.QUEUED);
        put("stopped", TaskStatus.QUEUED, b -> b.stationId("parada"));
        put("lost", TaskStatus.QUEUED, b -> b.stationId("no-existe"));
        put("done", TaskStatus.COMPLETED);

        int changed = service.engineTick(fixed(0.5));

        assertThat(changed).isEqualTo(2);
        assertThat(stored("running").getProgress()).isCloseTo(50.525, within(1e-9));
        assertThat(stored("queued").getStatus()).isEqualTo(TaskStatus.RUNNING);
        assertThat(stored("stopped").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(stored("lost").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(tasks.saves).containsExactlyInAnyOrder("running", "queued");
    }

    @Test
    void theAdvanceDependsOnTheRandomNumber() {
        station("gen", false);
        put("running", TaskStatus.RUNNING, b -> b.progress(10));
        service.engineTick(fixed(0.0));
        assertThat(stored("running").getProgress()).isCloseTo(10.25, within(1e-9));
        service.engineTick(fixed(1.0));
        assertThat(stored("running").getProgress()).isCloseTo(11.05, within(1e-9));
    }

    @Test
    void aTickWithNothingToDoChangesNothing() {
        station("gen", true);
        put("queued", TaskStatus.QUEUED);
        put("blocked", TaskStatus.BLOCKED, b -> b.dependsOn(Set.of("nunca")));
        assertThat(service.engineTick(fixed(0.5))).isZero();
        assertThat(tasks.saves).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void aTickAlsoCountsTheTasksReleasedByOneThatJustFinished() {
        station("gen", false);
        put("almost", TaskStatus.RUNNING, b -> b.progress(99.9));
        put("waiting", TaskStatus.BLOCKED, b -> b.dependsOn(Set.of("almost")));

        int changed = service.engineTick(fixed(0.5));

        assertThat(changed).isEqualTo(2);
        assertThat(stored("almost").getStatus()).isEqualTo(TaskStatus.COMPLETED);
        assertThat(stored("waiting").getStatus()).isEqualTo(TaskStatus.QUEUED);
    }

    // ------------------------------------------------------------------ Crear tareas

    @Test
    void aNewTaskWithoutDependenciesStartsQueuedWithItsDataAndALocalAgent() {
        station("gen", false);

        String id = service.submitTask(request("GENERIC", List.of()), "FFmpeg");

        Task task = stored(id);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(task.getReason()).isEqualTo("En cola.");
        assertThat(task.getAgent()).isEqualTo(new Agent(AgentKind.LOCAL, "FFmpeg"));
        assertThat(task.getStationId()).isEqualTo("gen");
        assertThat(task.getPromotionId()).isEqualTo("promo");
        assertThat(task.getType()).isEqualTo("GENERIC");
        assertThat(task.getTitle()).isEqualTo("Título");
        assertThat(task.getGoal()).isEqualTo("Objetivo");
        assertThat(task.getInputs()).containsExactly("a", "b");
        assertThat(task.getAttempts()).isEqualTo(1);
        assertThat(task.getMaxAttempts()).isEqualTo(2);
        assertThat(task.isDemo()).isFalse();
        assertThat(messages(task)).containsExactly("Creada");
        assertThat(task.getHistory().getFirst().at()).isEqualTo(NOW);
        assertThat(tasks.saves).containsExactly(id);
        assertThat(events).containsExactly(new FactoryChanged("task", id));
    }

    @Test
    void theSameRequestTwiceMakesTwoTasksWithDifferentIdentifiers() {
        station("gen", false);
        String first = service.submitTask(request("GENERIC", List.of()), "FFmpeg");
        Task second = service.submit(request("GENERIC", List.of()), "FFmpeg");
        assertThat(second.getId()).isNotEqualTo(first);
        assertThat(tasks.byId).hasSize(2);
    }

    @Test
    void aTaskWaitsForItsUnfinishedDependenciesAndSkipsTheOnesAlreadyDone() {
        station("gen", false);
        put("done", TaskStatus.COMPLETED);
        put("open", TaskStatus.RUNNING);

        Task free = service.submit(request("GENERIC", List.of("done")), "FFmpeg");
        Task waiting = service.submit(request("GENERIC", List.of("done", "open")), "FFmpeg");

        assertThat(free.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(waiting.getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(waiting.getReason()).isEqualTo("Espera a que terminen sus dependencias.");
        assertThat(waiting.getDependsOn()).containsExactlyInAnyOrder("done", "open");
    }

    @Test
    void aTaskForAMissingStationOrDependencyIsRefusedAndNothingIsSaved() {
        assertThatThrownBy(() -> service.submit(request("GENERIC", List.of()), "FFmpeg")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No existe la estación gen");
        station("gen", false);
        assertThatThrownBy(() -> service.submit(request("GENERIC", List.of("fantasma")), "FFmpeg"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("No existe la tarea fantasma");
        assertThat(tasks.saves).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void submittingWithAnIdentifierCreatesItOrRequeuesWhatWasAlreadyThere() {
        station("gen", false);
        service.submitOrRequeue("fijo", request("GENERIC", List.of()), "FFmpeg");
        assertThat(stored("fijo").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(tasks.saves).containsExactly("fijo");

        // En marcha: no se toca
        stored("fijo").startFromQueue(NOW);
        tasks.saves.clear();
        service.submitOrRequeue("fijo", request("GENERIC", List.of()), "FFmpeg");
        assertThat(stored("fijo").getStatus()).isEqualTo(TaskStatus.RUNNING);
        assertThat(tasks.saves).isEmpty();

        // Terminada: vuelve a la cola
        put("hecha", TaskStatus.COMPLETED, b -> b.attempts(2));
        service.submitOrRequeue("hecha", request("GENERIC", List.of()), "FFmpeg");
        assertThat(stored("hecha").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(stored("hecha").getAttempts()).isEqualTo(1);
        assertThat(tasks.saves).containsExactly("hecha");
        assertThat(tasks.byId).hasSize(2);
    }

    @Test
    void anOrderForClaudeNeedsAnAiTypeAndGetsThreeAttemptsWithTheChosenModel() {
        station("gen", false);
        assertThatThrownBy(() -> service.submitAi(request("GENERIC", List.of()), "SONNET")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Un encargo a Claude debe tener un tipo AI_…");
        assertThatThrownBy(() -> service.submitAi(request("AI_TEXTS", List.of()), "NOPE")).isInstanceOf(IllegalArgumentException.class);
        assertThat(tasks.saves).isEmpty();

        String id = service.submitAi(request("AI_TEXTS", List.of()), "OPUS");

        Task task = stored(id);
        assertThat(task.getMaxAttempts()).isEqualTo(3);
        assertThat(task.getAgent()).isEqualTo(Agent.ai(AiModel.OPUS));
        assertThat(task.isAiRequest()).isTrue();
        assertThat(task.getStatus()).isEqualTo(TaskStatus.QUEUED);
    }

    // ------------------------------------------------------------------ Consultas de encargos a Claude

    @Test
    void anAiTaskIsShownWithItsModelCreationAndAnswers() {
        putAi("t1", TaskStatus.WAITING, b -> b.agent(Agent.ai(AiModel.OPUS)).attempts(2).manual(true).promotionId("p9")
                .history(List.of(at(EARLIER), at(NOW))).humanAnswers(List.of(new HumanAnswer("¿Cuál?", "Esta", NOW))));

        AiTask ai = service.aiTask("t1").orElseThrow();

        assertThat(ai.id()).isEqualTo("t1");
        assertThat(ai.type()).isEqualTo("AI_DEMO");
        assertThat(ai.promotionId()).isEqualTo("p9");
        assertThat(ai.title()).isEqualTo("Tarea t1");
        assertThat(ai.goal()).isEqualTo("Objetivo");
        assertThat(ai.inputs()).containsExactly("f1");
        assertThat(ai.attempt()).isEqualTo(2);
        assertThat(ai.model()).isEqualTo("OPUS");
        assertThat(ai.createdAt()).isEqualTo(EARLIER);
        assertThat(ai.manual()).isTrue();
        assertThat(ai.humanAnswers()).containsExactly(new AiTask.HumanAnswer("¿Cuál?", "Esta", NOW));
    }

    @Test
    void theModelOfAnAiTaskFallsBackToSonnetWhenItIsNotAKnownOne() {
        putAi("human", TaskStatus.WAITING, b -> b.agent(Agent.raul()));
        putAi("odd", TaskStatus.WAITING, b -> b.agent(new Agent(AgentKind.AI, "Otro")));
        putAi("empty", TaskStatus.WAITING);
        assertThat(service.aiTask("human").orElseThrow().model()).isEqualTo("SONNET");
        assertThat(service.aiTask("odd").orElseThrow().model()).isEqualTo("SONNET");
        assertThat(service.aiTask("empty").orElseThrow().createdAt()).isEqualTo(Instant.EPOCH);
        assertThat(service.aiTask("empty").orElseThrow().humanAnswers()).isEmpty();
        stored("empty").getHistory();
        putAi("haiku", TaskStatus.WAITING, b -> b.agent(Agent.ai(AiModel.HAIKU)));
        assertThat(service.aiTask("haiku").orElseThrow().model()).isEqualTo("HAIKU");
    }

    @Test
    void onlyAnAiOrderIsReturnedAsAiTask() {
        put("plain", TaskStatus.QUEUED);
        assertThat(service.aiTask("plain")).isEmpty();
        assertThat(service.aiTask("nada")).isEmpty();
    }

    @Test
    void queuedOrdersComeByArrivalThenByIdentifier() {
        putAi("b", TaskStatus.QUEUED, x -> x.history(List.of(at(NOW))));
        putAi("z", TaskStatus.QUEUED, x -> x.history(List.of(at(EARLIER))));
        putAi("a", TaskStatus.QUEUED, x -> x.history(List.of(at(NOW))));
        put("plain", TaskStatus.QUEUED, x -> x.history(List.of(at(EARLIER))));
        putAi("running", TaskStatus.RUNNING, x -> x.history(List.of(at(EARLIER))));
        assertThat(service.queuedAiTasks()).extracting(AiTask::id).containsExactly("z", "a", "b");
    }

    @Test
    void blockedOrdersAreOnlyTheOnesWaitingForAFolderAndComeByArrival() {
        putAi("late", TaskStatus.BLOCKED, b -> b.waitingFor("G:/uno").history(List.of(at(NOW))));
        putAi("early", TaskStatus.BLOCKED, b -> b.waitingFor("G:/dos").history(List.of(at(EARLIER))));
        putAi("a-tie", TaskStatus.BLOCKED, b -> b.waitingFor("G:/tres").history(List.of(at(NOW))));
        putAi("dependencies", TaskStatus.BLOCKED, b -> b.dependsOn(Set.of("x")));
        put("plain", TaskStatus.BLOCKED, b -> b.waitingFor("G:/cuatro"));
        putAi("queued", TaskStatus.QUEUED);

        List<BlockedAi> blocked = service.blockedAiTasks();

        assertThat(blocked).extracting(b -> b.task().id()).containsExactly("early", "a-tie", "late");
        assertThat(blocked).extracting(BlockedAi::waitingFor).containsExactly("G:/dos", "G:/tres", "G:/uno");
    }

    @Test
    void coveringOrdersExplainHowEachOneOccupiesItsInputs() {
        putAi("queued", TaskStatus.QUEUED, b -> b.history(List.of(at(EARLIER))));
        putAi("running", TaskStatus.RUNNING);
        putAi("waiting", TaskStatus.WAITING);
        putAi("blocked", TaskStatus.BLOCKED);
        putAi("done", TaskStatus.COMPLETED, b -> b.result("hecho").history(List.of(at(NOW))));
        putAi("retry", TaskStatus.FAILED, b -> b.attempts(1));
        putAi("dead", TaskStatus.FAILED, b -> b.attempts(3));
        putAi("cancelled", TaskStatus.CANCELLED);
        putAi("other-promo", TaskStatus.QUEUED, b -> b.promotionId("otra"));
        put("plain", TaskStatus.QUEUED);

        List<Covering> covering = service.coveringAiTasks("AI_DEMO", "promo");

        assertThat(covering).extracting(c -> c.task().id())
                .containsExactly("queued", "running", "waiting", "blocked", "done", "retry", "dead");
        assertThat(covering).extracting(Covering::cover).containsExactly(Cover.OPEN, Cover.OPEN, Cover.OPEN, Cover.OPEN, Cover.DONE,
                Cover.OPEN, Cover.FAILED);
        Covering done = covering.get(4);
        assertThat(done.result()).isEqualTo("hecho");
        assertThat(done.at()).isEqualTo(NOW);
        assertThat(covering.getFirst().at()).isEqualTo(EARLIER);
        assertThat(covering.getFirst().result()).isNull();
        // Un tipo sin «AI_» no es un encargo a Claude aunque coincida
        assertThat(service.coveringAiTasks("GENERIC", "promo")).isEmpty();
    }

    @Test
    void onlyFailedOrdersWithAttemptsLeftCanBeRetried() {
        putAi("retry", TaskStatus.FAILED, b -> b.attempts(2).history(List.of(at(EARLIER))));
        putAi("dead", TaskStatus.FAILED, b -> b.attempts(3));
        put("plain", TaskStatus.FAILED, b -> b.attempts(1));
        putAi("queued", TaskStatus.QUEUED);

        List<RetryableAi> retryable = service.retryableAiTasks();

        assertThat(retryable).containsExactly(new RetryableAi("retry", "AI_DEMO", EARLIER));
    }

    @Test
    void retryingByItselfQueuesTheOrderAgainWithoutMakingItUrgent() {
        putAi("t1", TaskStatus.FAILED, b -> b.attempts(1).error("falló"));
        service.autoRetry("t1");
        assertThat(stored("t1").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(stored("t1").getAttempts()).isEqualTo(2);
        assertThat(stored("t1").isManual()).isFalse();
        assertThat(messages(stored("t1"))).contains("Reintentado por SocialHub sin esperar a Raúl");
        assertThat(tasks.saves).containsExactly("t1");
        assertThat(events).containsExactly(new FactoryChanged("task", "t1"));
    }

    @Test
    void retryingByItselfIsRefusedWhenThereAreNoAttemptsLeftOrNoTask() {
        putAi("dead", TaskStatus.FAILED, b -> b.attempts(3));
        assertThatThrownBy(() -> service.autoRetry("dead")).isInstanceOf(DomainException.class);
        assertThat(tasks.saves).isEmpty();
        assertThatThrownBy(() -> service.autoRetry("nada")).isInstanceOf(NotFoundException.class);
    }

    @Test
    void theOrderWaitingForClaudeIsFoundByItsIdentifierAndStateOnly() {
        putAi("waiting", TaskStatus.WAITING);
        putAi("asked", TaskStatus.WAITING, b -> b.human(true));
        putAi("paused", TaskStatus.WAITING, b -> b.paused(true));
        putAi("queued", TaskStatus.QUEUED);
        put("plain", TaskStatus.WAITING);

        assertThat(service.waitingAiTask("waiting")).isPresent();
        assertThat(service.waitingAiTask("asked")).isEmpty();
        assertThat(service.waitingAiTask("paused")).isEmpty();
        assertThat(service.waitingAiTask("queued")).isEmpty();
        assertThat(service.waitingAiTask("plain")).isEmpty();
        assertThat(service.waitingAiTask("nada")).isEmpty();

        assertThat(service.awaitingAiResult("waiting")).isPresent();
        assertThat(service.awaitingAiResult("asked")).isPresent();
        assertThat(service.awaitingAiResult("paused")).isEmpty();
        assertThat(service.awaitingAiResult("queued")).isEmpty();
        assertThat(service.awaitingAiResult("plain")).isEmpty();
        assertThat(service.awaitingAiResult("nada")).isEmpty();
    }

    // ------------------------------------------------------------------ Lo que pasa con un encargo a Claude

    @Test
    void sendingAnOrderToClaudeLeavesItWaitingWithTheModelAndReason() {
        putAi("t1", TaskStatus.QUEUED);
        service.delegateToAi("t1", "OPUS", "Enviado a Claude");
        assertThat(stored("t1").getStatus()).isEqualTo(TaskStatus.WAITING);
        assertThat(stored("t1").getAgent()).isEqualTo(Agent.ai(AiModel.OPUS));
        assertThat(stored("t1").getReason()).isEqualTo("Enviado a Claude");
        assertThat(tasks.saves).containsExactly("t1");
    }

    @Test
    void sendingAnOrderToClaudeFailsForAnUnknownModelTaskOrState() {
        putAi("t1", TaskStatus.QUEUED);
        putAi("running", TaskStatus.RUNNING);
        assertThatThrownBy(() -> service.delegateToAi("t1", "NOPE", "x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.delegateToAi("running", "OPUS", "x")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service.delegateToAi("nada", "OPUS", "x")).isInstanceOf(NotFoundException.class);
        assertThat(tasks.saves).isEmpty();
    }

    @Test
    void keepingAnOrderQueuedOnlySavesWhenTheReasonChanges() {
        putAi("t1", TaskStatus.QUEUED);
        putAi("running", TaskStatus.RUNNING);

        service.keepQueued("t1", "Límite diario");
        service.keepQueued("t1", "Límite diario");
        service.keepQueued("running", "Límite diario");
        service.keepQueued("nada", "Límite diario");

        assertThat(stored("t1").getReason()).isEqualTo("Límite diario");
        assertThat(tasks.saves).containsExactly("t1");
        assertThat(events).containsExactly(new FactoryChanged("task", "t1"));
    }

    @Test
    void aQueuedOrderWithoutItsFolderIsBlockedWithoutSpendingAnAttempt() {
        putAi("t1", TaskStatus.QUEUED);
        putAi("running", TaskStatus.RUNNING);

        service.blockQueued("t1", "Falta Drive", "G:/Mi unidad");
        service.blockQueued("running", "Falta Drive", "G:/Mi unidad");
        service.blockQueued("nada", "Falta Drive", "G:/Mi unidad");

        assertThat(stored("t1").getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(stored("t1").getWaitingFor()).isEqualTo("G:/Mi unidad");
        assertThat(stored("t1").getReason()).isEqualTo("Falta Drive");
        assertThat(stored("t1").getAttempts()).isEqualTo(1);
        assertThat(stored("running").getStatus()).isEqualTo(TaskStatus.RUNNING);
        assertThat(tasks.saves).containsExactly("t1");
    }

    @Test
    void claudesResultCompletesTheOrderAndReleasesWhatWaitedForIt() {
        putAi("t1", TaskStatus.WAITING);
        put("next", TaskStatus.BLOCKED, b -> b.dependsOn(Set.of("t1")));

        service.aiCompleted("t1", "Listo");

        assertThat(stored("t1").getStatus()).isEqualTo(TaskStatus.COMPLETED);
        assertThat(stored("t1").getResult()).isEqualTo("Listo");
        assertThat(stored("next").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(tasks.saves).containsExactly("t1", "next");
    }

    @Test
    void aResultForAnOrderNotWaitingOrUnknownIsRefused() {
        putAi("queued", TaskStatus.QUEUED);
        assertThatThrownBy(() -> service.aiCompleted("queued", "x")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service.aiFailed("queued", "x")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service.aiNeedsHuman("queued", "x", List.of())).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service.aiCompleted("nada", "x")).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.aiFailed("nada", "x")).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.aiNeedsHuman("nada", "x", List.of())).isInstanceOf(NotFoundException.class);
        assertThat(tasks.saves).isEmpty();
    }

    @Test
    void claudesErrorFailsTheOrderWithoutReleasingAnything() {
        putAi("t1", TaskStatus.WAITING);
        put("next", TaskStatus.BLOCKED, b -> b.dependsOn(Set.of("t1")));

        service.aiFailed("t1", "No cumple el contrato");

        assertThat(stored("t1").getStatus()).isEqualTo(TaskStatus.FAILED);
        assertThat(stored("t1").getError()).isEqualTo("No cumple el contrato");
        assertThat(stored("next").getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(tasks.saves).containsExactly("t1");
    }

    @Test
    void whenClaudeAsksForHelpTheOrderWaitsForRaulWithTheOptions() {
        putAi("t1", TaskStatus.WAITING);
        service.aiNeedsHuman("t1", "¿Cuál de las dos?", List.of("Una", " ", "Otra"));
        assertThat(stored("t1").isHuman()).isTrue();
        assertThat(stored("t1").getReason()).isEqualTo("¿Cuál de las dos?");
        assertThat(stored("t1").getQuestionOptions()).containsExactly("Una", "Otra");
        assertThat(tasks.saves).containsExactly("t1");
    }

    @Test
    void raulsAnswerGoesBackToClaudeAsAnUrgentQueuedOrder() {
        putAi("t1", TaskStatus.WAITING, b -> b.human(true).reason("¿Cuál?"));

        Task result = service.answer("t1", "  La primera  ");

        assertThat(result.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(stored("t1").isManual()).isTrue();
        assertThat(stored("t1").getHumanAnswers()).containsExactly(new HumanAnswer("¿Cuál?", "La primera", NOW));
        assertThat(tasks.saves).containsExactly("t1");
    }

    @Test
    void anAnswerThatIsEmptyOrForAnOrderNotAskingIsRefused() {
        putAi("t1", TaskStatus.WAITING, b -> b.human(true));
        putAi("queued", TaskStatus.QUEUED);
        assertThatThrownBy(() -> service.answer("t1", "  ")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service.answer("queued", "Hola")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service.answer("nada", "Hola")).isInstanceOf(NotFoundException.class);
        assertThat(tasks.saves).isEmpty();
    }

    // ------------------------------------------------------------------ Motor de tareas

    @Test
    void claimingTakesQueuedTasksOfThoseTypesAndStartsThem() {
        station("gen", false);
        station("parada", true);
        put("a", TaskStatus.QUEUED, b -> b.type("TIPO_A").inputs(List.of("x", "y")));
        put("b", TaskStatus.QUEUED, b -> b.type("TIPO_B"));
        put("c", TaskStatus.QUEUED, b -> b.type("TIPO_A").promotionId(null));
        put("stopped", TaskStatus.QUEUED, b -> b.type("TIPO_A").stationId("parada"));
        put("running", TaskStatus.RUNNING, b -> b.type("TIPO_A"));

        List<Claimed> claimed = service.claim(Set.of("TIPO_A"), 5);

        assertThat(claimed).containsExactly(new Claimed("a", "TIPO_A", "promo", List.of("x", "y")),
                new Claimed("c", "TIPO_A", null, List.of()));
        assertThat(tasks.claimedTypes).containsExactly("TIPO_A");
        assertThat(tasks.claimedLimit).isEqualTo(5);
        assertThat(stored("a").getStatus()).isEqualTo(TaskStatus.RUNNING);
        assertThat(stored("c").getStatus()).isEqualTo(TaskStatus.RUNNING);
        assertThat(stored("b").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(stored("stopped").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(tasks.saves).containsExactly("a", "c");
        assertThat(events).containsExactly(new FactoryChanged("task", "a"), new FactoryChanged("task", "c"));
    }

    @Test
    void claimingRespectsTheLimitAndWithNothingQueuedDoesNothing() {
        station("gen", false);
        put("a", TaskStatus.QUEUED, b -> b.type("T"));
        put("b", TaskStatus.QUEUED, b -> b.type("T"));
        assertThat(service.claim(Set.of("T"), 1)).extracting(Claimed::id).containsExactly("a");
        assertThat(service.claim(Set.of("OTRO"), 3)).isEmpty();
        assertThat(tasks.saves).containsExactly("a");
    }

    @Test
    void aFinishedRunCompletesTheTaskAndReleasesWhatWaitedForIt() {
        put("t1", TaskStatus.RUNNING);
        put("queued", TaskStatus.QUEUED);
        put("next", TaskStatus.BLOCKED, b -> b.dependsOn(Set.of("t1")));

        service.finishRun("queued", "no");
        service.finishRun("nada", "no");
        assertThat(tasks.saves).isEmpty();

        service.finishRun("t1", "Hecho");

        assertThat(stored("t1").getStatus()).isEqualTo(TaskStatus.COMPLETED);
        assertThat(stored("t1").getResult()).isEqualTo("Hecho");
        assertThat(stored("next").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(stored("queued").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(tasks.saves).containsExactly("t1", "next");
    }

    @Test
    void aFailedRunOnlyAppliesToARunningTask() {
        put("t1", TaskStatus.RUNNING);
        put("queued", TaskStatus.QUEUED);
        put("next", TaskStatus.BLOCKED, b -> b.dependsOn(Set.of("t1")));

        service.failRun("queued", "no");
        service.failRun("nada", "no");
        service.failRun("t1", "Se rompió");

        assertThat(stored("t1").getStatus()).isEqualTo(TaskStatus.FAILED);
        assertThat(stored("t1").getError()).isEqualTo("Se rompió");
        assertThat(stored("queued").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(stored("next").getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(tasks.saves).containsExactly("t1");
    }

    @Test
    void aMissingFolderBlocksARunningTaskAndNothingElse() {
        put("t1", TaskStatus.RUNNING);
        put("queued", TaskStatus.QUEUED);

        service.blockRun("queued", "Falta", "G:/x");
        service.blockRun("nada", "Falta", "G:/x");
        service.blockRun("t1", "Falta Drive", "G:/Mi unidad");

        assertThat(stored("t1").getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(stored("t1").getWaitingFor()).isEqualTo("G:/Mi unidad");
        assertThat(stored("t1").getReason()).isEqualTo("Falta Drive");
        assertThat(stored("queued").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(tasks.saves).containsExactly("t1");
    }

    @Test
    void blockedTasksComeBackWhenTheirFolderIsThere() {
        put("here", TaskStatus.BLOCKED, b -> b.waitingFor("G:/aqui"));
        put("gone", TaskStatus.BLOCKED, b -> b.waitingFor("G:/ausente"));
        put("dependencies", TaskStatus.BLOCKED, b -> b.dependsOn(Set.of("x")));
        put("queued", TaskStatus.QUEUED);
        List<String> asked = new ArrayList<>();

        int back = service.requeueWhenAvailable(path -> {
            asked.add(path);
            return path.equals("G:/aqui");
        });

        assertThat(back).isEqualTo(1);
        assertThat(asked).containsExactlyInAnyOrder("G:/aqui", "G:/ausente");
        assertThat(stored("here").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(stored("here").getWaitingFor()).isNull();
        assertThat(stored("gone").getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(stored("dependencies").getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(tasks.saves).containsExactly("here");
        assertThat(service.requeueWhenAvailable(path -> false)).isZero();
    }

    @Test
    void theRunLogGetsTheMessageWithTheTimeAndAnUnknownTaskIsIgnored() {
        put("t1", TaskStatus.RUNNING);
        service.logRun("t1", "Paso 1 hecho");
        service.logRun("nada", "x");
        assertThat(messages(stored("t1"))).containsExactly("Paso 1 hecho");
        assertThat(stored("t1").getHistory().getFirst().at()).isEqualTo(NOW);
        assertThat(tasks.saves).containsExactly("t1");
        assertThat(events).containsExactly(new FactoryChanged("task", "t1"));
    }

    @Test
    void reportedProgressIsSavedAndLimitedToWhatARunningTaskCanShow() {
        put("t1", TaskStatus.RUNNING);
        put("queued", TaskStatus.QUEUED);

        service.reportProgress("t1", 42.5);
        assertThat(stored("t1").getProgress()).isEqualTo(42.5);
        service.reportProgress("t1", 250);
        assertThat(stored("t1").getProgress()).isEqualTo(99);
        service.reportProgress("queued", 50);
        service.reportProgress("nada", 50);

        assertThat(stored("queued").getProgress()).isZero();
        assertThat(tasks.saves).containsExactly("t1", "t1", "queued");
    }

    @Test
    void afterARestartOnlyTheRunningTasksNobodyIsRunningGoBackToTheQueue() {
        put("lost", TaskStatus.RUNNING);
        put("alive", TaskStatus.RUNNING);
        put("queued", TaskStatus.QUEUED);

        int n = service.recoverAfterRestart(Set.of("alive"));

        assertThat(n).isEqualTo(1);
        assertThat(stored("lost").getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(stored("lost").getAttempts()).isEqualTo(1);
        assertThat(stored("alive").getStatus()).isEqualTo(TaskStatus.RUNNING);
        assertThat(tasks.saves).containsExactly("lost");
        assertThat(service.recoverAfterRestart(Set.of())).isEqualTo(1);
        assertThat(stored("alive").getStatus()).isEqualTo(TaskStatus.QUEUED);
    }
}
