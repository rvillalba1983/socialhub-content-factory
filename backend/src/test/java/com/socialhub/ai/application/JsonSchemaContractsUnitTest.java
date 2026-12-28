package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** La validación real contra los contratos del classpath. */
class JsonSchemaContractsUnitTest {

    private final JsonSchemaContracts contracts = new JsonSchemaContracts();
    private final JsonMapper json = JsonMapper.builder().build();

    private JsonNode result(String extra) {
        return json.readTree("{\"contract\":\"socialhub.task-result\",\"version\":1,\"taskId\":\"" + UUID.randomUUID()
                + "\",\"status\":\"completed\",\"outputs\":{},\"agent\":{\"runtime\":\"x\"}" + extra + "}");
    }

    @Test
    void aValidResultHasNoErrors() {
        assertThat(contracts.validate("task-result.v1", result(""))).isEmpty();
        assertThat(contracts.validate("task-result.v1", result(""))).isEmpty(); // desde la caché
    }

    @Test
    void anInvalidOneListsErrors() {
        assertThat(contracts.validate("task-result.v1", json.readTree("{}"))).isNotEmpty();
    }

    @Test
    void atMostFiveErrorsAreReturned() {
        String many = "{\"contract\":1,\"version\":2,\"taskId\":3,\"status\":4,\"outputs\":5,\"agent\":6,\"files\":7,\"sources\":8,\"warnings\":9}";
        assertThat(contracts.validate("task-result.v1", json.readTree(many))).hasSize(5);
    }

    @Test
    void aMissingContractIsReported() {
        assertThatThrownBy(() -> contracts.validate("no-existe.v1", json.readTree("{}")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Falta contracts/no-existe.v1.schema.json");
    }
}
