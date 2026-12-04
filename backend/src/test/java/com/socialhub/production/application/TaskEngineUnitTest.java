package com.socialhub.production.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.socialhub.platform.AppModeHolder;
import com.socialhub.production.ResourceUnavailableException;
import com.socialhub.production.TaskExecutor;
import com.socialhub.production.TaskRun;
import com.socialhub.production.application.ProductionService.Claimed;
import com.socialhub.production.domain.events.ProductionEvents.TaskInterrupted;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

/** El motor de tareas sin Spring ni base de datos: un servicio simulado y ejecutores programables en hilos virtuales de verdad. */
class TaskEngineUnitTest {

    private static final long WAIT_MILLIS = 5_000;

    private final ProductionService production = mock(ProductionService.class);

    @AfterEach
    void resume() {
        AppModeHolder.resume();
        Thread.interrupted();
    }

    // ------------------------------------------------------------------ Apoyo

    interface Body {
        String run(TaskRun run) throws Exception;
    }

    static final class FakeExecutor implements TaskExecutor {
        private final String type;
        private final Duration timeout;
        private final Body body;
        final List<TaskRun> runs = new ArrayList<>();

        FakeExecutor(String type, Duration timeout, Body body) {
            this.type = type;
            this.timeout = timeout;
            this.body = body;
        }

        @Override public String type() { return type; }
        @Override public String agentName() { return "agente " + type; }
        @Override public Duration timeout() { return timeout; }

        @Override
        public String run(TaskRun run) throws Exception {
            synchronized (runs) { runs.add(run); }
            return body.run(run);
        }
    }

    private static FakeExecutor executor(String type, Body body) { return new FakeExecutor(type, Duration.ofMinutes(5), body); }

    private TaskEngine engine(int maxParallel, TaskExecutor... executors) { return new TaskEngine(production, List.of(executors), maxParallel); }

    private static Claimed claimed(String id, String type) { return new Claimed(id, type, "promo", List.of("a", "b")); }

