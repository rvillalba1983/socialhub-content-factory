package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.publishing.PublishRouteId;
import com.socialhub.publishing.application.PublishRoute.Outcome;
import com.socialhub.publishing.domain.Platform;
import com.socialhub.publishing.domain.Publication;
import com.socialhub.publishing.domain.PublicationStatus;
import com.socialhub.publishing.domain.PublishJob;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Lo que una vía hace si no lo redefine: una vía mínima que solo implementa lo obligatorio, sin Spring. */
class PublishRouteDefaultsUnitTest {

    /** 9 de diciembre de 2026 a las 19:00 en Madrid. */
    private static final Instant SCHEDULED = Instant.parse("2026-12-09T18:00:00Z");

    private final PublishRoute route = new PublishRoute() {
        @Override public PublishRouteId id() { return PublishRouteId.PUBLER; }
        @Override public boolean configured() { return true; }
        @Override public Instant lastMoment(Instant scheduledAt) { return scheduledAt.plusSeconds(60); }
        @Override public Outcome schedule(Publication publication, PublishJob job, Instant now) { return new Outcome.Pending("t1"); }
    };

    private final Publication publication = Publication.builder()
            .id("p1")
            .promotionId("promo")
            .platform(Platform.INSTAGRAM)
            .type("Reel")
            .title("Reel de prueba")
            .scheduledOn(LocalDate.of(2026, 12, 9))
            .scheduledTime(LocalTime.of(19, 0))
            .status(PublicationStatus.DRAFT)
            .build();

    @Test
    void aRouteAppliesToEveryPublicationUnlessItSaysOtherwise() {
        assertThat(route.applies(publication)).isTrue();
    }

    @Test
    void aRouteDoesNotPublishByItselfUnlessItSaysOtherwise() {
        assertThat(route.publishesAtTime()).isFalse();
    }

    @Test
    void aRouteCannotUnscheduleByItselfUnlessItSaysOtherwise() {
        assertThat(route.unschedule(publication, null)).isFalse();
    }

    @Test
    void aRouteCannotRequestARemovalUnlessItSaysOtherwise() {
        assertThat(route.requestRemoval(publication, null)).isFalse();
    }

    @Test
    void theLastMomentAndTheCutoffAreTheLastMomentOfTheScheduledInstant() {
        assertThat(route.lastMoment(publication)).isEqualTo(SCHEDULED.plusSeconds(60));
        assertThat(route.cutoff(publication)).isEqualTo(route.lastMoment(publication));
    }

    @Test
    void aRouteChecksNothingByItselfUnlessItSaysOtherwise() {
        assertThat(route.check(publication, null, SCHEDULED)).isEqualTo(Optional.empty());
    }

    @Test
    void preflightPassesByDefault() {
        assertThat(route.preflight(publication, null, SCHEDULED)).isEqualTo(new Outcome.Scheduled(null, null));
    }

    @Test
    void publishFailsByDefaultBecauseTheRouteDoesNotPublishItself() {
        assertThat(route.publish(publication, null, SCHEDULED))
                .isEqualTo(new Outcome.Failed("la vía no publica por sí misma"));
    }
}
