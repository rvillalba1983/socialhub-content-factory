package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.production.ProductionAiTasks;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Reintento automático de los encargos a Claude fallidos: pasada media hora, y solo los que reintenta SocialHub. */
class AiAutoRetryUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    private final ProductionAiTasks production = mock(ProductionAiTasks.class);
    private final AiAutoRetry retry = new AiAutoRetry(production, Clock.fixed(NOW, ZoneOffset.UTC));

    private static ProductionAiTasks.RetryableAi failed(String id, AiRequestType type, Instant at) {
        return new ProductionAiTasks.RetryableAi(id, type.taskType(), at);
    }

    @Test
    void theWaitIsHalfAnHour() {
        assertThat(AiAutoRetry.WAIT).hasMinutes(30);
    }

    @Test
    void onlyManualTypesAreRetriedBySocialHub() {
        assertThat(AiAutoRetry.retriedBySocialHub(AiRequestType.CAPTIONS)).isTrue();
        assertThat(AiAutoRetry.retriedBySocialHub(AiRequestType.PUBLER_SCHEDULE)).isFalse();
        assertThat(AiAutoRetry.retriedBySocialHub(AiRequestType.PUBLER_CANCEL)).isFalse();
    }

    @Test
    void aTaskThatFailedHalfAnHourAgoIsRetriedAndOneThatFailedLessIsNot() {
        when(production.retryableAiTasks()).thenReturn(List.of(
                failed("justo", AiRequestType.CAPTIONS, NOW.minus(AiAutoRetry.WAIT)),
                failed("antes", AiRequestType.CAPTIONS, NOW.minus(AiAutoRetry.WAIT).plusMillis(1)),
                failed("viejo", AiRequestType.CAPTIONS, NOW.minusSeconds(7200))));
        assertThat(retry.retryDue()).isEqualTo(2);
        verify(production).autoRetry("justo");
        verify(production).autoRetry("viejo");
        verify(production, never()).autoRetry("antes");
    }

    @Test
    void tasksOfUnknownOrNonRetriedTypesAreSkipped() {
        when(production.retryableAiTasks()).thenReturn(List.of(
                new ProductionAiTasks.RetryableAi("raro", "AI_NO_EXISTE", NOW.minusSeconds(7200)),
                failed("publer", AiRequestType.PUBLER_SCHEDULE, NOW.minusSeconds(7200)),
                failed("cancelar", AiRequestType.PUBLER_CANCEL, NOW.minusSeconds(7200))));
        assertThat(retry.retryDue()).isZero();
        verify(production, never()).autoRetry(anyString());
    }

    @Test
    void aFailedRetryIsNotCountedAndDoesNotStopTheNext() {
        when(production.retryableAiTasks()).thenReturn(List.of(
                failed("mala", AiRequestType.CAPTIONS, NOW.minusSeconds(7200)),
                failed("buena", AiRequestType.CAPTIONS, NOW.minusSeconds(7200))));
        doThrow(new IllegalStateException("no")).when(production).autoRetry("mala");
        assertThat(retry.retryDue()).isEqualTo(1);
        verify(production).autoRetry("buena");
    }
}
