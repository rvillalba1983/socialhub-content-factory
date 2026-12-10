package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.PublicMediaHost;
import com.socialhub.publishing.domain.PublicMediaItem;
import com.socialhub.publishing.domain.PublicMediaRepository;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Enlaces públicos: qué encargo se acepta, qué enlaces se guardan y cuándo llegan tarde (antes o después del corte previo
 * de Publer). Sin Spring: los puertos y el motor son mocks de Mockito.
 */
class PublicLinkHandlerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");
    private static final String PUB = "pub-1";
    private static final String PROMO = "promo";
    private static final String TASK = "t1";
    private static final String ID_A = "1AbCdEfGhIj";
    private static final String ID_B = "2XyZ_wVuTs9";

    private final PublicMediaRepository media = mock(PublicMediaRepository.class);
    private final PublicMediaHost host = mock(PublicMediaHost.class);
    private final PublishingQueriesService queries = mock(PublishingQueriesService.class);
    private final PublishingEngine engine = mock(PublishingEngine.class);

    private PublicLinkHandler handler(Clock clock) {
        return new PublicLinkHandler(media, host, queries, engine, clock, PublicLinkHandler.DRIVE_LINK);
    }

    private static Clock at(Instant instant) {
        return Clock.fixed(instant, ZoneOffset.UTC);
    }

    private static AiJob job(String... files) {
        return new AiJob(TASK, AiRequestType.PUBLIC_LINK, PROMO, "marca", "Enlaces", "objetivo", List.of(files), NOW, null);
    }

    private static Publication publication(String id, String promotionId) {
        return Publication.builder().id(id).promotionId(promotionId).platform(Platform.INSTAGRAM).type("Post")
                .title("Título").scheduledOn(LocalDate.of(2026, 12, 10)).scheduledTime(LocalTime.of(10, 0))
                .status(PublicationStatus.IDEA).caption("Texto").hashtags("").build();
    }

    private static PublicMediaItem item(String publicationId, String fileName) {
        return new PublicMediaItem(publicationId, "/carpeta/" + fileName, fileName, null);
    }

    /** El corte previo de Publer para una publicación: la misma regla que usa el manejador. */
    private static Instant cutoffOf(Publication p) {
        return InstagramRoute.cutoff(p.scheduledAt());
    }

    private static PublishJob publishJob(String taskId, String route) {
        return new PublishJob(PUB, PublishJob.Status.WORKING, 0, route, taskId, List.of(), null, null, null, 1, null, null,
                null, null, List.of(), NOW, NOW, 0);
    }

    /** Un encargo con los enlaces de los archivos a y b, tal como los devuelve Claude. */
    private static JsonNode links(String... pairs) {
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < pairs.length; i += 2) {
            if (i > 0) list.append(',');
            list.append("{\"file\":\"").append(pairs[i]).append("\",\"id\":\"").append(pairs[i + 1]).append("\"}");
        }
        return JSON.readTree("{\"links\":[" + list + "]}");
    }

    @Test
    void itIsThePublicLinkType() {
        assertThat(handler(at(NOW)).type()).isEqualTo(AiRequestType.PUBLIC_LINK);
    }

    @Test
    void anOrderWithoutFilesIsRefused() {
        assertThatThrownBy(() -> handler(at(NOW)).validateOrder(PROMO, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El encargo lleva los nombres de los archivos de «publico»");
    }

    @Test
    void anUnknownPublicImageIsRefused() {
        when(media.byFileName("x.jpg")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> handler(at(NOW)).validateOrder(PROMO, List.of("x.jpg")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No hay ninguna imagen pública «x.jpg»");
    }

    @Test
    void filesOfDifferentPublicationsAreRefused() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(media.byFileName("b.jpg")).thenReturn(Optional.of(item("pub-2", "b.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));
        when(queries.find("pub-2")).thenReturn(Optional.of(publication("pub-2", PROMO)));

        assertThatThrownBy(() -> handler(at(NOW)).validateOrder(PROMO, List.of("a.jpg", "b.jpg")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Los archivos son de publicaciones distintas");
    }

    @Test
    void aPublicationOfAnotherPromotionIsRefused() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, "otra")));

        assertThatThrownBy(() -> handler(at(NOW)).validateOrder(PROMO, List.of("a.jpg")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("La publicación no es de la promoción");
    }

    @Test
    void filesOfTheSamePublicationOfThePromotionAreAccepted() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(media.byFileName("b.jpg")).thenReturn(Optional.of(item(PUB, "b.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));

        assertThatCode(() -> handler(at(NOW)).validateOrder(PROMO, List.of("a.jpg", "b.jpg"))).doesNotThrowAnyException();
    }

    @Test
    void theDeadlineIsTheCutoffOfThePublicationOfTheFirstFile() {
        Publication p = publication(PUB, PROMO);
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.of(p));

        assertThat(handler(at(NOW)).deadline(job("a.jpg"))).isEqualTo(cutoffOf(p));
    }

    @Test
    void withoutAKnownPublicationThereIsNoDeadline() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.empty());

        assertThat(handler(at(NOW)).deadline(job("a.jpg"))).isNull();
    }

    @Test
    void theInputsListTheFilesAndHowToFindThem() {
        var m = handler(at(NOW)).inputs(job("a.jpg", "b.jpg"));

        assertThat(m).containsEntry("files", List.of("a.jpg", "b.jpg")).containsEntry("folder", "publico");
        @SuppressWarnings("unchecked")
        List<String> how = (List<String>) m.get("how");
        assertThat(how).hasSize(3);
        assertThat(how.get(2)).contains("Solo lectura").contains("status \"failed\"");
        assertThat((String) m.get("expected_outputs")).startsWith("links:");
    }

    @Test
    void anAnswerWithoutLinksIsRefused() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));

        assertThatThrownBy(() -> handler(at(NOW)).apply(job("a.jpg"), JSON.readTree("{}"), JSON.readTree("{}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Falta «outputs.links» (una lista con un enlace por archivo)");
    }

    @Test
    void aFileWithoutLinkIsRefused() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));

        assertThatThrownBy(() -> handler(at(NOW)).apply(job("a.jpg"), links("b.jpg", ID_B), JSON.readTree("{}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Falta el enlace de a.jpg");
    }

    @Test
    void anInvalidDriveIdIsRefused() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));

        assertThatThrownBy(() -> handler(at(NOW)).apply(job("a.jpg"), links("a.jpg", "corto"), JSON.readTree("{}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El id de Drive de a.jpg no es válido");
    }

    @Test
    void aLinkThatDoesNotServeAnImageIsRefused() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(host.problem(URI.create(PublicLinkHandler.DRIVE_LINK + ID_A))).thenReturn(Optional.of("no responde"));

        assertThatThrownBy(() -> handler(at(NOW)).apply(job("a.jpg"), links("a.jpg", ID_A), JSON.readTree("{}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El enlace de a.jpg no sirve: no responde");
        verify(media, never()).setUrl(anyString(), anyString(), anyString());
    }

    @Test
    void anImageThatIsNoLongerPublicIsRefusedBeforeAnythingIsStored() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> handler(at(NOW)).apply(job("a.jpg"), links("a.jpg", ID_A), JSON.readTree("{}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Ya no hay imágenes públicas para este encargo");
        verify(media, never()).setUrl(anyString(), anyString(), anyString());
        verifyNoInteractions(engine);
    }

    @Test
    void withoutAnyJobTheLinksAreDiscardedBecauseNoRouteNeedsThem() {
        Publication p = publication(PUB, PROMO);
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.of(p));
        when(engine.job(PUB)).thenReturn(Optional.empty());

        String answer = handler(at(cutoffOf(p).minusSeconds(60)))
                .apply(job("a.jpg"), links("a.jpg", ID_A), JSON.readTree("{}"));

        assertThat(answer).isEqualTo("Enlaces llegados tarde: la publicación ya sigue por otra vía y no hacen falta");
        verify(engine).discardPublicMedia(PUB);
        verify(media, never()).setUrl(anyString(), anyString(), anyString());
        verify(engine, never()).scheduled(anyString(), anyString(), any(), any());
    }

    @Test
    void aJobOfAnotherRouteIsNotTheCurrentOne() {
        Publication p = publication(PUB, PROMO);
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.of(p));
        when(engine.job(PUB)).thenReturn(Optional.of(publishJob(TASK, "Publer")));

        String answer = handler(at(cutoffOf(p).minusSeconds(60)))
                .apply(job("a.jpg"), links("a.jpg", ID_A), JSON.readTree("{}"));

        assertThat(answer).startsWith("Enlaces llegados tarde: la publicación ya sigue por otra vía");
        verify(engine).discardPublicMedia(PUB);
    }

    @Test
    void aJobOfAnotherTaskIsNotTheCurrentOne() {
        Publication p = publication(PUB, PROMO);
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.of(p));
        when(engine.job(PUB)).thenReturn(Optional.of(publishJob("otra-tarea", "API oficial")));

        String answer = handler(at(cutoffOf(p).minusSeconds(60)))
                .apply(job("a.jpg"), links("a.jpg", ID_A), JSON.readTree("{}"));

        assertThat(answer).startsWith("Enlaces llegados tarde: la publicación ya sigue por otra vía");
        verify(engine).discardPublicMedia(PUB);
    }

    @Test
    void linksThatArriveAtTheCutoffAreTooLateAndPublerKeepsThePublication() {
        Publication p = publication(PUB, PROMO);
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.of(p));
        when(engine.job(PUB)).thenReturn(Optional.of(publishJob(TASK, "API oficial")));

        String answer = handler(at(cutoffOf(p)))
                .apply(job("a.jpg"), links("a.jpg", ID_A), JSON.readTree("{}"));

        assertThat(answer).isEqualTo("Enlaces llegados tarde, pasado el corte previo: la publicación sigue por Publer");
        verify(engine).discardPublicMedia(PUB);
        verify(media, never()).setUrl(anyString(), anyString(), anyString());
    }

    @Test
    void linksOneSecondBeforeTheCutoffAreStoredAndTheJobIsScheduled() {
        Publication p = publication(PUB, PROMO);
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(media.byFileName("b.jpg")).thenReturn(Optional.of(item(PUB, "b.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.of(p));
        when(engine.job(PUB)).thenReturn(Optional.of(publishJob(TASK, "API oficial")));
        when(engine.scheduled(PUB, TASK, null, null)).thenReturn("programada");

        String answer = handler(at(cutoffOf(p).minusSeconds(1)))
                .apply(job("a.jpg", "b.jpg"), links("a.jpg", ID_A, "b.jpg", ID_B), JSON.readTree("{}"));

        assertThat(answer).isEqualTo("programada");
        verify(media).setUrl(PUB, "a.jpg", PublicLinkHandler.DRIVE_LINK + ID_A);
        verify(media).setUrl(PUB, "b.jpg", PublicLinkHandler.DRIVE_LINK + ID_B);
        verify(engine, never()).discardPublicMedia(anyString());
    }

    @Test
    void theLinksCheckedAreTheOnesBuiltFromTheDriveIds() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));
        when(engine.job(PUB)).thenReturn(Optional.empty());

        handler(at(NOW)).apply(job("a.jpg"), links("a.jpg", ID_A), JSON.readTree("{}"));

        verify(host).problem(URI.create(PublicLinkHandler.DRIVE_LINK + ID_A));
    }

    @Test
    void aFailedOrderIsReportedToTheRouteOfItsPublication() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));

        handler(at(NOW)).onFailed(job("a.jpg"), "motivo");

        verify(engine).routeFailed(PUB, TASK, "motivo");
    }

    @Test
    void anIdWithAForbiddenCharacterIsRefusedEvenIfItContainsAValidRun() {
        // Tiene un tramo válido de once caracteres seguido de «:»: con matches() no vale; con find() sí pasaría
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));

        assertThatThrownBy(() -> handler(at(NOW)).apply(job("a.jpg"), links("a.jpg", "evil:1AbCdEfGhIj"), JSON.readTree("{}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El id de Drive de a.jpg no es válido");
        verify(host, never()).problem(any());
        verify(media, never()).setUrl(anyString(), anyString(), anyString());
    }

    @Test
    void theNameAndTheIdAreReadWithoutTheSpacesAroundThem() {
        Publication p = publication(PUB, PROMO);
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.of(p));
        when(engine.job(PUB)).thenReturn(Optional.of(publishJob(TASK, "API oficial")));
        when(engine.scheduled(PUB, TASK, null, null)).thenReturn("programada");

        handler(at(cutoffOf(p).minusSeconds(60)))
                .apply(job("a.jpg"), links(" a.jpg ", " " + ID_A + " "), JSON.readTree("{}"));

        verify(media).setUrl(PUB, "a.jpg", PublicLinkHandler.DRIVE_LINK + ID_A);
    }

    @Test
    void ifTheSecondLinkDoesNotServeNothingIsStored() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(media.byFileName("b.jpg")).thenReturn(Optional.of(item(PUB, "b.jpg")));
        when(host.problem(URI.create(PublicLinkHandler.DRIVE_LINK + ID_B))).thenReturn(Optional.of("no responde"));

        assertThatThrownBy(() -> handler(at(NOW)).apply(job("a.jpg", "b.jpg"), links("a.jpg", ID_A, "b.jpg", ID_B), JSON.readTree("{}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El enlace de b.jpg no sirve: no responde");
        verify(host).problem(URI.create(PublicLinkHandler.DRIVE_LINK + ID_A));
        verify(media, never()).setUrl(anyString(), anyString(), anyString());
    }

    @Test
    void ifThePublicationIsGoneWhenTheCutoffIsChecksTheLinksAreDiscardedAsLate() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.empty());
        when(engine.job(PUB)).thenReturn(Optional.of(publishJob(TASK, "API oficial")));

        String answer = handler(at(NOW)).apply(job("a.jpg"), links("a.jpg", ID_A), JSON.readTree("{}"));

        assertThat(answer).isEqualTo("Enlaces llegados tarde, pasado el corte previo: la publicación sigue por Publer");
        verify(engine).discardPublicMedia(PUB);
        verify(media, never()).setUrl(anyString(), anyString(), anyString());
    }

    @Test
    void aMissingPublicationHasNoDeadlineAndNothingToReportWhenItFails() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.of(item(PUB, "a.jpg")));
        when(queries.find(PUB)).thenReturn(Optional.empty());

        assertThat(handler(at(NOW)).deadline(job("a.jpg"))).isNull();
        handler(at(NOW)).onFailed(job("a.jpg"), "motivo");

        verifyNoInteractions(engine);
    }

    @Test
    void aFailedOrderWithoutKnownPublicationIsNotReported() {
        when(media.byFileName("a.jpg")).thenReturn(Optional.empty());

        handler(at(NOW)).onFailed(job("a.jpg"), "motivo");

        verifyNoInteractions(engine);
    }
}
