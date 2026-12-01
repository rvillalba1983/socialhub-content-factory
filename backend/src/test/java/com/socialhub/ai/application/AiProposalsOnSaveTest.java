package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiOrders;
import com.socialhub.ai.AiSettings;
import com.socialhub.ai.domain.AiAutoOrder;
import com.socialhub.ai.domain.AiAutoOrderRepository;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.platform.AppModeHolder;
import com.socialhub.promotion.PromotionActivation;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.promotion.PromotionSavedHook;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class AiProposalsOnSaveTest {

    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

    @TempDir Path ordersFolder;

    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final PromotionActivation promotionService = mock(PromotionActivation.class);
    private final AiOrders orders = mock(AiOrders.class);
    private final AiHandlers handlers = mock(AiHandlers.class);
    private final AiAutoOrderRepository done = mock(AiAutoOrderRepository.class);
    private final AiSettings settings = mock(AiSettings.class);
    private final AppModeHolder mode = mock(AppModeHolder.class);
    private final Set<AiAutoOrder.Key> saved = new HashSet<>();
    private final TransactionTemplate transactions = new TransactionTemplate() {
        @Override public void executeWithoutResult(Consumer<TransactionStatus> action) { action.accept(null); }
    };

    @BeforeEach
    void setUp() {
        when(orders.submitInternal(any(), eq(AiRequestType.WEEKLY_PROPOSALS), any(), any(), any())).thenReturn("t1");
        when(done.exists(any())).thenAnswer(i -> saved.contains(i.<AiAutoOrder.Key>getArgument(0)));
        doAnswer(i -> {
            AiAutoOrder e = i.getArgument(0);
            saved.add(new AiAutoOrder.Key(e.promotionId(), e.type(), e.weekStart()));
            return e;
        }).when(done).save(any());
        when(promotions.brandOrdersFolder("litoques")).thenReturn(Optional.of(ordersFolder.toString()));
        when(settings.dailyLimit()).thenReturn(20);
        when(settings.usedToday()).thenReturn(0L);
    }

    private static ZonedDateTime at(int month, int day, int hour, int minute) {
        return ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, MADRID);
    }

    private AiProposalsOnSave onSave(ZonedDateTime now) {
        Clock clock = Clock.fixed(now.toInstant(), MADRID);
        var auto = new AiAutoOrders(promotions, promotionService, orders, handlers, done, transactions, clock,
                com.socialhub.settings.FixedMargin.of(com.socialhub.settings.FixedMargin.SIX_HOURS));
        autoOrders = auto;
        return new AiProposalsOnSave(auto, promotions, settings, mode, clock);
    }

    private AiAutoOrders autoOrders;

    private static PromotionSavedHook.Saved promotion(String status, LocalDate startsOn, LocalDate endsOn) {
        return new PromotionSavedHook.Saved("lit-1", "litoques", status, startsOn, endsOn);
    }

    private static final LocalDate END = LocalDate.of(2026, 12, 31);

    @Test
    void savingAPromotionThatStartsTodayAsksNowAndSaysWhenTheyWillArrive() {
        var p = promotion("PLANNED", LocalDate.of(2026, 11, 9), END);
        assertThat(onSave(at(11, 9, 11, 0)).afterSave(p))
                .contains("Propuestas de la primera semana pedidas: llegarán sobre las 20:30");
        verify(orders, times(1)).submitInternal(eq("lit-1"), eq(AiRequestType.WEEKLY_PROPOSALS), any(), any(), eq(List.of("2026-11-09")));
    }

    @Test
    void theRoundDoesNotAskAgainWhatSavingAlreadyAsked() {
        var p = promotion("PLANNED", LocalDate.of(2026, 11, 9), END);
        var hook = onSave(at(11, 9, 11, 0));
        hook.afterSave(p);
        when(promotions.proposableDates()).thenReturn(List.of(new PromotionQueries.PromotionDates("lit-1", p.startsOn(), END)));
        when(promotions.proposableBetween(any(), any())).thenReturn(List.of("lit-1"));
        autoOrders.createDue();
        // Y guardar otra vez tampoco la repite ni dice nada nuevo
        assertThat(hook.afterSave(p)).isEmpty();
        verify(orders, times(1)).submitInternal(any(), eq(AiRequestType.WEEKLY_PROPOSALS), any(), any(), any());
    }

    @Test
    void theArrivalCountsTheSendAndTheSyncMarginAtTheEdge() {
        // Las propuestas pueden esperar, así que solo las recogen las pasadas completas (no las de 10:30 y 15:30).
        // 20:24: sale como mucho a las 20:24:30 y a las 20:29:30 ya está sincronizado: llega a la de las 20:30
        var p = promotion("ACTIVE", LocalDate.of(2026, 11, 9), END);
        assertThat(onSave(at(11, 9, 20, 24)).afterSave(p).orElseThrow()).endsWith("llegarán sobre las 20:30");
        saved.clear();
        // 20:27: con el margen ya no llega a la de las 20:30, le toca la de las 0:30
        assertThat(onSave(at(11, 9, 20, 27)).afterSave(p).orElseThrow()).endsWith("llegarán mañana sobre las 0:30");
    }

    @Test
    void ifNoValidSlotIsLeftThisWeekTheNextWeekIsAskedNowAndTheNoteSaysSo() {
        // Domingo 15 de nov, 20:00: recogida a las 20:30; +6 h pasa de la medianoche del domingo
        var p = promotion("ACTIVE", LocalDate.of(2026, 11, 15), END);
        assertThat(onSave(at(11, 15, 20, 0)).afterSave(p).orElseThrow())
                .isEqualTo("No queda margen para lo que resta de esta semana. "
                        + "Propuestas de la semana del 16 de nov pedidas: llegarán sobre las 20:30");
        // Solo se pide la semana del 16 (nada de la primera semana, que no tenía margen)
        verify(orders, times(1)).submitInternal(eq("lit-1"), eq(AiRequestType.WEEKLY_PROPOSALS), any(), any(), eq(List.of("2026-11-16")));
        assertThat(saved).containsExactly(new AiAutoOrder.Key("lit-1", "WEEKLY_PROPOSALS", LocalDate.of(2026, 11, 16)));
        // Guardar otra vez no la repite
        assertThat(onSave(at(11, 15, 20, 5)).afterSave(p).orElseThrow())
                .isEqualTo("No queda margen para lo que resta de esta semana. Las propuestas de la semana del 16 de nov ya estaban pedidas.");
        verify(orders, times(1)).submitInternal(any(), any(), any(), any(), any());
        // La ronda tampoco la repite
        when(promotions.proposableDates()).thenReturn(List.of(new PromotionQueries.PromotionDates("lit-1", p.startsOn(), END)));
        when(promotions.proposableBetween(any(), any())).thenReturn(List.of("lit-1"));
        assertThat(autoOrders.createDue()).isZero();
        verify(orders, times(1)).submitInternal(any(), any(), any(), any(), any());
        // Domingo a las 4:00 aún cabe la primera semana (recogida 5:30 + 6 h = 11:30) y, como es domingo, también W+1
        saved.clear();
        assertThat(onSave(at(11, 15, 4, 0)).afterSave(p).orElseThrow())
                .isEqualTo("Propuestas de la primera semana y de la semana del 16 de nov pedidas: llegarán sobre las 5:30");
    }

    @Test
    void ifNoSlotIsLeftAndThePromotionEndsThisWeekThereIsNothingElseToAsk() {
        var p = promotion("ACTIVE", LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 15));
        assertThat(onSave(at(11, 15, 20, 0)).afterSave(p)).contains("No queda margen para lo que resta de esta semana.");
        verify(orders, never()).submitInternal(any(), any(), any(), any(), any());
    }

    @Test
    void savingOnThursdayOrSundayNightAlsoAsksForTheNextWeekOfAnOldPromotion() {
        var p = promotion("ACTIVE", LocalDate.of(2026, 10, 1), END);
        // Jueves 12 a las 10:00: su semana de inicio ya pasó; se piden lo que queda de la semana en curso (W) y W+1 (semana del 16)
        assertThat(onSave(at(11, 12, 10, 0)).afterSave(p))
                .contains("Propuestas de lo que queda de esta semana y de la semana del 16 de nov pedidas: llegarán sobre las 20:30");
        verify(orders).submitInternal(eq("lit-1"), eq(AiRequestType.WEEKLY_PROPOSALS), any(), any(), eq(List.of("2026-11-09", "2026-11-15", "2026-11-12")));
        verify(orders).submitInternal(eq("lit-1"), eq(AiRequestType.WEEKLY_PROPOSALS), any(), any(), eq(List.of("2026-11-16")));
        assertThat(onSave(at(11, 12, 10, 5)).afterSave(p)).isEmpty();
        // Domingo 23:00: sin margen para lo que queda de la semana; solo se pide W+1
        saved.clear();
        assertThat(onSave(at(11, 15, 23, 0)).afterSave(p).orElseThrow())
                .startsWith("No queda margen para lo que resta de esta semana. Propuestas de la semana del 16 de nov pedidas");
        // Martes: no hace falta W+1 en el guardado (lo hará la ronda), pero sí lo que queda de la semana en curso
        saved.clear();
        assertThat(onSave(at(11, 10, 10, 0)).afterSave(p))
                .contains("Propuestas de lo que queda de esta semana pedidas: llegarán sobre las 20:30");
        verify(orders, times(4)).submitInternal(any(), any(), any(), any(), any());
    }

    @Test
    void aPromotionStartedInAPastWeekGetsTheRestOfThisWeekOnceWhenSavedAndTheRoundDoesNotRepeatIt() {
        var p = promotion("ACTIVE", LocalDate.of(2026, 11, 2), END);
        var hook = onSave(at(11, 10, 10, 0)); // martes
        assertThat(hook.afterSave(p))
                .contains("Propuestas de lo que queda de esta semana pedidas: llegarán sobre las 20:30");
        var days = List.of("2026-11-09", "2026-11-15", "2026-11-10");
        verify(orders, times(1)).submitInternal(eq("lit-1"), eq(AiRequestType.WEEKLY_PROPOSALS), any(), any(), eq(days));
        // Misma clave que usa la ronda: el lunes de la semana en curso
        assertThat(saved).containsExactly(new AiAutoOrder.Key("lit-1", "WEEKLY_PROPOSALS", LocalDate.of(2026, 11, 9)));
        // Guardar otra vez no la repite ni dice nada
        assertThat(hook.afterSave(p)).isEmpty();
        // La ronda tampoco: solo pide la semana siguiente (W+1), que es lo suyo un martes
        when(promotions.proposableDates()).thenReturn(List.of(new PromotionQueries.PromotionDates("lit-1", p.startsOn(), END)));
        when(promotions.proposableBetween(any(), any())).thenReturn(List.of("lit-1"));
        assertThat(autoOrders.createDue()).isEqualTo(1);
        assertThat(autoOrders.createDue()).isZero();
        verify(orders, times(1)).submitInternal(eq("lit-1"), eq(AiRequestType.WEEKLY_PROPOSALS), any(), any(), eq(days));
        verify(orders, times(2)).submitInternal(any(), any(), any(), any(), any());
    }

    @Test
    void theRoundFindsAPromotionOfAPastWeekWithoutTheCurrentWeekAskedAndAsksItOnce() {
        // Guardada antes de esta regla (o con SocialHub cerrado): la ronda la pide sola, una vez
        onSave(at(11, 11, 10, 0));
        when(promotions.proposableDates()).thenReturn(List.of(new PromotionQueries.PromotionDates("lit-1", LocalDate.of(2026, 10, 1), END)));
        when(promotions.proposableBetween(any(), any())).thenReturn(List.of("lit-1"));
        assertThat(autoOrders.createDue()).isEqualTo(2); // lo que queda de la semana en curso y W+1
        verify(orders, times(1)).submitInternal(eq("lit-1"), eq(AiRequestType.WEEKLY_PROPOSALS), any(), any(),
                eq(List.of("2026-11-09", "2026-11-15", "2026-11-11")));
        assertThat(autoOrders.createDue()).isZero();
    }

    @Test
    void whatTheRoundAskedLastWeekForTheCurrentWeekIsNotAskedAgain() {
        // El lunes 9 a las 18:00 la semana del 16 ya se pidió con la clave de su lunes; al llegar esa semana no se repite
        saved.add(new AiAutoOrder.Key("lit-1", "WEEKLY_PROPOSALS", LocalDate.of(2026, 11, 16)));
        var p = promotion("ACTIVE", LocalDate.of(2026, 10, 1), END);
        assertThat(onSave(at(11, 17, 10, 0)).afterSave(p)).isEmpty();
        verify(orders, never()).submitInternal(any(), any(), any(), any(), any());
    }

    @Test
    void aWindowAlreadyExtendedByTheFirstWeekOnlyLeavesTheRestOfThisWeek() {
        // La primera ventana de una promoción que empezó el 2 de nov llegó hasta el miércoles 11: se piden solo del jueves 12
        when(done.ofPromotionAndType("lit-1", AiAutoOrders.FIRST_WINDOW_END)).thenReturn(List.of(
                new AiAutoOrder("lit-1", AiAutoOrders.FIRST_WINDOW_END, LocalDate.of(2026, 11, 11), "t0", java.time.Instant.EPOCH)));
        var p = promotion("ACTIVE", LocalDate.of(2026, 11, 2), END);
        assertThat(onSave(at(11, 10, 10, 0)).afterSave(p)).isPresent();
        verify(orders, times(1)).submitInternal(eq("lit-1"), eq(AiRequestType.WEEKLY_PROPOSALS), any(), any(),
                eq(List.of("2026-11-09", "2026-11-15", "2026-11-12")));
        // Y si cubre toda la semana, no se pide nada
        saved.clear();
        when(done.ofPromotionAndType("lit-1", AiAutoOrders.FIRST_WINDOW_END)).thenReturn(List.of(
                new AiAutoOrder("lit-1", AiAutoOrders.FIRST_WINDOW_END, LocalDate.of(2026, 11, 15), "t0", java.time.Instant.EPOCH)));
        assertThat(onSave(at(11, 10, 10, 5)).afterSave(p)).isEmpty();
        verify(orders, times(1)).submitInternal(any(), any(), any(), any(), any());
    }

    @Test
    void aPromotionThatStartsThisWeekKeepsTheFirstWeekRuleAndAnEndedOneAsksNothing() {
        // Empieza el miércoles de esta semana: es su primera semana (no «lo que queda de la semana en curso»)
        var starts = promotion("ACTIVE", LocalDate.of(2026, 11, 11), END);
        assertThat(onSave(at(11, 10, 10, 0)).afterSave(starts))
                .contains("Propuestas de la primera semana pedidas: llegarán sobre las 20:30");
        verify(orders, times(1)).submitInternal(eq("lit-1"), eq(AiRequestType.WEEKLY_PROPOSALS), any(), any(), eq(List.of("2026-11-09")));
        // Terminada ayer: nada
        saved.clear();
        var ended = promotion("ACTIVE", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 9));
        assertThat(onSave(at(11, 10, 10, 0)).afterSave(ended)).isEmpty();
        verify(orders, times(1)).submitInternal(any(), any(), any(), any(), any());
    }

    @Test
    void savingOnThursdayWithAFirstWeekAsksForBothAndTheNoteSaysWhatCannotLeave() {
        var p = promotion("ACTIVE", LocalDate.of(2026, 11, 9), END);
        when(promotions.brandOrdersFolder("litoques")).thenReturn(Optional.empty());
        assertThat(onSave(at(11, 12, 10, 0)).afterSave(p).orElseThrow()).isEqualTo(
                "Propuestas de la primera semana y de la semana del 16 de nov pedidas, pero no pueden salir: "
                        + "la marca no tiene carpeta de «Encargos»");
        verify(orders, times(2)).submitInternal(any(), any(), any(), any(), any());
    }

    @Test
    void onlyWhatSocialHubActivatesItselfIsNotedForTheDay() {
        var now = at(11, 9, 10, 0);
        onSave(now);
        when(promotionService.activateStarted(any())).thenReturn(List.of("lit-1"));
        autoOrders.createDue();
        assertThat(saved).containsExactly(new AiAutoOrder.Key("lit-1", "PROMOTION_AUTO_STARTED", LocalDate.of(2026, 11, 9)));
        // Otra ronda el mismo día no la duplica; y sin activación no se anota nada
        autoOrders.createDue();
        assertThat(saved).hasSize(1);
        saved.clear();
        when(promotionService.activateStarted(any())).thenReturn(List.of());
        autoOrders.createDue();
        assertThat(saved).isEmpty();
    }

    @Test
    void afterTheLastPickupOfTheDayItSaysTomorrow() {
        var p = promotion("ACTIVE", LocalDate.of(2026, 11, 9), END);
        assertThat(onSave(at(11, 9, 21, 0)).afterSave(p))
                .contains("Propuestas de la primera semana pedidas: llegarán mañana sobre las 0:30");
    }

    @Test
    void aPromotionStartingNextMondayWillAskOnThePreviousMondayAtSix() {
        var p = promotion("PLANNED", LocalDate.of(2026, 11, 16), END);
        assertThat(onSave(at(11, 9, 11, 0)).afterSave(p)).contains("Sus propuestas se pedirán el lunes 9 de nov a las 18:00");
        verify(orders, never()).submitInternal(any(), any(), any(), any(), any());
        // Empezando dentro de tres semanas, el lunes anterior es el 16
        var far = promotion("PLANNED", LocalDate.of(2026, 11, 30), END);
        assertThat(onSave(at(11, 9, 11, 0)).afterSave(far)).contains("Sus propuestas se pedirán el lunes 23 de nov a las 18:00");
    }

    @Test
    void theNoteSaysWhatHoldsTheProposalsBack() {
        var p = promotion("PLANNED", LocalDate.of(2026, 11, 9), END);
        when(promotions.brandOrdersFolder("litoques")).thenReturn(Optional.empty());
        assertThat(onSave(at(11, 9, 11, 0)).afterSave(p))
                .contains("Propuestas de la primera semana pedidas, pero no pueden salir: la marca no tiene carpeta de «Encargos»");
    }

    @Test
    void theNoteSaysWhenDriveIsNotAvailableOrTheDailyLimitIsReached() {
        when(promotions.brandOrdersFolder("litoques")).thenReturn(Optional.of(ordersFolder.resolve("no-existe").toString()));
        assertThat(onSave(at(11, 9, 11, 0)).afterSave(promotion("ACTIVE", LocalDate.of(2026, 11, 9), END)).orElseThrow())
                .contains("pero no pueden salir: la carpeta de «Encargos» no está disponible en este ordenador");
        saved.clear();
        when(promotions.brandOrdersFolder("litoques")).thenReturn(Optional.of(ordersFolder.toString()));
        when(settings.usedToday()).thenReturn(20L);
        assertThat(onSave(at(11, 9, 11, 0)).afterSave(promotion("ACTIVE", LocalDate.of(2026, 11, 9), END)).orElseThrow())
                .contains("se ha alcanzado el límite diario de encargos a Claude (20), saldrán mañana");
    }

    @Test
    void pausedFinishedOrOverPromotionsAndDemoModeSayNothing() {
        assertThat(onSave(at(11, 9, 11, 0)).afterSave(promotion("PAUSED", LocalDate.of(2026, 11, 9), END))).isEmpty();
        assertThat(onSave(at(11, 9, 11, 0)).afterSave(promotion("FINISHED", LocalDate.of(2026, 11, 9), END))).isEmpty();
        assertThat(onSave(at(11, 9, 11, 0)).afterSave(promotion("PLANNED", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 8)))).isEmpty();
        // Su semana de inicio ya pasó, pero la de ahora ya estaba pedida: no hay nada que decir
        saved.add(new AiAutoOrder.Key("lit-1", "WEEKLY_PROPOSALS", LocalDate.of(2026, 11, 16)));
        assertThat(onSave(at(11, 18, 11, 0)).afterSave(promotion("ACTIVE", LocalDate.of(2026, 11, 9), END))).isEmpty();
        saved.clear();
        when(mode.isDemo()).thenReturn(true);
        assertThat(onSave(at(11, 9, 11, 0)).afterSave(promotion("PLANNED", LocalDate.of(2026, 11, 9), END))).isEmpty();
        verify(orders, never()).submitInternal(any(), any(), any(), any(), any());
    }
}
