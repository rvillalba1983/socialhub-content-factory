package com.socialhub.publishing.domain;

import org.jspecify.annotations.Nullable;

/** Página de Facebook con la cuenta de Instagram profesional que tiene vinculada (si la tiene). */
public record MetaPageAccount(String pageName, @Nullable String igUserId, @Nullable String username) {
    public boolean hasInstagram() { return igUserId != null && username != null; }
}
