package com.socialhub.promotion;

import java.util.Optional;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/**
 * Lo que debe pasar justo después de guardar una promoción (ya confirmada en la base de datos): pedir las propuestas
 * de su primera semana si ya toca. Lo implementa el módulo de IA.
 */
@SecondaryPort
public interface PromotionSavedHook {

    /** @return el aviso que se enseña al guardar sobre sus propuestas, o vacío si no hay nada que decir */
    Optional<String> afterSave(SavedPromotion promotion);
}