    private void claims(Claimed... claimed) { when(production.claim(any(), anyInt())).thenReturn(List.of(claimed)).thenReturn(List.of()); }

    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > end) throw new AssertionError("La condición no se cumplió a tiempo");
            Thread.sleep(2);
        }
    }

    private static void await(CountDownLatch latch) throws InterruptedException {
        assertThat(latch.await(WAIT_MILLIS, TimeUnit.MILLISECONDS)).as("espera a que ocurra algo").isTrue();
    }

    /** Espera la interrupción cediendo el hilo, con un tope para que un fallo no deje el bucle girando. */
    private static void waitForInterruption() {
        long limit = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!Thread.currentThread().isInterrupted() && System.nanoTime() < limit) {
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Un cuerpo que se queda esperando hasta que lo interrumpen o lo sueltan. */
    private static Body blocked(CountDownLatch started, CountDownLatch release) {
        return run -> {
            started.countDown();
            release.await();
            return "fin";
        };
    }

    private void runOne(TaskEngine engine, Claimed claimed) throws InterruptedException {
        claims(claimed);
        engine.poll();
        waitUntil(() -> !engine.isRunning(claimed.id()));
    }

    // ------------------------------------------------------------------ Datos fijos

    @Test
    void itKnowsTheTypesItCanRunAndNothingIsRunningAtFirst() {
        TaskEngine engine = engine(2, executor("A", r -> "x"), executor("B", r -> "y"));
        assertThat(engine.types()).containsExactlyInAnyOrder("A", "B");
        assertThat(engine.isRunning("t1")).isFalse();
    }

    @Test
    void twoExecutorsForTheSameTypeAreRefused() {
        assertThatThrownBy(() -> engine(2, executor("A", r -> "x"), executor("A", r -> "y"))).isInstanceOf(IllegalStateException.class);
    }

    // ------------------------------------------------------------------ Tomar de la cola

    @Test
    void theFirstPollRecoversWhatWasLeftHalfDoneAndLaterPollsDoNot() {
        TaskEngine engine = engine(2, executor("A", r -> "x"));
        engine.poll();
        engine.poll();
        verify(production, times(1)).recoverAfterRestart(Set.of());
        verify(production, times(2)).claim(Set.of("A"), 2);
    }

    @Test
    void ifRecoveringFailsTheStepIsSkippedAndItIsTriedAgainNextTime() {
        when(production.recoverAfterRestart(any())).thenThrow(new IllegalStateException("base de datos caída")).thenReturn(0);
        TaskEngine engine = engine(2, executor("A", r -> "x"));
        engine.poll();
        verify(production, never()).claim(any(), anyInt());
        engine.poll();
        verify(production, times(2)).recoverAfterRestart(any());
        verify(production, times(1)).claim(Set.of("A"), 2);
    }

    @Test
    void ifAskingForTasksFailsTheErrorIsSwallowed() {
        when(production.claim(any(), anyInt())).thenThrow(new IllegalStateException("sin cola"));
        TaskEngine engine = engine(2, executor("A", r -> "x"));
        engine.poll();
        verify(production).claim(any(), anyInt());
    }

    @Test
    void withoutExecutorsNothingIsTaken() {
        TaskEngine engine = engine(2);
        engine.poll();
        verify(production, never()).claim(any(), anyInt());
    }

    @Test
    void atLeastOneTaskAtATimeEvenIfZeroIsConfigured() {
        TaskEngine engine = engine(0, executor("A", r -> "x"));
        engine.poll();
        verify(production).claim(Set.of("A"), 1);
        TaskEngine negative = engine(-3, executor("A", r -> "x"));
        negative.poll();
        verify(production, times(2)).claim(Set.of("A"), 1);
    }

    @Test
    void itOnlyAsksForAsManyTasksAsThereIsRoomFor() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        TaskEngine engine = engine(3, executor("A", blocked(started, release)));
        claims(claimed("t1", "A"));
        engine.poll();
        await(started);
        assertThat(engine.isRunning("t1")).isTrue();

        engine.poll();

        verify(production).claim(Set.of("A"), 3);
        verify(production).claim(Set.of("A"), 2);
        release.countDown();
        waitUntil(() -> !engine.isRunning("t1"));
    }

    @Test
    void whenThereIsNoRoomLeftNothingIsAskedFor() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        TaskEngine engine = engine(1, executor("A", blocked(started, release)));
        claims(claimed("t1", "A"));
        engine.poll();
        await(started);

        engine.poll();

        verify(production, times(1)).claim(any(), anyInt());
        release.countDown();
        waitUntil(() -> !engine.isRunning("t1"));
    }

    @Test
    void eachClaimedTaskGoesToTheExecutorOfItsType() throws Exception {
        FakeExecutor a = executor("A", r -> "de A");
        FakeExecutor b = executor("B", r -> "de B");
        TaskEngine engine = engine(2, a, b);
        claims(claimed("t1", "A"), claimed("t2", "B"));
        engine.poll();
        verify(production, timeout(WAIT_MILLIS)).finishRun("t1", "de A");
        verify(production, timeout(WAIT_MILLIS)).finishRun("t2", "de B");
        assertThat(a.runs).hasSize(1);
        assertThat(b.runs).hasSize(1);
        assertThat(a.runs.getFirst().taskId()).isEqualTo("t1");
        assertThat(b.runs.getFirst().taskId()).isEqualTo("t2");
    }

    @Test
    void whileTheEngineIsHaltedNothingIsDone() {
        AppModeHolder.halt("restaurando una copia");
        TaskEngine engine = engine(2, executor("A", r -> "x"));
        engine.poll();
        engine.requeueWhenFoldersAppear();
        verifyNoInteractions(production);
    }

    // ------------------------------------------------------------------ Lo que ve el ejecutor

    @Test
    void theExecutorSeesTheTaskAndItsLogAndProgressGoToTheService() throws Exception {
        AtomicReference<TaskRun> seen = new AtomicReference<>();
        TaskEngine engine = engine(2, executor("A", run -> {
            seen.set(run);
            run.log("Empiezo");
            run.progress(42.5);
            return "hecho";
        }));
        runOne(engine, claimed("t1", "A"));

        assertThat(seen.get().taskId()).isEqualTo("t1");
        assertThat(seen.get().promotionId()).isEqualTo("promo");
        assertThat(seen.get().inputs()).containsExactly("a", "b");
        verify(production).logRun("t1", "Empiezo");
        verify(production).reportProgress("t1", 42.5);
        verify(production).finishRun("t1", "hecho");
    }

    // ------------------------------------------------------------------ Cómo acaba una tarea

    @Test
    void aFinishedTaskSavesItsResultAndIsNoLongerRunning() throws Exception {
        TaskEngine engine = engine(2, executor("A", r -> "resultado"));
        runOne(engine, claimed("t1", "A"));
        verify(production).finishRun("t1", "resultado");
        verify(production, never()).failRun(anyString(), anyString());
        verify(production, never()).blockRun(anyString(), anyString(), anyString());
    }

    @Test
    void ifTheFolderIsMissingTheTaskIsBlockedWithItsReasonAndPathNotFailed() throws Exception {
        TaskEngine engine = engine(2, executor("A", r -> {
            throw new ResourceUnavailableException("G:/Mi unidad", "Drive no está abierto");
        }));
        runOne(engine, claimed("t1", "A"));
        verify(production).blockRun("t1", "Drive no está abierto", "G:/Mi unidad");
        verify(production, never()).failRun(anyString(), anyString());
        verify(production, never()).finishRun(anyString(), anyString());
    }

    @Test
    void anErrorFromTheExecutorFailsTheTaskWithItsMessageOrItsClassName() throws Exception {
        TaskEngine engine = engine(2, executor("A", r -> {
            throw new IllegalStateException("se rompió");
        }), executor("B", r -> {
            throw new IllegalArgumentException();
        }), executor("C", r -> {
            throw new StackOverflowError();
        }), executor("D", r -> {
            throw new AssertionError("fallo grave");
        }));
        runOne(engine, claimed("t1", "A"));
        runOne(engine, claimed("t2", "B"));
        runOne(engine, claimed("t3", "C"));
        runOne(engine, claimed("t4", "D"));
        verify(production).failRun("t1", "se rompió");
        verify(production).failRun("t2", "IllegalArgumentException");
        verify(production).failRun("t3", "StackOverflowError");
        verify(production).failRun("t4", "fallo grave");
        verify(production, never()).finishRun(anyString(), anyString());
    }

    @Test
    void ifItRunsOutOfTimeTheTaskFailsSayingHowMuchTimeItHad() throws Exception {
        FakeExecutor slow = new FakeExecutor("A", Duration.ofSeconds(1), run -> {
            Thread.sleep(60_000);
            return "nunca";
        });
        TaskEngine engine = engine(2, slow);
        runOne(engine, claimed("t1", "A"));
        verify(production).failRun("t1", "Tiempo agotado: más de 1 s");
        verify(production, never()).finishRun(anyString(), anyString());
    }

    @Test
    void anExecutorThatWrapsTheInterruptionStillCountsAsOutOfTime() throws Exception {
        FakeExecutor slow = new FakeExecutor("A", Duration.ofMillis(30), run -> {
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                throw new IllegalStateException("cancelado por dentro", e);
            }
            return "nunca";
        });
        TaskEngine engine = engine(2, slow);
        runOne(engine, claimed("t1", "A"));
        verify(production).failRun("t1", "Tiempo agotado: más de 0 s");
        verify(production, never()).failRun(eq("t1"), eq("cancelado por dentro"));
    }

    @Test
    void anExecutorThatIgnoresTheInterruptionAndReturnsStillFailsByTime() throws Exception {
        FakeExecutor stubborn = new FakeExecutor("A", Duration.ofMillis(30), run -> {
            waitForInterruption();
            return "tarde";
        });
        TaskEngine engine = engine(2, stubborn);
        runOne(engine, claimed("t1", "A"));
        verify(production).failRun("t1", "Tiempo agotado: más de 0 s");
        verify(production, never()).finishRun(anyString(), anyString());
    }

    @Test
    void aTaskThatFinishesBeforeItsTimeIsNotFailedWhenTheTimerGoesOff() throws Exception {
        FakeExecutor quick = new FakeExecutor("A", Duration.ofMillis(150), run -> "pronto");
        TaskEngine engine = engine(2, quick);
        runOne(engine, claimed("t1", "A"));
        Thread.sleep(400);
        verify(production).finishRun("t1", "pronto");
        verify(production, never()).failRun(anyString(), anyString());
    }

    @Test
    void theTimeOfOneTaskIsNotCountedAgainstAnotherOneThatReusesTheSlot() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        FakeExecutor first = new FakeExecutor("A", Duration.ofMillis(200), run -> "rápida");
        FakeExecutor second = new FakeExecutor("B", Duration.ofMinutes(5), blocked(started, release));
        TaskEngine engine = engine(1, first, second);
        runOne(engine, claimed("t1", "A"));
        claims(claimed("t1", "B"));
        engine.poll();
        await(started);
        Thread.sleep(400);
        assertThat(engine.isRunning("t1")).isTrue();
        release.countDown();
        verify(production, timeout(WAIT_MILLIS)).finishRun("t1", "fin");
        verify(production, never()).failRun(anyString(), anyString());
    }

    // ------------------------------------------------------------------ Pausar o cancelar

    @Test
    void whenRaulPausesOrCancelsARunningTaskItIsInterruptedAndNothingIsMarked() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        TaskEngine engine = engine(2, executor("A", run -> {
            started.countDown();
            Thread.sleep(60_000);
            return "nunca";
        }));
        claims(claimed("t1", "A"));
        engine.poll();
        await(started);

        engine.on(new TaskInterrupted("t1"));

        waitUntil(() -> !engine.isRunning("t1"));
        verify(production, never()).finishRun(anyString(), anyString());
        verify(production, never()).failRun(anyString(), anyString());
        verify(production, never()).blockRun(anyString(), anyString(), anyString());
    }

    @Test
    void ifTheExecutorIgnoresThePauseAndReturnsItsResultIsNotSaved() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        TaskEngine engine = engine(2, executor("A", run -> {
            started.countDown();
            waitForInterruption();
            return "ya da igual";
        }));
        claims(claimed("t1", "A"));
        engine.poll();
        await(started);

        engine.on(new TaskInterrupted("t1"));

        waitUntil(() -> !engine.isRunning("t1"));
        verify(production, never()).finishRun(anyString(), anyString());
        verify(production, never()).failRun(anyString(), anyString());
    }

    @Test
    void interruptingOneTaskLeavesTheOthersAloneAndAnUnknownOneDoesNothing() throws Exception {
        CountDownLatch started = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        TaskEngine engine = engine(2, executor("A", blocked(started, release)));
        claims(claimed("t1", "A"), claimed("t2", "A"));
        engine.poll();
        await(started);

        engine.on(new TaskInterrupted("t1"));
        engine.on(new TaskInterrupted("desconocida"));

        waitUntil(() -> !engine.isRunning("t1"));
        assertThat(engine.isRunning("t2")).isTrue();
        release.countDown();
        verify(production, timeout(WAIT_MILLIS)).finishRun("t2", "fin");
        verify(production, never()).finishRun(eq("t1"), anyString());
        verify(production, never()).failRun(anyString(), anyString());
    }

    // ------------------------------------------------------------------ Recuperar tras un cierre

    @Test
    void recoveringTellsTheServiceWhichTasksAreReallyRunningAndReturnsHowManyCameBack() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        TaskEngine engine = engine(2, executor("A", blocked(started, release)));
        when(production.recoverAfterRestart(any())).thenReturn(0).thenReturn(3);
        claims(claimed("t1", "A"));
        engine.poll();
        await(started);

        assertThat(engine.recoverStale()).isEqualTo(3);

        verify(production).recoverAfterRestart(Set.of("t1"));
        release.countDown();
        waitUntil(() -> !engine.isRunning("t1"));
    }

    @Test
    void recoveringWithNothingToRecoverReturnsZero() {
        TaskEngine engine = engine(2, executor("A", r -> "x"));
        when(production.recoverAfterRestart(any())).thenReturn(0);
        assertThat(engine.recoverStale()).isZero();
    }

    // ------------------------------------------------------------------ Carpetas que aparecen

    @Test
    void tasksWaitingForAFolderComeBackWhenThePathExists(@TempDir java.nio.file.Path folder) {
        TaskEngine engine = engine(2, executor("A", r -> "x"));
        when(production.requeueWhenAvailable(any())).thenReturn(1);
        engine.requeueWhenFoldersAppear();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Predicate<String>> captor = ArgumentCaptor.forClass(Predicate.class);
        verify(production).requeueWhenAvailable(captor.capture());
        Predicate<String> exists = captor.getValue();
        assertThat(exists.test(folder.toString())).isTrue();
        assertThat(exists.test(folder.resolve("no-esta").toString())).isFalse();
        assertThat(exists.test("a\0b")).isFalse();
    }

    @Test
    void ifCheckingTheFoldersFailsTheErrorIsSwallowed() {
        TaskEngine engine = engine(2, executor("A", r -> "x"));
        when(production.requeueWhenAvailable(any())).thenThrow(new IllegalStateException("sin base de datos"));
        engine.requeueWhenFoldersAppear();
        verify(production).requeueWhenAvailable(any());
    }
}
