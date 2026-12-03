package com.socialhub.brandkit.domain;

import java.util.List;

/**
 * @param fields campos de texto que rellena Claude (nombre sin {@code campo-})
 * @param fixed  campos fijos, con el texto de la plantilla
 * @param errors motivos, en español, por los que la plantilla no sirve
 */
public record TemplateCheckResult(int width, int height, List<String> fields, List<String> fixed, List<String> errors) {}
