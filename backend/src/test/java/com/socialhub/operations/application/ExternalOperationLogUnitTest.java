package com.socialhub.operations.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.operations.domain.ExternalOperation;
import com.socialhub.operations.domain.ExternalOperationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

@SuppressWarnings("unchecked")
class ExternalOperationLogUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-27T10:00:00Z");

    private final ExternalOperationRepository repository = mock(ExternalOperationRepository.class);
    private final ObjectProvider<ExternalOperationRepository> provider = mock(ObjectProvider.class);
    private final ExternalOperationLog log = new ExternalOperationLog(provider, Clock.fixed(NOW, ZoneOffset.UTC));

    private static ExternalOperation op(int n) {
        return new ExternalOperation(null, "sistema", "op" + n, ExternalOperation.Outcome.SUCCESS, NOW, 5, null, null, null, null);
    }

    @Test
    void flushSavesEverythingRecordedInOrderAndEmptiesTheQueue() {
        when(provider.getObject()).thenReturn(repository);
        log.record(op(1));
        log.record(op(2));
        log.flush();
        ArgumentCaptor<List<ExternalOperation>> saved = forClass(List.class);
        verify(repository).saveAll(saved.capture());
        assertThat(saved.getValue()).containsExactly(op(1), op(2));
        log.flush();
        verify(repository).saveAll(org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void flushWithNothingPendingDoesNotTouchTheRepository() {
        log.flush();
        verify(provider, never()).getObject();
    }

    @Test
    void aFailureWhileSavingIsSwallowedAndTheBatchIsNotKept() {
        when(provider.getObject()).thenReturn(repository);
        org.mockito.Mockito.doThrow(new IllegalStateException("BD caída")).when(repository).saveAll(org.mockito.ArgumentMatchers.anyList());
        log.record(op(1));
        log.flush();
        log.flush();
        verify(repository).saveAll(org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void theQueueHoldsExactlyTheMaximumAndDiscardsTheRest() {
        when(provider.getObject()).thenReturn(repository);
        for (int i = 0; i < ExternalOperationLog.MAX_PENDING + 5; i++) log.record(op(i));
        log.flush();
        ArgumentCaptor<List<ExternalOperation>> saved = forClass(List.class);
        verify(repository).saveAll(saved.capture());
        assertThat(saved.getValue()).hasSize(ExternalOperationLog.MAX_PENDING);
        // tras vaciar, vuelve a caber el máximo completo
        for (int i = 0; i < ExternalOperationLog.MAX_PENDING; i++) log.record(op(i));
        log.flush();
        verify(repository, org.mockito.Mockito.times(2)).saveAll(org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void purgeDeletesWhatIsOlderThanThirtyDays() {
        when(provider.getObject()).thenReturn(repository);
        when(repository.deleteOlderThan(NOW.minusSeconds(30L * 24 * 3600))).thenReturn(3);
        log.purge();
        verify(repository).deleteOlderThan(NOW.minusSeconds(30L * 24 * 3600));
        assertThat(ExternalOperationLog.RETENTION.toDays()).isEqualTo(30);
    }
}
