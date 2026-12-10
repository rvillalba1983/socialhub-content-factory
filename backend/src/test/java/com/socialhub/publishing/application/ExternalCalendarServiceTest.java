package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiOrders;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.platform.AppModeHolder;
import com.socialhub.platform.live.FactoryChanged;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.publishing.ExternalCalendar;
import com.socialhub.publishing.domain.ExternalCalendarItem;
import com.socialhub.publishing.domain.ExternalCalendarRepository;
import com.socialhub.publishing.domain.ExternalCalendarSource;
import com.socialhub.publishing.domain.ExternalCalendarState;
import com.socialhub.publishing.domain.ExternalCalendarStatus;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationRepository;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.publishing.domain.PublishJobRepository;
import com.socialhub.publishing.domain.PubloraAccount;
import com.socialhub.publishing.domain.PubloraAccountRepository;
import com.socialhub.publishing.domain.PubloraException;
import com.socialhub.publishing.domain.PubloraGateway;
import com.socialhub.publishing.domain.PubloraListedPost;
import com.socialhub.publishing.domain.SecretStore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El calendario con las tres vías sin Spring: la lectura horaria de Publora, el encargo diario «Leer calendario» para
 * Publer y la red, lo que se guarda al volver Claude y lo que ve la IA. Los puertos son mocks de Mockito; la transacción
 * es un {@link TransactionTemplate} sobre un gestor simulado y el reloj se mueve a mano.
 */
class ExternalCalendarServiceTest {

    /** 11:00 en Madrid (invierno, UTC+1). */
    static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    static final String BRAND = "b1";
    static final String KEY = "clave-publora";

    /** Reloj que se mueve a mano. */
    static final class MovableClock extends Clock {
        Instant now;

        MovableClock(Instant now) { this.now = now; }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    MovableClock clock = new MovableClock(NOW);
    ExternalCalendarRepository calendar = mock(ExternalCalendarRepository.class);
    PubloraAccountRepository accounts = mock(PubloraAccountRepository.class);
    PubloraGateway publora = mock(PubloraGateway.class);
    SecretStore secrets = mock(SecretStore.class);
    PublishJobRepository jobs = mock(PublishJobRepository.class);
    PublicationRepository publications = mock(PublicationRepository.class);
    PromotionQueries promotions = mock(PromotionQueries.class);
    AiOrders orders = mock(AiOrders.class);
    TransactionTemplate transactions = new TransactionTemplate(mock(PlatformTransactionManager.class));
    ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    ExternalCalendarService service;

    @BeforeEach
    void setUp() {
        // runIn no hace nada si otra prueba de la misma JVM dejó SocialHub parado (variable estática)
        AppModeHolder.resume();
        when(orders.submitInternal(anyString(), any(), anyString(), anyString(), anyList())).thenReturn("task-1");
        when(promotions.brandOf("promo")).thenReturn(BRAND);
        when(calendar.state(anyString(), any())).thenReturn(Optional.empty());
        service = new ExternalCalendarService(calendar, accounts, publora, secrets, jobs, publications, promotions, orders,
                transactions, events, clock);
    }

    // ------------------------------------------------------------------ Ayudas

    private static ExternalCalendarItem item(ExternalCalendarSource source, Platform platform, Instant at,
                                             ExternalCalendarStatus status, String text, String url, String externalId,
                                             String publicationId) {
        return new ExternalCalendarItem(source, platform, at, status, text, url, externalId, publicationId);
    }

    private static PubloraAccount account(Platform platform, String connectionId) {
        return new PubloraAccount(platform, connectionId, "cuenta");
    }

    private static PubloraListedPost post(String group, String connection, String status, String content) {
        return new PubloraListedPost(group, connection, NOW.plusSeconds(3600), status, content);
    }

