package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.publishing.PublishRouteId;
import com.socialhub.publishing.application.EngineHarness.Route;
import com.socialhub.publishing.application.PublishRoute.Outcome;
import com.socialhub.publishing.domain.PublishJob;
import com.socialhub.publishing.domain.PublishJob.Status;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Una publicación retenida se vuelve a intentar cuando llega su hora de reintento: al reanudarla se borra la hora del
 * siguiente intento (que ya no hace falta) y vuelve a pasar por las vías. Sin Spring: el arnés de pruebas del motor.
 */
class PublishingEngineResumeTest {

    private final EngineHarness h = new EngineHarness();

    private PublishJob held(Instant nextTryAt) {
        PublishJob job = new PublishJob("p1", Status.HELD, 0, "Publer", null, List.of(), null, null, nextTryAt, 1,
                "La cuenta está llena", null, null, null, List.of("inicio"), h.clock.instant(), h.clock.instant(), 0);
        h.jobs.put(job);
        return job;
    }

    @Test
    void aHeldOneWhoseRetryTimeHasComeIsTriedAgainAndForgetsTheRetryTime() {
        Route publer = h.route(PublishRouteId.PUBLER);
        publer.schedule = p -> new Outcome.Scheduled("ext-1", null);
        h.scheduledIn(Duration.ofDays(5));
        held(h.clock.instant().minusSeconds(60));

        assertThat(h.engine().tick()).isEqualTo(1);

        PublishJob job = h.job("p1");
        assertThat(publer.calls).containsExactly("schedule");
        assertThat(job.getStatus()).isEqualTo(Status.SCHEDULED);
        assertThat(job.getExternalId()).isEqualTo("ext-1");
        assertThat(job.getNextTryAt()).isNull();
    }

    @Test
    void aHeldOneWhoseRetryTimeHasNotComeIsLeftAlone() {
        Route publer = h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofDays(5));
        Instant later = h.clock.instant().plusSeconds(600);
        held(later);

        assertThat(h.engine().tick()).isZero();

        assertThat(publer.calls).isEmpty();
        assertThat(h.job("p1").getStatus()).isEqualTo(Status.HELD);
        assertThat(h.job("p1").getNextTryAt()).isEqualTo(later);
    }

    @Test
    void aHeldOneWithoutARetryTimeIsLeftAlone() {
        Route publer = h.route(PublishRouteId.PUBLER);
        h.scheduledIn(Duration.ofDays(5));
        held(null);

        assertThat(h.engine().tick()).isZero();

        assertThat(publer.calls).isEmpty();
    }
}
