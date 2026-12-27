package com.socialhub.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class ExternalCallsUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-27T10:00:00Z");

    private final List<Observation.Context> stopped = new ArrayList<>();
    private final ObservationRegistry registry = ObservationRegistry.create();

    ExternalCallsUnitTest() {
        registry.observationConfig().observationHandler(new ObservationHandler<Observation.Context>() {
            @Override public boolean supportsContext(Observation.Context context) { return context instanceof ExternalCallContext; }
            @Override public void onStop(Observation.Context context) { stopped.add(context); }
        });
    }

    private ExternalCalls calls(Tracer tracer) {
        return new ExternalCalls(registry, tracer, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Tracer tracerWith(String traceId) {
        Tracer tracer = mock(Tracer.class);
        Span span = mock(Span.class);
        TraceContext context = mock(TraceContext.class);
        when(context.traceId()).thenReturn(traceId);
        when(span.context()).thenReturn(context);
        when(tracer.currentSpan()).thenReturn(span);
        return tracer;
    }

    @Test
    void callReturnsTheValueAndObservesItWithTheSystemOperationDetailStartAndTrace() {
        String result = calls(tracerWith("abc123")).call("drive", "listar", "carpeta", () -> "hecho");
        assertThat(result).isEqualTo("hecho");
        assertThat(stopped).hasSize(1);
        var context = (ExternalCallContext) stopped.getFirst();
        assertThat(context.getSystem()).isEqualTo("drive");
        assertThat(context.getOperation()).isEqualTo("listar");
        assertThat(context.getDetail()).isEqualTo("carpeta");
        assertThat(context.getStartedAt()).isEqualTo(NOW);
        assertThat(context.getTraceId()).isEqualTo("abc123");
        assertThat(context.getContextualName()).isEqualTo("drive listar");
        assertThat(context.getLowCardinalityKeyValue("system").getValue()).isEqualTo("drive");
        assertThat(context.getLowCardinalityKeyValue("operation").getValue()).isEqualTo("listar");
        assertThat(ExternalCalls.NAME).isEqualTo("socialhub.external.call");
    }

    @Test
    void withoutATracerOrWithoutACurrentSpanThereIsNoTraceId() {
        calls(null).call("a", "b", null, () -> 1);
        Tracer none = mock(Tracer.class);
        calls(none).call("a", "b", null, () -> 1);
        assertThat(stopped).hasSize(2).allSatisfy(c -> assertThat(((ExternalCallContext) c).getTraceId()).isNull());
    }

    @Test
    void anExceptionFromTheActionPropagatesAndIsObservedAsAnError() {
        assertThatThrownBy(() -> calls(null).call("a", "b", null, () -> { throw new IllegalStateException("falla"); }))
                .isInstanceOf(IllegalStateException.class).hasMessage("falla");
        assertThat(stopped).hasSize(1);
        assertThat(stopped.getFirst().getError()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void runExecutesTheActionOnce() {
        AtomicBoolean ran = new AtomicBoolean();
        calls(null).run("a", "b", null, () -> {
            assertThat(ran.getAndSet(true)).isFalse();
        });
        assertThat(ran).isTrue();
        assertThat(stopped).hasSize(1);
    }

    @Test
    void theUnobservedVersionJustRunsTheAction() {
        assertThat(ExternalCalls.unobserved().call("a", "b", null, () -> 42)).isEqualTo(42);
    }
}
