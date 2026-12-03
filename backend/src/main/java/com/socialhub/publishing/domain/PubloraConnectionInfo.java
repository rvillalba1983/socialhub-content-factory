package com.socialhub.publishing.domain;

import org.jspecify.annotations.Nullable;

/** Una cuenta conectada en Publora. {@code id} tiene la forma «instagram-123». */
public record PubloraConnectionInfo(String id, String platform, @Nullable String username, @Nullable String displayName, boolean usable) {
    public String label() {
        String name = username != null ? username : displayName != null ? displayName : id;
        return platform + " · " + name;
    }
}
