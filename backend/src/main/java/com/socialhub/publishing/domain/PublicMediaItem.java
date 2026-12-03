package com.socialhub.publishing.domain;

import org.jspecify.annotations.Nullable;

public record PublicMediaItem(String publicationId, String sourcePath, String fileName, @Nullable String url) {}
