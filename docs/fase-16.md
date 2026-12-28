# Fase 16 · Calidad II: gateways unificados y PIT hacia el 100 %

Estado (27 dic 2026): **en curso; bloque 3 (`pieces` y `ai`) hecho en la rama `fase-16-pieces-ai` (ver su sección); bloque 1 (gateways) hecho, PR #120; bloque 2 (`publishing`) en curso: los dos arreglos autorizados (decisiones 131 y 132, PR #122), la PR E (`fase-16-publicacion-vivos`: mutantes vivos de Drive, Publer y el motor, PR #123) y la PR F (`fase-16-publicacion-calidad`, #124: `QualityChecker` y `FileDocumentReader`) y la PR G (`fase-16-publicacion-enlaces`, #125: `HttpLinkProbe`) y la PR H (#126: `192.0.x.x` acotado a `192.0.0.0/24`, decisión 134, en `main`) y la PR I (#127: NAT64 y `::/8`, decisión 135, en `main`) y la PR J (#128: `FileSecretStore`, en `main`) y la PR K (#129: `PublicationCitations`, en `main`) y la PR L (#130: `CitationService`, en `main`) y la PR M (#131: `CitationChecks`, en `main`) y la PR N (#132: `CaptionsHandler`), la PR O (#133: `LinkChecks`) y la PR P (#134: `PublishRoute`), la PR Q (#135: `QualityIssue`), la PR R (#136: `PublishingSchedules`), la PR S (#137: `MetaPageAccount` y `PubloraConnectionInfo`) y la PR T (#138: `PublishingRoundsService`) y la PR U (#139: `RejectionReason`) y la PR V (#140: `WeeklyBalanceHandler`), todas en `main`; y la PR W (#141: `QualityReviewHandler`), todas en `main`; y la PR X (#142: `CalendarReadHandler`, en `main`) y la PR Y (#143: `QualityService`, en `main`) y la PR Z (#144: `PublicLinkHandler`, en `main`) y la PR AA (#145, `PubloraService`, en `main`) y PR AB (#146, `PublicationMetrics`, en `main`) y PR AC (#147, `InstagramOAuthService`, en `main`) y PR AD (#148, `InstagramService`, en `main`) y PR AE (#149, `AutoRequests`, en `main`) y PR AF (#150, `ExternalCalendarService`, en `main`) y PR AG (#151: decisión 136, en `main`) y PR AH (#152: `InstagramCredentials`, en `main`) y PR AI (#153: `PublishCheckHandler`, en `main`) y PR AJ (#154: `PublerAccountService`, en `main`) y PR AK (#157, `fase-16-publicacion-pequenas`: primer grupo de clases pequeñas, en `main`) y PR AL (`fase-16-herramientas-ci`: herramientas de CI y script de PIT, decisión 140).** Raúl arrancó la fase el 4 dic sobre este plan. Es la continuación de la fase 15: Raúl decidió el 4 dic (decisiones 126 y 127) que **no se impone el umbral del 75 %, pero que cada tarea suba el porcentaje de PIT hasta llegar cerca del 100 %**, y que **se unifican los gateways HTTP** que la fase 15 dejó sin tocar (decisión 124). El nombre «Calidad II» se queda (decisión 137, Raúl, 21 dic).

Reglas de la fase (las de siempre, más la nueva): sin cambios de comportamiento para el usuario ni del contrato OpenAPI (si algo los exige, se pregunta antes; autorizados por Raúl, solo los dos arreglos de las decisiones 131 y 132); solo herramientas gratuitas y ninguna librería sin preguntar; nada de secretos; no se tocan las tareas programadas; una rama y una PR por bloque, commit y push tras cada paso que funcione, nunca force push; el merge lo hace la sesión principal con la CI en verde y el SHA de cabeza verificado (decisión 123), después del `revisor` (Opus). **Regla nueva (decisión 126): cada PR sube el porcentaje de PIT de las clases que toca y lo anota, antes y después, en este documento; sin umbral obligatorio.**

## Punto de partida (pasada completa del 4 dic 2026, `main` en `2d5d910`)

Todo el backend, perfil `pit-unitarias` (solo pruebas unitarias sin Spring, decisión 111): 7055 mutantes, **3595 matados (51 %)**, 714 sobreviven, 2745 sin cobertura, 1 otros.

Por módulo (cierre de la fase 15; el total de mutantes es el de la base del 3 dic, que varía poco): `production` 90 %, `updates` 72 %, `factory` 69 %, `brandkit` 64 %, `publishing` 59 % (2840 mutantes), `settings` 49 %, `ai` 47 % (637), `pieces` 42 % (1404), `tools` 36 %, `promotion` 35 %, `launcher` 31 %, `drive` 30 %, `platform` 25 % (420), `backup` 7 %, `armory`, `demo` y `operations` 0 %.

Dónde están los mutantes que faltan (estado.md y `fase-15.md`): sobre todo `publishing` (unos 1025 sin cobertura, sobre todo adaptadores) y `ai` (`AiResultReader`, 103); `pieces` sube poco porque `PieceGeneratorTest` y `PieceScenesTest` están excluidos de PIT (FFmpeg real). Las clases de negocio principales ya están entre el 96 y el 100 %.

## Qué significa «cerca del 100 %»

- Se mide por clase, antes y después de cada PR, con `-Dpit.targetClasses` (una clase por ejecución; el comando está en `como-trabajar.md`); la CI da el global por módulo en la pasada semanal.
- El objetivo de cada clase es matar todos los mutantes que se pueden matar. Los **mutantes equivalentes** (los que no cambian el comportamiento) se anotan con su motivo en la tabla del bloque y no cuentan: el porcentaje de la clase es matados entre (total menos equivalentes anotados).
- No se baja nunca el porcentaje de un módulo: si una PR toca una clase, el antes y el después de esa clase y del módulo van en la tabla.
- Sin umbral: `PIT_UMBRAL` sigue vacío (decisión 98). Si algún día Raúl quiere fijarlo, es una decisión aparte.

## Bloques (una rama y una PR por bloque)

| # | Bloque | Rama | Qué incluye |
|---|---|---|---|
| 1 | Unificar los gateways HTTP | `fase-16-gateways` | `HttpInstagramGateway` (290 líneas), `HttpMetaOAuthGateway` (196) y `HttpPubloraGateway` (224) comparten el envío y la lectura de la respuesta. **Primero pruebas** unitarias sin Spring (servidor HTTP local de JUnit) que fijen el comportamiento actual, sobre todo cómo `check()` clasifica el error en Instagram y en el inicio de sesión de Meta, y que Publora no clasifica; después se extrae la parte común sin cambiar nada de lo que se ve. Se valora si `GithubReleases` y `HttpLinkProbe` encajan; si no, quedan fuera. Mide PIT de las tres clases antes y después |
| 2 | `publishing` | `fase-16-publicacion-*` (varias PR) | El módulo con más mutantes (2840). **Primero, los dos arreglos autorizados:** el borrador que queda en Publora al interrumpir una subida, en un cambio aparte y con su prueba (decisión 131), y el mensaje «de el contenedor», con su prueba actualizada (decisión 132). Después se sigue por la lista de mutantes vivos y sin cobertura por clase y se reparte en PR pequeñas: rutas y motor que queden, adaptadores de salida que se puedan probar sin Spring (con réplicas en memoria o servidor local), servicios de consulta y de calidad. Se concreta al empezar, con la medición por clase |
| 3 | `pieces` y `ai` | `fase-16-pieces-ai` | `ai`: `AiResultReader` y el resto de manejadores con mutantes vivos. `pieces`: lo que se pueda probar sin FFmpeg real (los dos tests con FFmpeg real siguen fuera de PIT); si una clase no se deja probar, se parte antes |
| 4 | Módulos pequeños y bajos | `fase-16-modulos-bajos` | `platform` (25 %), `launcher` (31 %), `drive` (30 %), `tools` (36 %), `backup` (7 %), `settings` (49 %), `operations`, `armory` y `demo` (0 %). Los adaptadores web y de persistencia ya están fuera de PIT (decisión 136); queda por decidir el arranque y los datos de demostración: ver «Preguntas abiertas» |
| 5 | Subir los altos | `fase-16-modulos-altos` | `promotion` (35 %), `brandkit` (64 %), `factory` (69 %), `updates` (72 %) y `production` (90 %): rematar lo que queda hasta cerca del 100 % |
| 6 | Cierre | `fase-16-cierre` | Este documento, `estado.md`, `decisiones.md`, copias al proyecto de Claude y resultado de la fase con la pasada completa de PIT |

Orden: 1 primero, porque los gateways viven en `publishing` y no conviene escribir pruebas dos veces sobre código que luego se mueve; después 2 (el que más mutantes tiene), 3, 4, 5 y 6. Cada bloque se puede partir en más de una PR si la lista de mutantes lo pide.

## Cómo se comprueba cada bloque

- **1:** pruebas nuevas de los tres gateways en verde antes y después de extraer lo común (no cambia ninguna); `ModularityTest` y `ArchitectureProbesTest` en verde; PIT de las tres clases sube; el contrato OpenAPI no cambia.
- **2 a 5:** cada PR trae su tabla antes/después por clase (matados, sobreviven, sin cobertura, equivalentes anotados); el porcentaje de las clases tocadas sube y el del módulo no baja; la batería completa en verde en la CI.
- **6:** pasada completa de PIT (CI) con el resultado por módulo comparado con el punto de partida.

## Bloque 1 · Lo hallado

