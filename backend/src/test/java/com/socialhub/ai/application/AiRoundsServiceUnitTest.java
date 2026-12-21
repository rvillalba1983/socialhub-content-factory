package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;

/** Cada ronda de Claude llama a lo suyo y una que falla no tumba a la que la llama. */
class AiRoundsServiceUnitTest {

    private final AiDispatcher dispatcher = mock(AiDispatcher.class);
    private final AiResultReader reader = mock(AiResultReader.class);
    private final AiAutoOrders autoOrders = mock(AiAutoOrders.class);
    private final AiAutoRetry retry = mock(AiAutoRetry.class);
    private final AiUrgency urgency = mock(AiUrgency.class);
    private final AiRoundsService rounds = new AiRoundsService(dispatcher, reader, autoOrders, retry, urgency);
    @Test
    void dispatchingRunsTheDispatcher() {
        rounds.dispatchQueued();
        verify(dispatcher).dispatchQueued();
    }

    @Test
    void readingRunsTheReader() {
        rounds.readResults();
        verify(reader).readAll();
    }

    @Test
    void weeklyOrdersRun() {
        rounds.createWeeklyOrders();
        verify(autoOrders).createDue();
    }

    @Test
    void retriesRun() {
        rounds.retryFailed();
        verify(retry).retryDue();
    }

    @Test
    void urgencyRuns() {
        rounds.raiseUrgency();
        verify(urgency).refresh();
    }

    @Test
    void aRoundThatFailsIsSwallowed() {
        doThrow(new IllegalStateException("a")).when(dispatcher).dispatchQueued();
        doThrow(new IllegalStateException("b")).when(reader).readAll();
        doThrow(new IllegalStateException("c")).when(autoOrders).createDue();
        doThrow(new IllegalStateException("d")).when(retry).retryDue();
        doThrow(new IllegalStateException("e")).when(urgency).refresh();
        assertThatCode(rounds::dispatchQueued).doesNotThrowAnyException();
        assertThatCode(rounds::readResults).doesNotThrowAnyException();
        assertThatCode(rounds::createWeeklyOrders).doesNotThrowAnyException();
        assertThatCode(rounds::retryFailed).doesNotThrowAnyException();
        assertThatCode(rounds::raiseUrgency).doesNotThrowAnyException();
    }
}
