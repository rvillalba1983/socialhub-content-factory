package com.socialhub.publishing.domain;

import org.jspecify.annotations.Nullable;

/** Estado de lo programado: el del grupo y el de la red (con su identificador y enlace cuando está publicada). */
public record PubloraPostState(String status, @Nullable String postedId, @Nullable String permalink, @Nullable String error) {}