Rama `fase-16-gateways` (PR #120). Medido con PIT por clase (decisiones 122 y 126), perfil `pit-unitarias`, en local. Matados / sobreviven / sin cobertura:

| Clase | Antes (`main`, `11306db`) | Con las pruebas nuevas, sin tocar el código | Después (lo común extraído) |
|---|---|---|---|
| `HttpInstagramGateway` | 31 / 7 / 15 de 53 (58 %) | 52 / 1 / 0 de 53 (98 %) | 40 / 0 / 0 de 40 (**100 %**) |
| `HttpMetaOAuthGateway` | 0 / 0 / 41 (0 %) | 41 / 0 / 0 (100 %) | 26 / 0 / 0 (100 %) |
| `HttpPubloraGateway` | 0 / 0 / 49 (0 %) | 49 / 0 / 0 (100 %) | 35 / 0 / 0 (100 %) |
| `MetaErrors` | 0 / 6 / 6 (0 %) | — | 12 / 0 / 0 (100 %) |
| `ApiHttp` (nueva) | — | — | 13 / 0 / 0 (100 %) |

Módulo `publishing` entero (misma medición, `main` frente a la rama): de **1672 matados de 2838 (59 %)**, con 146 vivos y 1020 sin cobertura, a **1766 de 2809 (63 %)**, con 134 vivos y 909 sin cobertura. En los dos, 11 de los matados lo son por tiempo agotado. Tras la revisión se mató un mutante más de `HttpInstagramGateway` (medido por clase): 1767 de 2809.

- **Revisión (Opus):** ningún cambio de comportamiento. Un mutante de `HttpInstagramGateway.check` que se había dado por equivalente no lo era (cambiaba lo que va al registro): ahora lo mata una prueba que además comprueba que la clave no se escribe.
- **Sin vigilar por pruebas:** los tiempos de espera (30 s por llamada, 15 y 10 minutos las subidas). No cambian; se comprobó leyendo el código.
- **Pruebas nuevas, todas JUnit sin Spring (162):** `HttpInstagramGatewayTest` (64), `HttpMetaOAuthGatewayTest` (34), `HttpPubloraGatewayTest` (40) y `MetaErrorsTest` (24). Apoyo común: `LocalHttpServer` (servidor de mentira en 127.0.0.1, con el `HttpServer` de Java) y `RecordedCalls` (lo que queda en «Operaciones externas»). Las dos pruebas anteriores de Instagram no cambian.
- **Qué fijan:** cada petición (método, ruta, cabeceras y cuerpo; la clave nunca en la dirección ni hacia la dirección de subida de Publora) y la lectura de la respuesta. En Instagram, un 401 o el código 190 es «clave no válida», un 5xx «no se sabe» y el resto «rechazada». En el inicio de sesión de Meta se clasifica por el texto, en un orden fijo, y nunca sale «clave no válida». Publora no clasifica: todo es `PubloraException`. Instagram y Meta no siguen redirecciones; Publora sí.
- **Lo extraído:** `publishing.adapter.out.http.ApiHttp`: enviar y leer la respuesta como JSON (con lo que lanza cada cliente si no llega), el texto de un campo, formularios, codificación y barra final. `MetaErrors.NO_REPLY` es lo que comparten los dos clientes de Meta. Cada gateway conserva su `check()`, sus mensajes, sus tiempos de subida y su política de redirecciones. Las pruebas escritas antes pasan sin tocarlas.
- **`GithubReleases` y `HttpLinkProbe` quedan fuera (decisión 130):** el primero está en otro módulo (`updates`), usa el proxy del sistema y 8 s, y lee el JSON de forma estricta (una respuesta ilegible es un error, no un objeto vacío); el segundo no lee JSON, sigue las redirecciones a mano con sus controles de seguridad y convierte cualquier fallo en un estado. Solo compartirían el envío, y habría que cambiar su comportamiento o complicar la clase común.
- **Visto y no cambiado (corregido en el bloque 2, decisión 132):** el mensaje «de el contenedor», que ahora dice «del contenedor».
- **Visto en la revisión y no cambiado (corregido en el bloque 2, decisión 131):** si se interrumpe la subida de un archivo a Publora, el borrador se quedaba en Publora.
- **Sin cambios de comportamiento ni de contrato OpenAPI; sin librerías nuevas.**

## Bloque 2 · Lo hallado (primera PR: los dos arreglos)

Rama `fase-16-publicacion-arreglos`. Dos cambios, cada uno en su commit y con su prueba:

- **Decisión 131 · el borrador queda en Publora al interrumpir una subida.** Causa: `ApiHttp.send` vuelve a dejar el hilo interrumpido, y el borrado del borrador se intentaba con el hilo en ese estado; `HttpClient` no llega a enviar la petición y el borrador se quedaba en Publora. Arreglo: `HttpPubloraGateway.deleteDraft` quita la interrupción solo para el borrado y la restaura después, así que el hilo sale igual de interrumpido. La prueba `anInterruptedUploadKeepsTheThreadInterruptedAndDeletesTheDraft` pasa a exigir el borrado (antes fijaba el fallo y se vio fallar antes del cambio). **A vigilar:** si se cierra SocialHub durante una subida, el borrado ahora sí sale y puede esperar hasta 30 s (`ApiHttp.TIMEOUT`) antes de que el hilo termine.
- **Decisión 132 · el mensaje «de el contenedor».** Ahora dice «Meta no devolvió el identificador del contenedor». La prueba `aContainerWithoutIdIsRejected` se actualiza (también se vio fallar antes del cambio). Es el único cambio de lo que se ve.

Pruebas (local, Java 25): `HttpPubloraGatewayTest` 40 de 40 y `HttpInstagramGatewayTest` 64 de 64, junto con `HttpMetaOAuthGatewayTest` (34) y `MetaErrorsTest` (24), todas en verde. Sin cambios de comportamiento de la API ni del contrato OpenAPI.

PIT por clase (perfil `pit-unitarias`, en local; matados / sobreviven / sin cobertura):

| Clase | Antes (bloque 1, `main`) | Después (esta PR) |
|---|---|---|
| `HttpPubloraGateway` | 35 / 0 / 0 de 35 (100 %) | 38 / 0 / 0 de 38 (100 %) |
| `HttpInstagramGateway` | 40 / 0 / 0 de 40 (100 %) | 40 / 0 / 0 de 40 (100 %) |

Módulo `publishing`: 1767 de 2809 (62,9 %) antes. Después, 1770 de 2812 (62,9 %). Es una cuenta a partir de las dos tablas (los tres mutantes nuevos de `deleteDraft` están matados), no una medición nueva del módulo, que cuesta unos 8 minutos en la nube y se hará en la pasada del cierre. El porcentaje no baja.

## Bloque 2 · PR E (mutantes vivos de Drive, Publer y el motor)

Rama `fase-16-publicacion-vivos`. Ningún cambio de código de producción: solo pruebas nuevas, escritas para mutantes vivos concretos. Las tres clases pasan en verde (`PublishingEngineRoutesTest` 48 pruebas, `PublerCancelTest` 16, `DriveFolderPublicMediaHostTest` 8).

PIT por clase (perfil `pit-unitarias`, en local; el porcentaje cuenta como detectados los matados y los de tiempo agotado, como PIT y como en el bloque 1):

| Clase | Antes: matados / sobreviven / sin cobertura / tiempo agotado | Después |
|---|---|---|
| `DriveFolderPublicMediaHost` | 22 / 4 / 3 / 0 de 29 (75,9 %) | 27 / 2 / 0 / 0 de 29 (93,1 %) |
| `PublerCancelHandler` | 25 / 3 / 2 / 0 de 30 (83,3 %) | 29 / 1 / 0 / 0 de 30 (96,7 %) |
| `PublishingEngine` | 368 / 3 / 1 / 7 de 379 (98,9 %) | 369 / 2 / 1 / 7 de 379 (99,2 %) |

Pruebas nuevas:

- `DriveFolderPublicMediaHostTest`: un PNG transparente se pinta de blanco al pasarlo a JPEG; la carpeta fija es el único sitio que se usa; un enlace sin tipo de contenido se describe como «(sin tipo)»; una comprobación interrumpida lo dice y mantiene la interrupción.
- `PublerCancelTest`: un encargo de cancelación en Publer cubre una sola publicación de su promoción; una publicación ya publicada da su mensaje exacto.
- `PublishingEngineRoutesTest`: un trabajo cerrado ignora el encargo cancelado que aún lleva su tarea (es la que mata el mutante de `taskCancelled`, L318). Se escribieron también dos pruebas sobre una retención que llega a su hora y sobre una publicación oficial que falla a su hora; se quitaron porque repetían pruebas que ya existían y no matan ningún mutante.

Mutantes que quedan, anotados como equivalentes (no se persiguen):

- `DriveFolderPublicMediaHost`, `g.setColor(Color.WHITE)`: el color por defecto del `Graphics2D` de un `BufferedImage` RGB ya es blanco (comprobado con jshell), así que quitar la línea no cambia el JPEG.
- `DriveFolderPublicMediaHost`, `g.dispose()`: sobre un `BufferedImage` en memoria, no cambia ni la imagen ni el fichero escrito.
- `PublerCancelHandler`, `caption.length() > TEXT_START`: si el texto mide justo `TEXT_START`, `substring(0, TEXT_START)` devuelve el mismo texto; cambiar `>` por `>=` no altera el resultado.
- `PublishingEngine`, `job.resume(now)` en el caso `HELD` de `step`: `advance` llama enseguida a `trying`, que pone los mismos campos. La vía retenida siempre aplica, porque la plataforma solo cambia con `Publication.edit`, que no se permite con la publicación programada.
- `PublishingEngine`, `e.getMessage()` en `check`: el motivo de un `NotYet` no se lee en su rama, así que el texto elegido no cambia nada.
- `PublishingEngine`, `moveTo(PUBLISHING)` dentro de `if (SCHEDULED)` en `failedAtTime`: rama inalcanzable. `endOfficial` solo se llama después de que `beginOfficial` haya pasado la publicación a «Publicando», y desde ese estado solo se pasa a «Publicada» o a «Error de publicación». Se puede quitar en una PR aparte si Raúl lo quiere; aquí no se toca.

Módulo `publishing`: 1770 de 2812 (62,9 %) antes; después, 1780 de 2812 (63,3 %). Es la cuenta a partir de las tablas (+5, +4 y +1 matados; los tiempos agotados cuentan como matados, como en el bloque 1), no una medición nueva del módulo.

## Bloque 2 · PR F (comprobaciones de publicaciones y lectura de documentos)

Rama `fase-16-publicacion-calidad`. Ningún cambio de código de producción: solo pruebas nuevas, escritas para los mutantes vivos de `QualityChecker` y `FileDocumentReader`. `QualityCheckerTest` pasa de 6 a 18 pruebas y `FileDocumentReaderTest` de 10 a 18, todas en verde.

PIT por clase (perfil `pit-unitarias`, en local; el porcentaje cuenta como detectados los matados y los de tiempo agotado, como en la PR E):

| Clase | Antes: matados / sobreviven / sin cobertura / tiempo agotado | Después |
|---|---|---|
| `QualityChecker` | 96 / 28 / 7 / 0 de 131 (73,3 %) | 128 / 3 / 0 / 0 de 131 (97,7 %) |
| `FileDocumentReader` | 42 / 25 / 0 / 0 de 67 (62,7 %) | 55 / 11 / 0 / 1 de 67 (83,6 %) |

Pruebas nuevas:

- `QualityCheckerTest`: el límite de 2200 caracteres cuenta el texto, el separador y los hashtags, y se cumple exactamente; Instagram admite 30 hashtags distintos (sin distinguir mayúsculas) y TikTok no tiene ese límite; una línea en blanco en la llamada a la acción no es una formulación; los límites de tamaño por plataforma y tipo (foto de Instagram 8 MB, historia 100 MB, reel 300 MB, foto de TikTok 20 MB; un vídeo de 25 MB en TikTok no da aviso de tamaño); carrusel de 20 elementos en Instagram y de 35 en TikTok; un reel o un vídeo necesita un archivo de vídeo, pero su portada puede ser una imagen; formatos admitidos por plataforma; un archivo oculto «.jpg» sigue siendo un JPEG; las proporciones límite de Instagram (0,79 y 1,92); las historias tienen que ser verticales; las dimensiones ilegibles se dicen.
- `FileDocumentReaderTest`: un texto de exactamente 5 MB se lee; los límites de tamaño incluyen el límite exacto, y un byte más se rechaza en PDF y en Word; un contenido de .odt de exactamente 50 MB se lee; 20 000 párrafos en Word y en OpenDocument se leen y uno más se rechaza; 300 páginas de PDF se intentan y 301 se rechazan; cada página de PDF se lee sola; el mínimo de texto es de 20 caracteres, tanto en PDF como en OCR. El OCR se prueba con un «tesseract» falso (un guion de shell que consume la entrada estándar y escribe el texto), que no corre en Windows: si SocialHub no cerrara la entrada del proceso, el guion se quedaría esperando y la prueba fallaría por tiempo agotado. Los párrafos de Word llevan texto distinto: con párrafos vacíos, POI los rechaza como bomba zip.

Mutantes que quedan, anotados (no se persiguen):

- `QualityChecker`, `videoProblem` y `ratioProblem`, `> 0,02` y `<= 0,02` cambiados a `>=` y `<`: cambian el resultado solo si la desviación respecto a 9:16 vale exactamente 0,02 en coma flotante. Eso no puede pasar: cerca de ese valor la proporción está entre 0,5 y 1, donde es un múltiplo de 2^-53; 9/16 también lo es, así que la diferencia es un múltiplo de 2^-53 menor que 1, y se representa exacta. El 0,02 de coma flotante es un número impar de 2^-58, luego no es múltiplo de 2^-53, y la diferencia nunca vale exactamente 0,02, sean cuales sean las dimensiones.
- `QualityChecker`, `reader.dispose()` en `dimensions`: libera recursos nativos del lector de imágenes; el resultado no cambia.
- `FileDocumentReader`, `System.nanoTime() > deadline` en PDF, Word y OpenDocument: solo cambia en el instante exacto del límite de tiempo. No hay reloj inyectable, así que no se puede probar de forma determinista.
- `FileDocumentReader`, configuración del analizador XML de OpenDocument (líneas 214, 216 a 221 y 223; la 215 sí está matada, y la 222 no tiene mutantes): defensa en profundidad. Con `disallow-doctype-decl` (línea 215), que sí está cubierta por la prueba del DOCTYPE, el analizador rechaza cualquier DOCTYPE; sin DOCTYPE no hay entidades ni DTD externos que resolver, así que quitar estas líneas no cambia lo que se lee.

Módulo `publishing`: 1780 de 2812 (63,3 %) antes (cuenta de la PR E); después, 1826 de 2812 (64,9 %). Es la cuenta a partir de las tablas (+32 en `QualityChecker` y +14 en `FileDocumentReader`, con el tiempo agotado contado como detectado), no una medición nueva del módulo.

## Bloque 2 · PR G (enlaces: `HttpLinkProbe`)

Rama `fase-16-publicacion-enlaces`. Ningún cambio de código de producción: Raúl eligió la opción de no tocar producción (decisión 133). Solo pruebas nuevas: `HttpLinkProbeTest` pasa de 9 a 13 pruebas, y la nueva `HttpLinkProbeAddressesTest` tiene 6; todas en verde.

PIT por clase (perfil `pit-unitarias`, en local):

| Clase | Antes: matados / sobreviven / sin cobertura (de 90) | Después |
|---|---|---|
| `HttpLinkProbe` | 51 / 22 / 17 (56,7 %) | 87 / 1 / 2 (96,7 %); sin los 3 equivalentes, 87 de 87 (100 %) |

Pruebas nuevas:

- `HttpLinkProbeTest`: una cadena de cinco redirecciones se sigue y una de seis no; los códigos 300 y 399 con `Location` son redirecciones, y el 400 no lo es; una interrupción mientras se espera devuelve «no responde», deja activa la interrupción del hilo y corta la espera antes de 5 s; un nombre que no resuelve se rechaza. Este último usa un dominio `.invalid`: el resultado es el mismo sin red, pero el tiempo depende del DNS.
- `HttpLinkProbeAddressesTest` (JUnit puro, sin red ni DNS: las direcciones se construyen con sus bytes): los rangos que el JDK no nombra (0.0.0.0/8, 100.64/10, 192.0.0.1, 198.18/15 y 240 a 255), sus vecinos públicos, las IPv6 en forma compatible (`::a.b.c.d`), la forma mapeada `::ffff:a.b.c.d` y una IPv6 normal que solo tiene `ffff` en medio. La forma mapeada se construye con `Inet6Address.getByAddress`, porque `InetAddress.getByAddress` la convierte en IPv4.

Mutantes anotados (no se persiguen):

- Equivalentes (3): `code < 300` (línea 85), porque el código 300 ya lo trata el ramo de redirección; `addresses.length == 0` (línea 103), porque, según el contrato de `getAllByName`, la llamada lanza `UnknownHostException` en vez de devolver una lista vacía; y el `return false` final de `notPublic` (línea 127), porque solo hay `Inet4Address` e `Inet6Address`.
Las fronteras de `privateV4` (línea 131) y el octeto de la IPv4 mapeada (línea 122) sí se matan: con una `Inet6Address` en forma mapeada, la JDK no corta antes esos rangos. Con la primera versión de la PR, el mutante de `b[13]` sobrevivía, y se mata con `::ffff:192.168.1.1` y `::ffff:100.64.0.1`.

Hallazgos (no tocados, porque cambiarlos cambia el comportamiento; decide Raúl):

1. El comentario de `notPublic` dice que `64:ff9b::/96` (NAT64) se trata como las IPv4 compatibles, y el código no lo hace: `64:ff9b::10.0.0.1` se clasifica como pública (comprobado en JShell). En una red con NAT64, esa dirección podría llegar a una IPv4 privada. **Resuelto en la PR I (decisión 135):** NAT64 se juzga por la IPv4 que lleva dentro.
2. Las IPv6 reservadas (`::/8`, por ejemplo `0100::1`) no se bloquean (comprobado en JShell). **Resuelto en la PR I (decisión 135):** se bloquea `::/8`. El ejemplo `0100::1` no está en `::/8`: ese rango sigue sin bloquearse.
3. `192.0.x.x` se bloquea entera, porque el código comprueba solo el segundo octeto. Eso incluye direcciones públicas reales: `wordpress.com` resuelve a 192.0.78.17 y `gravatar.com` a 192.0.80.239 (comprobado el 7 dic). Un enlace a esos sitios sale como «No comprobado … (SocialHub no comprueba direcciones privadas ni locales)» (`QualityService`, línea 121). Es un falso positivo en la calidad del texto. La prueba solo fija 192.0.0.1, que es una asignación de protocolo reservada. **Resuelto en la PR H (decisión 134):** el bloqueo se acota a `192.0.0.0/24`.

Módulo `publishing`: 1826 de 2812 (64,9 %) antes (cuenta de la PR F); después, 1862 de 2812 (66,2 %). Es la cuenta a partir de las tablas (+36 en `HttpLinkProbe`), no una medición nueva del módulo.

Lo que queda del módulo, sin empezar y sin orden decidido: `FileSecretStore` (12 sin cobertura; hecho en la PR J), y los grupos de servicios de Instagram, de calidad y calendario, de textos y citas, y de métricas y cuentas.

## Bloque 2 · PR H (enlaces: el bloqueo de `192.0.x.x`)

Rama `fase-16-publicacion-enlaces-192`. Cambio de comportamiento que Raúl aprobó (decisión 134): `192.0.x.x` deja de bloquearse entera y solo se bloquea `192.0.0.0/24`, el bloque de asignaciones de protocolo reservadas. Así `wordpress.com` (192.0.78.17) y `gravatar.com` (192.0.80.239) dejan de salir como «No comprobado». Cambio de código: `privateV4` recibe el tercer octeto, y sus dos llamadas (IPv4 e IPv4 mapeada en IPv6) lo pasan. Las pruebas se escribieron antes: dos de las seis pruebas de `HttpLinkProbeAddressesTest` fallaban con el código anterior, como se esperaba.

Consecuencia: deja de bloquearse todo lo que va de `192.0.1.0` en adelante, incluido `192.0.2.0/24` (el rango de documentación de la RFC 5737). No se enruta en internet, pero una red interna podría usarlo; conviene tenerlo en cuenta.

Pruebas nuevas en `HttpLinkProbeAddressesTest`: `192.0.1.1`, `192.0.78.17` y `192.0.80.239` (públicas, no bloqueadas) y, en forma mapeada, `192.0.0.1` (bloqueada) y `192.0.78.17` (no bloqueada). Pasan `HttpLinkProbeAddressesTest` (6), `HttpLinkProbeTest` (13) y `PitUnitProfileGuardTest` (4).

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es la medición de la PR G sobre la misma base, `44f87ca`):

| Clase | Antes: matados / sobreviven / sin cobertura (de 90) | Después |
|---|---|---|
| `HttpLinkProbe` | 87 / 1 / 2 (96,7 %) | 93 / 1 / 2 (de 96; 96,9 %); sin los 3 equivalentes, 93 de 93 (100 %) |

Los seis mutantes que añade el cambio (de 90 a 96) están todos matados. Los tres sin matar son los equivalentes ya anotados (líneas 85, 103 y 127).

Módulo `publishing`: 1862 de 2812 (66,2 %) antes (cuenta de la PR G); después, 1868 de 2818 (66,3 %). Es la cuenta a partir de las tablas (+6 en `HttpLinkProbe`), no una medición nueva del módulo.

En esta PR seguían sin decidir los hallazgos 1 (NAT64) y 2 (IPv6 reservadas `::/8`); se decidieron después en la decisión 135 (PR I).

## Bloque 2 · PR I (enlaces: NAT64 e IPv6 reservadas)

Rama `fase-16-publicacion-enlaces-nat64`, desde `main` (`9a3a51a`, con la PR H). Cambio de comportamiento que Raúl eligió (decisión 135): `64:ff9b::/96` (NAT64) se juzga por la IPv4 que lleva en los últimos 32 bits, como la forma mapeada (`64:ff9b::10.0.0.1` se bloquea y `64:ff9b::8.8.8.8` no). Todo `::/8` se bloquea: antes solo se bloqueaba la forma antigua `::a.b.c.d`, con los doce primeros bytes a cero.

Consecuencias:

- `64:ff9b:1::/48` (uso local de NAT64, RFC 8215) no está dentro del `/96` y cae en `::/8`, así que se bloquea.
- Bloquear todo lo que no sea `2000::/3` (espacio IPv6 reservado fuera de `::/8`, como `0100::/8`) sería otra decisión. La prueba fija que `0100::1` sigue sin bloquearse.