    private static PublishJob job(String publicationId, PublishJob.Status status, String route, String externalId) {
        return new PublishJob(publicationId, status, 0, route, null, List.of(), externalId, null, null, 0, null, null, null,
                null, List.of(), NOW, NOW, 0);
    }

    private static Publication publication(String id, PublicationStatus status) {
        return Publication.builder().id(id).promotionId("promo").platform(Platform.INSTAGRAM).type("Post").title("Título")
                .scheduledOn(TODAY).scheduledTime(LocalTime.NOON).status(status).build();
    }

    /** La marca tiene cuentas de Publora, hay clave y Publora devuelve estas publicaciones. */
    private void publoraReturns(PubloraListedPost... posts) {
        when(secrets.get(PubloraRoute.KEY)).thenReturn(Optional.of(KEY));
        when(accounts.accounts(BRAND)).thenReturn(List.of(account(Platform.INSTAGRAM, "c-ig"), account(Platform.TIKTOK, "c-tt")));
        when(publora.list(eq(KEY), any(), any())).thenReturn(List.of(posts));
    }

    @SuppressWarnings("unchecked")
    private List<ExternalCalendarItem> savedItems(ExternalCalendarSource source) {
        ArgumentCaptor<List<ExternalCalendarItem>> items = ArgumentCaptor.forClass(List.class);
        verify(calendar).replace(eq(BRAND), eq(source), any(), any(), items.capture(), any());
        return items.getValue();
    }

    private void verifyNoDailyOrder() {
        verify(orders, never()).submitInternal(anyString(), any(), anyString(), anyString(), anyList());
    }

    // ------------------------------------------------------------------ Lo que se enseña

    @Test
    void viewReadsTheBrandBetweenTheDaysInMadridTime() {
        var items = List.of(item(ExternalCalendarSource.PUBLER, Platform.INSTAGRAM, NOW, ExternalCalendarStatus.SCHEDULED, "t", null, null, null));
        var states = List.of(new ExternalCalendarState(ExternalCalendarSource.PUBLER, TODAY, "task", NOW, null));
        when(calendar.between(eq(BRAND), any(), any())).thenReturn(items);
        when(calendar.states(BRAND)).thenReturn(states);

        ExternalCalendar.View view = service.view("promo", LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12));

        assertThat(view).isEqualTo(new ExternalCalendar.View(items, states));
        // 10 dic 00:00 en Madrid = 9 dic 23:00Z; el último día entra entero: hasta el 13 dic 00:00 en Madrid
        verify(calendar).between(BRAND, Instant.parse("2026-12-09T23:00:00Z"), Instant.parse("2026-12-12T23:00:00Z"));
    }

    @Test
    void forAiListsWhatIsOutsideSocialHubInMadridTime() {
        when(calendar.between(eq(BRAND), any(), any())).thenReturn(List.of(
                item(ExternalCalendarSource.PUBLER, Platform.INSTAGRAM, Instant.parse("2026-12-11T09:30:00Z"),
                        ExternalCalendarStatus.SCHEDULED, "Texto corto", null, null, null)));

        List<Map<String, Object>> list = service.forAi("promo", TODAY, TODAY.plusDays(7));

        assertThat(list).containsExactly(Map.of("source", "Publer", "platform", "INSTAGRAM", "at", "2026-12-11T10:30",
                "status", "SCHEDULED", "text", "Texto corto"));
    }

    @Test
    void forAiSkipsWhatSocialHubAlreadyKnows() {
        when(calendar.between(eq(BRAND), any(), any())).thenReturn(List.of(
                item(ExternalCalendarSource.PUBLORA, Platform.TIKTOK, NOW, ExternalCalendarStatus.PUBLISHED, "propia", null, "g1", "pub-1"),
                item(ExternalCalendarSource.NETWORK, Platform.TIKTOK, NOW, ExternalCalendarStatus.PUBLISHED, "ajena", null, null, null)));

        List<Map<String, Object>> list = service.forAi("promo", TODAY, TODAY.plusDays(7));

        assertThat(list).hasSize(1);
        assertThat(list.get(0)).containsEntry("text", "ajena").containsEntry("source", "La red");
    }

