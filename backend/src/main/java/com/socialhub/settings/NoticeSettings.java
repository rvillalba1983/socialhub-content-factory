package com.socialhub.settings;

import org.jmolecules.architecture.hexagonal.PrimaryPort;

/**
 * Ajuste «Avisos de Windows»: si SocialHub avisa con un globo junto al reloj de lo que sale en «Necesita atención» (decisión
 * 89). Activado por defecto.
 */
@PrimaryPort
public interface NoticeSettings {

    record View(boolean desktopAlertsEnabled) {}

    /** Si los avisos de Windows están activados ahora (sin ajuste guardado, sí). */
    boolean desktopAlertsEnabled();

    View view();

    View update(boolean desktopAlertsEnabled);
}
