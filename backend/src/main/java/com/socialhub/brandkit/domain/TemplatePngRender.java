package com.socialhub.brandkit.domain;

import java.util.List;

/** PNG ({@code null} si no se pudo pintar), avisos y errores, en español. */
public record TemplatePngRender(byte @org.jspecify.annotations.Nullable [] png, List<String> warnings, List<String> errors) {}
