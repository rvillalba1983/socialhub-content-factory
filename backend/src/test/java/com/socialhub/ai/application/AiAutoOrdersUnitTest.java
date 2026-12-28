package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.AiOrders;
import com.socialhub.ai.AiTypeHandler;
import com.socialhub.ai.application.AiAutoOrders.FirstWeek;
import com.socialhub.ai.application.AiAutoOrders.FirstWeekResult;
import com.socialhub.ai.application.AiAutoOrders.WeekResult;
import com.socialhub.ai.domain.AiAutoOrder;
import com.socialhub.ai.domain.AiAutoOrderRepository;
import com.socialhub.ai.domain.AiRequestType;
import com.socialhub.promotion.PromotionActivation;
import com.socialhub.promotion.PromotionQueries;
import com.socialhub.promotion.PromotionQueries.PromotionDates;
import com.socialhub.settings.FixedMargin;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Los encargos que salen solos cada semana, sin Spring: el calendario (hora de España, 2026-12-07 es lunes), las promociones, los
 * manejadores y el registro de lo ya pedido son réplicas o simulacros; los encargos creados se anotan.
 */
class AiAutoOrdersUnitTest {

    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    private static final Duration LEAD = Duration.ofMinutes(30);

    private final PromotionQueries promotions = mock(PromotionQueries.class);
    private final PromotionActivation activation = mock(PromotionActivation.class);
    private final AiOrders orders = mock(AiOrders.class);
    private final AiHandlers handlers = mock(AiHandlers.class);
    private final Registry done = new Registry();
    private final Transactions transactionManager = new Transactions();
    private final Map<AiRequestType, AiTypeHandler> registered = new EnumMap<>(AiRequestType.class);
    private final List<Order> submitted = new ArrayList<>();
    private final AtomicInteger counter = new AtomicInteger();
    private Clock clock = clockAt("2026-12-08T10:00");
    private AiAutoOrders auto;

    record Order(String promotionId, AiRequestType type, String title, String goal, List<String> inputs, String taskId) {}

    static final class Registry implements AiAutoOrderRepository {
        final List<AiAutoOrder> saved = new ArrayList<>();

        @Override public boolean exists(AiAutoOrder.Key key) { return saved.stream().anyMatch(o -> o.key().equals(key)); }
        @Override public void save(AiAutoOrder order) { saved.add(order); }

        @Override
        public List<AiAutoOrder> ofPromotionAndType(String promotionId, String type) {
            return saved.stream().filter(o -> o.promotionId().equals(promotionId) && o.type().equals(type)).toList();
        }

        @Override
        public List<AiAutoOrder> ofTypeAndWeek(String type, LocalDate weekStart) {
            return saved.stream().filter(o -> o.type().equals(type) && o.weekStart().equals(weekStart)).toList();
        }
    }

    static final class Transactions implements PlatformTransactionManager {
        int begun;
        int committed;
        int rolledBack;

        @Override public TransactionStatus getTransaction(TransactionDefinition definition) { begun++; return new SimpleTransactionStatus(); }
        @Override public void commit(TransactionStatus status) { committed++; }
        @Override public void rollback(TransactionStatus status) { rolledBack++; }
    }

    private static Clock clockAt(String local) { return Clock.fixed(at(local).toInstant(), MADRID); }

    private static ZonedDateTime at(String local) { return LocalDateTime.parse(local).atZone(MADRID); }

    private static LocalDate day(String iso) { return LocalDate.parse(iso); }

    private AiAutoOrders auto() {
        doAnswer(i -> {
            String taskId = "task-" + counter.incrementAndGet();
            submitted.add(new Order(i.getArgument(0), i.getArgument(1), i.getArgument(2), i.getArgument(3), i.getArgument(4), taskId));
            return taskId;
        }).when(orders).submitInternal(anyString(), any(), anyString(), anyString(), anyList());
        doAnswer(i -> Optional.ofNullable(registered.get(i.<AiRequestType>getArgument(0)))).when(handlers).of(any());
        auto = new AiAutoOrders(promotions, activation, orders, handlers, done, new TransactionTemplate(transactionManager), clock,
                FixedMargin.of(LEAD));
        return auto;
    }

    private void now(String local) {
        clock = clockAt(local);
        auto = null;
    }

    private AiAutoOrders engine() { return auto != null ? auto : auto(); }

    private AiTypeHandler handler(AiRequestType type, boolean ready) {
        AiTypeHandler handler = mock(AiTypeHandler.class);
        when(handler.type()).thenReturn(type);
        when(handler.readyForAutoOrder(anyString(), any())).thenReturn(ready);
        registered.put(type, handler);
        return handler;
    }

    private void seed(String promotion, String type, String week) {
        done.saved.add(new AiAutoOrder(promotion, type, day(week), "viejo", Instant.EPOCH));
    }

    private Order only() {
        assertThat(submitted).hasSize(1);
        return submitted.getFirst();
    }

    // ------------------------------------------------------------------ Qué semana toca

    @Test
    void theBalanceOfLastWeekIsAskedFromMondayAtNineUntilWednesday() {
        assertThat(AiAutoOrders.balanceWeek(at("2026-12-07T00:00"))).isEmpty();
        assertThat(AiAutoOrders.balanceWeek(at("2026-12-07T08:59"))).isEmpty();
        assertThat(AiAutoOrders.balanceWeek(at("2026-12-07T09:00"))).contains(day("2026-11-30"));
        assertThat(AiAutoOrders.balanceWeek(at("2026-12-07T23:59"))).contains(day("2026-11-30"));
        assertThat(AiAutoOrders.balanceWeek(at("2026-12-08T00:01"))).contains(day("2026-11-30"));
        assertThat(AiAutoOrders.balanceWeek(at("2026-12-09T23:59"))).contains(day("2026-11-30"));
        for (String thursdayToSunday : List.of("2026-12-10", "2026-12-11", "2026-12-12", "2026-12-13")) {
            assertThat(AiAutoOrders.balanceWeek(at(thursdayToSunday + "T12:00"))).as(thursdayToSunday).isEmpty();
        }
    }

