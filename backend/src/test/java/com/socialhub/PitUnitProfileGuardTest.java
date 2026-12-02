package com.socialhub;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Guardián del perfil de PIT «pit-unitarias» (sin Spring, sin base de datos).
 *
 * <p>El perfil excluye A MANO, en {@code excludedTestClasses} del {@code pom.xml}, las clases de prueba pesadas (las que
 * arrancan Spring o PostgreSQL): cada mutante vivo reiniciaría el contexto y la base de datos y la pasada semanal se
 * desborda (en la fase 13 se añadieron 8 sin apuntarlas). Esta prueba falla, nombrando la clase, si una prueba pesada no
 * casa con ningún patrón de la lista. Los patrones usan globos de PIT: {@code *} es cualquier cosa.
 *
 * <p>Lee {@code pom.xml} del directorio de trabajo (el de Surefire es {@code backend/}). Por eso está excluida de la
 * propia lista: PIT exige una batería base en verde y allí el directorio de trabajo puede ser otro.
 */
class PitUnitProfileGuardTest {

    private static final String PROFILE = "pit-unitarias";

    /** Anotaciones que arrancan Spring (también si llegan por una meta-anotación). */
    private static final Set<String> HEAVY_ANNOTATIONS = Set.of(
            "org.springframework.boot.test.context.SpringBootTest",
            "org.springframework.modulith.test.ApplicationModuleTest",
            "org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest",
            "org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest",
            "org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest",
            "org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest",
            "org.springframework.boot.jdbc.test.autoconfigure.JdbcTest",
            "org.springframework.boot.test.autoconfigure.jdbc.JdbcTest",
            "org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc",
            "org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc");

    /**
     * Paquete de la biblioteca de PostgreSQL embebido (zonky) y clases del proyecto que arrancan o conectan con la base
     * de datos. {@code PostgresBinaries} no cuenta: sus pruebas solo tocan archivos.
     */
    private static final String ZONKY_PACKAGE = "io.zonky";
    private static final Set<String> POSTGRES_TYPES = Set.of(
            "com.socialhub.platform.postgres.EmbeddedPostgres",
            "com.socialhub.platform.postgres.ModeDataSources",
            "com.socialhub.platform.postgres.ModeRoutingDataSource",
            "com.socialhub.platform.postgres.DatabaseConfiguration");

    @Test
    void everyHeavyTestClassIsExcludedFromTheUnitPitProfile() throws Exception {
        List<Pattern> exclusions = exclusionPatterns();
        assertThat(exclusions).as("el perfil %s debe tener excludedTestClasses", PROFILE).isNotEmpty();

        JavaClasses tests = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.ONLY_INCLUDE_TESTS)
                .importPackages("com.socialhub");

        Set<String> missing = new TreeSet<>();
        for (JavaClass type : tests) {
            if (!type.isTopLevelClass() || !isHeavy(type)) {
                continue;
            }
            String name = type.getName();
            if (exclusions.stream().noneMatch(p -> p.matcher(name).matches())) {
                missing.add(name);
            }
        }

        assertThat(missing)
                .as("Clases de prueba pesadas (Spring o PostgreSQL) que faltan en excludedTestClasses del perfil %s de"
                        + " backend/pom.xml; añade un <param>*.NombreTest</param> por cada una", PROFILE)
                .isEmpty();
    }

    @Test
    void globsFollowPitSemantics() {
        Pattern pattern = glob("*.FooTest");
        assertThat(pattern.matcher("com.socialhub.x.FooTest").matches()).isTrue();
        assertThat(pattern.matcher("com.socialhub.x.BarFooTest").matches()).isFalse();
        assertThat(glob("*FlowTest").matcher("com.socialhub.flows.PostLifecycleFlowTest").matches()).isTrue();
    }

    private static boolean isHeavy(JavaClass type) {
        for (JavaClass current : classAndSuperclasses(type)) {
            for (JavaAnnotation<?> annotation : current.getAnnotations()) {
                if (isHeavyAnnotation(annotation.getRawType(), new java.util.HashSet<>())) {
                    return true;
                }
            }
            if (current.getDirectDependenciesFromSelf().stream().anyMatch(d -> usesPostgres(d.getTargetClass(), current))) {
                return true;
            }
        }
        return false;
    }

    private static List<JavaClass> classAndSuperclasses(JavaClass type) {
        List<JavaClass> all = new ArrayList<>();
        all.add(type);
        all.addAll(type.getAllRawSuperclasses());
        return all;
    }

    private static boolean isHeavyAnnotation(JavaClass annotationType, Set<String> seen) {
        if (HEAVY_ANNOTATIONS.contains(annotationType.getName())) {
            return true;
        }
        if (!seen.add(annotationType.getName())) {
            return false;
        }
        for (JavaAnnotation<?> meta : annotationType.getAnnotations()) {
            if (isHeavyAnnotation(meta.getRawType(), seen)) {
                return true;
            }
        }
        return false;
    }

    private static boolean usesPostgres(JavaClass target, JavaClass self) {
        if (target.equals(self)) {
            return false;
        }
        String pkg = target.getPackageName();
        return POSTGRES_TYPES.contains(target.getName()) || pkg.equals(ZONKY_PACKAGE) || pkg.startsWith(ZONKY_PACKAGE + ".");
    }

    private static List<Pattern> exclusionPatterns() throws Exception {
        File pom = new File("pom.xml");
        assertThat(pom).as("pom.xml en el directorio de trabajo (backend/)").exists();
        var document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(pom);
        List<Pattern> patterns = new ArrayList<>();
        NodeList profiles = document.getElementsByTagName("profile");
        for (int i = 0; i < profiles.getLength(); i++) {
            Element profile = (Element) profiles.item(i);
            if (!PROFILE.equals(text(profile, "id"))) {
                continue;
            }
            NodeList lists = profile.getElementsByTagName("excludedTestClasses");
            for (int j = 0; j < lists.getLength(); j++) {
                for (Node child = lists.item(j).getFirstChild(); child != null; child = child.getNextSibling()) {
                    if (child instanceof Element param && "param".equals(param.getTagName())) {
                        patterns.add(glob(param.getTextContent().trim()));
                    }
                }
            }
        }
        return patterns;
    }

    private static String text(Element parent, String tag) {
        NodeList nodes = parent.getElementsByTagName(tag);
        return nodes.getLength() == 0 ? "" : nodes.item(0).getTextContent().trim();
    }

    /** Globo de PIT: {@code *} casa con cualquier cosa; el resto, literal. */
    private static Pattern glob(String glob) {
        StringBuilder regex = new StringBuilder();
        for (String part : glob.split("\\*", -1)) {
            if (regex.length() > 0) {
                regex.append(".*");
            }
            regex.append(Pattern.quote(part));
        }
        return Pattern.compile(regex.toString());
    }
}
