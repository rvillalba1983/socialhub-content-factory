package com.socialhub.publishing.domain;

import java.nio.file.Path;
import java.util.Map;
import org.jmolecules.architecture.hexagonal.SecondaryPort;
import org.jspecify.annotations.Nullable;

/**
 * API oficial de Instagram (Meta Graph API con inicio de sesión unificado). Cada llamada lleva la clave de usuario del
 * sistema de Raúl, que nunca se escribe en los registros.
 */
@SecondaryPort
public interface InstagramGateway {

    InstagramIdentity me(String key);

    InstagramAccountInfo account(String key, String igUserId);

    InstagramQuota publishingLimit(String key, String igUserId);

    /** POST /{ig-id}/media con esos parámetros. Devuelve el identificador del contenedor. */
    String createContainer(String key, String igUserId, Map<String, String> params);

    /** Subida resumible del vídeo al contenedor (rupload.facebook.com). */
    void upload(String key, String containerId, Path file);

    InstagramContainer container(String key, String containerId);

    /**
     * Busca música en la biblioteca de Instagram (InstagramAudio API, solo con inicio de sesión de Facebook): GET /ig_audio con
     * {@code audio_type=music}, {@code user_id} y {@code search_query}. Solo devuelve sonidos autorizados para terceros, así
     * que puede diferir de lo que se ve en la app. Vacío si no hay ninguno.
     */
    java.util.List<InstagramAudio> searchMusic(String key, String igUserId, String query);

    /** POST /{ig-id}/media_publish. Un {@code UNCERTAIN} aquí significa que puede haberse publicado. */
    String publish(String key, String igUserId, String containerId);

    /** GET /{media-id}?fields=permalink. */
    @Nullable String permalink(String key, String mediaId);

    /**
     * Métricas de una publicación ya publicada por la API: GET /{media-id}/insights y los contadores de la publicación.
     * Falla (con el motivo) si Meta no da ninguna, por ejemplo por falta de permisos de la clave.
     */
    InstagramMediaInsights mediaInsights(String key, String mediaId);
}