    @Test
    void theProposalsOfNextWeekAreAskedFromMondayAtSixInTheEveningToSunday() {
        assertThat(AiAutoOrders.proposalsWeek(at("2026-12-07T00:00"))).isEmpty();
        assertThat(AiAutoOrders.proposalsWeek(at("2026-12-07T17:59"))).isEmpty();
        assertThat(AiAutoOrders.proposalsWeek(at("2026-12-07T18:00"))).contains(day("2026-12-14"));
        assertThat(AiAutoOrders.proposalsWeek(at("2026-12-08T00:00"))).contains(day("2026-12-14"));
        assertThat(AiAutoOrders.proposalsWeek(at("2026-12-13T23:59"))).contains(day("2026-12-14"));
        // El domingo pertenece a la semana que empezó el lunes anterior
        assertThat(AiAutoOrders.proposalsWeek(at("2026-12-06T12:00"))).contains(day("2026-12-07"));
    }

    // ------------------------------------------------------------------ Cadencia

    @Test
    void theCadenceGivesItsWeekdaysAndHours() {
        assertThat(AiAutoOrders.cadenceSlots("L/X/V 19:00 · historias M/J 13:00")).containsExactly(
                java.util.Map.entry(DayOfWeek.MONDAY, LocalTime.of(19, 0)), java.util.Map.entry(DayOfWeek.WEDNESDAY, LocalTime.of(19, 0)),
                java.util.Map.entry(DayOfWeek.FRIDAY, LocalTime.of(19, 0)), java.util.Map.entry(DayOfWeek.TUESDAY, LocalTime.of(13, 0)),
                java.util.Map.entry(DayOfWeek.THURSDAY, LocalTime.of(13, 0)));
        assertThat(AiAutoOrders.cadenceSlots("x/v a las 19:00")).containsExactly(
                java.util.Map.entry(DayOfWeek.WEDNESDAY, LocalTime.of(19, 0)), java.util.Map.entry(DayOfWeek.FRIDAY, LocalTime.of(19, 0)));
        assertThat(AiAutoOrders.cadenceSlots("s, d a la 9:05")).containsExactly(
                java.util.Map.entry(DayOfWeek.SATURDAY, LocalTime.of(9, 5)), java.util.Map.entry(DayOfWeek.SUNDAY, LocalTime.of(9, 5)));
        assertThat(AiAutoOrders.cadenceSlots("L-M 23:59")).containsExactly(
                java.util.Map.entry(DayOfWeek.MONDAY, LocalTime.of(23, 59)), java.util.Map.entry(DayOfWeek.TUESDAY, LocalTime.of(23, 59)));
    }

    @Test
    void aCadenceWithoutRecognizableDaysAndHoursGivesNoSlots() {
        assertThat(AiAutoOrders.cadenceSlots(null)).isEmpty();
        assertThat(AiAutoOrders.cadenceSlots("")).isEmpty();
        assertThat(AiAutoOrders.cadenceSlots("los lunes por la tarde")).isEmpty();
        assertThat(AiAutoOrders.cadenceSlots("lunes 19:00")).isEmpty();
        assertThat(AiAutoOrders.cadenceSlots("L 24:00")).isEmpty();
        assertThat(AiAutoOrders.cadenceSlots("L 19:60")).isEmpty();
        // Una hora inválida no impide que se lea la siguiente
        assertThat(AiAutoOrders.cadenceSlots("L 25:00 · M 10:00")).containsExactly(java.util.Map.entry(DayOfWeek.TUESDAY, LocalTime.of(10, 0)));
    }

    @Test
    void theFirstCadenceDateIsTheFirstSlotThatLeavesTheMarginAfterThePickup() {
        // Miércoles 2 de diciembre a las 10:00: la recogida completa es a las 20:30 y con 30 minutos de margen, a las 21:00
        ZonedDateTime now = at("2026-12-02T10:00");
        LocalDate ends = day("2027-01-31");
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-02"), ends, "X 21:00", LEAD)).contains(day("2026-12-02"));
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-02"), ends, "X 20:59", LEAD)).contains(day("2026-12-09"));
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-02"), ends, "X 19:00", LEAD)).contains(day("2026-12-09"));
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-02"), ends, "J 08:00", LEAD)).contains(day("2026-12-03"));
        // Si empieza más tarde, se cuenta desde su inicio
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-14"), ends, "X 19:00", LEAD)).contains(day("2026-12-16"));
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-02"), ends, "L/J 10:00", LEAD)).contains(day("2026-12-03"));
    }

    @Test
    void theFirstCadenceDateStopsAtTheEndOfThePromotionAndNeedsAReadableCadence() {
        ZonedDateTime now = at("2026-12-02T10:00");
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-02"), day("2026-12-08"), "X 19:00", LEAD)).isEmpty();
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-02"), day("2026-12-09"), "X 19:00", LEAD)).contains(day("2026-12-09"));
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-02"), day("2027-01-31"), null, LEAD)).isEmpty();
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-02"), day("2027-01-31"), "sin horas", LEAD)).isEmpty();
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-02"), day("2026-12-01"), "X 21:00", LEAD)).isEmpty();
    }

    @Test
    void theMarginOfThePublicationMovesTheFirstCadenceDate() {
        ZonedDateTime now = at("2026-12-02T10:00");
        // La recogida es a las 20:30: con una hora y media de margen el hueco de las 21:00 ya no vale, el de las 22:00 sí
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-02"), day("2027-01-31"), "X 21:00", Duration.ofMinutes(90)))
                .contains(day("2026-12-09"));
        assertThat(AiAutoOrders.firstCadenceDate(now, day("2026-12-02"), day("2027-01-31"), "X 22:00", Duration.ofMinutes(90)))
                .contains(day("2026-12-02"));
    }

    // ------------------------------------------------------------------ Hueco para proponer

