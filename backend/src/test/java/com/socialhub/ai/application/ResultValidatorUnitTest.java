package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.ai.JsonContracts;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ResultValidatorUnitTest {

    @Test
    void itChecksAgainstTheTaskResultContract() {
        JsonContracts contracts = mock(JsonContracts.class);
        JsonNode result = JsonMapper.builder().build().readTree("{}");
        when(contracts.validate("task-result.v1", result)).thenReturn(List.of("falta algo"));
        assertThat(new ResultValidator(contracts).validate(result)).containsExactly("falta algo");
    }
}
