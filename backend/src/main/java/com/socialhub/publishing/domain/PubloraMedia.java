package com.socialhub.publishing.domain;

import java.nio.file.Path;

public record PubloraMedia(Path file, String contentType, boolean video) {}
