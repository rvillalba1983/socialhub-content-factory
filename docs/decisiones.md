# SocialHub — Registro de decisiones

## Reglas de trabajo del proyecto
- **Ante cualquier duda, preguntar antes de actuar** (2026-10-25). Si hay cualquier duda, funcional o técnica, no se hace nada: siempre se pide primero la opinión de Raúl. Las preguntas se plantean de una en una.

## 2026-10-25 · Fase 1: prototipo visual
- Se empieza por un prototipo navegable de la fábrica para validar el zoom semántico, los estados y el centro de control de cada promoción antes de las integraciones.
- El prototipo tiene tres niveles de zoom (fábrica, estación, tarea) y un centro de control por promoción. Usa datos de ejemplo basados en las campañas reales de El DeLito y Litoques, marcados como tales. Las acciones son simuladas.
- La base de reglas de SocialHub son las promociones de Litoques y El DeLito (skill «promociones»):
  - Solo herramientas gratuitas y modo supervisado: Claude prepara y programa, Raúl revisa y pulsa enviar.
  - Nunca enviar correos ni mensajes directos.
  - Nunca publicar al instante: mínimo 6 h de margen.
  - Versos siempre literales.
  - Primero herramientas locales (promo.py).
  - Elección de modelo Haiku, Sonnet u Opus según el tipo de trabajo.

## 2026-10-25 · Plataformas iniciales
- **Instagram:** producción, con las cuentas existentes @elde_lito y @litoques.
- **TikTok:** pruebas. No hay cuentas para ninguna de las dos marcas; Raúl las creará (SocialHub no crea cuentas ni inicia sesión) y se usarán para probar el sistema de extremo a extremo.
- Las primeras publicaciones en TikTok serán privadas, visibles solo para la propia cuenta.
- Hay que verificar los requisitos de acceso de la API oficial de TikTok en la fase de publicación.
- YouTube queda fuera de alcance por ahora.

## 2026-10-25 · Propuesta visual «Warcraft» (guardada)
- Raúl aprueba la dirección visual y pide guardarla tal cual: archivo `propuestas/propuesta-warcraft.html` en este proyecto, y una copia publicada aparte del prototipo de trabajo.
- Rasgos de la propuesta:
  - Mapa de estrategia en tiempo real en pixel art, dibujado por código en canvas. Es original y no usa recursos de Blizzard.
  - Circuito cerrado: estaciones 1–4 arriba, cinta que baja por la derecha, estaciones 5–8 abajo, y camino de vuelta de resultados por la izquierda.
  - Cada estación es un edificio con volumen (fachada, lateral y tejado):
    - Investigación: torre de vigía.
    - Estrategia: sala de mapas.
    - Generación: forja.
    - Revisión: puesto de control.
    - Programación: torre del reloj.
    - Publicación: palomar.
    - Análisis: observatorio.
    - Retroalimentación: molino.
  - Cintas transportadoras con cajas del color de cada marca.
  - Promociones a la izquierda, armería de agentes y herramientas a la derecha. Todo cabe en una pantalla en la vista Fábrica.
  - El estado se ve en el edificio: humo y ventanas encendidas si trabaja, llamas si hay errores, barricada si está bloqueado, banderas del color del estado.
  - Los problemas llaman la atención con un escudo «!» que bota, un anillo pulsante, un panel que parpadea, cajas atascadas y una barra de avisos que lleva al problema.
  - Estética de interfaz: paneles de piedra tallada con remaches dorados, tipografías Pixelify Sans y Alegreya Sans.

## 2026-10-25 · Propuesta visual elegida: «Moderna»
- Raúl elige la propuesta moderna (`propuestas/propuesta-moderna.html`) como base del frontend. La propuesta Warcraft queda guardada como alternativa.
- Rasgos de la propuesta:
  - Anillo de producción con las 8 estaciones como nodos y tarjetas fuera del anillo.
  - Dentro del anillo, las promociones y la tarjeta «Necesita atención».
  - Herramientas y agentes a la derecha.
  - Interfaz monocroma: el color solo comunica estado.
  - Los problemas se señalan con un halo pulsante, un contador en el nodo, el borde rojo de la tarjeta y el tramo de entrada «atascado».
  - Tipografías Geist y Geist Mono; modo claro y oscuro.
- Las funciones validadas son las mismas en las dos propuestas:
  - Zoom semántico en 3 niveles.
  - Panel lateral de estación y tarea.
  - Centro de control por promoción.
  - Buscador.
  - Acciones según el estado.
  - Barra de avisos.

## 2026-10-25 · Fase 0: decisiones de base (respuestas de Raúl)
- **Orden de trabajo:** se cierra la Fase 0 (documento de decisiones técnicas) antes de escribir código.
- **Repositorio:** nuevo y privado en GitHub, `rvillalba1983/socialhub-content-factory`. Lo crea Claude desde el navegador, con la sesión de Raúl.
- **Java:** Java 25, la LTS actual. Hay que confirmar su compatibilidad con Spring Boot 4 en el documento de la Fase 0.
- **Frontend:** React, TypeScript y Vite, a partir de la propuesta moderna. El anillo se dibuja a mano en SVG, sin React Flow.
- **Ejecución:** en el navegador. El backend sirve la web en localhost y un acceso directo la abre. No es una app de escritorio.
- **PostgreSQL:** incluido y arrancado por SocialHub, con binarios propios y sin instalación aparte. Hay que validarlo en Windows y macOS.
- **Sistema prioritario:** Windows primero. macOS se prueba en la fase de distribución.
- **Idioma:** código en inglés; documentación e interfaz en español.
- **IA:** Claude sigue trabajando desde Claude, con tareas programadas y Claude Pro. SocialHub no llama a la API de Claude, que es de pago y no está incluida en Pro.
- **Intercambio con Claude:** carpeta de Google Drive. SocialHub deja encargos en JSON y Claude deja ahí sus resultados, según contratos versionados.
- **Publicación en Instagram:** Publer es la vía principal y la API oficial, la de respaldo. Si fallan las dos, publicación manual con LEEME.
- El detalle está en `claude/fase-0.md`, pendiente de la aprobación de Raúl.
- **Métricas:** opcionales; se obtienen por API oficial o mediante tareas de Claude. No se usa Metricool en SocialHub.

## 2026-10-26 · Prueba de PostgreSQL incluido en Windows: OK
- La prueba se hizo en el PC de Raúl: Windows 10 (build 19045) y PowerShell 5.1.
- Se usaron los binarios portables de PostgreSQL 18.6 de EDB, que necesitan los componentes de Visual C++ (ya estaban instalados).
- Resultado, todo correcto:
  - Creó la carpeta de datos (initdb) en 17 s.
  - Arrancó en 6 s la primera vez y en menos de 1 s las siguientes.
  - Escuchó solo en 127.0.0.1 y no saltó el cortafuegos.
  - Creó la base de datos, escribió datos, paró, volvió a arrancar y los datos seguían ahí.
- Aprendido para el empaquetado:
  - Hay que descomprimir con `tar.exe`, no con `Expand-Archive`, que es muy lento.
  - pgAdmin y StackBuilder se pueden omitir.
  - Hay que comprobar antes que están los componentes de Visual C++.
- Queda validado el riesgo de «PostgreSQL incluido en Windows» de la Fase 0. macOS se valida en la fase de distribución.

## 2026-10-26 · Fase 2: decisiones de diseño
- Las once decisiones de Raúl, tomadas una a una, están en `docs/fase-2.md`. Las principales:
  - Un proyecto Maven con un paquete por dominio.
  - Alcance: marcas, promociones, estaciones, tareas, publicaciones, auditoría, herramientas y agentes.
  - Solo datos de ejemplo, marcados como tales.
  - React desde ya.
  - Gestor propio de PostgreSQL con `pg_ctl`.
  - Carpeta de datos estándar del usuario.
  - Actualización del anillo en directo (SSE).
  - Contraseña local, creada en el primer arranque y recuperable con un archivo `reset-password`.
  - Dirección `localhost:8686`.
- Compilación: Raúl prefiere compilar en el entorno de Claude. Ese entorno tiene cortado el acceso a internet salvo GitHub, lo que incluye Maven Central, npm y la descarga de Java 25. Raúl lo desbloqueará desde el ordenador (acceso de red «Custom» con la lista por defecto más `api.adoptium.net`). Hasta entonces no se escribe código.

## 2026-10-26 · Dudas resueltas en la revisión general
- **Google Drive:** SocialHub accede por la carpeta sincronizada de Google Drive para escritorio (`G:\Mi unidad\…`), como archivos normales. Esto incluye la carpeta de intercambio con Claude. Requiere el PC encendido y Drive sincronizando. La API oficial de Drive queda descartada por ahora.
- **Transición:** las tareas programadas de Claude que llevan hoy las promociones no se tocan hasta que SocialHub funcione de punta a punta. Después se pasan una a una, con el OK de Raúl en cada paso.
- **Fechas de los datos de ejemplo:** relativas al día actual al cargarse, para que el anillo y el calendario siempre muestren algo vivo.
- **Movimiento en la Fase 2:** un simulador del backend hace avanzar las tareas de ejemplo en la base de datos. Solo existe en modo demo y lo indica claramente.
- **Forma de trabajo con Git:** una rama y una pull request por bloque de trabajo. GitHub Actions compila y prueba cada pull request, y se fusiona a `main` solo con el OK de Raúl.

## 2026-11-01 · Revisión de la PR #1: decisiones técnicas (respuestas de Raúl)
- **Seguridad simple:** se quita la contraseña local. La app solo escucha en 127.0.0.1. Se mantiene la cabecera `X-SocialHub-Request` en las peticiones que cambian algo, para que otras webs abiertas en el navegador no puedan actuar.
- **Persistencia:** Spring Data JPA. Los filtros dinámicos se hacen con Specifications de Spring Data, que funcionan sobre Criteria.
- **Auditoría:** Hibernate Envers. Guarda el historial de versiones de las entidades auditadas, con quién y cuándo.
- **API first:** el contrato OpenAPI es la fuente de la verdad. openapi-generator (generador `spring`, solo interfaces) genera los modelos y las interfaces de los controladores.
- **Diseño REST según Zalando:**
  - Propiedades JSON en snake_case.
  - Las acciones sobre tareas son comandos: `POST /api/tasks/{task_id}/commands` con `{"type": "PAUSE"}`. Los valores fijos (estados, tipos) van en MAYÚSCULAS.
- **Mapeo entre API, dominio y JPA:** MapStruct.
- **Código:** records siempre que se pueda. Lombok está permitido para no escribir constructores.
- **Arquitectura hexagonal + DDD:** se marca con jMolecules (@AggregateRoot, @ValueObject, puertos y adaptadores) junto con Spring Modulith, con pruebas que verifican los límites.
- **Observabilidad de operaciones externas:**
  - Cada operación externa (Drive, Publer, APIs, herramientas locales, PostgreSQL…) pasa por la Observation API de Micrometer, con duración, resultado, error y un ID de traza en los logs.
  - Además se guarda en una tabla y se muestra en SocialHub, en una pantalla «Operaciones externas».
  - No hace falta ningún servidor extra.
- **Base de datos:** revisar la optimización desde ya (consultas N+1, índices, paginación).

## 2026-11-02 · Revisión de la PR #1: cómo se ha aplicado
Detalles de implementación que no cambian ninguna respuesta de Raúl; se pueden revisar en la PR.
- **Hexagonal:** cada módulo (`production`, `publishing`, `promotion`, `armory`) tiene:
  - `domain`: agregados y puertos, sin Spring ni JPA.
  - Raíz del módulo: casos de uso y eventos de dominio.
  - `adapter/in/web`: controladores que implementan las interfaces generadas.
  - `adapter/out/persistence`: entidades JPA, repositorios Spring Data y mapeadores MapStruct.
  - El dominio no es la entidad JPA. Cuesta un mapeador más por módulo, pero el dominio no depende de la base de datos.
- **Eventos entre módulos:** se atienden en la misma transacción, como antes. Por ejemplo, al aprobar la revisión se aprueban las publicaciones en revisión de esa promoción.
- **Envers:**
  - Solo audita los campos que importan: estado, pausa, agente, motivo, error, resultado e intentos de las tareas; estado, pausa y nota de las estaciones; estado, incidencia y confirmación de las publicaciones.
  - El avance y los pasos no se auditan, porque cambian a cada momento.
  - Como solo hay un usuario, se guarda cuándo cambió algo, no quién.
- **Operaciones externas:**
  - `ExternalCalls` (en `platform`) envuelve cada llamada con la Observation API de Micrometer.
  - El módulo `operations` las acumula en memoria y las guarda por lotes cada 2 s. Así queda registrado incluso el arranque de PostgreSQL, que ocurre antes de que haya base de datos.
  - Se borran a los 30 días.
  - Hoy se observan la extracción de binarios, `initdb`, el arranque y la parada de PostgreSQL. Drive, Publer y las APIs pasarán por el mismo punto cuando existan.
- **Base de datos:**
  - Los enumerados se guardan con su nombre, en MAYÚSCULAS.
  - Las listas de textos simples se guardan en columnas `text[]`.
  - Las colecciones se cargan por lotes (`default_batch_fetch_size: 50`). La vista completa del anillo hace 16 consultas, y una prueba vigila que no pase de 20.
  - Hay índices en todas las claves foráneas, más índices parciales para las tareas activas y para las operaciones fallidas.
  - Bloqueo optimista con `@Version`.
  - Hibernate valida el esquema contra Flyway al arrancar.
- **Corrección:** la hora de las publicaciones se desplazaba una hora por la zona horaria de JDBC. Ahora se guarda tal cual, en hora de España (columna `timezone`).
- **Promociones y armería:** de momento solo lectura. Los valores fijos (estado de una automatización, tipo de recurso…) los valida la base de datos.

## 2026-11-02 · Frontal adaptado a la nueva API
- **Tipos generados (respuesta de Raúl):** openapi-typescript genera los tipos TypeScript desde `contracts/openapi.yaml`.
  - openapi-typescript 7.13 todavía no funciona con TypeScript 7.
  - Por eso va aislado en `frontend/tools/openapi`, con su propio TypeScript 5.9 y solo para generar.
  - CI comprueba que los tipos coinciden con el contrato.
- **Sin pantalla de acceso,** como el backend.
- **Pantalla «Operaciones externas»** en la cabecera, con filtros por resultado y sistema, paginación y detalle del error y de la traza.
- **Tarjeta «Necesita atención»:** muestra los 2 avisos más importantes (primero los errores) y resume el resto, para no tapar las estaciones de abajo. Lo mismo hace la barra de avisos con 3.
- **Rama:** el trabajo del bloque 2 se ha rebasado sobre `main` y sigue en `fase-2/frontend`. La rama anterior, `fase-2/frontend-react`, queda sin usar, porque reescribirla necesitaba un push forzado.

## 2026-11-02 · Fase 3: decisiones (respuestas de Raúl)
- **promo.py:** se pasa a Java (Java 2D para las imágenes), con el mismo spec JSON y las mismas piezas.
- **Tipografía:** DejaVu Serif, incluida en la app.
- **FFmpeg:** librería `org.bytedeco:ffmpeg` 8.1.2, variante GPL, con el ejecutable de cada sistema.
- **Cola:** sobre la tabla `task` (`SKIP LOCKED`), sin librería nueva.
- **Archivos:** lee y escribe en G:, solo en las carpetas permitidas y sin sobrescribir nunca.
- **Encargos de piezas:** botón en Generación de contenido y carpeta vigilada.
- **Modos:** real y demo separados, cada uno con su base de datos. Se eligen con un selector en la cabecera.
- **Modo real:** arranca con las 8 estaciones. Las marcas y las promociones se dan de alta desde la app.

Detalle en `docs/fase-3.md`.

## 2026-11-02 · Fase 3, bloque 2: detalles del motor
- **Reintentos:** son manuales y limitados, con 2 intentos, como hasta ahora. El motor no reintenta solo, para no repetir un error sin que Raúl lo vea.
- **Reanudar:** una tarea reanudada vuelve a la cola, en lugar de pasar directamente a «en progreso». Así el motor la retoma de verdad.
- **Modo fijado por hilo:** el motor (real) y el simulador (demo) fijan su base de datos aunque la interfaz cambie de modo. Así nunca se escribe en la base de datos equivocada.
- **Envers con dos bases de datos:** cada número de revisión se pide a la secuencia de su base de datos (migración `V3`), sin bloques en memoria compartidos.
- **Entidades nuevas:** la versión es nula hasta guardarlas, para que se inserten en lugar de fusionarse.

## 2026-11-02 · Fase 3, bloque 3: piezas
- **Carpetas de una promoción:** son sus recursos de tipo «Carpeta». Solo ahí se lee y se escribe.
- **Carpeta vigilada:** `SocialHub/encargos` dentro de la primera carpeta de la promoción.
- **Volver a ejecutar** una tarea de piezas no pisa lo anterior: genera archivos numerados.
- **Encargar desde el botón** se permite siempre, incluso para un spec ya encargado. La carpeta vigilada solo encarga lo nuevo o modificado.

## 2026-11-02 · Fases 4 y 5: decisiones (respuestas de Raúl)
- **Carpetas:** Raúl indica qué carpeta de G: hace cada papel. Se mapea en la marca y la promoción puede cambiar el papel que necesite. No se crea ni se mueve nada.
- **Archivos y publicaciones:** campo `publicacion` en cada pieza del spec. Si no lo lleva, la asociación se hace a mano en la app.
- **Publicaciones en modo real:** alta y edición desde el centro de control.
- **Sin G::** la tarea se bloquea sin gastar intentos y vuelve a la cola sola cuando la carpeta aparece.
- **Encargos a Claude:**
  - Los recoge una tarea programada nueva, «Encargos de SocialHub», 3 veces al día.
  - Los primeros tipos son spec semanal, textos y hashtags, balance semanal e investigación.
  - El modelo va por tipo de encargo y sube un nivel tras dos fallos.
  - Como mucho 10 encargos al día, configurable.

Detalle en `docs/fase-4-5.md`.

## 2026-11-02 · Fase 4, bloque 1: carpetas, publicaciones y G: no disponible
- **Permisos de las piezas:** los dan las carpetas con papel y las de «Recursos» de tipo Carpeta (Raúl: «Papeles y Recursos»).
- **Carpeta vigilada:** la del papel «Encargos». Sin ese papel, se mantiene `SocialHub/encargos` dentro de la primera carpeta.
- **Publicaciones nuevas:**
  - Empiezan antes de la revisión: idea, propuesta, en producción o borrador.
  - Su identificador es `<fecha>-<plataforma>`, numerado si se repite.
- **Cambios de estado a mano:**
  - Siguen el ciclo de vida.
  - Programar exige al menos 6 horas de margen.
  - Los estados de publicación (publicando, publicada, error) solo los pone SocialHub.
- **Carpeta que falta:**
  - Bloquea la tarea sin gastar intento.
  - Cada 30 s se comprueba y la tarea vuelve sola a la cola.
  - Drive aparece en la armería y, si falta algo, en los avisos (tipo `ARMORY`).
- **Módulo `drive`:** comprueba las carpetas de Drive. No llama a la API de Google: solo mira las carpetas sincronizadas en el ordenador.

## 2026-11-02 · Fase 5, bloque 2: intercambio con Claude
- **Carpeta de intercambio:** por marca. Es la del papel «Encargos», con `para-claude` y `de-claude`.
- **Validación de resultados:**
  - Con la librería `com.networknt:json-schema-validator` 3.0.8 (gratuita, Apache 2.0, Jackson 3), contra el propio archivo del contrato, que se copia al jar.
  - El `$id` del contrato no es una URI y la librería no lo admite. Se quita al cargarlo, sin cambiar el contrato.
- **Intentos de los encargos a Claude:** 3. Los dos primeros usan el modelo de la tarea y el tercero sube un nivel. Reintentos a mano.
- **Límite diario:** se cuenta por envíos (cada intento cuenta) desde las 0:00, hora de España.
- **Sin carpeta de «Encargos»:** el encargo sigue en cola con el motivo, sin bloquearse, y sale en cuanto se configura.
- **Motor:** tomar tareas de la cola y recuperar las que quedaron a medias ya no se cruzan (aparecía en las pruebas).

## 2026-11-02 · Fase 5, bloque 3: encargos concretos (respuestas de Raúl)
- **spec semanal:**
  - Va dentro del resultado (`outputs.spec`). SocialHub lo valida y lo guarda en `Encargos/specs-de-claude`, una carpeta no vigilada.
  - SocialHub encarga las piezas él mismo.
- **Textos y hashtags:** se guardan en la publicación (campos nuevos) para revisarlos antes de programar.
- **Balance e investigación:** el informe Markdown se guarda en la carpeta de Informes, con las fuentes.
- **Encargos automáticos:** spec el domingo y balance el lunes, desde las 9:00, por promoción activa. El resto, a mano.
- **Validaciones fuera de transacciones anidadas:** los manejadores comprueban todo antes de llamar a servicios transaccionales. Así un error no deja marcada para deshacer la transacción del resultado de Claude.
- **Carpeta de salida del spec:** se comprueba al leer el spec, no solo al generar.
- **Tarea programada «Encargos de SocialHub»:**
  - Creada con el OK de Raúl: 9:40, 14:40 y 20:40, hora de España, en la nube, con aprobación automática y aviso en el móvil.
  - Cada encargo lo hace un subagente con el modelo del encargo.
  - La sesión principal quedó en Opus porque al crearla no se puede elegir su modelo; se puede bajar a Haiku en sus ajustes.

## 2026-11-02 · Fase 6: decisiones (respuestas de Raúl)
- **Orden:** primero identidad y calidad; después memoria editorial y propuestas.
- **Identidad de la marca:** tono, público, temas vetados, expresiones preferidas y prohibidas, estilo visual, llamada a la acción y hashtags fijos. Se fija en la marca y las promociones la heredan.
- **Control de calidad:** bloquea «Aprobada» y «Programada» mientras haya fallos sin aceptar. Cada aceptación queda anotada con su motivo.
- **Revisión con criterio:** la hace Claude a petición, con el encargo «Revisión de calidad» (Haiku por defecto).

Detalle en `docs/fase-6.md`.

## 2026-11-03 · Fase 6, bloque 2: memoria editorial (respuestas de Raúl)
- **Qué se recuerda:** lo publicado, los rechazos con su motivo, las correcciones a textos de Claude y las decisiones editoriales por marca.
- **Cuánto va a Claude:** 8 semanas de lo publicado, 20 rechazos, 20 correcciones y todas las decisiones, solo de la misma marca.
- **Motivo:** fijo más una nota opcional. Es obligatorio al cancelar una publicación o descartar un texto de Claude.

## 2026-11-03 · Fase 6, bloque 3: propuestas (respuestas de Raúl)
- **Propuestas:** encargo semanal «Propuestas de la semana». Sale solo los lunes desde las 18:00, para la semana siguiente; si SocialHub estaba cerrado, el martes o el miércoles.
- **Revisión:** cada propuesta se aprueba (pasa a «En producción») o se rechaza con motivo (se cancela y queda en la memoria editorial).
- **El spec semanal** solo tiene en cuenta las publicaciones aprobadas.

## 2026-11-03 · Fases 7, 8 y 9: decisiones (respuestas de Raúl)
- **Publicación:**
  - Vías por orden: Publer, Publora y API oficial. El calendario cuenta con lo que haya en las tres.
  - Publer se programa con Claude y Chrome en el PC de Raúl, porque su API es de pago.
  - Solo se programa lo que Raúl pasa a «Programada».
  - Claude confirma «Publicada» comprobándolo.
  - Si fallan las tres vías, se reintenta mientras haya margen y luego pasa a manual con LEEME.
- **Métricas:** de Metricool y, si se puede, de Publora o la API oficial. Sin inventar.
- **Autonomía:** SocialHub reintenta encargos y pide textos y revisiones solo. Todo lo demás lo decide Raúl.
- **Avisos:** en la app y en un resumen diario.
- **Distribución:**
  - Instalador para Windows y macOS.
  - Copia diaria en Drive, guardando 14.
  - SocialHub no arranca solo.

Detalle en `docs/fases-7-9.md`.


## 2026-11-03 · Fase 7, bloque 1: motor de publicación
- **Respuestas de Raúl:** los encargos con Chrome van a `Encargos/para-claude-pc` (la tarea de la nube no los ve); la clave de Publora, en un archivo local fuera de la base; los encargos de publicación no cuentan en el límite diario.
- **Encargos nuevos:** «Programar en Publer» (estación Programación) y «Comprobar publicación» (estación Publicación). Los crea SocialHub; no se piden a mano. Sonnet por defecto.
- **Tiempos de Publer:** Claude debe programarla antes de 8 h de la hora (la «deadline» del encargo). SocialHub espera su resultado hasta 7 h antes y después prueba Publora y la API oficial hasta 6 h antes. Si se programa con menos de 8 h, Publer se salta.
- **Reintentos:** si fallan todas las vías, se vuelve a empezar cada hora mientras el siguiente intento quede antes de las 6 h. Si no, LEEME en la carpeta de aprobados (o generados, o la primera que haya), incidencia en la publicación y aviso.
- **Comprobación:** a la hora pasa a «Publicando»; 15 min después (2 h si es a mano) se encarga la comprobación. «Publicada» solo con enlace https o identificador. Si no aparece, o la comprobación no llega en 24 h, «Error de publicación» y aviso.
- **Resultados tardíos:** si Publer la programa cuando SocialHub ya siguió por otra vía, la publicación queda marcada como «Posible duplicado» y avisa.
- **Sacarla de «Programada»** detiene la publicación. Si ya estaba programada en Publer, avisa para borrarla allí a mano (SocialHub no la borra).
- **Incidencias:** Raúl las da por resueltas desde la publicación.
- **Programada no se edita** (respuesta de Raúl): ni datos, ni texto, ni archivos. Para cambiarla, vuelve a «Aprobada» (avisa si hay que borrarla en Publer) y se programa otra vez. Las piezas generadas no se asocian a una publicación ya programada.

Detalle en `docs/fase-7.md`.

## 2026-11-03 · Fase 7, bloque 2: Publora
- **Cuenta de cada marca** (respuesta de Raúl): la elige él en la marca, una por red, de las conectadas en Publora.
- **Desprogramar** (respuesta de Raúl): SocialHub borra en Publora la publicación que creó y lo anota.
- **Clave:** en `secretos/publora.key` de la carpeta de datos, solo legible por el usuario; se comprueba con Publora antes de guardarla.
- **Cliente HTTP:** el de Java; ninguna librería nueva.
- **Comprobación:** consulta a Publora cada 5 minutos desde 15 minutos después de la hora, hasta 24 h.

Detalle en `docs/fase-7.md`.

## 2026-11-03 · Fase 7, bloques 3 y 4
- **Bloque 3 aparcado** (respuesta de Raúl): primero el calendario. La API oficial tiene pegas (URL pública para imágenes, sin programación, TikTok privado hasta revisar la app).
- **Calendario** (respuesta de Raúl): Publora por su API cada hora; Publer y la red con el encargo diario «Leer calendario» con Chrome en el PC, que no cuenta en el límite diario.
- Lo de fuera de SocialHub también se pasa a las propuestas de la semana, para no pisarlo.
- El identificador de la vía (p. ej. el grupo de Publora) se conserva al confirmar «Publicada».

Detalle en `docs/fase-7.md`.

## 2026-11-03 · Fase 8, bloque 1: reintentos automáticos
- Los encargos a Claude que fallan se reintentan solos hasta el tercer intento (con subida de modelo), 30 minutos después del fallo.
- Los de publicación con Chrome y los que piden ayuda a Raúl no se reintentan solos.

Detalle en `docs/fase-8.md`.

## 2026-11-03 · Fase 8: respuestas de Raúl y bloque 2
- **Textos solos** para lo que está en producción sin texto; **revisión sola** al pasar a «Pendiente de revisión», una vez por versión del texto.
- **Métricas:** sin Metricool. API de Publora y Claude con Chrome; cada publicación se mide una vez, a los 7 días.
- **Resumen diario:** solo en la app.

Detalle en `docs/fase-8.md`.

## 2026-11-03 · Fase 8, bloque 3: métricas
- Las lee Claude con Chrome (encargo «Leer métricas», no cuenta en el límite diario), una vez por publicación, a los 7 días. La API de Publora no sirve: sus estadísticas son solo de Mastodon y Bluesky, y de pago.
- Hasta 3 intentos, uno al día. Lo que no se ve, sin dato.
- El balance semanal recibe las métricas.

## 2026-11-03 · Fase 8, bloque 4: resumen de hoy
- Solo en la app (respuesta de Raúl): tarjeta «Resumen de hoy» en el mapa.

## 2026-11-03 · Documentación funcional
- Manual funcional en `MANUAL.md` (petición de Raúl), con capturas del vídeo demo en `docs/manual/img/`.
- Diagramas en D2 con los colores de la web (`docs/diagramas/`, estilo común en `estilo.d2`). Los SVG se generan con `generar.sh` y se suben al repositorio. D2 es solo una herramienta de documentación (gratuita): no forma parte de la app.

## 2026-11-03 · Mapa 3D del código
- Petición de Raúl: vista 3D de todo el código con zoom semántico (isla → capas → archivos → código), generada por un script en cada PR.
- Se ve la arquitectura (respuesta de Raúl: «Hexágonos por capas»): cada módulo del monolito es una isla hexagonal, con el dominio en el centro, la aplicación alrededor y los adaptadores fuera (entrada a la izquierda, salida a la derecha). El frontal React es otra isla y los contratos, el puente. Los puentes entre islas salen de los `import` entre módulos.
- Script Node en `scripts/mapa-codigo/` con Three.js (gratuito, MIT) incrustado: el resultado es un único `index.html` que funciona sin servidor ni internet. Es una herramienta de desarrollo: no forma parte de la app.
- Workflow `mapa-codigo.yml`: solo en Linux, sube el mapa como artefacto (30 días) y deja o actualiza un comentario en la PR con el enlace.
- **Capas como unidades** (petición de Raúl): cada capa es un bloque macizo con una celda por clase, así que su superficie es su número de clases (respuesta de Raúl: clases, no líneas). Al acercarte a una capa, el bloque se abre y salen sus clases. Los niveles pasan a General → Isla → Capa → Código.