    @Test
    void forAiOmitsAMissingTextAndCutsALongOneAtThreeHundredCharacters() {
        String exact = "a".repeat(300);
        String longer = "b".repeat(301);
        when(calendar.between(eq(BRAND), any(), any())).thenReturn(List.of(
                item(ExternalCalendarSource.PUBLER, Platform.INSTAGRAM, NOW, ExternalCalendarStatus.SCHEDULED, null, null, null, null),
                item(ExternalCalendarSource.PUBLER, Platform.INSTAGRAM, NOW, ExternalCalendarStatus.SCHEDULED, exact, null, null, null),
                item(ExternalCalendarSource.PUBLER, Platform.INSTAGRAM, NOW, ExternalCalendarStatus.SCHEDULED, longer, null, null, null)));

        List<Map<String, Object>> list = service.forAi("promo", TODAY, TODAY.plusDays(7));

        assertThat(list.get(0)).doesNotContainKey("text");
        assertThat(list.get(1)).containsEntry("text", exact);
        assertThat(list.get(2)).containsEntry("text", "b".repeat(300) + "…");
    }

    // ------------------------------------------------------------------ Reloj

    @Test
    void runTicksAndAFailureDoesNotStopIt() {
        when(promotions.brandIds()).thenThrow(new IllegalStateException("base de datos caída"));

        assertThatCode(() -> service.run()).doesNotThrowAnyException();
        verify(promotions).brandIds();
    }

    @Test
    void runSyncsPubloraForEveryBrand() {
        when(promotions.brandIds()).thenReturn(List.of(BRAND));
        publoraReturns();

        service.run();

        verify(publora).list(eq(KEY), any(), any());
    }

    @Test
    void tickSyncsPubloraWhenItWasNeverSynced() {
        when(promotions.brandIds()).thenReturn(List.of(BRAND));
        publoraReturns();

        service.tick();

        verify(publora).list(eq(KEY), any(), any());
    }

    @Test
    void tickSyncsPubloraWhenTheLastSyncIsKnownToBeAnHourOldOrMore() {
        when(promotions.brandIds()).thenReturn(List.of(BRAND));
        publoraReturns();
        when(calendar.state(BRAND, ExternalCalendarSource.PUBLORA)).thenReturn(Optional.of(
                new ExternalCalendarState(ExternalCalendarSource.PUBLORA, null, null, NOW.minus(Duration.ofHours(1)), null)));

        service.tick();

        verify(publora).list(eq(KEY), any(), any());
    }

    @Test
    void tickDoesNotSyncPubloraBeforeAnHourHasPassed() {
        when(promotions.brandIds()).thenReturn(List.of(BRAND));
        publoraReturns();
        when(calendar.state(BRAND, ExternalCalendarSource.PUBLORA)).thenReturn(Optional.of(
                new ExternalCalendarState(ExternalCalendarSource.PUBLORA, null, null, NOW.minus(Duration.ofMinutes(59)), null)));

        service.tick();

        verify(publora, never()).list(anyString(), any(), any());
    }

    @Test
    void tickSyncsPubloraWhenTheStateHasNoSyncDate() {
        when(promotions.brandIds()).thenReturn(List.of(BRAND));
        publoraReturns();
        when(calendar.state(BRAND, ExternalCalendarSource.PUBLORA)).thenReturn(Optional.of(
                new ExternalCalendarState(ExternalCalendarSource.PUBLORA, null, null, null, "falló")));

        service.tick();

        verify(publora).list(eq(KEY), any(), any());
    }

