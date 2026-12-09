package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.domain.ExternalCalendarItem;
import com.socialhub.publishing.domain.ExternalCalendarSource;
import com.socialhub.publishing.domain.ExternalCalendarStatus;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.PublerAccountRepository;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** «Leer calendario»: qué se le pide a Claude, cómo se leen sus elementos y qué se rechaza. Sin Spring. */
class CalendarReadHandlerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 9);

    private final PublishingQueriesService queries = mock(PublishingQueriesService.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final ExternalCalendarService calendar = mock(ExternalCalendarService.class);
    private final PublerAccountRepository accounts = mock(PublerAccountRepository.class);
    private final CalendarReadHandler handler = new CalendarReadHandler(queries, promotions, calendar, accounts);

    @BeforeEach
    void theBrandHasOnePromotionWithOnePublicationOfOurs() {
        when(promotions.brandOf("promo")).thenReturn("marca");
        when(promotions.promotionIdsOf("marca")).thenReturn(List.of("promo"));
        when(promotions.handleOf("marca")).thenReturn("@marca");
        givenOurPublications(publication("p1", "Texto"));
    }

    private void givenOurPublications(Publication... publications) {
        when(queries.between("promo", DAY.minusDays(14), DAY.plusDays(14))).thenReturn(List.of(publications));
    }

    private static AiJob job(String day) {
        return new AiJob("t1", AiRequestType.CALENDAR_READ, "promo", "marca", "Calendario", "objetivo", List.of(day), NOW, null);
    }

    private static Publication publication(String id, String caption) {
        return publication(id, "promo", caption);
    }

    private static Publication publication(String id, String promotionId, String caption) {
        return Publication.builder().id(id).promotionId(promotionId).platform(Platform.INSTAGRAM).type("Reel")
                .title("Poema").scheduledOn(LocalDate.of(2026, 12, 9)).scheduledTime(LocalTime.of(10, 0))
                .status(PublicationStatus.SCHEDULED).caption(caption).hashtags("#a").build();
    }

    private static JsonNode read(String json) {
        return JSON.readTree(json);
    }

    private void refused(String items, String message) {
        assertThatThrownBy(() -> handler.apply(job("2026-12-09"), read("{\"items\":[" + items + "]}"), read("{}")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(message);
        verifyNoInteractions(calendar);
    }

    @Test
    void anOrderCarriesOneDay() {
        assertThatThrownBy(() -> handler.validateOrder("promo", List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("El encargo lleva el día (aaaa-mm-dd)");
        assertThatThrownBy(() -> handler.validateOrder("promo", List.of("2026-12-09", "2026-12-10")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("El encargo lleva el día (aaaa-mm-dd)");
    }

    @Test
    void theDayMustBeADate() {
        assertThatThrownBy(() -> handler.validateOrder("promo", List.of("mañana")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Día no válido: mañana");
        assertThatCode(() -> handler.validateOrder("promo", List.of(" 2026-12-09 "))).doesNotThrowAnyException();
    }

    @Test
    @SuppressWarnings("unchecked")
    void theInputsCarryTheBrandTheWindowsAndWhatIsAlreadyOurs() {
        when(accounts.accounts("marca")).thenReturn(Map.of(Platform.INSTAGRAM, "@marca_ig"));

        Map<String, Object> inputs = handler.inputs(job("2026-12-09"));

        assertThat(inputs.get("brand")).isEqualTo(Map.of("id", "marca", "handle", "@marca"));
        assertThat(inputs.get("publer_accounts")).isEqualTo(Map.of("INSTAGRAM", "@marca_ig"));
        Instant[] publer = ExternalCalendarService.publerWindow(DAY);
        Instant[] network = ExternalCalendarService.networkWindow(DAY);
        assertThat(inputs.get("publer_window")).isEqualTo(Map.of("from", publer[0].toString(), "to", publer[1].toString()));
        assertThat(inputs.get("network_window")).isEqualTo(Map.of("from", network[0].toString(), "to", network[1].toString()));
        assertThat((List<Map<String, Object>>) inputs.get("socialhub_publications"))
                .extracting(m -> m.get("id")).containsExactly("p1");
        assertThat((List<String>) inputs.get("how")).hasSize(4)
                .anySatisfy(step -> assertThat(step).contains("Solo lectura", "no publiques", "No inicies sesión por Raúl"));
        assertThat((String) inputs.get("expected_outputs")).contains("items:");
    }

    @Test
    @SuppressWarnings("unchecked")
    void theCaptionsOfOurPublicationsAreCutAt120Characters() {
        givenOurPublications(publication("p1", "x".repeat(120)), publication("p2", "y".repeat(121)));

        List<Map<String, Object>> ours =
                (List<Map<String, Object>>) handler.inputs(job("2026-12-09")).get("socialhub_publications");

        assertThat(ours.get(0)).containsEntry("text", "x".repeat(120));
        assertThat(ours.get(1)).containsEntry("text", "y".repeat(120) + "…");
    }

    @Test
    void itemsAreReadAndSplitBetweenPublerAndTheNetwork() {
        var outputs = read("""
                {"items":[
                  {"source":"publer","platform":"instagram","at":"2026-12-10T10:00:00+01:00","status":"scheduled",
                   "text":" Hola ","url":"https://ig.example/p1","external_id":"ext1","publication_id":"p1"},
                  {"source":"Network","platform":"TIKTOK","at":"2026-12-09T18:00:00Z","status":"Published",
                   "text":null,"publication_id":"otra"},
                  {"source":"tiktok","platform":"TIKTOK","at":"2026-12-09T19:00:00Z","status":"failed","text":"   "}],
                 "summary":" Tres "}""");

        String result = handler.apply(job("2026-12-09"), outputs, read("{}"));

        assertThat(result).isEqualTo("Calendario leído: 1 en Publer y 2 publicadas en la red · Tres");
        verify(calendar).applyRead("promo", DAY,
                List.of(new ExternalCalendarItem(ExternalCalendarSource.PUBLER, Platform.INSTAGRAM,
                        Instant.parse("2026-12-10T09:00:00Z"), ExternalCalendarStatus.SCHEDULED,
                        "Hola", "https://ig.example/p1", "ext1", "p1")),
                List.of(new ExternalCalendarItem(ExternalCalendarSource.NETWORK, Platform.TIKTOK,
                                Instant.parse("2026-12-09T18:00:00Z"), ExternalCalendarStatus.PUBLISHED, null, null, null, null),
                        new ExternalCalendarItem(ExternalCalendarSource.NETWORK, Platform.TIKTOK,
                                Instant.parse("2026-12-09T19:00:00Z"), ExternalCalendarStatus.FAILED, null, null, null, null)));
    }

    @Test
    void aTextOfAnItemIsCutAt500Characters() {
        var outputs = read("{\"items\":["
                + "{\"source\":\"publer\",\"platform\":\"INSTAGRAM\",\"at\":\"2026-12-10T10:00:00Z\",\"status\":\"scheduled\",\"text\":\""
                + "t".repeat(500) + "\"},"
                + "{\"source\":\"publer\",\"platform\":\"INSTAGRAM\",\"at\":\"2026-12-10T11:00:00Z\",\"status\":\"scheduled\",\"text\":\""
                + "u".repeat(501) + "\"}]}");

        handler.apply(job("2026-12-09"), outputs, read("{}"));

        verify(calendar).applyRead(eq("promo"), eq(DAY), argThat((List<ExternalCalendarItem> publer) ->
                publer.size() == 2
                        && publer.get(0).text().equals("t".repeat(500))
                        && publer.get(1).text().equals("u".repeat(500) + "…")), eq(List.of()));
    }

    @Test
    void anEmptyReadSaysSo() {
        assertThat(handler.apply(job("2026-12-09"), read("{\"items\":[]}"), read("{}")))
                .isEqualTo("Calendario leído: 0 en Publer y 0 publicadas en la red");
        verify(calendar).applyRead("promo", DAY, List.of(), List.of());
    }

    @Test
    void threeHundredItemsAreTheMostAccepted() {
        String items = IntStream.range(0, CalendarReadHandler.MAX_ITEMS)
                .mapToObj(i -> "{\"source\":\"publer\",\"platform\":\"INSTAGRAM\",\"at\":\"2026-12-10T10:00:00Z\",\"status\":\"scheduled\"}")
                .collect(Collectors.joining(","));

        assertThat(handler.apply(job("2026-12-09"), read("{\"items\":[" + items + "]}"), read("{}")))
                .isEqualTo("Calendario leído: 300 en Publer y 0 publicadas en la red");
    }

    @Test
    void theItemsMustBeAListAndNotTooLong() {
        assertThatThrownBy(() -> handler.apply(job("2026-12-09"), read("{}"), read("{}")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Falta «outputs.items» (una lista, vacía si no hay nada)");
        String tooMany = IntStream.rangeClosed(1, CalendarReadHandler.MAX_ITEMS + 1)
                .mapToObj(i -> "{}").collect(Collectors.joining(","));
        refused(tooMany, "Demasiados elementos (máximo 300)");
    }

    @Test
    void anItemWithAnUnknownSourceIsRefusedWithItsNumber() {
        refused("{\"source\":\"x\",\"platform\":\"INSTAGRAM\",\"at\":\"2026-12-10T10:00:00Z\",\"status\":\"scheduled\"}",
                "Elemento 1: «source» tiene que ser publer o network");
        refused("{\"source\":\"publer\",\"platform\":\"INSTAGRAM\",\"at\":\"2026-12-10T10:00:00Z\",\"status\":\"scheduled\"},"
                + "{\"source\":\"x\",\"platform\":\"INSTAGRAM\",\"at\":\"2026-12-10T10:00:00Z\",\"status\":\"scheduled\"}",
                "Elemento 2: «source» tiene que ser publer o network");
    }

    @Test
    void theRestOfTheFieldsAreCheckedToo() {
        refused("{\"source\":\"publer\",\"platform\":\"X\",\"at\":\"2026-12-10T10:00:00Z\",\"status\":\"scheduled\"}",
                "Elemento 1: «platform» tiene que ser INSTAGRAM o TIKTOK");
        refused("{\"source\":\"publer\",\"platform\":\"INSTAGRAM\",\"at\":\"mañana\",\"status\":\"scheduled\"}",
                "Elemento 1: «at» no es una fecha ISO 8601 con zona");
        refused("{\"source\":\"publer\",\"platform\":\"INSTAGRAM\",\"at\":\"2026-12-10T10:00:00Z\",\"status\":\"x\"}",
                "Elemento 1: «status» tiene que ser scheduled, published o failed");
        refused("{\"source\":\"publer\",\"platform\":\"INSTAGRAM\",\"at\":\"2026-12-10T10:00:00Z\",\"status\":\"scheduled\","
                + "\"url\":\"http://x\"}", "Elemento 1: el enlace no es https");
    }

    @Test
    @SuppressWarnings("unchecked")
    void ourPublicationsCarryTheirMadridTimeAndDetails() {
        List<Map<String, Object>> ours =
                (List<Map<String, Object>>) handler.inputs(job("2026-12-09")).get("socialhub_publications");

        assertThat(ours.get(0)).containsEntry("id", "p1").containsEntry("platform", "INSTAGRAM")
                .containsEntry("at", "2026-12-09T10:00+01:00").containsEntry("title", "Poema")
                .containsEntry("status", "SCHEDULED");
    }

    @Test
    @SuppressWarnings("unchecked")
    void ourPublicationsOfEveryPromotionOfTheBrandCount() {
        when(promotions.promotionIdsOf("marca")).thenReturn(List.of("promo", "otra"));
        when(queries.between("otra", DAY.minusDays(14), DAY.plusDays(14)))
                .thenReturn(List.of(publication("p2", "otra", "Texto")));

        List<Map<String, Object>> ours =
                (List<Map<String, Object>>) handler.inputs(job("2026-12-09")).get("socialhub_publications");
        assertThat(ours).extracting(m -> m.get("id")).containsExactly("p1", "p2");

        handler.apply(job("2026-12-09"), read("{\"items\":[{\"source\":\"publer\",\"platform\":\"INSTAGRAM\","
                + "\"at\":\"2026-12-10T10:00:00Z\",\"status\":\"scheduled\",\"publication_id\":\"p2\"}]}"), read("{}"));
        verify(calendar).applyRead("promo", DAY, List.of(new ExternalCalendarItem(ExternalCalendarSource.PUBLER,
                Platform.INSTAGRAM, Instant.parse("2026-12-10T10:00:00Z"), ExternalCalendarStatus.SCHEDULED,
                null, null, null, "p2")), List.of());
    }

    @Test
    void theSourceInstagramIsTheNetworkToo() {
        handler.apply(job("2026-12-09"), read("{\"items\":[{\"source\":\"instagram\",\"platform\":\"INSTAGRAM\","
                + "\"at\":\"2026-12-09T18:00:00Z\",\"status\":\"published\"}]}"), read("{}"));

        verify(calendar).applyRead("promo", DAY, List.of(), List.of(new ExternalCalendarItem(ExternalCalendarSource.NETWORK,
                Platform.INSTAGRAM, Instant.parse("2026-12-09T18:00:00Z"), ExternalCalendarStatus.PUBLISHED,
                null, null, null, null)));
    }

    @Test
    void aFailedReadIsReportedToTheCalendar() {
        handler.onFailed(job("2026-12-09"), "Chrome no responde");

        verify(calendar).readFailed("promo", "Chrome no responde");
    }
}
