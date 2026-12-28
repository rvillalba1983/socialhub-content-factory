package com.socialhub.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class SpanTextUnitTest {

    @Test
    void underAnHourItIsMinutesWithTheSingular() {
        assertThat(SpanText.of(Duration.ZERO)).isEqualTo("0 minutos");
        assertThat(SpanText.of(Duration.ofMinutes(1))).isEqualTo("1 minuto");
        assertThat(SpanText.of(Duration.ofMinutes(2))).isEqualTo("2 minutos");
        assertThat(SpanText.of(Duration.ofMinutes(59))).isEqualTo("59 minutos");
    }

    @Test
    void wholeHoursUseTheSingularToo() {
        assertThat(SpanText.of(Duration.ofMinutes(60))).isEqualTo("1 hora");
        assertThat(SpanText.of(Duration.ofHours(2))).isEqualTo("2 horas");
        assertThat(SpanText.of(Duration.ofHours(24))).isEqualTo("24 horas");
    }

    @Test
    void hoursWithRemainingMinutesAreWrittenCompactly() {
        assertThat(SpanText.of(Duration.ofMinutes(61))).isEqualTo("1 h 1 min");
        assertThat(SpanText.of(Duration.ofMinutes(150))).isEqualTo("2 h 30 min");
    }
}
