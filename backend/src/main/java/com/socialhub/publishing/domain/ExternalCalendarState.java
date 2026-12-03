package com.socialhub.publishing.domain;

import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public record ExternalCalendarState(ExternalCalendarSource source, @Nullable LocalDate requestedOn, @Nullable String taskId, @Nullable Instant syncedAt,
             @Nullable String error) {}
