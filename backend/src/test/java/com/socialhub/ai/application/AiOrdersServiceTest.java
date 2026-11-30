package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiSettings;
import com.socialhub.ai.domain.AiRequest;
import com.socialhub.ai.domain.AiRequestRepository;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.production.AiTask;
import com.socialhub.production.ProductionAiTasks;
import com.socialhub.promotion.PromotionQueries;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class AiOrdersServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");

    private final ProductionAiTasks production = mock(ProductionAiTasks.class);
    private final AiRequestRepository requests = mock(AiRequestRepository.class);
    private final AiOrdersService orders = new AiOrdersService(production, mock(PromotionQueries.class),
            mock(AiSettings.class), mock(AiHandlers.class), requests, Clock.systemUTC());

    @Test
    void aCancelInPublerIsNeverOrderedByHand() {
        assertThatThrownBy(() -> orders.submit("promo", AiRequestType.PUBLER_CANCEL, "Cancelar", "Borrar", List.of("p1")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("al cancelar una publicación");
        verify(production, never()).submitAi(any(), any());
    }

    @Test
    void anAutomaticOrderIsNeverOrderedByHandEither() {
        assertThatThrownBy(() -> orders.submit("promo", AiRequestType.PUBLER_SCHEDULE, "Programar", "Programar", List.of("p1")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("al publicar");
        verify(production, never()).submitAi(any(), any());
    }

    @Test
    void aCancelIsInProgressOnlyWhenClaudeAlreadyHasIt() {
        var cancel = new AiTask("cancel-1", AiRequestType.PUBLER_CANCEL.taskType(), "promo", "Cancelar", "Borrar", List.of("p1"), 1,
                "SONNET", NOW, false, List.of());
        when(production.coveringAiTasks(AiRequestType.PUBLER_CANCEL.taskType(), "promo"))
                .thenReturn(List.of(new ProductionAiTasks.Covering(cancel, ProductionAiTasks.Cover.OPEN, NOW, null)));

        // Sin salir todavía a Drive no hay nada en curso
        when(requests.ofTask("cancel-1")).thenReturn(List.of());
        assertThat(orders.inProgress("promo", AiRequestType.PUBLER_CANCEL, "p1")).isFalse();

        // Ya salió: Claude lo tiene, y eso es lo que impide programar la nueva entrada
        var sent = new AiRequest(null, "cancel-1", "el-delito", "promo", AiRequestType.PUBLER_CANCEL, null, 1,
                AiRequest.Status.SENT, "ruta", null, NOW, null, null, null, null, null, false);
        when(requests.ofTask("cancel-1")).thenReturn(List.of(sent));
        assertThat(orders.inProgress("promo", AiRequestType.PUBLER_CANCEL, "p1")).isTrue();
        assertThat(orders.inProgress("promo", AiRequestType.PUBLER_CANCEL, "otra")).isFalse();
    }
}
