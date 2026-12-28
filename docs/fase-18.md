# Fase 18 · Pendientes sin el PC

Estado (28 dic 2026): **en pausa hasta el domingo 3 de enero de 2027 (lo pidió Raúl).** Bloque 1 en `main` (PR #192). Bloque 2 hecho en la rama `fase-18-conexiones`, **subida y sin PR**. Ver «Cómo retomar». Raúl no tenía el PC disponible para la «prueba de cero» y pidió seguir con los desarrollos pendientes. Sale de la lista del 2 de diciembre de `estado.md`.

## Bloque 1 · Por qué no salió Instagram el 24 nov, y arreglos pequeños

**Lo que dice el código (`main` del 23 nov, `7639910`):** ningún proceso automático bajaba una publicación de «Programada» a «Aprobada». Solo lo hacía el cambio de estado pedido desde la interfaz o la API (`PublishingService.changeStatus`). El motor cambiaba de vía, reintentaba o dejaba un LEEME, pero sin tocar ese estado; y aprobar una revisión solo afecta a las que están en revisión.

**Causa más probable, no demostrada:** aquel día, cambiar la fecha exigía tres pasos: pasar a «Aprobada», cambiarla y volver a programar. Sin el último, la publicación no sale, y ese día se movieron y cancelaron varias. Encaja con las tres primeras de Instagram; de las otras dos no se sabe si llegaron a bajar de «Programada» igual. No hay indicio de que fallara la API de Meta.

**Para confirmarlo, en el PC y ANTES de desinstalar en la prueba de cero:** con SocialHub abierto, leer el registro de cada publicación `2026-11-24-instagram` (y `-2` a `-5`) en `http://localhost:8686/api/publications/{id}/publish-job`; en la ficha no se ve, porque el panel se oculta si no está programada o publicada. El motor apuntaba «Raúl la ha pasado a «Aprobada»» con su hora: confirma que se bajó desde la interfaz o la API y cuándo, no quién (pone «Raúl» también si lo hizo Claude con Chrome). Desinstalar puede llevarse esos datos.

**Qué se ha hecho:**
- **Aviso nuevo en «Qué hacer ahora»** (`PUBLICATION_NOT_SCHEDULED`, decisión 148): una publicación aprobada y sin programar avisa desde 24 horas antes de que se acabe el plazo para programarla (su hora menos el margen de su red). Antes solo se avisaba cuando ya no quedaba margen. El último momento es el del cambio de estado; con poco tiempo, las vías pueden no llegar, y el aviso lo dice. El cambio de fecha en un paso ya estaba hecho (decisión 39).
- **Mensaje corregido:** al pedir hora libre para una programada, SocialHub mandaba volver a «Aprobada» (el camino de los tres pasos); ahora manda a «Cambiar fecha». El manual también lo explicaba mal.
- **El botón del aviso abre todas las publicaciones con la suya señalada.** Antes abría «Pendientes», donde no salen las aprobadas ni las que están en revisión; le pasaba ya al aviso de margen.
- **«Qué hacer ahora» apretado:** los botones laterales dejaban el texto sin sitio, y no solo en ventanas estrechas (a 1366 px, el aviso de duplicados se quedaba en 24 px de ancho). Ahora van debajo del texto. Comprobado con capturas del componente a 800, 1000 y 1366 px, con datos de ejemplo.
- **Pestaña «Configuración» vacía:** dice «Esta promoción no tiene parámetros configurados».

| Clase | Antes | Después |
|---|---|---|
| `FactoryRecommendations` | 110/117 | 119/126 |
| `PublicationInsights` | 43/44 | 43/44 (solo cambia un texto) |
| `PublishingQueriesService` | 112/112 | 118/118 |

Los vivos son anteriores a este bloque; el código nuevo queda cubierto entero.

## Bloque 2 · Conexiones a la base de datos y arranque en macOS

Rama `fase-18-conexiones`. Raúl pidió el 28 dic generar el `.msi` y averiguar por qué no arrancaba el `.dmg`.

**Fallo encontrado y corregido (no es de macOS):** `GET /api/factory` abre una transacción, que ocupa una conexión, y dentro leía los ajustes con otra conexión del mismo grupo (8). Con ocho o más lecturas a la vez, todas se esperaban entre sí 30 segundos y fallaban. Medido con la app real y 30 lecturas simultáneas:

| | Correctas | Tiempo por ronda |
|---|---|---|
| Antes | 7 a 15 de 30 | 30,6 s |
| Después | 30 de 30 | 0,8 a 1,2 s |

- **Arreglo (decisión 149):** los cuatro almacenes que siempre usan la base real (ajustes, carpeta de copias, avisos ya dados y carpetas compartidas) tienen su grupo de conexiones, `ModeDataSources.settings()`.
- **Revisión (Opus):** la primera versión tenía 2 conexiones y creaba otro atasco, porque dentro de una transacción Spring no suelta la conexión hasta el final. Ahora hay una por cada transacción posible (12: 8 reales y 4 de demostración).
- **Pruebas:** `SettingsConnectionsTest` (falla sin el arreglo, y también con solo 2 conexiones) y `ModeDataSourcesUnitTest`.

| Clase | Antes | Después |
|---|---|---|
| `ModeDataSources` | 0/3 | 4/4 |
| `JdbcSettingsRepository` | 0/1 | 0/1 (necesita PostgreSQL; la cubre `SettingsConnectionsTest`) |

**macOS: no se reproduce.**
- El `.dmg` pasó la prueba completa el 4 dic (ejecución nº 67, PR de la fase 15); los documentos seguían diciendo que fallaba.
- El 28 dic, en máquinas macOS de GitHub: 10 arranques en frío de 10 con la versión que falló (`b733a71`) y 10 de 10 con la de `main` (`d2c3800`). Otras dos tandas iguales se cancelaron sin llegar a ejecutarse.
- El fallo del 1 dic congeló a la vez las peticiones web y las tareas del reloj. Causa sin determinar; el atasco de conexiones no lo explica, porque la petición que se quedó sin respuesta (`/api/app-mode`) no debería usar la base de datos (sin comprobar a fondo).
- **Para la próxima vez:** la prueba del `.dmg` guarda ahora el error de `curl` y los hilos (artefacto `diagnostico-macos`). Comprobada solo la sintaxis: se ejecutará al abrir la PR.

**`.msi`:** la ejecución nº 68 generó la 1.2.68 desde `main` (`d2c3800`) y pasó sus pruebas, pero **no lleva el arreglo de las conexiones**. Hay que generar otro.

## Cómo retomar (domingo 3 de enero)

1. Abrir la PR de `fase-18-conexiones`. Como cambia `instaladores.yml`, lanza sola el `.msi` y el `.dmg`: es la prueba del diagnóstico nuevo.
2. Opcional, antes: que el `revisor` mire el segundo commit (`ada9773`); el primero ya está revisado.
3. Con la CI en verde, mergear y generar el `.msi` desde `main` (Actions › Instaladores, solo Windows, sin publicar). Ese es el de la prueba de cero.
4. Corregir en `estado.md`, «Siguiente» nº 6 y pendiente nº 5 del 2 dic, lo que dice del `.dmg`; cerrar la fase y copiar los documentos al proyecto de Claude.
5. Después, la **prueba de cero** con Raúl y su PC (antes de desinstalar, el registro del 24 nov: bloque 1).

La rama `diag-macos` es temporal y no se mergea: Raúl puede borrarla.
