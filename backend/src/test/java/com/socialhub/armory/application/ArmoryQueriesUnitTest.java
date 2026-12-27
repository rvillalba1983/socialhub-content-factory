package com.socialhub.armory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.socialhub.armory.ArmoryQueries;
import com.socialhub.armory.domain.ArmoryItem;
import com.socialhub.armory.domain.ArmoryRepository;
import java.util.List;
import org.junit.jupiter.api.Test;

class ArmoryQueriesUnitTest {

    private final ArmoryRepository repository = mock(ArmoryRepository.class);
    private final ArmoryQueriesService queries = new ArmoryQueriesService(repository);

    private static ArmoryItem item(String id, String kind, String status, boolean demo) {
        return new ArmoryItem(id, kind, "Nombre " + id, "desc", status, "nota " + id, List.of(), demo);
    }

    @Test
    void itemsAreWhatTheRepositoryHolds() {
        var all = List.of(item("a", "SERVICE", "OK", false));
        when(repository.findAll()).thenReturn(all);
        assertThat(queries.items()).isEqualTo(all);
    }

    @Test
    void onlyRealServicesInBlockedStateAreReported() {
        when(repository.findAll()).thenReturn(List.of(
                item("s1", "SERVICE", "BLOCKED", false),
                item("s2", "SERVICE", "OK", false),
                item("demo", "SERVICE", "BLOCKED", true),
                item("tool", "TOOL", "BLOCKED", false),
                item("s3", "SERVICE", "BLOCKED", false)));
        assertThat(queries.blockedServices()).containsExactly(
                new ArmoryQueries.BlockedService("s1", "Nombre s1", "nota s1"),
                new ArmoryQueries.BlockedService("s3", "Nombre s3", "nota s3"));
    }
}
