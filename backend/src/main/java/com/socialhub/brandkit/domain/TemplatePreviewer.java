package com.socialhub.brandkit.domain;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Pinta la vista previa de una plantilla con sus textos de ejemplo. Nunca lanza una excepción por una plantilla mala. */
@SecondaryPort
public interface TemplatePreviewer {

    TemplatePngRender preview(String svg, int pixelWidth);
}
