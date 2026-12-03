package com.socialhub.publishing.domain;

import java.util.List;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Rechazos y correcciones de Raúl (memoria editorial). */
@SecondaryPort
public interface EditorialMemoryRepository {

    void add(EditorialRejection rejection);

    void add(EditorialCorrection correction);

    /** Las más recientes primero. */
    List<EditorialRejection> rejections(String brandId, int limit);

    /** Las más recientes primero. */
    List<EditorialCorrection> corrections(String brandId, int limit);
}
