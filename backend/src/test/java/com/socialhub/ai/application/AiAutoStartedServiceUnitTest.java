package com.socialhub.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.ai.domain.AiAutoOrder;
import com.socialhub.ai.domain.AiAutoOrderRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class AiAutoStartedServiceUnitTest {

    private final AiAutoOrderRepository repository = mock(AiAutoOrderRepository.class);
    private final AiAutoStartedService service = new AiAutoStartedService(repository);

    @Test
    void theNoteUsesItsOwnTypeAndTheDayAsTheWeek() {
        LocalDate day = LocalDate.of(2026, 12, 1);
        when(repository.ofTypeAndWeek("PROMOTION_AUTO_STARTED", day)).thenReturn(List.of(
                new AiAutoOrder("p1", "PROMOTION_AUTO_STARTED", day, null, Instant.EPOCH),
                new AiAutoOrder("p2", "PROMOTION_AUTO_STARTED", day, null, Instant.EPOCH),
                new AiAutoOrder("p1", "PROMOTION_AUTO_STARTED", day, null, Instant.EPOCH)));
        assertThat(service.on(day)).containsExactlyInAnyOrder("p1", "p2");
        assertThat(AiAutoStartedService.TYPE).isEqualTo("PROMOTION_AUTO_STARTED");
    }

    @Test
    void anotherDayHasNoPromotions() {
        assertThat(service.on(LocalDate.of(2026, 12, 2))).isEmpty();
    }
}
