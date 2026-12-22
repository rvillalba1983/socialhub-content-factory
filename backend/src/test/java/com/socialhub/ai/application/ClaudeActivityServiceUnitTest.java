package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.ai.domain.AiRequestRepository;
import com.socialhub.ai.domain.AiRequestType;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Cuándo habló Claude por última vez, en el PC o fuera de él. */
class ClaudeActivityServiceUnitTest {

    private final AiRequestRepository requests = mock(AiRequestRepository.class);
    private final ClaudeActivityService activity = new ClaudeActivityService(requests);

    @SuppressWarnings("unchecked")
    private Collection<AiRequestType> asked(boolean onPc, boolean lastResult) {
        ArgumentCaptor<Collection<AiRequestType>> types = ArgumentCaptor.forClass(Collection.class);
        if (lastResult) verify(requests).lastFinished(types.capture()); else verify(requests).anyOfTypes(types.capture());
        return types.getValue();
    }

    @Test
    void theLastResultIsLookedUpAmongTheTypesOfThatPlace() {
        Instant at = Instant.parse("2026-12-01T10:00:00Z");
        when(requests.lastFinished(anyCollection())).thenReturn(at);
        assertThat(activity.lastResult(true)).contains(at);
        assertThat(asked(true, true)).containsExactlyInAnyOrderElementsOf(
                Arrays.stream(AiRequestType.values()).filter(AiRequestType::onPc).toList());
    }

    @Test
    void withoutAnyResultTheAnswerIsEmpty() {
        when(requests.lastFinished(anyCollection())).thenReturn(null);
        assertThat(activity.lastResult(false)).isEmpty();
    }

    @Test
    void everSentLooksAtTheTypesThatAreNotOnThePcWhenAskedForTheRest() {
        when(requests.anyOfTypes(anyCollection())).thenReturn(true);
        assertThat(activity.everSent(false)).isTrue();
        assertThat(asked(false, false)).containsExactlyInAnyOrderElementsOf(
                Arrays.stream(AiRequestType.values()).filter(t -> !t.onPc()).toList());
    }

    @Test
    void everSentIsFalseWhenNothingWasSent() {
        when(requests.anyOfTypes(anyCollection())).thenReturn(false);
        assertThat(activity.everSent(true)).isFalse();
    }

    @Test
    void anyWaitingLooksOnlyAtOrdersOfThatPlace() {
        var pc = new com.socialhub.ai.AiSentOrders.Sent("p", AiRequestType.PUBLER_SCHEDULE, Instant.EPOCH, true, true);
        var cloud = new com.socialhub.ai.AiSentOrders.Sent("p", AiRequestType.CAPTIONS, Instant.EPOCH, false, true);
        assertThat(com.socialhub.ai.ClaudeActivity.anyWaiting(java.util.List.of(pc), true)).isTrue();
        assertThat(com.socialhub.ai.ClaudeActivity.anyWaiting(java.util.List.of(pc), false)).isFalse();
        assertThat(com.socialhub.ai.ClaudeActivity.anyWaiting(java.util.List.of(cloud), false)).isTrue();
        assertThat(com.socialhub.ai.ClaudeActivity.anyWaiting(java.util.List.of(), true)).isFalse();
    }
}
