package com.socialhub.publishing.domain;

import org.jspecify.annotations.Nullable;

/**
 * Métricas de una publicación (Graph API Insights, v23.0). Lo que Meta no devuelve para esa publicación (por ejemplo,
 * me gusta ocultos o una métrica que no admite ese tipo) es {@code null}: nunca se estima.
 */
public record InstagramMediaInsights(@Nullable Long views, @Nullable Long reach, @Nullable Long likes, @Nullable Long comments,
                     @Nullable Long saves, @Nullable Long shares) {}
