package com.socialhub.publishing.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Lo programado o publicado fuera de SocialHub (Publora, Publer y la red), por marca. */
@SecondaryPort
public interface ExternalCalendarRepository {

    /** Sustituye lo de esa fuente y marca entre {@code from} y {@code to}. */
    void replace(String brandId, ExternalCalendarSource source, Instant from, Instant to, List<ExternalCalendarItem> items, Instant seenAt);

    List<ExternalCalendarItem> between(String brandId, Instant from, Instant to);

    Optional<ExternalCalendarState> state(String brandId, ExternalCalendarSource source);

    List<ExternalCalendarState> states(String brandId);

    void saveState(String brandId, ExternalCalendarState state);
}