    @Test
    void thereIsRoomWhileTheLastDayEndsAfterThePickupPlusTheMargin() {
        // Domingo por la noche: la recogida es a las 0:30 del lunes, así que con ese margen el domingo ya no cabe
        ZonedDateTime sundayNight = at("2026-12-06T22:00");
        assertThat(AiAutoOrders.hasRoom(sundayNight, day("2026-12-06"), LEAD)).isFalse();
        assertThat(AiAutoOrders.hasRoom(sundayNight, day("2026-12-07"), LEAD)).isTrue();
        assertThat(AiAutoOrders.hasRoom(at("2026-12-02T10:00"), day("2026-12-02"), LEAD)).isTrue();
    }

    @Test
    void theRoomIsExactAtTheBoundaryOfTheLastDay() {
        // Recogida a las 20:30 del 2 de diciembre: con 3 h 30 min de margen coincide con el fin del día
        ZonedDateTime now = at("2026-12-02T10:00");
        assertThat(AiAutoOrders.hasRoom(now, day("2026-12-02"), Duration.ofMinutes(210))).isTrue();
        assertThat(AiAutoOrders.hasRoom(now, day("2026-12-02"), Duration.ofMinutes(211))).isFalse();
    }

    // ------------------------------------------------------------------ Primera semana de una promoción