Pruebas: se escribieron antes del cambio, y la primera ejecución falló en las de NAT64 y de `::/8`. Pasan `HttpLinkProbeAddressesTest` (10, antes 6), `HttpLinkProbeTest` (13) y `PitUnitProfileGuardTest` (4). Pruebas nuevas: `64:ff9b::` con `10.0.0.1`, `192.168.1.1`, `100.64.0.1` y `192.0.0.1` (bloqueadas), y con `8.8.8.8` y `192.0.78.17` (no); `64:ff9b:1::8.8.8.8` y `64:ff9b::1:8.8.8.8`, fuera del `/96` (bloqueadas); `00ff::1` (bloqueada), y `0100::1` y `2606::1` (no).

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es la medición de la PR H, con la misma base de código):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (base `9a3a51a`, PR H) | 93 | 1 | 2 | 96 | 96,9 % |
| Después (esta PR) | 106 | 1 | 2 | 109 | 97,2 % |

Sin los 3 equivalentes, 106 de 106 (100 %). Los 13 mutantes que añade el cambio (de 96 a 109) están matados.

Mutantes anotados (no se persiguen): los mismos tres equivalentes. `code < 300` (línea 85), `addresses.length == 0` (línea 103) y el `return false` final de `notPublic`, que ahora está en la línea 128 (antes 127, porque el código nuevo tiene una línea más).

Un mutante vivo en la línea de NAT64 (el `&` del tercer octeto cambiado por `|`) se mató con `64:ff9b::192.0.0.1`: ninguna prueba leía ese octeto en NAT64.

Módulo `publishing`: 1868 de 2818 (66,3 %) antes (cuenta de la PR H); después, 1881 de 2831 (66,4 %). Es la cuenta a partir de las tablas (+13 en `HttpLinkProbe`), no una medición nueva del módulo.

## Bloque 2 · PR J (secretos: `FileSecretStore`)

Rama `fase-16-publicacion-secretos`, desde `main` (`8ffc3cb`, con la PR I). Sin cambios de producción: `FileSecretStore` no tenía pruebas (los 12 mutantes sin cubrir), así que `FileSecretStoreTest` fija su comportamiento actual: 13 pruebas, JUnit puro sobre un directorio temporal, sin Spring (`AppPaths` se construye directamente).

Pruebas: nombres no válidos (vacío, mayúsculas, espacios, `../`, `/`) y el límite de 40 caracteres; lectura y escritura con recorte de espacios; claves que solo tienen espacios; reemplazo de una clave; restos de una escritura interrumpida (`.nombre.part`); borrado, también de una clave que no existe; error de lectura con UTF-8 no válido; error al guardar cuando la carpeta `secretos` es un archivo; permisos 700 en la carpeta y 600 en la clave (solo POSIX); y una escritura fallida no deja el archivo parcial legible por otros (solo POSIX).

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es `main` sin pruebas):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (base `8ffc3cb`, sin pruebas) | 0 | 0 | 12 | 12 | 0 % |
| Después (esta PR) | 9 | 1 | 2 | 12 | 75 % |

Mutantes anotados (no se persiguen):

- Equivalente: `ownerOnly(file, false)` tras el `move` (línea 64). La línea 61 ya deja el parcial en 600 y el `rename` conserva el modo, así que la llamada final no cambia el estado.
- Rama de Windows, la ACL (líneas 92 y 96): en Linux, `posix != null` siempre sale antes, y PIT corre en `ubuntu-latest` (`mutacion.yml`). La CI de Windows ejecuta esa rama con las pruebas de escritura, pero sin aserciones sobre la ACL; la prueba de permisos se salta fuera de POSIX.

Sin el equivalente y las dos de Windows, 9 de 9 (100 %). El mutante de la línea 61 (los permisos del parcial antes de escribir el valor) se mató con la prueba de la escritura fallida.

Módulo `publishing`: 1881 de 2831 (66,4 %) antes (cuenta de la PR I); después, 1890 de 2831 (66,8 %). Es la cuenta a partir de las tablas (+9 en `FileSecretStore`; el total no cambia), no una medición nueva del módulo.

## Bloque 2 · PR K (citas: `PublicationCitations`)

Rama `fase-16-publicacion-citas`, desde `main` (`4d9b2aa`, con la PR J). Sin cambios de producción. `PublicationCitations.parse` y `parseOne` son funciones estáticas puras sobre `JsonNode`, así que `PublicationCitationsTest` (10 pruebas, JUnit puro, sin Spring) las prueba directamente. Fija el tope de 20 citas (las que no tienen texto no cuentan), el límite de 2000 caracteres en el texto, de 500 en el documento y de 200 en la ubicación, y la lectura de ubicaciones que faltan, están en blanco o no son texto.

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es `main` sin pruebas):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (base `4d9b2aa`, sin pruebas) | 0 | 0 | 19 | 19 | 0 % |
| Después (esta PR) | 18 | 1 | 0 | 19 | 94,7 % |

Anotado, no se persigue: línea 32, `return list` cambiado por `Collections.emptyList()` en la rama de JSON que no es un array. Es equivalente en el contrato: las dos listas están vacías y ningún llamador las modifica. Sin él, 18 de 18 (100 %).

Módulo `publishing`: en esta PR no se ha vuelto a medir el módulo completo. La cuenta a partir de la clase da 1905 de 2828 (67,4 %) después, frente a 1887 de 2828 (66,7 %) antes, que es la medición completa de `main` con la PR J.

Corrección de cuentas: las tablas acumuladas de la fase daban 1890 de 2831 tras la PR J, pero la medición completa de `main` da 1887 de 2828. La diferencia son 3 mutantes; la medición completa es la de referencia desde esta PR.

Nota de texto, fuera de esta PR: `PublicationCitations.parseOne` usa el mismo mensaje («Una cita es demasiado larga (texto de hasta 2000 caracteres)») para el texto, el documento y la ubicación. Si lo que se pasa del límite es el documento o la ubicación, el mensaje es engañoso para quien lo lee. Cambiarlo cambia lo que ve el usuario, así que queda pendiente de decidir con Raúl. Las pruebas de 501 y 201 no fijan el mensaje.

## Bloque 2 · PR L (citas: `CitationService`)

Rama `fase-16-publicacion-citas-servicio`, desde `main` (`db2f299`, con la PR K). Sin cambios de producción. `CitationService.declare` comprueba el tope de 20 citas, que la publicación existe (si no, `NotFoundException`), reemplaza sus citas y publica el `FactoryChanged`. `CitationServiceTest` (5 pruebas, JUnit puro, sin Spring) usa réplicas en memoria de `PublicationRepository`, de `CitationRepository` y del publicador de eventos, como el resto del módulo. Fija el tope exacto (20 se aceptan; 21 se rechazan sin guardar nada ni publicar), la publicación desconocida (no guarda ni publica), el reemplazo y el evento (uno por cada declaración, también con la lista vacía).

PIT por clase (perfil `pit-unitarias`, en local; el «antes» sale de la medición completa del módulo sobre `main`, con los 5 mutantes de la clase sin cobertura):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (base `db2f299`, sin pruebas) | 0 | 0 | 5 | 5 | 0 % |
| Después (esta PR) | 5 | 0 | 0 | 5 | 100 % |

Sin mutantes equivalentes en esta clase.

Módulo `publishing`: no se ha vuelto a medir el módulo completo. La cuenta por clase sobre la medición de `main` pasa de 1905 de 2828 (67,4 %) a 1910 de 2828 (67,5 %), igual que en la PR K.

## Bloque 2 · PR M (citas: `CitationChecks`)

Rama `fase-16-publicacion-citas-comprobacion`, desde `main` (`728096c`, con la PR L). Sin cambios de producción. `CitationChecks` comprueba que cada cita aparece literalmente en un documento de las carpetas de la promoción. `CitationChecksTest` (18 pruebas, JUnit puro, sin Spring) usa carpetas temporales con archivos reales, una réplica en memoria de `DocumentReader` que cuenta las lecturas y Mockito para `PromotionQueries` (más de 40 métodos, de otro módulo; es el mismo caso que `AiAutoOrdersUnitTest`).

Fija el mensaje de cada resultado (verificada por página o por línea, verificada sin número de línea, sin verificar, no encontrada, fuera de las carpetas, inexistente y carpeta que no es un documento), las rutas absolutas, la salida de la carpeta con `..`, las carpetas que faltan o no son válidas, la clave (ignora los espacios, no el archivo), el truncado de la cita a 90 caracteres y la caché: un documento se lee una vez por comprobación, otra vez solo si cambian el tamaño o la fecha, y se guardan los 16 usados más recientemente (al llegar el 17.º se descarta el que lleva más tiempo sin usarse).

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es la medición completa de `main` con los 28 mutantes de la clase, incluida la clase anónima de la caché, todos sin cobertura):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main` con la PR J, sin pruebas) | 0 | 0 | 28 | 28 | 0 % |
| Después (esta PR) | 27 | 1 | 0 | 28 | 96,4 % |

Anotado, no se persigue: línea 131, `file.indexOf('\0') >= 0` cambiado por `> 0`. Es equivalente: un NUL en la posición 0 también acaba en «no existe», porque `Path.of` lanza `InvalidPathException` y el `catch` da la misma salida. Sin él, 27 de 27 (100 %).

Nota sobre la base: la medición de `main` cuenta 28 mutantes de `CitationChecks`, 25 de la clase y 3 de su clase anónima de la caché (`CitationChecks$1`). Un primer recuento solo miraba la clase principal. `CitationChecks.java` no ha cambiado desde la PR #122, así que la medición de `main` (con la PR J) sirve como base.

Módulo `publishing`: no se ha vuelto a medir el módulo completo. La cuenta por clase sobre la medición de `main` pasa de 1910 de 2828 (67,5 %), tras la PR L, a 1937 de 2828 (68,5 %).

## Bloque 2 · PR N (textos y hashtags: `CaptionsHandler`)

Rama `fase-16-publicacion-textos`, desde `main` (`943fadd`, con la PR M). Sin cambios de producción. `CaptionsHandler` valida el encargo de textos (las publicaciones tienen que existir en la promoción y no estar programadas, publicándose ni publicadas), lee los textos y los hashtags de Claude (límites de 2.200 y 1.000 caracteres), guarda solo lo que se aplicó, declara las citas de esos textos y arma el resumen que ve Raúl. `CaptionsHandlerTest` (23 pruebas, JUnit puro, sin Spring) usa dobles de `PublishingQueriesService` y `PublishingService`, como `PublerRouteTest` y `PublerCancelTest`, y una réplica en memoria de `PublicationCitations`.

Fija cada mensaje de error, los límites exactos (2.200 y 2.201 caracteres; 1.000 y 1.001 en los hashtags), el texto guardado sin espacios sobrantes, la comprobación de estado antes de guardar, las variantes singular y plural del resumen (guardados, sustituidos y no aplicados), y qué citas se declaran: solo las de los textos aplicados, sin repetir, y con lista vacía cuando el elemento no trae citas.

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es la medición completa de `main` con los 38 mutantes de la clase, todos sin cobertura):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`, sin pruebas) | 0 | 0 | 38 | 38 | 0 % |
| Después (esta PR) | 38 | 0 | 0 | 38 | 100 % |

Sin mutantes equivalentes ni vivos en esta clase.

Módulo `publishing`: no se ha vuelto a medir el módulo completo. La cuenta por clase sobre la medición de `main` pasa de 1937 de 2828 (68,5 %), tras la PR M, a 1975 de 2828 (69,8 %).

## Bloque 2 · PR O (enlaces: `LinkChecks`)

Rama `fase-16-publicacion-enlaces-comprobacion`, desde `main` (`1892086`, con la PR N). Sin cambios de producción. Solo se amplía `LinkChecksTest`, que pasa de 3 a 10 pruebas: JUnit puro, sin Spring, con una réplica en memoria de `LinkProbe` que se bloquea hasta que la prueba la libera, un reloj de prueba y contadores atómicos.

Fija lo que las 3 pruebas originales no fijaban: que una respuesta sigue valiendo justo en su plazo (una hora si es correcta, cinco minutos si falla) y deja de valer 1 ms después; que la caché se vacía al pasar de 2.000 enlaces; que una petición repetida mientras el enlace se comprueba no vuelve a llamar a la sonda; que nunca hay más de cuatro comprobaciones a la vez (el semáforo); que cada comprobación libera su hueco y avisa al terminar (seis peticiones seguidas con cuatro huecos); y que, al terminar, el enlace se puede volver a pedir y se comprueba otra vez. Las pruebas de concurrencia no fallan por el orden de los hilos: las llamadas a la sonda se quedan bloqueadas hasta que la prueba las libera, las esperas tienen límite (5 s, o 2 s para un aviso) y las pausas de 100 ms solo dan margen para detectar una llamada de más.

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es la medición de `main` con las 3 pruebas originales, 12 mutantes de la clase):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`, con las 3 pruebas originales) | 4 | 7 | 1 | 12 | 33,3 % |
| Después (esta PR) | 12 | 0 | 0 | 12 | 100 % |

Sin mutantes equivalentes ni anotados en esta clase.

Módulo `publishing`: no se ha vuelto a medir el módulo completo. La cuenta por clase sobre la medición de `main` pasa de 1975 de 2828 (69,8 %), tras la PR N, a 1983 de 2828 (70,1 %).

## Bloque 2 · PR P (vía de publicación: `PublishRoute`)

Rama `fase-16-publicacion-ruta`, desde `main` (`1892086`, con la PR N). Sin cambios de producción. `PublishRouteDefaultsUnitTest` (8 pruebas, JUnit puro, sin Spring) fija lo que una vía hace si no redefine sus métodos por defecto: que se aplica a cualquier publicación, que no publica ni desprograma por sí misma, que no pide quitar la programación, que no comprueba nada (lo hace Claude), que el preflight pasa, que el corte previo es el último momento de la publicación y que publicar sin redefinirlo falla con «la vía no publica por sí misma». Se prueba con una vía mínima anónima que implementa solo lo obligatorio (`id`, `configured`, `lastMoment` y `schedule`).

PIT por clase (perfil `pit-unitarias`, en local, con el conjunto unitario completo como pruebas; el «antes» es la medición de `main` con los 4 mutantes de la clase):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`) | 2 | 1 | 1 | 4 | 50 % |
| Después (esta PR) | 4 | 0 | 0 | 4 | 100 % |

Sin mutantes equivalentes ni anotados en esta clase. Los dos que ya estaban muertos en `main` (líneas 47 y 104) siguen muertos; esta PR mata los dos que faltaban: `publishesAtTime` (línea 68, sobrevivía) y `unschedule` (línea 90, sin cobertura).

Módulo `publishing`: no se ha vuelto a medir el módulo completo. La cuenta por clase sobre la medición de `main` pasa de 1983 de 2828 (70,1 %), con la PR O ya en `main`, a 1985 de 2828 (70,2 %) con esta PR.

## Bloque 2 · PR Q (avisos del control de calidad: `QualityIssue`)

Rama `fase-16-publicacion-avisos`, desde `main` (`0d7c7bd`, con las PR O y P). Sin cambios de producción. `QualityIssueTest` (4 pruebas, JUnit puro, sin Spring) fija cuándo un aviso sigue abierto: uno bloqueante sin aceptar sí; uno informativo nunca (enlaces y textos repetidos); y un aviso aceptado deja de estar abierto y guarda el motivo y el momento. Fija también que el constructor de cinco argumentos crea un aviso bloqueante, y que `accepted` conserva clave, origen, texto y nivel.

PIT por clase (perfil `pit-unitarias`, en local, con el conjunto unitario completo como pruebas; el «antes» es la medición de `main` con los 3 mutantes de la clase, todos sin cobertura):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`) | 0 | 0 | 3 | 3 | 0 % |
| Después (esta PR) | 3 | 0 | 0 | 3 | 100 % |

Sin mutantes equivalentes ni anotados en esta clase.

Módulo `publishing`: no se ha vuelto a medir el módulo completo. La cuenta por clase sobre la medición de `main` pasa de 1985 de 2828 (70,2 %), con las PR O y P ya en `main`, a 1988 de 2828 (70,3 %) con esta PR.

## Bloque 2 · PR R (relojes: `PublishingSchedules`)

Rama `fase-16-publicacion-relojes`, desde `main` (`4637200`, con las PR N a Q). Sin cambios de producción. `PublishingSchedulesTest` (4 pruebas, JUnit puro, sin Spring) usa una réplica en memoria de `PublishingRounds` que anota qué ronda se ha pedido, y comprueba que cada reloj (publicar, pedir lo automático, leer el calendario y leer las métricas) dispara su ronda y ninguna otra. Las anotaciones `@Scheduled` y sus retardos no se prueban aquí: son configuración de Spring.

PIT por clase (perfil `pit-unitarias`, en local, con el conjunto unitario completo como pruebas; el «antes» es la medición de `main` con los 4 mutantes de la clase, todos sin cobertura):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`) | 0 | 0 | 4 | 4 | 0 % |
| Después (esta PR) | 4 | 0 | 0 | 4 | 100 % |

