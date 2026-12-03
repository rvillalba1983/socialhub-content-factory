package pitprobes;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import org.springframework.test.context.BootstrapWith;
import org.springframework.test.context.support.DefaultTestContextBootstrapper;

/** Anotación propia meta-anotada con @BootstrapWith (sonda de PitUnitProfileGuardTest). */
@Retention(RetentionPolicy.RUNTIME)
@BootstrapWith(DefaultTestContextBootstrapper.class)
public @interface BootstrapMeta {
}
