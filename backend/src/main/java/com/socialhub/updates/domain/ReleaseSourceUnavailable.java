package com.socialhub.updates.domain;

/** No se pudo saber (sin red, límite de GitHub, respuesta rara). Nunca lleva datos del usuario. */
public class ReleaseSourceUnavailable extends RuntimeException {
    public ReleaseSourceUnavailable(String message) { super(message); }
}
