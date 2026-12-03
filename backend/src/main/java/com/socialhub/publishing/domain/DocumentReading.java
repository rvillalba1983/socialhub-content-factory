package com.socialhub.publishing.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * @param readable false si no se puede leer el texto (PDF escaneado, formato sin soporte, sin Tesseract, demasiado grande…)
 * @param unit lo que son las partes: {@code "página"} (PDF), {@code "párrafo"} (Word y odt), {@code "imagen"} (OCR)
 *             o {@code "línea"} (texto plano)
 * @param parts el texto por páginas (PDF), por párrafos (Word y odt) o una sola parte con todo el texto (txt, md, imagen)
 * @param reason por qué no se pudo leer, en español
 */
public record DocumentReading(boolean readable, String unit, List<String> parts, @Nullable String reason) {
    public static DocumentReading unreadable(String reason) { return new DocumentReading(false, "", List.of(), reason); }
}
