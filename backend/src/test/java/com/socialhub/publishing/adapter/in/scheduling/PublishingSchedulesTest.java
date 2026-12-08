package com.socialhub.publishing.adapter.in.scheduling;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.publishing.PublishingRounds;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Cada reloj dispara su ronda y ninguna otra. Réplica en memoria de la ronda, sin Spring. */
class PublishingSchedulesTest {

    /** Anota qué ronda se ha pedido, en orden. */
    static final class RecordingRounds implements PublishingRounds {
        final List<String> calls = new ArrayList<>();

        @Override public void publish() { calls.add("publish"); }
        @Override public void requestAuto() { calls.add("requestAuto"); }
        @Override public void readCalendar() { calls.add("readCalendar"); }
        @Override public void readMetrics() { calls.add("readMetrics"); }
    }

    @Test
    void thePublishClockRunsThePublishRound() {
        RecordingRounds rounds = new RecordingRounds();

        new PublishingSchedules(rounds).publish();

        assertThat(rounds.calls).containsExactly("publish");
    }

    @Test
    void theAutoClockRunsTheRequestRound() {
        RecordingRounds rounds = new RecordingRounds();

        new PublishingSchedules(rounds).requestAuto();

        assertThat(rounds.calls).containsExactly("requestAuto");
    }

    @Test
    void theCalendarClockRunsTheCalendarRound() {
        RecordingRounds rounds = new RecordingRounds();

        new PublishingSchedules(rounds).readCalendar();

        assertThat(rounds.calls).containsExactly("readCalendar");
    }

    @Test
    void theMetricsClockRunsTheMetricsRound() {
        RecordingRounds rounds = new RecordingRounds();

        new PublishingSchedules(rounds).readMetrics();

        assertThat(rounds.calls).containsExactly("readMetrics");
    }
}
