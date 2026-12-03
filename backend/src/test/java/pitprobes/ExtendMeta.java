package pitprobes;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** Anotación propia meta-anotada con @ExtendWith(SpringExtension.class) (sonda de PitUnitProfileGuardTest). */
@Retention(RetentionPolicy.RUNTIME)
@ExtendWith(SpringExtension.class)
public @interface ExtendMeta {
}
