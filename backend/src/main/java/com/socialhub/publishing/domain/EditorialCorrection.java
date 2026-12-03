package com.socialhub.publishing.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record EditorialCorrection(String brandId, @Nullable String promotionId, @Nullable String publicationId,
                  @Nullable String beforeCaption, @Nullable String afterCaption, @Nullable String beforeHashtags,
                  @Nullable String afterHashtags, Instant at) {}
