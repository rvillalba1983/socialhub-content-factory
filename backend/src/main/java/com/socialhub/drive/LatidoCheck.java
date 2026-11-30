package com.socialhub.drive;

import org.jmolecules.architecture.hexagonal.PrimaryPort;

/** La comprobación de los latidos: ¿tienen las carpetas de trabajo su «latido.txt» de hoy? */
@PrimaryPort
public interface LatidoCheck {

    /**
     * En modo real, ¿tiene cada carpeta de trabajo de las marcas un «latido.txt» escrito hoy (hora de Madrid)? El
     * resultado se guarda en la armería y sale en «Necesita atención» si falta alguno. Solo se guarda cuando cambia.
     */
    void check();
}
