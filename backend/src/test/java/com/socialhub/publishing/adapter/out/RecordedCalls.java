package com.socialhub.publishing.adapter.out;

import static org.mockito.Mockito.mock;

import com.socialhub.platform.observability.ExternalCallContext;
import com.socialhub.platform.observability.ExternalCalls;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.beans.factory.ObjectProvider;

/** Lo que un gateway deja en «Operaciones externas»: sistema, operación y detalle de cada llamada. */
public final class RecordedCalls {

    private final List<String> calls = new CopyOnWriteArrayList<>();

    @SuppressWarnings("unchecked")
    public ExternalCalls external() {
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ObservationHandler<ExternalCallContext>() {
            @Override
            public void onStop(ExternalCallContext call) {
                calls.add(call.getSystem() + " | " + call.getOperation() + " | " + call.getDetail()
                        + (call.getError() == null ? "" : " | error"));
            }

            @Override
            public boolean supportsContext(Observation.Context context) { return context instanceof ExternalCallContext; }
        });
        return new ExternalCalls(registry, (ObjectProvider<Tracer>) mock(ObjectProvider.class), Clock.systemUTC());
    }

    public List<String> calls() { return calls; }
}
