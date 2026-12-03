package com.socialhub.updates.domain;

import java.util.List;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Dónde se publican las versiones (GitHub Releases). */
@SecondaryPort
public interface ReleaseSource {

    /** Las releases publicadas (sin borradores), en cualquier orden. Vacío si no hay ninguna. */
    List<Release> releases();
}
