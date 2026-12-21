package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.promotion.PromotionQueries;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Los informes de Claude se guardan en la carpeta «Informes» de la promoción, sin pisar los anteriores. */
class AiReportsServiceUnitTest {

    @TempDir Path reports;

    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private AiReportsService service;
    private final AiJob job = new AiJob("t1", AiRequestType.RESEARCH, "promo", "b1", "Título del encargo", "Meta", List.of(),
            Instant.parse("2026-12-01T00:00:00Z"), null, false);

    @BeforeEach
    void setUp() {
        when(promotions.reportsFolder("promo")).thenReturn(Optional.of(reports.toString()));
        service = new AiReportsService(promotions, Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC));
    }

    private JsonNode parse(String text) { return json.readTree(text); }

    @Test
    void theReportIsWrittenWithTheDateAndTheSlugAndTheSummaryIsReturned() throws IOException {
        String result = service.save(job, "Estudio de Marzo", parse("{\"report\":\"  # Hola  \",\"summary\":\" Resumen \"}"), parse("{}"));
        Path file = reports.resolve("2026-12-01-estudio-de-marzo.md");
        assertThat(Files.readString(file)).isEqualTo("# Hola\n");
        assertThat(result).isEqualTo("Resumen · Informe: " + file);
    }

    @Test
    void withoutASummaryTheTitleOfTheOrderIsUsed() {
        assertThat(service.save(job, "x", parse("{\"report\":\"a\",\"summary\":\"  \"}"), parse("{}"))).startsWith("Título del encargo · Informe: ");
        assertThat(service.save(job, "y", parse("{\"report\":\"a\"}"), parse("{}"))).startsWith("Título del encargo · Informe: ");
    }

    @Test
    void theSourcesAreAppendedAsALinkList() throws IOException {
        service.save(job, "fuentes", parse("{\"report\":\"Texto\"}"), parse("{\"sources\":[{\"title\":\"Uno\",\"url\":\"https://a.es\"},{\"title\":\"Dos\",\"url\":\"https://b.es\"}]}"));
        assertThat(Files.readString(reports.resolve("2026-12-01-fuentes.md")))
                .isEqualTo("Texto\n\n## Fuentes\n\n- [Uno](https://a.es)\n- [Dos](https://b.es)\n");
    }

    @Test
    void anEmptyListOfSourcesAddsNoSection() throws IOException {
        service.save(job, "sin", parse("{\"report\":\"Texto\"}"), parse("{\"sources\":[]}"));
        assertThat(Files.readString(reports.resolve("2026-12-01-sin.md"))).isEqualTo("Texto\n");
    }

    @Test
    void aReportWithTheSameNameIsNotOverwritten() throws IOException {
        service.save(job, "dup", parse("{\"report\":\"uno\"}"), parse("{}"));
        service.save(job, "dup", parse("{\"report\":\"dos\"}"), parse("{}"));
        service.save(job, "dup", parse("{\"report\":\"tres\"}"), parse("{}"));
        assertThat(Files.readString(reports.resolve("2026-12-01-dup.md"))).isEqualTo("uno\n");
        assertThat(Files.readString(reports.resolve("2026-12-01-dup_2.md"))).isEqualTo("dos\n");
        assertThat(Files.readString(reports.resolve("2026-12-01-dup_3.md"))).isEqualTo("tres\n");
    }

    @Test
    void aMissingReportIsRejected() {
        for (String body : List.of("{}", "{\"report\":\"   \"}", "{\"report\":5}")) {
            assertThatThrownBy(() -> service.save(job, "x", parse(body), parse("{}")))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage("Falta el informe («outputs.report», en Markdown)");
        }
    }

    @Test
    void aReportOverTheLimitIsRejectedButOneAtTheLimitIsKept() {
        String atLimit = "a".repeat(AiReportsService.MAX_CHARS);
        assertThat(service.save(job, "justo", parse("{\"report\":\"" + atLimit + "\"}"), parse("{}"))).contains("Informe: ");
        assertThatThrownBy(() -> service.save(job, "largo", parse("{\"report\":\"" + atLimit + "a\"}"), parse("{}")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("El informe es demasiado largo");
    }

    @Test
    void withoutAReportsFolderTheSummaryExplainsWhereTheReportIs() {
        when(promotions.reportsFolder("promo")).thenReturn(Optional.empty());
        assertThat(service.save(job, "x", parse("{\"report\":\"a\",\"summary\":\"S\"}"), parse("{}")))
                .isEqualTo("S · La promoción no tiene carpeta de «Informes» accesible: el informe está en el resultado de Claude.");
        when(promotions.reportsFolder("promo")).thenReturn(Optional.of(reports.resolve("no-existe").toString()));
        assertThat(service.save(job, "x", parse("{\"report\":\"a\",\"summary\":\"S\"}"), parse("{}"))).contains("no tiene carpeta de «Informes» accesible");
    }

    @Test
    void aNameTakenByAFolderMovesToTheNextFreeOne() throws IOException {
        Path file = reports.resolve("2026-12-01-bloqueado.md");
        Files.createDirectory(file);
        assertThat(service.save(job, "bloqueado", parse("{\"report\":\"a\"}"), parse("{}"))).contains("bloqueado_2.md");
    }

    @Test
    void theSlugIsCleanedLowercasedAndCut() {
        assertThat(AiReportsService.slug("  Ñandú: ¡Árbol Grande!  ")).isEqualTo("nandu-arbol-grande");
        assertThat(AiReportsService.slug("¿¡?!")).isEqualTo("informe");
        assertThat(AiReportsService.slug("a".repeat(80))).hasSize(60);
        assertThat(AiReportsService.slug("a".repeat(60))).hasSize(60);
        assertThat(AiReportsService.slug("--a--b--")).isEqualTo("a-b");
    }
}
