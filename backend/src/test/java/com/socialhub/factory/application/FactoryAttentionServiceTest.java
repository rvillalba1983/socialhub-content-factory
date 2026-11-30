package com.socialhub.factory.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.armory.ArmoryQueries;
import com.socialhub.production.ProductionAlert;
import java.util.List;
import org.junit.jupiter.api.Test;

class FactoryAttentionServiceTest {

    static final String GAP = "Sin latido de hoy en 1 carpeta: G:\\x\\generados (sin latido)";

    static ProductionAlert task(ProductionAlert.Kind kind) {
        return new ProductionAlert(kind, ProductionAlert.Target.TASK, "t1", "estacion", "Encargo", "Error de Claude");
    }

    static List<ArmoryQueries.BlockedService> latidos(String note) {
        return List.of(new ArmoryQueries.BlockedService(FactoryAttentionService.LATIDOS_ID, "Latidos de las carpetas", note));
    }

    @Test
    void aFailedTaskNamesTheFoldersWithoutTodaysLatido() {
        var alerts = FactoryAttentionService.alerts(List.of(task(ProductionAlert.Kind.FAILED)), latidos(GAP),
                List.of(), List.of(), List.of(), List.of());

        assertThat(alerts).hasSize(2);
        assertThat(alerts.get(0).detail()).isEqualTo("Error de Claude · " + GAP);
    }

    @Test
    void aBlockedTaskAlsoNamesTheFolders() {
        var alerts = FactoryAttentionService.alerts(List.of(task(ProductionAlert.Kind.BLOCKED)), latidos(GAP),
                List.of(), List.of(), List.of(), List.of());

        assertThat(alerts.get(0).detail()).isEqualTo("Error de Claude · " + GAP);
    }

    @Test
    void withoutGapsTheDetailIsTheTasksOwn() {
        var alerts = FactoryAttentionService.alerts(List.of(task(ProductionAlert.Kind.FAILED)), List.of(),
                List.of(), List.of(), List.of(), List.of());

        assertThat(alerts.get(0).detail()).isEqualTo("Error de Claude");
    }

    @Test
    void stationAlertsDoNotGetTheNote() {
        var station = new ProductionAlert(ProductionAlert.Kind.FAILED, ProductionAlert.Target.STATION, "s1", "estacion",
                "Estación", "Error de la estación");

        var alerts = FactoryAttentionService.alerts(List.of(station), latidos(GAP),
                List.of(), List.of(), List.of(), List.of());

        assertThat(alerts.get(0).detail()).isEqualTo("Error de la estación");
    }

    @Test
    void folderGapsIsTheLatidosNoteOrNull() {
        assertThat(FactoryAttentionService.folderGaps(List.of())).isNull();
        assertThat(FactoryAttentionService.folderGaps(latidos(GAP))).isEqualTo(GAP);
    }
}
