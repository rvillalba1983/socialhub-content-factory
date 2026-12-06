package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiOrders;
import com.socialhub.ai.domain.AiJob;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.PublerAccountRepository;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationFile;
import com.socialhub.publishing.domain.PublicationFileRepository;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.publishing.domain.PublishJobRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * «Cancelar en Publer» (decisión 66): el tipo de encargo, cuándo se crea (solo si la publicación llegó a programarse en Publer, y
 * uno solo vivo), qué datos lleva y qué hace SocialHub con cada resultado.
 */
class PublerCancelTest {

    static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    static final LocalDate DAY = LocalDate.now(MADRID).plusDays(20);
    static final Instant NOW = Instant.now();
    static final String ACCOUNT = "El DeLito";
    private final JsonMapper json = JsonMapper.builder().build();

    private final AiOrders orders = mock(AiOrders.class);
    private final PublerAccountRepository accounts = mock(PublerAccountRepository.class);
    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final PublishingQueriesService queries = mock(PublishingQueriesService.class);
    private final PublicationFileRepository files = mock(PublicationFileRepository.class);
    private final PublishingEngine engine = mock(PublishingEngine.class);
    private final com.socialhub.settings.PublishSettings settings = mock(com.socialhub.settings.PublishSettings.class);

    @BeforeEach
    void theBrandHasItsAccount() {
        when(promotions.brandOf("promo")).thenReturn("el-delito");
        when(accounts.account("el-delito", Platform.INSTAGRAM)).thenReturn(Optional.of(ACCOUNT));
        when(orders.submitInternal(anyString(), eq(AiRequestType.PUBLER_CANCEL), anyString(), anyString(), anyList())).thenReturn("cancel-1");
    }

    private Publication publication(String caption) {
        var p = Publication.builder().id("p1").promotionId("promo").platform(Platform.INSTAGRAM).type("Carrusel").title("Título de trabajo")
                .scheduledOn(DAY).scheduledTime(LocalTime.of(19, 0)).status(PublicationStatus.CANCELLED)
                .caption(caption).hashtags("#poesia").note("nota interna").build();
        when(queries.find("p1")).thenReturn(Optional.of(p));
        when(files.files("p1")).thenReturn(List.of(new PublicationFile("G:\\DeLito\\aprobados\\diapo 1.png", PublicationFile.Origin.MANUAL, NOW),
                new PublicationFile("/mnt/g/diapo 2.png", PublicationFile.Origin.MANUAL, NOW)));
        return p;
    }

    private PublerRoute route() {
        var capacity = new PublerCapacity(mock(PublishJobRepository.class), mock(PublicationRepository.class), promotions, accounts, 10);
        return new PublerRoute(orders, accounts, capacity, promotions, settings, Clock.fixed(NOW, ZoneId.of("UTC")));
    }

    private PublerCancelHandler handler() { return new PublerCancelHandler(queries, files, engine, accounts); }

    private AiJob job() {
        return new AiJob("cancel-1", AiRequestType.PUBLER_CANCEL, "promo", "el-delito", "Cancelar", "x", List.of("p1"), NOW);
    }

    private PublishJob scheduledJob() {
        return new PublishJob("p1", PublishJob.Status.SCHEDULED, 0, "Publer", null, List.of(), "pub-1", null, null, 1, null, null, null, null,
                List.of(), NOW, NOW, 0);
    }

    // ------------------------------------------------------------------ El tipo

    @Test
    void theTypeSitsInTheSameStationAndRunsOnThePcButIsNotAutomatic() {
        var type = AiRequestType.PUBLER_CANCEL;
        assertThat(type.contractType()).isEqualTo("socialhub.publer-cancel");
        assertThat(type.label()).isEqualTo("Cancelar en Publer");
        assertThat(type.stationId()).isEqualTo(AiRequestType.PUBLER_SCHEDULE.stationId());
        assertThat(type.onPc()).isEqualTo(AiRequestType.PUBLER_SCHEDULE.onPc()).isTrue();
        assertThat(type.automatic()).isFalse();
        assertThat(type.taskType()).isEqualTo("AI_PUBLER_CANCEL");
        assertThat(AiRequestType.ofTaskType("AI_PUBLER_CANCEL")).contains(type);
        // El título de trabajo no se esconde (no se escribe nada en la red) y si Claude pide ayuda, el módulo se entera
        assertThat(type.hidesWorkTitle()).isFalse();
        assertThat(type.reportsHelp()).isTrue();
        assertThat(AiRequestType.PUBLER_SCHEDULE.reportsHelp()).isTrue();
        assertThat(AiRequestType.RESEARCH.reportsHelp()).isFalse();
    }

