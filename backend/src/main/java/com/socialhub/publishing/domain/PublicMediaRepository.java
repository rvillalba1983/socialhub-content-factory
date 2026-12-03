package com.socialhub.publishing.domain;

import java.util.List;
import java.util.Optional;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Imágenes de una publicación dejadas en el espacio público y el enlace que Claude encontró para cada una. */
@SecondaryPort
public interface PublicMediaRepository {

    /** Sustituye las de la publicación (sin enlaces todavía). */
    void replace(String publicationId, List<PublicMediaItem> items);

    /** Por orden de alta. */
    List<PublicMediaItem> items(String publicationId);

    Optional<PublicMediaItem> byFileName(String fileName);

    void setUrl(String publicationId, String fileName, String url);

    void delete(String publicationId);
}