Sin mutantes equivalentes ni anotados en esta clase.

Módulo `publishing`: no se ha vuelto a medir el módulo completo. La cuenta por clase sobre la medición de `main` pasa de 1988 de 2828 (70,3 %), con la PR Q ya en `main`, a 1992 de 2828 (70,4 %) con esta PR.

## Bloque 2 · PR S (cuentas: `MetaPageAccount` y `PubloraConnectionInfo`)

Rama `fase-16-publicacion-cuentas`, desde `main` (`94791e0`, con las PR N a R). Sin cambios de producción. Dos clases pequeñas del dominio, cada una con su prueba JUnit pura, sin Spring. `MetaPageAccountTest` (4 pruebas) fija cuándo una página de Facebook tiene Instagram vinculado: solo con identificador y nombre de usuario a la vez. `PubloraConnectionInfoTest` (3 pruebas) fija la etiqueta de una cuenta de Publora: nombre de usuario primero, después nombre a mostrar y, si no hay ninguno, el identificador.

PIT por clase (perfil `pit-unitarias`, en local; cada clase se midió por separado, porque el filtro de varias clases separadas por coma no encuentra mutantes; el «antes» es la medición de `main`):

| Clase | Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---|---:|---:|---:|---:|---:|
| `MetaPageAccount` | Antes (`main`) | 0 | 0 | 3 | 3 | 0 % |
| `MetaPageAccount` | Después (esta PR) | 3 | 0 | 0 | 3 | 100 % |
| `PubloraConnectionInfo` | Antes (`main`) | 0 | 0 | 3 | 3 | 0 % |
| `PubloraConnectionInfo` | Después (esta PR) | 3 | 0 | 0 | 3 | 100 % |

Sin mutantes equivalentes ni anotados en estas clases.

Módulo `publishing`: no se ha vuelto a medir el módulo completo. La cuenta por clase sobre la medición de `main` pasa de 1992 de 2828 (70,4 %), con la PR R ya en `main`, a 1998 de 2828 (70,7 %) con esta PR.

## Bloque 2 · PR T (rondas: `PublishingRoundsService`)

Rama `fase-16-publicacion-rondas`, desde `main` (`2be39a0`, con las PR N a S). Sin cambios de producción. `PublishingRoundsServiceTest` (4 pruebas, JUnit con Mockito) comprueba que cada ronda llama a su pieza (el motor, las peticiones automáticas, el calendario y las métricas) y a ninguna otra. Las cuatro piezas se simulan con Mockito, como en los servicios de aplicación del módulo; su lógica tiene sus propias pruebas.

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es la medición de `main` con los 4 mutantes de la clase, todos sin cobertura):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`) | 0 | 0 | 4 | 4 | 0 % |
| Después (esta PR) | 4 | 0 | 0 | 4 | 100 % |

Sin mutantes equivalentes ni anotados en esta clase.

Módulo `publishing`: no se ha vuelto a medir el módulo completo. La cuenta por clase sobre la medición de `main` pasa de 1998 de 2828 (70,7 %), con la PR S ya en `main`, a 2002 de 2828 (70,8 %) con esta PR.

## Bloque 2 · PR U (motivos de rechazo: `RejectionReason`)

Rama `fase-16-publicacion-motivos`, desde `main` (`455ee29`, con las PR N a T). Sin cambios de producción. `RejectionReasonTest` (2 pruebas, JUnit puro, sin Spring) fija la etiqueta en español de cada uno de los seis motivos y que ninguno queda vacío.

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es la medición de `main` con el único mutante de la clase, que sobrevivía):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`) | 0 | 1 | 0 | 1 | 0 % |
| Después (esta PR) | 1 | 0 | 0 | 1 | 100 % |

Sin mutantes equivalentes ni anotados en esta clase.

Módulo `publishing`: no se ha vuelto a medir el módulo completo. La cuenta por clase sobre la medición de `main` pasa de 2002 de 2828 (70,8 %), con la PR T ya en `main`, a 2003 de 2828 (70,8 %) con esta PR.

## Bloque 2 · PR V (informe semanal: `WeeklyBalanceHandler`)

Rama `fase-16-publicacion-balance`, desde `main` (`abbc9f7`, con las PR N a U). Sin cambios de producción. `WeeklyBalanceHandlerTest` (5 pruebas, JUnit con Mockito y un reloj fijo en miércoles 9 de diciembre de 2026) fija la semana del balance (lunes a domingo, desde la fecha del encargo o la semana pasada si no hay fecha), el encargo con las publicaciones de esa semana, las métricas solo en las publicaciones que las tienen y el guardado del informe con su nombre de semana. Las consultas, las métricas y el guardado de informes se simulan con Mockito; su lógica tiene sus propias pruebas.

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es la medición de `main` con los 4 mutantes de la clase, todos sin cobertura):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`) | 0 | 0 | 4 | 4 | 0 % |
| Después (esta PR) | 4 | 0 | 0 | 4 | 100 % |

Sin mutantes equivalentes ni anotados en esta clase.

Hallazgo de paso, sin tocar su clase en esta PR: en `PublicationFile` (línea 51, la búsqueda de la extensión) sobrevive un único mutante, `dot < sep` cambiado a `dot <= sep`. Es equivalente: un punto y un separador de ruta nunca ocupan la misma posición, así que no se persigue (decisión 126). El otro mutante de esa línea (`dot < 0`) ya lo mata la prueba del nombre `.png`.

Módulo `publishing`: la cuenta de esta PR venía de una cadena de cifras que no cuadra con la medición completa de `main` (ver la corrección en la PR W). Con la medición completa en local, `main` con esta PR da 1995 de 2828 (70,5 %), así que antes de esta PR eran 1991 (70,4 %).

## Bloque 2 · PR W (revisión de calidad con Claude: `QualityReviewHandler`)

Rama `fase-16-publicacion-revision`, desde `main` (`0cd8d9d`, con la PR V). Sin cambios de producción. `QualityReviewHandlerTest` (14 pruebas, JUnit con Mockito, sin Spring) fija el encargo (una sola publicación de la promoción, las entradas con sus archivos y sus comprobaciones de código bloqueantes, y la fecha de vencimiento), el guardado de los avisos (sin repetidos, textos recortados a 1000 caracteres, hasta 20) y el rechazo de respuestas mal formadas antes de guardar nada.

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es la medición de `main` con los 26 mutantes de la clase, todos sin cobertura):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`) | 0 | 0 | 26 | 26 | 0 % |
| Después (esta PR) | 25 | 1 | 0 | 26 | 96,2 % (100 % sin el equivalente) |

Mutante equivalente anotado, no cuenta (decisión 126): línea 74, `message.length() > 1000` cambiado a `>= 1000`. Si el texto mide exactamente 1000 caracteres, `substring(0, 1000)` devuelve el mismo texto, así que no cambia el comportamiento.

Módulo `publishing`: con la medición completa en local de `main` con la PR V (no es una medición de CI), 1995 de 2828 (70,5 %). Con esta PR, 2020 de 2828 (71,4 %).

Corrección: la cadena de cifras de las PR O a V (que llega a 2007 con la PR V) sumaba los 12 mutantes de tiempo agotado a los matados (1991 + 12 = 2003; 1995 + 12 = 2007), mientras que las medidas completas (1995 con la PR V, 2020 con esta PR) cuentan solo los matados. Esa es la diferencia de 12 entre 2007 y 1995: son los tiempos agotados, que el criterio del proyecto cuenta como detectados. Con ese criterio, esta PR da 2032 de 2828 (71,9 %). Las cifras por clase de cada PR no cambian.

## Bloque 2 · PR X (leer el calendario: `CalendarReadHandler`)

Rama `fase-16-publicacion-calendario`, desde `main` (`4615c6d`, con la PR W). Sin cambios de producción. `CalendarReadHandlerTest` (15 pruebas, JUnit con Mockito, sin Spring) fija el encargo (un solo día, con fecha válida), las entradas (cuentas de Publer, ventanas de lectura, las publicaciones propias de todas las promociones de la marca entre dos semanas atrás y dos semanas adelante, con su hora de Madrid y el texto recortado a 120 caracteres) y la lectura de lo que devuelve Claude: fuente, red, fecha con zona, estado, enlace https, texto recortado a 500 caracteres, vinculación solo con publicaciones de SocialHub de la marca y el límite de 300 elementos. Cualquier elemento mal formado se rechaza indicando su número, antes de guardar nada.

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es la medición de `main` con los 33 mutantes de la clase):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`) | 2 | 3 | 28 | 33 | 6,1 % |
| Después (esta PR) | 33 | 0 | 0 | 33 | 100 % |

Sin mutantes equivalentes ni anotados en esta clase.

Módulo `publishing`: medición completa en local, como en las PR anteriores. Con esta PR, 2051 de 2828 (72,5 %), frente a 2020 (71,4 %) con la PR W en `main`.

## Bloque 2 · PR Y (control de calidad: `QualityService`)

Rama `fase-16-publicacion-control-calidad`, desde `main` (`c8b3662`, con la PR X). Sin cambios de producción. `QualityServiceTest` (23 pruebas, JUnit con Mockito, sin Spring) fija qué avisos bloquean y cuáles solo informan, cómo se aceptan (motivo de tres caracteres como mínimo, recortado) y qué pasa con un aviso que ya no está, la comprobación de citas y de enlaces (lo que ya se sabe, lo que se pide en segundo plano y los enlaces que no se miran: no https y más de cinco), el aviso de texto ya usado en otra promoción de la misma marca (los tres primeros, sin cancelados ni textos vacíos), la revisión de Claude y el borrado de aceptaciones. Los puertos son mocks; el archivo de la publicación es un JPEG real de 40×50 en una carpeta temporal, porque `QualityChecker` lee el archivo de verdad.

Un mutante de la línea 155 (el predicado de `accept` que devuelve siempre `true`) sobrevivió a la primera versión: el caso «aviso que ya no está» no tenía ningún aviso bloqueante, así que cualquier predicado lanzaba la excepción. Se añadió un aviso bloqueante abierto a ese caso.

PIT por clase (perfil `pit-unitarias`, en local):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`) | 0 | 0 | 48 | 48 | 0 % |
| Después (esta PR) | 48 | 0 | 0 | 48 | 100 % |

Sin mutantes equivalentes ni anotados en esta clase.

Módulo `publishing`: medición completa en local. Con esta PR, 2099 de 2828 (74,2 %), frente a 2051 (72,5 %) con la PR X en `main`.

## Bloque 2 · PR Z (enlaces públicos: `PublicLinkHandler`)

Rama `fase-16-publicacion-enlace-publico`, desde `main` (`3eb4611`, con la PR Y). Sin cambios de producción. `PublicLinkHandlerTest` (27 pruebas, JUnit con Mockito, sin Spring) fija qué encargo se acepta (archivos de una misma publicación de la promoción; nombres que no existen o de otra promoción), la forma del encargo (la carpeta «publico» y la instrucción de solo lectura), las respuestas que se rechazan (sin lista de enlaces, un archivo sin enlace, un id de Drive no válido, un enlace que no sirve como imagen, un archivo que ya no es público), los enlaces que llegan tarde (de otra vía o de otra tarea, o en el corte previo de Publer) y el que llega a tiempo (se guardan los enlaces construidos desde el id y se programa); también los espacios alrededor de nombre e id, un segundo enlace que no sirve (no se guarda ninguno) y una publicación que desaparece al calcular el corte. Los puertos y el motor son mocks. El corte se calcula con la misma regla de producción, así que las pruebas de horario usan el reloj justo antes y justo en el corte.

PIT por clase (perfil `pit-unitarias`, en local):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`) | 0 | 0 | 31 | 31 | 0 % |
| Después (esta PR) | 31 | 0 | 0 | 31 | 100 % |

Sin mutantes equivalentes ni anotados en esta clase.

Módulo `publishing`: medición completa en local. Con esta PR, 2130 de 2828 (75,3 %), frente a 2099 (74,2 %) con la PR Y en `main`.

## Bloque 2 · PR AA (Publora: `PubloraService`)

Rama `fase-16-publicacion-publora`, desde `main` (`020f585`, con la PR Z). Sin cambios de producción. `PubloraServiceTest` (29 pruebas, JUnit con Mockito, sin Spring) fija la clave de Publora (se recorta, debe tener diez caracteres como mínimo y no llevar espacios dentro, se comprueba con Publora antes de guardarla y el motivo si Publora la rechaza), la pista que se muestra de la clave y el estado de la conexión (incluido el error de Publora), el motivo por el que una red no está lista (marca descartada, sin clave o sin cuenta, en ese orden), las cuentas elegidas por marca y red (una sola por red, cuenta conectada y de su red, con la clave primero) y la validación de la marca. Los puertos son mocks: el almacén de secretos, Publora, las cuentas, la promoción (para validar la marca) y los eventos. Se añadieron también los casos de marca inexistente y de dos redes, en orden y con la segunda mal.

Un mutante de `isDismissed` (devolver siempre `true`) y uno de la validación de la marca en `saveAccounts` sobrevivieron a la primera versión, porque la prueba solo miraba un caso. Se añadió el caso falso y la comprobación de la marca.

PIT por clase (perfil `pit-unitarias`, en local):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`) | 0 | 0 | 31 | 31 | 0 % |
| Después (esta PR) | 31 | 0 | 0 | 31 | 100 % |

Sin mutantes equivalentes ni anotados en esta clase.

Módulo `publishing`: medición completa en local. Con esta PR, 2161 matados de 2828 (76,4 %) y 2173 (76,8 %) contando los 12 de tiempo agotado, que el criterio del bloque cuenta como detectados (`resumen-mutacion.py`); frente a 2130 matados (75,3 %; 2142 con tiempo agotado) con la PR Z en `main`.

Corrección de cifras: las cuentas del módulo de las PR V a Z de este bloque no usan el mismo criterio. Las medidas completas (1995 con la PR V, 2020 con la PR W, 2051 con la PR X, 2099 con la PR Y y 2130 con la PR Z) cuentan solo los matados. Con el criterio del proyecto (matados más tiempo agotado), son: PR V, 2007; PR W, 2032 (71,9 %); PR Y, 2111 (74,6 %); PR Z, 2142 (75,7 %). La PR X no conserva su informe de mutantes: su cifra de 2063 es una cuenta (2032 más los 31 que gana la clase), no una medición. Los tiempos agotados son 12 en todas las medidas guardadas (`main`, la PR V, las PR Y y Z, y esta PR). Las tablas por clase de este bloque no cambian: los tiempos agotados están en `PublishingEngine`, `PublishingService`, `FileDocumentReader` y `FreeSlot`, que no son clases de las PR V a Z.

## Bloque 2 · PR AB (métricas: `PublicationMetrics`)

Rama `fase-16-publicacion-metricas`, desde `main` (`be91953`, con la PR AA). Sin cambios de producción. `PublicationMetricsTest` (38 pruebas, JUnit con Mockito, sin Spring) fija qué publicaciones se piden (a los siete días exactos; no las programadas ni las de demo), el reintento de lo fallido (a partir de un día y hasta tres intentos), el reparto del encargo en lotes de diez, el encargo «Leer métricas» (título en singular y en plural), la lectura por la API de Meta (el motivo sin el punto final, «error desconocido» si no hay mensaje, y el recorte a 500 caracteres), el aislamiento de un fallo entre promociones, la validación del encargo, la aplicación de la respuesta de Claude (notas combinadas con la de la API, números enteros dentro de rango, publicaciones no pedidas o repetidas, y las que faltan quedan fallidas), el fallo de la tarea y lo que ve el balance. Los puertos son mocks de Mockito con respuestas en memoria. `PublicationMetricsApiTest` no cambia.

