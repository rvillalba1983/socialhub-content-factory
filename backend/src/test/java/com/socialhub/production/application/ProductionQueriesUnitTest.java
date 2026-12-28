package com.socialhub.production.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.platform.NotFoundException;
import com.socialhub.production.ProductionAlert;
import com.socialhub.production.domain.ProductionOverview;
import com.socialhub.production.domain.StationSummary;
import com.socialhub.production.domain.TaskCounts;
import com.socialhub.production.domain.StationRepository;
import com.socialhub.production.domain.StatusLevel;
import com.socialhub.production.domain.Station;
import com.socialhub.production.domain.Agent;
import com.socialhub.production.domain.AiModel;
import com.socialhub.production.domain.Task;
import com.socialhub.production.domain.TaskFilter;
import com.socialhub.production.domain.TaskRepository;
import com.socialhub.production.domain.TaskStatus;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Consultas de producción sin Spring: repositorios simulados. */
class ProductionQueriesUnitTest {

    private final TaskRepository tasks = mock(TaskRepository.class);
    private final StationRepository stations = mock(StationRepository.class);
    private final ProductionQueriesService queries = new ProductionQueriesService(tasks, stations);

    private static Station station(String id, StatusLevel status, String note) {
        return Station.builder().id(id).position(1).name("Estación " + id).status(status).note(note).build();
    }

    private static Task task(String id, String stationId, TaskStatus status, String error, String reason) {
        return Task.builder().id(id).stationId(stationId).promotionId("p").type("GENERIC").title("Tarea " + id)
                .status(status).agent(Agent.ai(AiModel.SONNET)).attempts(1).maxAttempts(2).error(error).reason(reason).build();
    }

    @Test
    void aTaskIsFoundByIdOrNotFound() {
        var t = task("t1", "gen", TaskStatus.QUEUED, null, null);
        when(tasks.findById("t1")).thenReturn(Optional.of(t));
        assertThat(queries.task("t1")).isSameAs(t);
        assertThatThrownBy(() -> queries.task("zz")).isInstanceOf(NotFoundException.class).hasMessage("No existe la tarea zz");
    }

    @Test
    void tasksAndStationsComeFromTheRepositories() {
        var filter = TaskFilter.all();
        var t = task("t1", "gen", TaskStatus.QUEUED, null, null);
        var s = station("gen", StatusLevel.OK, null);
        when(tasks.findAll(filter)).thenReturn(List.of(t));
        when(stations.findAll()).thenReturn(List.of(s));
        assertThat(queries.tasks(filter)).containsExactly(t);
        assertThat(queries.stations()).containsExactly(s);
    }

    @Test
    void aStationSummaryCountsOnlyItsOwnTasksAndAMissingStationIsNotFound() {
        var s = station("gen", StatusLevel.OK, null);
        when(stations.findById("gen")).thenReturn(Optional.of(s));
        when(tasks.findAll(new TaskFilter("gen", null, java.util.Set.of(), null)))
                .thenReturn(List.of(task("t1", "gen", TaskStatus.QUEUED, null, null)));
        var summary = queries.station("gen");
        assertThat(summary.station()).isSameAs(s);
        assertThat(summary.counts().waiting()).isEqualTo(1);
        assertThatThrownBy(() -> queries.station("zz")).isInstanceOf(NotFoundException.class).hasMessage("No existe la estación zz");
    }

    @Test
    void theOverviewGroupsTasksByStationAndGivesEmptyCountsToStationsWithoutTasks() {
        var gen = station("gen", StatusLevel.OK, null);
        var prog = station("prog", StatusLevel.OK, null);
        var t1 = task("t1", "gen", TaskStatus.QUEUED, null, null);
        var t2 = task("t2", "gen", TaskStatus.QUEUED, null, null);
        when(stations.findAll()).thenReturn(List.of(gen, prog));
        when(tasks.findAll(TaskFilter.all())).thenReturn(List.of(t1, t2));
        ProductionOverview overview = queries.overview();
        assertThat(overview.tasks()).containsExactly(t1, t2);
        assertThat(overview.stations()).hasSize(2);
        assertThat(overview.stations().get(0).counts().waiting()).isEqualTo(2);
        assertThat(overview.stations().get(1).counts().waiting()).isZero();
    }

    @Test
    void failedAndBlockedTasksBecomeAlertsWithTheirDetailOrADefault() {
        var failed = task("t1", "gen", TaskStatus.FAILED, "Se rompió", null);
        var failedNoDetail = task("t2", "gen", TaskStatus.FAILED, null, null);
        var blocked = task("t3", "prog", TaskStatus.BLOCKED, null, "Falta carpeta");
        var blockedNoDetail = task("t4", "prog", TaskStatus.BLOCKED, null, null);
        var fine = task("t5", "prog", TaskStatus.QUEUED, "x", "y");
        var overview = new ProductionOverview(List.of(), List.of(failed, failedNoDetail, blocked, blockedNoDetail, fine));
        assertThat(queries.alertsOf(overview)).containsExactly(
                new ProductionAlert(ProductionAlert.Kind.FAILED, ProductionAlert.Target.TASK, "t1", "gen", "Tarea t1", "Se rompió"),
                new ProductionAlert(ProductionAlert.Kind.FAILED, ProductionAlert.Target.TASK, "t2", "gen", "Tarea t2", "Error sin detalle"),
                new ProductionAlert(ProductionAlert.Kind.BLOCKED, ProductionAlert.Target.TASK, "t3", "prog", "Tarea t3", "Falta carpeta"),
                new ProductionAlert(ProductionAlert.Kind.BLOCKED, ProductionAlert.Target.TASK, "t4", "prog", "Tarea t4", "Bloqueada"));
    }

    @Test
    void failedAndBlockedStationsBecomeAlertsAndOtherStatesDoNot() {
        var failed = station("a", StatusLevel.FAILED, "Caída");
        var failedNoNote = station("b", StatusLevel.FAILED, null);
        var blocked = station("c", StatusLevel.BLOCKED, "PC apagado");
        var blockedNoNote = station("d", StatusLevel.BLOCKED, null);
        var ok = station("e", StatusLevel.OK, "nota");
        var waiting = station("f", StatusLevel.WAITING, "nota");
        var summaries = List.of(failed, failedNoNote, blocked, blockedNoNote, ok, waiting).stream()
                .map(s -> new StationSummary(s, TaskCounts.of(List.of()))).toList();
        assertThat(queries.alertsOf(new ProductionOverview(summaries, List.of()))).containsExactly(
                new ProductionAlert(ProductionAlert.Kind.FAILED, ProductionAlert.Target.STATION, "a", "a", "Estación a", "Caída"),
                new ProductionAlert(ProductionAlert.Kind.FAILED, ProductionAlert.Target.STATION, "b", "b", "Estación b", "Error"),
                new ProductionAlert(ProductionAlert.Kind.BLOCKED, ProductionAlert.Target.STATION, "c", "c", "Estación c", "PC apagado"),
                new ProductionAlert(ProductionAlert.Kind.BLOCKED, ProductionAlert.Target.STATION, "d", "d", "Estación d", "Bloqueada"));
    }
}
