package com.socialhub.operations.adapter.in.observation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.operations.RecordExternalOperations;
import com.socialhub.operations.domain.ExternalOperation;
import com.socialhub.platform.observability.ExternalCallContext;
import io.micrometer.observation.Observation;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Cada operación externa observada llega al registro con su resultado, duración y error recortado. */
class ExternalCallObserverUnitTest {

    private static final Instant START = Instant.parse("2026-12-01T10:00:00Z");
    private final List<ExternalOperation> recorded = new ArrayList<>();
    private final RecordExternalOperations operations = new RecordExternalOperations() {
        @Override public void record(ExternalOperation operation) { recorded.add(operation); }
        @Override public void flush() { }
        @Override public void purge() { }
    };
    private final Clock clock = Clock.fixed(START.plusMillis(1234), ZoneOffset.UTC);
    private final ExternalCallObserver observer = new ExternalCallObserver(operations, clock);

    private ExternalCallContext context(Throwable error) {
        ExternalCallContext context = mock(ExternalCallContext.class);
        when(context.getSystem()).thenReturn("github");
        when(context.getOperation()).thenReturn("releases");
        when(context.getStartedAt()).thenReturn(START);
        when(context.getTraceId()).thenReturn("trace-1");
        when(context.getDetail()).thenReturn("detalle");
        when(context.getError()).thenReturn(error);
        return context;
    }

    @Test
    void onlySupportsItsOwnContext() {
        assertThat(observer.supportsContext(mock(ExternalCallContext.class))).isTrue();
        assertThat(observer.supportsContext(new Observation.Context())).isFalse();
    }

    @Test
    void aSuccessIsRecordedWithoutErrorData() {
        observer.onStop(context(null));
        assertThat(recorded).containsExactly(ExternalOperation.unsaved("github", "releases", ExternalOperation.Outcome.SUCCESS,
                START, 1234, "trace-1", null, null, "detalle"));
    }

    @Test
    void aFailureKeepsTheErrorTypeAndMessage() {
        observer.onStop(context(new IllegalStateException("sin red")));
        assertThat(recorded).containsExactly(ExternalOperation.unsaved("github", "releases", ExternalOperation.Outcome.FAILURE,
                START, 1234, "trace-1", "java.lang.IllegalStateException", "sin red", "detalle"));
    }

    @Test
    void theErrorMessageIsCutAtTwoThousandCharactersExactly() {
        observer.onStop(context(new RuntimeException("x".repeat(2000))));
        observer.onStop(context(new RuntimeException("y".repeat(2001))));
        observer.onStop(context(new RuntimeException((String) null)));
        assertThat(recorded.get(0).errorMessage()).hasSize(2000);
        assertThat(recorded.get(1).errorMessage()).isEqualTo("y".repeat(2000));
        assertThat(recorded.get(2).errorMessage()).isEqualTo("null");
    }
}