## 2026-11-03 · Fase 9: respuestas de Raúl
- **Copias:** al abrir SocialHub, si hoy no hay copia; se guardan 14; carpeta única en los ajustes generales.
- **Formato:** exportación de tablas con el driver de PostgreSQL (el PostgreSQL incluido no trae `pg_dump`).
- **Restaurar:** copia previa y confirmación escribiendo el nombre; después SocialHub se para y pide reabrirlo.
- **Instaladores:** `.msi` y `.dmg` sin firmar.

Detalle en `docs/fase-9.md`.

## 2026-11-08 · Pruebas en otros sistemas
- Respuesta de Raúl: hasta tener una versión utilizable, cada PR se prueba en Linux y Windows (`otros_sistemas=windows`). Después, también en macOS.

## 2026-11-08 · Fase 9, bloque 1: copias
- **Sin carpeta elegida** (respuesta de Raúl): la copia se hace igualmente en la carpeta local de SocialHub y sale un aviso en «Necesita atención». Pasa lo mismo si la carpeta elegida no está disponible.
- Se guardan las 14 copias más recientes de cada carpeta, de cualquier tipo (diaria, a mano o antes de restaurar).
- Solo se copia la base de datos real: la de demo tiene datos de ejemplo.
- El driver de PostgreSQL pasa a usarse al compilar (antes solo en ejecución), para usar su API de `COPY`. No es una librería nueva.
- Si la restauración falla antes del cambio de esquema, los datos actuales no se tocan y SocialHub sigue trabajando.

Detalle en `docs/fase-9.md`.

## 2026-11-08 · Fase 9, bloque 2: instalador de Windows
- **Solo `.msi` por ahora** (respuesta de Raúl). El workflow ya tiene el `.dmg`, que se lanzará al pasar a probar en macOS.
- **Cerrar desde la web** (respuesta de Raúl): botón «Cerrar» en la barra, sin icono en la bandeja. El acceso directo abre el navegador, y si SocialHub ya está abierto, solo abre el navegador.
- Se instala en Archivos de programa (pide permiso de administrador una vez). La instalación solo para el usuario no vale: WiX la rechaza (ICE64) en otra carpeta, y la carpeta por defecto coincide con la de datos.
- WiX 3.14 (gratuito) para crear el `.msi`. Los textos del instalador van sin tildes, porque WiX usa la página de códigos 1252.
- Los datos (`%LOCALAPPDATA%\SocialHub`) no se tocan al instalar, actualizar ni desinstalar.

Detalle en `docs/fase-9.md`.

## 2026-11-08 · Arranque en el PC de Raúl
- **Primera prueba del `.msi`:** falló porque PostgreSQL para Windows necesita las bibliotecas de Visual C++ (`vcruntime140`, `vcruntime140_1` y `msvcp140`), y en el PC de Raúl no están instaladas (error 0xC0000135). En la máquina de GitHub sí estaban, por eso la prueba pasó allí.
  - Solución: SocialHub copia junto a PostgreSQL las mismas bibliotecas que trae Java. Son redistribuibles.
  - El workflow comprueba ahora que están.
- **SocialHub arrancó dos veces a la vez** (dos clics mientras tardaba en arrancar).
  - Ahora el primero bloquea `<datos>/socialhub.lock`. Los siguientes esperan a que esté listo y solo abren el navegador.
  - El workflow lo prueba con dos arranques seguidos.
- **Segunda prueba del `.msi`:** seguía sin arrancar. Las bibliotecas sí se copiaron; el problema de fondo era otro. En el doble arranque del primer día, el segundo arranque borró a medias el PostgreSQL que había descomprimido el primero (entre otros archivos, `zlib1.dll`), y la marca «completo» se quedó.
  - Ahora la marca lista todos los archivos descomprimidos. Al arrancar se comprueba que están; si falta alguno, PostgreSQL se descomprime de nuevo solo.
  - El workflow lo prueba borrando `zlib1.dll`.
- Una carpeta de datos a medias (initdb que no terminó) se aparta como `pgdata-incompleta-…`, sin borrarla, y se vuelve a crear.
- **Respuesta de Raúl:** no se abre una página de espera al arrancar. El navegador se abre cuando SocialHub está listo.

## 2026-11-08 · Puesta en marcha de marcas y promociones
Tras la primera prueba de Raúl con una marca y una promoción nuevas:
- **Carpetas** (respuesta de Raúl: «las dos cosas»):
  - Al dar de alta la marca, una carpeta base opcional: SocialHub crea dentro Material, Borradores, Generados, Aprobados, Publicados, Informes y Encargos, y las asigna.
  - En «Carpetas de Drive», el botón «Crear las que faltan».
  - Cambia la decisión anterior de que SocialHub no crea carpetas: ahora crea las que falten, pero nunca borra ni mueve nada.
- **Avisos** (respuesta de Raúl: solo los avisos, sin lista de puesta en marcha): un encargo a Claude que no puede salir por algo que tiene que arreglar Raúl sale en «Necesita atención», con el motivo. Por ejemplo, la marca sin carpeta de «Encargos».
  - El límite diario no cuenta, porque es lo esperado.
  - La lista se recalcula en cada envío (cada 30 s), sin guardarla.
- **Primera semana** (respuesta de Raúl: pedirlas al crearla): si al dar de alta (o activar) una promoción ya pasó el lunes a las 18:00 en que se habrían pedido sus primeras propuestas, se piden enseguida, solo para los días que quedan de esa semana. Se pide una sola vez, con la misma clave que el encargo semanal.

## 2026-11-09 · Forma de trabajar
- **Una fase por conversación** (petición de Raúl): todo lo necesario para retomar está en el repositorio (`docs/estado.md`, `docs/fase-N.md`, `docs/como-trabajar.md`).
- **Subagentes** (petición de Raúl: usar distintos niveles de modelo y esfuerzo): `.claude/agents/` con `vigilante-ci` y `explorador` (Haiku, bajo), `documentador` y `probador-visual` (Sonnet, bajo), `programador` (Sonnet, medio) y `revisor` (Opus, alto). Las preguntas, el diseño y la revisión con Raúl siguen en la sesión principal.
- **Más trabajo en GitHub para ahorrar tokens** (petición de Raúl):
  - Las PR con cambios en el backend se prueban en Windows automáticamente, sin lanzarlas a mano.
  - **Respuesta de Raúl:** las pruebas del backend, solo en Windows; ya no en Linux. El frontal, el mapa 3D y los diagramas siguen en máquinas Linux de GitHub, porque no prueban la app en un sistema concreto y gastan la mitad de minutos.
  - Las pruebas fallidas se anotan con su error, y `scripts/estado-pr.sh` lo resume en pocas líneas.
  - Los SVG de los diagramas D2 se generan en GitHub (`diagramas.yml`).
  - La batería completa la pasa GitHub; en local, solo las pruebas afectadas.
- El entorno en la nube se prepara con `scripts/entorno/preparar.sh`. Antes, los envoltorios se perdían al reiniciar el contenedor.

## 2026-11-09 · Fase 10: guía y propuestas iniciales
- **Guía** (respuesta de Raúl): bloque «Qué hacer ahora» en la pantalla principal, con recomendaciones que desaparecen al hacerlas. La lista de puesta en marcha sigue descartada.
- **Propuestas iniciales** (respuesta de Raúl): mensaje con su estado y hora aproximada de llegada, y aviso cuando lleguen. Sin ideas de plantilla y sin cambiar las tareas programadas.
- **Publora** (respuesta de Raúl): la recomendación sale hasta conectar la cuenta o pulsar «No uso Publora» en esa marca, y se puede deshacer en su tarjeta de Publora.
- **Datos de las recomendaciones** (técnica): el descarte va en su propia tabla (`brand_publora_dismissed`), dentro del módulo de publicación. `promotion_id` y `eta_text` viajan como campos propios para no deducirlos del texto.
- **Encargos sin recoger** (técnica): la recomendación ignora los encargos «para-claude-pc», porque los recoge otra tarea.
- **Franja encima del mapa** (respuesta de Raúl): «Qué hacer ahora» va a ancho completo encima del mapa, fuera del zoom, con scroll propio (máximo 45 % de la altura) para no tapar el mapa.
- **«Ver N más»** (respuesta de Raúl): se ven las 3 más importantes y un botón «Ver N más» / «Ver menos» despliega el resto. El backend devuelve la lista completa, sin recortar; las propuestas retenidas de una promoción salen solo ahí.
- **Filas 4 y 7 ajustadas tras la revisión** (técnica): la fila 4 solo se mira si la carpeta de «Encargos» de la marca está disponible, y la fila 7 pide activar una promoción planificada o en pausa antes que dar de alta una nueva.
- **Merge de la PR #32** (petición de Raúl): lo hizo Claude porque Raúl lo pidió expresamente para esta PR; la regla general sigue siendo que solo Raúl hace merge.

## PC de Raúl siempre disponible (11 nov 2026)

- **Siempre abiertos** (petición de Raúl): un script de Windows (`scripts/windows/siempre-abierto/`) mantiene abiertos Claude de escritorio, OpenCode Desktop y Chrome, y los reabre si se cierran.
- **Sin suspensión** (respuesta de Raúl): mientras el script está en marcha, Windows no se duerme; la pantalla sí puede apagarse.
- **SocialHub también** (respuesta de Raúl): se abre al iniciar sesión y se reabre solo si se cae; si se cierra con «Cerrar», se respeta hasta el siguiente inicio de sesión. Se distingue por su registro (técnica).
- **Cómo arranca** (técnica): acceso directo en la carpeta «Inicio» del usuario, sin ventana y sin permisos de administrador. Abre los programas por su nombre en el menú Inicio, sin rutas fijas. Se prueba en Windows con `.github/workflows/siempre-abierto.yml`.

## Fase 11 · Arreglos de la primera semana real (11 nov 2026)

- **Semana fija** (técnica): un encargo de propuestas toma la semana que lleva escrita en sus datos (se escribe al crearlo). Los antiguos, sin fecha, toman la semana del último archivo de «para-claude» que se les envió (`inputs.week.from`) y, si no se puede leer, el lunes siguiente al día en que se crearon; nunca la de cuando se lee el resultado.
- **Planificadas** (respuesta de Raúl): pasan solas a «Activa» el día que empiezan, y sus propuestas de la primera semana se piden igual que las de una activa.
- **Aviso de la activación** (respuesta de Raúl): el día que una promoción pasa sola a «Activa», «Qué hacer ahora» enseña una fila informativa, sin botón, al final: «Promoción «X» activada sola: empieza hoy». Desaparece al día siguiente (hora de España) y no sale si Raúl la activó a mano. Técnica: se anota en `ai_auto_order` con el tipo `PROMOTION_AUTO_STARTED` y el día, sin migración.
- **Propuestas no válidas** (respuesta de Raúl): se quitan solo las malas y entran las buenas. Son no válidas las que tienen fecha u hora ilegible, una red desconocida, caen fuera de la semana o de las fechas de la promoción, o son para dentro de menos de 6 horas (margen aprobado por Raúl). Si no queda ninguna, el encargo falla y se reintenta.
- **Propuestas paradas** (respuesta de Raúl): la fila de retenidas de la franja dice también si es por Drive no disponible o por el límite diario. Para el límite, lleva a la pantalla «Claude».
- **Al momento** (respuesta de Raúl): las propuestas de la primera semana se piden al guardar la promoción, sin esperar a la ronda de 10 minutos.
- **Especificación** (respuesta de Raúl): no se pide mientras la semana no tenga publicaciones aprobadas, y la franja lo dice.
- **Avisar si falta algo para publicar** (petición de Raúl): «Agentes y herramientas» enseña Claude en la nube, Claude en el PC · Publer y Publora. «Necesita atención» avisa si la tarea del PC no contesta o si no hay forma de publicar.
- **Tarea «Publicar con Chrome»** (OK de Raúl): reactivada el 11 nov. Estaba desactivada desde el 8 nov, tras fallar por el límite de uso.
- **Buffer** (respuesta de Raúl, 11 nov): descartado para siempre. No se integrará en SocialHub.
- **Fase 12 única** (respuesta de Raúl, 11 nov): todo lo pendiente va en una sola fase, por bloques. Contenido inicial:
  - pestaña «Métricas» de la promoción, con las dudas en `docs/estado.md`;
  - instalador de macOS;
  - API oficial de Instagram, junto con un estudio de si programar desde la web de Instagram o desde Meta Business Suite con Chrome puede sustituir a Publer.
  - TikTok en SocialHub (cuenta personal de Raúl, `@litoques.eldelito`, para las dos marcas) y detalles visuales de «Necesita atención».
- **Ventana del encargo semanal** (decisión de Raúl, 11 nov): las propuestas de W+1 se piden desde el lunes de W a las 18:00 hasta el domingo de W a las 23:59; al guardar una promoción sin margen en su primera semana, o de jueves a domingo, se piden también en el acto, sin duplicar.
- **Merge de las PR #33, #34 y #35** (petición de Raúl, 11 nov): los hizo Claude porque Raúl lo pidió expresamente; la regla general sigue siendo que solo Raúl hace merge.
- **Reloj fijo en las pruebas de integración que crean promociones** (técnica, 12 nov): `PinnedClock` (martes 10:00, Madrid, avanza en tiempo real). Sin él, desde el jueves el guardado pide también las propuestas de la semana siguiente y fallaban 6 pruebas según el día. No es un fallo del código: es el comportamiento decidido el 11 nov.

## Fase 12 · Bloque 2: TikTok y cuenta de Publer por marca (12 nov 2026)

- **TikTok con cuenta personal** (decisión de Raúl): la de empresa exige demostrar que es una empresa real. Se usa la cuenta personal «Lito · Litoques · El DeLito» (`@litoques.eldelito`) para las dos marcas.
- **Públicas desde la primera** (decisión de Raúl): las publicaciones de TikTok salen con privacidad «Todo el mundo», sin pasar por «Solo yo».
- **Sin separación entre marcas** (decisión de Raúl): las dos marcas publican en la misma cuenta de TikTok, sin separarlas.
- **Cuenta de Publer por marca y red** (decisión de Raúl): cada marca indica en su ficha (tarjeta «Cuenta en Publer») el nombre de su cuenta de Publer en Instagram y en TikTok. Dos marcas pueden indicar la misma. Técnica: tabla `brand_publer_account(brand_id, platform, account_name)`, clave (marca, red), sin unicidad sobre el nombre (migración V24); la API es `/api/brands/{id}/publer-accounts`.
- **Los encargos de Publer dicen la cuenta** (decisión de Raúl): «Programar en Publer», «Comprobar publicación» y «Leer calendario» llevan la cuenta (`publer_account`, o `publer_accounts` en el calendario) y `how` dice «en la cuenta «X» de Publer».
- **Comentarios, Dúo y Stitch activados** (decisión de Raúl): en TikTok, además, los sonidos ya van en el vídeo, así que no se añade música. Va en `how` de los encargos de TikTok.
- **Sin cuenta, retenida** (decisión de Raúl): si la marca no tiene cuenta de Publer en esa red, no se crea el encargo. La publicación queda «Retenida» con el motivo visible y «Qué hacer ahora» pide «Indica la cuenta de Publer de {marca} para {red}», con botón a la tarjeta de la ficha. Técnica: estado nuevo `HELD` de la tarea de publicación; se vuelve a probar cada 5 minutos; si Publer deja de llegar a tiempo (8 h antes), se sigue por Publora como siempre.
- **Límite de 10 del plan gratuito** (decisión de Raúl): Publer Free admite 10 publicaciones programadas a la vez por cuenta. Se cuenta por nombre de cuenta (sin mayúsculas) y red, sumando marcas. Con 10 no se crea el encargo: queda en espera, con el motivo visible, hasta que salga alguna. Constante configurable, `socialhub.publer.scheduled-limit`, 10 por defecto. Técnica: solo se cuentan las que SocialHub tiene programadas en Publer (y los encargos en curso); no ve lo que Raúl programe a mano en Publer.
- **Recomendación proactiva** (decisión de Raúl, 12 nov): «Indica la cuenta de Publer de {marca} para {red}» sale en cuanto una marca tiene una promoción activa y le falta la cuenta de Publer de Instagram o de TikTok, aunque aún no haya nada retenido; desaparece al guardarla. Sigue saliendo también si hay publicaciones retenidas por eso (la fila lo dice).
- **Retención y otras incidencias** (revisión): «Retenida: …» solo se anota en la publicación si no tiene otra incidencia; si la tiene, el motivo queda en la tarea (último problema e historial). Al sacarla de «Programada» se quita. Si sigue retenida por el mismo motivo, el motor no guarda ni avisa a la interfaz. Las canceladas que siguen en Publer (aviso «Estaba programada en Publer») cuentan para el límite de 10 hasta que Raúl las borre allí.
- **«Publer lleno» y «Pasar a Publora»** (decisión de Raúl, 12 nov): cuando una cuenta de Publer tiene publicaciones retenidas por el límite, «Necesita atención» muestra «La cuenta «{cuenta}» de Publer está llena: N publicaciones en espera» (suma las marcas que la comparten). El botón «Pasar a Publora» manda ya a Publora las retenidas por el límite de esa cuenta, sin esperar a las 8 h; solo pasan las de marcas y redes con Publora configurada. Si ninguna la tiene, no hay botón y la fila dice «Publora no está configurada para {marca}/{red}». Tras pulsar, cada una sigue el flujo normal de Publora (margen de 6 h; si ya no llega, lo habitual). La fila desaparece cuando ninguna está retenida por el límite. Técnica: `POST /api/publer-accounts/move-to-publora` (`account_name`, `platform`) devuelve `moved`; la alerta lleva `action`.
## Fase 12 · Instalador de macOS (12 nov 2026)

- **Versión 1.0.0 en todos los sistemas** (decisión de Raúl, 12 nov): jpackage en macOS rechaza una versión que empieza por 0 («The first number in an app-version cannot be zero or negative»), así que SocialHub pasa a la 1.0.0 en Windows y macOS. Se cambia en `backend/pom.xml`, `frontend/package.json` y su `package-lock.json`, y en el valor por defecto y el aviso de `instaladores.yml`. El contrato (`contracts/openapi.yaml`) ya decía 1.0.0.
- **Actualizar desde 0.9.x** (técnica): el `.msi` 1.0.0 usa el mismo `UPGRADE_UUID`, y es de versión mayor, así que sustituye a las 0.9.x sin desinstalar. El workflow lo comprueba: instala el `.msi` de la última release anterior y el nuevo encima, y exige que quede solo SocialHub 1.0.0.
- **`.dmg`** (OK de Raúl): con PostgreSQL y FFmpeg de macOS dentro (perfiles del pom), probado solo en la máquina macOS de GitHub: se monta, se copia la app, se abre, se espera a `http://127.0.0.1:8686`, se comprueba PostgreSQL y se cierra. El job falla si no arranca. Datos y registro en `~/Library/Application Support/SocialHub` (ya definido en `AppPaths`).
## Fase 12 · Bloque 4: API oficial de Instagram (12 nov 2026)

Rama `fase-12-instagram`. Plan aprobado por Raúl; lo técnico lo decidió Claude y se indica.

- **Inicio de sesión unificado** (decisión de Raúl): Meta Graph API con `graph.facebook.com`, sobre el porfolio «El DeLito y Litoques». Versión fija y configurable (`socialhub.instagram.version`, por defecto `v23.0`). Permisos `instagram_basic` e `instagram_content_publish`; sin `business_management`, así que no se pueden listar las cuentas.
- **Clave de «usuario del sistema»** (decisión de Raúl): no caduca y vale para las dos cuentas. La pega Raúl en «Agentes y herramientas › Instagram · API oficial». Se comprueba con Meta (`GET /me`) antes de guardarla y vive en `<datos>/secretos/instagram-api.key`, como la de Publora: nunca en la base de datos, en Drive, en el repositorio ni en los registros (técnico: va en la cabecera `Authorization`, no en la URL).
- **Cuenta de cada marca** (decisión de Raúl): la marca guarda el identificador de su cuenta de Instagram (número largo). SocialHub lo valida con `GET /{ig-id}?fields=id,username` y enseña el @usuario. El botón «Comprobar clave» llama a `/me` y a `content_publishing_limit` de cada marca configurada. El estado sale en «Agentes y herramientas».
- **Publicar a la hora** (decisión de Raúl): Meta no programa. Al programarla solo se comprueba que se puede; a la hora SocialHub crea el contenedor, espera `FINISHED` (con reintentos y tope) y llama a `media_publish`. Imagen, carrusel (hasta 20), reel e historia. Respeta el límite de 100 publicaciones en 24 h antes de publicar. «Publicada» solo llega con el id de Meta (`external_id`) y su enlace (`permalink`); si Meta da el id pero no el enlace, queda «Comprobando» hasta tenerlo.
- **Vídeos y reels** (decisión de Raúl): se suben desde el PC con subida resumible (`upload_type=resumable` y `POST rupload.facebook.com/ig-api-upload/{versión}/{contenedor}`, con `Authorization: OAuth`, `offset` y `file_size`).
- **Imágenes: carpeta pública de Drive** (decisión de Raúl, no túnel): Instagram solo descarga imágenes de una URL pública. SocialHub copia el JPEG (convierte PNG con el JDK; WebP no) a `publico/{id-aleatorio}.jpg`, dentro de la carpeta «Encargos» de la marca (técnico: la carpeta exacta se puede cambiar con `socialhub.publishing.public-folder`). Raúl comparte `publico` a mano («cualquier persona con el enlace»). **El enlace lo obtiene Claude en la nube** con su conector de Drive, con el encargo nuevo `socialhub.public-link` (ver `docs/tarea-programada-encargos.md`). Todo va detrás del puerto `PublicMediaHost`. SocialHub borra los archivos al publicar o descartar.
- **Respaldo: Publer** (decisión de Raúl): «API oficial» va primero cuando está configurada (clave y cuenta de la marca) y el tipo lo permite; si no, Publer, como hasta ahora. TikTok no cambia. Si la API oficial falla **antes de la hora** (en el corte previo: clave inválida, cuenta sin configurar, archivos que faltan, enlace que ya no es imagen, enlaces que no llegan o encargo de enlaces con retraso, necesita ayuda o fallido), la publicación pasa a Publer con el motivo en el historial y en «Necesita atención» («API oficial: …»).
- **Nunca dos veces** (decisión de Raúl): si hay duda de si Meta llegó a publicar (tiempo agotado en `media_publish`, o SocialHub se cierra mientras publica), no se reintenta ni pasa a Publer: queda en «Error de publicación» con «Revisar antes de reintentar». Técnico: antes de publicar se deja una marca en la tarea (`publish_started_at`); si hay marca y no resultado, hay duda.
- **Corte previo** (técnico, revisión): en vez de comprobar solo al programar, SocialHub vuelve a comprobar **todo** (clave, cuenta de la marca, archivos y, en imágenes, enlaces ya llegados y verificados) en el corte previo, que es el último momento en que Publer aún llega: normalmente 9 h antes, y antes si el límite de Publer (8 h antes) cae de noche, para que Publer tenga al menos una pasada de Claude con Chrome (8:40-22:40, a y 40) antes de su límite (`PublerRoute.handoverBy`). Si algo falla en el corte, Publer con el motivo. El encargo `socialhub.public-link` tiene como límite ese corte; si va con retraso (`ClaudePickups.overdue`) o vuelve «necesita ayuda» o «fallido», se pasa a Publer en el acto sin esperar al corte. Los enlaces que lleguen tarde se descartan. No cuenta en el límite diario.
- **Cierre de SocialHub** (decisión de Raúl, 12 nov): si SocialHub está cerrado a la hora de una publicación por la API oficial, la publica **en cuanto se abre, sin límite de tiempo** (aunque sea al día siguiente) y avisa en «Necesita atención» de cuánto retraso tuvo («Publicada con 3 h 20 min de retraso»). Ya no hay LEEME por estar cerrado ni abandono a los 10 min. Las 24 h de la comprobación del enlace cuentan desde que se publicó de verdad, no desde la hora prevista. Los tiempos se comparan con el inicio de la vuelta del motor, para que una subida larga de un reel no afecte a otro a la misma hora.
- **Orden de vías** (técnico): la API oficial pasa a ser la primera en el motor (antes de Publer y Publora) y solo se aplica a Instagram. La migración V23 traduce el índice de vía de los trabajos en curso por el nombre de su vía (probado con Flyway), así que no cambian de vía al actualizar.
- **Después del corte** (técnico, revisión): un fallo a la hora (límite diario, contenedor `ERROR`, enlace que ya no es imagen, clave rechazada) ya no puede ir a Publer (necesita 8 h): «Error de publicación» con el motivo, en «Necesita atención», y un LEEME con el texto «la hora ya pasó: publícala tú cuanto antes o cámbiale la fecha».
- **Duda** (técnico, revisión): ante cualquier error de `media_publish` (también un 4xx) se consulta el estado del contenedor: `FINISHED` es un fallo seguro; `PUBLISHED`, otro estado o no poder consultarlo es duda. Si Meta ya dio el identificador, nunca se marca error por falta de enlace o de comprobación: es duda («Meta la publicó con el identificador X; mira Instagram»). «Necesita atención» enseña el aviso entero de las dudas y los motivos de la API oficial.
- **Enlaces de Drive** (técnico, revisión): Claude solo devuelve el id de Drive (`[A-Za-z0-9_-]{10,}`) y SocialHub construye el enlace `https://drive.google.com/uc?export=download&id={id}`; no acepta URL de Claude. El enlace base solo se cambia con un ajuste para pruebas. Si se deshace la transacción o falla el encargo, se borra lo dejado en `publico`.
- **Errores de Meta en español** (técnico, revisión): se pide `locale=es_ES` y se traducen los códigos más comunes (clave, permisos, límites, formato, enlaces); el texto original de Meta queda solo en el registro.
- **Comprobado con Meta real** (12 nov): la cuota es `config.quota_total` = 100 con `quota_duration` = 86400, y Meta acepta los enlaces de Drive `https://drive.google.com/uc?export=download&id=…` (contenedor de imagen en `FINISHED`). Sigue sin probarse una publicación completa.
- **Sin librerías nuevas** (técnico): `HttpClient` de Java, como Publora.

## Fase 12 · Bloque 3: métricas reales de la promoción (12 nov 2026)

Rama `fase-12-metricas`. Respuestas de Raúl a las dudas de métricas y decisión técnica.

- **Las seis cifras** (decisión de Raúl): reproducciones, alcance, me gusta, comentarios, guardados y compartidos. Se quitan de la pestaña «Impresiones», «Interacciones», «Seguidores ganados» y «Clics en el enlace».
- **Totales y comparación por formato y red** (decisión de Raúl): la pestaña «Métricas» de la promoción enseña los totales por red y, debajo, la comparación por formato y red.
- **Mínimo 5 publicaciones** (decisión de Raúl): un grupo (formato y red) con menos de 5 publicaciones medidas se marca «pocos datos»; la cifra se ve igual.
- **Solo a los 7 días** (decisión de Raúl): la métrica se lee una vez, a los 7 días de publicar, sin lecturas intermedias. Sin medir, la pestaña dice «Las métricas se leen a los 7 días de publicar» y cuántas esperan.
- **Redes separadas con total** (decisión de Raúl): columnas Instagram y TikTok y una columna Total.
- **Claude con Chrome** (decisión de Raúl): las cifras las lee Claude con Chrome (`PublicationMetrics`, sin cambios); SocialHub no llama a ninguna API de métricas.
- **Comparación por medias por publicación** (técnica): en la comparación por formato y red se usa la media por publicación (no la suma), para que grupos de distinto tamaño sean comparables. La media y la suma solo cuentan las publicaciones que tienen esa cifra; si ninguna la tiene, queda «Sin dato» (nunca cero). Solo cuentan las publicaciones con métrica leída (DONE); las publicadas sin métrica DONE salen como pendientes.
- **API** (técnica): `GET /api/promotions/{id}/metrics` devuelve `measured`, `pending`, `by_network` (INSTAGRAM, TIKTOK y una última fila TOTAL, con la suma) y `by_format` (formato, red, publicaciones, `low_sample` y la media). No hay migración nueva: usa la tabla `publication_metric` (V20).

## Fase 12 · Cierre (12 nov 2026)

