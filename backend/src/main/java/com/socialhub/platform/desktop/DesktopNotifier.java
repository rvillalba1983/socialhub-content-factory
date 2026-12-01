package com.socialhub.platform.desktop;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

/**
 * Avisar a quien está delante del PC con un globo de Windows junto al reloj. Está en la plataforma (y no en el dominio de
 * quien avisa) porque lo implementa el lanzador, que es otro módulo y solo puede ver la raíz de los demás.
 */
@SecondaryPort
public interface DesktopNotifier {

    /** Si ahora mismo hay dónde mostrar el globo (SocialHub instalado, con pantalla y con su icono en la bandeja). */
    boolean available();

    /** Muestra el globo. Nunca lanza: si no hay bandeja o el sistema lo rechaza, no hace nada. */
    void show(String title, String message);
}
