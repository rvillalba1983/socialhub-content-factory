package com.socialhub.publishing.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record EditorialRejection(String brandId, @Nullable String promotionId, @Nullable String publicationId, EditorialMemoryKind kind,
                 RejectionReason reason, @Nullable String note, String title, @Nullable String content, Instant at) {}
