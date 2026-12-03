package com.socialhub.publishing.domain;

import org.jspecify.annotations.Nullable;

public record InstagramContainer(InstagramContainerState state, @Nullable String detail) {}
