package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.PublerAccountRepository;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFile;
import com.socialhub.publishing.domain.PublicationFileRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * «Comprobar publicación»: qué encargo se acepta, qué se le cuenta a Claude y cuándo se da por publicada. Sin Spring:
 * los puertos y el motor son mocks de Mockito.
 */
class PublishCheckHandlerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final String PUB = "pub-1";
    private static final String PROMO = "promo";
    private static final String TASK = "t1";

    private final PublishingQueriesService queries = mock(PublishingQueriesService.class);
    private final PublicationFileRepository files = mock(PublicationFileRepository.class);
    private final PublishingEngine engine = mock(PublishingEngine.class);
    private final PublerAccountRepository accounts = mock(PublerAccountRepository.class);
    private final PublishCheckHandler handler = new PublishCheckHandler(queries, files, engine, accounts);

    private static AiJob job(String... inputs) {
        return new AiJob(TASK, AiRequestType.PUBLISH_CHECK, PROMO, "marca", "Comprobar", "objetivo", List.of(inputs), NOW, null);
    }

    private static Publication publication(String id, String promotionId) {
        return Publication.builder().id(id).promotionId(promotionId).platform(Platform.INSTAGRAM).type("Post")
                .title("Título").scheduledOn(LocalDate.of(2026, 12, 10)).scheduledTime(LocalTime.of(10, 0))
                .status(PublicationStatus.IDEA).caption("Texto").hashtags("").build();
    }

    private static PublishJob publishJob(String route, String externalId) {
        return new PublishJob(PUB, PublishJob.Status.WORKING, 0, route, TASK, List.of(), externalId, null, null, 1, null,
                null, null, null, List.of(), NOW, NOW, 0);
    }

    private static JsonNode outputs(String json) {
        return JSON.readTree(json);
    }

    @SuppressWarnings("unchecked")
    private static List<String> how(Map<String, Object> m) {
        return (List<String>) m.get("how");
    }

    private static JsonNode none() {
        return JSON.readTree("{}");
    }

    // ------------------------------------------------------------------ Tipo y validación del encargo

    @Test
    void itHandlesPublishChecks() {
        assertThat(handler.type()).isEqualTo(AiRequestType.PUBLISH_CHECK);
    }

    @Test
    void anOrderWithOnePublicationOfThePromotionIsAccepted() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));

        assertThatCode(() -> handler.validateOrder(PROMO, List.of(PUB))).doesNotThrowAnyException();
    }

    @Test
    void anOrderWithoutOrWithSeveralPublicationsIsRefused() {
        when(queries.find(anyString())).thenReturn(Optional.of(publication(PUB, PROMO)));

        assertThatThrownBy(() -> handler.validateOrder(PROMO, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El encargo lleva una publicación de la promoción");
        assertThatThrownBy(() -> handler.validateOrder(PROMO, List.of(PUB, "pub-2")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El encargo lleva una publicación de la promoción");
    }

    @Test
    void anUnknownPublicationIsRefused() {
        when(queries.find(PUB)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> handler.validateOrder(PROMO, List.of(PUB)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El encargo lleva una publicación de la promoción");
    }

    @Test
    void aPublicationOfAnotherPromotionIsRefused() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, "otra")));

        assertThatThrownBy(() -> handler.validateOrder(PROMO, List.of(PUB)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El encargo lleva una publicación de la promoción");
    }

    // ------------------------------------------------------------------ Lo que se le cuenta a Claude

    @Test
    void theInputsCarryThePublicationTheRouteTheAccountAndTheInstructions() {
        Publication p = publication(PUB, PROMO);
        when(queries.find(PUB)).thenReturn(Optional.of(p));
        when(files.files(PUB)).thenReturn(List.of(new PublicationFile("/a/uno.jpg", PublicationFile.Origin.SPEC, NOW)));
        when(engine.job(PUB)).thenReturn(Optional.of(publishJob("publer", "ext-9")));
        when(accounts.account("marca", Platform.INSTAGRAM)).thenReturn(Optional.of("Mi cuenta"));

        Map<String, Object> m = handler.inputs(job(PUB));

        assertThat(m).containsKeys("publication", "route", "external_id", "publer_account", "how", "expected_outputs");
        assertThat(m).containsEntry("route", "publer").containsEntry("external_id", "ext-9")
                .containsEntry("publer_account", "Mi cuenta")
                .containsEntry("expected_outputs", "published (true/false), url, external_id, note, summary");
        assertThat(m.get("publication")).isEqualTo(PublerScheduleHandler.publication(p, files));
        assertThat(m.keySet()).containsExactly("publication", "route", "external_id", "publer_account", "how", "expected_outputs");
        assertThat(how(m)).containsExactly(
                "Mira en Publer (publicadas), en la cuenta «Mi cuenta» de Publer, y en el perfil de INSTAGRAM de la marca si la publicación ya está publicada.",
                "Solo cuenta como publicada si la ves: deja su enlace («url») y, si se ve, su identificador. No supongas nada.",
                "Si no la encuentras, devuelve published false y explica en «note» qué has mirado.");
    }

    @Test
    void withoutAJobOrAccountTheInputsLeaveThoseOut() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));
        when(files.files(PUB)).thenReturn(List.of());
        when(engine.job(PUB)).thenReturn(Optional.empty());
        when(accounts.account("marca", Platform.INSTAGRAM)).thenReturn(Optional.empty());

        Map<String, Object> m = handler.inputs(job(PUB));

        assertThat(m).doesNotContainKeys("route", "external_id");
        assertThat(m).containsKey("publer_account");
        assertThat(m.get("publer_account")).isNull();
        assertThat(how(m).getFirst())
                .isEqualTo("Mira en Publer (publicadas) y en el perfil de INSTAGRAM de la marca si la publicación ya está publicada.");
    }

    @Test
    void aJobWithoutRouteOrExternalIdLeavesThemOut() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));
        when(files.files(PUB)).thenReturn(List.of());
        when(engine.job(PUB)).thenReturn(Optional.of(publishJob(null, null)));
        when(accounts.account(anyString(), any())).thenReturn(Optional.empty());

        assertThat(handler.inputs(job(PUB))).doesNotContainKeys("route", "external_id");
    }

    @Test
    void aJobWithOnlyARouteLeavesTheExternalIdOut() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));
        when(files.files(PUB)).thenReturn(List.of());
        when(engine.job(PUB)).thenReturn(Optional.of(publishJob("instagram", null)));
        when(accounts.account(anyString(), any())).thenReturn(Optional.empty());

        Map<String, Object> m = handler.inputs(job(PUB));

        assertThat(m).containsEntry("route", "instagram").doesNotContainKey("external_id");
    }

    @Test
    void aJobWithOnlyAnExternalIdLeavesTheRouteOut() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));
        when(files.files(PUB)).thenReturn(List.of());
        when(engine.job(PUB)).thenReturn(Optional.of(publishJob(null, "ext-1")));
        when(accounts.account(anyString(), any())).thenReturn(Optional.empty());

        Map<String, Object> m = handler.inputs(job(PUB));

        assertThat(m).containsEntry("external_id", "ext-1").doesNotContainKey("route");
    }

    // ------------------------------------------------------------------ Aplicar el resultado

    @Test
    void aPublicationThatIsNoLongerThereFailsTheResult() {
        when(queries.find(PUB)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> handler.apply(job(PUB), outputs("{\"published\":true,\"url\":\"https://x.es/p\"}"), none()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Ya no existe la publicación " + PUB);
        verify(engine, never()).checked(anyString(), anyString(), anyBoolean(), any(), any(), anyString());
    }

    @Test
    void publishedMustBeABoolean() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));

        for (String bad : List.of("{}", "{\"published\":\"true\"}", "{\"published\":1}", "{\"published\":null}")) {
            assertThatThrownBy(() -> handler.apply(job(PUB), outputs(bad), none()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Falta «outputs.published» (true o false)");
        }
        verify(engine, never()).checked(anyString(), anyString(), anyBoolean(), any(), any(), anyString());
    }

    @Test
    void publishedNeedsALinkOrAnIdentifier() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));

        for (String bad : List.of("{\"published\":true}", "{\"published\":true,\"url\":\"  \",\"external_id\":\" \"}")) {
            assertThatThrownBy(() -> handler.apply(job(PUB), outputs(bad), none()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Para darla por publicada hace falta el enlace o el identificador");
        }
        verify(engine, never()).checked(anyString(), anyString(), anyBoolean(), any(), any(), anyString());
    }

    @Test
    void anIdentifierAloneIsEnoughToBePublished() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));
        when(engine.checked(PUB, TASK, true, "ig-1", null, "")).thenReturn("Publicada");

        String summary = handler.apply(job(PUB), outputs("{\"published\":true,\"external_id\":\" ig-1 \"}"), none());

        assertThat(summary).isEqualTo("Publicada");
        verify(engine).checked(PUB, TASK, true, "ig-1", null, "");
    }

    @Test
    void aLinkAloneIsEnoughToBePublished() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));
        when(engine.checked(PUB, TASK, true, null, "https://instagram.com/p/x", "vista")).thenReturn("ok");

        String summary = handler.apply(job(PUB),
                outputs("{\"published\":true,\"url\":\" https://instagram.com/p/x \",\"note\":\" vista \"}"), none());

        assertThat(summary).isEqualTo("ok");
        verify(engine).checked(PUB, TASK, true, null, "https://instagram.com/p/x", "vista");
    }

    @Test
    void aLinkThatIsNotHttpsIsRefusedEvenIfNotPublished() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));

        assertThatThrownBy(() -> handler.apply(job(PUB), outputs("{\"published\":true,\"url\":\"http://x.es/p\"}"), none()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("El enlace no es https: http://x.es/p");
        assertThatThrownBy(() -> handler.apply(job(PUB), outputs("{\"published\":false,\"url\":\"x.es/p\"}"), none()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("El enlace no es https: x.es/p");
        verify(engine, never()).checked(anyString(), anyString(), anyBoolean(), any(), any(), anyString());
    }

    @Test
    void notPublishedNeedsNoLinkAndPassesTheNote() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));
        when(engine.checked(PUB, TASK, false, null, null, "No aparece")).thenReturn("Sigue pendiente");

        String summary = handler.apply(job(PUB), outputs("{\"published\":false,\"note\":\"No aparece\"}"), none());

        assertThat(summary).isEqualTo("Sigue pendiente");
        verify(engine).checked(PUB, TASK, false, null, null, "No aparece");
    }

    @Test
    void notPublishedKeepsALinkItWasGiven() {
        when(queries.find(PUB)).thenReturn(Optional.of(publication(PUB, PROMO)));
        when(engine.checked(PUB, TASK, false, "ext", "https://x.es/p", "")).thenReturn("hecho");

        handler.apply(job(PUB), outputs("{\"published\":false,\"url\":\"https://x.es/p\",\"external_id\":\"ext\"}"), none());

        verify(engine).checked(PUB, TASK, false, "ext", "https://x.es/p", "");
    }

    // ------------------------------------------------------------------ Cuando el encargo falla

    @Test
    void aFailedOrderTellsTheEngine() {
        handler.onFailed(job(PUB), "Claude no pudo");

        verify(engine).routeFailed(PUB, TASK, "Claude no pudo");
    }
}