    @Test
    void theFirstWeekIsDueFromTheMondayBeforeAtSixInTheEvening() {
        LocalDate starts = day("2026-12-14");
        LocalDate ends = day("2027-01-31");
        assertThat(AiAutoOrders.firstWeek(at("2026-12-07T17:59"), starts, ends, LEAD)).isEmpty();
        assertThat(AiAutoOrders.firstWeek(at("2026-12-07T18:00"), starts, ends, LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-14"), day("2026-12-20")));
        // A mitad de semana solo quedan los días que faltan
        assertThat(AiAutoOrders.firstWeek(at("2026-12-16T10:00"), starts, ends, LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-16"), day("2026-12-20")));
        assertThat(AiAutoOrders.firstWeek(at("2026-12-20T10:00"), starts, ends, LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-20"), day("2026-12-20")));
        // Pasada la semana, ya no es «primera»
        assertThat(AiAutoOrders.firstWeek(at("2026-12-21T10:00"), starts, ends, LEAD)).isEmpty();
    }

    @Test
    void theFirstWeekStartsOnTheStartDateOfThePromotionAndEndsWhereItEnds() {
        assertThat(AiAutoOrders.firstWeek(at("2026-12-14T10:00"), day("2026-12-16"), day("2027-01-31"), LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-16"), day("2026-12-20")));
        assertThat(AiAutoOrders.firstWeek(at("2026-12-14T10:00"), day("2026-12-16"), day("2026-12-18"), LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-16"), day("2026-12-18")));
        // Una promoción que ya terminó no tiene primera semana
        assertThat(AiAutoOrders.firstWeek(at("2026-12-19T10:00"), day("2026-12-16"), day("2026-12-18"), LEAD)).isEmpty();
        assertThat(AiAutoOrders.firstWeek(at("2026-12-18T23:00"), day("2026-12-16"), day("2026-12-18"), LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-18"), day("2026-12-18")));
    }

    @Test
    void theFirstWindowStretchesToTheFirstCadenceDateWhenItFallsAfterSunday() {
        ZonedDateTime now = at("2026-12-14T10:00");
        LocalDate starts = day("2026-12-16");
        LocalDate ends = day("2027-01-31");
        // Solo hay hueco los lunes: el siguiente es el 21
        assertThat(AiAutoOrders.firstWeek(now, starts, ends, "L 19:00", LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-16"), day("2026-12-21")));
        // Si la cadencia tiene hueco dentro de la semana, no se amplía
        assertThat(AiAutoOrders.firstWeek(now, starts, ends, "V 19:00", LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-16"), day("2026-12-20")));
        assertThat(AiAutoOrders.firstWeek(now, starts, ends, "D 19:00", LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-16"), day("2026-12-20")));
        // Sin cadencia legible tampoco
        assertThat(AiAutoOrders.firstWeek(now, starts, ends, null, LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-16"), day("2026-12-20")));
        assertThat(AiAutoOrders.firstWeek(now, starts, ends, "a diario", LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-16"), day("2026-12-20")));
        // Si la promoción acaba esa semana, no se amplía aunque la cadencia no tenga hueco
        assertThat(AiAutoOrders.firstWeek(now, starts, day("2026-12-18"), "L 19:00", LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-16"), day("2026-12-18")));
        // Ni pasa del fin de la promoción
        assertThat(AiAutoOrders.firstWeek(now, starts, day("2026-12-20"), "L 19:00", LEAD))
                .contains(new FirstWeek(day("2026-12-14"), day("2026-12-16"), day("2026-12-20")));
    }

    @Test
    void askingForTheFirstWeekCreatesTheOrderAndRegistersIt() {
        now("2026-12-14T10:00");
        when(promotions.cadenceOf("p1")).thenReturn(null);

        FirstWeekResult result = engine().requestFirstWeek("p1", day("2026-12-16"), day("2027-01-31"), at("2026-12-14T10:00"));

        assertThat(result).isEqualTo(FirstWeekResult.REQUESTED);
        Order order = only();
        assertThat(order.promotionId()).isEqualTo("p1");
        assertThat(order.type()).isEqualTo(AiRequestType.WEEKLY_PROPOSALS);
        assertThat(order.title()).isEqualTo("Propuestas de la primera semana · del 16 al 20 dic");
        assertThat(order.goal()).isEqualTo("La promoción empieza ahora: propón sus publicaciones del 2026-12-16 al 2026-12-20, según su cadencia, "
                + "sus objetivos, sus hitos y su memoria editorial. No propongas nada antes del 2026-12-16.");
        assertThat(order.inputs()).containsExactly("2026-12-14");
        assertThat(done.saved).containsExactly(new AiAutoOrder("p1", "WEEKLY_PROPOSALS", day("2026-12-14"), "task-1", clock.instant()));
        assertThat(transactionManager.committed).isEqualTo(1);
    }

    @Test
    void anExtendedFirstWindowAlsoRegistersWhereItEndedAndAsksWithBothDates() {
        now("2026-12-14T10:00");
        when(promotions.cadenceOf("p1")).thenReturn("L 19:00");

        FirstWeekResult result = engine().requestFirstWeek("p1", day("2026-12-16"), day("2027-01-31"), at("2026-12-14T10:00"));

        assertThat(result).isEqualTo(FirstWeekResult.REQUESTED);
        Order order = only();
        assertThat(order.title()).isEqualTo("Propuestas de la primera semana · del 16 al 21 dic");
        assertThat(order.goal()).contains("del 2026-12-16 al 2026-12-21").contains("No propongas nada antes del 2026-12-16.");
        assertThat(order.inputs()).containsExactly("2026-12-14", "2026-12-21");
        assertThat(done.saved).containsExactly(
                new AiAutoOrder("p1", "WEEKLY_PROPOSALS", day("2026-12-14"), "task-1", clock.instant()),
                new AiAutoOrder("p1", "FIRST_WINDOW_END", day("2026-12-21"), "task-1", clock.instant()));
    }

    @Test
    void theFirstWeekIsNotAskedTwiceNorWhenNotDueNorWithoutRoom() {
        now("2026-12-14T10:00");
        AiAutoOrders engine = engine();
        assertThat(engine.requestFirstWeek("p1", day("2026-12-16"), day("2027-01-31"), at("2026-12-14T10:00"))).isEqualTo(FirstWeekResult.REQUESTED);
        assertThat(engine.requestFirstWeek("p1", day("2026-12-16"), day("2027-01-31"), at("2026-12-14T10:00")))
                .isEqualTo(FirstWeekResult.ALREADY_REQUESTED);
        assertThat(submitted).hasSize(1);
        assertThat(engine.requestFirstWeek("p2", day("2027-01-11"), day("2027-02-28"), at("2026-12-14T10:00"))).isEqualTo(FirstWeekResult.NOT_DUE);
        // Un día solo, el mismo día por la noche: la recogida llega después de que acabe
        assertThat(engine.requestFirstWeek("p3", day("2026-12-14"), day("2026-12-14"), at("2026-12-14T23:00"))).isEqualTo(FirstWeekResult.NO_ROOM);
        assertThat(submitted).hasSize(1);
    }

    @Test
    void withoutRoomTheFirstWeekIsReportedEvenIfItWasAlreadyRegistered() {
        now("2026-12-14T23:00");
        seed("p3", "WEEKLY_PROPOSALS", "2026-12-14");
        assertThat(engine().requestFirstWeek("p3", day("2026-12-14"), day("2026-12-14"), at("2026-12-14T23:00"))).isEqualTo(FirstWeekResult.NO_ROOM);
    }

    // ------------------------------------------------------------------ Semana en curso de una promoción vigente

    @Test
    void aPromotionAlreadyRunningGetsTheRestOfTheCurrentWeek() {
        now("2026-12-09T10:00");

        FirstWeekResult result = engine().requestCurrentWeek("p1", day("2026-11-02"), day("2027-01-31"), at("2026-12-09T10:00"));

        assertThat(result).isEqualTo(FirstWeekResult.REQUESTED);
        Order order = only();
        assertThat(order.type()).isEqualTo(AiRequestType.WEEKLY_PROPOSALS);
        assertThat(order.title()).isEqualTo("Propuestas de lo que queda de la semana · del 9 al 13 dic");
        assertThat(order.goal()).isEqualTo("La promoción ya está en marcha y sus propuestas de esta semana no se habían pedido: propón sus "
                + "publicaciones del 2026-12-09 al 2026-12-13, según su cadencia, sus objetivos, sus hitos y su memoria editorial. "
                + "No propongas nada antes del 2026-12-09.");
        assertThat(order.inputs()).containsExactly("2026-12-07", "2026-12-13", "2026-12-09");
        assertThat(done.saved).containsExactly(new AiAutoOrder("p1", "WEEKLY_PROPOSALS", day("2026-12-07"), "task-1", clock.instant()));
    }

    @Test
    void theRestOfTheWeekStopsWhereThePromotionEnds() {
        now("2026-12-09T10:00");
        assertThat(engine().requestCurrentWeek("p1", day("2026-11-02"), day("2026-12-11"), at("2026-12-09T10:00"))).isEqualTo(FirstWeekResult.REQUESTED);
        Order order = only();
        assertThat(order.title()).isEqualTo("Propuestas de lo que queda de la semana · del 9 al 11 dic");
        assertThat(order.goal()).contains("del 2026-12-09 al 2026-12-11");
        assertThat(order.inputs()).containsExactly("2026-12-07", "2026-12-13", "2026-12-09");
    }

    @Test
    void thePromotionsThatStartThisWeekOrLaterOrAlreadyEndedAreNotDueForTheCurrentWeek() {
        now("2026-12-09T10:00");
        AiAutoOrders engine = engine();
        ZonedDateTime now = at("2026-12-09T10:00");
        assertThat(engine.requestCurrentWeek("p1", day("2026-12-07"), day("2027-01-31"), now)).isEqualTo(FirstWeekResult.NOT_DUE);
        assertThat(engine.requestCurrentWeek("p1", day("2026-12-08"), day("2027-01-31"), now)).isEqualTo(FirstWeekResult.NOT_DUE);
        assertThat(engine.requestCurrentWeek("p1", day("2026-12-14"), day("2027-01-31"), now)).isEqualTo(FirstWeekResult.NOT_DUE);
        assertThat(engine.requestCurrentWeek("p1", day("2026-11-02"), day("2026-12-08"), now)).isEqualTo(FirstWeekResult.NOT_DUE);
        // El último día de la promoción todavía cuenta
        assertThat(engine.requestCurrentWeek("p2", day("2026-11-02"), day("2026-12-09"), now)).isEqualTo(FirstWeekResult.REQUESTED);
        assertThat(submitted).hasSize(1);
        assertThat(only().title()).isEqualTo("Propuestas de lo que queda de la semana · del 9 al 9 dic");
    }

    @Test
    void theCurrentWeekIsNotAskedTwiceAndNeedsRoom() {
        now("2026-12-09T10:00");
        seed("p1", "WEEKLY_PROPOSALS", "2026-12-07");
        AiAutoOrders engine = engine();
        assertThat(engine.requestCurrentWeek("p1", day("2026-11-02"), day("2027-01-31"), at("2026-12-09T10:00")))
                .isEqualTo(FirstWeekResult.ALREADY_REQUESTED);
        // Domingo por la noche: ya no cabe nada
        assertThat(engine.requestCurrentWeek("p2", day("2026-11-02"), day("2027-01-31"), at("2026-12-13T22:00"))).isEqualTo(FirstWeekResult.NO_ROOM);
        assertThat(submitted).isEmpty();
    }

    @Test
    void aFirstWindowThatInvadedThisWeekIsNotAskedAgain() {
        now("2026-12-09T10:00");
        seed("p1", "FIRST_WINDOW_END", "2026-12-10");
        AiAutoOrders engine = engine();

        assertThat(engine.requestCurrentWeek("p1", day("2026-11-02"), day("2027-01-31"), at("2026-12-09T10:00"))).isEqualTo(FirstWeekResult.REQUESTED);

        Order order = only();
        assertThat(order.title()).isEqualTo("Propuestas de lo que queda de la semana · del 11 al 13 dic");
        assertThat(order.inputs()).containsExactly("2026-12-07", "2026-12-13", "2026-12-11");
    }

    @Test
    void theCoveredDaysOnlyMoveTheStartWhenTheyReachToday() {
        now("2026-12-09T10:00");
        // Cubierto hasta el 7 (el lunes de esta semana): el 8 ya pasó, se pide desde hoy
        seed("p1", "FIRST_WINDOW_END", "2026-12-07");
        // Una ventana de otra semana no cuenta
        seed("p2", "FIRST_WINDOW_END", "2026-12-06");
        // Cubierto hasta ayer: se pide desde hoy
        seed("p3", "FIRST_WINDOW_END", "2026-12-08");
        AiAutoOrders engine = engine();
        ZonedDateTime now = at("2026-12-09T10:00");
        for (String p : List.of("p1", "p2", "p3")) {
            assertThat(engine.requestCurrentWeek(p, day("2026-11-02"), day("2027-01-31"), now)).as(p).isEqualTo(FirstWeekResult.REQUESTED);
        }
        assertThat(submitted).extracting(o -> o.inputs().get(2)).containsExactly("2026-12-09", "2026-12-09", "2026-12-09");
    }

    @Test
    void ifTheFirstWindowAlreadyCoversTheWholeWeekNothingIsAsked() {
        now("2026-12-09T10:00");
        seed("p1", "FIRST_WINDOW_END", "2026-12-13");
        seed("p2", "FIRST_WINDOW_END", "2026-12-20");
        AiAutoOrders engine = engine();
        ZonedDateTime now = at("2026-12-09T10:00");
        assertThat(engine.requestCurrentWeek("p1", day("2026-11-02"), day("2027-01-31"), now)).isEqualTo(FirstWeekResult.ALREADY_REQUESTED);
        assertThat(engine.requestCurrentWeek("p2", day("2026-11-02"), day("2027-01-31"), now)).isEqualTo(FirstWeekResult.ALREADY_REQUESTED);
        assertThat(submitted).isEmpty();
    }

    @Test
    void theLatestCoveredDayWins() {
        now("2026-12-09T10:00");
        seed("p1", "FIRST_WINDOW_END", "2026-12-10");
        seed("p1", "FIRST_WINDOW_END", "2026-12-12");
        seed("p1", "FIRST_WINDOW_END", "2026-12-11");
        assertThat(engine().requestCurrentWeek("p1", day("2026-11-02"), day("2027-01-31"), at("2026-12-09T10:00"))).isEqualTo(FirstWeekResult.REQUESTED);
        assertThat(only().inputs()).containsExactly("2026-12-07", "2026-12-13", "2026-12-13");
    }

    // ------------------------------------------------------------------ Propuestas y balance semanales

    @Test
    void aWeeklyOrderIsCreatedOnceWithItsTitleGoalAndInputs() {
        now("2026-12-10T10:00");
        AiAutoOrders engine = engine();
        assertThat(engine.requestNextWeekProposals("p1", day("2026-12-14"))).isEqualTo(WeekResult.REQUESTED);

        Order order = only();
        assertThat(order.title()).isEqualTo("Propuestas de la semana · semana del 14 dic");
        assertThat(order.goal()).isEqualTo("Propón las publicaciones de la semana del 2026-12-14 para esta promoción, según su cadencia, "
                + "sus objetivos, sus hitos y su memoria editorial.");
        assertThat(order.inputs()).containsExactly("2026-12-14");
        assertThat(done.saved).containsExactly(new AiAutoOrder("p1", "WEEKLY_PROPOSALS", day("2026-12-14"), "task-1", clock.instant()));
        assertThat(transactionManager.committed).isEqualTo(1);

        assertThat(engine.requestNextWeekProposals("p1", day("2026-12-14"))).isEqualTo(WeekResult.ALREADY_REQUESTED);
        assertThat(submitted).hasSize(1);
    }

    @Test
    void aWeeklyOrderWaitsWhileItsHandlerHasNothingToDo() {
        now("2026-12-10T10:00");
        handler(AiRequestType.WEEKLY_PROPOSALS, false);
        AiAutoOrders engine = engine();
        assertThat(engine.requestNextWeekProposals("p1", day("2026-12-14"))).isEqualTo(WeekResult.NOT_READY);
        assertThat(submitted).isEmpty();
        assertThat(done.saved).isEmpty();
        verify(registered.get(AiRequestType.WEEKLY_PROPOSALS)).readyForAutoOrder("p1", day("2026-12-14"));

        handler(AiRequestType.WEEKLY_PROPOSALS, true);
        assertThat(engine.requestNextWeekProposals("p1", day("2026-12-14"))).isEqualTo(WeekResult.REQUESTED);
    }

    @Test
    void theRegistryIsLookedAtBeforeAskingTheHandler() {
        now("2026-12-10T10:00");
        AiTypeHandler handler = handler(AiRequestType.WEEKLY_PROPOSALS, true);
        seed("p1", "WEEKLY_PROPOSALS", "2026-12-14");
        assertThat(engine().requestNextWeekProposals("p1", day("2026-12-14"))).isEqualTo(WeekResult.ALREADY_REQUESTED);
        verify(handler, never()).readyForAutoOrder(anyString(), any());
    }

    @Test
    void theProposalsStartTheDayAfterWhereAnExtendedFirstWindowEnded() {
        now("2026-12-10T10:00");
        seed("p1", "FIRST_WINDOW_END", "2026-12-16");
        seed("p2", "FIRST_WINDOW_END", "2026-12-14");
        seed("p3", "FIRST_WINDOW_END", "2026-12-13");
        AiAutoOrders engine = engine();

        assertThat(engine.requestNextWeekProposals("p1", day("2026-12-14"))).isEqualTo(WeekResult.REQUESTED);
        assertThat(engine.requestNextWeekProposals("p2", day("2026-12-14"))).isEqualTo(WeekResult.REQUESTED);
        assertThat(engine.requestNextWeekProposals("p3", day("2026-12-14"))).isEqualTo(WeekResult.REQUESTED);

        Order first = submitted.get(0);
        assertThat(first.goal()).isEqualTo("Propón las publicaciones de la semana del 2026-12-14 para esta promoción "
                + "(desde el 2026-12-17: los días anteriores ya los cubre la primera semana), según su cadencia, sus objetivos, "
                + "sus hitos y su memoria editorial.");
        assertThat(first.inputs()).containsExactly("2026-12-14", "2026-12-20", "2026-12-17");
        assertThat(submitted.get(1).goal()).contains("(desde el 2026-12-15:");
        assertThat(submitted.get(1).inputs()).containsExactly("2026-12-14", "2026-12-20", "2026-12-15");
        // Lo cubierto antes de esa semana no cuenta
        assertThat(submitted.get(2).goal()).doesNotContain("desde el");
        assertThat(submitted.get(2).inputs()).containsExactly("2026-12-14");
    }

    @Test
    void ifTheFirstWindowAlreadyReachesTheEndOfNextWeekNothingIsAsked() {
        now("2026-12-10T10:00");
        seed("p1", "FIRST_WINDOW_END", "2026-12-20");
        seed("p2", "FIRST_WINDOW_END", "2026-12-27");
        AiAutoOrders engine = engine();
        assertThat(engine.requestNextWeekProposals("p1", day("2026-12-14"))).isEqualTo(WeekResult.NOT_READY);
        assertThat(engine.requestNextWeekProposals("p2", day("2026-12-14"))).isEqualTo(WeekResult.NOT_READY);
        assertThat(submitted).isEmpty();
        assertThat(done.saved).hasSize(2);
    }

    @Test
    void theBalanceIsNotAffectedByAFirstWindowAndNamesLastWeek() {
        now("2026-12-08T10:00");
        seed("p1", "FIRST_WINDOW_END", "2026-12-02");
        when(promotions.activeBetween(day("2026-11-30"), day("2026-12-06"))).thenReturn(List.of("p1"));

        assertThat(engine().createDue()).isEqualTo(1);

        Order order = only();
        assertThat(order.type()).isEqualTo(AiRequestType.WEEKLY_BALANCE);
        assertThat(order.title()).isEqualTo("Balance semanal · semana del 30 nov");
        assertThat(order.goal()).isEqualTo("Haz el balance de la semana del 2026-11-30 de esta promoción: qué se publicó, qué falló y "
                + "qué conviene cambiar. Sin inventar cifras.");
        assertThat(order.inputs()).containsExactly("2026-11-30");
    }

    // ------------------------------------------------------------------ La ronda completa

    @Test
    void theRoundAsksTheBalanceForActivePromotionsAndTheProposalsForActiveAndPlannedOnes() {
        now("2026-12-08T10:00");
        when(promotions.activeBetween(day("2026-11-30"), day("2026-12-06"))).thenReturn(List.of("p1", "p2"));
        when(promotions.proposableBetween(day("2026-12-14"), day("2026-12-20"))).thenReturn(List.of("p1", "p3"));

        int created = engine().createDue();

        assertThat(created).isEqualTo(4);
        assertThat(submitted).extracting(Order::promotionId, Order::type).containsExactly(
                org.assertj.core.groups.Tuple.tuple("p1", AiRequestType.WEEKLY_BALANCE), org.assertj.core.groups.Tuple.tuple("p2", AiRequestType.WEEKLY_BALANCE),
                org.assertj.core.groups.Tuple.tuple("p1", AiRequestType.WEEKLY_PROPOSALS), org.assertj.core.groups.Tuple.tuple("p3", AiRequestType.WEEKLY_PROPOSALS));
        assertThat(done.saved).extracting(AiAutoOrder::taskId).containsExactly("task-1", "task-2", "task-3", "task-4");
        assertThat(done.saved).extracting(AiAutoOrder::weekStart).containsExactly(day("2026-11-30"), day("2026-11-30"), day("2026-12-14"), day("2026-12-14"));
        // Otra ronda no repite nada
        assertThat(engine().createDue()).isZero();
        assertThat(submitted).hasSize(4);
    }

    @Test
    void theRoundOnlyCountsWhatWasReallyCreated() {
        now("2026-12-08T10:00");
        when(promotions.activeBetween(day("2026-11-30"), day("2026-12-06"))).thenReturn(List.of("p1", "p2"));
        handler(AiRequestType.WEEKLY_BALANCE, false);
        seed("p1", "WEEKLY_PROPOSALS", "2026-12-14");
        when(promotions.proposableBetween(day("2026-12-14"), day("2026-12-20"))).thenReturn(List.of("p1", "p3"));

        assertThat(engine().createDue()).isEqualTo(1);
        assertThat(submitted).extracting(Order::promotionId, Order::type)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("p3", AiRequestType.WEEKLY_PROPOSALS));
    }

    @Test
    void onMondayMorningNothingWeeklyIsAskedAndAtNineOnlyTheBalanceIs() {
        now("2026-12-07T08:59");
        when(promotions.activeBetween(day("2026-11-30"), day("2026-12-06"))).thenReturn(List.of("p1"));
        when(promotions.proposableBetween(day("2026-12-14"), day("2026-12-20"))).thenReturn(List.of("p1"));
        assertThat(engine().createDue()).isZero();

        now("2026-12-07T09:00");
        assertThat(engine().createDue()).isEqualTo(1);
        assertThat(only().type()).isEqualTo(AiRequestType.WEEKLY_BALANCE);

        now("2026-12-07T18:00");
        assertThat(engine().createDue()).isEqualTo(1);
        assertThat(submitted.getLast().type()).isEqualTo(AiRequestType.WEEKLY_PROPOSALS);
    }

    @Test
    void theRoundAsksTheFirstWeekBeforeTheWeeklyProposalsAndDoesNotRepeatThem() {
        now("2026-12-07T18:00");
        when(promotions.proposableDates()).thenReturn(List.of(new PromotionDates("p1", day("2026-12-16"), day("2027-01-31"))));
        when(promotions.cadenceOf("p1")).thenReturn("L 19:00");
        when(promotions.proposableBetween(day("2026-12-14"), day("2026-12-20"))).thenReturn(List.of("p1"));

        assertThat(engine().createDue()).isEqualTo(1);

        Order order = only();
        assertThat(order.title()).startsWith("Propuestas de la primera semana");
        assertThat(order.inputs()).containsExactly("2026-12-14", "2026-12-21");
    }

    @Test
    void theFirstWeekPassCountsEachPromotionTwiceAtMostOneForEachKindOfRequest() {
        now("2026-12-09T10:00");
        when(promotions.proposableDates()).thenReturn(List.of(
                new PromotionDates("new", day("2026-12-14"), day("2027-01-31")),
                new PromotionDates("running", day("2026-11-02"), day("2027-01-31")),
                new PromotionDates("far", day("2027-02-01"), day("2027-03-31")),
                new PromotionDates("done", day("2026-10-01"), day("2026-11-30"))));
        // «new» empieza el 14: su lunes anterior a las 18:00 ya pasó el 7, así que toca ya
        when(promotions.cadenceOf(anyString())).thenReturn(null);

        int n = engine().createFirstWeeks(at("2026-12-09T10:00"));

        assertThat(n).isEqualTo(2);
        assertThat(submitted).extracting(Order::promotionId, Order::title).containsExactly(
                org.assertj.core.groups.Tuple.tuple("new", "Propuestas de la primera semana · del 14 al 20 dic"),
                org.assertj.core.groups.Tuple.tuple("running", "Propuestas de lo que queda de la semana · del 9 al 13 dic"));
    }

    // ------------------------------------------------------------------ Promociones que empiezan

    @Test
    void aPromotionThatStartsTodayIsActivatedAndNotedOnceForThatDay() {
        now("2026-12-08T10:00");
        when(activation.activateStarted(day("2026-12-08"))).thenReturn(List.of("p1", "p2"));
        seed("p2", AiAutoStartedService.TYPE, "2026-12-08");

        engine().createDue();
        engine().createDue();

        assertThat(done.saved).containsExactly(
                new AiAutoOrder("p2", AiAutoStartedService.TYPE, day("2026-12-08"), "viejo", Instant.EPOCH),
                new AiAutoOrder("p1", AiAutoStartedService.TYPE, day("2026-12-08"), null, clock.instant()));
    }

    @Test
    void theDayOfTheNoteIsTheSpanishOneEvenIfTheClockRunsInAnotherZone() {
        // 23:30 UTC del 8 son las 0:30 del 9 en España
        clock = Clock.fixed(Instant.parse("2026-12-08T23:30:00Z"), ZoneOffset.UTC);
        when(activation.activateStarted(any())).thenReturn(List.of("p1"));
        auto();

        auto.createDue();

        verify(activation).activateStarted(day("2026-12-08"));
        assertThat(done.saved).extracting(AiAutoOrder::weekStart).containsExactly(day("2026-12-09"));
    }

    // ------------------------------------------------------------------ spec.json por lotes

    @Test
    void withoutAHandlerForTheSpecNothingIsAskedAndThePromotionsAreNotEvenListed() {
        now("2026-12-08T10:00");
        assertThat(engine().createSpecBatches(at("2026-12-08T10:00"))).isZero();
        verify(promotions, never()).proposableBetween(any(), any());
    }

    @Test
    void eachPromotionWithAPendingBatchGetsASpecOrder() {
        now("2026-12-08T10:00");
        AiTypeHandler spec = handler(AiRequestType.WEEKLY_SPEC, true);
        ZonedDateTime now = at("2026-12-08T10:00");
        when(promotions.proposableBetween(day("2026-12-08"), day("2076-12-08"))).thenReturn(List.of("p1", "p2", "p3"));
        when(spec.autoOrderBatch("p1", now.toInstant())).thenReturn(List.of("pub1", "pub2", "pub3"));
        when(spec.autoOrderBatch("p2", now.toInstant())).thenReturn(List.of());
        when(spec.autoOrderBatch("p3", now.toInstant())).thenReturn(List.of("pub9"));

        int n = engine().createSpecBatches(now);

        assertThat(n).isEqualTo(2);
        assertThat(submitted).hasSize(2);
        Order first = submitted.get(0);
        assertThat(first.promotionId()).isEqualTo("p1");
        assertThat(first.type()).isEqualTo(AiRequestType.WEEKLY_SPEC);
        assertThat(first.title()).isEqualTo("spec.json por lotes · 3 publicaciones");
        assertThat(first.goal()).isEqualTo("Prepara el spec.json de piezas de estas 3 publicaciones de la promoción "
                + "(las de «inputs.publications», con sus fechas), con el material de sus carpetas y sus normas.");
        assertThat(first.inputs()).containsExactly("pub1", "pub2", "pub3");
        assertThat(submitted.get(1).title()).isEqualTo("spec.json por lotes · 1 publicación");
        assertThat(submitted.get(1).goal()).contains("de estas 1 publicaciones");
        assertThat(submitted.get(1).inputs()).containsExactly("pub9");
        // El lote no se registra: los encargos abiertos ya cuentan para no repetirlo
        assertThat(done.saved).isEmpty();
        assertThat(transactionManager.committed).isEqualTo(2);
    }

    @Test
    void aFailingPromotionIsSkippedAndTheRestStillGetTheirSpec() {
        now("2026-12-08T10:00");
        AiTypeHandler spec = handler(AiRequestType.WEEKLY_SPEC, true);
        ZonedDateTime now = at("2026-12-08T10:00");
        when(promotions.proposableBetween(day("2026-12-08"), day("2076-12-08"))).thenReturn(List.of("rota", "p2", "sin-cola"));
        when(spec.autoOrderBatch("rota", now.toInstant())).thenThrow(new IllegalStateException("sin datos"));
        when(spec.autoOrderBatch("p2", now.toInstant())).thenReturn(List.of("pub1"));
        when(spec.autoOrderBatch("sin-cola", now.toInstant())).thenReturn(List.of("pub2"));
        AiAutoOrders engine = engine();
        doThrow(new IllegalStateException("sin cola")).when(orders).submitInternal(eq("sin-cola"), any(), anyString(), anyString(), anyList());

        int n = engine.createSpecBatches(now);

        assertThat(n).isEqualTo(1);
        assertThat(submitted).extracting(Order::promotionId).containsExactly("p2");
        assertThat(transactionManager.rolledBack).isEqualTo(1);
    }

    @Test
    void theRoundIncludesTheSpecBatches() {
        now("2026-12-10T10:00");
        AiTypeHandler spec = handler(AiRequestType.WEEKLY_SPEC, true);
        when(promotions.proposableBetween(day("2026-12-10"), day("2076-12-10"))).thenReturn(List.of("p1"));
        when(spec.autoOrderBatch("p1", clock.instant())).thenReturn(List.of("pub1"));
        assertThat(engine().createDue()).isEqualTo(1);
        assertThat(only().type()).isEqualTo(AiRequestType.WEEKLY_SPEC);
    }

    // ------------------------------------------------------------------ Transacciones

    @Test
    void ifCreatingAWeeklyOrderFailsNothingIsRegisteredAndTheErrorGoesUp() {
        now("2026-12-10T10:00");
        AiAutoOrders engine = engine();
        doThrow(new IllegalStateException("sin cola")).when(orders).submitInternal(anyString(), any(), anyString(), anyString(), anyList());

        assertThatThrownBy(() -> engine.requestNextWeekProposals("p1", day("2026-12-14"))).isInstanceOf(IllegalStateException.class)
                .hasMessage("sin cola");

        assertThat(done.saved).isEmpty();
        assertThat(transactionManager.rolledBack).isEqualTo(1);
        assertThat(transactionManager.committed).isZero();
    }

    private static java.util.Optional<FirstWeek> firstWeekFrom(int day, int hour, LocalDate startsOn, LocalDate endsOn, String cadence) {
        return AiAutoOrders.firstWeek(ZonedDateTime.of(2026, 11, day, hour, 0, 0, 0, MADRID), startsOn, endsOn, cadence, FixedMargin.SIX_HOURS);
    }

    @Test
    void theCadenceIsReadFromFreeText() {
        assertThat(AiAutoOrders.cadenceSlots("x/v a las 19:00")).containsExactlyInAnyOrder(
                java.util.Map.entry(DayOfWeek.WEDNESDAY, LocalTime.of(19, 0)),
                java.util.Map.entry(DayOfWeek.FRIDAY, LocalTime.of(19, 0)));
        assertThat(AiAutoOrders.cadenceSlots("Posts L/X/V 19:00 · historias M/J 13:00")).hasSize(5);
        assertThat(AiAutoOrders.cadenceSlots("dos veces por semana")).isEmpty();
        assertThat(AiAutoOrders.cadenceSlots(null)).isEmpty();
    }

    @Test
    void aFirstWindowThatStartsOnADayWithoutCadenceIsExtendedToTheFirstCadenceDateWithMargin() {
        LocalDate week = LocalDate.of(2026, 11, 9), end = LocalDate.of(2026, 12, 31);
        assertThat(firstWeekFrom(15, 10, LocalDate.of(2026, 11, 15), end, "x/v a las 19:00"))
                .contains(new FirstWeek(week, LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 18)));
        assertThat(firstWeekFrom(13, 2, LocalDate.of(2026, 11, 13), end, "x/v a las 19:00"))
                .contains(new FirstWeek(week, LocalDate.of(2026, 11, 13), LocalDate.of(2026, 11, 15)));
        assertThat(firstWeekFrom(13, 10, LocalDate.of(2026, 11, 13), end, "x/v a las 19:00"))
                .contains(new FirstWeek(week, LocalDate.of(2026, 11, 13), LocalDate.of(2026, 11, 18)));
        assertThat(firstWeekFrom(15, 10, LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 17), "x/v a las 19:00"))
                .contains(new FirstWeek(week, LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 15)));
        assertThat(firstWeekFrom(15, 10, LocalDate.of(2026, 11, 15), end, "a menudo"))
                .contains(new FirstWeek(week, LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 15)));
    }
}
