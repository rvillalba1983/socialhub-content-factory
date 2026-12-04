# Fase 15 · Calidad: arquitectura, pruebas y código

Estado (4 dic 2026): **FASE CERRADA.** Plan confirmado por Raúl (PR #103). Bloque 1 (medición fiable) PR #104 (`1127bee`); bloque 2 (arquitectura) PR #105 (`ce36260`) y #106 (`4279978`); bloque 3 (pruebas) PR #107 a #112 (`d4b1fe7`, `b04a8fd`, `45b8652`, `55106c6`, `289f91f`, `a2ccc32`); bloque 4 (código) PR #113 (`0bc0a62`); bloque 5 (actualizaciones) PR #114 (`36483fc`); bloque 6 (cierre) esta documentación. Cada PR con la CI en verde y tras la revisión del `revisor`; desde el 4 dic, con el merge sin pedir permiso cada vez (decisión 123). Es la «mejora posterior a la fase 13» que Raúl dejó decidida el 30 nov (decisión 77). El número 14 no se reutiliza (esa fase se fusionó en la 13). Nombre, orden y herramientas, decididos por Raúl el 2 dic (decisiones 106 a 108).

Reglas de la fase: sin cambios de comportamiento para el usuario ni del contrato OpenAPI (si algo exige cambiarlos, se pregunta antes); solo herramientas gratuitas; nada de secretos en el repo; no se tocan las tareas programadas («Encargos de SocialHub» y «Publicar con Chrome (SocialHub)»); PostgreSQL 19 no se toca (necesita `pg_upgrade` y decisión de Raúl); **no se impone el umbral del 75 % de PIT sin su OK.** Una rama y una PR por bloque, commit y push tras cada paso que funcione, nunca force push; los merges los hace la sesión principal, solo con la CI en verde y sin pedir permiso cada vez (decisión 123); `revisor` (Opus) antes de cada merge.

## Punto de partida (medido el 2 dic 2026, `main` en `2c9c156`)

**Arquitectura**
- 20 reglas de ArchUnit en `ModularityTest` (más jMolecules y `verify()` de Modulith), todas para todos los módulos y sin lista de excepciones; cada una tiene su sonda en `ArchitectureProbesTest`. El último `Backend` en verde de `main` es el de la PR #98.
- 18 módulos más `api` (abierto), todos con su `@ApplicationModule` y `allowedDependencies`.
- **Fugas conocidas (nº 16):** 8 puertos primarios exponen tipos anidados de puertos secundarios: `InstagramConnection` (`InstagramAccountRepository.Account`), `PubloraConnection` (`PubloraAccountRepository.Account`, `PubloraGateway.Connection`), `PublishingQueries` (`MetricsRepository.Metrics`), `PublicationQuality` (`QualityRepository.ReviewIssue`), `EditorialMemory` (`EditorialMemoryRepository.Rejection` y `.Correction`) y `ExternalCalendar` (`ExternalCalendarRepository.Item` y `.State`). Hay más de 30 tipos anidados en puertos secundarios que se usan fuera de su puerto (los más repetidos: `ExternalCalendarRepository.Item`, 9 usos; `PubloraAccountRepository.Account`, 8; `MetaOAuthGateway.PageAccount`, 7; `InstagramAccountRepository.Account`, 7).
- **Hueco probable en `controladoresFinos` (a confirmar con una sonda):** `PubloraController` e `InstagramController` importan los puertos secundarios `PubloraAccountRepository` e `InstagramAccountRepository` y la regla no salta. Hipótesis: la regla mira la anotación `@SecondaryPort` de la interfaz externa y no ve sus tipos anidados.

**Pruebas (PIT, solo unitarias; pasada semanal del 23 nov, 5806 mutantes)**
- Total **38 %** (2192 muertos). Por módulo: drive 0 %, armory 0 %, backup 7 %, promotion 12 %, operations 25 %, tools 26 %, **publishing 26 %** (2486 mutantes), production 30 %, launcher 34 %, ai 42 %, platform 47 %, pieces 60 %, updates 72 %, factory 79 %, demo 91 %, settings 95 %. La primera medición (fase 12) fue del 26 %.
- Clases de negocio con más mutantes vivos: `PublishingEngine` (255 de 318), `InstagramRoute` (108 de 108), `ProductionService` (102 de 102), `PublishingQueriesService` (84 de 89), `PublishingService` (80 de 94), `Task` (80 de 183), `PromotionQueriesService` (79 de 86), `InstagramOAuthService` (70 de 70), `PromotionService` (61 de 64), `PublishJob` (56 de 65), `QualityService` (48 de 48), `TaskEngine` (39 de 39).
- **La pasada semanal del 30 nov se canceló a las 2 h** (límite del trabajo) con decenas de *minions* en `TIMED_OUT`, igual que en la fase 12 (la del 23 nov tardó 54 min). No hay medición semanal más reciente que la del 23 nov, que no incluye lo de los bloques 4 a 8 de la fase 13.
- **`InstagramRouteTest` es inestable:** 5 fallos (y una prueba de 30 s) en el `Backend` de `main` tras la PR #94; 3 de las 12 últimas ejecuciones del backend fallaron. Hipótesis, sin comprobar: las mismas esperas reales explican la prueba inestable y los `TIMED_OUT` de PIT.
- Ojo: un 0 % puede ser «solo lo cubren las pruebas de integración», que PIT no cuenta con el perfil `-Ppit-unitarias`.

**Código**
- 658 clases de producción y 161 de prueba en el backend. Las más grandes: `PieceGenerator` (961 líneas), `PublishingEngine` (849), `Task` (570), `InstagramRoute` (544), `SvgTemplateRenderer` (467), `ProductionService` (465), `FactoryRecommendations` (459). Frontal: `PublicationEditor.tsx` (619) y `Factory.tsx` (611).
- No hay ninguna herramienta de duplicados, código muerto, análisis estático ni cobertura, ni linter en el frontal. Hoy no hay cifras de duplicación ni de código muerto.

**Actualizaciones**
- Acciones de GitHub en v4: `checkout` (12 usos), `upload-artifact` (9), `setup-node` (6), `setup-java` (6). Últimas versiones (páginas de releases, sin año en la fecha): `checkout` v7.0.1, `setup-java` v6.1.0, `setup-node` v7.1.0 y `upload-artifact` v7.0.2. No hay `dependabot.yml`.

## Pirámide de pruebas (medida el 2 dic 2026, clasificación aproximada por anotaciones)

- Backend: **587 pruebas unitarias puras** en 85 clases (69 %) y **269 con Spring o PostgreSQL** en 49 clases (31 %). Frontal (Vitest): 210. e2e con Playwright: 28 en 12 archivos.
- La forma global es razonable (unas 800 unitarias, unas 270 de integración, 28 de extremo a extremo), pero **está invertida en la lógica más importante**: la publicación (`PublishingEngine`, `InstagramRoute`, `PubloraRoute`) y parte de producción solo se prueban con Spring y PostgreSQL (1627 de los 2486 mutantes de `publishing` no los ejecuta ninguna prueba unitaria). El módulo `flows` tiene 62 pruebas con Spring y una unitaria.
- Consecuencia (decisiones 111 y 112): el bloque 3 corrige esa inversión escribiendo pruebas unitarias para esa lógica.

## Bloques (una rama y una PR por bloque)

| # | Bloque | Rama | Qué incluye |
|---|---|---|---|
| 1 | Medición fiable | `fase-15-medicion` | Diagnosticar y arreglar los `TIMED_OUT` de la pasada semanal. Estabilizar `InstagramRouteTest` sin cambiar el comportamiento. PIT incremental (historial con la caché de Actions) y, si no basta, la pasada partida por módulos. Que `resumen-mutacion.py` separe «sin cobertura» de «sobrevive». JaCoCo solo informativo, sin umbral. **Medición base fresca por módulo**, anotada en este documento. **HECHO el 3 dic 2026 (PR #104, `main` en `1127bee`; decisiones 106 a 119): pasada semanal por módulo (trabajo `preparar`, matriz de 17 módulos con 6 en paralelo y 4 hilos, trabajo `resumen`), `-Dpit.threads`, exclusiones de `pieces`, `PitUnitProfileGuardTest`, `InstagramRouteTest` sin carrera, JaCoCo informativo (perfil `cobertura`), `resumen-mutacion.py` con varios archivos y medición base (abajo)** |
| 2 | Arquitectura (**HECHO el 3 dic 2026**: 2a PR #105 (`ce36260`) y 2b PR #106 (`4279978`); decisiones 120 y 121) | `fase-15-arquitectura` | 2a: **sonda primero** que demuestre el hueco de `controladoresFinos` con tipos anidados; regla nueva sobre tipos anidados de puertos secundarios (sin lista de excepciones); sacar al dominio los tipos de los 8 puertos primarios y después el resto. 2b: barrido de otras fugas entre capas y módulos que `ModularityTest` no pille (adaptadores de entrada que importan dominio, tipos de dominio de un módulo usados por otros, `api`…); cada regla nueva con su sonda. **Va en dos PR** (decisión 115): `fase-15-arquitectura-tipos` (2a) y `fase-15-arquitectura-fugas` (2b) |
| 3 | Calidad de las pruebas (**3a estados hecho, PR #107, merge `d4b1fe7`**; **3b-1 motor de publicación hecho, PR #108, merge `b04a8fd`**; **3b-2 vías y servicio hecho, PR #109, merge `45b8652`**; **3c encargos y urgencia hecho, PR #110, merge `55106c6`**; **3d márgenes y `PromotionService` hecho, PR #111, merge `289f91f`**; **3e clases que deciden con el margen hecho, PR #112, merge `a2ccc32`**; ver «Bloque 3a», «Bloque 3b», «Bloque 3b-2», «Bloque 3c», «Bloque 3d» y «Bloque 3e») | `fase-15-pruebas-*` (varias PR) | Por orden de negocio: estados (`Task`, `Publication`, `PublicationOutcome`), publicación (`PublishingEngine`, `PublishJob`, `PublishingService`, `InstagramRoute`, `PubloraRoute`), encargos y urgencia (`ProductionService`, `TaskEngine`, `AiAutoOrders`), márgenes (se localiza dónde viven y se prueban) y `PromotionService`. **Enfoque (decisión 111):** PIT solo mide pruebas unitarias sin Spring, así que la lógica de negocio se prueba con **pruebas JUnit puras y réplicas en memoria de los puertos secundarios**; las pruebas con Spring se quedan como red de integración. Si una clase no se deja probar así (`PublishingEngine` e `InstagramRoute` tienen unos 10 colaboradores), se parte antes, adelantando esa parte del bloque 4. Se lee cada mutante vivo y se escribe la prueba que detecta ese fallo, no la que solo pasa por la línea. Los mutantes equivalentes se anotan, no se persiguen. Medición antes y después por módulo. **Sin imponer el 75 %** |
| 4 | Calidad del código (**hecho, PR #113, merge `0bc0a62`**; ver «Bloque 4») | `fase-15-codigo` | Medir con PMD (CPD y reglas de código sin usar) en el backend y knip y jscpd en el frontal, más ESLint con `typescript-eslint` en el frontal; las herramientas solo miden, no entran en el jar. Por mirar: las pruebas dejan carpetas temporales `backend/target/it*` (unos 160 MB cada una, de `InstagramRouteTest`) sin limpiar; se borraron a mano (1,1 GB). Quitar duplicaciones y código muerto y partir las clases grandes solo donde la medida lo justifique, sin cambiar el comportamiento ni el contrato OpenAPI |
| 5 | Actualizaciones y mantenimiento (**hecho, PR #114, merge `36483fc`**; ver «Bloque 5») | `fase-15-actualizaciones` | Subir `checkout`, `setup-java`, `setup-node` y `upload-artifact` (antes, comprobar si algún workflow usa `pull_request_target` o `workflow_run`, que `checkout` v7 bloquea para PR de forks, y leer las notas de `setup-node` v7). Dependabot para acciones, Maven y npm. `npm audit` en la CI del frontal. La CI en verde antes de dar nada por hecho |
| 6 | Cierre (**hecho al mergear esta PR, con las copias al proyecto de Claude justo después**; ver «Cierre») | `fase-15-cierre` | Este documento, `estado.md`, `decisiones.md` y, si cambia algo que Raúl use, `MANUAL.md`; copias al proyecto de Claude (`claude/estado.md`, `claude/decisiones.md` entero, `claude/fase-15.md`) |

Orden: 1, 2, 3, 4, 5 y 6 (decisión 107). El bloque 1 va primero porque sin una medición que termine no se puede saber si las pruebas mejoran; la arquitectura va antes que las pruebas porque mover tipos toca las mismas clases que luego se refuerzan.

## Bloque 1 · Lo hallado

- **`InstagramRouteTest` inestable (causa hallada):** una carrera del propio test. `AiDispatcher.dispatch` escribe el archivo del encargo antes de guardar su fila en la base de datos, y el test consultaba `urgentOf` enseguida; en el Windows lento de la CI aún no existía. Los otros cuatro fallos de la PR #94 eran efecto en cadena. El `revisor` halló una segunda carrera: los ayudantes que listan `para-claude` leían el temporal `.<id>.json.part` mientras se movía (ya había fallado `PublishingEngineTest.metricsOrder`). Arreglado solo en las pruebas, sin tocar producción.
- **Causa del atasco de la pasada semanal de PIT (hallada, 3 dic):** la pasada completa en un solo trabajo no terminaba (cancelada a 120 min, 76 `TIMED_OUT`, `PitError`/`EOFException` del worker). El módulo culpable es `pieces`. Cuatro clases parecían arrancar FFmpeg real, pero solo `PieceGeneratorTest` (una prueba de 20 s) y `PieceScenesTest` lo hacen (`SharedFfmpeg`); `PieceTemplatesTest` y `PieceBackgroundsTest` usan un FFmpeg falso (mock) y Batik. Además, la fase 13 había dejado 9 clases pesadas sin excluir; `PitUnitProfileGuardTest` (sin Spring, fuera de PIT) falla nombrando la clase si una prueba pesada nueva no está excluida.
- **Reparto por módulo (PR #104, decisión 116):** un trabajo por módulo en paralelo (matriz de 17 módulos, 4 hilos, 90 min por módulo, `fail-fast: false`) y un trabajo `resumen` que fusiona los informes (artefacto `informe-mutacion-semanal`). `resumen-mutacion.py` acepta varios `mutations.xml` y salta los vacíos con aviso. Hilos configurables con `-Dpit.threads` (por defecto 2). Con `pieces` acotado, 16 módulos acaban en 1–3 min y `pieces` en 10–13 min. **La descarga de Maven no fue un fallo puntual:** en 2 de las 4 pasadas por módulo falló un módulo (`tools`, luego `operations`) por `429 Too Many Requests` al bajar `spring-boot-starter-parent`, por lanzar 17 trabajos a la vez con la caché fría (la del lunes casi siempre estará fría). Arreglo (revisión del `revisor`, commits `6f94e81` y `1e9b250`, decisión 119): trabajo previo `preparar` que rellena la caché de Maven y publica la lista de módulos, matriz con `needs: preparar` y `max-parallel: 6`, y `resumen` avisa «Módulos sin informe: …».
- **Exclusiones de `pieces` (Raúl, 3 dic, decisión 117):** se excluyen de PIT `PieceGeneratorTest` y `PieceScenesTest` (FFmpeg real, integración lenta) y vuelven a PIT `PieceTemplatesTest` y `PieceBackgroundsTest`. Medido en local, `pieces` termina en unos 13 min y pasa de 29 % a 42 % (584 matados, 397 sobreviven, 422 sin cobertura, 17 `TIMED_OUT`). Verificado en CI: 12 min 45 s con `6ebdeff` y 10 min 15 s con `3602472`.
- **JaCoCo 0.8.16** (última estable de Maven Central, según su `maven-metadata.xml`), solo informativo: perfil `cobertura` (excluye `com/socialhub/api/**`, `*MapperImpl` y `SocialHubApplication`, igual que PIT), segundo trabajo semanal en Linux que no deja de dar informe aunque falle una prueba, y resumen por módulo.
- **El informe de PIT** separa «sin cobertura» (nada lo ejecuta con el perfil unitario) de «sobreviven».
- **CI de las PR (corrección, decisión 118):** las comprobaciones (Backend, Mutación, E2E, Mapa 3D y Mutación semanal, esta por cambio de su propio archivo) sí se lanzan solas con `pull_request`, aunque con retraso. Lo que decía la decisión 114 era erróneo.

### Medición base de PIT (3 dic 2026, commit `e1ebda4`)

Pasada semanal por módulo, solo pruebas unitarias sin Spring. Total: **7057 mutantes, 2183 matados (31 %)**, 728 sobreviven, 4145 sin cobertura, 1 otros. La referencia del 23 nov (un solo trabajo y otro conjunto de pruebas: 5806 mutantes, 38 %) **no es comparable**.

| Módulo | Matados | Sobreviven | Sin cobertura | Total | % |
|---|---|---|---|---|---|
| armory | 0 | 0 | 14 | 14 | 0 % |
| demo | 0 | 0 | 97 | 97 | 0 % |
| operations | 0 | 0 | 28 | 28 | 0 % |
| promotion | 11 | 4 | 251 | 266 | 4 % |
| backup | 8 | 0 | 108 | 116 | 7 % |
| platform | 106 | 47 | 267 | 420 | 25 % |
| publishing | 767 | 219 | 1854 | 2840 | 27 % |
| pieces (4 pruebas excluidas) | 404 | 285 | 714 | 1404 | 29 % |
| production | 117 | 50 | 225 | 392 | 30 % |
| drive | 12 | 1 | 27 | 40 | 30 % |
| launcher | 35 | 6 | 73 | 114 | 31 % |
| tools | 21 | 7 | 31 | 59 | 36 % |
| ai | 290 | 57 | 290 | 637 | 46 % |
| settings | 19 | 1 | 21 | 41 | 46 % |
| brandkit | 203 | 24 | 90 | 317 | 64 % |
| factory | 154 | 25 | 43 | 222 | 69 % |
| updates | 36 | 2 | 12 | 50 | 72 % |

Nota: la fila de `pieces` no suma (404 + 285 + 714 = 1403 de 1404) porque hay 1 mutante en «otros»; también está en el total (7057 = 2183 + 728 + 4145 + 1). La tabla muestra la pasada `e1ebda4`, con 4 pruebas excluidas. Con las dos pruebas reincorporadas (decisión 117), `pieces` medido en local da 584 / 397 / 422 / 1404 (42 %); esa es la cifra de partida para el bloque 3 en `pieces`.

Lo más pesado es «sin cobertura» en lógica de negocio: `PublishingEngine` 295, `InstagramRoute` 130, `PublishingService` 116, `ProductionService` 105, `PromotionService` 64 y `PublishJob` 40. Es la pirámide invertida de la decisión 112. No se impone el umbral del 75 %. La cifra de `pieces` cambiará con la decisión 117 (en local, 42 %).

## Bloque 2a · Lo hallado

- **Sonda en rojo primero:** `NestedTypeController` (un controlador que solo toca `Puerto.Tipo`) demostró que `controladoresFinos` no lo veía; la regla solo miraba la anotación del tipo, no el tipo que lo contiene. En el código real solo saltaban `InstagramController` y `PubloraController`.
- **Inventario:** 61 puertos secundarios, 21 con tipos anidados, 43 tipos en total (la sospecha era «30 y pico»).
- **Regla nueva `puertosSecundariosSinTiposAnidados`**, sin excepciones; con `allowEmptyShould(true)` porque ya no queda ninguno. La sonda `NestedProbeGateway` demuestra que muerde.
- **Los 43 tipos pasan a primer nivel** (más `TemplateChecker.Result`, que el `revisor` halló sin anotación: 44), en el paquete de su puerto, con nombre propio (lista y motivo en la decisión 120). Los puertos de la raíz de un módulo (`ApprovedTemplates`, `TaskExecutor`, `PromotionSavedHook`) dejan sus tipos en la raíz, porque otro módulo los implementa.
- **Sin cambio de comportamiento ni de contrato.** Único efecto visible: el nombre de clase de tres excepciones en los registros.
- Comprobado en local: `ModularityTest` (20 reglas), `ArchitectureProbesTest` (16 sondas), `PitUnitProfileGuardTest` y pruebas de kit de marca y publicación; la batería completa, en la CI de la PR #105.

## Bloque 2b · Lo hallado

- **Medición antes que reglas:** un test provisional midió 12 reglas candidatas. Ocho entran (decisión 121); el resto se descartan con motivo (diseño del proyecto o API pública permitida).
- **Fuga real:** solo una, `TemplateChecker` sin `@SecondaryPort`; ahora la lleva. Las otras siete reglas encontraron 0 fugas y quedan como guardas.
- **Lo que enseñó la revisión:** mover `PiecesTemplateChecker` y `PiecesTemplatePreviewer` a `adapter.out` rompía la regla hexagonal de jMolecules (un adaptador secundario no puede llamar al puerto primario de otro módulo) y dejaba un paquete sin clasificar. Se devolvieron a `application`, la regla 2 se reformuló (`adapter.out` o `application`) y se añadió la regla `paquetesConPackageInfo`.
- **Pregunta para Raúl, no bloqueante:** 18 clases de `application` implementan puertos de la raíz de un módulo (`AiTypeHandler`, `TaskExecutor`…): son puntos de extensión, no adaptadores. Se dejan como están (decisión 121); si prefiere otro reparto, es un bloque aparte.
- Comprobado en local: `ModularityTest` (28 reglas y 3 pruebas), `ArchitectureProbesTest` (24 sondas) y pruebas de kit de marca; la batería completa, en la CI.

## Bloque 3a · Lo hallado

Rama `fase-15-pruebas-estados`. Solo JUnit puro: las tres clases son dominio y no necesitan réplicas de puertos. Medido con PIT por clase (decisión 122), perfil `pit-unitarias`, en local, antes y después.

| Clase | Antes (matados / sobreviven / sin cobertura) | Después |
|---|---|---|
| `Task` | 104 / 45 / 39 (55 %) | 188 / 0 / 0 (100 %, tras la revisión) |
| `Publication` | 54 / 8 / 25 (62 %) | 87 / 0 / 0 (100 %) |
| `PublicationOutcome` | 43 / 18 / 7 (63 %) | 68 / 0 / 0 (100 %) |
| Otras clases que cubre el mismo patrón (`TaskCommandType`, `TaskCounts`, `TaskStatus`, `PublicationStatus`, `PublicationSound`, `PublicationFile`) | 26 / 5 / 5 | 35 / 1 / 0 |

- **Pruebas nuevas:** `TaskTest` pasa de 21 a 63, `PublicationTest` de 16 a 35, `PublicationOutcomeTest` de 9 a 22, y una prueba más en `PublicationSoundTest` y otra en `PublicationFileTest`. Ninguna usa Spring ni PostgreSQL.
- **Qué comprueban:** la matriz completa de órdenes permitidas por estado (con el conjunto exacto), el texto de motivo e historial de cada orden, la cola y el reintento automático, el ciclo de los encargos a Claude, el avance por pasos, los textos propios y los de Claude en `Publication`, las confirmaciones y el alta, y cada ramal de razón y consejo en `PublicationOutcome` con sus márgenes exactos (10 y 15 minutos).
- **Sin cambios en el código de producción**, y ninguna clase hubo que partir.
- **Mutante que queda (1), equivalente:** `PublicationFile.mimeType` (`dot < sep` por `<=`): un punto y una barra nunca están en la misma posición, y el caso de «ninguno» (-1 y -1) ya lo corta `dot < 0`. El otro que quedaba (`<` por `<=` en el rango de un paso de `Task.advance`) lo mató una prueba añadida tras la revisión: un paso fallido no pasa a pendiente.
- **Lo que enseñó la revisión:** `Publication.replaceWithAiTexts` comprueba `requireEditable()` antes de guardar el texto de Raúl; si alguien quitara esa comprobación, el texto quedaría guardado a medias antes de que `setTexts` rechazase el cambio. La prueba `aRefusedReplacementLeavesNoTraceOfRaulsText` lo vigila. Y una rareza que no pide cambio ahora: `confirmPublished` y `publishedDespiteCancel` guardan un `externalId` en blanco, no nulo, si llega en blanco; hoy nadie lo lee fuera de la persistencia (las vías usan `PublishJob.getExternalId()`).

## Bloque 3b · Lo hallado

Rama `fase-15-pruebas-publicacion`. Primera entrega (3b-1): `PublishJob` (dominio) y `PublishingEngine` (aplicación). Quedan para entregas siguientes de 3b las vías (`InstagramRoute`, `PubloraRoute`) y `PublishingService`. Medido con PIT por clase (decisión 122), perfil `pit-unitarias`, en local.

| Clase | Antes (matados / sobreviven / sin cobertura) | Después |
|---|---|---|
| `PublishingEngine` | 71 / 13 / 295 (19 %) | 375 / 3 / 1 (99 %; 7 de los matados lo son por tiempo agotado: bucles de `advance`) |
| `PublishJob` | unos 40 de 65 sin cobertura | 65 / 0 / 0 (100 %) |

- **Pruebas nuevas, todas JUnit puro (116 en total):** `PublishJobTest` (23), `PublishingEngineRoutesTest` (47: arranque, orden de vías, retenidas, reintento frente a «a mano», LEEME, parada, resultados) y `PublishingEngineClockTest` (46: cada vuelta del reloj, esperas, comprobación, API oficial al corte y a la hora). Ninguna usa Spring ni PostgreSQL; `PublishingEngineTest` (con Spring) se queda como red de integración.
- **Apoyo común:** `EngineHarness` reúne las réplicas en memoria de los puertos (trabajos, publicaciones, ficheros, encargos a Claude), un reloj que se mueve a mano y una vía programable. El repositorio de trabajos **copia al guardar y al leer**, como una base de datos: sin eso, quitar un `save` no se notaba porque el motor y la prueba compartían el mismo objeto (así sobrevivían unos 12 mutantes «quitar el guardado»). El de publicaciones **no** copia (`Publication` no se puede duplicar sin tocar producción): sus guardados se comprueban con el contador y los eventos, no con una lectura aparte; si un `save` se hiciera antes de fijar el aviso, esas pruebas no lo verían.
- **Sin cambios en el código de producción.** `PublishingEngine` se pudo probar entero sin partirlo: sus diez colaboradores caben en réplicas pequeñas.
- **Mutantes que quedan (4: 3 vivos y 1 sin cobertura), todos equivalentes o inalcanzables:**
  - `taskCancelled`: el filtro `open() && taskId.equals(…)` es redundante, porque `routeFailed` vuelve a comprobar la tarea y un trabajo cerrado ya no tiene tarea.
  - `job.resume(now)` al reintentar una retenida: `trying` fija los mismos campos justo después.
  - Mensaje de la excepción de una vía sin texto (`getMessage() == null`): el texto de `NotYet` solo se usa para avanzar, no se guarda.
  - `Publication.moveTo(PUBLISHING)` en `failedAtTime`: rama inalcanzable, porque al publicar la API oficial la publicación ya pasó a «publicando». Es una defensa sobrante; candidata a limpiar en el bloque 4 si Raúl quiere.
- **Lo que enseñó:** los mutantes «quitar un `save`» o «quitar un aviso a la pantalla» se matan comprobando lo guardado y los eventos, no el estado en memoria. La urgencia que el motor calcula si el encargo no la trae depende de las pasadas de Claude (15:30 solo recoge lo urgente; la completa es a las 20:30): dos pruebas la fijan con horas reales.

## Bloque 3b-2 · Lo hallado

Rama `fase-15-pruebas-vias`. Segunda entrega de 3b: las dos vías de publicación (`PubloraRoute`, `InstagramRoute`) y `PublishingService`. Medido con PIT por clase (decisión 122), perfil `pit-unitarias`, en local. Antes de empezar, un commit aparte alinea la documentación con el `pom.xml`: Spring Boot 4.2.0 (decisión 102), en `CLAUDE.md` y `backend/README.md`.

| Clase | Antes (matados / sin cobertura) | Después |
|---|---|---|
| `PubloraRoute` | 2 / 50 de 52 | 52 / 0 (100 %) |
| `PublishingService` | 0 / 116 | 116 / 0 (100 %; 1 de los matados lo es por tiempo agotado) |
| `InstagramRoute` | 0 / 130 | 129 / 1 (99 %) |

- **Pruebas nuevas, todas JUnit puro (148 en total):** `PubloraRouteUnitTest` (30), `PublishingServiceUnitTest` (59) e `InstagramRouteUnitTest` (59). Ninguna usa Spring ni PostgreSQL; `PubloraRouteTest`, `InstagramRouteTest` y `PublishingModuleTest` (con Spring) se quedan como red de integración. Los nombres no están en `excludedTestClasses`, así que PIT los cuenta.
- **Sin cambios en el código de producción.** Las vías y el servicio se probaron enteros con réplicas pequeñas: un Publora y un Meta de mentira que anotan lo que se les pide y responden lo que la prueba les dice, un alojamiento público de imágenes, y simulacros de `Secrets`, `PromotionQueries`, `AiOrders` y las credenciales.
- **Lo cubierto, por lo que importa a Raúl:**
  - `PubloraRoute`: márgenes por red, límites de 25 MB y 150 MB (con ficheros de ese tamaño en un directorio temporal: en Linux y macOS son dispersos y no ocupan disco; en NTFS sí reservan el espacio mientras dura la prueba), clave de idempotencia, ajustes de cada red, estados al comprobar y desprogramar.
  - `PublishingService`: ids y sufijos de las publicaciones, invalidación de la revisión de calidad al editar, orden «comprobar → parar → arrancar» al reprogramar, ficheros y carpetas permitidas (incluido un enlace simbólico que sale de ellas), textos propuestos por Claude (conservar, sustituir, recuperar el anterior) y los eventos que escucha.
  - `InstagramRoute`: reglas de ficheros por tipo (reel, carrusel de 2 a 20, historia, publicación), enlaces públicos en el corte previo, liberación de las imágenes si falla algo o se deshace la transacción, cuota diaria, cada tipo de contenedor, el sondeo de Meta (en proceso, error, caducado, tiempo agotado, interrupción), el error al publicar que deja duda y el sonido del reel (coincidencia por título y artista, reintento sin sonido, aviso para elegirlo a mano).
- **Contrato de la réplica de ficheros corregido:** `EngineHarness.InMemoryFiles.add` devolvía siempre «añadido»; ahora devuelve «no» si la ruta ya está, como el puerto real. Sin eso, dos pruebas de `PublishingService` fallaban porque la réplica no cumplía el contrato del puerto.
- **Mutante que queda (1), equivalente:** `InstagramRoute.publicUrls` devuelve un mapa vacío cuando no hay imágenes; ese mapa solo se consulta para imágenes, así que devolver otro vacío no cambia nada.
- **Lo que enseñó:** en la primera medición de `InstagramRoute` sobrevivían 5 mutantes reales: el identificador del contenedor publicado en historias, publicaciones sueltas y reel con sonido (las pruebas miraban los parámetros enviados, no lo que se publicaba) y el filtro del artista (con dos títulos iguales el resultado ya salía sin sonido por «más de una coincidencia», y ocultaba que el artista no se miraba). Se matan comprobando el contenedor publicado y con un único título válido de otro artista.

## Bloque 3c · Lo hallado

Rama `fase-15-pruebas-encargos`. Encargos y urgencia: `TaskEngine`, `ProductionService` y `AiAutoOrders`. Medido con PIT por clase (decisión 122), perfil `pit-unitarias`, en local. Quedan para después los márgenes (se localiza dónde viven) y `PromotionService`.

| Clase | Antes (matados / sobreviven / sin cobertura) | Después |
|---|---|---|
| `TaskEngine` | 0 / 0 / 39 | 39 / 0 / 0 (100 %) |
| `ProductionService` | 0 / 0 / 105 | 105 / 0 / 0 (100 %) |
| `AiAutoOrders` | 81 / 10 / 5 | 92 / 4 / 0 (96 %; los 4 son equivalentes) |

- **Pruebas nuevas, todas JUnit puro (123 en total):** `TaskEngineUnitTest` (27), `ProductionServiceUnitTest` (54) y `AiAutoOrdersUnitTest` (42). Ninguna usa Spring ni PostgreSQL; `TaskEngineTest` y `ProductionModuleTest` (con Spring) se quedan como red de integración; `AiAutoOrdersTest` (JUnit con Mockito, sin Spring, por eso su «antes» ya era 81/10/5) se queda también.
- **Sin cambios en el código de producción.**
- **`TaskEngine`:** servicio simulado con Mockito y ejecutores programables en hilos virtuales de verdad, con esperas acotadas (`CountDownLatch` y comprobaciones con límite de 5 s, sin librerías nuevas). Cubre el arranque (recuperar una sola vez), el hueco libre, los cinco finales de una tarea (resultado, carpeta que falta, pausa, tiempo agotado, error), que un ejecutor que ignora la interrupción tampoco guarda su resultado, y la limpieza de lo que está en marcha. Con SocialHub parado (`AppModeHolder.halt`) no hace nada.
- **`ProductionService`:** réplicas en memoria de tareas y estaciones que, como el adaptador de verdad, guardan una copia (y devuelven otra en cada lectura) y limpian los avisos pendientes al guardar. Se comprueba lo guardado (la copia, no la referencia viva) y los eventos en orden (avisos de la tarea y después «la fábrica cambió»), no el estado compartido en memoria. Cubre las órdenes, qué sale como urgente (reintentar, relanzar y reabrir a mano; el reintento solo de SocialHub no), el paso del simulador, la creación y el bloqueo por dependencias, los encargos a Claude (cola, bloqueados por carpeta, cobertura, reintentos, respuesta de Raúl) y los métodos del motor.
- **`AiAutoOrders`:** reloj fijo en hora de España (el 7 de diciembre de 2026 es lunes) y registro en memoria de lo ya pedido. Cubre qué semana toca para el balance y para las propuestas (con los límites del lunes a las 9:00 y a las 18:00), la cadencia, el hueco que queda tras la recogida de Claude (también en el borde exacto), la primera semana y su ventana ampliada, la semana en curso de una promoción vigente, el registro de lo ya cubierto, el spec por lotes (un lote que falla no frena a los demás) y que cada encargo se crea y se registra dentro de una transacción que se deshace si falla.
- **Mutantes que quedan (4), todos equivalentes:**
  - `cadenceSlots` con cadencia nula devuelve una lista vacía: la lista que ya llevaba estaba vacía.
  - `firstWeek` con la semana base vacía devuelve otro vacío.
  - Los dos filtros «`!d.isBefore(week)`» de `requestCurrentWeek` y `requestWeek`: una ventana registrada antes de esa semana, aunque se contara, no cambia desde qué día se pide (el inicio resultante queda siempre en o antes de la fecha que ya se usaba).
- **Lo que enseñó:** los mutantes que sobrevivieron al principio, en las clases de `ProductionService`, eran de orden: dos encargos con la misma fecha de creación se desempatan por identificador, y una prueba con los identificadores ya en orden alfabético no lo ve. Se mata metiendo primero el identificador que debería quedar después. Y en Mockito, `when(mock.método(...))` ejecuta la respuesta anterior con argumentos vacíos: al volver a preparar un simulacro se usa `doAnswer(...).when(...)`.

## Bloque 3d · Lo hallado

Rama `fase-15-pruebas-margenes`. Los márgenes y `PromotionService`. Medido con PIT por clase (decisión 122), perfil `pit-unitarias`, en local.

**Dónde viven los márgenes:** el valor y su regla (por defecto, límites, TikTok aparte) están solo en `settings/application/PublishSettingsService.java` (interfaz `settings/PublishSettings`: `minMarginFor(red)`, `minMargin()`, `view()`, `update(...)`). Pero varias clases **deciden con ese margen**, y esas son las que importan para «nunca publicar al instante»: `PublerRoute` (`schedule` y `limit`), `PublerScheduleHandler` (`deadline` y `obsolete`), `WeeklyProposalsHandler` (descarta los huecos dentro del margen), `PublishingQueriesService` y `PublicationInsights`. `PublishingService`, `InstagramRoute`, `PubloraRoute`, `PublishingEngine` y `AiAutoOrders` ya se midieron en 3a a 3c. Las otras cinco se midieron en 3d (tabla de abajo) y se prueban en el 3e.

| Clase | Antes (matados / sobreviven / sin cobertura) | Después |
|---|---|---|
| `PublishSettingsService` | 19 / 1 / 0 | 20 / 0 / 0 (100 %) |
| `PromotionService` | 0 / 0 / 64 | 63 / 1 / 0 (98 %; el que queda es equivalente) |

**Medición para el 3e (clases que deciden con el margen, sin tocarlas todavía; matados / sobreviven / sin cobertura):** `PublerRoute` 16 / 1 / 1; `PublerScheduleHandler` 35 / 5 / 8; `WeeklyProposalsHandler` 42 / 10 / 5; `PublishingQueriesService` 1 / 7 / 104; `PublicationInsights` 0 / 0 / 44 (su `PublicationInsightsTest` no cuenta en PIT unitario). Las dos últimas son las que más huecos tienen.

- **`PublishSettingsService`:** ya tenía `PublishSettingsServiceTest` (JUnit puro). El único superviviente era el aviso a la pantalla (`FactoryChanged("settings")`), que el simulacro de Mockito no comprobaba: ahora el aviso se recoge y se comprueba que sale una vez al guardar y ninguna al rechazar (1 prueba nueva).
- **`PromotionServiceUnitTest` (32 pruebas, JUnit puro, sin Spring):** réplicas en memoria de los puertos (`PromotionRepository`, `FolderRepository`, `IdentityRepository`, `DecisionRepository`, `FolderMaker`, `PublicShareMemo`); las consultas (`PromotionQueries`) leen lo guardado en el momento de preguntar, así se comprueba el orden «guardar y luego devolver». Cubre el alta y la edición de marcas (color obligatorio, identificador con sufijo si se repite, marca de ejemplo del modo, kit y marca de ejemplo conservados), las promociones (validaciones y su orden, activación de las ya empezadas con los límites del primer y último día), los papeles de carpeta (rutas completas, limpieza, errores), la creación de carpetas con raíz y sin ella (orden de creación, subcarpetas de encargos, fallos parciales que guardan y avisan igualmente), la marca de carpeta pública compartida, la identidad y las decisiones editoriales.
- **Sin cambios en el código de producción.**
- **Mutante que queda (1), equivalente:** `current.clear()` en `createBrandFolders`: con raíz, los 7 papeles se vuelven a escribir uno por uno, así que vaciar antes el mapa no cambia el resultado.

## Bloque 3e · Lo hallado

Rama `fase-15-pruebas-margen-clases`. Las cinco clases que **deciden con el margen mínimo de publicación** (las que impiden publicar al instante). Medido con PIT por clase (decisión 122), perfil `pit-unitarias`, en local, una clase por ejecución.

| Clase | Antes (matados / sobreviven / sin cobertura) | Después | Pruebas |
|---|---|---|---|
| `PublicationInsights` | 0 / 0 / 44 | 43 / 1 / 0 | `PublicationInsightsUnitTest` (24, nueva) |
| `PublishingQueriesService` | 1 / 7 / 104 | 112 / 0 / 0 (100 %) | `PublishingQueriesServiceUnitTest` (32, nueva) |
| `WeeklyProposalsHandler` | 42 / 10 / 5 | 55 / 2 / 0 | `WeeklyProposalsHandlerTest` (23, ampliada) |
| `PublerScheduleHandler` | 35 / 5 / 8 | 48 / 0 / 0 (100 %) | `PublerRouteTest` (40, ampliada) |
| `PublerRoute` | 16 / 1 / 1 | 18 / 0 / 0 (100 %) | `PublerRouteTest` (40, ampliada) |

- **`PublicationInsights` y `PublishingQueriesService`:** pruebas JUnit puras. `PublicationInsightsUnitTest` usa las réplicas de `EngineHarness` (reloj, trabajos y publicaciones); `PublishingQueriesServiceUnitTest` usa las suyas (`Publications`, `Files`, `Metrics`) y simula `PublicationInsights`, `PubloraService`, `PromotionQueries` y la vía. Cubren el margen en su límite (justo en el margen, un minuto antes y después; margen aparte de TikTok), los motivos de «mover» una publicación (solapes a 30 minutos, otra red, otra marca, cancelada), la caché de 2 s (1999 ms sirve lo guardado, 2000 ms recalcula, reloj hacia atrás, aviso `FactoryChanged`), la consulta del calendario de fuera (solo lo ya vencido o publicado, también una publicada con hora futura), la propuesta de nueva fecha (siguiente cuarto de hora, cambio de día, fin de la promoción, zona horaria) y las alertas de publicación (trabajos manuales o fallidos, avisos y solapes).
- **`WeeklyProposalsHandler`:** (el descarte de los huecos dentro del margen ya estaba probado) el inicio de la ventana por el tercer dato, los datos de entrada con y sin `planned_outside_socialhub`, exactamente el máximo de propuestas, el título de 200 y 201 caracteres, los recortes de tipo y nota, y el resumen de Claude.
- **`PublerScheduleHandler` y `PublerRoute`:** el resultado de Claude solo vale si dice que quedó programada y con una hora ISO dentro de **un minuto exacto** de la pedida (60 s vale, 61 s no, en los dos sentidos); `publer_id` y `url` en blanco llegan como `null` al motor; el encargo queda obsoleto justo en `hora − margen` (31 min vale, 30 min no); lo que ve Claude (con y sin texto o hashtags, sin la nota interna); la vía avisa de «menos de 8 h» o del margen exacto según cuál sea el límite.
- **Sin cambios en el código de producción.**
- **Mutantes que quedan (3), equivalentes:** en `PublicationInsights` (1, línea 125): devolver un mapa vacío inmutable en vez del mapa vacío propio cuando no hay publicaciones que consultar; nadie lo modifica después. En `WeeklyProposalsHandler` (2, líneas 205 y 207): recortes de longitud que no cambian el resultado porque el valor ya cabe.
- **Lo que enseñó:** una réplica en memoria tiene que **copiarse al guardar y al leer** como el adaptador real; si no, la prueba comprueba la referencia y no lo guardado. Y una `Publication` en `PUBLISHED` exige confirmación, así que el ayudante de la prueba la pone.

## Bloque 4 · Lo hallado

Rama `fase-15-codigo`. Medido en local con las herramientas de la decisión 107, **sin tocar `pom.xml` ni `package.json`** (el plugin de PMD se llamó por línea de comandos; knip, jscpd y ESLint con `typescript-eslint` se ejecutaron con `npx` y desde fuera del repositorio).

| Herramienta | Resultado | Qué se hizo |
|---|---|---|
| CPD (backend, 100 tokens) | 7 duplicaciones: 4 entre `HttpInstagramGateway`, `HttpMetaOAuthGateway` y `HttpPubloraGateway` (enviar, leer y clasificar el error de una llamada HTTP) y 3 dentro de `PromoSpec` (listas de parámetros de los constructores de compatibilidad) | Nada. Lo duplicado entre los gateways de Instagram y del inicio de sesión de Meta es el envío y la lectura de la respuesta (`send`, `parse`, `text`); lo que cambia es `check()` (Instagram convierte un 401 o el código 190 en clave inválida y el inicio de sesión de Meta clasifica por el texto), y Publora no clasifica el error. No se unifica porque es una zona delicada y ahorra pocas líneas; los constructores de `PromoSpec` repiten una firma, no lógica |
| PMD (reglas por defecto de Maven) | 59 avisos: 4 de código sin usar, 28 de nombres completos innecesarios (`java.util.List` con el `import` hecho), 13 `catch` vacíos, 5 paréntesis de más, el resto de estilo (permisos en octal, la IP local, un `if` vacío) | Se quitó lo que no se usaba: la variable `images` de `QualityChecker`, el `import` de `Duration` de `WeeklyProposalsHandler` y el parámetro `now` de `PublicationMetrics.failed` y de `PublishingEngine.writeManual`. Los demás son estilo o intencionados (los `catch` vacíos ignoran un fallo sin importancia y el `if` vacío de `Task` documenta un caso con un comentario) |
| knip (frontal) | 25 exportaciones, 1 tipo (`HelpStep`) y 19 alias de `api/types.ts` que no usa nadie | Se quitó `export` a 22 símbolos que solo usa su propio archivo, y se borró lo que no usaba nadie: `publicationState` y `todayIso` (`World.tsx`), `isDone` y `ARMORY_KIND` (`model.ts`) con sus `import`. Los 19 alias de `api/types.ts` se quedan: ese archivo es el catálogo de alias de los tipos generados |
| jscpd (frontal) | 0,30 % duplicado: 13 líneas entre `Claude.tsx` y `ExternalOperations.tsx` y 24 en el `schema.d.ts` generado | Nada (por debajo de lo que justifica tocar) |
| ESLint + `typescript-eslint` (reglas recomendadas) | 49 archivos, 5 avisos: dos descartes `_id` y `_demo` al desestructurar, dos sentencias de expresión en `World.tsx` y un espacio especial en `identityImport.ts` | Nada: todos son idiomas intencionados (el último busca el BOM) |
| Tamaño de clases | Más grandes: `PieceGenerator` 963 líneas, `PublishingEngine` 849, `Task` 570, `InstagramRoute` 548; en el frontal, `PublicationEditor` 619 y `Factory` 611 | No se parte ninguna: la longitud sola no es una medida de problema, y las dos más críticas (`PublishingEngine`, `InstagramRoute`) ya tienen PIT del 99 % |

- **`backend/target/it` (717 MB en local):** son los directorios de datos temporales de las pruebas de integración (varias clases, no solo `InstagramRouteTest`). Están dentro de `target`, que Git ignora, y `mvn clean` los borra; en la CI cada ejecución parte de una máquina limpia. No se cambia ninguna prueba; se borraron a mano.
- **Comprobado:** `PublishingEngine`, `PublicationMetrics`, `QualityChecker`, `WeeklyProposalsHandler`, `ArchitectureProbesTest` y `ModularityTest` en verde; en el frontal `npm run build` y las 210 pruebas.
- **Sin cambios de comportamiento ni de contrato OpenAPI.**

## Bloque 5 · Lo hallado

Rama `fase-15-actualizaciones`.

- **Antes de subir `checkout`:** ningún workflow usa `pull_request_target` ni `workflow_run` (lo que `checkout` v7 bloquea para las PR de forks), y ninguno usa `registry-url` (lo que cambia en `setup-node` v7: ya no pone un `NODE_AUTH_TOKEN` falso).
- **Versiones (en los 9 workflows):** `actions/checkout` v4 a v7, `actions/setup-java` v4 a v6, `actions/setup-node` v4 a v7 y `actions/upload-artifact` v4 a v7 (más `download-artifact`, abajo). Los cinco pasan a ejecutarse en Node 24 (Node 20 está en desuso en los ejecutores). `setup-node` ya llevaba `cache: npm` explícito donde lo usa, así que no cambia nada con el caché automático.
- **`actions/download-artifact` v4 a v7:** lo usa solo `mutacion-semanal.yml`; su `action.yml` es el mismo que el de v4 salvo que corre en Node 24, y los informes que sube `upload-artifact` v7 (nombres `mutacion-<módulo>`, zip por defecto) los baja igual con `pattern: mutacion-*`. Esa pasada se dispara también en las PR que la tocan, así que se prueba en esta misma PR.
- **`npm audit` en la CI del frontal:** nuevo paso `npm audit --audit-level=high` en `frontend.yml` (solo falla con gravedad alta o crítica). Revisa también las dependencias de desarrollo (vite, vitest…): si se publica un aviso alto en una, las PR del frontal se ponen en rojo aunque no cambien código; es lo buscado. En local da 0 vulnerabilidades.
- **Dependabot (`.github/dependabot.yml`):** acciones, Maven (`/backend`) y npm (`/frontend`, `/frontend/tools/openapi`, `/e2e` y `/scripts/mapa-codigo`), semanal y agrupado: una PR para las acciones, otra para Maven y otra para todas las carpetas npm. Solo propone; cada PR pasa por la CI y por el mismo proceso de revisión y merge.
- **Sin cambios en el código de la aplicación.**

## Cierre · Resultado de la fase

Pasada completa de PIT del 4 dic (CI de la PR #114, perfil `pit-unitarias`, todo el backend):

| | 3 dic (base, `e1ebda4`) | 4 dic (cierre) |
|---|---|---|
| Mutantes | 7057 | 7055 |
| Matados | 2183 (31 %) | 3595 (**51 %**) |
| Sobreviven | 728 | 714 |
| Sin cobertura | 4145 | 2745 |
| Otros | 1 | 1 |

Por módulo (cierre): `production` 90 %, `updates` 72 %, `factory` 69 %, `brandkit` 64 %, `publishing` 59 %, `settings` 49 %, `ai` 47 %, `pieces` 42 %, `tools` 36 %, `promotion` 35 %, `launcher` 31 %, `drive` 30 %, `platform` 25 %, `backup` 7 %, `armory`, `demo` y `operations` 0 %. Las clases principales que tocó el bloque 3 están entre el 96 y el 100 % (tablas de cada bloque); el grupo de otras seis clases del 3a, al 97 % en conjunto. **Ojo al comparar:** la base se midió con 4 pruebas de `pieces` excluidas; solo reincorporar dos de ellas (decisión 117) sube `pieces` de 404 a 584 matados, así que unos 180 de los 1412 mutantes ganados vienen de esa reincorporación y no de pruebas nuevas.

- **Lo que sí se logró:** la lógica de negocio (estados, publicación, producción, encargos, márgenes y promociones) se prueba con JUnit puro y réplicas en memoria; PIT termina dentro del límite sin `TIMED_OUT` masivos y avisa por clase; 28 reglas de ArchUnit con 24 sondas, sin excepciones; sin código sin usar de lo que midieron PMD y knip (salvo los 19 alias de `api/types.ts`, a propósito); CI en las versiones actuales de las acciones, con Dependabot y `npm audit`.
- **Lo que no se hizo, a propósito:** imponer el 75 % (decisión 98: necesita el OK de Raúl; hoy 51 %), unificar los gateways HTTP (decisión 124), partir clases por su longitud y tocar los adaptadores, el arranque y la demostración (módulos con PIT bajo porque se prueban con Spring y PostgreSQL, que PIT no mide, decisión 111).
- **Para decidir por Raúl:** el umbral del 75 %; unificar los gateways; y las 18 clases de `application` que implementan puertos raíz (bloque 2).
- **Cambios en lo que Raúl usa:** ninguno (sin cambios de comportamiento ni de `MANUAL.md`); lo nuevo es la ayuda de Dependabot en GitHub.
- **Nota de proceso:** medir PIT clase a clase en local (`-Dpit.targetClasses` con una sola clase por ejecución) da el antes y el después de cada PR; la pasada completa la hace la CI.

## Cómo se comprueba cada bloque

- **1:** la pasada semanal termina dentro del límite sin `TIMED_OUT` masivos; `InstagramRouteTest` pasa de forma estable (varias ejecuciones seguidas); informe por módulo en el resumen del trabajo.
- **2:** cada regla nueva falla nombrando su sonda y pasa sobre el código real, sin excepciones; `ModularityTest` y `ArchitectureProbesTest` en verde; el contrato OpenAPI no cambia (pruebas de contratos).
- **3:** el porcentaje por módulo sube respecto a la base del bloque 1 y, sobre todo, cada prueba nueva mata mutantes concretos de lógica de negocio; la batería completa en verde.
- **4:** las herramientas se ejecutan y su informe queda anotado; las limpiezas no cambian ninguna prueba existente.
- **5:** la CI completa pasa con las versiones nuevas (incluidos e2e e instaladores si los toca).

## Qué no entra

- Imponer el umbral del 75 % de PIT (`PIT_UMBRAL`): solo con el OK expreso de Raúl.
- PostgreSQL 19 (`pg_upgrade`, decisión de Raúl).
- Cualquier cambio de comportamiento o de contrato OpenAPI.
- Las tareas programadas, la «prueba de cero» y el `.dmg` de macOS.

## Preguntas abiertas

- Ninguna. **Cómo medir el avance de PIT en el bloque 3:** respondida por Raúl el 3 dic (decisión 122): por clase en cada PR y global semanal; sin umbral obligatorio.
