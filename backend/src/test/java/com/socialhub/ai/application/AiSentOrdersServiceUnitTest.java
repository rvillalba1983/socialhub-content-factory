package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiSentOrders;
import com.socialhub.ai.domain.AiRequest;
import com.socialhub.ai.domain.AiRequestId;
import com.socialhub.ai.domain.AiRequestRepository;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.ai.domain.ClaudeModel;
import com.socialhub.production.AiTask;
import com.socialhub.production.ProductionAiTasks;
import com.socialhub.promotion.PromotionQueries;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Los encargos enviados que siguen esperando a Claude, del más antiguo al más nuevo. */
class AiSentOrdersServiceUnitTest {

    @TempDir Path folder;

    private final AiRequestRepository requests = mock(AiRequestRepository.class);
    private final ProductionAiTasks production = mock(ProductionAiTasks.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final AiSentOrdersService service = new AiSentOrdersService(requests, production, promotions);

    private static AiRequest sent(String task, String brand, String promo, AiRequestType type, String at, boolean urgent) {
        return AiRequest.sent(AiRequestId.random(), task, brand, promo, type, ClaudeModel.SONNET, 1, "p", Instant.parse(at), urgent);
    }

    @Test
    void listsTheOnesWhoseTaskStillWaitsOldestFirstWithTheirFlags() {
        AiRequest late = sent("t1", "b1", "p1", AiRequestType.CAPTIONS, "2026-12-02T10:00:00Z", false);
        AiRequest early = sent("t2", "b2", "p2", AiRequestType.PUBLER_SCHEDULE, "2026-12-01T10:00:00Z", true);
        AiRequest cancelled = sent("t3", "b1", "p3", AiRequestType.RESEARCH, "2026-12-01T09:00:00Z", false);
        when(requests.withStatus(AiRequest.Status.SENT)).thenReturn(List.of(late, early, cancelled));
        when(production.waitingAiTask("t1")).thenReturn(Optional.of(mock(AiTask.class)));
        when(production.waitingAiTask("t2")).thenReturn(Optional.of(mock(AiTask.class)));
        when(production.waitingAiTask("t3")).thenReturn(Optional.empty());
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.of(folder.toString()));
        when(promotions.brandOrdersFolder("b2")).thenReturn(Optional.of(folder.resolve("falta").toString()));

        assertThat(service.waiting()).containsExactly(
                new AiSentOrders.Sent("p2", AiRequestType.PUBLER_SCHEDULE, Instant.parse("2026-12-01T10:00:00Z"), true, false, true),
                new AiSentOrders.Sent("p1", AiRequestType.CAPTIONS, Instant.parse("2026-12-02T10:00:00Z"), false, true, false));
    }

    @Test
    void aBrandWithoutAnOrdersFolderIsNotAvailable() {
        when(requests.withStatus(AiRequest.Status.SENT)).thenReturn(List.of(sent("t1", "b1", "p1", AiRequestType.CAPTIONS, "2026-12-02T10:00:00Z", false)));
        when(production.waitingAiTask("t1")).thenReturn(Optional.of(mock(AiTask.class)));
        when(promotions.brandOrdersFolder("b1")).thenReturn(Optional.empty());
        assertThat(service.waiting()).singleElement().extracting(AiSentOrders.Sent::ordersAvailable).isEqualTo(false);
    }

    @Test
    void nothingSentMeansNothingWaiting() {
        when(requests.withStatus(AiRequest.Status.SENT)).thenReturn(List.of());
        assertThat(service.waiting()).isEmpty();
    }
}
