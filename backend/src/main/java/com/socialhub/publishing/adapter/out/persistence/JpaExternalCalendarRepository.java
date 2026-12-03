package com.socialhub.publishing.adapter.out.persistence;

import com.socialhub.publishing.domain.ExternalCalendarItem;
import com.socialhub.publishing.domain.ExternalCalendarRepository;
import com.socialhub.publishing.domain.ExternalCalendarSource;
import com.socialhub.publishing.domain.ExternalCalendarState;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaExternalCalendarRepository implements ExternalCalendarRepository {

    private final ExternalPostJpaRepository posts;
    private final ExternalStateJpaRepository states;

    @Override
    public void replace(String brandId, ExternalCalendarSource source, Instant from, Instant to, List<ExternalCalendarItem> items, Instant seenAt) {
        posts.deleteWindow(brandId, source, from, to);
        posts.flush();
        items.stream().filter(i -> i.source() == source && !i.at().isBefore(from) && i.at().isBefore(to))
                .forEach(i -> posts.save(new ExternalCalendarEntities.PostEntity(brandId, i, seenAt)));
    }

    @Override
    public List<ExternalCalendarItem> between(String brandId, Instant from, Instant to) {
        return posts.between(brandId, from, to).stream()
                .map(p -> new ExternalCalendarItem(p.getSource(), p.getPlatform(), p.getAt(), p.getStatus(), p.getText(), p.getUrl(),
                        p.getExternalId(), p.getPublicationId()))
                .toList();
    }

    @Override
    public Optional<ExternalCalendarState> state(String brandId, ExternalCalendarSource source) {
        return states.findById(new ExternalCalendarEntities.StateKey(brandId, source)).map(JpaExternalCalendarRepository::toState);
    }

    @Override
    public List<ExternalCalendarState> states(String brandId) {
        return states.findByBrandIdOrderBySource(brandId).stream().map(JpaExternalCalendarRepository::toState).toList();
    }

    @Override
    public void saveState(String brandId, ExternalCalendarState s) {
        states.save(new ExternalCalendarEntities.StateEntity(brandId, s.source(), s.requestedOn(), s.taskId(), s.syncedAt(), s.error()));
    }

    private static ExternalCalendarState toState(ExternalCalendarEntities.StateEntity e) {
        return new ExternalCalendarState(e.getSource(), e.getRequestedOn(), e.getTaskId(), e.getSyncedAt(), e.getError());
    }
}
