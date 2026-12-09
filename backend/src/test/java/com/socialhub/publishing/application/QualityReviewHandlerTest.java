package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFile;
import com.socialhub.publishing.domain.PublicationFileRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.QualityIssue;
import com.socialhub.publishing.domain.ReviewIssue;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Revisión de calidad con Claude: qué se le pide, qué avisos se guardan y qué respuestas se rechazan. Sin Spring. */
class QualityReviewHandlerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");

    private final PublishingQueriesService queries = mock(PublishingQueriesService.class);
    private final PublicationFileRepository files = mock(PublicationFileRepository.class);
    private final QualityService quality = mock(QualityService.class);
    private final QualityReviewHandler handler = new QualityReviewHandler(queries, files, quality);

    private static AiJob job(String... inputs) {
        return new AiJob("t1", AiRequestType.QUALITY_REVIEW, "promo", "marca", "Revisión", "objetivo", List.of(inputs), NOW, null);
    }

    private static Publication publication(String id, String promotionId) {
        return Publication.builder().id(id).promotionId(promotionId).platform(Platform.INSTAGRAM).type("Reel")
                .title("Poema").scheduledOn(LocalDate.of(2026, 12, 10)).scheduledTime(LocalTime.of(10, 0))
                .status(PublicationStatus.IDEA).caption("Texto").hashtags("#a").build();
    }

    private static JsonNode read(String json) {
        return JSON.readTree(json);
    }

    @Test
    void theDueDateIsTheEarliestScheduledDateOfTheOrder() {
        when(queries.earliestScheduled(List.of("p1"))).thenReturn(Optional.of(NOW));

        assertThat(handler.contentDueAt(job("p1"))).isEqualTo(NOW);
    }

    @Test
    void anOrderWithNothingScheduledHasNoDueDate() {
        when(queries.earliestScheduled(List.of("p1"))).thenReturn(Optional.empty());

        assertThat(handler.contentDueAt(job("p1"))).isNull();
    }

    @Test
    void anOrderNamesExactlyOnePublication() {
        assertThatThrownBy(() -> handler.validateOrder("promo", List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Indica una publicación (su identificador)");
        assertThatThrownBy(() -> handler.validateOrder("promo", List.of("p1", "p2")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Indica una publicación (su identificador)");
    }

    @Test
    void thePublicationMustExistInThisPromotion() {
        when(queries.find("p1")).thenReturn(Optional.of(publication("p1", "otra")));
        when(queries.find("p2")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> handler.validateOrder("promo", List.of("p1")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("La publicación «p1» no existe en esta promoción");
        assertThatThrownBy(() -> handler.validateOrder("promo", List.of("p2")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("La publicación «p2» no existe en esta promoción");
    }

    @Test
    void aPublicationOfThisPromotionIsAccepted() {
        when(queries.find("p1")).thenReturn(Optional.of(publication("p1", "promo")));

        assertThatCode(() -> handler.validateOrder("promo", List.of("p1"))).doesNotThrowAnyException();
    }

    @Test
    void theReviewGetsThePublicationItsFilesAndItsBlockingCodeChecks() {
        when(queries.find("p1")).thenReturn(Optional.of(publication("p1", "promo")));
        when(files.files("p1")).thenReturn(List.of(new PublicationFile("/x/a.jpg", PublicationFile.Origin.SPEC, NOW)));
        when(quality.issues("p1")).thenReturn(List.of(
                new QualityIssue("k1", QualityIssue.Source.CODE, "Falta el enlace", null, null),
                QualityIssue.info("k2", "Aviso informativo"),
                new QualityIssue("k3", QualityIssue.Source.CLAUDE, "Tono informal", null, null)));

        var inputs = handler.inputs(job("p1"));

        assertThat(inputs).containsKey("publication");
        assertThat(inputs.get("files")).isEqualTo(List.of("/x/a.jpg"));
        assertThat(inputs.get("automatic_checks")).isEqualTo(List.of("Falta el enlace"));
        assertThat((String) inputs.get("expected_outputs")).contains("No repitas lo de automatic_checks");
    }

    @Test
    void withoutThePublicationTheReviewStillGetsTheFilesAndChecks() {
        when(queries.find("p1")).thenReturn(Optional.empty());
        when(files.files("p1")).thenReturn(List.of());
        when(quality.issues("p1")).thenReturn(List.of());

        var inputs = handler.inputs(job("p1"));

        assertThat(inputs).doesNotContainKey("publication")
                .containsEntry("files", List.of()).containsEntry("automatic_checks", List.of());
    }

    @Test
    void theIssuesAreStoredOnceWithTheirTextAndTheResultSaysHowMany() {
        when(queries.find("p1")).thenReturn(Optional.of(publication("p1", "promo")));
        var outputs = read("""
                {"issues":[{"message":" Tono informal "},{"message":"Tono informal"},{"message":"Falta la fuente"}],
                 "summary":" Dos cosas "}""");

        String result = handler.apply(job("p1"), outputs, read("{}"));

        assertThat(result).isEqualTo("2 avisos de Claude · Dos cosas");
        verify(quality).applyReview(eq("p1"), argThat((List<ReviewIssue> stored) ->
                stored.size() == 2
                        && stored.get(0).message().equals("Tono informal")
                        && stored.get(1).message().equals("Falta la fuente")
                        && stored.stream().map(ReviewIssue::key).distinct().count() == 2
                        && stored.stream().allMatch(i -> i.key().startsWith("CLAUDE:"))), eq("t1"));
    }

    @Test
    void oneIssueIsSingularAndAnEmptyReviewSaysSo() {
        when(queries.find("p1")).thenReturn(Optional.of(publication("p1", "promo")));

        assertThat(handler.apply(job("p1"), read("{\"issues\":[{\"message\":\"Falta la fuente\"}]}"), read("{}")))
                .isEqualTo("1 aviso de Claude");
        assertThat(handler.apply(job("p1"), read("{\"issues\":[],\"summary\":\"   \"}"), read("{}")))
                .isEqualTo("Revisión sin avisos");
        verify(quality).applyReview(eq("p1"), eq(List.of()), eq("t1"));
    }

    @Test
    void twentyIssuesAreTheMostAccepted() {
        when(queries.find("p1")).thenReturn(Optional.of(publication("p1", "promo")));
        String items = IntStream.rangeClosed(1, QualityReviewHandler.MAX_ISSUES)
                .mapToObj(i -> "{\"message\":\"aviso " + i + "\"}").collect(Collectors.joining(","));

        assertThat(handler.apply(job("p1"), read("{\"issues\":[" + items + "]}"), read("{}")))
                .isEqualTo("20 avisos de Claude");
    }

    @Test
    void tooManyIssuesAreRefusedBeforeAnythingIsStored() {
        String items = IntStream.rangeClosed(1, QualityReviewHandler.MAX_ISSUES + 1)
                .mapToObj(i -> "{\"message\":\"aviso " + i + "\"}").collect(Collectors.joining(","));

        assertThatThrownBy(() -> handler.apply(job("p1"), read("{\"issues\":[" + items + "]}"), read("{}")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Demasiados avisos (más de 20)");
        verifyNoInteractions(quality);
    }

    @Test
    void aLongMessageIsCutTo1000Characters() {
        when(queries.find("p1")).thenReturn(Optional.of(publication("p1", "promo")));
        String longText = "a".repeat(1200);

        handler.apply(job("p1"), read("{\"issues\":[{\"message\":\"" + longText + "\"}]}"), read("{}"));

        verify(quality).applyReview(eq("p1"), argThat((List<ReviewIssue> stored) ->
                stored.size() == 1 && stored.get(0).message().length() == 1000), eq("t1"));
    }

    @Test
    void twoTextsThatAreTheSameUpToTheLimitAreOneIssue() {
        when(queries.find("p1")).thenReturn(Optional.of(publication("p1", "promo")));
        String prefix = "a".repeat(1000);

        handler.apply(job("p1"), read("{\"issues\":[{\"message\":\"" + prefix + "x\"},{\"message\":\"" + prefix + "y\"}]}"),
                read("{}"));

        verify(quality).applyReview(eq("p1"), argThat((List<ReviewIssue> stored) -> stored.size() == 1), eq("t1"));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void aTextKeepsTheSameKeyInEveryReview() {
        when(queries.find("p1")).thenReturn(Optional.of(publication("p1", "promo")));
        ArgumentCaptor<List<ReviewIssue>> stored = (ArgumentCaptor) ArgumentCaptor.forClass(List.class);
        var outputs = read("{\"issues\":[{\"message\":\"Falta la fuente\"}]}");

        handler.apply(job("p1"), outputs, read("{}"));
        handler.apply(job("p1"), outputs, read("{}"));

        verify(quality, times(2)).applyReview(eq("p1"), stored.capture(), eq("t1"));
        List<String> keys = stored.getAllValues().stream().map(issues -> issues.get(0).key()).toList();
        assertThat(keys.get(0)).isEqualTo(keys.get(1)).matches("CLAUDE:[0-9a-f]{12}");
    }

    @Test
    void aMalformedReviewIsRefusedBeforeAnythingIsStored() {
        assertThatThrownBy(() -> handler.apply(job("p1"), read("{}"), read("{}")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Falta la lista de avisos («outputs.issues»)");
        assertThatThrownBy(() -> handler.apply(job("p1"), read("{\"issues\":\"no\"}"), read("{}")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Falta la lista de avisos («outputs.issues»)");
        assertThatThrownBy(() -> handler.apply(job("p1"), read("{\"issues\":[{\"message\":\"   \"}]}"), read("{}")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Hay un aviso sin texto");
        verifyNoInteractions(quality);
    }

    @Test
    void aReviewOfAPublicationThatIsGoneIsNotStored() {
        when(queries.find("p1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> handler.apply(job("p1"), read("{\"issues\":[]}"), read("{}")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("La publicación ya no existe");
        verifyNoInteractions(quality);
    }
}
