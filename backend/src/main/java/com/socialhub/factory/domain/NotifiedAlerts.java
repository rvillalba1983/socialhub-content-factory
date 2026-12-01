package com.socialhub.factory.domain;

import java.util.Collection;
import java.util.Set;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Las alertas de las que ya se avisó con un globo (se guardan, para no repetir tras reiniciar SocialHub). */
@SecondaryPort
public interface NotifiedAlerts {

    /** Las identidades ({@link FactoryAlert#identity()}) ya avisadas. */
    Set<String> keys();

    /** Anota estas alertas como avisadas. */
    void add(Collection<String> keys);

    /** Olvida todas las avisadas que no estén en {@code current} (alertas que ya no existen), para que la tabla no crezca sin fin. */
    void retainOnly(Collection<String> current);
}
