package com.socialhub.factory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiHeldOrders;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.armory.ArmoryQueries;
import com.socialhub.factory.domain.Attention;
import com.socialhub.factory.domain.FactoryAlert;
import com.socialhub.factory.domain.Recommendation;
import com.socialhub.platform.AppMode;
import com.socialhub.platform.AppModeHolder;
import com.socialhub.production.ProductionAlert;
import com.socialhub.publishing.PublerAccounts;
import com.socialhub.publishing.PublishingQueries;
import java.util.List;
import org.junit.jupiter.api.Test;

/** «Necesita atención»: de dónde sale cada aviso, en qué orden, y qué se calcula según el modo. */
class FactoryAttentionUnitTest {

    private static Recommendation rec(Recommendation.Kind kind, String detail) {
        return new Recommendation("r", kind, "Título " + kind, detail, null, null, null, null);
    }

    private static List<FactoryAlert> alerts(List<ProductionAlert> production, List<ArmoryQueries.BlockedService> blocked,
                                             List<PublishingQueries.PublishAlert> publishing, List<AiHeldOrders.Held> held,
                                             List<Recommendation> recs, List<PublerAccounts.Full> publer) {
        return FactoryAttentionService.alerts(production, blocked, publishing, held, recs, publer);
    }

    @Test
    void productionAlertsKeepTheirKindTargetAndDetailAndStationAlertsGetNoFolderNote() {
        var gap = List.of(new ArmoryQueries.BlockedService("latidos", "Latidos", "Sin latido"));
        var station = new ProductionAlert(ProductionAlert.Kind.FAILED, ProductionAlert.Target.STATION, "est", "est", "Estación", "Detalle");
        var failedTask = new ProductionAlert(ProductionAlert.Kind.FAILED, ProductionAlert.Target.TASK, "t1", "gen", "Tarea", "Error");
        var out = alerts(List.of(station, failedTask), gap, List.of(), List.of(), List.of(), List.of());
        assertThat(out.get(0)).isEqualTo(new FactoryAlert(FactoryAlert.Kind.FAILED, FactoryAlert.TargetType.STATION, "est", "est", "Estación", "Detalle"));
        assertThat(out.get(1)).isEqualTo(new FactoryAlert(FactoryAlert.Kind.FAILED, FactoryAlert.TargetType.TASK, "t1", "gen", "Tarea", "Error · Sin latido"));
        assertThat(out).hasSize(3);
    }

    @Test
    void theFolderNoteComesFromTheLatidosEntryOnly() {
        var other = new ArmoryQueries.BlockedService("drive", "Drive", "No disponible");
        var latidos = new ArmoryQueries.BlockedService("latidos", "Latidos", "Sin latido");
        assertThat(FactoryAttentionService.folderGaps(List.of(other))).isNull();
        assertThat(FactoryAttentionService.folderGaps(List.of(other, latidos))).isEqualTo("Sin latido");
        assertThat(FactoryAttentionService.folderGaps(List.of())).isNull();
    }

