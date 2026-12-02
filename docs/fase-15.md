# Fase 15 · Calidad: arquitectura, pruebas y código

Estado (2 dic 2026, tarde): **plan escrito, pendiente de que Raúl lo confirme. No hay código de esta fase.** Es la «mejora posterior a la fase 13» que Raúl dejó decidida el 30 nov (decisión 77). El número 14 no se reutiliza (esa fase se fusionó en la 13). Nombre, orden y herramientas, decididos por Raúl el 2 dic (decisiones 106 a 108).

Reglas de la fase: sin cambios de comportamiento para el usuario ni del contrato OpenAPI (si algo exige cambiarlos, se pregunta antes); solo herramientas gratuitas; nada de secretos en el repo; no se tocan las tareas programadas («Encargos de SocialHub» y «Publicar con Chrome (SocialHub)»); PostgreSQL 19 no se toca (necesita `pg_upgrade` y decisión de Raúl); **no se impone el umbral del 75 % de PIT sin su OK.** Una rama y una PR por bloque, commit y push tras cada paso que funcione, nunca force push; los merges los hace la sesión principal, con permiso de Raúl y solo con la CI en verde; `revisor` (Opus) antes de pedir cada merge.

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

## Bloques (una rama y una PR por bloque)

| # | Bloque | Rama | Qué incluye |
|---|---|---|---|
| 1 | Medición fiable | `fase-15-medicion` | Diagnosticar y arreglar los `TIMED_OUT` de la pasada semanal. Estabilizar `InstagramRouteTest` sin cambiar el comportamiento. PIT incremental (historial con la caché de Actions) y, si no basta, la pasada partida por módulos. Que `resumen-mutacion.py` separe «sin cobertura» de «sobrevive». JaCoCo solo informativo, sin umbral. **Medición base fresca por módulo**, anotada en este documento |
| 2 | Arquitectura | `fase-15-arquitectura` | 2a: **sonda primero** que demuestre el hueco de `controladoresFinos` con tipos anidados; regla nueva sobre tipos anidados de puertos secundarios (sin lista de excepciones); sacar al dominio los tipos de los 8 puertos primarios y después el resto. 2b: barrido de otras fugas entre capas y módulos que `ModularityTest` no pille (adaptadores de entrada que importan dominio, tipos de dominio de un módulo usados por otros, `api`…); cada regla nueva con su sonda. Puede ir en dos PR |
| 3 | Calidad de las pruebas | `fase-15-pruebas-*` (varias PR) | Por orden de negocio: estados (`Task`, `Publication`, `PublicationOutcome`), publicación (`PublishingEngine`, `PublishJob`, `PublishingService`, `InstagramRoute`, `PubloraRoute`), encargos y urgencia (`ProductionService`, `TaskEngine`, `AiAutoOrders`), márgenes (se localiza dónde viven y se prueban) y `PromotionService`. Se lee cada mutante vivo y se escribe la prueba que detecta ese fallo, no la que solo pasa por la línea. Los mutantes equivalentes se anotan, no se persiguen. Medición antes y después por módulo. **Sin imponer el 75 %** |
| 4 | Calidad del código | `fase-15-codigo` | Medir con PMD (CPD y reglas de código sin usar) en el backend y knip y jscpd en el frontal, más ESLint con `typescript-eslint` en el frontal; las herramientas solo miden, no entran en el jar. Quitar duplicaciones y código muerto y partir las clases grandes solo donde la medida lo justifique, sin cambiar el comportamiento ni el contrato OpenAPI |
| 5 | Actualizaciones y mantenimiento | `fase-15-actualizaciones` | Subir `checkout`, `setup-java`, `setup-node` y `upload-artifact` (antes, comprobar si algún workflow usa `pull_request_target` o `workflow_run`, que `checkout` v7 bloquea para PR de forks, y leer las notas de `setup-node` v7). Dependabot para acciones, Maven y npm. `npm audit` en la CI del frontal. La CI en verde antes de dar nada por hecho |
| 6 | Cierre | `fase-15-cierre` | Este documento, `estado.md`, `decisiones.md` y, si cambia algo que Raúl use, `MANUAL.md`; copias al proyecto de Claude (`claude/estado.md`, `claude/decisiones.md` entero, `claude/fase-15.md`) |

Orden: 1, 2, 3, 4, 5 y 6 (decisión 107). El bloque 1 va primero porque sin una medición que termine no se puede saber si las pruebas mejoran; la arquitectura va antes que las pruebas porque mover tipos toca las mismas clases que luego se refuerzan.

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

- **Cómo medir el avance de PIT en el bloque 3** (porcentaje por módulo, mutantes muertos en las clases priorizadas, o ambas). Se pregunta a Raúl al empezar el bloque 3, con la medición base ya hecha.
- **Si el bloque 2 va en una o en dos PR** (2a tipos anidados, 2b barrido). Propuesta: dos.