    // ------------------------------------------------------------------ Cuándo se crea

    @Test
    void removingFromPublerDoesNotUseUpTheDailyLimit() {
        // Quitar una publicación que ya no se quiere no se deja para el día siguiente (decisión 78)
        assertThat(AiRequestType.PUBLER_CANCEL.countsInDailyLimit()).isFalse();
        assertThat(AiRequestType.PUBLER_SCHEDULE.countsInDailyLimit()).isFalse();
        assertThat(AiRequestType.WEEKLY_SPEC.countsInDailyLimit()).isTrue();
    }

    @Test
    void requestingTheRemovalCreatesOneOrderForThePublicationAfterWithdrawingTheOpenOnes() {
        var p = publication("Texto");
        var inOrder = org.mockito.Mockito.inOrder(orders);

        assertThat(route().requestRemoval(p, scheduledJob())).isTrue();

        inOrder.verify(orders).supersede("promo", AiRequestType.PUBLER_CANCEL, "p1", null, AiOrders.REPLACED);
        inOrder.verify(orders).submitInternal(eq("promo"), eq(AiRequestType.PUBLER_CANCEL), anyString(), anyString(), eq(List.of("p1")));
        verify(orders, never()).submitInternal(any(), eq(AiRequestType.PUBLER_SCHEDULE), any(), any(), any());
    }

    @Test
    void withoutThePublerAccountNothingIsCreatedAndItIsLeftToDoByHand() {
        when(accounts.account("el-delito", Platform.INSTAGRAM)).thenReturn(Optional.empty());

        assertThat(route().requestRemoval(publication("Texto"), scheduledJob())).isFalse();

        verify(orders, never()).submitInternal(any(), any(), any(), any(), any());
    }

