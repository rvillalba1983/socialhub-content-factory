package com.socialhub.publishing.domain;

/** Publicaciones por la API en las últimas 24 h y su límite. */
public record InstagramQuota(int used, int total) {
    public boolean exhausted() { return used >= total; }
}