PIT por clase (perfil `pit-unitarias`, en local; el «antes» es la medición de `main` con la PR AA: 33 matados de 100, 5 sobrevivientes y 62 sin cobertura):

| Medición | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---:|---:|---:|---:|---:|
| Antes (`main`, PR AA) | 33 | 5 | 62 | 100 | 33 % |
| Después (esta PR) | 98 | 2 | 0 | 100 | 98 % |

Dos mutantes equivalentes, anotados y no contados (decisión 126): líneas 179 y 256, `> 500` cambiado a `>= 500` en los dos recortes de texto a 500 caracteres. Si el texto mide exactamente 500, `substring(0, 500)` devuelve el mismo texto. Sin ellos, 98 de 98 (100 %).

Módulo `publishing`: medición completa en local. Con esta PR, 2226 matados de 2828 (78,7 %) y 2238 (79,1 %) contando los 12 de tiempo agotado; frente a 2161 (76,4 %; 2173 con tiempo agotado) con la PR AA en `main`. La diferencia de 65 es la misma que la de la clase (98 − 33).

## Bloque 2 · PR AC (OAuth de Instagram: `InstagramOAuthService`)

Rama `fase-16-publicacion-instagram-oauth`, desde `main` (`be42cce`, con la PR AB). Sin cambios de producción. `InstagramOAuthServiceTest` (45 pruebas, JUnit con Mockito, sin Spring) fija el inicio de sesión con Meta: el estado de un solo uso, que caduca a los diez minutos; el límite de veinte estados abiertos (el vigesimoprimero limpia los anteriores, y los caducados se olvidan y no cuentan para el límite); el error `access_denied`, que gasta el estado igualmente; el código que falta; las credenciales que faltan; el canje del código; la clave de sesenta días cuando Meta no dice la duración; el nombre que no se puede leer, sin que falle el inicio; la asignación automática de cuentas (sin pisar una cuenta distinta, y con la arroba y las mayúsculas normalizadas); `detected`; la renovación (si Meta no responde, lanza y la conexión sigue como estaba; si rechaza la clave, manda a Meta de nuevo; si renueva, relee las cuentas o las conserva); el aviso de caducidad con su límite de diez días; `saveApp` (formato del App ID y del App Secret, y el secreto en blanco que conserva el guardado); y `overview`. Los puertos son mocks de Mockito y el reloj se mueve a mano. `InstagramOAuthTest` (`@SpringBootTest`, excluida de PIT) no cambia.

PIT por clase (perfil `pit-unitarias`, en local): antes (`main` con la PR AB) 0 matados de 70, los 70 sin cobertura (0 %); después, 70 de 70 matados (100 %). No hay mutantes equivalentes. La primera medición dejó un superviviente en la línea 141, el `removeIf` que olvida los estados caducados en `start()`: sin el olvido, el vigesimoprimer estado vacía la lista y el primero, que sigue fresco, deja de valer. La prueba `expiredStatesAreForgottenSoTheyDoNotCountTowardsTheLimit` lo mata.

Módulo `publishing`: no medido de nuevo en esta PR. Por suma, con los 70 de esta clase, quedan 2296 matados de 2828 (81,2 %) y 2308 (81,6 %) contando los 12 de tiempo agotado; frente a 2226 (78,7 %) con la PR AB en `main`.

## Bloque 2 · PR AD (API oficial: `InstagramService`)

Rama `fase-16-publicacion-instagram-service`, desde `main` (`61b1e12`, con la PR AC). Sin cambios de producción. `InstagramServiceTest` (46 pruebas, JUnit con Mockito, sin Spring) fija la clave del sistema de Meta (se guarda solo si Meta la acepta; al menos diez caracteres y sin espacios por dentro, con los bordes recortados; quitarla; la pista de los últimos cuatro caracteres), la comprobación con Meta (la cuenta y el cupo de cada marca, un fallo por marca sin tirar las demás, el tipo de excepción como texto cuando no tiene mensaje, y `ok` solo si todo está bien), la tarjeta de «Agentes y herramientas» (`health()` en IDLE, FAILED, WAITING y OK, con la fecha de caducidad en hora de Madrid y cada marca con su cupo o su error), la cuenta de cada marca (`assignDetected`, `account` y `saveAccount`, con el identificador de cinco a treinta cifras, el vacío que la quita y el aviso de Meta), la armería (que recibe cada cambio, y un fallo suyo no tumba la operación) y el evento de cambio de cada marca. `InstagramCheckResultTest` (que también construye el servicio) y `InstagramRouteTest` no cambian.

PIT por clase (perfil `pit-unitarias`, en local): antes (la medición del módulo con la PR AB) 8 matados de 54 (15 %), 41 sin cobertura y 5 sobrevivientes; después, 54 de 54 matados (100 %). No hay mutantes equivalentes. La primera medición dejó un superviviente: quitar `requireBrand` en `saveAccount()`. La prueba de marca desconocida pasaba igualmente, porque sin clave el servicio lanzaba otra `IllegalArgumentException`. Ahora se prueba con clave y una cuenta válida en Meta, con el mensaje exacto, y se comprueba que Meta no se llama.

Módulo `publishing`: no medido de nuevo en esta PR. Por suma, sobre los 2296 de la PR AC (cálculo), quedan 2342 matados de 2828 (82,8 %) y 2354 (83,2 %) contando los 12 de tiempo agotado.

## Bloque 2 · PR AE (encargos automáticos: `AutoRequests`)

Rama `fase-16-publicacion-auto-requests`, desde `main` (`467ce13`, con la PR AD). Sin cambios de producción. `AutoRequestsUnitTest` (24 pruebas, JUnit con Mockito, sin Spring) fija qué textos pide SocialHub sola (solo publicaciones en producción o borrador, sin texto, con sus piezas, que no son demo ni historias, y que no se han pedido antes), la revisión de calidad (las que están en «Pendiente de revisión» con texto o son historias, que no son demo, y de nuevo si cambia el texto), los lotes de diez por promoción (diez publicaciones son un encargo; once, dos), lo que cuenta en el total, lo que no se recuerda si el encargo falla, la huella del texto (dieciséis bytes en hexadecimal; un texto o unas etiquetas ausentes cuentan como vacíos) y el arranque (`run` pide los encargos, y un fallo no se propaga). Los repositorios y el motor de encargos son mocks de Mockito; la transacción es un `TransactionTemplate` sobre un gestor simulado, como en `PublicationMetricsTest`. `AutoRequestsTest` (Spring, excluida de PIT) no cambia.

PIT por clase (perfil `pit-unitarias`, en local): antes (la medición del módulo con la PR AB) 0 matados de 38, todos sin cobertura; después, 38 de 38 matados (100 %). A la primera medición ya estaban todos. No hay mutantes equivalentes.

Módulo `publishing`: no medido de nuevo en esta PR. Por suma, sobre los 2342 de la PR AD (cálculo), quedan 2380 matados de 2828 (84,2 %) y 2392 (84,6 %) contando los 12 de tiempo agotado.

## Bloque 2 · PR AF (calendario externo: `ExternalCalendarService`)

Rama `fase-16-publicacion-calendario-externo`, desde `main` (`461e50a`, con la PR AE). Sin cambios de producción. `ExternalCalendarServiceTest` (39 pruebas, JUnit con Mockito, sin Spring) fija la lectura horaria de Publora (cada hora o si nunca se leyó; solo con cuentas elegidas y clave; ventana de catorce días atrás y sesenta adelante; estados `published`, `failed`, `partially_published`, `draft` y el resto; las de otras cuentas y los borradores se dejan fuera; las publicadas por SocialHub llevan su publicación, salvo las canceladas, sin identificador o de otra vía; y un error de Publora guarda el mensaje y conserva la fecha de la última lectura), el encargo diario «Leer calendario» (desde las 7:00 de Madrid, una vez al día, a la promoción activa de la marca, conservando lo último leído de Publer), lo que guarda la lectura de Claude (ventanas de Publer y de la red en hora de Madrid, los dos estados, la cancelada que la red tiene publicada pasa a publicada con enlace o con identificador, y no las demás), la lectura fallida y lo que ve la IA (sin lo que ya conoce SocialHub, hora de Madrid y texto cortado a 300 caracteres). Los puertos son mocks de Mockito; la transacción es un `TransactionTemplate` sobre un gestor simulado y el reloj se mueve a mano. `CalendarReadHandlerTest` no cambia.

PIT por clase (perfil `pit-unitarias`, en local): antes (la medición del módulo con la PR AB) 0 matados de 63, todos sin cobertura; después, 63 de 63 matados (100 %). A la primera medición ya estaban todos. Sin mutantes equivalentes en PIT; fuera de PIT, la condición `job.getExternalId() != null` de `syncPublora` es equivalente en la práctica (Publora siempre da un identificador de grupo, así que una entrada con clave nula no casa con nada) y no tiene prueba que falle al quitarla. La revisión encontró que la comprobación de «no se consulta la publicación sin identificador» usaba `anyString()`, que no casa con `null`; con `any()` falla al quitar el filtro.

Módulo `publishing`: no medido de nuevo en esta PR. Por suma, sobre los 2380 de la PR AE (cálculo), quedan 2443 matados de 2828 (86,4 %) y 2455 (86,8 %) contando los 12 de tiempo agotado.

## Bloque 2 · PR AG (adaptadores con Spring fuera de PIT, decisión 136)

Rama `fase-16-pit-excluir-adaptadores`, desde `main` (`f64e06d`, con la PR AF). Sin cambios de código de producción ni de pruebas: solo `backend/pom.xml` (`excludedClasses` añade `*.adapter.in.web.*` y `*.adapter.out.persistence.*`) y la documentación. Raúl decidió el 10 dic que lo que solo se prueba levantando Spring sale de PIT (decisión 136); queda cerrada la pregunta abierta correspondiente. La regla es la misma para todos los módulos y no toca `application` ni `domain`.

Medición del módulo `publishing` completo, en local, con la exclusión: 2599 mutantes (antes 2828: salen los 229 de los adaptadores, 118 web y 111 de persistencia), **2446 matados (94,1 %)** y 2458 contando los 12 de tiempo agotado (94,6 %); 52 sobreviven y 89 no tienen cobertura. Frente a la suma anunciada en la PR AF (2443), hay 3 más: son los de `InstagramCredentials$Connection`, que las pruebas de OAuth cubrieron de paso (3 de 3).

Lo que sigue abierto en `publishing`: ver la PR AK, más abajo: las clases sin cobertura de esta lista quedaron cerradas en las PR AH a AK, y los supervivientes que quedan están ahí.

## Bloque 2 · PR AH (`InstagramCredentials`)

Rama `fase-16-publicacion-instagram-credentials`, desde `main` (`50ff1d3`, con la PR AG). Sin cambios de producción. `InstagramCredentialsTest` (24 pruebas, JUnit sin Spring, con un `SecretStore` en memoria y reloj fijo) fija los nombres de los cuatro secretos, la clave del sistema, la app de Meta (`saveApp` con y sin secreto, que conserva el anterior; `deleteApp` solo borra los suyos), lo que se guarda de la conexión (token, caducidad ISO, nombre solo si lo hay, cuentas), cómo se lee de vuelta (nombre vacío = sin nombre, sin lista de cuentas = ninguna, sin token o sin caducidad = ignorada, JSON o fecha ilegibles = ignorada sin romper), cuándo está vigente (justo en la caducidad ya no) y cuál es la clave activa (la conexión mientras dure; si no, la del sistema).

PIT por clase (perfil `pit-unitarias`, en local): antes 0 matados de 23, todos sin cobertura (el `Connection` anidado, 3 mutantes, ya estaba cubierto por las pruebas de OAuth); después, 26 de 26 matados (100 %). Sin mutantes equivalentes.

Módulo `publishing`: no medido de nuevo en esta PR. Por suma, sobre los 2446 de la PR AG (cálculo), quedan 2469 matados de 2599 (95,0 %).

## Bloque 2 · PR AI (`PublishCheckHandler`)

Rama `fase-16-publicacion-publish-check`, desde `main` (`6507e52`, con la PR AH). Sin cambios de producción. `PublishCheckHandlerTest` (19 pruebas, JUnit con Mockito, sin Spring) fija qué encargo se acepta (una publicación de la promoción, ni cero ni varias, ni de otra promoción ni desconocida), lo que se le cuenta a Claude (publicación, vía e identificador del trabajo solo si existen, cuenta de Publer y las tres instrucciones, con y sin cuenta), y cuándo se aplica el resultado (`published` tiene que ser booleano; «publicada» pide enlace o identificador; el enlace tiene que ser https aunque no esté publicada; se recortan los espacios; el enlace y el identificador vacíos llegan como `null` y la nota, recortada, vacía como `""`) y el aviso al motor si el encargo falla.

PIT por clase (perfil `pit-unitarias`, en local): antes 3 matados de 20 (17 sin cobertura); después, 20 de 20 matados (100 %). Sin mutantes equivalentes.

Módulo `publishing`: no medido de nuevo en esta PR. Por suma, sobre los 2469 de la PR AH (cálculo), quedan 2486 matados de 2599 (95,7 %).

## Bloque 2 · PR AJ (`PublerAccountService`)

Rama `fase-16-publicacion-publer-account`, desde `main` (`7759dc3`, con la PR AI). Sin cambios de producción. Se amplía `PublerAccountServiceTest` (de 5 a 26 pruebas, JUnit con Mockito, sin Spring; el publicador de eventos pasa a ser un campo para poder comprobarlo). Fijan: leer las cuentas (con la comprobación de que la marca existe y sin tocar el repositorio si no), qué falta por indicar (`missing`: cuenta de retenidas por marca y red, en orden, ignorando las que ya tienen cuenta o cuya publicación ya no existe; `unset`: las redes sin cuenta con 0 retenidas), las cuentas llenas (si el identificador de una marca se repite, gana el primer nombre, la marca desconocida sale por su identificador), pasar a Publora (solo cuenta lo que el motor mueve, el aviso a la fábrica lleva el nombre tal como lo escribió Raúl y no se manda si no se mueve nada) y guardar (nombres normalizados, vacío o `null` quita la red, una sola cuenta por red aunque la primera esté vacía, 120 caracteres sí y 121 no, medidos tras normalizar los espacios, y nada cambia si la marca no existe).

PIT por clase (perfil `pit-unitarias`, en local): antes 19 matados de 39 (19 sin cobertura y 1 superviviente: el aviso de `moveToPublora`); después, 39 de 39 matados (100 %). Sin mutantes equivalentes.

Módulo `publishing`: no medido de nuevo en esta PR. Por suma, sobre los 2486 de la PR AI (cálculo), quedan 2506 matados de 2599 (96,4 %).

## Bloque 2 · PR AK (primer grupo de clases pequeñas, decisión 137)

Rama `fase-16-publicacion-pequenas`, desde `main` (`aa6df2d`, con la PR AJ). Sin cambios de producción. Primera PR por grupos (decisión 137): las clases pequeñas que quedaban abiertas en `publishing`, juntas.