    @Test
    void theOtherRoutesDoNotCreateAnyOrder() {
        // Por defecto una vía no sabe pedir el borrado: se queda el aviso «bórrala allí a mano»
        PublishRoute other = mock(PublishRoute.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        assertThat(other.requestRemoval(publication("Texto"), scheduledJob())).isFalse();
    }

    // ------------------------------------------------------------------ Lo que lleva el encargo

    @Test
    @SuppressWarnings("unchecked")
    void theOrderCarriesTheSearchKeysAndTheFixedRulesForClaude() {
        publication("x".repeat(300));

        var inputs = handler().inputs(job());

        var p = (java.util.Map<String, Object>) inputs.get("publication");
        assertThat(p.get("id")).isEqualTo("p1");
        assertThat(p.get("platform")).isEqualTo("INSTAGRAM");
        Instant at = DAY.atTime(19, 0).atZone(MADRID).toInstant();
        assertThat(Instant.parse(p.get("scheduled_at").toString())).isEqualTo(at);
        assertThat(p.get("scheduled_at").toString()).endsWith("Z");
        assertThat(p.get("scheduled_at_madrid").toString()).startsWith(DAY + "T19:00").matches(".*\\+0[12]:00$");
        assertThat(p.get("text_start").toString()).hasSize(PublerCancelHandler.TEXT_START);
        assertThat(p.get("files")).isEqualTo(List.of("diapo 1.png", "diapo 2.png"));
        assertThat(inputs.get("publer_account")).isEqualTo(ACCOUNT);
        var search = (java.util.Map<String, Object>) inputs.get("search");
        assertThat(search).containsEntry("account", ACCOUNT).containsEntry("tolerance_minutes", 1L)
                .containsEntry("time_utc", p.get("scheduled_at")).containsEntry("text_start", p.get("text_start"));
        String how = String.join("\n", (List<String>) inputs.get("how"));
        assertThat(how).contains("BORRA solo esa entrada").contains("±1 min").contains("needs_human").contains("NO la borres")
                .contains("deleted: false, found: false").contains("Nunca programes ni publiques").contains("ninguna otra entrada ni ninguna red");
        // Ni el título de trabajo ni la nota interna: no se escribe nada
        assertThat(json.writeValueAsString(inputs)).doesNotContain("Título de trabajo").doesNotContain("nota interna");
        assertThat(inputs.get("expected_outputs").toString()).contains("deleted").contains("found").contains("published").contains("summary");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aShortTextTravelsWhole() {
        publication("Un verso");
        var p = (java.util.Map<String, Object>) handler().inputs(job()).get("publication");
        assertThat(p.get("text_start")).isEqualTo("Un verso");
    }

    @Test
    void withoutTheAccountClaudeIsToldNotToDeleteAnything() {
        publication("Texto");
        when(accounts.account("el-delito", Platform.INSTAGRAM)).thenReturn(Optional.empty());
        @SuppressWarnings("unchecked") var how = (List<String>) handler().inputs(job()).get("how");
        assertThat(how).singleElement().asString().contains("no borres nada").contains("failed");
    }

    @Test
    void theOrderIsNotSentIfThePublicationNoLongerExistsAndItsDeadlineIsItsTime() {
        publication("Texto");
        assertThat(handler().obsolete(job())).isFalse();
        assertThat(handler().deadline(job())).isEqualTo(DAY.atTime(19, 0).atZone(MADRID).toInstant());
        when(queries.find("p1")).thenReturn(Optional.empty());
        assertThat(handler().obsolete(job())).isTrue();
        assertThatThrownBy(() -> handler().validateOrder("promo", List.of("p1"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anOrderCoversOnlyOnePublicationOfItsPromotion() {
        publication("Texto");
        // La publicación es de «promo»: el encargo vale para esa promoción...
        assertThatCode(() -> handler().validateOrder("promo", List.of("p1"))).doesNotThrowAnyException();
        // ...y no para otra, ni con más de una publicación
        assertThatThrownBy(() -> handler().validateOrder("otra", List.of("p1"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> handler().validateOrder("promo", List.of("p1", "p2"))).isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ El resultado

    private String apply(String outputs) {
        publication("Texto");
        JsonNode node = json.readTree(outputs);
        return handler().apply(job(), node, json.readTree("{\"outputs\":" + outputs + "}"));
    }

    @Test
    void deletedLeavesThePublicationCancelledInPubler() {
        when(engine.removedInPubler("p1")).thenReturn("Borrada en Publer por Claude");
        assertThat(apply("{\"deleted\":true,\"found\":true,\"published\":false,\"summary\":\"ok\"}")).isEqualTo("Borrada en Publer por Claude");
        verify(engine, never()).removalFailed(any(), any());
        verify(engine, never()).notFoundInPubler(any());
    }

    @Test
    void notFoundWarnsToCheckItByHand() {
        when(engine.notFoundInPubler("p1")).thenReturn("No aparece en Publer: revísalo a mano");
        assertThat(apply("{\"deleted\":false,\"found\":false,\"published\":false,\"summary\":\"no está\"}")).contains("No aparece");
        verify(engine, never()).removedInPubler(any());
    }

    @Test
    void anAlreadyPublishedEntryIsNotDeletedAndKeepsTheWarningWithTheReason() {
        when(engine.removalFailed(eq("p1"), anyString())).thenReturn("No se pudo borrar en Publer: ya está publicada");
        assertThat(apply("{\"deleted\":false,\"found\":true,\"published\":true,\"summary\":\"salió\"}"))
                .isEqualTo("No se pudo borrar en Publer: ya está publicada");
        verify(engine).removalFailed(eq("p1"), org.mockito.ArgumentMatchers.contains("ya está publicada"));
        verify(engine, never()).removedInPubler(any());
    }

    @Test
    void contradictoryOrIncompleteResultsAreRejected() {
        assertThatThrownBy(() -> apply("{\"deleted\":true,\"published\":true}")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("publicada");
        assertThatThrownBy(() -> apply("{\"summary\":\"?\"}")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Falta");
        // «found: true» sin borrar ni publicada no deja nada claro
        assertThatThrownBy(() -> apply("{\"deleted\":false,\"found\":true,\"published\":false}")).isInstanceOf(IllegalArgumentException.class);
        verify(engine, never()).removedInPubler(any());
        verify(engine, never()).notFoundInPubler(any());
    }

    @Test
    void whenClaudeFailsOrAsksForHelpTheReasonIsKept() {
        handler().onFailed(job(), "Claude pide ayuda: Publer no responde");
        verify(engine).removalFailed("p1", "Claude pide ayuda: Publer no responde");
    }

    @Test
    void aLateResultOfAWithdrawnOrderOnlyCountsIfItDeleted() {
        when(engine.removedInPubler("p1")).thenReturn("Borrada en Publer por Claude");
        assertThat(handler().late(job(), json.readTree("{\"deleted\":true}"), json.readTree("{}"))).isEqualTo("Borrada en Publer por Claude");
        assertThat(handler().late(job(), json.readTree("{\"deleted\":false,\"found\":false}"), json.readTree("{}"))).isNull();
        verify(engine, never()).notFoundInPubler(any());
    }
}
