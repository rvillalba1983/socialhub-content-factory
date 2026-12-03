package com.socialhub.publishing.domain;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Comprueba si un enlace https responde. Nunca llega a direcciones privadas ni locales. */
@SecondaryPort
public interface LinkProbe {

    LinkState probe(String url);
}
