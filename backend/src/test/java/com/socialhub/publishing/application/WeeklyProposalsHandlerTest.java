package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.domain.PublicationStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class WeeklyProposalsHandlerTest {

    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final PublishingService service = mock(PublishingService.class);

    private static Instant madrid(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 11, day, hour, minute).atZone(MADRID).toInstant();
    }

    private WeeklyProposalsHandler at(Instant now) {
        return new WeeklyProposalsHandler(promotions, mock(PublishingQueriesService.class), service,
                com.socialhub.settings.FixedMargin.of(com.socialhub.settings.FixedMargin.SIX_HOURS), Clock.fixed(now, MADRID),
                mock(ExternalCalendarService.class), JSON);
    }

    private static AiJob job(List<String> inputs, Instant created) {
        return new AiJob("t1", AiRequestType.WEEKLY_PROPOSALS, "lit-1", "litoques", "Propuestas", "goal", inputs, created);
    }

    private static JsonNode proposals(String... items) {
        return JSON.readTree("{\"proposals\":[" + String.join(",", items) + "]}");
    }

    private static String p(String day, String time, String platform) {
        return "{\"scheduled_on\":\"" + day + "\",\"scheduled_time\":\"" + time + "\",\"platform\":\"" + platform
                + "\",\"type\":\"Reel\",\"title\":\"Una idea\"}";
    }

    /** Lunes 9 de nov, 10:00; semana del 9 al 15; la promoción va del 3 de nov al 13 de dic. */
    private WeeklyProposalsHandler monday() {
        when(promotions.datesOf("lit-1")).thenReturn(new PromotionQueries.Dates(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 12, 13)));
        return at(madrid(9, 10, 0));
    }

    private AiJob week9() { return job(List.of("2026-11-09"), madrid(8, 20, 42)); }

    @Test
    void anOrderWithoutDateStoresTheComingMondayWhenItIsCreated() {
        // Domingo 8 de nov a las 20:42
        var handler = at(madrid(8, 20, 42));
        assertThat(handler.completeInputs(List.of())).containsExactly("2026-11-09");
        assertThat(handler.completeInputs(List.of("2026-11-11"))).containsExactly("2026-11-11");
        assertThat(handler.completeInputs(List.of("algo"))).containsExactly("2026-11-09", "algo");
    }

    @Test
    void anOldOrderWithoutDateKeepsTheWeekOfItsCreationWhenTheResultIsReadOnMonday() {
        // Creado el domingo 8 a las 20:42, sin fecha; el resultado se lee el lunes 9: sigue siendo la semana del 9
        var handler = monday();
        AiJob old = job(List.of(), madrid(8, 20, 42));
        assertThat(handler.weekStart(old)).isEqualTo(LocalDate.of(2026, 11, 9));
        assertThat(handler.inputs(old)).containsEntry("week", java.util.Map.of("from", "2026-11-09", "to", "2026-11-15"));
        String text = handler.apply(old, proposals(p("2026-11-10", "19:00", "INSTAGRAM"), p("2026-11-12", "13:00", "tiktok")), JSON.createObjectNode());
        assertThat(text).startsWith("2 propuestas para revisar en Publicaciones").doesNotContain("descartada");
        verify(service, times(2)).create(eq("lit-1"), any(), eq(PublicationStatus.PROPOSAL));
    }

    @Test
    void anOldOrderWithoutDateTakesTheWeekOfItsLastSentFile(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        var handler = monday();
        java.nio.file.Path sent = tmp.resolve("t1-1.json");
        java.nio.file.Files.writeString(sent, "{\"inputs\":{\"week\":{\"from\":\"2026-11-02\",\"to\":\"2026-11-08\"}}}");
        // Creado el 8 (le tocaría el lunes 9), pero el archivo enviado decía la semana del 2: manda el archivo
        AiJob old = new AiJob("t1", AiRequestType.WEEKLY_PROPOSALS, "lit-1", "litoques", "Propuestas", "goal", List.of(),
                madrid(8, 20, 42), sent.toString());
        assertThat(handler.weekStart(old)).isEqualTo(LocalDate.of(2026, 11, 2));
        // Una fecha en los datos de entrada manda sobre el archivo
        AiJob dated = new AiJob("t1", AiRequestType.WEEKLY_PROPOSALS, "lit-1", "litoques", "Propuestas", "goal",
                List.of("2026-11-09"), madrid(8, 20, 42), sent.toString());
        assertThat(handler.weekStart(dated)).isEqualTo(LocalDate.of(2026, 11, 9));
        // Archivo que no existe, ilegible o sin semana: el lunes siguiente a la creación
        java.nio.file.Files.writeString(tmp.resolve("roto.json"), "no es json");
        java.nio.file.Files.writeString(tmp.resolve("sin-semana.json"), "{\"inputs\":{}}");
        for (String path : List.of(tmp.resolve("no-existe.json").toString(), tmp.resolve("roto.json").toString(),
                tmp.resolve("sin-semana.json").toString())) {
            AiJob job = new AiJob("t1", AiRequestType.WEEKLY_PROPOSALS, "lit-1", "litoques", "Propuestas", "goal", List.of(),
                    madrid(8, 20, 42), path);
            assertThat(handler.weekStart(job)).isEqualTo(LocalDate.of(2026, 11, 9));
        }
    }

    @Test
    void aBadProposalIsDroppedAndTheGoodOnesGoIn() {
        var handler = monday();
        String text = handler.apply(week9(), proposals(
                p("2026-11-10", "19:00", "INSTAGRAM"),
                p("2026-11-09", "11:00", "INSTAGRAM"),   // a menos de 6 h (ahora, 10:00)
                p("2026-11-08", "19:00", "INSTAGRAM"),   // fecha pasada (y fuera de la semana)
                p("2026-11-16", "19:00", "INSTAGRAM"),   // fuera de la semana
                p("2026-11-11", "19:00", "FACEBOOK"),    // red no válida
                p("2026-11-11", "25:00", "TIKTOK"),      // hora ilegible
                "{\"scheduled_on\":\"2026-11-11\",\"scheduled_time\":\"19:00\",\"platform\":\"TIKTOK\",\"type\":\"\",\"title\":\"x\"}",
                p("2026-11-14", "10:00", "TIKTOK")), JSON.createObjectNode());
        assertThat(text).startsWith("2 propuestas para revisar en Publicaciones · 6 descartadas: ")
                .contains("3 con fecha, hora, red, tipo o título no válidos")
                .contains("2 fuera de la semana")
                .contains("1 con fecha pasada o sin el margen mínimo de publicación");
        verify(service, times(2)).create(eq("lit-1"), any(), eq(PublicationStatus.PROPOSAL));
    }

    @Test
    void tikTokHasItsOwnMinimumLeadAndBothAreInTheInputs() {
        var handler = new WeeklyProposalsHandler(promotions, mock(PublishingQueriesService.class), service,
                com.socialhub.settings.FixedMargin.of(java.time.Duration.ofHours(6), java.time.Duration.ofHours(8)),
                Clock.fixed(madrid(9, 10, 0), MADRID), mock(ExternalCalendarService.class), JSON);
        when(promotions.datesOf("lit-1")).thenReturn(new PromotionQueries.Dates(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 12, 13)));
        // Ahora 10:00: a las 16:00 (6 h) entra Instagram; TikTok necesita 8 h (18:00): a las 17:59 no entra y a las 18:00 sí
        assertThat(handler.apply(week9(), proposals(p("2026-11-09", "16:00", "INSTAGRAM")), JSON.createObjectNode()))
                .startsWith("1 propuesta para revisar");
        assertThatThrownBy(() -> handler.apply(week9(), proposals(p("2026-11-09", "17:59", "TIKTOK")), JSON.createObjectNode()))
                .hasMessageContaining("1 descartada: 1 con fecha pasada o sin el margen mínimo de publicación");
        assertThat(handler.apply(week9(), proposals(p("2026-11-09", "18:00", "TIKTOK")), JSON.createObjectNode()))
                .startsWith("1 propuesta para revisar");
        var inputs = handler.inputs(week9());
        assertThat(inputs).containsEntry("min_publish_margin_minutes", 360L).containsEntry("tiktok_min_publish_margin_minutes", 480L);
    }

    @Test
    void sixHoursIsTheMinimumLead() {
        var handler = monday();
        // Exactamente a las 16:00 (ahora + 6 h) entra; un minuto antes no
        assertThat(handler.apply(week9(), proposals(p("2026-11-09", "16:00", "INSTAGRAM")), JSON.createObjectNode()))
                .startsWith("1 propuesta para revisar");
        assertThatThrownBy(() -> handler.apply(week9(), proposals(p("2026-11-09", "15:59", "INSTAGRAM")), JSON.createObjectNode()))
                .hasMessageContaining("1 descartada: 1 con fecha pasada o sin el margen mínimo de publicación");
    }

    @Test
    void proposalsOutsideThePromotionDatesAreDropped() {
        // Termina el 12 de nov
        when(promotions.datesOf("lit-1")).thenReturn(new PromotionQueries.Dates(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 12)));
        var handler = at(madrid(9, 10, 0));
        String text = handler.apply(week9(), proposals(
                p("2026-11-09", "19:00", "INSTAGRAM"),   // antes de empezar
                p("2026-11-10", "19:00", "INSTAGRAM"),   // primer día: entra
                p("2026-11-12", "19:00", "INSTAGRAM"),   // último día: entra
                p("2026-11-13", "19:00", "INSTAGRAM")), JSON.createObjectNode());
        assertThat(text).startsWith("2 propuestas para revisar en Publicaciones · 2 descartadas: 2 fuera de las fechas de la promoción");
    }

    @Test
    void aPromotionWithoutEndDateHasNoLimit() {
        when(promotions.datesOf("lit-1")).thenReturn(new PromotionQueries.Dates(LocalDate.of(2026, 11, 3), null));
        var handler = at(madrid(9, 10, 0));
        assertThat(handler.apply(week9(), proposals(p("2026-11-15", "19:00", "INSTAGRAM")), JSON.createObjectNode()))
                .startsWith("1 propuesta para revisar").doesNotContain("descartada");
    }

    @Test
    void ifNoneIsValidTheOrderFailsWithTheReasonsAndCreatesNothing() {
        var handler = monday();
        assertThatThrownBy(() -> handler.apply(week9(), proposals(p("2026-11-02", "19:00", "INSTAGRAM"), p("2026-11-16", "19:00", "TIKTOK")),
                JSON.createObjectNode()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Ninguna propuesta es válida · 2 descartadas: 2 fuera de la semana");
        verify(service, never()).create(any(), any(), any());
    }

    @Test
    void theMaximumAndTheMissingListStillFail() {
        var handler = monday();
        String[] many = new String[WeeklyProposalsHandler.MAX + 1];
        java.util.Arrays.fill(many, p("2026-11-10", "19:00", "INSTAGRAM"));
        assertThatThrownBy(() -> handler.apply(week9(), proposals(many), JSON.createObjectNode()))
                .hasMessageContaining("Demasiadas");
        assertThatThrownBy(() -> handler.apply(week9(), JSON.readTree("{}"), JSON.createObjectNode()))
                .hasMessageContaining("Faltan las propuestas");
    }

    @Test
    void anEmptyListIsValidAndCreatesNothing() {
        var handler = monday();
        assertThat(handler.apply(week9(), JSON.readTree("{\"proposals\":[],\"summary\":\"El domingo no toca publicar\"}"),
                JSON.createObjectNode())).isEqualTo("Sin propuestas: El domingo no toca publicar");
        assertThat(handler.apply(week9(), proposals(), JSON.createObjectNode())).isEqualTo("Sin propuestas: Claude no da el motivo");
    }

    @Test
    void aNonListFails() {
        var handler = monday();
        assertThatThrownBy(() -> handler.apply(week9(), JSON.readTree("{\"proposals\":\"nada\"}"), JSON.createObjectNode()))
                .hasMessageContaining("Faltan las propuestas");
        assertThatThrownBy(() -> handler.apply(week9(), JSON.readTree("{\"proposals\":{}}"), JSON.createObjectNode()))
                .hasMessageContaining("Faltan las propuestas");
    }

    @Test
    void anExtendedFirstWindowAcceptsTheDaysUpToItsEnd() {
        var handler = monday();
        AiJob extended = job(List.of("2026-11-09", "2026-11-18"), madrid(8, 20, 42));
        assertThat(handler.windowEnd(extended)).isEqualTo(LocalDate.of(2026, 11, 18));
        assertThat(handler.windowEnd(week9())).isEqualTo(LocalDate.of(2026, 11, 15));
        // El miércoles 18 de la semana siguiente entra; el jueves 19 ya queda fuera de la ventana
        String text = handler.apply(extended, proposals(p("2026-11-18", "19:00", "INSTAGRAM"), p("2026-11-19", "19:00", "INSTAGRAM")),
                JSON.createObjectNode());
        assertThat(text).contains("1 propuesta").contains("1 descartada").contains("fuera de la semana");
    }

    // ------------------------------------------------------------------ Ventana, datos de entrada y notas

    @Test
    void theThirdInputStartsTheWindowOnlyIfItIsADayInsideTheWeekAfterTheMonday() {
        var handler = monday();
        LocalDate monday = LocalDate.of(2026, 11, 9);
        // Con tres datos y el tercero dentro de la semana (martes a domingo), la ventana empieza ahí
        assertThat(handler.windowStart(job(List.of("2026-11-09", "2026-11-18", "2026-11-12"), madrid(8, 20, 42)))).isEqualTo(LocalDate.of(2026, 11, 12));
        assertThat(handler.windowStart(job(List.of("2026-11-09", "2026-11-18", "2026-11-15"), madrid(8, 20, 42)))).isEqualTo(LocalDate.of(2026, 11, 15));
        // El propio lunes, la semana anterior, la siguiente o algo que no es una fecha: el lunes
        for (String third : List.of("2026-11-09", "2026-11-08", "2026-11-16", "nada")) {
            assertThat(handler.windowStart(job(List.of("2026-11-09", "2026-11-18", third), madrid(8, 20, 42)))).as(third).isEqualTo(monday);
        }
        // Con menos de tres datos, también
        assertThat(handler.windowStart(job(List.of("2026-11-09", "2026-11-12"), madrid(8, 20, 42)))).isEqualTo(monday);
    }

    @Test
    void theInputsOfTheOrderCarryTheWindowThePlannedOnesAndWhatIsPlannedOutsideOnlyIfThereIsAny() {
        PublishingQueriesService queries = mock(PublishingQueriesService.class);
        ExternalCalendarService external = mock(ExternalCalendarService.class);
        var handler = new WeeklyProposalsHandler(promotions, queries, service,
                com.socialhub.settings.FixedMargin.of(com.socialhub.settings.FixedMargin.SIX_HOURS), Clock.fixed(madrid(9, 10, 0), MADRID), external, JSON);
        List<java.util.Map<String, Object>> planned = List.of(java.util.Map.of("id", "p1"));
        when(queries.forAi("lit-1", LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 15))).thenReturn(planned);
        when(external.forAi("lit-1", LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 15))).thenReturn(List.of());

        var without = handler.inputs(week9());
        assertThat(without).containsEntry("already_planned", planned).doesNotContainKey("planned_outside_socialhub");
        assertThat(without.get("expected_outputs").toString()).contains("máximo " + WeeklyProposalsHandler.MAX);

        List<java.util.Map<String, Object>> outside = List.of(java.util.Map.of("text", "fuera"));
        when(external.forAi("lit-1", LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 15))).thenReturn(outside);
        assertThat(handler.inputs(week9())).containsEntry("planned_outside_socialhub", outside);
    }

    @Test
    void exactlyTheMaximumNumberOfProposalsIsAccepted() {
        var handler = monday();
        String[] items = new String[WeeklyProposalsHandler.MAX];
        java.util.Arrays.fill(items, p("2026-11-10", "19:00", "INSTAGRAM"));

        assertThat(handler.apply(week9(), proposals(items), JSON.createObjectNode())).startsWith(WeeklyProposalsHandler.MAX + " propuestas");
    }

    @Test
    void aTitleOfTwoHundredCharactersIsValidAndOneOfTwoHundredAndOneIsNot() {
        var handler = monday();
        String ok = "a".repeat(200);
        String long201 = "a".repeat(201);

        assertThat(handler.apply(week9(), proposals(withTitle(ok)), JSON.createObjectNode())).startsWith("1 propuesta para revisar");
        assertThatThrownBy(() -> handler.apply(week9(), proposals(withTitle(long201)), JSON.createObjectNode()))
                .hasMessageContaining("1 con fecha, hora, red, tipo o título no válidos");
    }

    private static String withTitle(String title) {
        return "{\"scheduled_on\":\"2026-11-10\",\"scheduled_time\":\"19:00\",\"platform\":\"INSTAGRAM\",\"type\":\"Reel\",\"title\":\"" + title + "\"}";
    }

    private static String withNote(String type, String idea, String why) {
        StringBuilder sb = new StringBuilder("{\"scheduled_on\":\"2026-11-10\",\"scheduled_time\":\"19:00\",\"platform\":\"INSTAGRAM\",\"type\":\"")
                .append(type).append("\",\"title\":\"T\"");
        if (idea != null) sb.append(",\"idea\":\"").append(idea).append("\"");
        if (why != null) sb.append(",\"why\":\"").append(why).append("\"");
        return sb.append("}").toString();
    }

    private java.util.List<com.socialhub.publishing.domain.Publication.Details> created(String item) {
        org.mockito.Mockito.clearInvocations(service);
        var handler = monday();
        handler.apply(week9(), proposals(item), JSON.createObjectNode());
        var captor = org.mockito.ArgumentCaptor.forClass(com.socialhub.publishing.domain.Publication.Details.class);
        verify(service, times(1)).create(eq("lit-1"), captor.capture(), eq(PublicationStatus.PROPOSAL));
        return captor.getAllValues();
    }

    @Test
    void theNoteOfAProposalJoinsTheIdeaAndTheReasonAndStaysEmptyWithoutThem() {
        assertThat(created(withNote("Reel", "Un poema", "Es el cierre")).getFirst().note()).isEqualTo("Idea: Un poema · Por qué: Es el cierre");
    }

    @Test
    void theNoteWithOnlyTheIdeaOrOnlyTheReasonHasNoSeparator() {
        assertThat(created(withNote("Reel", "Un poema", null)).getFirst().note()).isEqualTo("Idea: Un poema");
    }

    @Test
    void theNoteWithOnlyTheReason() {
        assertThat(created(withNote("Reel", null, "Es el cierre")).getFirst().note()).isEqualTo("Por qué: Es el cierre");
    }

    @Test
    void withoutIdeaNorReasonThereIsNoNote() {
        assertThat(created(withNote("Reel", null, null)).getFirst().note()).isNull();
        assertThat(created(withNote("Reel", "   ", "  ")).getFirst().note()).isNull();
    }

    @Test
    void aVeryLongTypeAndANoteAreCutToTheirLimits() {
        var details = created(withNote("T".repeat(60), "i".repeat(3000), null)).getFirst();

        assertThat(details.type()).hasSize(40);
        assertThat(details.note()).hasSize(2000).startsWith("Idea: iii");
    }

    @Test
    void theSummaryOfClaudeIsAddedToTheResultOnlyIfItHasOne() {
        var handler = monday();
        String items = p("2026-11-10", "19:00", "INSTAGRAM");

        assertThat(handler.apply(week9(), JSON.readTree("{\"proposals\":[" + items + "],\"summary\":\"  Una semana tranquila \"}"), JSON.createObjectNode()))
                .isEqualTo("1 propuesta para revisar en Publicaciones · Una semana tranquila");
        assertThat(handler.apply(week9(), JSON.readTree("{\"proposals\":[" + items + "],\"summary\":\"   \"}"), JSON.createObjectNode()))
                .isEqualTo("1 propuesta para revisar en Publicaciones");
        assertThat(handler.apply(week9(), JSON.readTree("{\"proposals\":[" + items + "],\"summary\":5}"), JSON.createObjectNode()))
                .isEqualTo("1 propuesta para revisar en Publicaciones");
        assertThat(handler.apply(week9(), JSON.readTree("{\"proposals\":[" + items + "," + p("2026-11-02", "19:00", "INSTAGRAM") + "],\"summary\":\"Resumen\"}"),
                JSON.createObjectNode())).isEqualTo("1 propuesta para revisar en Publicaciones · 1 descartada: 1 fuera de la semana · Resumen");
    }
}
