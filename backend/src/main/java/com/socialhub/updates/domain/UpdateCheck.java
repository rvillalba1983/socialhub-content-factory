package com.socialhub.updates.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** @param latest la release más nueva que había; null si no había ninguna o la comprobación falló */
public record UpdateCheck(Instant at, boolean ok, @Nullable Release latest) {}
