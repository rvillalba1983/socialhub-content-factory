package com.socialhub.publishing.domain;

import java.util.List;
import java.util.Optional;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Métricas de cada publicación (una lectura, a los 7 días). */
@SecondaryPort
public interface MetricsRepository {

    Optional<MetricsEntry> find(String publicationId);

    List<MetricsEntry> all();

    void save(MetricsEntry metrics);
}