- **Repositorio público** (respuesta de Raúl): el 12 nov el repositorio pasó a ser público porque GitHub Actions se había quedado sin minutos. Raúl acepta que se vean su correo en los commits y el nombre del PC. Los secretos siguen fuera del repositorio.
- **Versión 1.0.0 en todos los sistemas** (respuesta de Raúl): el instalador de macOS (#37) sale ya con la 1.0.0, como el de Windows.
- **Pruebas con reloj fijo** (técnico, #39): las pruebas que fallaban según la fecha usan un reloj fijo (`PinnedClock`).
- **Tareas programadas** (respuesta de Raúl, 12 nov): con su OK se actualizaron «Encargos de SocialHub» (encargo `socialhub.public-link`) y «Publicar con Chrome» (cuenta de Publer del encargo, opciones de TikTok, no programar si falta la cuenta).
- **Carpeta `publico` de El DeLito** (pendiente): El DeLito aún no tiene carpetas en Drive; al crearlas habrá que crear y compartir su `publico`.


## Fase 12 · Ritmo de Claude (12 nov 2026)

Rama `fase-12-ritmo-claude`, versión 1.1.0. Decisiones de Raúl del 12 nov y decisiones técnicas que salen de ellas.

- **Spec por lotes, no por semana** (decisión de Raúl): por promoción, SocialHub pide el spec en cuanto hay **3 o más publicaciones pendientes de contenido** (en «En producción», sin piezas y sin estar ya en un spec pedido o en curso) **o** cuando la más próxima de las pendientes sale en **menos de 3 días** (aunque sean 1 o 2). El spec lleva solo esas publicaciones y sus fechas (`inputs.publications`); ya no hay `inputs.week` ni domingo. Una publicación no entra en dos specs abiertos; si el spec falla del todo o se cancela, sus publicaciones vuelven a contar. Sin publicaciones no se pide (tampoco a mano).
- **Pasadas de Claude cada 5 horas** (decisión de Raúl): nube «Encargos de SocialHub» a las 00:30, 05:30, 10:30, 15:30 y 20:30 y PC «Publicar con Chrome» 20 minutos después (00:50, 05:50, 10:50, 15:50 y 20:50), `Europe/Madrid`. El PC no se apaga nunca. Las horas están en un solo sitio, `ClaudePasses` (antes, `ClaudePickups` y `PcSchedule`); de ahí cuelgan los retrasos (`overdue`, `PcSchedule.late`), el cálculo de «llegarán sobre las…», el corte de Publer (`PublerRoute.handoverBy`) y el de los enlaces de Instagram.
- **Preferencia nocturna** (decisión de Raúl): las pasadas de 10:30 y 15:30 (y 10:50 y 15:50 del PC) solo hacen los encargos **urgentes**: los que vencerían antes de la siguiente pasada de noche. Las de 20:30, 00:30 y 05:30 (y 20:50, 00:50, 05:50) hacen todo. Regla para las dos tareas: «si la hora actual está entre 08:00 y 18:00 en Madrid, haz solo los encargos con urgent=true; los demás déjalos pendientes».
- **Campo `urgent` del encargo** (técnico): `contracts/task-request.v1.schema.json` gana `urgent` (booleano, opcional): **compatible, sigue siendo la v1** (los encargos antiguos no lo llevan y es `false`). Se calcula al escribir el encargo: `true` si tiene «deadline» y la siguiente pasada completa (de las que lo hacen todo) más 10 minutos de margen cae después del límite; sin «deadline» es `false`. Mientras el encargo sigue en Drive, un recálculo cada 5 minutos (`AiUrgency`) reescribe el archivo si pasa a `true` (nunca baja). La base de datos guarda la marca original (migración V25, `ai_request.urgent`) para saber qué pasada le tocaba.
- **Qué es urgente** (decisión de Raúl, 12 nov, sustituye a la regla de solo «deadline»): un encargo es `urgent=true` si (1) **lo pidió Raúl a mano** desde la interfaz («Pedir textos», «Pedir propuestas», investigación, spec a mano, «Volver a ejecutar», reintento que pulsa él): se hace en la siguiente pasada, aunque sea de día; lo que pide SocialHub por su cuenta (propuestas semanales, balance, spec por lotes, textos y revisión automáticos, publicación) no cuenta como a mano, ni el reintento automático; (2) tiene «deadline» y la siguiente pasada completa más 10 minutos cae después (solo «Programar en Publer» y «Enlaces públicos de imágenes»); o (3) es de **contenido** (spec, textos o revisión de calidad) y alguna de sus publicaciones sale en menos de **48 h** desde que Claude puede verlo (ahora + 30 s de envío + 5 min de Drive). El margen se cambia con la propiedad `socialhub.ai.near-content-hours` (48 por defecto). `AiUrgency` sube a urgentes los de contenido pendientes cuando una publicación entra en esas 48 h. El resto espera a la pasada de la noche: textos, propuestas y balance automáticos, comprobaciones, calendario y métricas. Técnicamente: columna `task.manual` (V26) y regla en `AiUrgentRule`.
- **Publer y Instagram con pasadas cada 5 h** (técnico): Publer necesita el encargo antes de 8 h; SocialHub **no lo pide** si ninguna pasada del PC que lo haga cae, con 10 minutos de margen, antes de ese límite (la publicación sigue por otra vía o queda el LEEME). El corte previo (`handoverBy`) sigue dejando una pasada del PC antes del límite de Publer, pero ahora es normalmente más temprano: la última pasada anterior al límite puede estar hasta 5 h antes. Los enlaces públicos de Instagram necesitan una pasada **de la nube** antes de ese corte (que es 30 minutos antes de la del PC, y la de la nube va 20 minutos antes que la del PC): con imágenes hay que programar con bastante más antelación: el plazo mínimo por la API oficial es de **12,6 h a 18,5 h** según la hora de publicación (también en el MANUAL, §6) para que la API oficial llegue; si ninguna pasada llega, ni se pide y se sigue por Publer.
- **Qué cuenta como pendiente** (técnico): «En producción», sin ningún archivo, con la hora de publicación por delante (una ya pasada no se pide) y fuera de cualquier spec abierto (en cola, en curso, en espera, bloqueado o fallido con reintentos) **o ya completado**. Un spec completado sigue cubriendo sus publicaciones aunque Claude se haya dejado alguna: sin eso, hasta que se generan las piezas (otro encargo) se pediría un spec duplicado, o uno nuevo en bucle. **Un spec completado deja de cubrir** una publicación cuando la generación de sus piezas ha terminado (la tarea de piezas anotada en su resultado; si no consta, pasadas 24 h) y la publicación sigue sin piezas (también si vuelve de «Borrador» a «En producción» sin ellas): vuelve a contar como pendiente y entra sola en el siguiente spec con las reglas del lote. Para evitar bucles, como mucho **2 re-pedidos automáticos** por publicación (3 specs completados con ella); después, solo a mano. Si una publicación en producción sin piezas y fuera de cualquier spec abierto sale en menos de 3 días, sale la fila «{título} no tiene contenido» en «Qué hacer ahora», con el botón «Pedir contenido ya» (un spec a mano, urgente, de esa publicación o de las de su promoción en la misma situación). **Las promociones planificadas** piden su spec con las mismas reglas que las activas, sin esperar a que se activen. Un fallo definitivo (sin reintentos) o una cancelación liberan, pero ese mismo lote no se pide solo otra vez hasta pasadas 24 h (a mano sí). Los specs antiguos, con una fecha como dato, cubren las publicaciones de esa semana (de lunes a domingo). Las altas de spec de una promoción se serializan con un cerrojo de la base de datos (a mano y automático no se cruzan), las piezas de un resultado que no son de las publicaciones del encargo se descartan con aviso y un encargo cuyas publicaciones están todas canceladas se cancela en vez de enviarse.
- **Spec a mano** (técnico): sin datos o solo con una fecha, lleva las pendientes de ese momento; con identificadores de publicación, esas (que no estén ya en un spec abierto). Los datos de entrada del encargo pasan a ser los identificadores de las publicaciones. El archivo del spec se llama `spec-<día de creación>.json`.
- **`socialhub.weekly-spec` y `WEEKLY_SPEC` se quedan con su nombre** (técnico): cambiarlo rompería la compatibilidad con encargos ya guardados y con la tarea programada. Solo cambia la etiqueta («spec.json por lotes»). `promo-spec.v1` no cambia.
- **«Especificación en espera» desaparece** (técnico): la fila SPEC_WAITING de «Qué hacer ahora» avisaba de que faltaban publicaciones aprobadas de la semana; con lotes ya no tiene sentido y no se calcula. El valor sigue en la API por compatibilidad.
- **Tareas programadas** (respuesta de Raúl): no se tocan desde la sesión de programación. La sesión principal las actualiza cuando Raúl instale la 1.1.0; los textos están en `docs/tarea-programada-encargos.md`.
- **Sin librerías nuevas.**

## Fase 12 · FFmpeg probado en macOS (12 nov 2026)

- **Causa del «Permission denied»** (técnico): no era un fallo de permisos del código. El paso informativo de la prueba ejecutaba el binario en cuanto aparecía en `runtime/javacpp`, mientras SocialHub aún lo estaba extrayendo; `FfmpegTool.executable()` le pone el permiso de ejecución justo después de extraerlo (y también a `ffprobe`). Con la comprobación del arranque ya terminada, el binario queda `-rwxr--r--` y funciona. No hizo falta cambiar código ni quitar cuarentena (lo extrae el propio proceso, sin atributo de cuarentena).
- **Prueba obligatoria en el `.dmg`** (técnico): con la app instalada y arrancada, el job pasa a modo real, espera la tarea `check-local-tools` del arranque, la relanza por la API (`RERUN`, o `RETRY` si falló) y exige «OK · FFmpeg» en su registro. Después genera con el FFmpeg que SocialHub dejó listo una imagen y un audio de prueba y de ellos un vídeo H.264/AAC de 2 s; comprueba con ffprobe que dura más de 1 s. Si algo falla, el job falla.
- **Resultado:** FFmpeg 8.1.2 (macOS arm64, GPL, con H.264) funciona en la máquina macOS de GitHub; pieza de 2,0 s. Sigue sin probarse en un Mac real de Raúl (no tiene).

## Fase 12 · Usabilidad (12 nov 2026)

Decisiones de Raúl:
- **Carpetas desde una raíz:** en la ficha de la marca, un campo «Carpeta raíz». SocialHub crea en el disco local (sincronizado con Drive) la estructura y rellena los 7 papeles: Material es la propia raíz; `borradores`, `generados`, `aprobados`, `publicados`, `informes` y `encargos`; dentro de `encargos`: `para-claude`, `para-claude-pc`, `de-claude` y `publico`. Lo que ya existe se respeta (nunca se borra ni se mueve nada). Los 7 campos siguen visibles y editables (avanzado). Si la raíz no es accesible, error claro. Sustituye a la «carpeta base» de la decisión del 8 nov (subcarpetas con mayúscula y solo en papeles vacíos).
- **Avisos en la ficha de la marca:** arriba, con lo que falta por completar y un botón que baja a cada tarjeta: identidad (tono y público), carpetas sin configurar o no disponibles, cuenta de Publer de Instagram y de TikTok, cuenta de Instagram de la API oficial (solo con clave de Meta) y compartir la carpeta «publico» (con la API oficial configurada en la marca). SocialHub no puede comprobar el permiso de Drive: «Ya está compartida» lo oculta, se guarda por marca y vuelve si cambia la ruta de Encargos. Sin pendientes, no sale el bloque.
- **Mapa:** no se puede arrastrar ni alejar a zonas vacías. El contenido siempre queda a la vista (sus bordes no pasan del centro) y el zoom mínimo es el de «Encuadrar todo».
- **Importar la identidad desde un .txt** (formato versión 1, en MANUAL.md y `docs/ejemplos/identidad-marca.txt`): campos `## Nombre`, listas con `- `, comentarios `###`. Antes de guardar se enseñan los cambios (antes → después); lo que viene sustituye y lo que no viene se queda. Errores claros (campo desconocido, límites del contrato). «Copiar plantilla» copia una instrucción para una IA más la plantilla con los límites y, si la hay, la identidad actual.

Decisiones técnicas:
- **Raíz con los 7 papeles:** al dar una raíz explícita, los 7 papeles pasan a apuntar a ella (se sustituyen las rutas guardadas; nada en disco se mueve). La raíz no se guarda aparte: la ficha la deduce (Material con Encargos en `encargos` debajo). «Accesible» = existe la unidad de la ruta y, si la ruta existe, es una carpeta.
- **Marca «publico compartida»:** se guarda en `app_setting` (clave `public-share:<marca>`, valor = carpeta de Encargos con la que se marcó), sin migración nueva. Endpoint `/api/brands/{brand_id}/public-share`.
- **Los avisos se calculan en el frontal** con los endpoints que ya existen (sin endpoint nuevo de «pendientes»).
- **Límites del mapa:** se calculan en el frontal (`viewLimits.ts`). El encuadre y el zoom mínimo usan la caja del contenido a nivel de detalle 1; el desplazamiento se limita con la caja del nivel que se ve (ver «Límites del mapa por niveles de detalle», fase 12).

## Fase 12 · Usabilidad 2 (12 nov 2026)

Peticiones de Raúl, 12 nov:
- **Importar identidad en español:** el selector nativo («Choose File / No file chosen») se sustituye por un botón «Elegir archivo .txt» (el input file queda oculto) y, al lado, el nombre del archivo elegido o «Ningún archivo elegido».
- **Vista previa de la importación en tabla:** cabeceras «Campo», «Ahora» y «Después de importar», con la letra normal de la interfaz (no monoespaciada); las listas, un elemento por línea.
- **Cada aviso, en un solo sitio:** en la ficha de una marca, lo que ya sale en «Te falta por completar» no se repite en «Qué hacer ahora». Fuera de la ficha (mapa, otras pantallas) siguen saliendo como antes.

Decisiones técnicas:
- **Filtro en el frontal** (`withoutBrandNotices`, en `Recommendations.tsx`), sin cambiar el backend ni el contrato. Con la ficha de una marca abierta, se quitan de la franja solo las recomendaciones de esa marca que duplican un aviso: `BRAND_FOLDERS_MISSING` (carpetas) y `PUBLER_ACCOUNT_MISSING` de Instagram y TikTok (las únicas redes que avisa la ficha). Identidad, Instagram API y «publico» no tienen recomendación, así que no hay nada que quitar. Se quedan en la franja las propuestas retenidas, Publora (la ficha no la avisa arriba), las de otras marcas y las generales.

Más decisiones de Raúl (12 nov, mismas peticiones):
- **Listas de «Marcas y promociones»:** punto de color pequeño delante del nombre (en la barra ancha se estiraba por una regla de flex), nombre en grande y debajo la cuenta (@…); en promociones, el punto lleva el color de su marca y debajo van la marca y las fechas.
- **Ficha de la marca:** bajo el título, en pequeño, «Identificador: el-delito».
- **Mapa, zoom semántico:** al alejar (nivel 1, por debajo del 72 %) las estaciones muestran solo nombre, estado y número de tareas y avisos (bloqueadas + con error); la promoción, solo marca, estado, nombre, día y el botón; «Necesita atención», solo el número y el primer aviso (sin botones); «Agentes y herramientas», solo los nombres. El detalle completo sale al acercarse. En ese nivel todo el texto mide 42-44 px del lienzo, de modo que al encuadrar mide al menos 12 px en pantalla (comprobado: 1366x768 encuadra al 30 % y 1600x900 al 45 %, sin ningún texto por debajo de 12 px). Las reglas del nivel 1 se limitan al lienzo (`.world`) para que no cambien las fichas que se abren sobre el mapa.

Decisión técnica: el encuadre de 1366x768 queda en el 30 % y no en el 41 %, porque la franja «Qué hacer ahora» le quita altura al mapa; el tamaño de letra se calcula para ese caso, que es el peor.

## Fase 12 · Arquitectura (12 nov 2026)

Decisión de Raúl:
- **Aplicar la auditoría de arquitectura completa (opción c).** Esta PR protege las fronteras con pruebas (reglas de ArchUnit y de Spring Modulith). El paso de `ai`, `pieces`, `tools` y `operations` a hexagonal, los identificadores con tipo y los puertos primarios como interfaces van en la PR siguiente.

Decisiones técnicas:
- Las reglas nuevas que fallen solo por `ai`, `pieces`, `tools` u `operations` se limitan de momento a los módulos hexagonales, con un comentario que lo dice; no se congelan con `FreezingArchRule`.
- **Reglas del dominio** (`ModularityTest`): `dominioSinFrameworks` y `dominioSoloMiraAlDominio`. Los `package-info` quedan fuera de las reglas porque llevan `@NamedInterface` de Modulith. Los eventos de producción pasan a `production.domain.events` (interfaz con nombre `events`); `BrandIdentity` y `EditorialDecision` a `promotion.domain`.
- **`PromotionQueries` no devuelve tipos de `promotion.domain` a otros módulos:** `requirePromotion`, `identityForAi`, `QualityRules` y `DecisionRef`; la vista completa del anillo usa `PromotionView` (adaptador web) con los DTO.
- **ArchUnit 1.5.1 en `dependencyManagement`** y `spring-modulith-api` en lugar de `starter-core`: ArchUnit y el análisis de Modulith ya no van en el jar (118,0 MB a 113,3 MB).
- **`allowedDependencies` en cada módulo** (también `demo`, que no tenía `package-info`). `platform` deja de ser abierto: interfaces con nombre `live`, `observability`, `postgres`, `process` y `desktop`, y `@Modulithic(sharedModules = "platform")`.
- **Documentación de Modulith:** `spring-modulith-apt` en el compilador, prueba `writesModuleDocumentation` y artefacto `modulith-docs-*` en `backend.yml`.
- **Reglas generales:** sin salida estándar, sin inyección por campo, sin `java.util.logging` (regla propia: la de `GeneralCodingRules` no detectó una llamada en la sonda) y la hora solo del `Clock` (`PostgresArchive` lo recibe inyectado).
- **Eventos sin oyente:** se quitan `AiResultApplied` y `TaskCompleted`. El ciclo de beans se corta en `AiHandlers` (busca los manejadores la primera vez que se usan) y desaparecen los `@Lazy` de publicaciones.
- **Pruebas por módulo:** `ProductionModuleTest` (publica `ReviewApproved` al aprobar) y `PublishingModuleTest` (aprobación, aviso de calidad y paso a manual con `Scenario`). Las propiedades van en `@TestPropertySource`, porque `@ApplicationModuleTest` no tiene `properties`.
- **`verify()` ya ejecuta las reglas DDD de jMolecules** (sonda: un agregado que referencia a otro rompe `modulesRespectTheirBoundaries`), así que se quita el `@ArchTest` de DDD duplicado; el hexagonal se deja.
- Ninguna regla nueva falla solo por `ai`, `pieces`, `tools` u `operations`: no ha hecho falta limitar ninguna a los módulos hexagonales.

## Fase 12 · Arquitectura · PR2: ai, pieces, tools y operations a hexagonal (16 nov 2026)

Decisiones técnicas (sin cambios de comportamiento ni de contrato HTTP):
- **Estructura:** `domain` (modelo y puertos secundarios `@SecondaryPort`), `application` (`@Application`, implementa los puertos primarios), `adapter.in` (web, programación, arranque, observación) y `adapter.out` (persistencia, ficheros, ffmpeg, imágenes). La raíz del módulo es su API pública: interfaces `@PrimaryPort` y los SPI (`AiTypeHandler`, `AiContextProvider`).
- **Los `@ApplicationModule` estaban dentro de comentarios javadoc** en `ai`, `pieces`, `tools`, `operations` y `factory`, así que no se aplicaban. Ahora son reales y `allowedDependencies` declara lo que de verdad se usa (`ai::domain` es interfaz con nombre para `pieces`, `publishing` y `factory`).
- **Identificador tipado** `AiRequestId` en el agregado `AiRequest`. El resto se queda como `String` donde el identificador viene del contrato o de otro módulo.
- **Los relojes (`@Scheduled`) de `ai`, `pieces` y `operations` son adaptadores de entrada** (`adapter.in.scheduling`) que llaman a un puerto primario (`AiRounds`, etc.), con las mismas propiedades y valores por defecto.
- **Generación de piezas en `application`:** un adaptador de salida no puede usar el puerto primario de otro módulo (`Ffmpeg`), así que `PieceGenerator` y `Drawing` viven en `pieces.application`; el acceso a ficheros del spec va por el puerto `SpecLoader`.
- **Reglas nuevas en `ModularityTest`:** `aplicacionSinTecnologia`, `entradaSinSalida`, `salidaSinEntrada`, `entidadesSoloEnPersistencia`, `repositoriosJpaSoloEnPersistencia`, `puertosSecundariosFueraDeLaAplicacion`, `puertosPrimariosEnLaRaiz`, `transaccionesFueraDeDominioYEntrada` y `programacionSoloEnAdaptadoresDeEntrada`. `ArchitectureProbesTest` las prueba con clases que las incumplen a propósito (`src/test/java/archprobes`, fuera de `com.socialhub` para que Spring no las recoja): cada regla tiene que fallar nombrando a su sonda.

Excepciones heredadas de esta PR: ninguna sigue viva, las resuelve la PR3 (siguiente sección).

## Fase 12 · Arquitectura · PR3: todos los módulos a hexagonal, sin excepciones (16 nov 2026)

Petición de Raúl: ser muy exigente con la arquitectura. Convierte `promotion`, `production` y `publishing`, y revisa `armory`, `backup`, `demo`, `drive`, `factory` y `platform`. Sin cambios de comportamiento ni de contrato OpenAPI.

Estructura final (igual en todos los módulos):
- **Raíz del módulo = API pública:** solo interfaces `@PrimaryPort`, los SPI que implementan otros módulos (`TaskExecutor`, `PromotionSavedHook`, `AiTypeHandler`…) y tipos de valor públicos (`AiTask`, `TaskRequest`, `ProductionAlert`, `PublishRouteId`, `ResourceUnavailableException`). Ninguna clase concreta con lógica.
- `domain` (sin Spring, JPA ni web), `application` (implementa los puertos primarios; paquete `@Application`), `adapter.in` (web, scheduling, startup, observation) y `adapter.out` (persistencia, ficheros, HTTP, JDBC).
- Las pruebas de cada clase de `application` viven en su paquete (acceden a lo que no es público).

Puertos primarios nuevos (el nombre del puerto es el rol; la clase de `application` conserva el nombre del servicio):
- `production`: `ProductionOrders` (órdenes de la interfaz), `ProductionQueries`, `ProductionTasks` (crear tareas locales), `ProductionAiTasks` (encargos a Claude como tareas) y `TaskRounds` (relojes del motor).
- `promotion`: `PromotionQueries`, `PromotionCommands`, `PromotionActivation`, `PromotionSaveNotes`.
- `publishing`: `PublishingQueries`, `PublishingCommands`, `PublicationQuality`, `EditorialMemory`, `ExternalCalendar`, `InstagramConnection`, `InstagramOAuth`, `PubloraConnection`, `PublerAccounts` y `PublishingRounds` (los cuatro relojes). `PublishRoute.Id` pasa a `PublishRouteId` (la raíz lo expone en `RouteState`).
- `armory`: `ArmoryQueries`, `ArmoryRegistry`. `backup`: `Backups`. `drive`: `DriveCheck`. `demo`: `DemoSeeding`, `DemoSimulation`. `factory`: `FactoryAttention`, `ServicesCheck`.
- `demo` ya no tiene JDBC en la raíz: `DemoData` y los puertos `DemoDatabase` y `DemoDataSource` en `domain`, JDBC y fichero del jar en `adapter.out`, arranque en `adapter.in.startup`.

Relojes: los 10 `@Scheduled` de la raíz pasan a `adapter.in.scheduling` con las mismas propiedades y valores por defecto (`DailyBackup`, `DemoSimulator`, `DriveSchedule`, `ServicesWatchSchedule`, `TaskSchedules` con `poll` y `requeueWhenFoldersAppear`, y `PublishingSchedules` con las rondas de `AutoRequests`, `ExternalCalendar`, `PublicationMetrics` y `PublishingEngine`). La lógica queda en `application`; los relojes que dependen de una propiedad (`socialhub.engine.enabled`, `socialhub.demo.simulate`) llevan la misma condición que su servicio. `platform.live.LiveUpdates` (canal SSE y su latido) es un adaptador de entrada: pasa a `platform.live.adapter.in.web`.

Transacciones solo en `application`:
- `ProductionView` y `PromotionView` ya no abren transacción. El recuento de tareas por estación y los avisos de producción (antes en el adaptador web) pasan a `ProductionQueries.overview()`, `station()` y `alerts()`: la aplicación devuelve vistas de dominio (`ProductionOverview`, `StationSummary`, `TaskCounts`) y el tipo público `ProductionAlert`, y el adaptador solo los traduce a los DTO. La aplicación no depende de `api`.
- `FactoryController` tampoco abre transacción. La composición de «Necesita atención» y «Qué hacer ahora» sale a `factory.application` (`FactoryAttentionService`, `FactoryRecommendations`), con `FactoryAlert` y `Recommendation` en `factory.domain`; el controlador solo compone las vistas de los módulos y traduce a DTO (`FactoryWebMapper`). Se pierde que `/api/factory` leyera todo en una sola transacción de lectura; con READ COMMITTED no daba una foto coherente de todos modos, y cada consulta sigue siendo de solo lectura.
- `ArmoryQueries.blockedServices()` (servicios reales bloqueados) y las vistas `ArmoryView` y `PublicationView` evitan que otros módulos usen los mapeadores y tipos de dominio.

Reglas (`ModularityTest`, todas valen para TODOS los módulos y la lista `CONVERTED_MODULES` ha desaparecido; cada una tiene su sonda en `ArchitectureProbesTest`, con clases que la incumplen a propósito en `src/test/java/archprobes`):
- Dominio: `dominioSinFrameworks`, `dominioSoloMiraAlDominio`; jMolecules `ensureHexagonal`; las reglas DDD van dentro de `verify()`.
- Capas: `aplicacionSinTecnologia`, `entradaSinSalida`, `salidaSinEntrada`, `entidadesSoloEnPersistencia`, `repositoriosJpaSoloEnPersistencia`, `puertosSecundariosFueraDeLaAplicacion`, `puertosPrimariosEnLaRaiz`.
- `transaccionesFueraDeDominioYEntrada`: ni el dominio ni un adaptador de entrada abren transacciones (`@Transactional`, `TransactionTemplate`, `jakarta.transaction`). Precisión: escuchar un evento tras la confirmación (`@TransactionalEventListener`, como hace `LiveUpdates`) no abre ninguna y está permitido.
- `programacionSoloEnAdaptadoresDeEntrada`: todo `@Scheduled` está en `adapter.in`.
- **Nuevas:** `controladoresFinos` (un adaptador de entrada no depende de puertos secundarios, repositorios, entidades, Spring Data ni de `application`: solo de puertos primarios y del dominio de su módulo); `modulosSoloUsanLaApiPublicaDeOtros` (de otro módulo solo la raíz, `domain.events`, `ai.domain` y, desde un adaptador web, las vistas `adapter.in.web`; `platform` y `api` son compartidos); `sinCiclosEntreModulos` (ArchUnit, además de Modulith); `everyModuleDeclaresItsDependencies` (todos los módulos, también `api`, declaran un `@ApplicationModule` real con `allowedDependencies`, nunca abierto).
- La sonda de cada regla debe fallar nombrando su clase; la de módulos nombra `Intruder`, la de ciclos `archprobes.cycle`.

Excepciones: ninguna regla tiene lista de excepciones. Notas honestas, que no incumplen ninguna regla:
- La vista completa del anillo (`/api/factory`) compone, desde `factory.adapter.in.web`, las vistas web de otros módulos (`ProductionView`, `PromotionView`, `ArmoryView`, `PublicationView`, interfaces con nombre `web`). Es lo que permite la regla `modulosSoloUsanLaApiPublicaDeOtros`; ningún otro adaptador puede hacerlo.
- Quedan tipos de valor anidados en puertos secundarios que asoman en puertos primarios (`InstagramAccountRepository.Account`, `PubloraAccountRepository.Account`, `MetricsRepository.Metrics`…). Convendría sacarlos a tipos del dominio; no cambia el comportamiento.
- Los SPI `@SecondaryPort` que implementan otros módulos viven en la raíz del módulo que los llama (`TaskExecutor`, `PromotionSavedHook`, `AiTypeHandler`, `AiContextProvider`), como en la PR2.

## Fase 12 · Pruebas e2e con Playwright (`fase-12-playwright`)

- **Las pidió Raúl:** calidad antes que cobertura. 8 recorridos reales (técnica; carpeta `e2e/`): mapa, alta de marca con carpetas, identidad desde .txt, avisos, promoción y propuestas, Agentes y herramientas, Claude y cierre de la app.
- **Modo real, no demo:** arrancan el jar con la web dentro, PostgreSQL incluido en un puerto libre y una carpeta de datos temporal. Los servicios externos se simulan con carpetas temporales: las de Drive son carpetas del disco y Claude lo hace el propio recorrido, que deja en `de-claude` el resultado que dejaría la tarea programada. No se llama a Meta, Publer ni Publora, ni se guardan claves. Solo se adelantan los envíos y lecturas de Claude (`--socialhub.ai.dispatch-millis` y `read-millis` a 1,5 s).
- **Cada recorrido vigila la consola:** un `console.error` o una excepción sin declarar hace fallar la prueba (`allowConsole` para los esperados, como un 409).
- **Un solo arranque para todos, en orden;** el de cierre va el último y comprueba que no queda ni el jar ni PostgreSQL.
- **`e2e.yml` en Linux** (PR con cambios en `e2e`, `frontend`, `backend` o `contracts`): capturas, trazas y registro de la app como artefacto si falla. En local: `cd e2e && npm ci && npm run e2e:full` (o `E2E_PORT=… E2E_REUSE=1` para reutilizar una app ya arrancada).
- **Arreglos que salieron de las pruebas:** `AiSettingsInput.models` admitía 10 tipos y hay 11 (no se podían guardar los ajustes de Claude); y «Cerrar» no enseñaba «SocialHub se ha cerrado» porque la respuesta 202 sin cuerpo se leía como JSON.
- **Fallos de la app anotados:** se arreglaron en la rama `fase-12-fallos-playwright` (sección «Fallos de las pruebas e2e arreglados», más abajo; «límites medidos al nivel de detalle 1» ya lo estaba en la PR #60).

## Fase 12 · Propuestas vacías (15 nov 2026)

Decisión técnica (error visto en el PC de Raúl: la promoción «Primera» empieza en domingo y Claude contestó con `proposals: []` y el motivo en `summary`):
- **Una lista `outputs.proposals` vacía es una respuesta válida.** La tarea se completa con el texto «Sin propuestas: <summary>» (más los avisos de Claude) y no crea nada. Solo es error si el campo falta o no es una lista.
- El aviso es el resultado de la tarea completada, no un error rojo. No se añade recomendación nueva en «Qué hacer ahora».
- **No se vuelve a pedir:** el registro de encargos automáticos (`AiAutoOrderEntity`) guarda la semana pedida, haya salido con propuestas o sin ellas.
- El contrato `task-result.v1` no exigía `minItems`: no cambia.

Decisión de Raúl:
- **La primera ventana de propuestas se extiende hasta la primera fecha de cadencia con margen.** Si una promoción empieza en un día sin cadencia (p. ej. un domingo con cadencia x/v), la ventana de la primera petición no acaba en el domingo: llega hasta su primera fecha de cadencia con al menos 6 h de margen sobre la recogida de Claude. Ejemplo: «Primera» empieza el domingo 15 nov con x/v a las 19:00 y pide del 15 al miércoles 18 nov. Si la fecha de cadencia cae dentro de la semana, no cambia nada; si la promoción termina antes de esa fecha, la ventana no se extiende (sin propuestas es una respuesta válida).

Decisiones técnicas:
- La cadencia es texto libre: se leen los grupos «días + hora» («L/X/V 19:00», «x/v a las 19:00»; L M X J V S D). Si no se entiende, la ventana es la de siempre.
- La ventana extendida viaja como segundo dato de entrada del encargo (el miércoles, `2026-11-18`); el manejador la usa para `inputs.week.to`, lo ya planificado y para aceptar o descartar las propuestas.

## Fase 12 · Versión visible y numeración de instaladores (15 nov 2026)

Problema (diagnosticado con el registro de Raúl): el instalador que generaba la Action desde `main` salía siempre con la versión por defecto del workflow (1.1.0), igual que la ya instalada. Windows reconocía el mismo producto y entraba en «modo mantenimiento» («Skipping FindRelatedProducts: not run in maintenance mode»): no actualizaba nada. Además la web no enseñaba qué versión estaba en marcha.

Decisiones técnicas (la numeración la propuso Raúl; el resto es técnico):
- **Fuente de verdad: `<revision>` en `backend/pom.xml`** (1.2.0). `<version>` es `${revision}` (Maven 3.5+, sin plugins ni librerías nuevas). Las compilaciones de GitHub la sustituyen con `-Drevision=...`, de modo que el jar lleva la misma versión que el instalador y que enseña la web.
- **Numeración:** release (`publicar`) = la versión exacta que se escribe (vacía: la del pom, 1.2.0); cualquier otra compilación (a mano sin publicar, o PR) = `<mayor>.<menor>.<número de ejecución>`, por ejemplo 1.2.57. Crece en cada ejecución (Windows compara los tres números y el MSI admite hasta 65535 en el último). Consecuencia: tras instalar un 1.2.57 de pruebas, una release 1.2.0 sería menor y no actualizaría; al subir de release hay que subir `<revision>` (1.3.0) o publicar con un número mayor.
- **`UPGRADE_UUID` no cambia.**
- **Commit y fecha de compilación sin librerías nuevas:** goal `build-info` del `spring-boot-maven-plugin` (ya en el pom) con la propiedad adicional `commit`, que el workflow pasa con `-Dsocialhub.commit=<7 primeros caracteres del SHA>` (el de la cabeza de la PR, no el del merge). En local sale `local`. No se añade `git-commit-id-plugin`.
- **API:** `GET /api/system/version` (etiqueta `App`) devuelve `version`, `commit` y `build_time`; solo lectura. Sin `build-info.properties` (IDE) devuelve «desconocida».
- **Web:** `1.2.57 · a1b2c3d` en pequeño junto al nombre, con la fecha en el recuadro del ratón y el detalle (versión, commit, fecha de compilación, modo Real/Demo) al pulsar.
- **Workflow de instaladores:** un trabajo `version` calcula la versión y el commit una sola vez y lo usan Windows y macOS. La prueba de actualización exige que la versión nueva sea mayor que la instalada, instala encima de la release anterior, abre SocialHub y comprueba que la web devuelve la versión y el commit nuevos. La instalación limpia de Windows y el `.dmg` comprueban lo mismo. En macOS no hay actualización real: se arrastra la app y solo se comprueba la versión.

## Fase 12 · Pruebas de los flujos de la aplicación (15 nov 2026)

Matriz completa en `docs/pruebas-flujos.md` (14 flujos: los 12 de Raúl más «vida entera de una publicación» y «copia y restauración con datos de negocio»). Decisiones técnicas, sin librerías nuevas:
- **Pruebas de flujo en `com.socialhub.flows`** con `@FlowTest`: SocialHub entero (PostgreSQL real, modo real), reloj propio `FlowClock` (arranca el mar 10 nov 2026 10:00 y se adelanta a mano) y solo lo de fuera simulado: Claude y Drive (archivos en disco), Meta y Publora (servidor HTTP local), Publer (archivo de resultado de Claude). Un contexto de Spring por clase, cerrado al acabar (`@DirtiesContext`), para no dejar PostgreSQL abiertos.
- **Cierre (`/api/app/shutdown`)** se prueba arrancando SocialHub en un proceso aparte (la llamada hace `System.exit`).
- **Los relojes internos (motor, calendario, métricas) se aceleran por clase** con `@TestPropertySource` en lugar de llamar a sus métodos, para probar el flujo por la API como lo vería la interfaz.
- **Fallos de la aplicación encontrados** (no se han tocado; ver la matriz): el resultado de Claude pisa el texto que Raúl ha escrito mientras tanto; un aviso de calidad aceptado no caduca nunca (duda funcional); la incidencia «Publicación manual con LEEME» queda escrita en la publicación ya publicada.

## Fase 12 · «Conectar con Instagram» (OAuth de Meta) y otros sistemas (15 nov 2026)

Rama `fase-12-oauth`. Decisión de Raúl: botón «Conectar con Instagram» que haga la autenticación de Meta, detecte la cuenta de cada marca y guarde las credenciales; la clave de usuario del sistema se mantiene como alternativa. Lo demás es técnico.

- **Flujo (técnico):** Facebook Login con `graph.facebook.com` (la misma versión fija `socialhub.instagram.version`). Permisos mínimos `instagram_basic`, `instagram_content_publish`, `pages_show_list` y `pages_read_engagement`. `POST /api/instagram/oauth/start` crea un `state` de 32 bytes aleatorios, de un solo uso y con 10 minutos de vida; `GET /api/instagram/oauth/callback` lo comprueba **antes** de llamar a Meta (si no vale, no hay ninguna llamada), cambia el `code` por una clave, esta por una de larga duración (`fb_exchange_token`, unos 60 días; 60 si Meta no dice la duración), lista `/me/accounts?fields=name,instagram_business_account{id,username}` y redirige a `/?instagram=ok|error&message=…`.
- **Dirección de redireccionamiento:** `http://localhost:{server.port}/api/instagram/oauth/callback` (8686). Sale en la tarjeta con botón «Copiar» y ayuda «¿Dónde lo saco?» (Meta for Developers › tu app › Inicio de sesión con Facebook › Configuración › «URI de redireccionamiento OAuth válidas»).
- **Secretos:** App ID, App Secret y la conexión (clave + caducidad + @usuarios, en JSON) viven en `<datos>/secretos/` (`instagram-app-id.key`, `instagram-app-secret.key`, `instagram-oauth.key`), igual que la clave de usuario del sistema: nunca en la base de datos, el repositorio ni los registros. El secreto y las claves van en el cuerpo de un POST o en la cabecera `Authorization`, nunca en una URL; el secreto no vuelve a salir por la API (solo `app_secret_saved`). Al guardar App ID y Secret se comprueban con Meta (`client_credentials`).
- **Qué clave usa la publicación (técnico):** la conexión mientras no haya caducado y, si no, la clave de usuario del sistema (`InstagramCredentials.activeToken`). Una conexión caducada no se usa; si no hay clave del sistema, la ruta queda «no configurada» y la publicación sigue por Publer, como sin clave.
- **Autodetección (técnico):** al conectar, cada marca **sin cuenta** recibe la cuenta cuyo @usuario coincide con su `handle` (sin mayúsculas ni @). No se pisa una cuenta que Raúl puso a mano y es otra. En la ficha, un desplegable con las cuentas encontradas (`GET /api/instagram/accounts`) y el campo manual, que sigue disponible.
- **Caducidad (técnico):** recomendación `INSTAGRAM_CONNECTION_EXPIRING` («La conexión con Instagram caduca en N días» / «ha caducado») cuando quedan 7 días o menos, con botón «Renovar conexión» que lleva a la tarjeta (nuevo destino `INSTAGRAM`), donde «Renovar conexión» repite el flujo con un clic. Si hay clave de usuario del sistema, el aviso lo dice. «Agentes y herramientas» enseña «Conectado con Meta · caduca el …» o «caducó el …».
- **Pruebas:** `InstagramOAuthTest` (Meta simulado con HTTP local: state inventado, repetido y caducado, permiso denegado, código malo, intercambio, larga duración, caducidad, autodetección, renovación, clave del sistema, y que ninguna clave sale en la API ni en el registro); `FactoryRecommendationsTest`; frontal con la API simulada. **Playwright con Meta simulado: no hay infraestructura e2e en `main`** (Playwright solo está en el entorno de Claude, no en el repositorio ni en CI), así que no se ha añadido.

### Estudio: «otros sistemas» (¿se puede hacer lo mismo?)

| Sistema | ¿OAuth hace falta? | Qué exige | Conclusión |
|---|---|---|---|
| **Publer** | No: solo clave de API (Ajustes › API y webhooks › Generar clave, con ámbitos) | API **solo en los planes Business y Enterprise**; Raúl tiene el plan Free. [Cómo acceder a la API](https://publer.com/help/en/article/how-to-access-the-publer-api-1w08edo) · [Autenticación](https://publer.com/docs/getting-started/authentication) | No se implementa: exige un plan de pago (prohibido sin autorización expresa). Hoy Publer se maneja con Chrome. Si Raúl decide pagar Business, sería una vía por clave, sin OAuth |
| **Publora** | No: clave de API (ya integrada, `PubloraService`) | La clave de «API» en su panel. [Autenticación](https://docs.publora.com/authentication) (no se pudo abrir en esta sesión; lo confirma la integración que ya funciona) | Ya hecho: no hay OAuth que añadir |
| **TikTok** (Content Posting API) | Sí: OAuth 2.0 con Login Kit | App de TikTok for Developers con los productos Login Kit y Content Posting API y el permiso `video.publish` (o `video.upload` para dejarlo en borradores). **Auditoría de la app**: hasta pasarla, los clientes sin auditar solo pueden publicar con visibilidad privada (`SELF_ONLY`) y como mucho 5 usuarios cada 24 h; la auditoría exige que la app sirva a creadores en general, **no** a uso interno o de pruebas. Redirect URI propia (puede ser `localhost`). [Guía de contenido](https://developers.tiktok.com/doc/content-sharing-guidelines) · [Solicitud de auditoría](https://developers.tiktok.com/application/content-posting-api) · [Publicar directo](https://developers.tiktok.com/doc/content-posting-api-reference-direct-post) | No se implementa: para publicar en público hace falta una auditoría que una herramienta personal difícilmente pasa; sin ella todo sale privado. TikTok sigue en Publer. Se puede reabrir si Raúl quiere probar la solicitud de auditoría |
| **Google Drive** | No hace falta | SocialHub y Claude usan carpetas sincronizadas por Google Drive para escritorio; el enlace público de las imágenes lo obtiene Claude con su conector | Nada que hacer. La API de Drive con OAuth exigiría un proyecto de Google Cloud y pantalla de consentimiento con permisos sensibles, sin aportar nada |

**Conclusión:** no hay ningún otro sistema donde un OAuth sea posible y útil sin requisitos externos (plan de pago o auditoría de TikTok), así que solo se implementa el de Meta. Cada uno queda documentado con sus enlaces.

## Fase 12 · Claridad (15 nov 2026)

Hallazgos de Raúl al usar SocialHub de verdad. Decisiones (técnicas, a partir de lo que pidió Raúl):
- **Editar y «Nueva publicación»:** la página baja suavemente al formulario y pone el foco en su primer campo editable; al «Cerrar» o «Guardar» vuelve a la fila. Con «reducir movimiento» en el sistema el salto es directo.
- **Control de calidad:** explicación dentro del bloque («¿Qué es esto?», qué hace Aceptar, «Comprobar de nuevo» y «Revisar con Claude») y una frase de «qué hacer» por cada comprobación. El cuadro «Archivos» ya no habla de spec.json.
- **Avisos nuevos** (solo en «Qué hacer ahora» y «Te falta por completar»): identidad de la marca incompleta (tono, público o temas que no se tocan; en la ficha, con botón «Importar desde .txt») y publicaciones de camino a publicar sin 6 horas de margen o con la hora ya pasada. Ya existían y no se duplican: cuenta de Publer, cuenta de Instagram para la API oficial y publicaciones en producción sin contenido a menos de 3 días. «Temas que no se tocan» vacío cuenta como identidad incompleta: si una marca de verdad no tiene ninguno, el aviso no se va hasta que se escriba algo.

## Fase 12 · Arreglos de los flujos (15 nov 2026)

Rama `fase-12-arreglos-flujos`. Los puntos 2 y 4 son decisión de Raúl; el resto, técnica.

- **Textos de Claude que pisaban el texto de Raúl (flujo 6, técnica).** `PublishingService.applyTexts` ya no sustituye un texto o unos hashtags de Raúl. Es «de Raúl» lo que existe y no coincide con la última propuesta de Claude sin tocar (`Publication.hasOwnText`: el texto o los hashtags están y son distintos de `aiCaption`/`aiHashtags`). En ese caso el texto de Claude no se aplica: se anota en la incidencia de la publicación («Claude propuso otro texto, que no se ha aplicado porque ya habías escrito el tuyo: «…» #…»), que Raúl ya ve y puede copiar, y el resultado del encargo dice cuántos no se aplicaron. Si Raúl no ha tocado lo de Claude (o lo descartó), un resultado nuevo sí lo sustituye. Sin pantallas ni contrato nuevos. Limitación asumida: no hay «texto desde que se pidió el encargo» guardado, así que pedir a mano «Textos» de una publicación que ya tiene texto de Raúl también deja la propuesta en la incidencia, no la aplica.
- **Aceptar un aviso de calidad caduca (flujo 7, decisión de Raúl).** Cualquier cambio de texto, hashtags o archivos de la publicación (edición, descartar el texto, asociar o quitar un archivo, piezas generadas, texto nuevo de Claude) borra las aceptaciones de esa publicación (`QualityService.invalidateAcceptances`) y los avisos se comprueban de nuevo: reaparecen si siguen fallando. Cambiar otra cosa (título, hora) no las anula; guardar el mismo texto tampoco. Los avisos de la revisión de Claude siguen hasta la siguiente revisión, pero su aceptación también caduca. La ayuda del control de calidad, el aviso junto a cada aceptación y el manual lo dicen.
- **Incidencia «Publicación manual con LEEME» (flujo 9, técnica).** Al confirmar la publicación (`PublishingEngine`, los tres caminos que la dan por publicada) se quita esa incidencia: ya no hay nada que hacer a mano. Las demás incidencias no se tocan.
- **Ronda semanal W+1 tras la ventana ampliada (decisión de Raúl).** Cuando la primera ventana de propuestas se amplía más allá del domingo, se anota hasta dónde llegó (`ai_auto_order` con tipo `FIRST_WINDOW_END` y esa fecha, sin migración) y el encargo de W+1 de esa promoción empieza el día siguiente: lleva un tercer dato de entrada (el primer día) y `WeeklyProposalsHandler.windowStart` lo usa en `inputs.week.from`, en lo ya planificado y para descartar lo anterior. Si la ventana cubre toda W+1, no se pide. La ronda pide antes la primera semana que W+1.
- **Tarjeta «Instagram · API oficial» siempre «en espera» (técnica).** `ServicesWatch.refresh` llama a `InstagramService.check()` una vez cuando hay clave y no hay comprobación vigente (`hasCheck()`, tras reiniciar o guardar clave o cuenta). `check()` captura cualquier fallo y deja siempre su resultado, así que no hay bucle: la siguiente llamada solo ocurre tras otro cambio. Una llamada a Meta por cambio.
- **«Conectar con Instagram» desactivado (técnica).** Mientras falten el App ID y el App Secret se ve junto al botón «Para conectar, primero guarda el App ID y el App Secret de tu app de Meta (arriba).» (y, si hay clave del sistema, «Mientras tanto, SocialHub ya usa la clave de usuario del sistema.»). Si Meta falla al empezar la conexión, el error se pinta en la tarjeta (`role="alert"`), con prueba.

## Fase 12 · Límites del mapa por niveles de detalle (rama `fase-12-limites-mapa`, técnica)

- **Límites del mapa por niveles de detalle.** Los límites se medían siempre con la caja del nivel 1, pero cada nivel tiene tarjetas de otro tamaño (con muchas tareas, lo que se ve a niveles 2 y 3 puede salirse de esa caja; a la inversa, el nivel 1 usa letra grande y su caja es mayor que la del nivel 3), así que no se podía llegar a los bordes o la pantalla quedaba vacía. Ahora hay una caja por nivel: la del nivel 1 sigue sirviendo para «Encuadrar todo», el zoom mínimo y `fitScale` (el encuadre no cambia); el desplazamiento (`clampView`) usa la caja del nivel de detalle que se ve (`boxForLevel`), medida en los tres niveles al encuadrar y al cambiar los datos. Se probó primero la unión de las tres cajas, pero con ella el contenido del nivel 3 (más pequeño que el 1) dejaba la pantalla vacía en el borde. La regla «el borde no pasa del centro» se mantiene: basta para ver entero cada borde. Las cajas ignoran los elementos ocultos en cada nivel. `flyToStation` (y con él las tarjetas de «Qué hacer ahora» y las tareas) no cambia: el límite se aplica en cada fotograma. Se quita el `test.fail` del recorrido «acercar al máximo con el mapa arrastrado al borde» y se añade otro que llega a cada borde con el zoom al máximo.

- **Recorrido e2e «Avisos» que fallaba de lunes a miércoles (técnica; era la prueba, no la app).** La promoción de la prueba empezaba «hace 3 días». Por decisión de Raúl (ver «primera semana»), la primera semana de una promoción es la de su fecha de inicio: si esa semana ya terminó (de lunes a miércoles, 3 días atrás cae en la semana anterior) no se piden propuestas, no hay encargo retenido y no sale «Las propuestas de … no pueden salir». Falló desde la medianoche de Madrid del lunes 16 nov, también en `main`. Ahora las promociones de esa prueba empiezan hoy (`daysFromToday(0)`, hora de España), así que no depende del día de la semana. Pendiente de Raúl, si quiere: una promoción dada de alta con inicio en una semana pasada no recibe propuestas de la semana en curso hasta el lunes a las 18:00 (para W+1); no se ha cambiado.
- **«Encuadrar todo» en los recorridos e2e:** la comparación con el encuadre inicial admite un 5 % de zoom y 25 px de posición (la franja «Qué hacer ahora» cambia el alto del mapa y se actualiza sola), en vez de 0,005 y 2 px.

## Fase 12 · Fallos de las pruebas e2e arreglados (rama `fase-12-fallos-playwright`)

Decisión técnica (los seis fallos que anotó la fase de Playwright; las pruebas e2e ya exigen lo correcto, sin `test.fail` ni tolerancias):
- **Ficha de marca sin conexión de Meta:** la tarjeta de Instagram de la ficha primero pregunta el estado (`GET /api/instagram`) y solo pide la lista de cuentas (`/api/instagram/accounts`) si hay conexión vigente o clave del sistema (`configured`). Sin ellas no se hace la petición, así que no hay 400 en la consola. El contrato y el backend no cambian. Se quitó la tolerancia de `e2e/support/fixtures.ts`.
- **Cierre lento:** al apagarse la app (`ContextClosedEvent`), `LiveUpdates` termina las conexiones de «En directo» (SSE). Tomcat ya no espera a que acaben: con una pestaña abierta, el cierre pasa de 30 s a menos de 2 s. El navegador, al ver cortada la conexión, reintenta, pero la web ya muestra «SocialHub cerrado».
- **Zoom mínimo de la rueda:** no se pudo reproducir el 2 % de diferencia; con la medida por niveles de la PR #60 el mínimo coincide con el encuadre. La prueba ahora lo exige con 0,1 % de margen.

Cambios en la interfaz:
- **Panel lateral y «Agentes y herramientas»:** al abrir una herramienta (desde la lista, el buscador, un aviso o «Qué hacer ahora») el mapa se desplaza, sin cambiar el zoom, lo justo para que la lista quede entera a la vista a la izquierda del panel. Así se puede pasar de una herramienta a otra sin cerrarlo. Si ya se veía entera, no se mueve.
- **Letra del mapa alejado:** los textos del nivel 1 pasan de 42-44 px a 46-48 px del lienzo y el número de avisos de cada estación (`.badge`) de 26 px a 46 px (el círculo, de 44 a 64 px). Con el encuadre típico de 1366x768 (zoom 0,27-0,30) todo mide al menos 12 px en pantalla. La prueba exige 12 px, también para el `.badge`.
- **Tarjetas del centro del anillo con 3 o más promociones** (opción más conservadora, sin rediseñar): «Necesita atención» pasa a la tercera columna y las promociones se reparten en las otras dos, en tantas filas como hagan falta. Con 3 o más, cada tarjeta se compacta para caber en su fila: marca, estado y nombre en el nivel alejado (sin la fase ni el botón), y a más zoom se quitan además el calendario, las barras y los datos; se sigue entrando al centro de control con un clic o Intro. Con 5 o más (3 filas) se quita también el estado. Con 1 o 2 promociones no cambia nada. Más de 6 promociones siguen sin caber del todo (se recortan): haría falta un diseño nuevo (paginar o desplazar), que se decidirá con Raúl si llega a pasar.

## Fase 12 · Identidad: «temas que no se tocan» vacío es válido (rama `fase-12-identidad-vetados`, decisión de Raúl, 16 nov 2026)
- Un campo «temas que no se tocan» (`forbiddenTopics`) vacío significa que no hay temas vetados y **no cuenta como identidad incompleta**. Los huecos de la identidad son solo el tono y el público (`PromotionQueries.identityGaps`, aviso de la ficha en `BrandNotices` y recomendación `IDENTITY_MISSING`).
- Si no queda ningún hueco, el aviso «identidad incompleta» no sale. Textos, contrato, MANUAL y TUTORIAL ajustados; pruebas del backend, del frontal y e2e actualizadas.

## Fase 12 · Pruebas de mutación con PIT (15 nov 2026)

Decisión de Raúl:
- **Calidad de pruebas, no cobertura:** pitest-maven con el plugin JUnit 5 (gratuitos, autorizados). Pendiente de su OK: imponer el umbral del 75 %.

Decisiones técnicas:
- **No va en `verify`:** `mvn -Ppit-unitarias test-compile org.pitest:pitest-maven:mutationCoverage`. Informe HTML y XML en `backend/target/pit-reports`. Se excluyen la API generada (`com.socialhub.api.*`), los `*MapperImpl` y la clase de arranque; `lombok.config` marca el código generado.
- **Solo pruebas unitarias (`-Ppit-unitarias`):** medido con datos, con las pruebas de Spring y PostgreSQL cada mutante que sobrevive a las unitarias reinicia contexto y base de datos. En GitHub (Linux) la pasada completa murió dos veces a los ~47 min (`The runner has received a shutdown signal`) con decenas de minions en `TIMED_OUT` y procesos `postgres` huérfanos. Con el perfil, la pasada completa tarda 12 min en un portátil de 2 CPU. Consecuencia: el código que solo cubren las pruebas de integración cuenta como «sin cobertura», así que el porcentaje es un suelo.
- **Linux, no Windows:** PostgreSQL incluido arranca sin root en el runner de Ubuntu (las pruebas pasan en Linux). Hace falta instalar las bibliotecas del FFmpeg incluido (`libxcb1 libxcb-shm0 libasound2t64 libpulse0 libva2 libva-drm2`); sin ellas fallaban `PieceGeneratorTest` y `TaskEngineTest`.
- **Por PR (`mutacion.yml`):** solo las clases de producción añadidas o modificadas respecto a main (`targetClasses` calculadas del diff, con `*` para las internas). **Informativo:** el umbral sale de la variable del repositorio `PIT_UMBRAL` (vacía = 0). Para imponer el 75 %, Raúl pone `PIT_UMBRAL=75`.
- **Semanal (`mutacion-semanal.yml`):** lunes 03:00 UTC, o a mano; pasada completa sin umbral, informe como artefacto y tabla por módulo en el resumen del trabajo (`.github/scripts/resumen-mutacion.py`). Se prueba también al cambiar su propio archivo.
- **Primera medición (solo unitarias, 4089 mutantes):** ver «Estado» en `docs/estado.md` / PR #51. Total 26 %. Lejos del 75 %: por eso el umbral no se impone de momento.

## Fase 12 · Zoom mínimo del mapa = encuadre vigente (16 nov 2026)

Decisión técnica (fallo intermitente de `01-mapa.spec.ts` «límites de arrastre y de zoom», también en main):
- **Causa:** el zoom mínimo (`minScale()`) se calcula en vivo con el alto disponible, pero el mapa solo se volvía a encuadrar con `hasNext` (recomendaciones sin filtrar) y con `resize` de la ventana con 150 ms. La franja «Qué hacer ahora» también cambia al filtrar avisos de la marca abierta, al desplegar «Ver N más» o al llegar las recomendaciones después de cargar: el alto del mapa cambiaba sin encuadrar. El recorrido guardaba el encuadre de antes (`fitted`) y lo comparaba con un mínimo ya recalculado (≈2,5 % por debajo).
- **Arreglo:** un `ResizeObserver` sobre el mapa (sustituye al efecto de `hasNext` y al de `resize`): al cambiar su tamaño se vuelve a medir y, si la vista estaba en el encuadre (`lastFit`), se vuelve a encuadrar; si no, solo se acota. Así el mínimo y el encuadre salen del mismo alto y la misma caja.
- **Prueba:** el recorrido compara el mínimo alcanzado con la rueda con el de «Encuadrar todo» en ese momento, con tolerancia fija del 0,1 %, sin la comparación con un valor viejo. Prueba unitaria en `viewLimits.test.ts`.

## Fase 12 · Registros de instalación, arranque y uso (rama `fase-12-registros`, técnica; a raíz de una instalación que se quedó a medias)

Problema: a Raúl se le quedó SocialHub sin arrancar tras una instalación a medias (faltaba `socialhub.jar`, Windows pidió reiniciar) y no había ningún registro de la instalación ni del arranque; el único (`socialhub.log`) solo existe con la aplicación ya en marcha.

**Instalador (A)**
- Un `.msi` no registra solo. El workflow publica junto al `.msi` (mismo artefacto y release) `Instalar SocialHub (con registro).cmd` y `Desinstalar SocialHub (con registro).cmd` (fuente en `scripts/windows/instalador/`): `msiexec /l*v` a `%LOCALAPPDATA%\SocialHub\logs\instalacion-<fecha-hora>.log` (y `desinstalacion-…`). Crean la carpeta, localizan el `.msi` por la carpeta del propio `.cmd`, no piden ni escriben contraseñas, y al acabar enseñan el registro y el código de salida (explican 0, 3010, 1603…). El de desinstalar busca el código de producto en el registro de Windows (solo lectura), así no depende de tener el mismo `.msi`. ASCII y CRLF (la CI lo comprueba); `/silencioso` para las pruebas.
- **¿Sin lanzador?** Se valoró la política de Windows Installer `Logging` (`HKLM\Software\Policies\Microsoft\Windows\Installer`, valor `voicewarmupx`): hace que todo `.msi` registre en `%TEMP%\MSI*.LOG`. **No se hace**: exige escribir en `HKLM` (tocar el sistema de Raúl) y afecta a todos los instaladores del equipo. Tampoco se cambia el WiX que genera jpackage (`--resource-dir`) para registrar desde el propio `.msi`: no registraría el caso que importa (instalación que falla) y complica el mantenimiento. Queda como apoyo el Visor de eventos (origen `MsiInstaller`), documentado en el manual.
- La CI ya instalaba con `/l*v`; ahora todos los `msiexec` de la prueba registran (instalar versión anterior, actualizar, instalar, desinstalar) en una carpeta y se sube como artefacto `registros-instalacion-windows` aunque falle (con los registros de SocialHub y los eventos `MsiInstaller`). El workflow se prueba solo al cambiarse en una PR, que es como se prueba esto. Además prueba los dos `.cmd` (instalan y desinstalan de verdad, la carpeta de registros se crea sola y los registros tienen contenido).
- Documentado en `MANUAL.md` y `docs/TUTORIAL.md`: cómo instalar con registro, dónde mirar y que, si Windows pide reiniciar, primero se cierran SocialHub y Chrome.

**Ejecutable (B)**
- Registros en `%LOCALAPPDATA%\SocialHub\logs` (macOS: `~/Library/Application Support/SocialHub/logs`). En macOS no se pasa `-XX:ErrorFile` (la ruta lleva un espacio y el lanzador parte las opciones por los espacios): el informe de fallo fatal queda en la carpeta temporal y se recoge al abrir.
- `arranque.log` (nuevo, escrito a mano sin Spring ni Logback: `platform/diagnostics/StartupLog`): versión, SO, Java, carpeta de datos, opciones de la JVM, PostgreSQL arrancando y en marcha, Flyway por base de datos, puerto y «listo»; si el arranque falla, la traza. Recoge también la salida estándar y de error de la JVM (en la aplicación instalada no hay consola), línea a línea y sin secretos. Solo se activa con `-Dsocialhub.desktop=true` (no en desarrollo ni en pruebas). Se aparta a `arranque.1.log` si pasa de 2 MB. La consola de Spring pasa a nivel WARN en el modo instalado para no duplicar `socialhub.log`. Se apaga el banner.
- **`--win-console` no**: abriría una ventana negra en cada arranque. En su lugar, la redirección se hace desde Java en `main` (antes de nada).
- **Fallos fatales de la JVM:** `-XX:ErrorFile=$LOCALAPPDATA\SocialHub\logs\hs_err_pid%p.log` en las opciones de jpackage. El lanzador de jpackage expande variables de entorno `$VAR` en `--java-options` (probado en Linux con jpackage 25; en Windows lo comprueba la CI mirando `arranque.log`). Si la JVM no pudo escribir ahí, deja el informe en la carpeta de trabajo o en la temporal; al abrir, SocialHub recoge de ahí los que nombran a SocialHub, avisa en `arranque.log` y conserva los 10 últimos y 60 días.
- **Falta de memoria:** **no** `-XX:+HeapDumpOnOutOfMemoryError`. Un volcado pesa lo que el montón (gigas, hasta un cuarto de la RAM), llenaría el disco y contiene datos personales y claves en claro. Se deja solo el aviso: el manejador global registra la falta de memoria con la memoria en uso y el máximo. **Registro del recolector (`-Xlog:gc`) no:** poca utilidad para este caso y la ruta de Windows con `C:` choca con el separador `:` de `-Xlog`.
- **Manejador global** (`Thread.setDefaultUncaughtExceptionHandler`, `UncaughtExceptionLogger`): hilo y traza a `arranque.log` y `socialhub.log`; nunca lanza. `main` también registra cualquier fallo antes de relanzarlo.
- **En uso:** errores de la app en `socialhub.log` (INFO). Filtro `ApiErrorLogFilter`: 5xx de la API con método, ruta y mensaje de la excepción, sin la consulta (`?…`) ni cuerpos; no registra el 503 de «SocialHub está parado». Las excepciones de tareas programadas ya las registra Spring como ERROR y la tarea sigue programada; una prueba lo vigila.
- **Rotación:** `socialhub.log` a 10 MB por archivo, 30 días y tope total de 300 MB (viejos en `.gz`, limpieza al arrancar). `pg_ctl.log` y `postgres.log` (que solo crecían) se apartan a `.1` al abrir si pasan de 20 MB, con PostgreSQL parado; su contenido y sus nombres no cambian.
- **Sin secretos:** `SecretRedactor` tapa `clave=valor`, JSON `"token":"…"`, `?key=`/`?code=`, `Bearer …` y formatos conocidos (Google, GitHub, OpenAI, Slack, Meta, JWT). La expresión vive en `application.yml` (`socialhub.logging.redaction-regex`, sin llaves ni comillas porque rompen un patrón de Logback) y Logback la aplica al mensaje y a la traza de `socialhub.log`; `arranque.log` y la salida estándar pasan por la misma expresión en Java. Pruebas: misma expresión en Java y en el yml; con Spring de verdad y el registro en archivo, ningún secreto de la lista aparece en `socialhub.log` ni en una traza.

**Pantalla (C):** en «Operaciones externas» (ya existía), la ruta de la carpeta de registros y el botón «Abrir carpeta de registros». API: `GET /api/app/logs` (ruta) y `POST /api/app/logs/open` (con la cabecera de protección; no recibe ninguna ruta y lanza el explorador sin intérprete de órdenes). Nada más: sin pantalla nueva.

**Límites conocidos:** si falta `socialhub.jar` o el lanzador no puede crear la JVM, el `.exe` de jpackage solo enseña su propio aviso y no hay Java en marcha que registre nada: ahí vale el registro de la instalación. El mensaje nativo de la JVM (avisos de HotSpot) sigue yendo al descriptor nativo, que Java no puede redirigir sin `-Xlog`.

## Fase 12 · Desplegables en lugar de texto libre (16 nov 2026)

Petición de Raúl: los campos que son una elección entre opciones cerradas deben ser desplegables. Auditados todos los formularios del frontal (decisión técnica salvo lo marcado como duda):
- **Convertido:** publicación (editor) · «Vía» pasa de texto a desplegable con `API oficial`, `Publer`, `Publora` (los nombres de `PublishRoute.Id` del backend, constante `PUBLISH_ROUTES` en `model.ts`). Si la publicación trae otro valor (p. ej. antiguo), se conserva como opción para no perderlo.
- **Ya eran desplegables:** plataforma, «Empieza como», motivo de rechazo, marca y estado de la promoción, tipo/modelo/dónde/origen de las filas de promoción, modelo y tipo de encargo de Claude, promoción en encargos, sistema en operaciones, cuenta de Instagram detectada, cuenta de Publora por red, agente de la estación.
- **Se dejan como texto (valor libre legítimo):** cuenta de Publer (nombre tal como sale en Publer), ID de cuenta de Instagram (alternativa a la detectada), cadencia, «Cuándo» de automatizaciones, rutas de carpetas, nombres, hitos, parámetros, «Vía» de las vías de la promoción (nombres libres como «Publer por Chrome»), situación y notas.
- **Duda para Raúl:** «Tipo» de publicación (Carrusel, Historia, Reel, Clip…): hoy es texto con sugerencias y el backend no lo valida; Claude puede proponer otros tipos. No se ha cambiado.

## Fase 12 · Vista previa de la publicación (16 nov 2026)

Decisiones de Raúl:
- **La vista previa va dentro del editor de cada publicación, sin pantallas nuevas:** «Cómo queda» (carrusel, imagen o vídeo con el texto y los hashtags debajo, con la proporción y la estructura de Instagram o TikTok, sin logos ni marcas), los archivos abribles uno a uno (imagen ampliada, vídeo con reproductor) y, si está publicada, el botón «Ver en Instagram/TikTok» con el enlace que SocialHub guardó al confirmarla. Sin enlace no hay botón y el editor dice por qué. Sin archivos dice «Aún no hay archivos» y el motivo.
- **«Tipo» es un desplegable** con Carrusel, Historia, Reel y Clip (los tipos que ya usan el spec de piezas y el control de calidad) y «Otro…», que deja escribir otro tipo para no perder los que proponga Claude.
- **«Vía» solo ofrece las válidas para la red:** Instagram, API oficial, Publer y Publora; TikTok, solo Publer (la API oficial no existe para TikTok y Publora no se usa allí). Al cambiar de red, si la vía elegida ya no vale, pasa a Publer.

Decisiones técnicas:
- **`GET /api/publications/{id}/files/{file_id}/content`** (contrato `Publications`), solo lectura. El `file_id` es un identificador opaco (los 16 primeros caracteres hexadecimales del SHA-256 de la ruta, `PublicationFile.id()`), que devuelve el listado de archivos junto con `kind` (IMAGE, VIDEO u OTHER) y `mime_type`. La ruta nunca viene del cliente: el puerto primario `publishing.PublicationMedia` busca el archivo entre los asociados a esa publicación en la base de datos, resuelve su ruta real (`toRealPath`, que quita `..` y enlaces) y la vuelve a comprobar contra las carpetas de la promoción (las mismas que al asociar el archivo, con la de «Generados» entre ellas). Todo lo demás da 404: archivo de otra publicación, identificador inventado, archivo fuera de las carpetas (aunque se asociara antes de cambiar las carpetas), archivo que ya no existe o que no es imagen ni vídeo. Nunca se expone una ruta absoluta en el error.
- **MIME por extensión** (jpg, jpeg, png, webp, gif, mp4, m4v, mov, webm), con `X-Content-Type-Options: nosniff`. **Range** lo resuelve Spring al devolver un `Resource` (206 con `Content-Range`, 416 si no cabe): el vídeo no se descarga entero, el reproductor lleva `preload="none"` y el navegador lo pide a trozos al darle al play.
- Adaptador web fino (`PublicationsController` solo usa el puerto); sin librerías nuevas ni excepciones nuevas en `ModularityTest`.
- Los archivos del editor se cargan una sola vez y los comparten la vista previa y el panel «Archivos».
- Pruebas: `PublicationFileTest`, `PublicationPreviewFlowTest` (200 con MIME, 206 con Range, 416, otra publicación 404, id inventado 404, intentos de path traversal rechazados, archivo que no es imagen ni vídeo 404, archivo fuera de las carpetas 404), pruebas del frontal y el recorrido e2e `08-vista-previa` (el de cierre pasa a `09-cierre`, que tiene que ir el último).

## Fase 12 · Funciones finales (16 nov 2026, decididas por Raúl el 16 nov)

Rama `fase-12-funciones-finales`: una sola PR que reúne los seis puntos (las ramas `fase-12-arranque-bandeja`, `fase-12-actualizaciones` e `fase-12-instagram-metricas` se unieron aquí).

Decididas por Raúl el 16 nov: (1) SocialHub arranca con Windows en segundo plano, con interruptor; (2) icono en la bandeja con «Abrir SocialHub» y «Cerrar»; (3) métricas de Instagram por la API oficial de Meta, con respaldo de Chrome y nunca cifras inventadas; (4) «Conectar con Instagram» y «Renovar conexión», con aviso de caducidad; (5) aviso de versión nueva de GitHub Releases, sin autoinstalar; (6) «Textos» a mano sustituye el texto de Raúl. Técnica: el interruptor de arranque está en «Ajustes generales» (Copias de seguridad) y en el detalle de la versión (componente `AutostartSwitch`).

- **«Textos» pedidos a mano sustituyen el texto de Raúl** (decidido por Raúl el 16 nov). Pedirlos a mano es una orden explícita. El encargo lleva ahora `origin` (`manual` o `auto`; campo opcional de `task-request` v1, sin cambiar de versión; sale de la marca `manual` de la tarea). Solo con `origin = manual`, `CaptionsHandler` aplica el texto de Claude aunque haya texto propio (`Publication.hasOwnText`) y guarda el texto previo en la publicación (migración V29: `previous_caption`, `previous_hashtags`). La publicación ofrece «Recuperar mi texto anterior» (`POST /api/publications/{id}/previous-text-restorations`). Con `origin = auto` no cambia nada: no se pisa y el texto de Claude va a la incidencia.

## Fase 12 · Abrirse con Windows en segundo plano e icono en la bandeja (16 nov 2026, decididas por Raúl el 16 nov)

Rama `fase-12-arranque-bandeja`. Módulo nuevo `launcher` (hexagonal: puerto primario `Launcher`; dominio `TrayMenu` y puertos `AutostartEntry`, `AutostartPreference` y `HostShell`; adaptadores de entrada: web (`/api/system/autostart`), bandeja (`java.awt.SystemTray`) y arranque; de salida: PowerShell/HKCU, archivo de la preferencia y sistema operativo).

- **Abrirse solo al iniciar sesión** (decidido por Raúl): por defecto **activado**, con opción de desactivarlo desde la app (casilla en el detalle de la versión y en el menú de la bandeja). Mecanismo: entrada del usuario `HKCU\Software\Microsoft\Windows\CurrentVersion\Run\SocialHub` = `"<ruta>\SocialHub.exe" --background`, escrita con PowerShell (`-EncodedCommand`, sin problemas de comillas), sin administrador y sin tocar el sistema. Solo si el programa en marcha es `SocialHub.exe` (instalado): desde el IDE, `java -jar` o Linux/macOS no hace nada y la web dice «no disponible». La preferencia está en `<datos>/arranque-con-sistema.txt`; al arrancar se aplica (se reescribe la entrada con la ruta actual, o se borra si está desactivado), así una actualización o reinstalación en otra carpeta no la deja rota.
- **«En segundo plano»** (decidido): el servidor arranca y sigue en `localhost:8686`, **no se abre el navegador** (ni si ya estaba arrancado) y no hay ventana (el lanzador de jpackage no es de consola); lo único visible es el icono de la bandeja. Se marca con el argumento `--background` (propiedad `socialhub.background`). El arranque a mano sigue abriendo el navegador.
- **Instalador y desinstalador limpios:** un `.msi` por máquina no puede borrar una entrada de `HKCU` del usuario. «Desinstalar SocialHub (con registro).cmd» ejecuta antes `reg delete` de esa entrada (sin administrador). Desinstalando desde «Aplicaciones» de Windows queda una entrada apuntando a un programa que ya no está: Windows la ignora, y se documenta en el manual.
- **Icono de la bandeja** (decidido): `java.awt.SystemTray`, sin librerías. Menú: versión (texto no pulsable), «Abrir SocialHub» (doble clic en el icono hace lo mismo), «Abrir carpeta de registros», «Abrir al iniciar sesión» (casilla, solo donde está disponible) y «Cerrar SocialHub» (cierre ordenado: Spring, PostgreSQL, servidor, como el botón «Cerrar» de la web). Tooltip «SocialHub». Necesita modo gráfico: Spring Boot arranca por defecto con `java.awt.headless=true`, así que con SocialHub instalado (`-Dsocialhub.desktop=true`) se pone `java.awt.headless=false` antes de arrancar; en pruebas, Linux y sin instalar no cambia nada. Si no hay bandeja (o AWT falla) se anota en el registro y la aplicación sigue sin icono.
- **Icono (técnico):** el repositorio no tiene archivo de icono, así que el de la bandeja se dibuja en código (cuadrado oscuro redondeado con «S» clara, como la web). El `.msi` sigue usando el icono por defecto de jpackage: para poner uno propio hace falta un `.ico` y `--icon` en el workflow (pendiente de Raúl).
- **Pruebas:** `TrayMenuTest`, `LauncherServiceTest`, `TrayActionsTest`, `PowerShellAutostartTest`, `BackgroundStartTest`, `AutostartApiTest`; y, en `instaladores.yml` (Windows real): la entrada `HKCU\...\Run` existe tras el primer arranque con la ruta y `--background`, se desactiva y activa desde la API, un arranque `--background` queda anotado en `arranque.log`, y el lanzador de desinstalar la deja limpia.

## Fase 12 · Aviso de versión nueva (16 nov 2026, decidido por Raúl el 16 nov)

Rama `fase-12-actualizaciones`. Módulo nuevo `updates` (hexagonal: puerto `Updates`, dominio `Release`/`Versions`, puertos `ReleaseSource` y `UpdateCache`, adaptadores `GithubReleases` y `FileUpdateCache`, web `UpdatesController`; `GET /api/system/updates`, etiqueta `Updates`).

- **Qué hace:** al abrir la web, SocialHub compara la versión instalada con la release más alta publicada en `rvillalba1983/socialhub-content-factory` (API pública de GitHub, una sola petición GET sin credenciales, sin cuerpo y sin datos del usuario; solo `User-Agent: SocialHub`). Como mucho una vez cada 24 h (una hora tras un fallo), aunque se reinicie (caché en `<datos>/actualizaciones.json`). Sin red, límite de GitHub o sin releases no falla: «No hay información de versiones nuevas».
- **En la interfaz:** junto al número de versión, «Nueva versión X» (solo si hay) y, en el detalle, instalada y disponible, enlace al instalador de este sistema (`.msi` o `.dmg`) y a la release, y el recordatorio de cerrar SocialHub e instalar con «Instalar SocialHub (con registro)». Instalar sigue siendo manual. Las pre-release cuentan (así las publica el workflow).
- **Para que haya Releases (técnico):** `instaladores.yml` ya publica en una release (`v<versión>`, pre-release, con `.msi` y los `.cmd`) pero solo si se lanza a mano con la casilla «publicar». Hoy los instaladores de uso diario son artefactos de Actions; basta lanzar el workflow con `publicar = true` y una versión de tres números mayor que la instalada para que el aviso funcione. Si se quiere que salga sola, el cambio sería publicar la release al hacer merge en `main` (job con `if: github.ref == 'refs/heads/main'`) con la versión del pom.

## Fase 12 · Métricas de Instagram por la API de Meta y «Renovar conexión» (16 nov 2026, decididas por Raúl el 16 nov)

Rama `fase-12-instagram-metricas`.

- **Orden de vías de Instagram:** sin cambios (API oficial primero, decisión de Raúl).
- **Métricas de Instagram por la API oficial** (decidido por Raúl): `PublicationMetrics.requestDue()` lee directamente de Meta (`GET /{media-id}/insights?metric=views,reach,saved,shares` más `like_count` y `comments_count`, v23.0) las publicaciones de Instagram que salieron por la vía «API oficial» y tienen clave. Lo que Meta no devuelve queda en `null` (nunca se estima); si una métrica no la admite el tipo de publicación se piden una a una. Mismo contrato de métricas, mismo plazo (7 días). No se encarga nada a Claude si la API responde. Si falla (sin permisos, clave caducada, red…) cae al encargo de Chrome y el motivo queda en la nota de las métricas («La API de Meta no pudo: …»), también tras el resultado de Claude. TikTok y lo publicado por Publer/Publora siguen por Chrome. Sin librerías nuevas; `InstagramGateway.mediaInsights` (puerto) y `HttpInstagramGateway` (adaptador).
- **Pendiente de Raúl (técnico):** los insights necesitan el permiso `instagram_manage_insights` en la clave de usuario del sistema (o en la app). No se ha añadido a los permisos del inicio de sesión («Conectar con Instagram») para no romperlo si la app de Meta no lo tiene habilitado; si la API contesta que falta, se ve el motivo y se usa Chrome.
- **«Renovar conexión»** (decidido por Raúl): `POST /api/instagram/oauth/renewal` cambia la clave vigente por otra de larga duración (`fb_exchange_token`) con el App ID y el App Secret ya guardados, sin volver a pedirlos ni salir de SocialHub. Si la conexión ya caducó, o Meta no acepta la clave, devuelve el inicio de sesión completo de Meta; si Meta no responde, error y la conexión queda como estaba. Sin claves en los registros (probado). El aviso `INSTAGRAM_CONNECTION_EXPIRING` pasa de 7 a **10 días**.

## Fase 12 · Material faltante y margen mínimo de publicación (16 nov 2026)

Decisiones de Raúl (16 nov 2026):
- **Ninguna pieza se queda sin fondo.** Una pieza (carrusel, historia o reel) sin `img` o `video` usa un fondo, y `img` deja de ser obligatorio en slides y cierre cuando hay `titulo` o `texto` (`contracts/promo-spec.v1.schema.json`, retrocompatible). El orden es: **material propio > `fondo_svg` de Claude > portada de la marca > fondo generado por SocialHub**. El reel sin vídeo usa ese fondo más el audio.
- **Fondo generado por SocialHub** con Java 2D, sin librería: color de marca y título grande con buen contraste, en tamaño Instagram (1080x1350; 1080x1920 en historia y reel). Varias plantillas (degradados, formas, patrones, ondas) con la paleta de la marca, elegidas de forma determinista por el título.
- **Portada de marca:** archivo `portada.jpg`, `portada.jpeg` o `portada.png` (sin distinguir mayúsculas) en la raíz de la carpeta Material de la marca. Se pasa a Claude en los inputs del spec como `brand_cover`, solo si existe.
- **Fondos SVG de Claude:** campo opcional `fondo_svg` (SVG en línea, máximo 64 KB) por pieza y por slide. Validación estricta (sin script, foreignObject, image, use, style, @import, href externos ni entidades o DOCTYPE; solo elementos de dibujo seguros). Si no valida o falla, se pasa al siguiente fondo sin error.
- **Librería nueva: Apache Batik** (`batik-transcoder` 1.19, Apache 2.0, gratuita), solo para rasterizar SVG a PNG. **OK de Raúl el 16 nov 2026.** Va en el jar (y de ahí en el instalador); el CI comprueba que el jar la lleva.
- **Aviso previo, informativo (no bloquea):** SocialHub comprueba qué hay en Material y avisa de lo que falta en «Qué hacer ahora» (`MATERIAL_MISSING`), diciendo qué fondo se usará. Si la carpeta no es accesible, aviso claro sin fallar.
- **Encargo `socialhub.weekly-spec`** (mismo nombre técnico): Claude no debe pararse a preguntar por falta de imagen; puede entregar `fondo_svg` con esas restricciones. Solo cambia el texto del encargo (`missing_material_note`); las tareas programadas existentes no se han tocado.
- **«Estilo visual» de la promoción** (texto libre, máximo 300; p. ej. «Navidad: rojo, dorado, nieve y estrellas»): campo nuevo en la promoción (migración V27, API, formulario y ficha). Va en los inputs del spec como `visual_style` solo si no está vacío; Claude lo usa en los `fondo_svg` respetando los colores de la marca salvo que el estilo los cambie. El aviso previo lo menciona.
- **Margen de publicación:** pasa de 6 horas fijas a un **ajuste global «Margen mínimo de publicación»** (minutos; por defecto 30; mínimo 5; máximo 1440). Nunca al instante: no baja de 5 minutos y la hora de publicación debe quedar a ahora + margen o más. Sustituye todos los «6 h».

Decisiones técnicas:
- **Una única fuente:** módulo nuevo `settings` (puerto primario `PublishSettings`; secundario `SettingStore`; adaptador JDBC sobre la tabla `app_setting` de la base real, clave `publish.min_margin_minutes`; API `GET/PUT /api/settings/publishing`, etiqueta `Settings`; migración V28 con el valor por defecto). `ai`, `publishing` y `factory` lo declaran en `allowedDependencies`. El dominio no lo conoce: `Publication.changeStatus(next, now, minMargin)` recibe el margen.
- Lo leen la validación de programar, `PublishingEngine` (reintento y LEEME), `InstagramRoute` y `PubloraRoute` (`lastMoment`), `PublishingQueriesService` («Sin margen»), `WeeklyProposalsHandler` y `AiAutoOrders` (hueco válido de la primera semana), `FactoryRecommendations` y los textos. Los encargos de propuestas y de spec llevan `min_publish_margin_minutes` en sus inputs.
- **Publer no cambia:** sus 8 h (límite) y 7 h (espera) salen de las pasadas de Claude con Chrome en el PC (cada 5 h; de 08:00 a 18:00 solo las urgentes), no del margen. Con 30 minutos lo habitual será publicar por la API oficial de Instagram con SocialHub abierto; Publer solo llega a publicaciones con más de 8 h de antelación. El corte previo de la API oficial (cesión a Publer) tampoco depende del margen.
- `V2__stations.sql` no se toca (checksum de Flyway): la descripción de la estación «Programación» se actualiza en V28.
- Pruebas: `PublishSettingsApiTest`, `PublicationTest`, `FixedMargin` (ayuda de pruebas) y las pruebas de horarios con 6 h fijas ahora fijan el margen a 360 minutos para conservar sus escenarios.

## Margen mínimo de publicación en TikTok (22 nov 2026)

Decisión de Raúl (22 nov 2026): TikTok tiene un **ajuste aparte**, «Margen mínimo de publicación en TikTok», porque su única vía real es Publer, que programa Claude con Chrome en las pasadas de la tarea del PC (cada 5 h; de 08:00 a 18:00 solo las urgentes) y con el margen general (30 minutos) una publicación de TikTok casi nunca llegaría a Publer.
- Minutos; mínimo 5, máximo 1440; **por defecto 480 (8 horas)**. Se edita en la misma tarjeta de la pantalla Claude, junto al general, con la ayuda «TikTok se publica por Publer, que programa Claude desde tu PC en sus pasadas; con menos de unas 8 horas puede no llegar y quedará para subirla a mano».
- El margen aplicable a una publicación depende de su red: TIKTOK usa el de TikTok; las demás, el general.

Decisiones técnicas:
- Clave nueva `publish.tiktok_min_margin_minutes` en `app_setting` (migración V30, con 480 por defecto). La descripción de la estación «Programación» se actualiza en V30.
- **Un único método por red:** `PublishSettings.minMarginFor(String platform)` (nombre de la red; `TIKTOK` usa el de TikTok). Recibe el nombre y no `Platform` porque `Platform` es de `publishing` y `settings` no puede depender de `publishing` (lo evita ArchUnit/Modulith: `publishing` ya depende de `settings`). `minMargin()` queda como método por defecto del margen general, solo para lo que no es de una red concreta (hueco de la primera semana en `AiAutoOrders`).
- Se aplica por la red de la publicación en: la validación de programar (`PublishingService`), `PublishingEngine` (reintento y LEEME), `PubloraRoute.lastMoment(Publication)`, `PublishingQueriesService.withoutMargin` (ahora lleva la red) y los avisos de «Qué hacer ahora» (`FactoryRecommendations`: las de TikTok van en su propia fila, id `publication-too-soon:<promoción>:tiktok`, con su margen y su ajuste), y `WeeklyProposalsHandler` (descarta propuestas de TikTok a menos de su margen). `InstagramRoute` solo atiende Instagram y sigue con el general.
- Encargos de propuestas: `inputs.min_publish_margin_minutes` (general, sin cambios) y `inputs.tiktok_min_publish_margin_minutes` (nuevo) para que Claude no proponga TikTok a menos de ese margen. Las tareas programadas no se han tocado: ver `docs/tarea-programada-encargos.md`.
- API retrocompatible: `GET/PUT /api/settings/publishing` añade `tiktok_min_margin_minutes` (y `tiktok_default_minutes` en la lectura). En el PUT es opcional: si falta, el de TikTok no cambia. Si cualquiera de los dos está fuera de 5 a 1440, error 400 y no se guarda ninguno.
- Frontal: la tarjeta tiene los dos campos; el editor de publicaciones enseña el margen de TikTok al elegir TikTok y el de la red de la publicación en sus textos de ayuda.
- **Publer no cambia:** sus 8 h (límite) y 7 h (espera) siguen fijos; el valor por defecto de TikTok coincide con las 8 h de Publer. Bajar el margen de TikTok por debajo de 8 h no hace que Publer programe antes: la publicación quedará para subirla a mano.

Decisión de Raúl (16 nov 2026): **publicaciones con aviso de duplicados, resultado a la vista y «Mover a la siguiente hora libre»** (PR `fase-12-publicaciones-estado`).
- **Duplicados (solo aviso, no bloquea):** dos o más publicaciones activas (no canceladas) de la misma marca y red el mismo día con el mismo título, o con exactamente la misma hora y el mismo texto. Comparación sin mayúsculas, tildes ni diferencias de espacios. Sale en «Qué hacer ahora» y en la lista de publicaciones, con «Descartar esta» (la cancelación de siempre, con motivo «Repetido» y confirmación).
- **Resultado de cada publicación:** «Publicada ✓ / Falló / Retrasada / Pendiente / Sin confirmar», con la hora real, la vía (API oficial, Publer, Publora, Manual) y el enlace si existe. Solo datos reales; sin confirmación, «Sin confirmar». Aviso solo dentro de la app (sin correos ni notificaciones) cuando falla o se retrasa, con motivo y qué hacer. Resumen en la ficha de la promoción.
- **Mover a la siguiente hora libre:** cuando una publicación pierde el margen o choca con otra (menos de 30 min con otra activa de la misma marca y red). Hora libre = primera hora redondeada al cuarto de hora, sin otra activa de la misma marca y red a menos de 30 min. Diálogo con hora actual y nueva; nunca mueve sin confirmar; el cambio de día se avisa; pasar del fin de la promoción exige aceptarlo.

Decisiones técnicas (de esa PR):
- **Todo se calcula en cada consulta, sin migración ni tablas nuevas:** `PublicationInsights` (aplicación) junta publicaciones, trabajos de publicación (`PublishJob`) y el calendario externo leído por Claude. La lógica es de dominio puro: `PublicationOutcome`, `DuplicateDetector` y `FreeSlot`.
- **Resultado:** `Publicada` solo si el estado es «Publicada» (siempre con confirmación). La hora real es la del calendario de la vía si existe (`at_source=CALENDAR`) y, si no, cuando SocialHub la confirmó (`CONFIRMATION`). `Retrasada` = publicada con retraso (incidencia de la API oficial o el calendario dice 10 min o más después) o pasada su hora (más 15 min de gracia) con el trabajo aún abierto sin comprobarse. `Sin confirmar` = pasó su hora y solo se espera la comprobación, o no hay trabajo de publicación. `Falló` = «Error de publicación», trabajo fallido o calendario con fallo.
- **Avisos:** se reutiliza `publishAlerts()` («Necesita atención»): los casos nuevos (retrasada con trabajo abierto, fallo del calendario) se añaden sin repetir los que ya tenían aviso. Eventos: los de siempre (`FactoryChanged`).
- **Margen:** se lee solo de `PublishSettings.minMarginFor(red)` (el de TikTok es aparte). La separación de 30 min entre publicaciones de la misma marca y red es una constante (`FreeSlot.SPACING`), no un ajuste.
- **Mover:** la búsqueda empieza en el mayor de «ahora + margen» y la hora actual de la publicación (no adelanta una publicación a un día anterior). El backend vuelve a calcular la hora al aplicar y rechaza (409) si ya no es la confirmada; `confirmed: true` es obligatorio y `accept_after_end` si pasa del fin. Solo se mueven las de camino a publicar (en producción, borrador, en revisión, aprobada) y las con error; una programada vuelve antes a «Aprobada».
- Contrato: `GET /api/publications/{id}/next-free-slot`, `POST /api/publications/{id}/moves`; `Publication` gana `outcome`, `duplicates` y `move_reason`; nueva recomendación `DUPLICATE_PUBLICATIONS`; `PUBLICATION_TOO_SOON` lleva `publication_ids`.

Decisión de Raúl (16 nov 2026): **responder a Claude desde la tarjeta, citas solo de los documentos y comprobación de enlaces** (PR `fase-12-claude-preguntas-citas`).
- **Responder a Claude:** cuando una tarea espera a Raúl porque Claude pregunta, la ficha enseña la pregunta, botones con las opciones que propuso Claude y una caja de texto libre. Al enviar, SocialHub guarda pregunta y respuesta (`human_answers`, acumulable entre intentos) y relanza el encargo con ellas en `inputs.human_answers`. Respuesta vacía no se envía. No gasta intento.
- **Citas solo de los documentos:** Claude copia los fragmentos LITERALES de un documento de las carpetas de la promoción (la carpeta `info`) y devuelve `citations: [{text, source_file, location}]` por pieza. Si no los encuentra, pregunta (punto anterior). SocialHub verifica txt/md y PDF con texto (indicando la página): normaliza espacios, saltos, comillas, guiones, ligaduras y tildes (las mayúsculas sí cuentan). No aparece: fallo de calidad «cita no encontrada en el documento». Documento ilegible (imagen, PDF escaneado, formato sin soporte, demasiado grande o lento): «sin verificar: comprueba la cita en <archivo>, <ubicación>», nunca «verificado».
- **Comprobación de enlaces:** los enlaces https del texto (5 como mucho) se prueban y salen en el control de calidad como «Enlace OK», «No responde» o «No comprobado». Solo https; nunca a direcciones privadas, locales ni de metadatos (también tras redirecciones); sin cookies ni datos de Raúl; User-Agent neutro; 4 KB como mucho; `java.net.http`, sin librerías. Además: «este texto ya se usó el <fecha>» si la misma marca tuvo ese texto exacto. Informativo, no bloquea.
- **Librería nueva autorizada por Raúl: Apache PDFBox** (`pdfbox` 3.0.5, Apache 2.0, gratuita), solo para leer el texto de los PDF, sin OCR. Solo el módulo `pdfbox` (trae `fontbox`, `pdfbox-io` y `commons-logging`). Va en el jar y el instalador usa ese jar; el CI comprueba que el jar lleva `pdfbox` y `fontbox`. Sin pantalla: se fija `java.awt.headless=true` al cargar el lector y la extracción de texto no usa AWT. Word/odt, sin soporte (no se añade ninguna otra librería).

Decisiones técnicas (de esa PR):
- **Reglas fijas en el propio encargo** (`AiStandingRules`): preguntar con `needs_human` + `options`, usar `human_answers` y, en `socialhub.weekly-spec` y `socialhub.captions`, la regla de citas. Así llegan a Claude aunque la tarea programada no se actualice. El texto del encargo en `docs/tarea-programada-encargos.md` y `docs/TUTORIAL.md` se actualizó; las tareas programadas existentes no se tocan.
- **Contratos retrocompatibles:** `task-result` gana `options` y `citations` opcionales (sin cambiar de versión); `promo-spec` gana `piezas[].citations` opcional; la API gana `POST /api/tasks/{id}/answer`, la orden `ANSWER` (en `available_commands`, no se ejecuta por `/commands`), `Task.question_options`, `Task.human_answers` y `QualityIssue.level` (`BLOCKING` por defecto, `INFO` solo informa).
- **Migraciones:** `V31` (respuestas y opciones de la tarea) y `V32` (citas de las publicaciones); salto de numeración para no chocar con las migraciones de otras ramas en curso.
- **Hexagonal:** puertos secundarios en `publishing.domain` (`DocumentReader`, `LinkProbe`, `CitationRepository`); adaptadores `adapter.out.documents` (PDFBox) y `adapter.out.links` (`java.net.http`); puerto primario `PublicationCitations` para que el módulo `pieces` declare las citas de cada pieza del spec sin tocar el dominio de `publishing`.
- **Qué bloquea:** «cita no encontrada», «sin verificar», documento fuera de las carpetas o inexistente bloquean hasta corregir o aceptar con motivo (como los demás avisos). Enlaces, «texto ya usado» y «cita verificada» son `INFO`: no cuentan como avisos abiertos ni se aceptan.
- **Rendimiento:** los enlaces no se piden en cada consulta: caché en memoria (1 h si responden, 5 min si no) y la comprobación va en segundo plano (4 a la vez) con refresco de la publicación al terminar. Los documentos se leen una vez y se guardan en memoria (16 como mucho) mientras no cambien (tamaño y fecha). Límites: txt/md 5 MB, PDF 25 MB y 300 páginas, 20 s por documento; 20 citas por publicación, 2000 caracteres por cita.
- **Seguridad de las rutas:** el documento citado se resuelve contra las carpetas de la promoción siguiendo enlaces simbólicos (`toRealPath`); fuera de ellas no se lee nunca.
- **Anti-SSRF, límite conocido:** cada salto resuelve el nombre y rechaza direcciones privadas, pero `java.net.http` vuelve a resolver el nombre al conectar (no se puede fijar la IP sin librerías ni sockets propios). Queda una ventana mínima de «DNS rebinding»; el daño posible es de solo lectura de 4 KB y el resultado solo se enseña como «Enlace OK»/«No responde».

## Fase 12 · Pantalla final del instalador y avisos de los lanzadores (petición de Raúl, 16 nov 2026; rama `fase-12-instalador-final`, PR #73)

Raúl instaló con doble clic en el `.msi`: funcionaba pero solo salía una barra de progreso y se cerraba, sin avisar de que había terminado. Pidió una pantalla final en español y que los lanzadores `.cmd` acaben con un aviso.

Decisiones técnicas:
- **Interfaz propia con `--resource-dir`** (`scripts/windows/instalador/recursos/`): `ui.wxf` sustituye a la interfaz vacía de jpackage y `MsiInstallerStrings_es.wxl` pone los textos en español. Sin pasos de asistente antes de instalar (ni bienvenida, ni carpeta, ni licencia, ni accesos directos): al hacer doble clic empieza igual que antes, con barra de progreso, y al terminar sale la pantalla final con «Finalizar». La carpeta (`C:\Program Files\SocialHub`), los accesos directos, el `upgrade-uuid` y la actualización encima de una versión anterior no cambian.
- **Pantalla final según lo ocurrido:** instalación nueva («SocialHub se ha instalado correctamente» + casilla «Abrir SocialHub ahora», marcada); actualización («se ha actualizado correctamente», con casilla); misma versión («SocialHub ya estaba instalado»); desinstalación («Se ha desinstalado SocialHub. Tus datos siguen en %LOCALAPPDATA%\SocialHub»).
- **«Abrir SocialHub ahora»:** acción personalizada inmediata (no elevada, no dentro de la instalación), asíncrona y sin esperar ni comprobar el resultado, que lanza `explorer.exe "<carpeta>\SocialHub.exe"` al pulsar Finalizar. Es la variante conservadora: si falla o tarda no bloquea ni deja la instalación a medias, y `explorer.exe` lo abre con el usuario normal de la sesión aunque el instalador esté elevado.
- **`--license-file` solo como llave:** jpackage añade `-ext WixUIExtension` a `light` únicamente si se pasa `--license-file`, `--win-dir-chooser` o `--win-shortcut-prompt`. Se pasa un `licencia.txt` de una línea que la interfaz propia no muestra. No cambia nada más del `.msi`.
- **ErrorDlg, FatalError y UserExit (los de WixUI, en español):** la validación ICE20 de `light` da error sin ellos y jpackage no permite desactivarla (la CI lo comprobó). Por eso un fallo de instalación sale con la pantalla de error de WixUI y no con un cuadro estándar de Windows tal cual. Los errores sueltos salen como cuadro de aviso.
- **Los textos propios de jpackage** (título de la característica, mensajes de bajada de versión y de sistema no compatible) quedan en inglés: `light` no admite el mismo identificador en dos culturas y no se ven en esta interfaz.
- **Límite de Windows al desinstalar:** desde «Aplicaciones» (o `msiexec /x` a secas) Windows usa su interfaz básica: pregunta con su propio cuadro («¿Seguro que quieres desinstalar este producto?») y **no enseña** las pantallas del instalador, así que no sale «Se ha desinstalado SocialHub». La CI lo comprobó con capturas. Esa pantalla sale solo con interfaz completa (`msiexec /x ... /qf`); con el lanzador «Desinstalar (con registro)» el resultado lo da su ventana de aviso.
- **Con `/qn`, `/qb` o `/passive` no sale la pantalla final** (es la interfaz completa); todas las pruebas silenciosas del workflow siguen igual con sus códigos de salida.
- **Lanzadores `.cmd`:** al terminar abren una ventana de aviso en español según el código de salida (0, 3010, 1641, 1602, 1603, 1618, 1619, 1620, 1925, y sin `.msi` al lado). PowerShell y Windows Forms, sin librerías; solo ASCII, con marcas (`#a`, `#n`...) para los acentos. Con `/silencioso` ni ventanas ni pausa ni aviso. `/aviso-prueba` (solo CI) escribe el aviso en un archivo.
- **Comprobación en la CI:** `comprobar-msi.ps1` lee con la API de Windows Installer las tablas Dialog, Control, ControlEvent, CustomAction, InstallUISequence, Property, Upgrade, Directory y Shortcut del `.msi` y falla si falta `ExitDialog`, si aparece un paso de asistente, si la acción de abrir no es la conservadora o si cambian la carpeta, los accesos directos o el `upgrade-uuid`. Además, `probar-interfaz.ps1` instala y desinstala con la interfaz real, la maneja con UI Automation y guarda capturas de cada pantalla (artefacto `registros-instalacion-windows`, carpeta `capturas`); es informativo (`continue-on-error`).

## Fase 12 · Ajustes finales: margen de TikTok, color de marca y duplicados (decididos por Raúl el 22 nov 2026; rama `fase-12-ajustes-finales`)

Decisiones de Raúl:
- **Margen de TikTok:** en la tarjeta del ajuste, si el valor es menor de 480 minutos sale el aviso «Por debajo de 8 h, Publer no llega y quedará para subirla a mano». Sigue permitiendo guardar.
- **Color de marca obligatorio:** una marca sin color no genera fondos (ni los SVG de Claude ni los de SocialHub) y avisa en «Qué hacer ahora». El color es obligatorio al crear y al editar una marca. No hay paleta ni color por defecto.
- **Duplicados:** solo cuentan las publicaciones desde «En producción» en adelante (no ideas, propuestas ni canceladas). El duplicado por título exige el mismo título y el mismo tipo. Esto vale para `DuplicateDetector` y para la recomendación `DUPLICATE_PUBLICATIONS`.
- **Huecos libres («Mover a la siguiente hora libre»):** solo retrasan, nunca adelantan. Queda documentado en `MANUAL.md`.

Decisiones técnicas:
- **Color:** `Brand.validColor` (`#RRGGBB`). El servicio rechaza un color vacío o inválido al crear y editar (además del contrato). `BrandLook.color` pasa a poder ser nulo y se elimina `BrandLook.DEFAULT` (el rojo por defecto). Sin color, `PieceGenerator` salta el `fondo_svg` y el fondo de SocialHub: sigue valiendo la imagen propia y la portada de la marca; si no hay ninguna, la pieza falla con un mensaje que dice qué hacer (no se rellena con un color inventado). El encargo del spec lleva `brand_color_missing` para que Claude no dibuje `fondo_svg`.
- **Marcas ya existentes sin color:** no es un error. Se abren con el color vacío y piden elegirlo al guardar; mientras tanto, nueva recomendación `BRAND_COLOR_MISSING` («Elige el color de X») con destino nuevo `BRAND_DATA` (ficha de la marca). `Brand.color` en la API admite vacío solo en respuestas. Sin migración (el `color` de la tabla ya es `not null`).
- **Formulario:** el color empieza vacío al crear; selector de color más un campo `#RRGGBB` (para poder elegir también el negro, que el selector no distingue de «sin elegir»).
- **Duplicados:** el tipo se compara sin mayúsculas, tildes ni espacios sobrantes. El duplicado por misma hora y mismo texto también ignora ideas y propuestas. Los avisos de calidad del texto repetido entre promociones (`QualityService`) no cambian.
- **Huecos libres:** `FreeSlot.next` ya solo retrasaba; se añade una prueba que lo fija.

## Fase 12 · Cierre: cuentas de prueba, tareas de Claude y carpeta «info» (decididos por Raúl el 16 y el 22 nov 2026)

Respuestas de Raúl:
- **16 nov · Cuentas de prueba:** las cuentas actuales de Instagram (@litoques, @elde_lito) y el TikTok compartido son cuentas de prueba de SocialHub. Da igual publicar algo mal. Nunca se publica al instante.
- **22 nov · Tareas programadas de Claude:** se borraron «Encargos de SocialHub» y «Publicar con Chrome». Se recrearán, con el texto de `docs/tarea-programada-encargos.md` y con el OK de Raúl, en la prueba de cero. Las 27 publicaciones de prueba y las tareas de espera de la app (spec, balances, propuestas, lectura de calendario) se cancelaron.
- **22 nov · Carpeta `info`:** no tiene papel propio; valen los documentos de las carpetas de la promoción. Las citas «sin verificar» bloquean. Una pieza sin fondo de una marca sin color falla con mensaje.
- **22 nov · Dudas del programador:** se dejan como están. Las mayúsculas cuentan en las citas; el aviso de color vale para toda marca sin color; los avisos de texto repetido entre promociones siguen contando ideas y propuestas.

Pendiente para la fase 13 o después (sin decidir cómo): aviso de publicaciones a la misma hora, lectura de Word/odt, OCR de texto en imágenes y la «prueba de cero» con Raúl.

## Fase 13 · Skills de diseño y contenido en el flujo de Claude (decididas por Raúl el 22 nov 2026)

Petición de Raúl: añadir al flujo de Claude las skills `video-making`, `carousel-writer`, `quote-cards-and-text-graphics`, `infographic-and-data-viz`, `thumbnail-design`, `pinterest-pin-design`, `story-writer`, `tiktok-photo-mode`, `meme-and-culture`, `brand-profile`, `design-and-templates`, `platform-specs-and-validation`, `caption-writer`, `hook-writer`, `dataviz` y `frontend-design`. De `carousel-writer` ignora su parte de prompts para generadores de imagen. Plan en `docs/fase-13.md`.

Respuestas de Raúl:
- **Quién dibuja** (tras preguntar por el gasto de tokens): Claude diseña **una vez por marca** un kit y unas plantillas SVG; en cada publicación solo rellena textos en el spec y **SocialHub dibuja en local** (Batik y FFmpeg). Descartado que Claude entregue PNG/MP4: unas 10 a 20 veces más tokens por pieza (estimación, no medida).
- **Pinterest y miniaturas, fuera por ahora:** `pinterest-pin-design` y `thumbnail-design` no se usan hasta que Pinterest o YouTube sean una red de SocialHub (hoy solo Instagram y TikTok).
- **Fuentes:** añadir 2 o 3 libres (OFL) incluidas en la app; se proponen y se pide el OK antes de añadirlas.
- **Kit y plantillas:** en SocialHub (base de datos de la marca), con vista previa en la ficha y **aprobación de Raúl** antes de usarse.
- **Orden:** fase 13 primero y una sola «prueba de cero» después, con las tareas de Claude recreadas una vez, ya con las skills.
- **Plan aprobado** (22 nov, mismo día): `video-making` se aplica en el FFmpeg de SocialHub; el carrusel de fotos de TikTok (`tiktok-photo-mode`) mantiene el carrusel de hoy, sin tipo nuevo (Raúl contestó «se mantiene»); tipos nuevos de pieza: cita, infografía y meme de texto; se abre la PR del plan.

Decisiones técnicas (aprobadas con el plan):
- **`brand-profile` sin entrevista:** parte de `inputs.brand_identity`; si falta tono o público, `needs_human`.
- **`inputs.skills` en cada encargo:** solo las skills necesarias según los tipos de pieza, para gastar menos tokens. Si alguna no existe en la sesión de la tarea programada, el encargo sigue sin ella y lo dice en `warnings`.
- **No se copian skills al repositorio:** `video-making` tiene licencia propietaria de Anthropic y no se puede redistribuir; el resto se cargan de la cuenta de Raúl.
- **`platform-specs-and-validation`:** solo se usa su parte de tamaños y límites de Instagram y TikTok; su flujo de validación es de otro servicio.
- **`video-making`:** se aplica como guía del montaje en el FFmpeg de SocialHub, no en la tarea de Claude (confirmado por Raúl).
- **Sin imágenes generadas con IA** en ninguna skill.

### Fase 13 · Bloque 1: fuentes y motor de plantillas (22 nov 2026)

- **Fuentes (decidido por Raúl, 22 nov):** se añaden Crimson Text (Regular, Cursiva, SemiBold y Bold; serif de libro para versos y citas), Fira Sans (Regular, Medium, Bold y Cursiva; sans legible para textos, cifras e infografías) y Bebas Neue (Regular; títulos en mayúsculas). Las tres con licencia SIL OFL 1.1, cuyo texto va junto a los archivos en `backend/src/main/resources/fonts/` (`LICENSE-*.txt`). Ocupan unos 2,4 MB. Se descartaron las fuentes variables (Lora, Playfair, Montserrat…) porque Java 2D y Batik solo usan su instancia por defecto; se usan archivos TTF estáticos.
- **Texto con Java 2D, dibujo con Batik (técnica):** el motor de plantillas pinta con Batik el dibujo de la plantilla **sin sus textos** y escribe después los textos con Java 2D y las fuentes incluidas. Razón: el validador de SVG seguro rechaza `&`, `http:` y otros caracteres dentro de un `<text>`, y los textos de las publicaciones los llevan a menudo («Rock & Roll», una dirección web). Así el validador no cambia, los textos nunca pasan por el SVG y el ajuste de líneas mide con las mismas fuentes con las que dibuja. Consecuencia: los textos van siempre encima del dibujo.
- **Formato de plantilla (técnica):** un SVG con `viewBox`, campos `<text id="campo-nombre">` hijos directos de `<svg>` y su caja `<rect id="caja-nombre">`. El texto del campo es el ejemplo de la vista previa. Detalle en `docs/plantillas-svg.md`.
- **Texto que no cabe (técnica):** el motor primero baja el tamaño (hasta el mínimo de la plantilla), después recorta con «…» y **siempre devuelve un aviso**; nunca recorta en silencio. Los versos se tratan igual: quien llama decide si el aviso bloquea la pieza.
- **Sin caracteres sin glifo (técnica):** los caracteres que la fuente no tiene (emoji, por ejemplo) se quitan del texto y se avisa, en lugar de dibujar un cuadrado vacío.
- **Detalles del motor (técnicas, del programador):** la cursiva se elige entre los archivos cursivos de la familia por el peso más cercano (Crimson «bold + cursiva» da la cursiva normal, no la negrita redonda); las líneas en blanco al principio y al final del texto se quitan y las de en medio se conservan; `data-tamano-min` por defecto es `min(máximo, max(12, máximo/2))`; `font-weight` acepta 100 a 900 además de `normal` y `bold`; una plantilla sin campos es válida (solo dibujo); un texto enviado a un campo `data-fijo` se ignora sin aviso; el espaciado entre letras se descuenta tras la última letra al medir y alinear; los tabuladores pasan a espacios y los demás caracteres de control y los separadores de emoji entran en el aviso de «sin glifo»; pintar a más de 1080×1920 píxeles es un error (límite que ya tenía `BatikSvgRasterizer`). Con interlineado cercano a 0,8 la tinta puede pasarse unos píxeles de la caja.
- **Límites del motor tras la revisión (técnicas):** el texto de un campo se corta a 2.000 caracteres con aviso (un texto enorme bloqueaba el pintado: unos 4 s con 10 KB y 55 s con 200 KB); una plantilla admite hasta 40 campos; la caja de cada campo tiene que quedar dentro del lienzo y no ser menor que una línea al tamaño mínimo; todos los números tienen que ser finitos. El texto se coloca con la misma transformación que Batik usa para el dibujo (`slice`, centrado), de modo que coinciden aunque la proporción difiera hasta el 1 %. Si una palabra no cabe ni al tamaño mínimo y se parte por letras, se avisa. `data-lineas-max` sin indicar no limita las líneas: manda el alto de la caja.

### Fase 13 · Decisiones 10 a 29 del plan (22 y 23 nov 2026; numeración de `docs/fase-13.md`)

Todas son de Raúl salvo que se diga otra cosa. Detalle y contexto en `docs/fase-13.md`.

- **10 · Los hallazgos de las pruebas de uso se resuelven dentro de la fase 13** (Raúl, 22 nov, 22:25): los de spec y encargos, en los bloques 3 y 4; el resto, en un bloque nuevo, el 7.
- **11 · Cuándo empezar** (Raúl, 22 nov): después de ver el resultado de las pruebas reales del lunes 23 nov, para que sus hallazgos entren en el plan antes de tocar código.
- **12 · TikTok, 9:16** (Raúl, 22 nov): el spec y `PieceGenerator` eligen el tamaño según la red; los carruseles de TikTok dejan de salir en 4:5 y de exigir 4 aceptaciones a mano (arreglo B).
- **13 · Piezas nuevas de El DeLito en el primer kit: solo la cita** (Raúl, 22 nov): verso literal sobre fondo, con su cita comprobada contra el PDF. Infografía y meme de texto no se activan por ahora; el contrato los admite. Ver las decisiones 50 y 51.
- **14 · Fuentes: Crimson Text, Fira Sans y Bebas Neue** (Raúl, 22 nov; confirmado el 23 nov, ~10:50). Las tres de `main` (OFL, unos 2,4 MB); DejaVu Serif se queda. El 22 nov, ~22:45, se había anotado «Lora» (con Playfair Display, Caveat y Nunito como alternativas), pero el repositorio ya incluía estas tres, aprobadas ese día y mergeadas en la PR #81; el 23 nov Raúl confirma las tres y **no se añade Lora**.
- **15 · Tareas programadas** («Encargos de SocialHub» y «Publicar con Chrome»): siguen activas hasta terminar las pruebas del lunes 23 nov; después se desactivan, y se **actualizan y reactivan al terminar la fase 13** (Raúl, 22 nov: primero dijo «al terminar la fase 14» y lo cambió a la 13). No se tocan sin su OK en el momento. Así se comprueba en la prueba de cero si las skills llegan a las tareas y se miden los tokens.
- **16 · Margen: se deja la norma de 6 h y se corrige el manual** (que dice 30 min) (Raúl, 22 nov). La ficha explica el margen de cada vía (Publer 8 h; API oficial con imágenes, entre 12,6 y 18,5 h). La lógica de márgenes no cambia (arreglo D).
- **17 · Publora: contenido IA siempre en El DeLito** (`aiGenerated: true`), porque las ilustraciones del libro están hechas con IA (Raúl, 22 nov).
- **18 · Rechazos: no se envían a Claude las cancelaciones de limpieza masiva** («Limpieza antes de la prueba de cero»); sí los rechazos con motivo propio (Raúl, 22 nov; arreglo I).
- **19 · CTA: manda el de la marca** (`brand_identity.call_to_action`) en spec y textos; un solo CTA para todas las piezas (Raúl, 22 nov; arreglo J). Ver la decisión 47, que lo cambia.
- **20 · Imagen y poema: el spec dice qué página del PDF y qué `page NN.png` usa cada diapositiva**, y se ve en la ficha, para revisar de un vistazo que casan (Raúl, 22 nov; arreglo K).
- **21 · Audio de los reels:** «de carpeta Drive o seleccionable en las redes sociales» (respuesta literal de Raúl, 22 nov). Interpretación: si el spec nombra un tema de Litoques, SocialHub lo mezcla con fundidos desde una carpeta de Drive; si no, el reel sale sin sonido y el sonido se elige en la red. A confirmar en el bloque 5 qué permiten la API oficial y Publer.
- **22 · Se juntan la fase 13 y la 14** (Raúl, 22 nov, ~23:00): no hay fase 14; sus pendientes pasan a la 13 como bloque 8, antes del cierre.
- **23 · Música de Litoques elegida en la propia red** (Raúl, 23 nov, ~15:35, tras ver la Prueba 1 sin música): se amplía la decisión 21 a carruseles. Entra un campo de sonido por publicación («sin sonido», «tema de Litoques en el vídeo» o «elegir en la red: <tema>») en el spec y en la ficha; para TikTok se quita la instrucción de «no añadir música» cuando la publicación pida sonido de la red; en el bloque 5 se comprueba, vía por vía, si se puede elegir sonido de la biblioteca y si el disco está en las bibliotecas de Instagram y TikTok. Si una vía no lo permite, plan B: mezclar el tema desde una carpeta de Drive en el vídeo.
- **24 · El código empieza después de ver la tanda del martes 24 nov** (Raúl, 23 nov, ~21:20). Entre empezar ya con el bloque 2, esperar a mañana o solo dejar los docs al día, eligió esperar. Hoy solo se ponen al día las copias de `docs/` y se cierra el plan; los hallazgos de la tanda se suman al plan antes de programar.
- **25 · Tareas programadas activas hasta que acabe la tanda del martes 24 nov** (Raúl, 23 nov). La decisión 15 decía desactivarlas al acabar las pruebas del lunes, pero la tanda las necesita (Instagram usa los enlaces públicos de Drive con `public-link`; TikTok usa Publer con Chrome). Se desactivan al acabar la tanda, preguntando antes a Raúl; se actualizan y reactivan al terminar la fase 13 (decisión 15, sin cambios).
- **26 · El disco Litoques aparece en las bibliotecas de sonidos de Instagram y TikTok** (Raúl, 23 nov, buscando «Litoques» en el selector de cada red). El campo «elegir en la red: <tema>» (decisión 23) vale para las dos. Sigue sin comprobar, en el bloque 5, si cada vía permite elegir el sonido; si no, plan B: mezclar los MP3 masterizados de Litoques en el vídeo (decisiones 21 y 23).
- **27 · Bloque 8: se decide al empezar el bloque** (Raúl, 23 nov, opción recomendada). Qué de lo «por decidir» (8.3, incluidos 25 a 27) entra en la fase 13 y qué falta en el aviso de publicaciones a la misma hora (8.1).
- **28 · Orden de bloques sin cambios: 2, 3, 4, 5, 7, 8 y 6** (Raúl, 23 nov). Se revisa el 24 nov con la tanda delante: si sale algo que duela cada semana, se adelanta el bloque 7.
- **29 · Paso automático de «En producción» a «Borrador»** (Raúl, 23 nov, opción recomendada). Las publicaciones pasan solas cuando tienen piezas y texto; solo ese paso (no publica nada). Pendiente de revisión, Aprobada y Programada siguen siendo manuales. Entra en el bloque 7.

### Fase 13 · Decisiones 30 a 32 (23 nov 2026, noche)

- **30 · Aprobación de la tanda del martes 24 nov** (10 publicaciones: 5 de Instagram por la API oficial y 5 de TikTok por Publer).
  - Raúl pidió que Claude hiciera con Chrome la revisión y aprobación y eligió «aprobar y programar las 10» (respuesta de Raúl).
  - Raúl confirmó dos afirmaciones de los textos: «Mi perro se llama Pachi» es un verso del libro (Pachi es además su perro) y @enebrobar es una cuenta real (la dueña dio permiso) (respuesta de Raúl).
  - Claude quitó «sin música» (tiktok-3) y «sin sonido» (instagram-5) del texto público; las notas internas no se tocaron (decisión técnica de Claude).
  - Los avisos bloqueantes de proporción 4:5 de los carruseles de TikTok se aceptaron uno a uno con el motivo: «Claude, con el OK de Raúl para aprobar la tanda (23 nov): 4:5 en TikTok, el mismo caso que Raúl aceptó el 22 nov; se arregla en la fase 13 (hallazgo B)» (decisión técnica de Claude, con el OK de Raúl a la aprobación).
  - Resultado comprobado por la API: las 10 están en «Programada» (19:00, 19:30, 20:00, 20:30 y 21:00; una de Instagram y una de TikTok en cada hora), sin avisos de calidad abiertos ni alertas. Ninguna lleva música de Litoques (decisión 23). Defecto visual anotado y aceptado: la historia instagram-4 («busca a Lito y a Pachi») tiene la llamada a la acción en rojo encima de la letra manuscrita y se lee mal.
- **31 · Perfiles de Instagram y TikTok.**
  - Raúl dio permiso a Claude para revisar y mejorar los perfiles de Instagram (@elde_lito y @litoques) y de TikTok (@litoques.eldelito) y rellenar lo que falte: «eres libre de mejorar los perfiles como mejor creas» (respuesta de Raúl).
  - Cambios hechos por Claude (decisión técnica): (a) TikTok: foto de perfil cambiada por la de @litoques en Instagram; descripción nueva «🎸 Litoques, guitarra: lito6.bandcamp.com / 📖 El DeLito: books2read.com/u/3kxoo8» (79/80; antes tenía una «a» sobrante); el editor web de TikTok no ofrece campo de enlace en esta cuenta. (b) Instagram @litoques: descripción nueva «Guitarra española instrumental · Granada 🎸 / Disco autoeditado, cada tema en una toma: flamenca, acústica y looper / Spanish acoustic guitar · Spotify ↓» (149/150); los enlaces solo se editan desde el móvil. (c) Instagram @elde_lito: Raúl da después permiso expreso (23 nov, 22:34) para cambiar de cuenta en Chrome y revisarla; Claude cambia con el selector de cuentas de Instagram (sin contraseñas ni inicio de sesión nuevo). Estaba bien: nombre «El DeLito», categoría «Poeta», enlace books2read y foto de Raúl con la guitarra. Descripción ampliada, dejando la primera línea como estaba: «30 poemas que se leen… y se juegan · Kindle y tapa blanda en Amazon / Poemario ilustrado de Lito, desde Granada / Busca lo escondido en cada dibujo» (143/150; sin revelar los detalles escondidos). No se tocó la foto, que Raúl eligió. Los enlaces solo se editan desde el móvil, así que no se pudo añadir la página de autor de Amazon (amazon.com/author/litogrx) como segundo enlace: queda para Raúl. Raúl da después permiso para crear destacados en todas las cuentas (23 nov, 22:43) y Claude los crea con historias del archivo de cada cuenta (decisión técnica de Claude sobre qué historias y qué nombres). @elde_lito (antes sin destacados): «El libro» (las 3 ilustraciones «ya se puede adquirir en Amazon»), «En papel» (5 fotos del libro físico), «Preguntas» (las 2 preguntas de octubre) y «Cómo se hizo» (el artículo del 26 oct). @litoques (antes sin destacados): «Escúchalo» (5 historias de temas y del disco en Spotify), «Los temas» (6 grabaciones numeradas de septiembre) y «Cómo se hizo» (el artículo del 26 oct). Se dejaron fuera las historias con la miniatura en negro, el álbum de Litoques dentro de @elde_lito y las reenviadas de otras cuentas. Las portadas son las que propone Instagram por defecto (la de «En papel» sale difusa; se puede cambiar desde la app). TikTok no tiene destacados. La sesión de Chrome vuelve a quedar en @litoques, como estaba.
  - No se pasó TikTok a cuenta de empresa, para no arriesgar la conexión con Publer de las publicaciones de mañana (decisión técnica de Claude).
- **32 · TikTok se queda como cuenta personal** (Raúl, 23 nov, 22:43: la cuenta de empresa de TikTok exige ser una empresa real y no lo son, «así que se queda así»). Queda cerrada la duda de pasar TikTok a cuenta de empresa para poner enlaces. Se mantienen los enlaces cortos escritos en la descripción (decisión 31). Tampoco hay riesgo para la conexión con Publer.

### Fase 13 · Decisiones 33 a 42 (24 nov 2026, apuntadas durante la tanda del martes)

Raúl pidió apuntar estos puntos para la fase 13 mientras revisaba la tanda del 24 nov; cada uno se concreta con él al empezar su bloque. «Propuesta» es de Claude y no está decidida. Detalle en `docs/fase-13.md`.

- **33 · Todo lo que salió de la tanda del 24 nov entra en la fase 13** (Raúl, 24 nov). Hallazgos y pendientes en `claude/hallazgos-24-nov.md`, `claude/pendientes-24-nov.md` y, resumidos, en `docs/fase-13.md`.
- **34 · Se dejan salir en TikTok las dos publicaciones canceladas en SocialHub** (Raúl, 24 nov, 17:16): el reel «un verso para quien siempre está» (20:00) y el carrusel «dónde conseguir el libro» (21:00). En SocialHub quedan canceladas pero publicadas; la validación de las 21:30 las cuenta como esperadas.
- **35 · Filtro de «Aprobadas» en Publicaciones** (Raúl, 24 nov, 17:12). Bloque 7. **Hecho (29 nov):** chip «Aprobadas» en Publicaciones, entre «En revisión» y «Programadas»; prueba en `app.test.tsx`.
- **36 · Vista de fábrica: incidencias visibles** (Raúl, 24 nov, 17:14), con lo cancelado y movido. A concretar qué enseña el mapa. Bloque 7.
- **37 · Vista de fábrica con zoom: solo el título y clic a la ficha editable** (Raúl, 24 nov, 17:15). A concretar qué fichas y desde qué nivel de zoom. Bloque 7.
- **38 · Cancelar en SocialHub y que se cancele en Publer** (Raúl, 24 nov, 17:16), sin Claude si se puede; si no, con una «cancelación» a Claude.
  - Hoy SocialHub no puede borrar en Publer; la API de Publer para eso es de pago (decisión 17 del bloque 8.3) y la cuenta es gratuita.
  - Propuesta de Claude: (a) sin Claude, solo si hay una vía gratuita (sin comprobar); (b) encargo `socialhub.publer-cancel` que «Publicar con Chrome» ejecuta buscando la entrada por cuenta, hora y texto. Sería la primera vez que una tarea borra en Publer (hoy prohibido en su texto) y haría falta el OK de Raúl y comprobar que no borra otra cosa.
  - En las dos, la publicación queda cancelada en SocialHub hasta confirmar el borrado.
- **39 · Apuntalar el flujo de estados de una publicación** (Raúl, 24 nov, 17:25: lo considera «endeble»). **Aprobada tal cual por Raúl (29 nov): tabla de transiciones, «Cambiar fecha» en un paso, historial y aviso de manual que se resuelve solo.** Casos vistos con «Carrusel: un poema corto» (`2026-11-24-tiktok`):
  - En *Programada* los campos no se pueden editar y no hay botón Guardar; hay que pasarla antes a *Aprobada* y la pantalla no lo explica. Raúl cambió la fecha «al día 25» y no se guardó (siguió en el jueves 26 a las 01:30).
  - El aviso «Publicación manual con LEEME» y la vía «Manual» se quedan puestos aunque se cambie la fecha a una con margen; hace falta pulsar «Resuelto» y Raúl no sabía que existía. El texto de «Observaciones» se sustituyó por el del aviso y la nota original se perdió hasta volver a guardar.
  - Al pasar a *Aprobada* o cambiar la fecha con un encargo ya enviado a Claude, el encargo viejo sigue vivo en Drive y se crea otro; si la tarea del PC hace los dos, programa dos veces en Publer.
  - Las aceptaciones de avisos de calidad («vale mientras no cambie la publicación») se invalidan al cambiar la fecha sin avisar.
  - Hay publicaciones que bajan de *Programada* a *Aprobada* sin constar quién ni por qué (24 nov); la API no guarda historial de estados.
  - Propuesta de Claude: tabla de transiciones permitidas con el motivo de cada bloqueo visible en la ficha; «Cambiar fecha» en un solo paso que reprograma y anula el encargo anterior; historial de estados con quién y cuándo; que el aviso de manual se resuelva solo al volver a haber margen. Bloque 7, con el paso automático de la decisión 29.
- **40 · Control de duplicados de encargos y programaciones en Publer** (Raúl, 24 nov, 13:41).
  - Había 3 tareas «Programar en Publer» por publicación (15 para 5), de rondas distintas (23 nov 21:30, 24 nov 00:54 y 05:53), todas en espera con el mismo error de acceso a carpetas.
  - Al desbloquear una por publicación, dos resultados salieron con «Posible duplicado: se programó tarde o ya no hacía falta» (reel «un verso para quien siempre está» y carrusel «dónde conseguir el libro») y SocialHub dejó dos alertas «Revisa la programación». En Publer, a las 10:00, cada hora tenía una sola entrada: no hubo duplicados reales, pero SocialHub no lo supo.
  - Propuesta de Claude: no dejar vivos varios encargos `publer-schedule` por publicación (al crear uno nuevo, cancelar o marcar como sustituidos los anteriores); comparar con el calendario de Publer antes de dar por buena una programación y resolver solos los avisos de «posible duplicado» cuando el calendario lo confirma; poder descartar con motivo los resultados que ya no hacen falta; comprobar tras programar que la entrada figura como *Programada* y no *Publicada*.
  - Distinto del aviso de misma hora (8.1) y del de «posible duplicado» entre publicaciones. A concretar qué se controla.
- **41 · Comprobación diaria del acceso a las carpetas** (Raúl, 24 nov, 09:26: «quiero algo que valide cada día acceso a todas las carpetas necesarias»). Aprobada en principio por Raúl; no está creada. Decidido por Raúl (30 nov): se monta al reactivar las tareas, con su OK. Ver la decisión 46.
  - Propuesta de Claude: antes de las pasadas de la noche (antes de las 00:30), leer cada carpeta de trabajo de las dos marcas (`generados` entera, `info`, `publico`, `para-claude`, `de-claude`, `para-claude-pc`) y avisar si alguna no responde.
  - Decidido por Raúl (30 nov): «publico» sale de la comprobación de latidos. Corrección: Raúl había dicho «en ninguna», pero luego pasó la ruta de El DeLito, `G:\Mi unidad\socialhub\eldelito\encargos\publico`, que sí existe (está dentro de Encargos, con minúsculas). Litoques: `G:\Mi unidad\socialhub\litoques\encargos\publico`, también existe (30 nov, Raúl). Quedan `generados` entera, `info`, `para-claude`, `de-claude` y `para-claude-pc` de cada marca.
  - Rutas de `info` que dio Raúl (30 nov): `G:\Mi unidad\socialhub\eldelito\info` y `G:\Mi unidad\socialhub\litoques\info`.
  - Conectar `generados` entera y no subcarpeta a subcarpeta, porque cada día se crea una con la fecha nueva. Una pasada que termine sin hacer nada deja siempre un resultado con el motivo (la de las 06:02 del 24 nov terminó en 24 segundos sin dejar resultado).
  - Cómo se desbloquea un encargo en `needs_human` (aprendido el 24 nov): el resultado no se puede modificar ni repetir con el mismo nombre; se responde desde el detalle de la tarea en SocialHub («Enviar respuesta a Claude») y el encargo vuelve a salir pendiente (intento 1, con la respuesta en `human_answers`).
- **42 · SocialHub avisa cuando las tareas programadas no llegan a las carpetas** (Raúl, 24 nov, 21:06). Causa confirmada por Raúl: al regenerar las tareas programadas en algún momento no se les dio permiso para la unidad G: (donde está `generados`).
  - Las pasadas de «Publicar con Chrome» solo veían `2026-11-23-tiktok`; los encargos de TikTok fallaron o pidieron ayuda desde las 00:53 hasta las 20:50 sin que SocialHub explicara la causa. Las dos tareas no tienen carpetas asociadas (FOLDERS_STATE_NONE).
  - Decidido por Raúl (30 nov): cómo lo sabe SocialHub → «un archivo de latido por carpeta, cada día»: cada tarea escribe cada día un archivo en cada carpeta que ve; SocialHub avisa si falta o es de otro día.
  - Decidido por Raúl (30 nov): dónde sale el aviso → en «Necesita atención», como el aviso de Drive.
  - Decidido por Raúl (30 nov): un encargo que vuelva `failed` o `needs_human` por carpetas no accesibles sale en «Necesita atención» con el motivo y enlaza a la tarea.
  - Decidido por Raúl (30 nov): la comprobación diaria (41) se monta al reactivar las tareas, con su OK.
  - Decidido por Raúl (30 nov): SocialHub revisa los latidos antes de la pasada de las 00:30; si falta el de hoy, avisa.
  - Decidido por Raúl (30 nov): el latido es un único archivo por carpeta que se sobrescribe cada día (sin historial). Su propuesta recomendada era un archivo nuevo por día; Raúl eligió la otra opción.
  - Técnico (Claude, 30 nov, sin decidir por Raúl): el archivo se llama `latido.txt` y su fecha es la de última modificación, en hora de Madrid. La comprobación corre cada 5 min y guarda en la armería el estado «Latidos de las carpetas» (OK, BLOCKED con el motivo de cada carpeta, o IDLE). Carpetas: `generados` entera, `info` (dentro de la carpeta Material de la marca) y `para-claude`, `de-claude`, `para-claude-pc` (dentro de Encargos). Se enciende con `socialhub.latidos.enabled=true`, apagado por defecto, hasta reactivar las tareas. Falta confirmar: que la carpeta Material de cada marca es `…\eldelito` y `…\litoques`, y que las tareas escribirán `latido.txt` (sin tocar todavía).
  - Decidido por Raúl (30 nov): un encargo que falla o pide ayuda sale en «Necesita atención» con su motivo y, si hay carpetas sin latido de hoy, con la lista de esas carpetas. Técnico (Claude): el aviso del encargo toma la nota de la armería («latidos»); no hay vínculo encargo–carpeta, así que la lista es la de todas las carpetas sin latido.
  - Hecho en local (30 nov): FactoryAttentionServiceTest (5), LatidoCheckServiceTest (6), FactoryRecommendationsTest (55), ServicesWatchTest (6), ApiIntegrationTest (11) y ModularityTest (19), todos en verde. Pendiente: que GitHub lo confirme en Windows.
  - Al recrear una tarea programada hay que repasar que conserva las carpetas (checklist de regeneración, para el manual).
  - **Las dos tareas siguen activas, sin permiso sobre G: y sin tocar**: cambiarlas requiere el OK de Raúl (decisiones 15 y 25).

### Fase 13 · Decisiones 43 a 45 (24 nov 2026, noche; respuestas de Raúl al empezar la conversación de desarrollo)

- **43 · Orden de bloques sin cambios** (Raúl, 24 nov): 2, 3, 4, 5, 7, 8 y 6. Tenía delante tres opciones: adelantar solo lo urgente del bloque 7 (recomendada por Claude), adelantar el 7 entero o mantener el orden; eligió mantenerlo. Responde a la revisión que dejó dicha la decisión 28. Consecuencia: los fallos de Instagram por la API oficial, de estados y de acceso a carpetas no se arreglan hasta el bloque 7.
- **44 · Se deja salir la copia del carrusel «un poema corto» programada en Publer para el 25 nov a las 19:00** (Raúl, 24 nov): eligió «dejarla salir mañana» entre borrarla él a mano, dejarla o decidirlo al día siguiente. No se borra nada en Publer. Con las tareas desactivadas (45) nadie comprobará que salió ni la marcará «Publicada».
- **45 · Las dos tareas programadas se desactivan ahora** (Raúl, 24 nov, decisión 25 aplicada): eligió «desactivarlas ahora» entre darles permiso sobre G: y dejarlas activas, desactivarlas, o dejarlas como estaban hasta el final de la fase.
  - «Encargos de SocialHub» ya constaba desactivada desde las 21:41 (cambio que no hizo Claude). Claude desactivó «Publicar con Chrome (SocialHub)» a las 21:47 con el OK de Raúl, solo con el interruptor de activada: no se tocó su texto, su programación ni sus carpetas. Comprobado con la lista de tareas: ninguna recurrente activa (decisión técnica de Claude sobre cómo hacerlo).
  - Se actualizan y reactivan al terminar la fase 13 (decisión 15), con permiso sobre `generados` entera (decisión 42).
  - Mientras tanto SocialHub no programa en Publer ni marca «Publicada», y los encargos nuevos de TikTok esperan sin que nadie los haga. Ver la decisión 49, que reactiva antes la tarea de la nube.
- **46 · La comprobación diaria de acceso a carpetas va dentro de la fase, en el bloque 7** (Raúl, 24 nov): eligió «dentro de la fase» entre eso, crear ya una tarea de comprobación o dejarla fuera de la fase 13. Se diseña junto con el aviso de la decisión 42 y se activa al reactivar las tareas al final de la fase. No se crea ninguna tarea nueva ahora.
- **47 · Varias formulaciones del CTA de la marca** (Raúl, 24 nov): eligió esta opción entre omitir el CTA cuando el texto ya lo dice, mantener la decisión 19 tal cual y varias formulaciones. La marca guarda su CTA y unas pocas variantes de la misma frase y cada texto usa una distinta, en vez de un solo CTA para todas las piezas (decisión 19). Las variantes y dónde se guardan en la identidad de la marca se definen con Raúl en el bloque 4. Origen: hallazgo 23-17 (los 8 textos de la tanda del 23 nov acababan con la misma frase y parecía plantilla).
- **48 · Plan de la fase 13 confirmado y se empieza por el bloque 2** (Raúl, 24 nov, noche): decisiones 1 a 47 tal como quedan. Antes de crear la rama del bloque, Raúl mergea la PR #82 (solo documentación).
- **49 · «Encargos de SocialHub» se reactiva antes del final de la fase, para obtener el primer kit real** (Raúl, 24 nov, noche): eligió esta opción entre hacer el encargo del kit desde la sesión de Claude, esperar a reactivar las tareas al final de la fase 13 o reactivar la tarea ya.
  - Cambia en parte la decisión 45, solo para la tarea de la nube, que trabaja con Drive y no necesita permiso sobre G:. «Publicar con Chrome» sigue desactivada hasta el final de la fase, con permiso sobre `generados` entera (decisión 42).
  - Hay que actualizar el texto de la tarea con el tipo `socialhub.brand-kit`, que hoy no conoce. Eso solo se puede escribir cuando el contrato del kit esté programado (bloque 2), así que la tarea sigue desactivada hasta entonces (decisión técnica de Claude). Al reactivarla se enseña a Raúl el cambio exacto del texto.
- **50 · Plantillas del primer kit de El DeLito: cita, cierre del carrusel e historia** (Raúl, 24 nov, noche): eligió esas tres entre «solo la cita» y «la cita y todas las piezas con texto de hoy». Hoy SocialHub dibuja con código fijo la diapositiva del carrusel (ilustración arriba y texto debajo), su cierre, la historia y el texto del reel (`PieceGenerator`); la diapositiva del carrusel y el reel siguen dibujándose como hoy. Concreta la decisión 13.
- **51 · Kit también para Litoques en el bloque 2, con cierre del carrusel e historia y sin cita** (Raúl, 24 nov, noche): eligió pedirlo en este bloque (entre solo El DeLito, kit de Litoques y ocultar la recomendación) y esas dos plantillas (entre ellas, decidir tras ver el de El DeLito o añadir una pieza nueva para el disco). La cita queda solo para El DeLito. Orden técnico, decidido por Claude: primero El DeLito como piloto y después Litoques.
- **52 · El encargo del kit cuelga de una promoción de la marca** (Raúl, 24 nov, noche): entre eso y un encargo propio de la marca sin promoción. Si hay varias promociones, elige Raúl al pedirlo. Una marca sin promociones no puede pedir kit.
- **53 · Las plantillas van encima de la ilustración** (Raúl, 24 nov, noche): indican dónde va la imagen y no la sustituyen.
- **54 · Merge de las PR de la fase 13** (Raúl, 24 nov, noche): las mergea Claude si pasan en GitHub, avisando. Excepción a «solo Raúl hace merge» de `CLAUDE.md`, solo para esta fase.
- **55 · Arreglos de la revisión del kit de marca** (Raúl y técnicas, 24 nov, noche): **Raúl decidió** que los encargos duplicados se **bloquean** (409) y que las piezas permitidas van como campo de la marca (`kit_pieces`, migración V35: El DeLito cita, cierre e historia; Litoques y las demás cierre e historia; en datos reales el id de El DeLito es `el-delito`, en demo `delito`). **Técnicas (Claude):** (a) criterio único de «encargo abierto» = tarea de kit en cola, enviada, retenida, esperando respuesta o fallida con reintentos en **cualquier** promoción de la marca, o un kit pendiente; lo usan la API (pedir, «Pedir otra versión», «Nuevo encargo») y la recomendación «Genera el kit de X»; (b) aprobar y rechazar llevan `kit_id` y dan 409 «Ese kit ya no es el pendiente; recarga» si no coincide; (c) una plantilla que no se pinta bloquea proponer, aplicar y aprobar (y el botón «Aprobar» del frontal); (d) `@Version` en la fila del kit (`row_version`) para que aprobar y proponer a la vez no pisen el estado; (e) `image` obligatorio en cierre e historia y opcional (null) en la cita; (f) `previous_kit`/`approved_kit` del encargo van resumidos (paleta, ids y piezas, y SVG solo de las piezas pedidas) con un **tope de 512 KB** para los datos de entrada que añade el manejador: si se pasa, se omiten los SVG de referencia y se avisa (`reference_note`); (g) las vistas previas ya pintadas se recuerdan por huella del SVG (64 como máximo) para no pintar hasta 24 PNG en cada recarga de la ficha.
- **56 · Todos los bloques que faltan, seguidos** (Raúl, 25 nov, ~12:01): 3, 4, 5, 7, 8 y 6, una PR por bloque; Claude las mergea si pasan en GitHub (decisión 54) y todo se prueba a la vez al final.
- **57 · Alcance del bloque 8** (Raúl, 25 nov, ~12:02): lo que él apuntó (8.1: aviso de publicaciones a la misma hora, lectura de Word/odt y OCR) y, de 8.3, el nº 9 (avisos fuera de la app) y el nº 11 (mapa con más de 6 promociones). Se pueden añadir librerías gratuitas y de código abierto para Word/odt y OCR; al hacerlo se anotan aquí cuáles y por qué.
- **58 · Audio de los reels** (Raúl, 25 nov, ~12:03): campo de sonido por publicación y mezcla de tema de Litoques desde una carpeta de Drive. Tras la investigación del mismo día (Raúl: «adelante»): la API oficial de Instagram tiene desde el 1 jun 2026 una Instagram Audio API (solo con Facebook Login, que es el que usa SocialHub; busca música o sonidos originales autorizados y se adjunta al crear el reel con `audio_configuration`; el catálogo puede diferir del de la app; no hay equivalente documentado para carruseles de fotos). El bloque 5 intenta primero esa API para los reels y, si Litoques no sale en el catálogo, usa la mezcla de MP3 (plan B).
- **59 · Datos de la API de Instagram** (técnica, Claude, 25 nov): `is_ai_generated` se puede enviar al crear el contenedor (changelog del 28 sep 2026); se aplicará a la vía oficial para El DeLito (`aiGenerated` true) en el bloque 7. También: historias por la API sin stickers (el CTA va en la imagen), carrusel recortado a la proporción de la 1.ª imagen, límite de 50 publicaciones por 24 h y cuenta, e insights piden `instagram_manage_insights` (Facebook Login).
- **60 · Spec con plantillas (bloque 3)** (técnica, Claude, 25 nov): `promo-spec` v1 ampliado sin cambiar de versión: cita; infografía y meme en el contrato sin activar (error «todavía no está activo»); plantilla y campos en historia, cita y cierre del carrusel; `pagina` por diapositiva, cierre y pieza; `sonido {modo, tema}` por pieza. Puerto de salida `pieces.ApprovedTemplates` (raíz del módulo), implementado por `brandkit` (`ApprovedKitTemplates`, con `ObjectProvider<BrandKits>` para evitar un ciclo de beans): `pieces` no depende de `brandkit`. Con kit aprobado y plantilla válida: ilustración en la zona `image` del kit y plantilla encima (`renderOver` con fondo transparente; el kit debe dejar libre esa zona). Sin kit aprobado la plantilla se ignora con una línea de registro y la historia y el cierre usan `campos.titulo/texto/cta`; una cita sin plantilla o sin kit da error; una plantilla en carrusel fuera del cierre, reel, clip o comprimir da error. Carruseles de TikTok en 1080×1920 (imagen arriba de 1200 px y texto debajo; cierre sin plantilla con imagen de 900×1100): tamaños elegidos por Claude, pendientes de que Raúl los vea. Migración V36: `publication_file.page` y `source_name` (hallazgo K) y `publication.sound_mode`/`sound_track` (con checks). Sonido: `none`, `litoques_track`, `network` (el tema es obligatorio en «Elegir en la red»; endpoint `PUT /api/publications/{id}/sound`, 409 si está programada o publicada). El `weekly-spec` lleva `brand_templates` (sin SVG) con tope de 512 KB.
- **61 · Retoques tras la revisión del bloque 3** (técnica, Claude, 25 nov): un kit solo admite plantillas con `viewBox` de origen `0 0` (error claro en español; más simple que sumar el origen en la zona de la ilustración); un cierre con plantilla no exige `lineas` (el contrato lo pide solo sin plantilla); al regenerar piezas el sonido del spec solo se aplica si la publicación está en «Sin sonido»; al regenerar se actualizan la página y el archivo de origen de las piezas ya asociadas.

- **62 · Skills y reglas fijas en los encargos (bloque 4, paso A)** (técnica, Claude, 25 nov): `inputs.skills` (con `inputs.skills_note`) lleva solo las skills necesarias: el spec, `brand-profile` (sin entrevista), la de cada tipo de pieza (`carousel-writer` en Instagram, `tiktok-photo-mode` en carruseles de TikTok, `story-writer`, `quote-cards-and-text-graphics`), `hook-writer` y `platform-specs-and-validation`; los textos, `brand-profile`, `caption-writer`, `hook-writer` y `platform-specs-and-validation`; la revisión de calidad, `platform-specs-and-validation`; el kit, `brand-profile`, `design-and-templates`, `dataviz` y `frontend-design`. `infographic-and-data-viz`, `meme-and-culture`, Pinterest y miniaturas no se activan nunca. Las reglas fijas (sin imágenes IA, versos literales con citas, color de marca, sin Pinterest/YouTube) van en `rules` de esos encargos aunque la skill no exista, y una regla común a todos obliga a dejar siempre un resultado con el motivo (decisión 41, la parte del encargo). Si una skill no existe en la sesión, se sigue sin ella y se avisa en `warnings`.
- **63 · Textos escritos sin material interno (bloque 4, paso A)** (técnica, Claude, 25 nov): hallazgos A, C, I, J, 23-16, 23-17 y 23-19. `source_file` se pide como ruta completa y sin añadidos (el control de calidad lo acepta con añadidos en el bloque 7). El encargo a Publer (`publer-schedule`) va sin título de trabajo (el título y el objetivo salen genéricos) y sin nota interna, aviso, confirmación ni sonido; el spec y los textos tampoco reciben la nota (el balance y las propuestas sí). El sonido de una publicación solo viaja con `public_text: false` y un aviso de que no es texto público. Las cancelaciones cuya nota empieza por «Limpieza» no viajan como rechazos (sí las que tienen motivo propio). **CTA:** sin cambiar el modelo de datos, las formulaciones de la llamada a la acción de la marca son **una por línea** de `call_to_action` (de momento tiene una; las variantes las define Raúl); el encargo lleva `call_to_action_options` y la regla de usar una distinta en cada texto, y el control de calidad acepta cualquiera. **Hashtags por red** en los textos (`hashtags_by_network`: Instagram con las suyas, TikTok con las suyas, sin mezclar).
- **64 · Sonido en Publer y duplicados (bloque 4, paso A)** (técnica, Claude, 25 nov): decisión 23. En ningún caso Claude añade música desde Publer; con «Elegir en la red» el encargo dice el tema, que no es texto público, y Claude deja el aviso en `outputs.note` y `warnings` (no usa `needs_human`, que bloquearía una publicación ya programada) y SocialHub lo añade al resultado de la tarea («Falta elegir el sonido «X» en TikTok»). **Una sola programación viva por publicación** (decisiones 38 y 40): al pedir un `publer-schedule` nuevo se cancelan los anteriores abiertos de esa publicación; los que ya salieron a Drive se retiran (se borra su archivo de `para-claude-pc`) solo si Claude no ha dejado nada con su nombre en `de-claude`, y si la carpeta no está a la vista no se tocan; al sacar la publicación de «Programada» también se retira el encargo pendiente. Un encargo `publer-schedule` en cola que ya no es el vigente, de una publicación cancelada o que ya no tiene el margen mínimo de publicación por delante se cancela en vez de enviarse, y su «deadline» es el menor entre las 8 h de Publer y el margen de la red (nunca se publica al instante). **Revisión del bloque 4:** el encargo retirado queda `WITHDRAWN` (no `SENT`) y la tarea «Sustituida por un encargo nuevo» o «Retirada porque la publicación ya no está programada» (no «Cancelada por ti»); que Claude no haya dejado nada en `de-claude` no prueba que no lo haya empezado, así que si llega después un resultado `completed` de un encargo retirado se avisa («Posible duplicado… Revisa Publer y bórrala allí si sobra») en vez de descartarlo; el archivo se borra de Drive tras confirmar la transacción y el resultado se busca por el prefijo `<tarea>-<intento>`; el límite del encargo es el mismo en la vía y en el encargo (el menor entre las 8 h de Publer y el margen de la red) y, si un encargo se cancela sin enviar, el motor sigue por otra vía. **Cancelar en SocialHub y en Publer (decisión 38): opción (a), conservadora**, sin tipo de encargo nuevo: la publicación queda cancelada en SocialHub y el aviso «bórrala allí a mano» sigue donde estaba; la opción (b), `socialhub.publer-cancel` ejecutado por «Publicar con Chrome», queda pendiente de que Raúl la elija. **Orden spec, piezas, textos (23-12):** el encargo automático de textos espera a que la publicación tenga piezas. La regla del spec (23-11) no cambia: ya pedía el spec con 3 o más pendientes o la más próxima en menos de 3 días (ahora con prueba); no se ha podido reproducir por qué no salió solo el 24 nov.
- **65 · Vídeo con escenas y audio (bloque 5, paso A)** (técnica, Claude, 25 nov; Raúl no estaba disponible, se eligió lo más conservador): decisiones 21, 23, 26 y 58 y hallazgo 23-23. (a) `promo-spec` v1 ampliado sin cambiar de versión: `escenas` en reel y clip (`plantilla`, `campos`, `img`, `duracion_s` de 1 a 30 s, `transicion` corte o fundido); hasta 12 escenas y 90 s en total; con `escenas`, el reel no necesita `versos` ni el clip `video` (se ignoran `video`, `gancho`, `versos` y `final` con una línea en el registro). La transición es cómo ENTRA la escena desde la anterior (en la primera no se usa); «fundido» = salida a negro y entrada desde negro (0,4 s), no un cruce. Cada escena se codifica en su archivo con los mismos parámetros (1080×1920, 30 fps, H.264, sin audio) y se unen con `concat` sin recodificar; el audio se pone después copiando el vídeo. La plantilla de una escena es de «historia» o «cita» del kit aprobado (9:16); sin kit, la escena usa `campos.titulo` y `campos.texto`, o solo la imagen. El reel guarda la primera escena como portada. (b) Ajuste nuevo «Carpeta de audio de Litoques» (ruta local, `/api/settings/audio`; sin pantalla todavía): el MP3 se busca por el nombre del tema (sin tildes ni mayúsculas, ignorando un número de pista inicial, con subcarpetas hasta 3 niveles; solo `.mp3`). Si no hay carpeta, no está disponible, no hay MP3 o hay varios que encajan, error en español ANTES de generar nada. `litoques_track` mezcla el tema con fundido de entrada y de salida solo en reels y clips (en las demás piezas se anota en el registro y no se mezcla); `network` y `none` dejan el vídeo sin pista (un clip pierde también la del vídeo original). Un reel o clip con `audio` y `sonido` a la vez es un error (se usa solo uno). (c) Instagram Audio API (`GET /ig_audio?audio_type=music&user_id&search_query`, parámetro `audio_configuration={"audio_id":…}` en el contenedor del reel): solo con `sound=network` y tema, solo en reels; se adjunta únicamente si hay UN sonido cuyo título es el tema y cuyo artista contiene «Litoques». Sin coincidencia, con error de Meta al buscar o si Meta rechaza o no procesa el contenedor con el audio, el reel se publica igual sin audio y la publicación queda con el aviso «Falta elegir el sonido «X» en Instagram» (también en las que no son reel, que la API no cubre). Nunca bloquea ni publica antes de la hora. **No comprobado con una cuenta real:** que SocialHub (Facebook Login) tenga el permiso de la Audio API, que el disco de Litoques salga en el catálogo autorizado a terceros y que `audio_configuration` se admita junto a la subida resumible (la documentación solo lo muestra con `video_url`). (d) Hallazgo 23-23: aviso de calidad (con ffprobe) en los vídeos de TikTok que no se pueden leer, no tienen imagen o no son 9:16; si ffprobe no está disponible no se avisa. Los avisos se pueden aceptar, como los de las imágenes.
- **66 · Cancelar en Publer con Chrome: `socialhub.publer-cancel`** (Raúl, 29 nov: opción (b) de la decisión 38, con su OK para este encargo; detalles técnicos de Claude): al sacar de «Programada» o cancelar una publicación que Claude había programado en Publer (el trabajo estaba `SCHEDULED` en la vía Publer, es decir, hay resultado `publer-schedule` con `scheduled`), SocialHub crea UN encargo `socialhub.publer-cancel` («Cancelar en Publer», estación «Programación», `para-claude-pc`, no automático) y la ficha dice «Pendiente de borrar en Publer». Si nunca se programó en Publer (encargo aún sin resultado, otra vía, aprobada sin programar) no se crea nada y todo sigue como antes. Antes de crearlo se retira el anterior abierto de esa publicación (el mismo control de `supersede` de la decisión 40). `inputs` lleva `publer_account`, `publication` {id, red, `scheduled_at` en UTC, `scheduled_at_madrid`, zona, `text_start` (200 caracteres), nombres de archivo}, `search` (cuenta, hora, texto y tolerancia de 1 minuto) y `how`; una regla fija más en `rules`. Reglas para Claude: buscar en el calendario de esa cuenta la entrada de esa hora (±1 min) y ese texto; BORRAR solo esa entrada; si ya está publicada, no borrarla y devolver `needs_human`; si hay más de una que encaje, no borrar ninguna (`needs_human`); si no aparece, `completed` con `deleted: false, found: false`; no tocar ninguna otra entrada ni red; nunca programar ni publicar. `outputs`: `{deleted, found, published, summary}`; el motivo, en `warnings` o `error`. Resultado: `deleted` → «Cancelada en Publer» (se quita el aviso); `found: false` → «No aparece en Publer; revísalo a mano» (con alerta); `needs_human`, `failed`, `published` o resultado no válido → «Estaba programada en Publer: bórrala allí a mano (motivo)». El resultado solo cambia el aviso si sigue siendo el de este borrado (nunca pisa otro). Técnicas: `needs_human` también avisa al módulo (`AiRequestType.reportsHelp`) aunque el tipo no sea automático; el hueco del plan gratuito de Publer sigue ocupado mientras esté pendiente; un resultado tardío de un encargo retirado solo cuenta si borró. **Consecuencia de «no automático»:** el encargo cuenta en el límite diario de encargos a Claude y puede quedar en cola si se ha alcanzado. **Es la primera vez que una tarea borra en Publer, solo para este encargo y solo esa entrada:** el texto vigente de «Publicar con Chrome» sigue prohibiendo borrar y no se toca hasta reactivarla (decisión 45); ver `docs/tarea-programada-encargos.md`. Sustituye a la opción (a) conservadora anotada en la decisión 64.
- **67 · CTA por marca (Raúl, 29 nov)**: las formulaciones del CTA van en el campo «Llamada a la acción» de la Identidad de cada marca, una por línea (opción A). No cambia el kit. Comprobado (29 nov): no hay código que elija la formulación. La regla de escritura (`AiWritingRules.CTA`) pide a Claude una formulación por publicación, copiada tal cual, y distinta de la anterior. Sin cambios.
- **68 · Kits de marca (Raúl, 29 nov)**: los dos kits están pedidos (29 nov, por la tarde, con el navegador integrado, a petición de Raúl). El DeLito, con cita, cierre del carrusel e historia, con la promoción «Primera»; Litoques, con cierre del carrusel e historia, sin cita, con la promoción «Test inicial». Ambos muestran «Encargo en curso» en la app; el encargo lo recoge la tarea «Encargos de SocialHub» y el kit aparecerá para aprobarlo.
- **69 · Carpeta de audio de Litoques (Raúl, 29 nov)**: SocialHub lee las pistas de la copia sincronizada en el PC, `G:\Mi unidad\cositas artisticas\DeLito\Copia de Mp3` (18 pistas, de tamaños idénticos a la original en `G:\Mi unidad\cositas artisticas\Litoques\Mp3`). Raúl prefirió la copia frente a la original (29 nov, 16:02). La ruta no se ha pegado. **Aplazada por Raúl (29 nov, 19:17): la versión instalada no debe tenerla; se deja de momento.** Con SocialHub abierto (29 nov, por la tarde) no encontré en la app ninguna tarjeta «Carpeta de audio de Litoques» (revisadas la marca Litoques, «Encargos a Claude», «Google Drive (carpetas)», FFmpeg y «Claude en el PC»); la decisión 65 ya decía «sin pantalla todavía». Hace falta decidir dónde se pega (pantalla nueva o `/api/settings/audio`).
- **70 · Tamaños de TikTok (Raúl, 29 nov, después: «solo cambia el cierre»)**: el cierre del carrusel de TikTok pasa a 1080×1920 (9:16), con la foto a todo el ancho y una franja crema de 680 px abajo para el texto. La imagen de las diapositivas se queda en 1200 px. Técnica: guías de terceros de 2026 recomiendan 1080×1920 para carruseles de fotos y desaconsejan mezclar proporciones. Hecho en `PieceGenerator.carousel()`, solo en la rama sin plantilla de kit (con kit, el cierre usa su plantilla). Comprobado con `PieceTemplatesTest` y `PiecesApiTest` (en verde); el aspecto visual todavía no se ha mirado en la app. Raúl confirma la franja crema para el texto (29 nov, pregunta en la conversación; prefirió eso frente a poner el texto encima de la foto).
- **71 · Id de El DeLito (Raúl, 29 nov)**: `el-delito`. Comprobado (29 nov): la migración V35 ya trata `el-delito` como id real y `delito` solo como id del modo demo. No hace falta cambiar nada.
- **72 · Tema «elegir en la red» (Raúl, 29 nov)**: opcional en las dos marcas. Si no se elige tema, la pieza sale sin sonido y con aviso en la ficha; no se bloquea la publicación. Hecho (29 nov, bloque 7): dominio, migración V38, validación del spec, flujo y editor. Sin tema, «Elegir en la red» se guarda sin nombre y la publicación sale sin sonido, con aviso. «Tema de Litoques» sigue exigiendo el nombre.
- **73 · Cancelada que la red ya publicó pasa a Publicada sola (Raúl, 29 nov)**: Raúl eligió «Pasarla a Publicada» entre eso, dejarla cancelada con aviso o no tocarla; y «Automática cuando Publer lo confirme» entre a mano y automática. Hecho en SocialHub (pruebas de dominio en verde; falta comprobarlo con la lectura real): al leer el calendario (`CALENDAR_READ`), una publicación cancelada que aparece en la red como publicada con su identificador o enlace pasa a Publicada con ese enlace y queda anotada en el historial como cambio de Claude. Sin cambios en la tarea «Publicar con Chrome»: su lectura de la red ya devuelve `publication_id`. Funciona cuando esa lectura diaria vuelva a estar activa (decisión 45).
- **74 · Si una tarea de Claude deja dos resultados, vale el último que llegue (Raúl, 29 nov)**: Raúl eligió esta opción entre eso y «Avisar y que lo mires tú». Caso del encargo `ba107428-1` (24-4): primero «necesita ayuda» por falta de acceso a G:, luego «completado»; SocialHub se quedaba con el primero y la tarea seguía en espera. Hecho: un resultado válido sustituye a la petición que Claude dejó en «necesita ayuda» y cierra la tarea, aunque Raúl no haya contestado. Pruebas: `AiExchangeTest` (8 en verde, con un escenario nuevo) y 809 de producción, IA y publicación en verde (local).
- **75 · Incidencias y zoom de la fábrica, en las publicaciones (Raúl, 30 nov)**: Raúl eligió «Un aviso en cada publicación» (36), «En la tarjeta de la promoción» (36), «Solo el título; al pinchar, su ficha editable» (37) y «Solo el nivel 3» (37). Hecho: la tarjeta de cada promoción lista hasta tres publicaciones con incidencia, solo en el nivel 3 de zoom; al pulsar una se abre su ficha editable en el centro de control. El contador «Incidencias» sigue visible en el nivel 2. Pruebas: 139 del editor y del mapa en verde, y la suite completa de 203 en verde. Sin comprobar en el navegador. Pendiente: las tareas dentro de las estaciones en el nivel 3 (solo el título y ficha editable), que no entran en este paso.
- **76 · Tareas en el mapa, nivel 3 (Raúl, 30 nov)**: Raúl eligió «El panel de la tarea» entre eso y «Una ficha nueva editable» (una tarea no tiene ficha editable: título, objetivo y datos de entrada no se guardan desde el mapa). Hecho: en el nivel 3 cada tarea de una estación se ve solo por su título (con su punto de estado); el agente, el progreso, el motivo y los pasos quedan en su panel, que se abre al pulsarla, como hasta ahora. Pruebas: la suite del frontal, 204 en verde, y el build. Sin comprobar en el navegador.

- **77 · Revisión de arquitectura, calidad de los tests y versiones (Raúl, 30 nov, para después de esta fase)**: Raúl pide, al cerrar la fase 13, tres trabajos. No se empieza antes del cierre. (a) Revisar que todo el código cumple la arquitectura definida, y que ArchUnit y Spring Modulith funcionan en todos los módulos. (b) Pasar PIT (mutation testing) para medir la calidad de los tests; si sale baja, una tarea aparte para mejorarla. Antes de añadir PIT, hay que preguntar a Raúl (regla de librerías); el proyecto ya tiene la comprobación «Mutación de las clases cambiadas» en la CI, así que habrá que ver qué cubre. (c) Actualizar las versiones de Java, Spring Boot y las librerías del backend y del frontal, con la CI en verde antes de dar nada por hecho. Cada punto es un bloque con su rama y su PR.

- **Estado del bloque 2** (25 nov): hecho; PR #83 mergeada el 25 nov por Claude (decisión 54) con la CI en verde (el backend en Windows pasó al 2.º intento: `InstagramRouteTest` es inestable en Windows y no es del bloque).
- **78 · Revisión del borrado en Publer (técnica, 30 nov; Raúl dijo «Vale» a arreglar los puntos 1, 3 y 4)**: `«Cancelar en Publer»` tiene `automatic = false` (decisión 66), así que su bloqueo a mano es una regla propia y no depende de `automatic`. Hecho: (4) `AiOrdersService.submit` rechaza el encargo manual de «Cancelar en Publer» («lo encarga SocialHub al cancelar una publicación»); prueba `AiOrdersServiceTest`. (3) Cancelar o descartar a mano el encargo de borrar deja la entrada como «Estaba programada en Publer: bórrala allí a mano (Raúl canceló a mano el encargo de borrarla)»; evento nuevo `TaskCancelledByHand`, que solo sale desde la orden manual, no al retirar un encargo por otra causa (`withdraw`, p. ej. al reprogramar); pruebas `TaskTest` y `PublishingModuleTest`. (1, resto) Si Claude ya tiene el encargo de borrar (enviado, sin resultado) y la publicación se reprograma, la nueva programación espera (`Held`) hasta que el resultado llegue. Raúl lo eligió el 30 nov («Esperar a que Claude termine»). Hecho: `AiOrders.inProgress` (usa `latestWaitingOf`: el último envío sigue en `SENT`) y `PublerRoute.schedule`; pruebas `AiOrdersServiceTest`, `PublerRouteTest` y `PublishingEngineTest`. Límite: SocialHub no sabe si Claude ya ha recogido el encargo; «enviado y sin resultado» es lo más cerca que puede estar. Si la tarea de Chrome deja de responder, las reprogramaciones de esas publicaciones esperan. El borrado sigue buscando la entrada por cuenta, hora y texto; si encaja más de una, no borra ninguna. (1, parte pendiente, cerrada por Raúl el 1 dic: «Dejarlo como está hoy») Un encargo de borrar que aún no ha salido, cuando la publicación vuelve a SocialHub, sigue como estaba. Una regla que lo retiraba cuando la publicación ya no estaba cancelada también retiraba los de publicaciones que pasaban de Programada a Aprobada; se quitó. Si la publicación vuelve a «Programada» con ese borrado sin enviar, el código hace esto: `PublishingEngine.start` quita la marca «Pendiente de borrar en Publer» (`ownFlag` la incluye), `PublerRoute.schedule` solo espera si el borrado ya salió (`AiOrders.inProgress`), y la programación nueva se crea enseguida. La entrada anterior sigue en Publer hasta que Claude la borre; si su hora llega antes, se publica. Si la hora nueva coincide con la anterior, el borrado encuentra dos entradas y, según la regla de arriba, no borra ninguna. Esto se ha leído en el código; no tiene prueba que lo fuerce. Pendiente aparte: si Raúl quiere un aviso en ese caso, se pregunta. (2, límite diario) Raúl eligió el 30 nov que borrar en Publer no cuente en el límite diario; cambia la 66 en ese punto. Hecho: `AiRequestType.countsInDailyLimit()`, usado en el despacho y en el conteo de `usedToday`; prueba `PublerCancelTest`. (2, alerta) Raúl eligió que «Pendiente de borrar en Publer» salga en «Necesita atención» (30 nov). Hecho en `PublishingQueriesService.publishAlerts`; prueba `PublishingModuleTest`. (4b) No hecho, descartado: exigir que la publicación esté «Cancelada» con la marca de borrado no encaja con reprogramar, porque `stop()` pide el borrado con la publicación aún «Programada» y la marca se pone después de crear el encargo. Raúl dijo «Sigue» el 30 nov a esta propuesta.
- **79 · Borrado pendiente en Publer bloquea los cambios (elección de Raúl, 30 nov)**: Raúl eligió bloquear los cambios mientras hay un borrado pendiente en Publer, en vez de guardar una copia del texto o borrar por identificador. Motivo: Claude busca la entrada por cuenta, hora y texto; si el texto cambia antes de borrarla, no la encuentra. Premisa comprobada: cancelar no bloquea la edición. `requireEditable()` solo impide cambiar una publicación programada, publicándose o publicada; una cancelada sí admite cambios de texto, y solo puede volver a Idea. Hecho: la marca «Pendiente de borrar en Publer» pasa al dominio (`Publication.PENDING_REMOVAL_FLAG`, `removalPending()`) y `PublishingEngine` la reutiliza; mientras está, `requireEditable()` impide cambiar texto, hashtags, sonido y datos, y `changeStatus` impide volver a Idea. La marca cambia cuando el borrado termina, bien o con fallo. Pruebas: `PublicationTest.aPendingDeletionInPublerFreezesTheTextAndTheCancellation` y `PublishingModuleTest.aCancelledPublicationWhoseEntryIsBeingDeletedCannotGoBackToIdea`. Alternativas no elegidas: copia del texto al programar (punto 2 de la decisión 78) y borrar por el identificador de la entrada en Publer (sin comprobar si Publer lo muestra y si Claude lo devuelve; cambiaría las instrucciones de Claude, así que necesitaría tu OK).
- **80 · Cambiar fecha de una publicación en Publer (elección de Raúl, 30 nov, opción b)**: el revisor encontró que «Cambiar fecha» de una publicación programada en Publer pedía borrar la entrada vieja, pero el encargo leía la fecha al enviarse, ya nueva: Claude buscaba la entrada a la hora nueva. Raúl eligió b: no se cambia la fecha de una publicación programada en Publer; primero se pasa a «Aprobada», se espera a que el borrado termine y luego se cambia la fecha. Hecho: `PublishingEngine.requireNotScheduledInPubler` (lo llama `PublishingService.reschedule`), que bloquea si el trabajo está programado en Publer; `Publication.checkReschedule` impide cambiar la fecha mientras hay un borrado pendiente (decisión 79). `AiAutoRetry` no reintenta solos los borrados fallidos (decisión 66), porque una entrada nueva a la misma hora podría ser la que se borrara. Pruebas: `PublicationTest.aPendingDeletionInPublerBlocksRescheduleUntilItIsDone`, `PublishingEngineTest.aPublicationScheduledInPublerCannotBeRescheduledInPlace` y `AiAutoRetryTest.aFailedDeletionInPublerIsNeverRetriedBySocialHub`. Sin cambios: pasar a «Programada» con un borrado pendiente sigue reteniendo la programación hasta que el borrado termine (elección del 30 nov). Punto 2 del revisor (borrado fallido con una programación en espera): resuelto en la decisión 81.
- **81 · Borrado fallido con una programación en espera (elección de Raúl, 30 nov)**: si el borrado de la entrada anterior falla mientras una nueva programación espera, no se programa: la entrada vieja seguiría en Publer y la nueva la duplicaría. Raúl eligió no programar en ese caso, frente a programar y avisar. Hecho: `PublishingEngine.removalFailed` cancela la programación en espera (`cancelHeldSchedule`) y deja el aviso «Estaba programada en Publer: bórrala allí a mano … No se ha programado la nueva fecha: vuelve a programarla después». La publicación sigue con estado «Programada» hasta que alguien la cambie: no se cambia sola. Antes el aviso se perdía (punto 2 del revisor), porque al programar se quitaba la marca de borrado pendiente. Prueba: `PublishingEngineTest.aFailedDeletionKeepsAHeldScheduleFromGoingAhead`. Si el borrado sale bien, la programación sigue esperando y se hace después, como antes.
- **82 · Bloque 8: todo el 8.3 entra y se parte en cuatro sub-bloques (Raúl, 1 dic)**: entran el 8.1 y todo el 8.3 (nº 9 a 20 y 25 a 27; los 21 a 24 siguen aparcados). Cada sub-bloque tiene su rama y su PR: 8a (8.1, nº 1 a 3), 8b (nº 9, 10, 14), 8c (nº 13, 25, 26, 27) y 8d (nº 11, 12, 15 a 20). Se empieza por el 8a. Los nº 4 a 8 son de Raúl, y el nº 20 (Mac real) no lo puede probar Claude. Aún no decidido: si los nº 12 y 16 se hacen con la revisión de arquitectura y PIT (decisión 77). Técnica: el plan de cada sub-bloque va en `docs/fase-13.md` antes de tocar código.
- **83 · Aviso de choque en el bloque 8a: dos ya programadas a la misma hora (Raúl, 1 dic)**: el hueco del punto 1 del 8.1 es el caso de dos publicaciones ya programadas (misma marca y red) a la misma hora. Hoy el choque solo mira las que aún se pueden mover (`PublicationInsights.MOVABLE`), así que no avisan. Técnica: el aviso solo avisa, no bloquea, y sale en «Necesita atención». Pendiente de OK en el plan.
- **84 · Librerías para leer Word y odt (Raúl, 1 dic)**: OK para Apache POI (docx) y odfdom (odt), ambas con licencia Apache 2.0, que se comprobará antes de añadirlas. Lo leído sigue con los mismos límites que el PDF.
- **85 · OCR para comprobar citas con Tesseract (Raúl, 1 dic)**: el OCR lee el texto de las imágenes para comprobar las citas. Necesita Tesseract instalado en el PC (licencia Apache 2.0). Técnica: llamar al programa `tesseract` sin librería Java nueva; si no está instalado, la comprobación avisa en «Necesita atención». Pendiente de OK en el plan.
- **86 · Bloque 8a: desvíos del plan aprobado (Raúl y técnica, 1 dic; los puntos b y c confirmados por Raúl el mismo día, ver la 87)**: (a) Raúl eligió leer el `.odt` **sin odfdom**. odfdom trae `xercesImpl`, que se registra como analizador XML de la JVM y hacía que el kit de marca rechazara plantillas válidas. Ahora el `content.xml` del zip se lee con el mismo analizador seguro que usa el kit, sin DOCTYPE ni entidades y con un límite de 50 MB descomprimido; prueba `FileDocumentReaderTest`. (b) Técnica, confirmada por Raúl: el choque salta a menos de 30 minutos (la separación `FreeSlot.SPACING` que ya usa el resto de choques), no solo a la misma hora exacta; prueba `PublishingModuleTest.twoScheduledAtTheSameTimeInTheSameBrandAndNetworkAreListedAsAClash`. (c) Técnica, confirmada por Raúl: sin Tesseract, la imagen sale como «sin verificar» en el editor, no en «Necesita atención» como decía el plan; llevarlo a las alertas exige engancharlo a `publishAlerts`. Además, el aviso de choque usa las publicaciones y las marcas que ya lee la vista de la fábrica: así `/api/factory` no hace consultas extra (prueba `ApiIntegrationTest`, límite de 20).
- **87 · Respuestas de Raúl a las preguntas del 1 dic (Raúl, 1 dic)**: (1) Tesseract ausente: la imagen sale como «sin verificar» en el editor, no en «Necesita atención» (confirma el punto c de la 86). (2) El choque avisa a menos de 30 minutos (confirma el punto b de la 86). (3) El 8b empieza tras el merge de la PR del 8a, no antes. (4) Bloque 8.2 de Raúl: los nº 4 a 7 están hechos según él (dijo «creo»); el nº 8 (comparar el portátil con la torre HP) se descarta. (5) «Publicar con Chrome», parada desde el 24 de nov: se mira al cerrar la fase 13, no antes. (6) Las tareas programadas y el latido siguen desactivados hasta cerrar la fase 13; no se reactivan sin su OK. La corrección de la línea 241 de `docs/tarea-programada-encargos.md` va en una PR aparte. (7) Decisión 78, punto 2: no hay aviso al usuario cuando una publicación vuelve a «Programada» con un borrado pendiente en Publer; se queda como está.
- **88 · El merge lo hace Claude, siempre con permiso de Raúl (Raúl, 1 dic)**: se quita la regla «solo Raúl hace merge». Desde ahora mergea la sesión principal de Claude, nunca un subagente, y solo después de pedirle permiso a Raúl para cada PR y con la CI en verde. Sigue vigente: nunca force push, una rama y una PR por bloque. Sustituye a la excepción de la decisión 54, que valía solo para la fase 13, y a los permisos puntuales de las PR #32 a #35. Hecho: `CLAUDE.md` y `docs/como-trabajar.md`. El subagente `programador` mantiene su «nunca merge».
- **89 · Bloque 8b, nº 9: avisos fuera de la app por Windows y solo de lo que necesita atención (Raúl, 1 dic)**: Raúl eligió el aviso de Windows (globo desde el icono de la bandeja) frente a correo, móvil con ntfy o varios a la vez, y que avise solo de lo que hoy sale en «Necesita atención», no de publicaciones que salen ni de un resumen diario. Cada aviso sale una sola vez. Consecuencia: ni correo ni claves ni librerías nuevas. Solo avisa si hay alguien delante del PC.
- **90 · Bloque 8b, nº 10: comprobar y documentar, sin código (Raúl, 1 dic)**: Meta solo prueba programar desde la web de Instagram en algunas cuentas. Raúl comprobará si sus cuentas la tienen y Claude lo documenta. No se prepara el respaldo con Chrome mientras no exista la opción.
- **91 · Bloque 8b, nº 14: prueba real de una historia de imagen en Publora (Raúl, 1 dic)**: Raúl eligió una prueba real frente a solo revisar la documentación. Publica de verdad en la cuenta que elija, programada con el margen mínimo. Según el resultado, SocialHub mostrará un mensaje claro si Publora la rechaza.
- **92 · Bloque 8b, nº 9: cómo se han hecho los avisos de Windows (técnica, 1 dic; los puntos marcados siguen pendientes de confirmar por Raúl)**: se avisa de todo lo que devuelve `FactoryAttention.attention()`, que es lo mismo que pinta «Necesita atención» (producción, encargos retenidos, lo que impide publicar, PC sin latido, cuentas de Publer llenas, alertas de publicación y servicios no disponibles). **Módulos:** la lógica va en `factory` (`DesktopAlertsService`, tarea cada minuto); el puerto de salida `DesktopNotifier` está en `platform.desktop`, porque `ModularityTest` impide que `launcher` use `factory.domain` y la regla hexagonal impide que un adaptador de salida de `factory` llame al puerto primario `Launcher`; el adaptador es `launcher/adapter/out/tray/TrayBalloon`, que busca el icono por su texto. **Comportamiento:** la identidad de una alerta es tipo + elemento + título (el detalle no cuenta); en las cuentas de Publer llenas solo cuenta el título antes de los dos puntos, para no avisar otra vez si cambia el número en espera; las ya avisadas se guardan en `notified_alert` (migración V40) y se borran cuando la alerta desaparece; si una alerta desaparece y vuelve, avisa otra vez; sin bandeja, sin `Desktop.enabled()` o en modo demo no hace nada ni consulta; un globo que falla se da por avisado, para no repetirlo cada minuto; con el interruptor apagado no consulta ni guarda nada. **Pendiente de confirmar por Raúl:** (a) más de 3 avisos nuevos a la vez salen en un solo globo con el recuento, con los errores primero; (b) al reactivar el interruptor, o tras actualizar SocialHub, lo que ya esté pendiente avisa una vez. Interruptor: clave `notices.desktop_alerts_enabled`, activado por defecto, `GET/PUT /api/settings/notices`, tarjeta «Avisos de Windows» en Ajustes. Pruebas: `DesktopNoticeTest`, `DesktopAlertsServiceTest`, `JdbcNotifiedAlertsTest` y `NoticeSettingsApiTest`. El globo en sí no se ve en la CI: se comprueba a mano en el PC de Raúl.
- **93 · Bloque 8c, nº 13: anti-SSRF, riesgo aceptado (Raúl, 1 dic)**: Raúl eligió aceptar el límite conocido de «DNS rebinding» (decisión del bloque de enlaces: cada salto resuelve el nombre y rechaza direcciones privadas, pero `java.net.http` vuelve a resolverlo al conectar) y cerrarlo con una nota, en lugar de conexiones propias. Motivo: el daño posible es leer 4 KB de una dirección interna y solo se muestra «Enlace OK» o «No responde». Sin código. Alternativa no elegida: conectar por la dirección ya comprobada, sin librerías, con riesgo de romper enlaces HTTPS que hoy funcionan.
- **94 · Bloque 8c, nº 25: Whisper.cpp descartado por ahora (Raúl, 1 dic)**: hoy SocialHub no transcribe nada y los reels llevan música, no voz. Se retomaría si hay vídeos con voz; haría falta instalar el programa y un modelo de voz, gratuitos.
- **95 · Bloque 8c, nº 26: presupuestos de IA descartados y paradas de seguridad dadas por cubiertas (Raúl, 1 dic)**: el presupuesto no aplica porque SocialHub no llama a la API de Claude. Las paradas que ya existen (límite diario de encargos, reintentos controlados de `AiAutoRetry` y aviso de caducidad de la conexión de Instagram) cubren lo importante. Alternativa no elegida: parar y avisar tras varios errores seguidos de una publicación o un encargo.
- **96 · Bloque 8c, nº 27: varias instalaciones descartadas por ahora (Raúl, 1 dic)**: con una sola instalación no hace falta la exclusión; estaba pensado para la torre HP, ya descartada. SocialHub no afirma ser multiusuario ni distribuido (especificación, §16). Se retomaría con dos ordenadores a la vez.
- **97 · Bloque 8d: qué entra (Raúl, 1 dic)**: (nº 11) el mapa con más de 6 promociones enseña seis tarjetas y un «+N más» que despliega la lista, como «Necesita atención»; Raúl lo prefirió frente a paginar con flechas o desplazar con barra, y frente a dejarlo hasta que haga falta. (nº 15) una promoción dada de alta con inicio en una semana pasada recibe también las propuestas de lo que queda de la semana en curso, no solo las de la siguiente; ajusta la regla «la primera semana es la de su fecha de inicio» de la fase 11, que sigue valiendo para las que empiezan esta semana o después. (nº 19) se quita Metricool de los dos prototipos HTML de `docs/prototipos`; ya no está en el código ni en el modo Demo.
- **98 · Bloque 8d: qué se aplaza o descarta (Raúl, 1 dic)**: (nº 12) el umbral de PIT del 75 % se deja para el trabajo de PIT tras cerrar la fase 13 (decisión 77): imponerlo ya fallaría PR, porque la primera medición dio 26 % con pruebas unitarias. (nº 16) los tipos anidados de puertos secundarios se sacan al dominio con la revisión de arquitectura de la decisión 77. (nº 17) TikTok por su API oficial y Publer Business siguen descartados. (nº 18) OpenCode no se incorpora por ahora; Claude sigue siendo el único agente y la especificación (§7.4) deja la arquitectura abierta. (nº 20) probar FFmpeg y el `.dmg` en un Mac real queda pendiente de Raúl, sin fecha; macOS se sigue probando solo en GitHub y no se promete que funcione en un Mac real.
- **99 · Bloque 8d: cómo se han hecho el «+N más» y las propuestas de la semana en curso (técnica, 1 dic; el punto marcado sigue pendiente de confirmar por Raúl)**: (nº 11) con más de 6 promociones se ven seis tarjetas y un botón nativo «+N más» (`aria-expanded`, Intro o Espacio) que despliega todas con barra de desplazamiento y pasa a «Ver menos»; el botón va arriba de la tercera columna, sobre «Necesita atención», no en una fila nueva, porque con una fila más se recortaba el nombre de la promoción a zoom lejano; con 6 o menos el mapa queda igual que antes. (nº 15) `AiAutoOrders.requestCurrentWeek`: para una promoción vigente (PLANNED o ACTIVE, no terminada) con su semana de inicio ya pasada, se piden las propuestas de los días que quedan de la semana en curso, una sola vez, con el mismo registro y la misma clave que la ronda (`WEEKLY_PROPOSALS` con el lunes de la semana en curso); la ronda (`createFirstWeeks`) también la pide si la encuentra sin pedir; sin margen se comporta como con la primera semana. **Pendiente de confirmar por Raúl:** no se piden los días de la semana en curso que ya pasaron (se manda `from` = hoy y `WeeklyProposalsHandler` descarta lo anterior). Cambian dos pruebas con reloj fijo (`ModesAndRegistrationTest` espera ahora 2 tareas en modo real; `AiExchangeTest` crea «Poemario» en pausa para no gastar el límite diario de 2) y dos de `AiProposalsOnSaveTest` que describían la regla antigua. (nº 19) Metricool quitado de los dos prototipos: las métricas salen «por API oficial o tareas de Claude, o las que aporta Raúl». **Sin probar en local por falta de disco:** el resto de clases que dan de alta promociones por API con reloj fijo y los e2e (en especial `e2e/support/fixtures.ts`, promociones ACTIVE con inicio hace 3 días); la CI de GitHub lo dirá.
- **100 · Solo existe el último instalable (Raúl, 1 dic)**: Raúl pide que solo exista el último instalable creado. Hecho el 1 dic: borrados a mano los artefactos antiguos de Actions (`instalador-windows` e `instalador-macos`, quedando el más reciente de cada uno). Las releases `v1.0.0` y `v0.9.0` no se pudieron borrar desde la sesión de Claude (sin permiso); las borra Raúl a mano. Para que sea automático, el workflow `instaladores.yml` tiene un job nuevo, `limpiar`, que tras un `.msi` bueno (con o sin `.dmg`) ejecuta `.github/scripts/limpiar-instaladores.sh`: borra los artefactos anteriores de cada tipo y, solo al publicar, las releases anteriores con sus `.msi` y `.dmg`; los tags no se tocan. Se queda siempre el último, que es el que usa la prueba de actualizar encima de la versión anterior y el que lee el aviso de versión. Los registros de la instalación y los informes de pruebas no se tocan. Técnica: el script se probó en seco contra GitHub (`DRY_RUN=1`); el borrado real lo prueba la ejecución del workflow en la PR.
