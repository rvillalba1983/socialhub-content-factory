package com.socialhub.brandkit.domain;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

/**
 * Revisa una plantilla SVG con el motor de plantillas. Puerto de salida: lo atiende la aplicación ({@code PiecesTemplateChecker}),
 * con el puerto primario del módulo de piezas; jMolecules no deja que un adaptador secundario llame al puerto primario de otro módulo.
 * Nunca lanza una excepción por una plantilla mala.
 */
@SecondaryPort
public interface TemplateChecker {

    TemplateCheckResult check(String svg);
}
