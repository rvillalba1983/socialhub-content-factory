package com.socialhub.publishing.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record MetricsEntry(String publicationId, MetricsStatus status, @Nullable String taskId, int attempts, Instant requestedAt,
               @Nullable Instant measuredAt, @Nullable Long views, @Nullable Long reach, @Nullable Long likes,
               @Nullable Long comments, @Nullable Long saves, @Nullable Long shares, @Nullable String note) {}