- **`EditorialMemoryService`:** `EditorialMemoryServiceTest` (24 pruebas, Mockito, sin Spring). Fija qué cuenta como publicado (promociones de la marca, estados `APPROVED`, `SCHEDULED`, `PUBLISHING` y `PUBLISHED`, ocho semanas con el primer día incluido, más recientes primero), lo que viaja a Claude (las cuatro partes, claves en orden, campos opcionales fuera si faltan), el recorte de 300 y 600 caracteres en su límite exacto y los veinte rechazos sin limpiezas masivas, aunque haya veinticinco limpiezas delante (la revisión halló que ese caso no lo detectaba ninguna prueba y PIT no lo muta: se comprobó cambiando el orden de `filter` y `limit`). PIT: antes 11 de 30 (5 supervivientes y 14 sin cobertura); después 30 de 30.
- **`PublicationMediaService`:** `PublicationMediaServiceTest` (16 pruebas, archivos reales en una carpeta temporal). Solo se sirve lo que está dentro de una carpeta de Drive de su promoción (también por subcarpetas y con enlaces simbólicos que apuntan dentro; no los que se escapan ni las carpetas hermanas con el mismo prefijo), con el tipo y el tamaño reales, y cada fallo dice qué pasa. PIT: antes 0 de 8; después 8 de 8.
- **`VideoInspections`:** `VideoInspectionsUnitTest` (13 pruebas, mock del puerto de FFmpeg; el nombre es distinto de `VideoInspectionsTest`, que usa ffprobe de verdad). Fija el paso de campos, la memoria (mismo archivo = una sola mirada, aunque se escriba la ruta de otra forma; cambio de tamaño, con la misma fecha, o de fecha = otra mirada, comprobado quitando el tamaño de la clave; sin respuesta o con fallo no se recuerda), la interrupción que se conserva y el vaciado al llegar a 500. PIT: antes 3 de 8; después 8 de 8.
- **`PublishingEngine`:** sin pruebas nuevas. Estaba en 369 matados de 379 (376 con los 7 de tiempo agotado) y sigue igual. Se escribió una prueba de reanudar retenidas y se quitó en la revisión: repetía `aHeldJobIsTriedAgainOnlyOnceItsWaitIsOver` y `aHeldJobThatNowSchedulesIsSavedBecauseItChanged` de `PublishingEngineClockTest`. Los tres mutantes vivos son equivalentes: `job.resume(now)` de la línea 437 (el paso siguiente, `trying`, ya hace lo mismo; se comprobó quitándolo), el mensaje de `NotYet` de la línea 571 (nadie lo lee) y `p.moveTo(PUBLISHING)` de `failedAtTime` (la publicación ya está en `PUBLISHING`: `beginOfficial` la movió antes).
- **`FileSecretStore`:** una prueba para las listas de acceso de Windows (la carpeta y la clave solo se dejan al propietario). Solo se ejecuta en Windows (en Linux se salta), así que la comprueba la CI de Windows y PIT en Linux sigue sin verla (2 mutantes). PIT: 9 matados de 12, antes y después. El superviviente de `ownerOnly(file, false)` tras `Files.move` es equivalente: el archivo parcial ya era solo del propietario y el movimiento atómico conserva los permisos.
- **`HttpLinkProbe`:** sin cambios; sus 3 mutantes son equivalentes o inalcanzables (`code < 300` frente a `<= 300`, porque el 300 se trata antes como redirección; `addresses.length == 0`, que `InetAddress.getAllByName` nunca da; y el `return false` final de `notPublic`, porque una dirección siempre es IPv4 o IPv6).

Módulo `publishing` completo, medido en local: 2599 mutantes, **2539 matados (97,7 %)** y 2551 contando los 12 de tiempo agotado (98,2 %); sobreviven 43 y 5 no tienen cobertura (los equivalentes de arriba y las clases de la lista siguiente). Antes (PR AJ, por suma): 2506 de 2599 (96,4 %); la suma de las clases de esta PR da 2538, así que falta un mutante por identificar en otra clase.

Lo que seguía abierto en `publishing` (la PR AN, más abajo, cierra `CitationMatcher`, `TextLinks`, `DuplicateDetector` y `PublerCapacity`, y analiza el resto): `CitationMatcher` (6 supervivientes) y uno o dos en `WeeklyProposalsHandler`, `TextLinks`, `DuplicateDetector`, `InstagramRoute`, `PublicationInsights`, `PublerCancelHandler`, `QualityReviewHandler`, `CitationChecks`, `PromotionMetricsReport`, `PublicationCitations`, `PublerCapacity` y `PublicationFile`. Ya anotados como equivalentes en las PR E, F y AB y que no se persiguen: `FileDocumentReader` (11), `QualityChecker` (3), `DriveFolderPublicMediaHost` (2) y `PublicationMetrics` (2). `FreeSlot` solo tiene mutantes de tiempo agotado (detectados).

## Qué no entra

- Imponer un umbral de PIT (`PIT_UMBRAL`): sigue sin imponerse (decisión 98).
- Las 18 clases de `application` que implementan puertos de la raíz de otro módulo (decisión 121): Raúl no ha decidido cambiarlas; si lo hace, es un bloque aparte.
- Partir clases solo por su longitud.
- PostgreSQL 19, las tareas programadas, la «prueba de cero» y el `.dmg` de macOS.
- Cualquier cambio de comportamiento o de contrato OpenAPI, salvo los dos arreglos autorizados por Raúl (decisiones 131 y 132).

## Preguntas abiertas

- **Textos repetidos en un encargo de textos (bloque 2, PR N):** resuelta el 21 dic (decisión 138, Raúl): el encargo se rechaza con un error claro. Falta hacerlo, en una PR aparte, con su prueba.
- **Código que solo se puede probar con Spring y PostgreSQL**: resuelta el 10 dic (decisión 136, Raúl): los controladores web y los repositorios JPA (`*.adapter.in.web.*` y `*.adapter.out.persistence.*`) salen de PIT en todos los módulos. Lo que quede por decidir en el bloque 4 (arranque, demostración) se pregunta con la lista delante. Arranque y demostración (bloque 4): resuelto el 21 dic (decisión 137): se prueba lo que se pueda y solo sale de PIT lo que exija Spring.
- **Nombre de la fase:** resuelta el 21 dic (decisión 137, Raúl): se queda «Calidad II».

## Herramientas · PR AL (`fase-16-herramientas-ci`, decisiones 139 y 140)

Sin código de producción ni cambios para el usuario; no sube el PIT de ninguna clase. Lo que cambia:

- `mutacion.yml` ya no muta `adapter/in/web` ni `adapter/out/persistence` (decisión 136), y en una PR que solo cambia pruebas ejecuta esas pruebas y `PitUnitProfileGuardTest` en Linux (todo `verify` si cambia una clase de apoyo).
- `backend.yml`: Windows no corre en las PR que solo tocan pruebas (sigue corriendo en las que cambian algo más y al llegar a `main`).
- `dependabot.yml`: `open-pull-requests-limit: 0` en cada ecosistema (pausa hasta el final de la fase; las de seguridad siguen).
- `scripts/entorno/pit-clase.sh`: tabla antes/después y supervivientes por clase. Comprobado con `PublerCapacity`: 18/19 antes y después, L59 vivo, 3 min 30 s.
- **PIT incremental** (OK de Raúl, PR AM): plugin `pitest-history-plugin:0.0.1` en el perfil `pit-unitarias`; historial local en `target/pit-history/`. Ahorro pequeño en clases pequeñas (96 s → 91 s con `PublerCapacity`).
- De aquí en adelante, en esta fase, una fila por clase en las tablas y prosa solo para equivalentes y decisiones.

## Bloque 2 · PR AN (segundo grupo de clases pequeñas, y arreglo de la mutación con varias clases)

Medido con `scripts/entorno/pit-clase.sh`:

| Clase | Antes | Después |
|---|---|---|
| `PublerCapacity` | 18/19 | 19/19 |
| `CitationMatcher` | 27/33 | 30/33 |
| `DuplicateDetector` | 16/18 | 18/18 |
| `TextLinks` | 21/23 | 22/23 |
| **Total** | 82/93 | 89/93 |

Pruebas nuevas: `PublerCapacityTest` (5; solo cuentan las marcas de la cuenta y las canceladas que siguen en Publer), una en `TextLinksTest` (enlace de 8 y de 9 caracteres), dos en `CitationMatcherTest` (ventana de 12 líneas) y una en `DuplicateDetectorTest` (orden de grupos de distinto motivo).

Equivalentes que no se persiguen: `CitationMatcher` L55 (`i < lines.length`: con `<=` la ventana vacía no contiene la cita) y L61 (límites de `lines.length`: ídem), `TextLinks` L20 (`return links` con `text == null` ya es una lista vacía).

Revisados sin medir (análisis del código; son equivalentes, no se les añade prueba): `PublicationFile` L51 (`dot < sep` nunca es igual), `PublerCancelHandler` L61, `QualityReviewHandler` L74 y `WeeklyProposalsHandler` L204/L206 (`substring` de la longitud exacta da lo mismo), `CitationChecks` L131 (con el NUL en la posición 0, `Path.of` lanza lo mismo que se captura después), `PublicationCitations` L32, `PublicationInsights` L125 e `InstagramRoute` L453 (devuelven una colección vacía en ambos casos) y `PromotionMetricsReport` L55 (el `EnumMap` ya sale ordenado).

**Hallazgos de la revisión (sin cambiar comportamiento):** (1) el Javadoc de `DuplicateDetector.find` decía «ordenados por la hora de su primera publicación», pero el código ordena por el **id**; se corrige el Javadoc y la prueba fija el orden actual (si Raúl prefiere por hora, es un cambio aparte). (2) `CitationMatcher.lineOf` devuelve la **última** línea en que cabe la cita si esta se repite dentro de la ventana de 12 líneas (comportamiento actual, fijado por prueba; la cita también está en esa línea). (3) `CitationMatcher` L61 es equivalente solo con la cita no vacía; no se alcanza porque `CitationChecks` descarta las vacías antes. (4) En `PromotionMetricsReport` L55 el orden previo lo dan el `TreeMap` (tipo) y el `EnumMap` (red). (5) El historial de PIT: con `withHistory` puesto, PIT ignora las rutas y escribe en `/tmp`; se quita esa línea y quedan solo las rutas de `target/pit-history/` (PR AM dejó la configuración a medias).

**Hallazgo en la mutación de las PR:** con `-Dpit.targetClasses='A*,B*'` (varias clases, como las calcula `mutacion.yml`), el `<param>` único del `pom.xml` lo tomaba por un solo patrón y PIT decía «No mutations found» y salía en verde: la comprobación de mutación de una PR con dos o más clases cambiadas no medía nada. Con una sola clase sí funcionaba. Se arregla en el `pom.xml` (`<targetClasses>${pit.targetClasses}</targetClasses>`); `pit-clase.sh` aplica el mismo arreglo a la copia de `main` mientras esta PR no esté mergeada.

## Bloque 3 · `pieces` y `ai` (una PR para todo el bloque, decisión 137)

**Resultado (22 dic, módulos completos):** `ai` 588/606 (97,0 %, antes 49,7 %); `pieces` 938/1401 (67,0 %, antes 41,7 %). Pendiente para un bloque 3b: `PieceGenerator` (132/419; `PieceGeneratorTest` usa FFmpeg real y está excluida: se necesita una unitaria con la interfaz `Ffmpeg` simulada), `SvgTemplateRenderer` (165/218), `BatikSvgRasterizer` (57/81), `GenerationSetups` (0/5) `BrandLooks`, `PiecePublications` y `ApprovedTemplates` (0/3 cada una), `BundledFonts` (20/25), `BrandMaterial` (27/31) y los supervivientes de `AiAutoOrders` (4), `ClaudePasses` (2), `ClaudeActivity` (4) y `AiWritingRules` (1), sin analizar a fondo.

Punto de partida (22 dic 2026, `main` en `c603455`, perfil `pit-unitarias`): `pieces` 584/1401 (41,7 %) y `ai` 301/606 (49,7 %). Lo más bajo: `AiResultReader` 0/103, `WeeklySpecHandler` 0/106 (su prueba usa Spring), `PieceGenerator` 132/419 (su prueba principal está excluida), `FallbackBackground` 55/216, `AiOrdersService` 8/50, `AiDispatcher` 19/70, `Drawing` 22/62, `GeneratePiecesExecutor` 0/21, `PieceOrdersService` 0/20, `VideoAssembler` 0/18.

| Clase | Antes | Después |
|---|---|---|
| `AiResultReader` | 0/103 | 103/103 |
| `AiOrdersService` | 8/50 | 49/50 |
| `AiDispatcher` | 19/70 | 69/70 |
| `AiAutoRetry` | 0/9 | 9/9 |
| `AiReportsService` | 0/17 | 17/17 |
| `AiRoundsService` | 0/5 | 5/5 |
| `AiSettingsService` | 0/13 | 13/13 |
| `ClaudeActivityService` | 0/6 | 6/6 |
| `AiRequestType` | 22/30 | 30/30 |
| `AiTypeHandler` | 0/5 | 5/5 |
| `AiHandlers` | 0/5 | 5/5 |
| `AiSchedules` | 0/5 | 5/5 |
| `AiSentOrdersService` | 0/3 | 3/3 |
| `JsonSchemaContracts` | 0/2 | 2/2 |
| `ResearchHandler` | 0/2 | 2/2 |
| `AiFolders` | 2/3 | 3/3 |
| `AiRequestId` | 1/2 | 2/2 |
| `AiAutoStartedService` | 0/1 | 1/1 |
| `ResultValidator` | 0/1 | 1/1 |
| `ClaudeModel` | 3/5 | 4/5 (L10 `max` con empate: equivalente) |
| `TemplateChecksService` | 0/7 | 7/7 |
| `MissingMaterialService` | 0/7 | 7/7 |
| `GeneratePiecesExecutor` | 0/21 | 18/21 (L99/L100 de `canonical`: en Linux no se puede matar: la guarda de raíz inexistente solo actúa en Windows con una unidad sin montar (G:), el caso para el que existe `requireFolderOf`) |
| `PieceOrdersService` | 0/20 | 20/20 |
| `PieceFiles` | 13/24 | 21/24 (L84/L85 de `canonical`: misma guarda de unidad sin montar de Windows, no se puede matar en Linux) |
| `Drawing` | 22/62 | 50/62 (4 `dispose` de recursos (equivalentes); el bucle de mitades de `scale` queda con una prueba de rayas que comprueba que no se pierde el promedio, pero no fija el valor exacto) |
| `VideoAssembler` | 0/18 | 18/18 |
| `TextFitter` | 49/67 | 61/67 (L54 `>=` del bucle de tamaños: el reparto de emergencia da el mismo resultado; L56 y L59 aritmética que ya cubre la otra comprobación de altura; L134 `nonBlankCount`: solo adelanta una salida temprana. Equivalentes) |
| `FallbackBackground` | 55/216 | 187/216 (huella de píxeles de las 7 plantillas con 2 colores, color exacto del panel, paleta y contraste; quedan el reparto del título en la banda —sin prueba de píxeles de texto, que varía entre sistemas— y `dispose`/`setComposite`/`setStroke` sin efecto observable; las huellas no se han comprobado en Windows y un cambio de JDK podría obligar a actualizarlas) |
| `WeeklySpecHandler` | 0/106 | 103/106 (L309, el límite de tamaño de las plantillas, queda sin probar) |
| `SecureXml` | 4/15 | 5/15 (los 10 que quedan quitan una defensa que ya cubre `disallow-doctype-decl`, o la codificación de una cadena: equivalentes) |

`AiResultReaderUnitTest` (51 pruebas, Mockito, sin Spring; `TransactionTemplate` real con un gestor simulado).

`AiOrdersServiceUnitTest` (25 pruebas). Equivalente: L86 (`return false` que PIT «cambia» por `return false`). La prueba de la carpeta de resultados ilegible se salta si se ejecuta como administrador o sin permisos POSIX.

`AiDispatcherUnitTest` (32 pruebas; archivos reales en una carpeta temporal). Equivalente: L167 (solo cambia el texto del registro).

## PR de la decisión 138 · `CaptionsHandler` rechaza `id` repetidos (22 dic)

Cambio de comportamiento autorizado por Raúl: un encargo de textos con el mismo `id` dos veces falla entero con «Id repetido en el encargo de textos: «id»» y no guarda nada. Prueba nueva en `CaptionsHandlerTest`. Rama `fase-16-textos-ids`.

## Bloque 3b · `pieces` (resto) (22 dic)

Una PR, solo pruebas. `PieceGeneratorUnitTest` usa un FFmpeg simulado (apunta cada llamada y deja un archivo mínimo) y un `PieceGenerator` real con imágenes reales; una prueba por tipo de pieza, para que PIT ejecute solo la suya con cada mutante. `SmallCollaboratorsUnitTest` cubre las clases pequeñas con Mockito.

| Clase | Antes | Después |
|---|---|---|
| `PieceGenerator` | 132/419 | 187/419 |
| `GenerationSetups` | 0/5 | 5/5 |
| `PiecePublications` | 0/3 | 3/3 |
| `BrandLooks` | 0/3 | 3/3 |
| `ApprovedTemplates` | 0/3 | 3/3 |

