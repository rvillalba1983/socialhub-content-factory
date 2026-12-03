package com.socialhub.publishing.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record ExternalCalendarItem(ExternalCalendarSource source, Platform platform, Instant at, ExternalCalendarStatus status, @Nullable String text, @Nullable String url,
            @Nullable String externalId, @Nullable String publicationId) {}
