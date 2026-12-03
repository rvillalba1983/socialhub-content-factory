package com.socialhub.publishing.domain;

/**
 * Problema con Meta, con su mensaje para Raúl.
 * <ul>
 *   <li>{@code INVALID_KEY}: Meta no acepta la clave.</li>
 *   <li>{@code REJECTED}: Meta respondió con un error: la llamada no tuvo efecto.</li>
 *   <li>{@code UNCERTAIN}: sin respuesta fiable (tiempo agotado, corte, error 5xx): no se sabe si Meta la procesó.</li>
 * </ul>
 */
public class InstagramException extends RuntimeException {
    public enum Kind { INVALID_KEY, REJECTED, UNCERTAIN }

    private final Kind kind;

    public InstagramException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