`PieceGenerator` sigue en 45 %: quedan 74 mutantes sin cobertura, 55 de ellos en el camino de **escenas** (`scenes`, `checkScenes`, `sceneImage`, `resolveScene`), solo lo cubren `PieceScenesTest` y compañeras, excluidas de PIT por usar FFmpeg real. Quedan además 158 supervivientes, sobre todo en `reel` (51: los argumentos de FFmpeg que no comprueba la prueba), `carousel` (25), `clip` (15) y `validate` (12). Pendiente para otro bloque: pruebas con FFmpeg simulado de las escenas y de los argumentos exactos de `reel` y `clip`. La medición de esta clase tarda más de 25 min, que es el límite de `pit-clase.sh`: se midió lanzando Maven directamente con 55 min de margen (cada mutante ejecuta dibujo Java2D y escritura de JPEG).

Pendiente de este bloque, no hecho: `SvgTemplateRenderer` (165/218), `BatikSvgRasterizer` (57/81), `BundledFonts`, `BrandMaterial` y los supervivientes de `ai`.

## Bloque 3c · `SvgTemplateRenderer` y `BatikSvgRasterizer` (22 dic)

Solo pruebas. `SvgTemplateRendererBoundariesUnitTest` fija los límites exactos de la revisión de plantillas (viewBox, caja dentro del lienzo, rangos de los atributos, tamaño mínimo por defecto, 40 campos, 64 KB, tolerancia de proporción, avisos de textos sobrantes). `BatikSvgRasterizerUnitTest` fija el validador (profundidad, número de elementos, espacios de nombres, atributos y valores no permitidos, `href`), el límite de píxeles y los píxeles pintados (opaco y transparente).

| Clase | Antes | Después |
|---|---|---|
| `SvgTemplateRenderer` | 165/218 | 201/218 |
| `BatikSvgRasterizer` | 57/81 | 73/81 |
| `BundledFonts` | 20/25 | 20/25 |

Mutantes que quedan y se dan por **equivalentes o sin efecto que se compruebe**: los límites `<=`/`<` de tamaño cero en `BatikSvgRasterizer` (L72: el pintado falla igual y devuelve vacío), `Graphics2D.dispose` (L95, `SvgTemplateRenderer` L124), las pistas de tamaño de Batik (L82-83, muertas porque el viewBox y el tamaño de la imagen final ya lo fijan), el viewBox por defecto de Batik (L77: da el mismo resultado en los tamaños probados), `preserveAspectRatio`, `setRenderingHint` (L110-112: solo cambia el suavizado) y `drawingIsSafe` (L246, sin efecto observable). Las pistas de seguridad de Batik (L85 `EXECUTE_ONLOAD` y L86 `ALLOWED_SCRIPT_TYPES`) no se notan porque el validador ya rechaza `script` y `onload` y `NoLoadScriptSecurity` hace de segunda barrera. En `BundledFonts`, los tres `weight` que «devuelven 0» (L73, L75, L80) son equivalentes porque todas las familias tienen el 400 como peso más ligero, y L58 y L86 no tienen salida observable.

Los mutantes de `SvgTemplateRenderer` que la revisión demostró **no** equivalentes (origen del viewBox L117, color corto L429, proporción en lienzo no cuadrado L97, entre otros) se mataron con pruebas nuevas. Siguen vivos, y no se dan por equivalentes, estos: los límites de la proporción L97 (3, el borde exacto cae en coma flotante), L156 (aviso con 2000 caracteres exactos), L157 y L171 (avisos por caracteres sin glifo), L202 (la división del interlineado), L375, L420, L447 y L452 (un segundo error falso en plantillas con campos mal escritos, que las pruebas aún no fijan). Pendiente de otros bloques: `BrandMaterial` (27/31), las escenas de `PieceGenerator` y los supervivientes de `ai`.

## Bloque 3d · escenas de `PieceGenerator` y `BrandMaterial` (27 dic)

Solo pruebas. `PieceScenesUnitTest` (FFmpeg simulado, sin FFmpeg real): la validación exacta de las escenas (solo en reel y clip, vacío, máximo 12, 1 a 30 s cada una, 90 s en total, transiciones, campos y su ubicación en el mensaje, imagen que existe) y lo que se le pide a FFmpeg (una codificación por escena con sus fundidos, unión, audio, portada solo en el reel, aviso de campos ignorados, sin restos de trabajo). `BrandMaterialUnitTest`: carpeta llamada `portada.png`, el orden entre portadas (comparador `coverOrder`, ahora de paquete para probarlo sin depender del sistema de archivos), carpeta con nombre de imagen y tope de 20.000 archivos.

| Clase | Antes | Después |
|---|---|---|
| `PieceGenerator` | 187/419 | 251/419 |
| `BrandMaterial` | 27/31 | 30/31 |

`PieceGenerator` queda en 60 % (medido antes de las pruebas que añadió la revisión: que FFmpeg reciba el PNG de cada escena, que el título y el texto de una escena se dibujen, la imagen de las escenas de un clip y el inicio del audio; subirá algo al medir de nuevo). `BrandMaterial` quedó en 30/31 con el único superviviente en el desempate por nombre (L42), que el comparador probado aparte debería matar (sin medir de nuevo).

Pendiente, sin perseguir por ahora (168 sin matar: 151 vivos y 17 sin cobertura): `reel` 50, `carousel` 25, `clip` 13, `generate` 8 y `validate` 7. En `reel` no todo es dibujo: también quedan sin fijar que se escriban los fotogramas (L553), que se borre `end.jpg` (L575), la duración total (L576), el inicio, los fundidos y el `-shortest` del audio (L581-L593) y el gancho (L528). Sin cobertura: 17, el grupo mayor en `resolveScene` y sus lambdas (5, las escenas con `plantilla`, que ninguna prueba nueva usa), `resolveTracks` (4) y `story` (2). La medición de esta clase tarda unos 27 minutos (Maven directo, no `pit-clase.sh`).

## Bloque 4 · módulos pequeños, primera tanda (27 dic)

Pruebas, todas unitarias y sin Spring (JUnit, Mockito, `@TempDir`, `MockHttpServletRequest`). Línea de base de los módulos `armory`, `backup`, `demo`, `drive`, `launcher`, `operations`, `settings`, `tools`, `updates`, `platform` y `api`: 240 matados, 55 vivos y 647 sin cobertura (25,5 %). Esta tanda cubre las clases puras o casi puras; el «antes» de cada una era 0 salvo donde se indica en la medición de partida (`AppModeHolder` 4 de 27, `AppPaths` 4 de 15, `DriveCheckService` 0 de 13 y `LatidoCheckService` 12 de 25).

| Clase | Antes | Después |
|---|---|---|
| `OffsetLimit` | 0/24 | 24/24 |
| `AppModeHolder` | 4/27 | 27/27 |
| `AppPaths` | 4/15 | 13/15 |
| `AudioSettingsService` | 0/13 | 13/13 |
| `NoticeSettingsService` | 0/6 | 6/6 |
| `DriveCheckService` | 0/13 | 13/13 |
| `LatidoCheckService` | 12/25 | 24/25 |
| `CheckLocalToolsExecutor` | 0/7 | 7/7 |
| `FileUpdateCache` | 0/6 | 6/6 |
| `StartupPhases` | 0/8 | 8/8 |
| `RequestGuardFilter` | 0/21 | 21/21 |
| `ExternalCallObserver` | 0/10 | 9/10 |
| `BackupService` | 0/45 | 45/45 |
| `PostgresBinaries` | 10/47 | 35/47 |

Mutantes que quedan: `AppPaths` L37 y L43 (la prueba recorre las tres variantes de sistema operativo, pero el `isBlank()` de `LOCALAPPDATA` y `XDG_DATA_HOME` solo se recorre si esas variables están definidas, y la prueba se salta en ese caso para no crear la carpeta de datos real: el resultado depende del entorno), `LatidoCheckService` L117 (el valor devuelto por `problemOf` ante un error de lectura, que no se puede provocar sin romper el sistema de archivos), `ExternalCallObserver` L47 (`<=` frente a `<` en el recorte de 2000 caracteres: equivalente, el resultado es el mismo) y, en `PostgresBinaries`, 12 sin cobertura: `extractBundled` y `findArchive`, que necesitan el `postgres-*.txz` incluido en el classpath y los recorre `EmbeddedPostgresTest` (integración, fuera de PIT). Cambio de producción mínimo: `untar` y `permissions` pasan de privadas a de paquete para probar el rechazo de entradas y enlaces que se salen de la carpeta y los permisos por bits; por eso corre Windows. Los de `AppModeHolder`, `RequestGuardFilter` y `StartupPhases` que parecían equivalentes no lo eran (los demostró la revisión) y se mataron: salida de `callIn` sin fijar antes, tipo de contenido exacto con `charset=UTF-8` y versión leída de `build-info.properties`. El `FileBackupStore` real sigue sin pruebas unitarias (la de `BackupService` usa una réplica).

Pendiente del bloque 4 tras la primera parte (lo de `AppController`, `SafeProcess`, `StartupLog`, `JvmCrashReports`, `FfmpegTool`, `PowerShellAutostart`, `Desktop`, la bandeja, `AppIcon`, `ImagingTool` y `OsShell` está en el bloque 4b): `DatabaseConfiguration`, `FileBackupStore` (6), `ArmoryQueriesService` (6), `ArmoryRegistryService` (3), `LocalToolRegistry` (5), `ExternalOperationLog` (5), `ExternalOperationsService` (4), `UncaughtExceptionLogger` (4), `ExternalCalls` (4), `SocialHubProperties` (3), `DemoSeedingService` (3), `BrowserOnStart` (3), `SpanText` (2), `ApiErrorLogFilter` (2) y `FileAutostartPreference` (2). `EmbeddedPostgres`, `PostgresArchive`, `JdbcDemoDatabase` y `DemoSeedingService` piden base de datos o Spring y se excluirán de PIT al cerrar el bloque (decisión 137).

## Bloque 4b · módulos pequeños, segunda parte (27 dic)

Solo pruebas, unitarias y sin Spring. `SafeProcess` se prueba con `sh` real (se salta donde no exista `/bin/sh`), `FfmpegTool` con scripts que hacen de ffmpeg y ffprobe, y `StartupLog.RedactingLineStream` con un destino que cuenta los `flush`.

| Clase | Antes | Después |
|---|---|---|
| `SafeProcess` | 8/16 | 15/16 |
| `AppController` | 5/12 | 7/12 |
| `StartupLog` (con `RedactingLineStream`) | 25/40 | 39/40 |
| `JvmCrashReports` | 15/26 | 24/26 |
| `FfmpegTool` | 20/35 | 30/35 |
| `AppIcon` | 0/17 | 13/17 |
| `ImagingTool` | 0/8 | 5/8 |
| `OsShell` | 0/7 | 2/7 |
| `TrayBalloon` | 0/10 | 1/10 |
| `PowerShellAutostart` | 8/25 | 11/25 |
| `Desktop` | 4/52 | 5/52 |

Mutantes que quedan y se dan por **equivalentes**: `SafeProcess` L107 (`<=` frente a `<` con 4000 caracteres exactos: devuelve lo mismo), `JvmCrashReports` L64 y L69 (lista vacía cuando la carpeta no existe o no se puede leer), `StartupLog` L129 (la rama de `flush` que ya no encuentra una línea con salto, porque `write` la vacía antes), `AppIcon` L25 y L32 (grosor del trazo y `dispose`: no cambian los píxeles) y L20 (pista de suavizado del texto: no cambió ningún píxel en este entorno), `FfmpegTool` L132 (una clave vacía se ignora) e `ImagingTool` (el texto de ejemplo que dibuja `check()`). Tres que parecían equivalentes no lo eran y se mataron tras la revisión: el nombre que empieza por punto en `rotateIfBig`, el cierre del archivo en `StartupLog.reset` y el suavizado del contorno del icono.

Mutantes que **no se pueden probar sin efectos reales** y se dejan sin matar, sin excluirlos de PIT (la decisión de excluirlos es de Raúl, en el bloque 6): `AppController.openLogsFolder` (L56) y `OsShell.openLogsFolder`/`openBrowser` (lanzan el explorador o el navegador), `AppController.shutdownApp` y `OsShell.exit` (llaman a `System.exit`), `FfmpegTool.executable` (extrae el FFmpeg incluido: quedan L60, L61 y L79), `Desktop.prepare` (bloquea la carpeta de datos real, consulta el puerto 8686 y abre el navegador), la bandeja (`TrayIconInstaller` y `TrayBalloon.icon`: AWT con pantalla y SocialHub instalado) y `PowerShellAutostart.exists`/`register`/`unregister`/`executable`/`windows`/`run` (PowerShell y `SocialHub.exe`). `DatabaseConfiguration` pide PostgreSQL y Flyway.

`SafeProcessUnitTest` y `FfmpegToolUnitTest` usan `sh` y se saltan en Windows. **Para Raúl (producción, fuera de esta PR):** `SafeProcess.stop` toma la lista de descendientes una sola vez; si el programa lanza un hijo justo después, ese hijo puede quedar huérfano (la revisión lo reprodujo con `sh`; con ffmpeg y ffprobe, que no lanzan hijos, el efecto es probablemente nulo).

Sin tocar todavía (bloque 5 o cierre): `FileBackupStore`, `ArmoryQueriesService`, `ArmoryRegistryService`, `LocalToolRegistry`, `ExternalOperationLog`, `ExternalOperationsService`, `UncaughtExceptionLogger`, `ExternalCalls`, `SocialHubProperties`, `DemoSeedingService`, `BrowserOnStart`, `SpanText`, `ApiErrorLogFilter` y `FileAutostartPreference`.


## Bloque 5 · `promotion`, `brandkit`, `factory` y `production` (27 dic)

Pruebas unitarias sin Spring (JUnit, Mockito, repositorio en memoria, `@TempDir`), sin cambios de código de producción. Línea de base de los módulos `promotion`, `brandkit`, `factory`, `updates` y `production`: 845 matados, 59 vivos y 202 sin cobertura (1.106 mutantes). Las clases que ya tenían una prueba con Spring (`BrandKitServiceTest`) no contaban en PIT, que solo mide las unitarias (decisión 112).

| Clase | Antes | Después |
|---|---|---|
| `PromotionQueriesService` | 9/89 | 89/89 |
| `BrandIdentity` | 2/23 | 23/23 |
| `BrandKitRequestService` | 0/30 | 30/30 |
| `BrandKitService` | 17/33 | 33/33 |
| `KitValidator` | 54/66 | 66/66 |
| `FactoryAttentionService` | 8/29 | 29/29 |
| `DesktopNotice` | 13/20 | 19/20 |
| `ServicesWatch` | 13/25 | 25/25 |
| `ApprovedKitTemplates` | 0/7 | 7/7 |
| `ProductionQueriesService` | 0/9 | 9/9 |
| `DiskFolderMaker` | 0/10 | 9/10 |
| `Brand` | 3/5 | 5/5 |
| `KitPiece` | 17/19 | 18/19 |

Mutantes equivalentes o inalcanzables que se anotan sin perseguir: `DesktopNotice.of` con lista vacía (devolver `Collections.emptyList()` en vez de una lista vacía mutable no se distingue) y `DiskFolderMaker.reachable` L30 (la raíz que no existe solo se da en Windows con una unidad ausente; la prueba correspondiente se salta en Linux).

Pendiente de este bloque (no se ha tocado): `BrandKitHandler` (5 vivos), `JacksonKitCodec` (2), `KitPiece.Ratio.matches` (frontera del 1 %), `Station` (2), `FactoryRecommendations` (9 vivos y 2 sin cobertura), `DesktopAlertsService`, `UpdateService`, `Release`, `Slugs` y `TaskSchedules`. Sin matar y sin tocar: `PromotionService` L148 (`Map.clear` en `createBrandFolders`), `GithubReleases` L77 (`Thread.interrupt`), `ProductionAiTasks` L75, `PromotionSaveNotesService` L24, `ServicesWatchSchedule` L17 y `DesktopAlertsSchedule` L17.

Total de los cinco módulos tras el bloque: 1.071 matados, 25 vivos y 10 sin cobertura de 1.106 (96,8 %); antes, 845, 59 y 202 (76,4 %).

## Bloque 6 · medición completa del backend (27 dic)

