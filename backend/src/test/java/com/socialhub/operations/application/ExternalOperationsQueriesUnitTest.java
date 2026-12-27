package com.socialhub.operations.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.socialhub.operations.domain.ExternalOperation.Outcome;
import com.socialhub.operations.domain.ExternalOperationRepository;
import com.socialhub.operations.domain.OperationPage;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExternalOperationsQueriesUnitTest {

    private final ExternalOperationRepository repository = mock(ExternalOperationRepository.class);
    private final ExternalOperationsService service = new ExternalOperationsService(repository);
    private final OperationPage page = new OperationPage(List.of(), 7);

    @Test
    void missingFiltersUseTheDefaultsOfTheFirstHundred() {
        when(repository.find(null, null, 0, 100)).thenReturn(page);
        assertThat(service.list(null, null, null, null)).isSameAs(page);
        verify(repository).find(null, null, 0, 100);
    }

    @Test
    void aBlankSystemMeansNoFilterAndTheGivenValuesPassThrough() {
        when(repository.find(null, Outcome.FAILURE, 20, 5)).thenReturn(page);
        assertThat(service.list("  ", Outcome.FAILURE, 20, 5)).isSameAs(page);
        when(repository.find("drive", null, 0, 100)).thenReturn(page);
        assertThat(service.list("drive", null, null, null)).isSameAs(page);
    }
}
