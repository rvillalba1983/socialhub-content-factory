package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiReports;
import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ResearchHandlerUnitTest {

    private final AiReports reports = mock(AiReports.class);
    private final ResearchHandler handler = new ResearchHandler(reports);
    private final AiJob job = new AiJob("t1", AiRequestType.RESEARCH, "promo", "b1", "El tema", "Meta", List.of(),
            Instant.parse("2026-12-01T00:00:00Z"), null, false);

    @Test
    void itHandlesResearch() {
        assertThat(handler.type()).isEqualTo(AiRequestType.RESEARCH);
    }

    @Test
    void itAsksForAReportAndASummaryWithSources() {
        assertThat(handler.inputs(job)).containsOnlyKeys("expected_outputs");
        assertThat(handler.inputs(job).get("expected_outputs").toString()).contains("report", "summary", "sources");
    }

    @Test
    void theReportIsSavedWithTheTitleAsItsName() {
        JsonMapper json = JsonMapper.builder().build();
        JsonNode outputs = json.readTree("{\"report\":\"x\"}");
        JsonNode result = json.readTree("{}");
        when(reports.save(job, "investigacion-El tema", outputs, result)).thenReturn("guardado");
        assertThat(handler.apply(job, outputs, result)).isEqualTo("guardado");
    }
}