    @Test
    void heldOrdersBecomeBlockedTaskAlertsExceptPromotionProposals() {
        var normal = new AiHeldOrders.Held("t1", "gen", "Kit de marca", "Falta carpeta", null, AiRequestType.BRAND_KIT);
        var proposalsNoPromotion = new AiHeldOrders.Held("t2", "gen", "Propuestas", "Falta carpeta", null, AiRequestType.WEEKLY_PROPOSALS);
        var proposals = new AiHeldOrders.Held("t3", "gen", "Propuestas de p", "Falta carpeta", "p", AiRequestType.WEEKLY_PROPOSALS);
        var promotionNotProposals = new AiHeldOrders.Held("t4", "gen", "Kit", "Falta", "p", AiRequestType.BRAND_KIT);
        var out = alerts(List.of(), List.of(), List.of(), List.of(normal, proposalsNoPromotion, proposals, promotionNotProposals), List.of(), List.of());
        assertThat(out).containsExactly(
                new FactoryAlert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.TASK, "t1", "gen", "En cola: Kit de marca", "Falta carpeta"),
                new FactoryAlert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.TASK, "t2", "gen", "En cola: Propuestas", "Falta carpeta"),
                new FactoryAlert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.TASK, "t4", "gen", "En cola: Kit", "Falta"));
    }

    @Test
    void onlyTheSilentPcTaskAndTheMissingRouteBecomeAlerts() {
        var silent = rec(Recommendation.Kind.PC_TASK_SILENT, "No ha dado señales");
        var noRoute = rec(Recommendation.Kind.NO_PUBLISHING_ROUTE, null);
        var other = rec(Recommendation.Kind.PROPOSALS_PENDING, "x");
        var out = alerts(List.of(), List.of(), List.of(), List.of(), List.of(other, silent, noRoute), List.of());
        assertThat(out).containsExactly(
                new FactoryAlert(FactoryAlert.Kind.FAILED, FactoryAlert.TargetType.ARMORY, ServicesWatch.PC_ID, "prog",
                        "Título PC_TASK_SILENT", "No ha dado señales"),
                new FactoryAlert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.ARMORY, ServicesWatch.PUBLORA_ID, "prog",
                        "Título NO_PUBLISHING_ROUTE", ""));
    }

    @Test
    void aFullPublerAccountWithMovablePublicationsOffersTheMoveButton() {
        var full = new PublerAccounts.Full("cuenta", "instagram", "Instagram", 3, 2, List.of("tiktok"));
        var out = alerts(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(full));
        assertThat(out).containsExactly(new FactoryAlert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.STATION, "pub", "pub",
                "La cuenta «cuenta» de Publer está llena: 3 publicaciones en espera",
                "2 pueden pasar ya a Publora; Publora no está configurada para tiktok",
                new FactoryAlert.Action("Pasar a Publora", "cuenta", "instagram")));
    }

    @Test
    void thePublerTextsUseTheSingularAndOmitWhatDoesNotApply() {
        var one = new PublerAccounts.Full("c", "x", "X", 1, 1, List.of());
        var out = alerts(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(one));
        assertThat(out.getFirst().title()).isEqualTo("La cuenta «c» de Publer está llena: 1 publicación en espera");
        assertThat(out.getFirst().detail()).isEqualTo("1 puede pasar ya a Publora");
        assertThat(out.getFirst().action()).isNotNull();
        var none = new PublerAccounts.Full("c", "x", "X", 2, 0, List.of("a", "b"));
        var blocked = alerts(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(none)).getFirst();
        assertThat(blocked.detail()).isEqualTo("Publora no está configurada para a, b");
        assertThat(blocked.action()).isNull();
    }

    @Test
    void publicationAlertsAreFailedOrBlockedAndBlockedServicesCloseTheList() {
        var failed = new PublishingQueries.PublishAlert("pub1", true, "Falló", "Detalle 1");
        var manual = new PublishingQueries.PublishAlert("pub2", false, "A mano", "Detalle 2");
        var blocked = new ArmoryQueries.BlockedService("drive", "Google Drive", "No disponible");
        var out = alerts(List.of(), List.of(blocked), List.of(failed, manual), List.of(), List.of(), List.of());
        assertThat(out).containsExactly(
                new FactoryAlert(FactoryAlert.Kind.FAILED, FactoryAlert.TargetType.PUBLICATION, "pub1", "pub", "Falló", "Detalle 1"),
                new FactoryAlert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.PUBLICATION, "pub2", "pub", "A mano", "Detalle 2"),
                new FactoryAlert(FactoryAlert.Kind.BLOCKED, FactoryAlert.TargetType.ARMORY, "drive", "gen", "Google Drive", "No disponible"));
    }

    // ------------------------------------------------------------- según el modo

    private final PublishingQueries publishing = mock(PublishingQueries.class);
    private final ArmoryQueries armory = mock(ArmoryQueries.class);
    private final AiHeldOrders held = mock(AiHeldOrders.class);
    private final PublerAccounts publer = mock(PublerAccounts.class);
    private final FactoryRecommendations recommendations = mock(FactoryRecommendations.class);
    private final AppModeHolder mode = mock(AppModeHolder.class);
    private final FactoryAttentionService service = new FactoryAttentionService(publishing, armory, held, publer, recommendations, mode);

    private void world() {
        when(armory.blockedServices()).thenReturn(List.of());
        when(publishing.publishAlerts()).thenReturn(List.of(new PublishingQueries.PublishAlert("p", false, "Pub", "d")));
        when(held.current()).thenReturn(List.of(new AiHeldOrders.Held("t", "gen", "Encargo", "Motivo", null, null)));
        when(publer.full()).thenReturn(List.of(new PublerAccounts.Full("c", "x", "X", 1, 0, List.of("y"))));
        when(recommendations.compute()).thenReturn(List.of(rec(Recommendation.Kind.PROPOSALS_PENDING, "x")));
    }

    @Test
    void inRealModeEverythingIsComputed() {
        world();
        when(mode.selected()).thenReturn(AppMode.REAL);
        Attention attention = service.attention(List.of());
        assertThat(attention.recommendations()).hasSize(1);
        assertThat(attention.alerts()).extracting(FactoryAlert::targetId).containsExactly("t", "pub", "p");
    }

    @Test
    void inDemoModeRecommendationsHeldOrdersAndPublerAreNotConsulted() {
        world();
        when(mode.selected()).thenReturn(AppMode.DEMO);
        Attention attention = service.attention(List.of());
        assertThat(attention.recommendations()).isEmpty();
        assertThat(attention.alerts()).extracting(FactoryAlert::targetId).containsExactly("p");
        verify(recommendations, never()).compute();
        verify(held, never()).current();
        verify(publer, never()).full();
    }
}
