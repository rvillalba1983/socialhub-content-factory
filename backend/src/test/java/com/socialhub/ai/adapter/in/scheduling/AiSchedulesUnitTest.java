package com.socialhub.ai.adapter.in.scheduling;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.socialhub.ai.AiRounds;
import org.junit.jupiter.api.Test;

/** Cada reloj lanza su ronda y solo esa. */
class AiSchedulesUnitTest {

    private final AiRounds rounds = mock(AiRounds.class);
    private final AiSchedules schedules = new AiSchedules(rounds);

    @Test
    void dispatchSendsTheQueue() { schedules.dispatch(); verify(rounds).dispatchQueued(); verifyNoMoreInteractions(rounds); }

    @Test
    void readReadsTheResults() { schedules.read(); verify(rounds).readResults(); verifyNoMoreInteractions(rounds); }

    @Test
    void weeklyOrdersCreatesThem() { schedules.weeklyOrders(); verify(rounds).createWeeklyOrders(); verifyNoMoreInteractions(rounds); }

    @Test
    void retryRetriesTheFailedOnes() { schedules.retry(); verify(rounds).retryFailed(); verifyNoMoreInteractions(rounds); }

    @Test
    void urgencyRaisesIt() { schedules.urgency(); verify(rounds).raiseUrgency(); verifyNoMoreInteractions(rounds); }
}
