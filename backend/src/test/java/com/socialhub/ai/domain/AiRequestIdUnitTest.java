package com.socialhub.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AiRequestIdUnitTest {

    @Test
    void aBlankIdIsRejected() {
        assertThatThrownBy(() -> new AiRequestId("")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El identificador del envío no puede estar vacío");
        assertThatThrownBy(() -> new AiRequestId("  ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theTextIsTheValue() {
        assertThat(new AiRequestId("abc")).hasToString("abc");
    }

    @Test
    void randomIdsAreUuidsAndDiffer() {
        AiRequestId a = AiRequestId.random();
        assertThat(a.value()).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
        assertThat(AiRequestId.random()).isNotEqualTo(a);
    }
}
