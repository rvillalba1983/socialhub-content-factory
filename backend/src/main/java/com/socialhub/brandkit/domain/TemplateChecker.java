package com.socialhub.brandkit.domain;

import java.util.List;

/**
 * Revisa una plantilla SVG con el motor de plantillas. No es un puerto de salida propio: lo atiende la aplicación con el
 * puerto primario del módulo de piezas. Nunca lanza una excepción por una plantilla mala.
 */
public interface TemplateChecker {

    TemplateCheckResult check(String svg);
}
