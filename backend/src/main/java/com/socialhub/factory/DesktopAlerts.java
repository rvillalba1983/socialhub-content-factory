package com.socialhub.factory;

import org.jmolecules.architecture.hexagonal.PrimaryPort;

/** Los avisos de Windows de lo que sale en «Necesita atención». */
@PrimaryPort
public interface DesktopAlerts {

    /**
     * Avisa con un globo de cada alerta de «Necesita atención» de la que no se haya avisado ya (una sola vez, aunque siga
     * pendiente y aunque se reinicie SocialHub) y olvida las que ya no existen. No hace nada si el interruptor está
     * desactivado, si SocialHub no está en modo real o si no hay bandeja. Nunca lanza.
     */
    void notifyNew();
}
