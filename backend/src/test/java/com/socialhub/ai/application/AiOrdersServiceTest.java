package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.socialhub.ai.AiSettings;
import com.socialhub.ai.domain.AiRequestRepository;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.production.ProductionAiTasks;
import com.socialhub.promotion.PromotionQueries;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;

class AiOrdersServiceTest {

    private final ProductionAiTasks production = mock(ProductionAiTasks.class);
    private final AiOrdersService orders = new AiOrdersService(production, mock(PromotionQueries.class),
            mock(AiSettings.class), mock(AiHandlers.class), mock(AiRequestRepository.class), Clock.systemUTC());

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
}