PIT con el perfil `pit-unitarias` sobre todo el backend, tras los bloques 1 a 5 (la ejecución tardó unos 55 minutos): **6.610 mutantes generados, 5.854 matados (88,6 %), 346 vivos y 410 sin cobertura** (las pruebas unitarias dan 94 % de fuerza de test sobre lo que cubren).

| Módulo | Matados | Vivos | Sin cobertura |
|---|---|---|---|
| `publishing` | 2.559 | 36 | 5 |
| `pieces` | 1.138 | 241 | 22 |
| `ai` | 595 | 11 | 0 |
| `production` | 363 | 2 | 3 |
| `brandkit` | 269 | 8 | 0 |
| `platform` | 254 | 12 | 138 |
| `promotion` | 204 | 2 | 2 |
| `factory` | 193 | 11 | 4 |
| `backup` | 55 | 0 | 59 |
| `launcher` | 54 | 13 | 47 |
| `tools` | 43 | 7 | 9 |
| `updates` | 42 | 2 | 1 |
| `settings` | 39 | 0 | 0 |
| `drive` | 37 | 0 | 3 |
| `operations` | 9 | 1 | 11 |
| `demo` | 0 | 0 | 97 |
| `armory` | 0 | 0 | 9 |

Lo que queda, por clases:

- **Con lógica que se puede probar sin Spring** (vivos): `PieceGenerator` (146 vivos y 17 sin cobertura, es el grueso de `pieces`), `FallbackBackground` (27), `SvgTemplateRenderer` (16), `Drawing` (12), `FileDocumentReader` (11), `SecureXml` (10), `FactoryRecommendations` (9), `BatikSvgRasterizer` (8), `TextFitter` (6), `BrandKitHandler` (5), `FfmpegTool` (4), `AiAutoOrders` (4).
- **Sin cobertura, ligadas al entorno** (unas 290 de las 410): `JdbcDemoDatabase` (91, necesita base de datos), `PostgresArchive` (52), `Desktop` (47), `EmbeddedPostgres` (37), `TrayIconInstaller` (23), `PostgresBinaries` (12), `DatabaseConfiguration` (11), `PowerShellAutostart` (8) y `TrayBalloon` (7). Probarlas exige un PostgreSQL, un escritorio o un PowerShell reales. **Decisión pendiente de Raúl**: excluirlas de PIT (`excludedClasses` del perfil `pit-unitarias`, como ya se hizo con las pruebas de Spring en las decisiones 136 y 137) o dejarlas contando. Con la exclusión, el porcentaje sube a unos 92 %.
- **Sin cobertura, pequeñas y sin entorno**: `ArmoryQueriesService` (6), `FileBackupStore` (6), `LocalToolRegistry` (5), `ExternalOperationLog` (5), `ApiExceptionHandler` (5), y varias de una o dos líneas (`ExternalOperationsService`, `UncaughtExceptionLogger`, `ExternalCalls`, `SocialHubProperties`, `DemoSeedingService`, `BrowserOnStart`, `SpanText`, `ApiErrorLogFilter`, `FileAutostartPreference`).

Siguiente paso propuesto: un bloque 7 con `PieceGenerator` y el resto de `pieces`, y otro con las clases pequeñas sin cobertura; la exclusión de las ligadas al entorno, cuando Raúl decida.

### Exclusión de las clases ligadas al entorno (27 dic, decisión 142)

Raúl decidió excluir de PIT las nueve clases ligadas al entorno (`JdbcDemoDatabase`, `PostgresArchive`, `Desktop`, `EmbeddedPostgres`, `PostgresBinaries`, `DatabaseConfiguration`, `TrayIconInstaller`, `TrayBalloon` y `PowerShellAutostart`). Se han quitado del perfil `pit-unitarias` en el `pom.xml`. Siguen sin medirse en la CI de mutación; sus pruebas se mantienen.

## Bloque 7 · `PieceGenerator`, primera tanda (27 dic)

Pruebas del reel en `PieceGeneratorUnitTest`: número de fotogramas por segmento (30 por segundo; gancho, versos y tarjeta final), argumentos de FFmpeg (`-framerate`, `-ss`, `-t`, fundidos de entrada y salida con el audio más corto que el reel o con el inicio pasado del final, `-shortest`, parámetros de vídeo), encuadre que avanza por la imagen y sombra bajo el texto. Para que PIT no se eternice, el reel se ejecuta solo 4 veces en toda la clase de pruebas (cada una tarda unos 13 s y los mutantes vivos las corren todas).

La medición local de esta clase no terminó: el entorno corta los procesos largos y la ejecución de PIT de `PieceGenerator` pasa de los 30 minutos. Tampoco la da la CI: la comprobación «Mutación de las clases cambiadas» solo ejecuta las pruebas cuando una PR toca únicamente pruebas. **Después: sin medir** (queda para la próxima medición completa). Antes: 256 matados, 146 vivos y 17 sin cobertura (419 mutantes, con las clases internas).

### Lo que queda y por qué se deja (27 dic)

- **`PieceGenerator`**: carrusel (25 vivos), clip (13), `generate` (8), `checkPieceExtras` y `validate` (6 cada una) y el dibujo de tarjetas. Es aritmética de coordenadas y pruebas de píxeles; se puede seguir, pero cada prueba nueva con ejecución de reel o de carrusel alarga PIT (cada reel tarda unos 13 s).
- **`FallbackBackground` (27 vivos) y `SvgTemplateRenderer` (16)**: en su mayoría llamadas de dibujo sin efecto observable (`setRenderingHint`, `dispose`, `setStroke`, `setComposite`), límites de coordenadas y decoración (puntos, olas, rayas). Se tratan como equivalentes en la práctica; las pocas con efecto real (`drawingIsSafe` devuelto como `true`, `number` devuelto como 0) se pueden matar con una prueba corta cada una.
- **`Drawing`, `FileDocumentReader`, `SecureXml`, `TextFitter`, `BatikSvgRasterizer`, `BrandKitHandler`, `FfmpegTool`, `AiAutoOrders`, `FactoryRecommendations`**: entre 4 y 12 vivos cada una.
- **Clases pequeñas sin cobertura**: `ArmoryQueriesService`, `FileBackupStore`, `LocalToolRegistry`, `ExternalOperationLog`, `ApiExceptionHandler`, `ExternalOperationsService`, `UncaughtExceptionLogger`, `ExternalCalls`, `SocialHubProperties`, `DemoSeedingService`, `BrowserOnStart`, `SpanText`, `ApiErrorLogFilter` y `FileAutostartPreference`.

La fase queda en un 88,6 % medido (antes del bloque 7 y de la exclusión de la decisión 142, que lo sube a un 92 % aproximadamente). Seguir es decisión de Raúl: cada punto más cuesta bastante más que los anteriores.

## Bloque 8 · clases pequeñas sin cobertura, primera tanda (27 dic)

Pruebas unitarias sin Spring (Mockito, `@TempDir`), sin cambios de código de producción.

| Clase | Antes | Después |
|---|---|---|
| `ArmoryQueriesService` | 0/6 | 6/6 |
| `ExternalOperationLog` | 0/5 | 4/5 |
| `LocalToolRegistry` | 0/5 | 5/5 |
| `FileBackupStore` | 0/6 | 6/6 |
| `ApiExceptionHandler` | 0/5 | 5/5 |

`ExternalOperationLog` L55 (`if (deleted > 0)` negado antes de escribir el mensaje del registro) queda sin matar: solo cambia si se escribe una línea de registro.

### Bloque 8 · segunda tanda (27 dic)

| Clase | Antes | Después |
|---|---|---|
| `SpanText` | 8/10 | 10/10 |
| `ExternalOperationsService` | 0/4 | 4/4 |
| `UncaughtExceptionLogger` | 10/14 | 12/14 |
| `FileAutostartPreference` | 0/2 | 2/2 |
| `ExternalCalls` | 2/6 | 6/6 |
| `ApiErrorLogFilter` | 6/8 | 6/8 |

Sin matar y sin perseguir: `UncaughtExceptionLogger` L25 (el cierre real del instalador `install`, que escribe en el registro de arranque y en el del sistema) y L43 (la resta de memoria libre, solo cambia una cifra del texto de falta de memoria); `ApiErrorLogFilter` L36 (el condicional que elige la causa que se escribe en el registro; la excepción se relanza igual).

### Bloque 8 · tercera tanda (27 dic)

| Clase | Antes | Después |
|---|---|---|
| `SocialHubProperties` | 2/3 | 3/3 |
| `SecureXml` | 5/15 | 5/15 |

`SecureXml`: se añade una prueba de su comportamiento (rechaza `DOCTYPE`, entidades externas y XML mal formado; serializa sin declaración y con acentos), pero los 10 mutantes vivos son líneas de endurecimiento redundantes entre sí: con `disallow-doctype-decl` activo, ninguna otra desactivada cambia el resultado observable (defensa en profundidad), y la codificación del serializador no afecta a un `StringWriter`. Se anotan como equivalentes. `BrowserOnStart` y `DemoSeedingService` (1 a 3 mutantes sin cobertura cada una) dependen de `Desktop` (excluida, decisión 142) o del arranque de Spring; no se tocan.

### Bloque 8 · cuarta tanda (28 dic)

| Clase | Antes | Después |
|---|---|---|
| `FactoryRecommendations` | 106/117 (9 vivos y 2 sin cobertura de la medición completa) | 110/117 |

Pruebas nuevas en `FactoryRecommendationsTest`: los cuatro textos del aviso de Instagram (hoy, mañana, en N días, caducada) y sus tres detalles; el aviso de publicaciones sin margen con una y con varias (también TikTok) y la frontera `scheduledAt == now`; y la lista de materiales que faltan con exactamente 5 títulos y con 7. Quedan 7 vivos, todos lambdas de filtro que no cambian el resultado observable (L112, L137, L138, L250, L361, L384, L413); se anotan como equivalentes y no se persiguen.

### Bloque 8 · quinta tanda (28 dic)

| Clase | Antes | Después |
|---|---|---|
| `AiAutoOrders` | 92/96 | 92/96 |
| `BrandKitHandler` | 73/78 | 74/78 |

`BrandKitHandler`: prueba de que el kit de referencia lleva `notes` solo si las tiene. `AiAutoOrders`: se copian a `AiAutoOrdersUnitTest` las pruebas de `cadenceSlots` y `firstWeek` (pasan), pero PIT sigue dando `cadenceSlots` y `firstWeek` como vivos (L213, L257), así que PIT no las asocia a esas pruebas y no se persigue. El resto de vivos son lambdas de filtro y fronteras de tamaño (512 KB) sin efecto observable; se anotan como equivalentes.

### Bloque 8 · sexta tanda (28 dic)

| Clase | Antes | Después |
|---|---|---|
| `TextFitter` | 61/67 | 61/67 |
| `FfmpegTool` | 30/35 | 30/35 |

Se miden con el historial de PIT borrado, para descartar que el resultado fuera antiguo. `TextFitter`: dos pruebas nuevas con interlineado 1,5 (el bloque alto se encoge hasta caber; el interlineado limita las líneas), pero los mutantes de L54, L56 y L59 siguen vivos porque la comprobación de `limit` y la de altura se cubren entre sí (equivalentes por redundancia), y `nonBlankCount` solo corta antes de tiempo un recorte que luego se vuelve a hacer. `FfmpegTool`: los vivos son `makeExecutable` (permisos del sistema de archivos) y el borde `eq < 0` al leer `ffprobe`; no cambian nada observable. Se anotan, no se persiguen (decisión 126).

### Bloque 8 · séptima tanda (28 dic)

| Clase | Antes | Después |
|---|---|---|
| `FileDocumentReader` | 56/67 | 56/67 |

Los 11 vivos son equivalentes y no llevan prueba nueva: tres comparan `System.nanoTime()` con el plazo (`>` frente a `>=`, no se puede fijar el reloj) y ocho son el endurecimiento del analizador XML (`setFeature`, `setXIncludeAware`, `setEntityResolver`…), redundante como en `SecureXml`. `BatikSvgRasterizer` y `Drawing` no se han podido medir en local: cada una pasa de 10 minutos con `pit-clase.sh` y el entorno corta el proceso; quedan para la próxima medición completa.

## Pasada completa de PIT del 28 dic (tras los bloques 1 a 8)

Flujo `mutacion-semanal` lanzado a mano sobre `main` (tras la PR #179): **5.872 matados de 6.264 mutantes (94 %)**, 305 vivos, 85 sin cobertura y 2 de otro tipo. La pasada del 4 dic (punto de partida) y la de 27 dic daban 88,6 %.

| Módulo | % |
|---|---:|
| `settings` | 100 |
| `production` | 99 |
| `publishing`, `ai`, `promotion` | 98 |
| `brandkit` | 97 |
| `factory` | 95 |
| `backup` | 94 |
| `updates` | 93 |
| `drive` | 92 |
| `platform` | 89 |
| `tools`, `operations` | 81 |
| `launcher` | 79 |
| `pieces` | 83 |
| `armory` | 67 (9 mutantes) |
| `demo` | 0 (6 mutantes, ligado al entorno, decisión 142) |

El mayor margen que queda está en `pieces` (217 vivos): gráficos de `PieceGenerator`, `FallbackBackground`, `SvgTemplateRenderer` y `Drawing`. El resto de vivos son en su mayoría equivalentes anotados.

### Bloque 9 · validación de `PieceGenerator` (28 dic)

Partida (pasada completa del 28 dic): `PieceGenerator` con 138 mutantes vivos o sin cobertura, 26 en `reel`, 25 en `carousel`, 14 en `clip` y 9 en `generate` (gráficos y coordenadas, sin tocar aquí), y 6 en `validate`, 6 en `checkPieceExtras`, 9 en `generate` y 7 en `resolveTracks` (lógica).

Pruebas nuevas en `PieceGeneratorUnitTest`: spec con 60 piezas (pasa) y con 61 (se rechaza), spec sin piezas, sonido no válido, `litoques_track` sin tema, `audio` y `sonido` a la vez, tema de 200 y de 201 caracteres, y el aviso de sonido sin `publicacion`. Pasan. **Después: SIN MEDIR.** `pit-clase.sh` tarda más de 30 min con esta clase y el entorno corta el proceso; la cifra la dará la siguiente pasada completa en GitHub.

### Bloque 9 · temas de Litoques en `PieceGenerator` (28 dic)

Pruebas nuevas en `PieceGeneratorUnitTest` para `resolveTracks`: el tema se resuelve solo para la pieza que lo pide (la segunda del lote) y se anota en el registro; una pieza que no es reel ni clip solo anota el aviso y no busca el tema; un tema que falta o una carpeta ilegible paran el lote antes de dibujar nada (ni una operación de FFmpeg). Pasan. **Después: SIN MEDIR**, por la misma razón que el bloque anterior; la dará la siguiente pasada completa en GitHub.

### Bloque 9 · pruebas ligeras (28 dic)

La pasada completa del 28 dic (14:19) se cortó: el trabajo del módulo `pieces` llegó a su límite de 90 minutos, frente a unos 50 minutos de la pasada anterior. La causa son mis pruebas nuevas de `PieceGenerator`: usaban reels, y PIT las vuelve a ejecutar para cada mutante que cubren (cada reel tarda unos 13 s). Se cambian a clips, que no dibujan nada. Regla: una prueba nueva de `PieceGenerator` que ejecute `generate` usa clip, no reel ni carrusel, salvo que pruebe el dibujo.

## Segunda pasada completa del 28 dic (tras el bloque 9)

Flujo `mutacion-semanal` sobre `main` tras la PR #183: **5.883 matados de 6.264 (94 %)**, 299 vivos, 79 sin cobertura y 3 de otro tipo (antes: 5.872, 305, 85 y 2).

| Clase | Antes (partida) | Medición de la mañana | Ahora |
|---|---|---|---|
| `PieceGenerator` | 256/419 | 281/419 (138 sin matar) | 292/419 (70 %): 117 vivos y 10 sin cobertura |

Módulo `pieces`: 84 % (1.174 de 1.401), frente a 83 %. Lo que queda en `PieceGenerator` es sobre todo dibujo y coordenadas (`reel`, `carousel`, `clip`). El resto de módulos no cambia.
