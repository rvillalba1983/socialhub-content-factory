package com.socialhub.pieces;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Una plantilla del kit aprobado.
 *
 * @param id       identificador (por ejemplo {@code cierre-4x5})
 * @param piece    pieza para la que sirve: {@code cita}, {@code cierre} o {@code historia}
 * @param svg      el SVG completo (no se envía a Claude)
 * @param image    zona de la ilustración; vacía en la cita si no lleva
 * @param required campos de texto obligatorios (nombre sin {@code campo-})
 * @param optional campos opcionales
 * @param fixed    campos fijos (siempre llevan el texto de la plantilla; Claude no los manda)
 * @param ratio    proporción, como «4:5» o «9:16» (el ancho y el alto del {@code viewBox} si es otra)
 * @param width    ancho del {@code viewBox}
 * @param height   alto del {@code viewBox}
 */
public record ApprovedTemplate(String id, String piece, String name, String svg, @Nullable TemplateZone image, List<String> required,
                List<String> optional, List<String> fixed, String ratio, int width, int height) {}
