package com.socialhub.publishing.domain;

public enum LinkState {
    /** Responde 2xx (tras seguir las redirecciones). */
    OK,
    /** No responde, tarda demasiado o devuelve un error. */
    NOT_RESPONDING,
    /** No se ha comprobado a propósito: no es https o apunta a una dirección privada, local o de metadatos. */
    REFUSED
}
