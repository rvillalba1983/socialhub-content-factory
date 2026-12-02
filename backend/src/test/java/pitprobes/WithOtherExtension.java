package pitprobes;

import org.junit.jupiter.api.extension.Extension;
import org.junit.jupiter.api.extension.ExtendWith;

/** Sonda de PitUnitProfileGuardTest: usa otra extensión que no es la de Spring. No es una prueba y no se ejecuta. */
@ExtendWith(WithOtherExtension.Other.class)
public class WithOtherExtension {
    public static class Other implements Extension {
    }
}
