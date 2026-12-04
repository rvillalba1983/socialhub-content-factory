package com.socialhub.publishing.adapter.out.instagram;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** La traducción de los errores de Meta: manda el subcódigo conocido, luego el código y, si no, el código HTTP. */
class MetaErrorsTest {

    private static final String PERMISSIONS = "a la clave le faltan permisos";

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            400 | 10    | 33      | Meta no la acepta: Meta no encuentra esa cuenta
            500 | 4     | 2207042 | Meta no la acepta: se ha alcanzado el límite diario
            400 | 10    | 0       | a la clave le faltan permisos
            400 | 200   | 0       | a la clave le faltan permisos
            400 | 299   | 0       | a la clave le faltan permisos
            400 | 199   | 0       | Meta respondió con un error (código 199)
            400 | 300   | 0       | Meta respondió con un error (código 300)
            400 | 4     | 0       | Meta limita las llamadas
            400 | 17    | 0       | Meta limita las llamadas
            400 | 32    | 0       | Meta limita las llamadas
            400 | 613   | 0       | Meta limita las llamadas
            400 | 80002 | 0       | Meta limita las llamadas
            400 | 80004 | 0       | Meta limita las llamadas
            400 | 100   | 0       | Meta no acepta lo enviado
            400 | 368   | 0       | Meta ha bloqueado temporalmente la acción
            400 | 9004  | 0       | Meta no pudo descargar el archivo
            400 | 9007  | 0       | el contenido aún no está listo para publicarse
            400 | 36000 | 0       | Meta no acepta el contenido
            400 | 36001 | 0       | Meta no acepta el contenido
            400 | 36003 | 0       | Meta no acepta el contenido
            503 | 1     | 0       | Meta tuvo un fallo interno (error 503)
            600 | 1     | 0       | Meta respondió con un error (código 1)
            """)
    void translatesWhatMetaSays(int http, int code, int subcode, String start) {
        assertThat(MetaErrors.translate(http, code, subcode)).startsWith(start);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            0  | Meta respondió con un error (código 1): el detalle está en «Operaciones externas»
            77 | Meta respondió con un error (código 1, subcódigo 77): el detalle está en «Operaciones externas»
            """)
    void anUnknownErrorGivesItsNumbers(int subcode, String message) {
        assertThat(MetaErrors.translate(400, 1, subcode)).isEqualTo(message);
    }
}
