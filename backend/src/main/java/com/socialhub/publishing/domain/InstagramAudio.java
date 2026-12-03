package com.socialhub.publishing.domain;

import org.jspecify.annotations.Nullable;

/**
 * Un sonido de la biblioteca de música de Instagram (Instagram Audio API).
 *
 * @param id     {@code audio_id}, el que se adjunta al reel
 * @param title  título
 * @param artist artista ({@code display_artist}), si Meta lo da
 */
public record InstagramAudio(String id, String title, @Nullable String artist) {}
