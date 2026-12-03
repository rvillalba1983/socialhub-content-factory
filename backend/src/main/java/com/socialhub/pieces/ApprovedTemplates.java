package com.socialhub.pieces;

import java.util.List;
import java.util.Optional;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/**
 * Puerto de salida: las plantillas del kit de marca APROBADO. Lo implementa el módulo del kit de marca (que ya depende de
 * este), así que las piezas no dependen del kit. Vive en la raíz del módulo, y no en {@code domain}, para que el otro módulo
 * pueda implementarlo: de otro módulo solo se ve la raíz.
 */
@SecondaryPort
public interface ApprovedTemplates {

    /** Las plantillas del kit aprobado de la marca; vacía si no tiene kit aprobado. */
    List<ApprovedTemplate> of(String brandId);

    /** Una plantilla del kit aprobado por su identificador. */
    default Optional<ApprovedTemplate> find(String brandId, String templateId) {
        return of(brandId).stream().filter(t -> t.id().equals(templateId)).findFirst();
    }
}
