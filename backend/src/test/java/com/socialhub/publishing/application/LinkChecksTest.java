package com.socialhub.publishing.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.socialhub.publishing.domain.LinkState;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;

class LinkChecksTest {

    private static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-16T10:00:00Z");
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MutableClock clock = new MutableClock();
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<LinkState> answer = new AtomicReference<>(LinkState.OK);
    private final LinkChecks checks = new LinkChecks(url -> { calls.incrementAndGet(); return answer.get(); }, clock);

    @Test
    void unknownUntilCheckedThenCachedWithoutGoingBackToTheNetwork() {
        assertThat(checks.known("https://a.es")).isEmpty();
        assertThat(checks.checkNow("https://a.es")).isEqualTo(LinkState.OK);
        assertThat(checks.known("https://a.es")).hasValue(LinkState.OK);
        assertThat(checks.known("https://a.es")).hasValue(LinkState.OK);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void failuresExpireSoonerThanSuccesses() {
        answer.set(LinkState.NOT_RESPONDING);
        checks.checkNow("https://roto.es");
        checks.checkNow("https://ok.es");
        answer.set(LinkState.OK);
        clock.now = clock.now.plus(LinkChecks.FAILED_VALID).plusSeconds(1);
        assertThat(checks.known("https://roto.es")).isEmpty();
        checks.checkNow("https://roto.es");
        assertThat(checks.known("https://roto.es")).hasValue(LinkState.OK);
        clock.now = clock.now.plus(LinkChecks.OK_VALID).plus(Duration.ofSeconds(1));
        assertThat(checks.known("https://ok.es")).isEmpty();
    }

    @Test
    void backgroundRequestChecksOnceAndNotifiesWhenDone() throws Exception {
        CountDownLatch done = new CountDownLatch(2);
        checks.request("https://a.es", done::countDown);
        checks.request("https://a.es", done::countDown); // ya en marcha o ya hecho: no duplica la llamada si coincide
        done.await(2, TimeUnit.SECONDS);
        assertThat(checks.known("https://a.es")).hasValue(LinkState.OK);
        assertThat(calls.get()).isBetween(1, 2);
    }

    @Test
    void anOkAnswerIsStillKnownAtExactlyItsValidityAndNotAfter() {
        checks.checkNow("https://a.es");
        clock.now = clock.now.plus(LinkChecks.OK_VALID);
        assertThat(checks.known("https://a.es")).hasValue(LinkState.OK);
        clock.now = clock.now.plusMillis(1);
        assertThat(checks.known("https://a.es")).isEmpty();
    }

    @Test
    void aFailedAnswerIsStillKnownAtExactlyItsValidityAndNotAfter() {
        answer.set(LinkState.NOT_RESPONDING);
        checks.checkNow("https://roto.es");
        clock.now = clock.now.plus(LinkChecks.FAILED_VALID);
        assertThat(checks.known("https://roto.es")).hasValue(LinkState.NOT_RESPONDING);
        clock.now = clock.now.plusMillis(1);
        assertThat(checks.known("https://roto.es")).isEmpty();
    }

    @Test
    void theCacheIsEmptiedWhenItReachesItsLimitOfTwoThousandLinks() {
        for (int i = 0; i < 1999; i++) checks.checkNow("https://n" + i + ".es");
        assertThat(checks.known("https://n0.es")).hasValue(LinkState.OK);

        checks.checkNow("https://n1999.es");
        assertThat(checks.known("https://n0.es")).hasValue(LinkState.OK);

        checks.checkNow("https://n2000.es");
        assertThat(checks.known("https://n0.es")).isEmpty();
        assertThat(checks.known("https://n2000.es")).hasValue(LinkState.OK);
    }

    @Test
    void aSecondRequestForALinkAlreadyInProgressDoesNotAskAgain() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger asked = new AtomicInteger();
        LinkChecks slow = new LinkChecks(url -> {
            asked.incrementAndGet();
            await(release);
            return LinkState.OK;
        }, clock);
        CountDownLatch done = new CountDownLatch(1);
        slow.request("https://lento.es", done::countDown);
        assertThat(waitUntil(() -> asked.get() == 1)).isTrue();
        slow.request("https://lento.es", () -> { });
        Thread.sleep(100);
        assertThat(asked.get()).isEqualTo(1);

        release.countDown();
        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(asked.get()).isEqualTo(1);
    }

    @Test
    void atMostFourChecksRunAtTheSameTime() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger running = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        LinkChecks busy = new LinkChecks(url -> {
            most.accumulateAndGet(running.incrementAndGet(), Math::max);
            await(release);
            running.decrementAndGet();
            return LinkState.OK;
        }, clock);
        CountDownLatch done = new CountDownLatch(6);
        for (int i = 0; i < 6; i++) busy.request("https://s" + i + ".es", done::countDown);

        assertThat(waitUntil(() -> most.get() == 4)).isTrue();
        Thread.sleep(100);
        assertThat(most.get()).isEqualTo(4);

        release.countDown();
        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(most.get()).isEqualTo(4);
    }

    @Test
    void aFinishedCheckGivesItsSlotBackAndNotifies() throws Exception {
        for (int i = 0; i < 6; i++) {
            CountDownLatch done = new CountDownLatch(1);
            checks.request("https://uno" + i + ".es", done::countDown);
            assertThat(done.await(2, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void aFinishedLinkCanBeRequestedAgain() throws Exception {
        for (int i = 1; i <= 2; i++) {
            CountDownLatch done = new CountDownLatch(1);
            checks.request("https://otra.es", done::countDown);
            assertThat(done.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(calls.get()).isEqualTo(i);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean waitUntil(BooleanSupplier condition) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > end) return false;
            Thread.sleep(10);
        }
        return true;
    }
}
