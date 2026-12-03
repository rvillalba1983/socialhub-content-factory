package com.socialhub.brandkit.domain;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

/**
 * Revisa una plantilla SVG con el motor de plantillas. Puerto de salida: lo atiende el adaptador {@code adapter.out.pieces}
 * con el puerto primario del módulo de piezas. Nunca lanza una excepción por una plantilla mala.
 */
@SecondaryPort
public interface TemplateChecker {

    TemplateCheckResult check(String svg);
}
