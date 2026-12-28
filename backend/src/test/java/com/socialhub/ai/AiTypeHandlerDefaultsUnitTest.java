package com.socialhub.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Lo que hace un manejador que no sobrescribe nada: no añade, no cambia y no avisa. */
class AiTypeHandlerDefaultsUnitTest {

    private final AiTypeHandler handler = new AiTypeHandler() {
        @Override public AiRequestType type() { return AiRequestType.RESEARCH; }
        @Override public String apply(AiJob job, JsonNode outputs, JsonNode result) { return "ok"; }
    };
    private final AiJob job = new AiJob("t1", AiRequestType.RESEARCH, "promo", "b1", "T", "G", List.of(),
            Instant.parse("2026-12-01T00:00:00Z"), null, false);

    @Test
    void theInputsAreKeptAsTheyAre() {
        List<String> inputs = List.of("a", "b");
        assertThat(handler.completeInputs(inputs)).isSameAs(inputs);
        assertThat(handler.completeInputs("promo", inputs)).isSameAs(inputs);
        assertThat(handler.inputs(job)).isEmpty();
    }

    @Test
    void thereIsAlwaysTimeToOrderAndNothingIsOrderedInBatches() {
        assertThat(handler.readyForAutoOrder("promo", LocalDate.of(2026, 12, 7))).isTrue();
        assertThat(handler.autoOrderBatch("promo", Instant.EPOCH)).isEmpty();
    }

    @Test
    void noDeadlineNoDueDateNotObsoleteAndNoLateWarning() {
        assertThat(handler.deadline(job)).isNull();
        assertThat(handler.contentDueAt(job)).isNull();
        assertThat(handler.obsolete(job)).isFalse();
        assertThat(handler.late(job, null, null)).isNull();
    }

    @Test
    void validatingAndReactingToFailureOrCancellationDoNothing() {
        assertThatCode(() -> {
            handler.validateOrder("promo", List.of("a"));
            handler.onFailed(job, "motivo");
            handler.onCancelled(job, "motivo");
        }).doesNotThrowAnyException();
    }
}