    @Test
    void tickSkipsPubloraWithoutAccountsOrWithoutAKey() {
        when(promotions.brandIds()).thenReturn(List.of(BRAND));
        when(secrets.get(PubloraRoute.KEY)).thenReturn(Optional.of(KEY));
        // sin cuentas elegidas
        service.tick();

        when(accounts.accounts(BRAND)).thenReturn(List.of(account(Platform.INSTAGRAM, "c-ig")));
        when(secrets.get(PubloraRoute.KEY)).thenReturn(Optional.empty());
        // sin clave
        service.tick();

        verify(publora, never()).list(anyString(), any(), any());
    }

    @Test
    void tickRequestsTheDailyOrderOfEveryBrand() {
        when(promotions.brandIds()).thenReturn(List.of("b1", "b2"));
        when(promotions.activeBetween(TODAY, TODAY)).thenReturn(List.of("promo-1", "promo-2"));
        when(promotions.brandOf("promo-1")).thenReturn("b1");
        when(promotions.brandOf("promo-2")).thenReturn("b2");

        service.tick();

        verify(orders).submitInternal(eq("promo-1"), eq(AiRequestType.CALENDAR_READ), anyString(), anyString(), anyList());
        verify(orders).submitInternal(eq("promo-2"), eq(AiRequestType.CALENDAR_READ), anyString(), anyString(), anyList());
    }

    // ------------------------------------------------------------------ Publora

    @Test
    void syncPubloraNeedsAKey() {
        when(accounts.accounts(BRAND)).thenReturn(List.of(account(Platform.INSTAGRAM, "c-ig")));

        service.syncPublora(BRAND);

        verify(publora, never()).list(anyString(), any(), any());
        verify(calendar, never()).replace(anyString(), any(), any(), any(), anyList(), any());
    }

    @Test
    void syncPubloraNeedsChosenAccounts() {
        when(secrets.get(PubloraRoute.KEY)).thenReturn(Optional.of(KEY));

        service.syncPublora(BRAND);

        verify(publora, never()).list(anyString(), any(), any());
        verify(calendar, never()).replace(anyString(), any(), any(), any(), anyList(), any());
    }

    @Test
    void syncPubloraReadsFourteenDaysBackAndSixtyAhead() {
        publoraReturns();

        service.syncPublora(BRAND);

        verify(publora).list(KEY, NOW.minus(Duration.ofDays(14)), NOW.plus(Duration.ofDays(60)));
        verify(calendar).replace(eq(BRAND), eq(ExternalCalendarSource.PUBLORA), eq(NOW.minus(Duration.ofDays(14))),
                eq(NOW.plus(Duration.ofDays(60))), anyList(), eq(NOW));
    }

    @Test
    void syncPubloraKeepsThePostsOfTheChosenAccountsWithTheirStatus() {
        publoraReturns(
                post("g1", "c-ig", "published", "Publicada"),
                post("g2", "c-tt", "scheduled", "Programada"),
                post("g3", "c-ig", "FAILED", "Fallida"),
                post("g4", "c-tt", "partially_published", "A medias"),
                post("g5", "c-ig", "pending", "Otra cosa"));

        service.syncPublora(BRAND);

        assertThat(savedItems(ExternalCalendarSource.PUBLORA)).containsExactly(
                item(ExternalCalendarSource.PUBLORA, Platform.INSTAGRAM, NOW.plusSeconds(3600), ExternalCalendarStatus.PUBLISHED, "Publicada", null, "g1", null),
                item(ExternalCalendarSource.PUBLORA, Platform.TIKTOK, NOW.plusSeconds(3600), ExternalCalendarStatus.SCHEDULED, "Programada", null, "g2", null),
                item(ExternalCalendarSource.PUBLORA, Platform.INSTAGRAM, NOW.plusSeconds(3600), ExternalCalendarStatus.FAILED, "Fallida", null, "g3", null),
                item(ExternalCalendarSource.PUBLORA, Platform.TIKTOK, NOW.plusSeconds(3600), ExternalCalendarStatus.FAILED, "A medias", null, "g4", null),
                item(ExternalCalendarSource.PUBLORA, Platform.INSTAGRAM, NOW.plusSeconds(3600), ExternalCalendarStatus.SCHEDULED, "Otra cosa", null, "g5", null));
    }

