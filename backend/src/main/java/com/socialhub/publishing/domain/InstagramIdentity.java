package com.socialhub.publishing.domain;

import org.jspecify.annotations.Nullable;

/** Quién es la clave (GET /me). */
public record InstagramIdentity(String id, @Nullable String name) {}
