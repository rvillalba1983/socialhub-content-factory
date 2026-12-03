package com.socialhub.tools.domain;

/** Lo que ffprobe ve en la primera pista de vídeo: si se pudo leer, si tiene vídeo y su tamaño. */
public record VideoInfo(boolean readable, boolean hasVideo, int width, int height) {}