    @Test
    void syncPubloraLeavesOutDraftsAndPostsOfOtherAccounts() {
        publoraReturns(
                post("g1", "c-ig", "draft", "Borrador"),
                post("g2", "c-otra-marca", "published", "De otra marca"),
                post("g3", "c-tt", "published", "Buena"));

        service.syncPublora(BRAND);

        assertThat(savedItems(ExternalCalendarSource.PUBLORA)).extracting(ExternalCalendarItem::externalId).containsExactly("g3");
    }

    @Test
    void syncPubloraLinksTheOnesSocialHubPublishedItself() {
        publoraReturns(post("g1", "c-ig", "published", "Nuestra"), post("g2", "c-ig", "published", "Ajena"),
                post("g3", "c-ig", "published", "Cancelada"), post("g4", "c-ig", "published", "Sin id"),
                post("g5", "c-ig", "published", "Otra vía"));
        when(jobs.withStatus(EnumSet.allOf(PublishJob.Status.class))).thenReturn(List.of(
                job("pub-1", PublishJob.Status.PUBLISHED, "Publora", "g1"),
                job("pub-3", PublishJob.Status.CANCELLED, "Publora", "g3"),
                job("pub-4", PublishJob.Status.PUBLISHED, "Publora", null),
                job("pub-5", PublishJob.Status.PUBLISHED, "Publer", "g5")));

        service.syncPublora(BRAND);

        assertThat(savedItems(ExternalCalendarSource.PUBLORA)).extracting(ExternalCalendarItem::publicationId)
                .containsExactly("pub-1", null, null, null, null);
    }

    @Test
    void syncPubloraSavesTheStateAndAnnouncesTheChange() {
        publoraReturns();

        service.syncPublora(BRAND);

        verify(calendar).saveState(BRAND, new ExternalCalendarState(ExternalCalendarSource.PUBLORA, null, null, NOW, null));
        verify(events).publishEvent(new FactoryChanged("calendar", BRAND));
    }

