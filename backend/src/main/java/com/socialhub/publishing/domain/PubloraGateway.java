package com.socialhub.publishing.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** API REST de Publora (https://docs.publora.com). Cada llamada lleva la clave de Raúl. */
@SecondaryPort
public interface PubloraGateway {

    List<PubloraConnectionInfo> connections(String key);

    /** Lo programado o publicado en Publora con hora entre {@code from} y {@code to}. */
    List<PubloraListedPost> list(String key, Instant from, Instant to);

    /**
     * Crea el borrador, sube los archivos y lo programa a esa hora. Si algo falla por el camino, borra el borrador.
     *
     * @return identificador del grupo («postGroupId»)
     */
    String schedule(String key, String connectionId, String content, Map<String, Object> platformSettings,
                    List<PubloraMedia> media, Instant at, String idempotencyKey);

    PubloraPostState post(String key, String postGroupId);

    void delete(String key, String postGroupId);
}
