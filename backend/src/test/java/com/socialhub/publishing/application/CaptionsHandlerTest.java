package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.publishing.PublicationCitations;
import com.socialhub.publishing.PublishingCommands;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Textos y citas de un encargo, sin Spring: servicios de aplicación simulados y una réplica de las citas. */
class CaptionsHandlerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Réplica en memoria de las citas: guarda la última lista declarada por publicación. */
    static final class Citations implements PublicationCitations {
        final Map<String, List<Declared>> declared = new LinkedHashMap<>();

        @Override
        public void declare(String publicationId, List<Declared> citations) {
            declared.put(publicationId, citations);
        }
    }

    private final PublishingQueriesService queries = mock(PublishingQueriesService.class);
    private final PublishingService service = mock(PublishingService.class);
    private final Citations citations = new Citations();
    private final CaptionsHandler handler = new CaptionsHandler(queries, service, citations);

    private static AiJob job(String... inputs) {
        return new AiJob("t1", AiRequestType.CAPTIONS, "promo", "marca", "Textos", "objetivo", List.of(inputs),
                Instant.parse("2026-12-08T10:00:00Z"), null);
    }

    private static Publication publication(String id, String promotion, PublicationStatus status) {
        return Publication.builder().id(id).promotionId(promotion).platform(Platform.INSTAGRAM).type("Reel")
                .title("Título " + id).scheduledOn(LocalDate.of(2026, 12, 9)).scheduledTime(LocalTime.of(19, 0))
                .status(status)
                .confirmation(status == PublicationStatus.PUBLISHED ? "Vista" : null).build();
    }

    private static JsonNode read(String json) {
        return JSON.readTree(json);
    }

    /** Una publicación de la promoción en borrador: se le puede escribir el texto. */
    private void aDraft(String id) {
        when(queries.find(id)).thenReturn(Optional.of(publication(id, "promo", PublicationStatus.DRAFT)));
    }

    /** Textos con un texto por identificador, y un resumen opcional (ya en JSON: texto entre comillas o número). */
    private static String texts(String summary, String... ids) {
        StringBuilder items = new StringBuilder();
        for (String id : ids) {
            if (!items.isEmpty()) items.append(',');
            items.append("{\"id\":\"").append(id).append("\",\"caption\":\"Texto de ").append(id)
                    .append("\",\"hashtags\":\"#x\"}");
        }
        return "{\"publications\":[" + items + "]" + (summary == null ? "" : ",\"summary\":" + summary) + "}";
    }

    /** Aplica un encargo con esas publicaciones pedidas; el servicio responde con lo que se guardó y lo que se sustituyó. */
    private String applying(String outputs, String result, List<String> asked, List<String> kept, List<String> replaced) {
        for (String id : asked) aDraft(id);
        when(service.applyTexts(eq("promo"), anyList(), eq(false)))
                .thenReturn(new PublishingCommands.TextsOutcome(kept, replaced));
        return handler.apply(job(asked.toArray(new String[0])), read(outputs), read(result));
    }

    @Test
    void aRepeatedIdIsRejectedBeforeSavingAnythingAndNamesTheId() {
        aDraft("a");
        aDraft("b");
        JsonNode outputs = read("{\"publications\":[{\"id\":\"a\",\"caption\":\"uno\"},{\"id\":\"b\",\"caption\":\"dos\"},{\"id\":\"a\",\"caption\":\"tres\"}]}");
        assertThatThrownBy(() -> handler.apply(job("a", "b"), outputs, read("{}")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Id repetido en el encargo de textos: «a»");
        verify(service, never()).applyTexts(any(), anyList(), anyBoolean());
    }

    @Test
    void theDueDateIsTheEarliestScheduledTextOfTheInputsOrNone() {
        Instant due = Instant.parse("2026-12-09T18:00:00Z");
        when(queries.earliestScheduled(List.of("p1"))).thenReturn(Optional.of(due));
        when(queries.earliestScheduled(List.of("p2"))).thenReturn(Optional.empty());

        assertThat(handler.contentDueAt(job("p1"))).isEqualTo(due);
        assertThat(handler.contentDueAt(job("p2"))).isNull();
    }

    @Test
    void anOrderNeedsAtLeastOnePublication() {
        assertThatThrownBy(() -> handler.validateOrder("promo", List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Indica las publicaciones (sus identificadores, uno por línea)");
    }

    @Test
    void aPublicationOfAnotherPromotionOrAMissingOneIsRefused() {
        when(queries.find("ajena")).thenReturn(Optional.of(publication("ajena", "otra", PublicationStatus.DRAFT)));
        when(queries.find("nada")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> handler.validateOrder("promo", List.of("ajena")))
                .hasMessage("La publicación «ajena» no existe en esta promoción");
        assertThatThrownBy(() -> handler.validateOrder("promo", List.of("nada")))
                .hasMessage("La publicación «nada» no existe en esta promoción");
    }

    @Test
    void aScheduledPublishingOrPublishedPublicationKeepsItsText() {
        for (PublicationStatus status : List.of(PublicationStatus.SCHEDULED, PublicationStatus.PUBLISHING,
                PublicationStatus.PUBLISHED)) {
            when(queries.find("p1")).thenReturn(Optional.of(publication("p1", "promo", status)));
            assertThatThrownBy(() -> handler.validateOrder("promo", List.of("p1")))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("La publicación «p1» ya está programada o publicada: no se le cambia el texto");
        }
    }

    @Test
    void aDraftOfThisPromotionIsAccepted() {
        aDraft("p1");

        handler.validateOrder("promo", List.of("p1"));
    }

    @Test
    void theInputsGiveTheFoundPublicationsAndTheExpectedFormat() {
        aDraft("p1");
        when(queries.find("gone")).thenReturn(Optional.empty());

        Map<String, Object> inputs = handler.inputs(job("p1", "gone"));

        List<?> list = (List<?>) inputs.get("publications");
        assertThat(list).hasSize(1);
        assertThat(((Map<?, ?>) list.getFirst()).get("id")).isEqualTo("p1");
        assertThat(inputs).containsEntry("expected_outputs",
                "publications: [{id, caption (máx. 2200), hashtags (máx. 1000)}] y summary");
    }

    @Test
    void anOutputWithoutPublicationsIsRefused() {
        assertThatThrownBy(() -> handler.apply(job("p1"), read("{}"), read("{}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Faltan los textos («outputs.publications»)");
        assertThatThrownBy(() -> handler.apply(job("p1"), read("{\"publications\":[]}"), read("{}")))
                .hasMessage("Faltan los textos («outputs.publications»)");
    }

    @Test
    void aTextForAPublicationThatWasNotAskedIsRefused() {
        aDraft("p1");

        assertThatThrownBy(() -> handler.apply(job("p1"), read(texts(null, "p2")), read("{}")))
                .hasMessage("Texto para una publicación que no se pidió: «p2»");
    }

    @Test
    void anEmptyCaptionIsRefused() {
        aDraft("p1");

        assertThatThrownBy(() -> handler.apply(job("p1"),
                read("{\"publications\":[{\"id\":\"p1\",\"caption\":\"   \"}]}"), read("{}")))
                .hasMessage("Falta el texto de «p1»");
    }

    @Test
    void aCaptionOf2200CharactersIsAcceptedAndOf2201IsRefused() {
        String ok = "{\"publications\":[{\"id\":\"p1\",\"caption\":\"" + "a".repeat(2200) + "\"}]}";
        String tooLong = "{\"publications\":[{\"id\":\"p1\",\"caption\":\"" + "a".repeat(2201) + "\"}]}";
        applying(ok, "{}", List.of("p1"), List.of(), List.of());

        assertThatThrownBy(() -> handler.apply(job("p1"), read(tooLong), read("{}")))
                .hasMessage("El texto de «p1» pasa de 2.200 caracteres");
    }

    @Test
    void hashtagsOf1000CharactersAreAcceptedAndOf1001AreRefused() {
        String ok = "{\"publications\":[{\"id\":\"p1\",\"caption\":\"Hola\",\"hashtags\":\"" + "h".repeat(1000) + "\"}]}";
        String tooLong = "{\"publications\":[{\"id\":\"p1\",\"caption\":\"Hola\",\"hashtags\":\"" + "h".repeat(1001) + "\"}]}";
        applying(ok, "{}", List.of("p1"), List.of(), List.of());

        assertThatThrownBy(() -> handler.apply(job("p1"), read(tooLong), read("{}")))
                .hasMessage("Los hashtags de «p1» son demasiado largos");
    }

    @Test
    void aTextIsStoredTrimmedWithItsHashtags() {
        aDraft("p1");
        when(service.applyTexts(eq("promo"), anyList(), eq(false)))
                .thenReturn(new PublishingCommands.TextsOutcome(List.of(), List.of()));

        handler.apply(job("p1"), read("{\"publications\":[{\"id\":\"p1\",\"caption\":\"  Hola  \",\"hashtags\":\" #a \"}]}"),
                read("{}"));

        verify(service).applyTexts(eq("promo"),
                argThat(list -> list.equals(List.of(new PublishingCommands.Texts("p1", "Hola", "#a")))), eq(false));
    }

    @Test
    void aScheduledPublicationIsCheckedBeforeAnythingIsSaved() {
        when(queries.find("p1")).thenReturn(Optional.of(publication("p1", "promo", PublicationStatus.SCHEDULED)));

        assertThatThrownBy(() -> handler.apply(job("p1"), read(texts(null, "p1")), read("{}")))
                .hasMessage("La publicación «p1» ya está programada o publicada: no se le cambia el texto");
        verify(service, never()).applyTexts(any(), any(), anyBoolean());
    }

    @Test
    void aManualJobAsksTheServiceToReplaceTheOwnTexts() {
        aDraft("p1");
        when(service.applyTexts(eq("promo"), anyList(), eq(true)))
                .thenReturn(new PublishingCommands.TextsOutcome(List.of(), List.of()));
        AiJob manual = new AiJob("t1", AiRequestType.CAPTIONS, "promo", "marca", "Textos", "objetivo", List.of("p1"),
                Instant.parse("2026-12-08T10:00:00Z"), null, true);

        handler.apply(manual, read(texts(null, "p1")), read("{}"));

        verify(service).applyTexts(eq("promo"), anyList(), eq(true));
    }

    @Test
    void aSingleSavedTextSaysSoAndNothingMore() {
        String summary = applying(texts(null, "p1"), "{}", List.of("p1"), List.of(), List.of());

        assertThat(summary).isEqualTo("1 texto guardado para revisar");
    }

    @Test
    void whenNothingIsSavedTheKeptOnesSayWhy() {
        String summary = applying(texts(null, "p1"), "{}", List.of("p1"), List.of("p1"), List.of());

        assertThat(summary).isEqualTo("Ningún texto guardado · 1 no se aplicó porque ya tenían texto tuyo "
                + "(queda en la incidencia de la publicación)");
    }

    @Test
    void severalSavedAndReplacedTextsSayThemAllAndTheSummaryComesLast() {
        String summary = applying(texts("\"Textos cortos\"", "p1", "p2"), "{}", List.of("p1", "p2"), List.of(),
                List.of("p1", "p2"));

        assertThat(summary).isEqualTo("2 textos guardados para revisar · 2 sustituyen un texto tuyo "
                + "(lo recuperas desde la publicación con «Recuperar mi texto anterior») · Textos cortos");
    }

    @Test
    void oneReplacedAndSeveralKeptUseTheSingularAndThePluralForms() {
        String summary = applying(texts(null, "p1", "p2", "p3"), "{}", List.of("p1", "p2", "p3"),
                List.of("p2", "p3"), List.of("p1"));

        assertThat(summary).isEqualTo("1 texto guardado para revisar · 1 sustituye un texto tuyo "
                + "(lo recuperas desde la publicación con «Recuperar mi texto anterior») · 2 no se aplicaron "
                + "porque ya tenían texto tuyo (queda en la incidencia de la publicación)");
    }

    @Test
    void aSummaryThatIsNotTextIsLeftOut() {
        String summary = applying(texts("5", "p1"), "{}", List.of("p1"), List.of(), List.of());

        assertThat(summary).isEqualTo("1 texto guardado para revisar");
    }

    @Test
    void theCitationsOfAnItemAreDeclaredOnlyForTheTextsThatWereApplied() {
        String outputs = "{\"publications\":[{\"id\":\"p1\",\"caption\":\"Uno\",\"citations\":[{\"text\":\"dato uno\","
                + "\"source_file\":\"a.txt\",\"location\":\"pág. 2\"}]},{\"id\":\"p2\",\"caption\":\"Dos\","
                + "\"citations\":[{\"text\":\"dato dos\",\"source_file\":\"b.txt\"}]}]}";

        applying(outputs, "{}", List.of("p1", "p2"), List.of("p2"), List.of());

        assertThat(citations.declared).containsOnlyKeys("p1");
        assertThat(citations.declared.get("p1"))
                .containsExactly(new PublicationCitations.Declared("dato uno", "a.txt", "pág. 2"));
    }

    @Test
    void anItemWithoutCitationsDeclaresAnEmptyListSoThePreviousOnesGo() {
        applying("{\"publications\":[{\"id\":\"p1\",\"caption\":\"Uno\",\"citations\":[]}]}", "{}", List.of("p1"),
                List.of(), List.of());

        assertThat(citations.declared).containsEntry("p1", List.of());
    }

    @Test
    void citationsOfTheResultRootJoinTheirPublicationAndUnknownOnesAreIgnored() {
        String outputs = "{\"publications\":[{\"id\":\"p1\",\"caption\":\"Uno\"}]}";
        String result = "{\"citations\":[{\"publication\":\"p1\",\"text\":\"raíz\",\"source_file\":\"r.txt\"},"
                + "{\"publication\":\"otra\",\"text\":\"ajena\",\"source_file\":\"x.txt\"}]}";

        applying(outputs, result, List.of("p1"), List.of(), List.of());

        assertThat(citations.declared).containsOnlyKeys("p1");
        assertThat(citations.declared.get("p1"))
                .containsExactly(new PublicationCitations.Declared("raíz", "r.txt", null));
    }

    @Test
    void aCitationRepeatedInTheItemAndInTheResultIsDeclaredOnce() {
        String outputs = "{\"publications\":[{\"id\":\"p1\",\"caption\":\"Uno\",\"citations\":[{\"text\":\"dato\","
                + "\"source_file\":\"a.txt\"}]}]}";
        String result = "{\"citations\":[{\"publication\":\"p1\",\"text\":\"dato\",\"source_file\":\"a.txt\"}]}";

        applying(outputs, result, List.of("p1"), List.of(), List.of());

        assertThat(citations.declared.get("p1")).hasSize(1);
    }
}