    @Test
    void aPubloraErrorKeepsTheLastSyncDateAndSavesTheMessage() {
        publoraReturns();
        when(publora.list(eq(KEY), any(), any())).thenThrow(new PubloraException("clave caducada"));
        Instant last = NOW.minus(Duration.ofHours(3));
        when(calendar.state(BRAND, ExternalCalendarSource.PUBLORA)).thenReturn(Optional.of(
                new ExternalCalendarState(ExternalCalendarSource.PUBLORA, null, null, last, null)));

        service.syncPublora(BRAND);

        verify(calendar).saveState(BRAND, new ExternalCalendarState(ExternalCalendarSource.PUBLORA, null, null, last, "clave caducada"));
        verify(calendar, never()).replace(anyString(), any(), any(), any(), anyList(), any());
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void aPubloraErrorBeforeTheFirstSyncLeavesNoSyncDate() {
        publoraReturns();
        when(publora.list(eq(KEY), any(), any())).thenThrow(new PubloraException("sin respuesta"));

        service.syncPublora(BRAND);

        verify(calendar).saveState(BRAND, new ExternalCalendarState(ExternalCalendarSource.PUBLORA, null, null, null, "sin respuesta"));
    }

    // ------------------------------------------------------------------ Encargo diario

    private void dailyOrderPossible() {
        when(promotions.activeBetween(TODAY, TODAY)).thenReturn(List.of("promo"));
    }

    @Test
    void theDailyOrderIsAskedFromSevenInMadrid() {
        dailyOrderPossible();
        clock.now = Instant.parse("2026-12-10T05:59:59Z");
        service.requestDaily(BRAND);
        verifyNoDailyOrder();

        clock.now = Instant.parse("2026-12-10T06:00:00Z");
        service.requestDaily(BRAND);

        verify(orders).submitInternal(eq("promo"), eq(AiRequestType.CALENDAR_READ), anyString(), anyString(), anyList());
    }

    @Test
    void theDailyOrderSavesWhatWasAskedForAndKeepsTheLastReadOfPubler() {
        dailyOrderPossible();
        Instant synced = NOW.minus(Duration.ofDays(1));
        when(calendar.state(BRAND, ExternalCalendarSource.PUBLER)).thenReturn(Optional.of(
                new ExternalCalendarState(ExternalCalendarSource.PUBLER, TODAY.minusDays(1), "task-viejo", synced, "falló ayer")));

        service.requestDaily(BRAND);

        ArgumentCaptor<String> goal = ArgumentCaptor.forClass(String.class);
        verify(orders).submitInternal(eq("promo"), eq(AiRequestType.CALENDAR_READ), eq("Leer calendario · 2026-12-10"),
                goal.capture(), eq(List.of("2026-12-10")));
        assertThat(goal.getValue()).contains("próximos 14 días");
        verify(calendar).saveState(BRAND, new ExternalCalendarState(ExternalCalendarSource.PUBLER, TODAY, "task-1", synced, "falló ayer"));
    }

    @Test
    void theFirstDailyOrderStartsWithoutAPreviousRead() {
        dailyOrderPossible();

        service.requestDaily(BRAND);

        verify(calendar).saveState(BRAND, new ExternalCalendarState(ExternalCalendarSource.PUBLER, TODAY, "task-1", null, null));
    }

    @Test
    void theDailyOrderIsNotRepeatedTheSameDay() {
        dailyOrderPossible();
        when(calendar.state(BRAND, ExternalCalendarSource.PUBLER)).thenReturn(Optional.of(
                new ExternalCalendarState(ExternalCalendarSource.PUBLER, TODAY, "task-hoy", NOW, null)));

        service.requestDaily(BRAND);

        verifyNoDailyOrder();
    }

    @Test
    void aStateWithoutARequestDateDoesNotStopTheDailyOrder() {
        dailyOrderPossible();
        when(calendar.state(BRAND, ExternalCalendarSource.PUBLER)).thenReturn(Optional.of(
                new ExternalCalendarState(ExternalCalendarSource.PUBLER, null, null, NOW, null)));

        service.requestDaily(BRAND);

        verify(orders).submitInternal(eq("promo"), eq(AiRequestType.CALENDAR_READ), anyString(), anyString(), anyList());
    }

    @Test
    void theDailyOrderGoesToThePromotionOfTheBrandThatIsActiveToday() {
        when(promotions.activeBetween(TODAY, TODAY)).thenReturn(List.of("promo-otra-marca", "promo-mia"));
        when(promotions.brandOf("promo-otra-marca")).thenReturn("b2");
        when(promotions.brandOf("promo-mia")).thenReturn(BRAND);

        service.requestDaily(BRAND);

        verify(orders).submitInternal(eq("promo-mia"), eq(AiRequestType.CALENDAR_READ), anyString(), anyString(), anyList());
        verify(orders, times(1)).submitInternal(anyString(), any(), anyString(), anyString(), anyList());
    }

    @Test
    void withoutAnActivePromotionOfTheBrandNothingIsAskedOrSaved() {
        when(promotions.activeBetween(TODAY, TODAY)).thenReturn(List.of("promo-otra-marca"));
        when(promotions.brandOf("promo-otra-marca")).thenReturn("b2");

        service.requestDaily(BRAND);

        verifyNoDailyOrder();
        verify(calendar, never()).saveState(anyString(), any());
    }

    // ------------------------------------------------------------------ Resultado del encargo

    @Test
    void theWindowsOfTheOrderAreMeasuredInMadridTime() {
        LocalDate day = LocalDate.of(2026, 12, 10);

        assertThat(ExternalCalendarService.publerWindow(day)).containsExactly(
                Instant.parse("2026-12-09T23:00:00Z"), Instant.parse("2026-12-24T23:00:00Z"));
        assertThat(ExternalCalendarService.networkWindow(day)).containsExactly(
                Instant.parse("2026-11-25T23:00:00Z"), Instant.parse("2026-12-10T23:00:00Z"));
    }

    @Test
    void applyReadReplacesBothSourcesInTheirWindows() {
        var publer = List.of(item(ExternalCalendarSource.PUBLER, Platform.INSTAGRAM, NOW, ExternalCalendarStatus.SCHEDULED, "p", null, null, null));
        var network = List.of(item(ExternalCalendarSource.NETWORK, Platform.TIKTOK, NOW, ExternalCalendarStatus.PUBLISHED, "n", null, null, null));

        service.applyRead("promo", TODAY, publer, network);

        verify(calendar).replace(BRAND, ExternalCalendarSource.PUBLER, Instant.parse("2026-12-09T23:00:00Z"),
                Instant.parse("2026-12-24T23:00:00Z"), publer, NOW);
        verify(calendar).replace(BRAND, ExternalCalendarSource.NETWORK, Instant.parse("2026-11-25T23:00:00Z"),
                Instant.parse("2026-12-10T23:00:00Z"), network, NOW);
    }

    @Test
    void applyReadSavesBothStatesAndAnnouncesTheChange() {
        service.applyRead("promo", TODAY, List.of(), List.of());

        verify(calendar).saveState(BRAND, new ExternalCalendarState(ExternalCalendarSource.PUBLER, TODAY, null, NOW, null));
        verify(calendar).saveState(BRAND, new ExternalCalendarState(ExternalCalendarSource.NETWORK, null, null, NOW, null));
        verify(events).publishEvent(new FactoryChanged("calendar", BRAND));
    }

    @Test
    void applyReadKeepsWhatWasAskedForInThePublerState() {
        when(calendar.state(BRAND, ExternalCalendarSource.PUBLER)).thenReturn(Optional.of(
                new ExternalCalendarState(ExternalCalendarSource.PUBLER, TODAY.minusDays(2), "task-9", NOW.minus(Duration.ofDays(2)), "falló")));

        service.applyRead("promo", TODAY, List.of(), List.of());

        verify(calendar).saveState(BRAND, new ExternalCalendarState(ExternalCalendarSource.PUBLER, TODAY.minusDays(2), "task-9", NOW, null));
    }

    @Test
    void aCancelledPublicationThatTheNetworkHasPublishedBecomesPublished() {
        Publication cancelled = publication("pub-1", PublicationStatus.CANCELLED);
        when(publications.findById("pub-1")).thenReturn(Optional.of(cancelled));
        Instant at = Instant.parse("2026-12-09T18:00:00Z");

        service.applyRead("promo", TODAY, List.of(), List.of(
                item(ExternalCalendarSource.NETWORK, Platform.INSTAGRAM, at, ExternalCalendarStatus.PUBLISHED, "t", "https://ig/p/1", "ext-1", "pub-1")));

        assertThat(cancelled.getStatus()).isEqualTo(PublicationStatus.PUBLISHED);
        assertThat(cancelled.getExternalId()).isEqualTo("ext-1");
        assertThat(cancelled.getConfirmation()).isEqualTo("https://ig/p/1");
        assertThat(cancelled.getPublishedAt()).isEqualTo(at);
        verify(publications).save(cancelled);
        verify(events).publishEvent(new FactoryChanged("publication", "pub-1"));
    }

    @Test
    void aPublicationThatIsNotCancelledIsLeftAlone() {
        Publication scheduled = publication("pub-1", PublicationStatus.SCHEDULED);
        when(publications.findById("pub-1")).thenReturn(Optional.of(scheduled));

        service.applyRead("promo", TODAY, List.of(), List.of(
                item(ExternalCalendarSource.NETWORK, Platform.INSTAGRAM, NOW, ExternalCalendarStatus.PUBLISHED, "t", "https://ig/p/1", "ext-1", "pub-1")));

        assertThat(scheduled.getStatus()).isEqualTo(PublicationStatus.SCHEDULED);
        verify(publications, never()).save(any());
        verify(events, never()).publishEvent(new FactoryChanged("publication", "pub-1"));
    }

    @Test
    void anUnknownPublicationIsIgnored() {
        when(publications.findById("pub-1")).thenReturn(Optional.empty());

        service.applyRead("promo", TODAY, List.of(), List.of(
                item(ExternalCalendarSource.NETWORK, Platform.INSTAGRAM, NOW, ExternalCalendarStatus.PUBLISHED, "t", "https://ig/p/1", "ext-1", "pub-1")));

        verify(publications, never()).save(any());
    }

    @Test
    void onlyPublishedNetworkItemsWithAPublicationAndAProofAreChecked() {
        service.applyRead("promo", TODAY, List.of(), List.of(
                item(ExternalCalendarSource.NETWORK, Platform.INSTAGRAM, NOW, ExternalCalendarStatus.SCHEDULED, "t", "https://ig/p/1", "ext-1", "pub-1"),
                item(ExternalCalendarSource.NETWORK, Platform.INSTAGRAM, NOW, ExternalCalendarStatus.PUBLISHED, "t", "https://ig/p/2", "ext-2", null),
                item(ExternalCalendarSource.NETWORK, Platform.INSTAGRAM, NOW, ExternalCalendarStatus.PUBLISHED, "t", null, null, "pub-3")));

        verify(publications, never()).findById(any());
    }

    @Test
    void aLinkAloneOrAnIdAloneIsProofEnough() {
        Publication byLink = publication("pub-1", PublicationStatus.CANCELLED);
        Publication byId = publication("pub-2", PublicationStatus.CANCELLED);
        when(publications.findById("pub-1")).thenReturn(Optional.of(byLink));
        when(publications.findById("pub-2")).thenReturn(Optional.of(byId));

        service.applyRead("promo", TODAY, List.of(), List.of(
                item(ExternalCalendarSource.NETWORK, Platform.INSTAGRAM, NOW, ExternalCalendarStatus.PUBLISHED, "t", "https://ig/p/1", null, "pub-1"),
                item(ExternalCalendarSource.NETWORK, Platform.INSTAGRAM, NOW, ExternalCalendarStatus.PUBLISHED, "t", null, "ext-2", "pub-2")));

        assertThat(byLink.getStatus()).isEqualTo(PublicationStatus.PUBLISHED);
        assertThat(byId.getStatus()).isEqualTo(PublicationStatus.PUBLISHED);
    }

    // ------------------------------------------------------------------ Lectura fallida

    @Test
    void aFailedReadKeepsWhatWasAskedForAndSavesTheReason() {
        Instant synced = NOW.minus(Duration.ofDays(1));
        when(calendar.state(BRAND, ExternalCalendarSource.PUBLER)).thenReturn(Optional.of(
                new ExternalCalendarState(ExternalCalendarSource.PUBLER, TODAY, "task-9", synced, null)));

        service.readFailed("promo", "Chrome no abrió Publer");

        verify(calendar).saveState(BRAND, new ExternalCalendarState(ExternalCalendarSource.PUBLER, TODAY, "task-9", synced, "Chrome no abrió Publer"));
    }

    @Test
    void aFailedReadWithoutAPreviousStateSavesOnlyTheReason() {
        service.readFailed("promo", "Chrome no abrió Publer");

        verify(calendar).saveState(BRAND, new ExternalCalendarState(ExternalCalendarSource.PUBLER, null, null, null, "Chrome no abrió Publer"));
    }
}
