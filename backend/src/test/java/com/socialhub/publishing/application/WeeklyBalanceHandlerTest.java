package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiReports;
import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Semana del balance, encargo y guardado del informe. Las consultas y las métricas se simulan. */
class WeeklyBalanceHandlerTest {

    /** Miércoles 9 de diciembre de 2026, hora de Madrid. La semana pasada empieza el lunes 30 de noviembre. */
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneId.of("Europe/Madrid"));
    private final PublishingQueriesService queries = mock(PublishingQueriesService.class);
    private final AiReports reports = mock(AiReports.class);
    private final PublicationMetrics metrics = mock(PublicationMetrics.class);
    private final WeeklyBalanceHandler handler = new WeeklyBalanceHandler(queries, reports, clock, metrics);

    private static AiJob job(String... inputs) {
        return new AiJob("t1", AiRequestType.WEEKLY_BALANCE, "promo", "marca", "Balance", "objetivo", List.of(inputs),
                Instant.parse("2026-12-09T10:00:00Z"), null);
    }

    @Test
    void theWeekStartsOnTheMondayOfTheGivenDate() {
        assertThat(handler.weekStart(List.of("2026-12-09"))).isEqualTo(LocalDate.of(2026, 12, 7));
        assertThat(handler.weekStart(List.of("2026-12-07"))).isEqualTo(LocalDate.of(2026, 12, 7));
    }

    @Test
    void withoutADateTheWeekIsLastWeeks() {
        assertThat(handler.weekStart(List.of())).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(handler.weekStart(List.of("no es una fecha"))).isEqualTo(LocalDate.of(2026, 11, 30));
    }

    @Test
    void theInputsCarryTheWeekAndItsPublications() {
        when(queries.forAi("promo", LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13)))
                .thenReturn(List.of(Map.of("id", "p1", "titulo", "Reel")));

        Map<String, Object> inputs = handler.inputs(job("2026-12-09"));

        assertThat(inputs.get("week")).isEqualTo(Map.of("from", "2026-12-07", "to", "2026-12-13"));
        assertThat(inputs.get("publications")).isEqualTo(List.of(Map.of("id", "p1", "titulo", "Reel")));
        assertThat((String) inputs.get("expected_outputs")).startsWith("report (Markdown)");
    }

    @Test
    @SuppressWarnings("unchecked")
    void onlyPublicationsWithMetricsCarryThem() {
        when(queries.forAi("promo", LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13)))
                .thenReturn(List.of(Map.of("id", "p1"), Map.of("id", "p2")));
        when(metrics.forAi("p1")).thenReturn(Map.of("views", 10));
        when(metrics.forAi("p2")).thenReturn(Map.of());

        List<Map<String, Object>> publications =
                (List<Map<String, Object>>) handler.inputs(job("2026-12-09")).get("publications");

        assertThat(publications.get(0)).containsEntry("metrics", Map.of("views", 10));
        assertThat(publications.get(1)).doesNotContainKey("metrics");
    }

    @Test
    void applySavesTheReportUnderItsWeekAndReturnsWhereItWent() {
        when(reports.save(any(), eq("balance-semanal-2026-12-07"), any(), any())).thenReturn("informes/balance.md");

        assertThat(handler.apply(job("2026-12-09"), null, null)).isEqualTo("informes/balance.md");
    }
}
