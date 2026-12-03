package com.socialhub.publishing.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** Una publicación de Publora en una de sus cuentas. */
public record PubloraListedPost(String postGroupId, String connectionId, Instant at, String status, @Nullable String content) {}
