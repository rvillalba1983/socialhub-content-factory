package com.socialhub.publishing.domain;

import org.jspecify.annotations.Nullable;

/** Clave de Meta y, si la devuelve, lo que dura en segundos. */
public record MetaToken(String value, @Nullable Long expiresInSeconds) {}
