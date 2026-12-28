# SocialHub · Manual funcional

Cómo funciona SocialHub hoy (2 dic 2026, hasta la fase 13; el instalador de macOS aún no funciona), sin detalles técnicos. ¿Empiezas de cero? Mira el [tutorial](docs/TUTORIAL.md). Las capturas salen del vídeo demo del 3 nov 2026 y usan los datos de ejemplo del modo Demo.

**Índice**

1. [Qué es SocialHub](#1-qué-es-socialhub)
2. [Ideas básicas](#2-ideas-básicas)
3. [El mapa de la fábrica](#3-el-mapa-de-la-fábrica)
4. [Centro de control de una promoción](#4-centro-de-control-de-una-promoción)
5. [Ciclo de vida de una publicación](#5-ciclo-de-vida-de-una-publicación)
6. [Cómo se publica](#6-cómo-se-publica)
7. [Encargos a Claude y tareas programadas](#7-encargos-a-claude-y-tareas-programadas)
8. [Marcas](#8-marcas)
9. [Operaciones externas](#9-operaciones-externas)
10. [Copias de seguridad](#10-copias-de-seguridad)
11. [Qué hace SocialHub solo y qué te toca a ti](#11-qué-hace-socialhub-solo-y-qué-te-toca-a-ti)
12. [Reglas que siempre se cumplen](#12-reglas-que-siempre-se-cumplen)
13. [Lo que aún no está](#13-lo-que-aún-no-está)

---

## 1. Qué es SocialHub

SocialHub es la fábrica de contenido de **El DeLito** (el poemario) y **Litoques** (el disco). Se instala en tu ordenador y se abre en el navegador, en `localhost:8686`. Desde ahí:

- **Planifica** la semana con propuestas de Claude que tú apruebas o rechazas.
- **Produce** las piezas (carruseles, historias, reels) con herramientas locales y los textos con Claude.
- **Revisa** cada publicación con un control de calidad antes de que la apruebes.
- **Programa** por la API oficial, Publer o Publora, respetando el margen mínimo de publicación (30 minutos por defecto, y 8 horas en TikTok; los dos ajustables).
- **Comprueba** lo publicado y lee sus métricas a los 7 días.
- **Aprende**: los rechazos, tus correcciones y los balances vuelven a Claude en cada encargo.

SocialHub **no llama a la API de Claude**. Deja los encargos en una carpeta de Google Drive y los recogen tus tareas programadas de Claude ([sección 7](#7-encargos-a-claude-y-tareas-programadas)).

### Instalar y cerrar

- **Instalar:** lo más seguro es abrir **«Instalar SocialHub (con registro).cmd»**, que va junto al `.msi` (misma descarga), con doble clic. Instala el `.msi` y deja un registro detallado de la instalación, ver [Registros y qué mirar si algo falla](#registros-y-qué-mirar-si-algo-falla). También sirve abrir `SocialHub-<versión>.msi` directamente, pero entonces Windows no deja ningún registro.
  - **Al terminar** (con doble clic en el `.msi` o con el lanzador) sale una pantalla: «SocialHub se ha instalado correctamente», con la casilla **«Abrir SocialHub ahora»** (marcada) y el botón **Finalizar**. Si ya estaba esa versión instalada dice «SocialHub ya estaba instalado»; al actualizar, «se ha actualizado correctamente»; al desinstalar con interfaz completa, «Se ha desinstalado SocialHub. Tus datos siguen en `%LOCALAPPDATA%\SocialHub`». Ojo: si desinstalas desde «Aplicaciones» de Windows, Windows solo pregunta «¿Seguro?» y desinstala sin pantalla final (es cosa de Windows); para ver el resultado usa **«Desinstalar SocialHub (con registro).cmd»**. Si algo falla, Windows enseña su pantalla de error: guarda el registro y mándalo.
  - Los lanzadores **«Instalar/Desinstalar SocialHub (con registro).cmd»** acaban además con una ventana de aviso (resultado en español según el código de salida de Windows; con 3010 pide reiniciar).
  - Windows avisa con «Windows protegió tu PC» porque el instalador no está firmado: pulsa «Más información» y luego «Ejecutar de todas formas».
  - Pide permiso de administrador y crea un acceso directo en el escritorio y en el menú Inicio.
  - **Antes de instalar o actualizar, cierra SocialHub** (botón **Cerrar**) **y Chrome**. Si alguno está abierto, Windows puede dejar la instalación a medias y pedir reiniciar. Si Windows pide reiniciar, **primero cierra SocialHub y Chrome** y reinicia después; si al abrir SocialHub no arranca, repite la instalación con el lanzador con registro.
- **Abrir:** con el acceso directo. SocialHub arranca y se abre en el navegador (`http://localhost:8686`). Si ya estaba abierto, solo se abre el navegador.
- **Cerrar:** botón **Cerrar** en la barra de arriba, y confirma. Se paran el motor, la base de datos y el servidor. Lo que quedó a medias sigue al volver a abrirlo.
- **Abrirse solo al iniciar sesión en Windows (en segundo plano):** al instalar, SocialHub se abre solo cada vez que inicias sesión en Windows. Está **activado por defecto** y lo cambias cuando quieras desde el icono de la bandeja («Abrir al iniciar sesión») o en «Ajustes generales» (pantalla de Copias de seguridad) o pulsando el número de versión de la web (casilla «Abrir SocialHub al iniciar sesión en Windows»). «En segundo plano» significa: el servidor arranca y sigue en `http://localhost:8686`, **sin abrir el navegador** y sin ninguna ventana; solo aparece el icono junto al reloj, que es la señal de que está corriendo. Si lo abres tú a mano (acceso directo del menú Inicio o del escritorio), sí se abre el navegador. Se hace con una entrada **del usuario** en `HKCU\Software\Microsoft\Windows\CurrentVersion\Run` (valor `SocialHub`): no pide administrador ni toca el sistema. Al desinstalar con **«Desinstalar SocialHub (con registro)»** se borra esa entrada; si desinstalas desde «Aplicaciones» de Windows queda una entrada que apunta a un programa que ya no está (Windows la ignora sin avisar; para borrarla, vuelve a SocialHub, desactiva la casilla o ejecuta el lanzador de desinstalar).
- **Icono de la bandeja (junto al reloj):** al pasar el ratón dice «SocialHub». **Doble clic** (o «Abrir SocialHub») abre `http://localhost:8686` en el navegador. Con clic derecho: la versión (solo texto), «Abrir SocialHub», «Abrir carpeta de registros», «Abrir al iniciar sesión» (casilla) y **«Cerrar SocialHub»**, que lo cierra de forma ordenada (servidor y PostgreSQL), igual que el botón **Cerrar** de la web, sin dejar procesos. Si el sistema no tiene bandeja, SocialHub funciona igual, sin icono. El icono lo dibuja SocialHub (cuadrado oscuro con una «S»); aún no hay un archivo de icono propio para el instalador.
- **Ver qué versión tienes:** junto al nombre «SocialHub», arriba a la izquierda, sale en pequeño la versión y el commit (por ejemplo `1.2.57 · a1b2c3d`). Púlsala y verás el detalle: versión, commit, fecha y hora de compilación y el modo (Real o Demo). Si pasas el ratón por encima, sale la versión y la fecha en un recuadro.
- **Aviso de versión nueva:** al abrir la web, SocialHub mira (como mucho una vez al día, sin enviar ningún dato tuyo y sin fallar si no hay red) si hay una release más nueva en GitHub. Si la hay, junto a la versión sale «Nueva versión X»; púlsalo para ver el enlace de descarga del instalador. **No se instala solo**: lo instalas tú como se explica abajo.
- **Actualizar:**
  1. Cierra SocialHub con el botón **Cerrar**.
  2. Instala el `.msi` de la versión nueva encima, sin desinstalar nada.
  3. Ábrelo con su acceso directo y comprueba arriba que la versión es la nueva. Tus datos están en `%LOCALAPPDATA%\SocialHub` y no se tocan al instalar, actualizar ni desinstalar.
- **Cómo se numeran las versiones:**
  - Las versiones publicadas (releases) llevan el número de la release, por ejemplo `1.2.0`.
  - Los instaladores que genera GitHub (Actions › Instaladores) llevan `1.2.<número de ejecución>`, por ejemplo `1.2.57`: cada instalador nuevo tiene un número mayor que el anterior, y por eso Windows lo trata como actualización.
  - Si un instalador no cambia nada, mira la versión de arriba: si es la misma que ya tenías, Windows no habría actualizado.

### Registros y qué mirar si algo falla

Todo queda en la carpeta `%LOCALAPPDATA%\SocialHub\logs` (pégalo en la barra del Explorador). También la ves, con un botón **Abrir carpeta de registros**, en **Operaciones** (arriba) en la web.

| Archivo | Qué cuenta | Cuándo mirarlo |
|---|---|---|
| `instalacion-<fecha-hora>.log` | Lo que hizo Windows al instalar, paso a paso (lo crea el lanzador «Instalar SocialHub (con registro).cmd») | La instalación falla, pide reiniciar o SocialHub no aparece. Busca la palabra `Error` o `return value 3` |
| `desinstalacion-<fecha-hora>.log` | Lo mismo al desinstalar («Desinstalar SocialHub (con registro).cmd») | Algo no se ha borrado bien |
| `arranque.log` | Las fases del arranque (versión, carpeta de datos, PostgreSQL, Flyway, puerto, «SocialHub listo»), lo que escribe la JVM por consola y las excepciones que nadie captura | SocialHub no abre o se cierra solo. La última línea dice hasta dónde llegó o por qué falló |
| `socialhub.log` | Lo que hace SocialHub ya en marcha: errores, respuestas 5xx de la API (método y ruta, sin datos), fallos de tareas programadas | Algo falla mientras lo usas. Cada archivo llega a 10 MB; se guardan 30 días y 300 MB como máximo, los viejos comprimidos (`.gz`) |
| `hs_err_pid<número>.log` | Fallo fatal de Java (se cierra de golpe). Se guardan los 10 últimos y 60 días | SocialHub desaparece sin avisar |
| `pg_ctl.log`, `postgres.log` | La base de datos incluida | Error de base de datos o «puerto en uso» |

Los registros **no llevan claves, tokens ni contraseñas** (se tapan como `***`) ni el contenido de lo que envías o recibes de la API. Si pides ayuda, manda `arranque.log` y `socialhub.log`.

**Instalar o desinstalar con registro** (los dos `.cmd` van junto al `.msi`, en la misma descarga):

1. Cierra SocialHub y Chrome.
2. Doble clic en **«Instalar SocialHub (con registro).cmd»** (o **«Desinstalar SocialHub (con registro).cmd»**). Windows avisa porque no está firmado: **Más información** y **Ejecutar de todas formas**.
3. Acepta el permiso de administrador. Al terminar, la ventana dice **dónde está el registro** y el **código de salida**: `0` es correcto, `3010` es «instalado, hay que reiniciar» (cierra SocialHub y Chrome y reinicia), `1603` es error grave (mira el registro).
4. Los lanzadores no piden ni guardan contraseñas y solo escriben en la carpeta de registros. Desinstalar no borra tus datos.

Si no tienes los `.cmd`, desde una ventana de «Símbolo del sistema»: `msiexec /i "C:\ruta\SocialHub-1.2.57.msi" /l*v "%LOCALAPPDATA%\SocialHub\logs\instalacion.log"`. Windows también anota las instalaciones en el **Visor de eventos** (Registros de Windows › Aplicación, origen `MsiInstaller`).

La JVM de SocialHub **no guarda volcados de memoria** si se queda sin memoria: pesan gigas y contienen tus datos y claves. Solo queda el aviso en `arranque.log` con la memoria que había.

## 2. Ideas básicas

| Concepto | Qué es |
|---|---|
| **Marca** | El DeLito o Litoques: su identidad, su memoria editorial, sus carpetas de Drive y sus cuentas |
| **Promoción** | Una campaña de una marca con fechas, objetivos, hitos, cadencia y reglas (p. ej. «Lanzamiento del poemario») |
| **Publicación** | Una pieza para Instagram o TikTok en un día y hora, con su texto, hashtags y archivos |
| **Estación** | Cada una de las 8 etapas de la fábrica; tiene su cola de tareas |
| **Tarea** | Un trabajo concreto en una estación, con su historial, sus intentos y sus órdenes |
| **Encargo** | Una tarea que hace Claude. Va en un archivo a Drive y su resultado vuelve por el mismo camino |
| **Modo Real / Demo** | Dos bases de datos separadas: lo que pruebas en Demo nunca toca lo real |

![Las 8 estaciones del anillo](docs/diagramas/anillo.svg)

## 3. El mapa de la fábrica

![El mapa de la fábrica](docs/manual/img/01-mapa.jpg)

La pantalla principal es el **anillo de 8 estaciones**:

| # | Estación | Qué hace |
|---|---|---|
| 01 | Investigación | Perfiles, contactos y oportunidades |
| 02 | Selección y estrategia | Propuestas de la semana y el plan de piezas |
| 03 | Generación de contenido | Imágenes, vídeos, textos y hashtags; primero herramientas locales |
| 04 | Revisión y calidad | Comprobaciones automáticas, revisión de Claude y tu aprobación |
| 05 | Programación | Publer, Publora o, si no da tiempo, a mano con un LEEME |
| 06 | Publicación | Confirma lo publicado con su enlace |
| 07 | Análisis de resultados | Métricas a los 7 días, sin inventar cifras |
| 08 | Retroalimentación | Balances y propuestas que vuelven a la investigación |

Cada estación muestra su estado y sus contadores: en curso, en espera, bloqueadas y con error. Los puntos del anillo son tareas que pasan de una estación a la siguiente.

En el centro del anillo está la tarjeta de cada promoción. Se ven seis como máximo: con más, el botón **+N más** (arriba de la tercera columna, sobre «Necesita atención») despliega el resto, con una barra para desplazarse, y **Ver menos** lo vuelve a plegar.

En la barra de arriba están:
- El cambio entre **Real** y **Demo**.
- El buscador de estaciones y tareas.
- El zoom. Con la rueda del ratón te acercas a cualquier zona. El mapa no te deja arrastrarlo ni alejarlo hasta quedarte sin nada a la vista: el contenido siempre se ve (como mínimo, sus bordes llegan al centro de la pantalla) y no se aleja más de lo que se ve con **Encuadrar todo**.
- Los botones **Claude**, **Marcas** y **Operaciones**.

A la derecha, **Agentes y herramientas** lista lo que usa la fábrica (Claude, promo.py, FFmpeg, Drive, Publer…) y si está disponible.

### Qué hacer ahora

Encima del mapa hay una franja con lo siguiente que te toca hacer, por ejemplo crear las carpetas de una marca o revisar propuestas. Cada recomendación tiene un botón que te lleva a donde se resuelve. Se ven las 3 más importantes; si hay más, **Ver N más** las despliega. Cada una desaparece sola cuando la haces. Si no hay nada que hacer, la franja no se muestra.

- **No uso Publora:** si una marca no va a usar Publora, pulsa este botón en la recomendación y deja de salir. Para deshacerlo, ve a la tarjeta de Publora de la marca.
- **Propuestas iniciales:** se piden solas cuando una marca tiene una promoción activa y llegan en la siguiente pasada de la noche de la tarea de Claude (20:30, 0:30 o 5:30; ver el apartado 7).

- **Posible duplicado:** si hay dos o más publicaciones de la misma marca y red el mismo día con el mismo título **y el mismo tipo** (por ejemplo, dos reels), o a la misma hora con el mismo texto, sale una fila con un botón «Descartar esta» por publicación. Pide confirmación y la cancela con el motivo «Repetido». Solo cuentan las publicaciones desde «En producción» en adelante: las ideas, las propuestas y las canceladas no se comparan. Es solo un aviso: no bloquea nada.
- **Color de la marca:** el color es obligatorio al crear y al editar una marca. Si una marca anterior no lo tiene, sale «Elige el color de X» con un botón que abre su ficha; sin color, SocialHub no genera fondos para esa marca (ni los de SocialHub ni los SVG de Claude) y las piezas sin imagen ni portada no se generan. No hay un color por defecto.
- **Aprobada, pero no programada:** una publicación aprobada no sale sola. Desde 24 horas antes de que se acabe el plazo para programarla, una fila te avisa y te dice hasta cuándo puedes pasarla a «Programada». No lo apures: con poco tiempo, Publer o la API oficial pueden no llegar y te tocaría publicarla a mano.
- **Sin margen:** la fila de una publicación que ya no deja el margen mínimo tiene el botón «Mover a la siguiente hora libre» (ver el apartado 4).

### Necesita atención y resumen de hoy

![Necesita atención](docs/manual/img/02-atencion.jpg)

La tarjeta **Necesita atención** reúne lo que te toca mirar: errores, bloqueos, publicaciones para hacer a mano o con un posible duplicado, y encargos a Claude que no pueden salir hasta que arregles algo (por ejemplo, la marca sin carpeta de «Encargos»). Al pulsar un aviso vas directo a la tarea, la estación o la publicación.

Encima, el **resumen de hoy** dice cuántas publicaciones han salido hoy, cuántas faltan y cuántas hay programadas para mañana. El resumen solo está en la app; lo que necesita atención, además, puede avisarte con un globo de Windows (ver abajo).

#### Avisos de Windows (fuera de la app)

SocialHub avisa con un **globo de Windows** (junto al reloj, desde el icono de SocialHub en la bandeja) de **lo que sale en «Necesita atención»**: publicaciones fallidas o que hay que hacer a mano, choques de horario, borrados pendientes en Publer, encargos que no pueden salir, cuentas de Publer llenas, etc. Lo comprueba cada minuto.

- **Cada aviso sale una sola vez**, aunque siga pendiente y aunque reinicies SocialHub. Si el aviso desaparece de «Necesita atención» (lo resuelves) y vuelve a ocurrir, avisa otra vez. Si aparecen más de 3 avisos nuevos de golpe, sale un solo globo con el recuento.
- **No avisa** de publicaciones que salen bien ni hace resumen diario; no hay correo ni móvil.
- **Solo se ve con alguien delante del PC**, con SocialHub instalado y abierto y su icono en la bandeja. Si no hay bandeja (o SocialHub arrancó sin pantalla), no hace nada y no da error. Solo avisa en modo real, no en el demo.
- **Cómo se desactiva:** casilla «Avisar con un globo de Windows de lo que necesita atención» en la tarjeta «Avisos de Windows» de la pantalla de ajustes (Encargos a Claude, junto al margen de publicación y la carpeta de audio). Está **activada por defecto**. Al volver a activarla, avisa una vez de lo que siga pendiente.

### Una estación y una tarea

![Panel de una estación](docs/manual/img/03-estacion.jpg)

Al pulsar una estación se abre su panel con:
- Qué hace y qué herramientas usa.
- Sus contadores.
- La cola de trabajo y los errores recientes.

![Panel de una tarea](docs/manual/img/04-tarea.jpg)

Cada **tarea** tiene:
- Su objetivo y el plan de pasos.
- El agente o la herramienta que la hace, el coste y los intentos.
- Su historial.

Según su estado, las órdenes son: reintentar, pasar a manual con un LEEME, cancelar, aprobar como Raúl, ejecutar ahora…

## 4. Centro de control de una promoción

Cada promoción tiene su centro de control («Abrir centro de control →» en su tarjeta del mapa).

![Resumen de la promoción](docs/manual/img/05-centro-de-control.jpg)

- **Resumen:** objetivos, hitos, próximas publicaciones, incidencias, lo que espera por ti y las reglas de la promoción.
- **Calendario:** la semana día a día.

  ![Calendario](docs/manual/img/06-calendario.jpg)

  Además de las publicaciones de SocialHub, aparece **con borde discontinuo** lo programado o publicado fuera:
  - **Publora:** se lee por su API cada hora.
  - **Publer y lo publicado en la red:** los lee Claude con Chrome una vez al día.

  Arriba se indica cuándo se leyó cada fuente y si falló.

- **Publicaciones:** todas, con su estado, y filtros por propuestas, pendientes, en revisión, programadas, publicadas o con incidencia.

  ![Publicaciones](docs/manual/img/07-publicaciones.jpg)

- **Propuestas:** cada lunes desde las 18:00, Claude propone las publicaciones de la semana siguiente. Una promoción nueva pide además, en unos minutos, las de su primera semana (si empieza a mitad de semana, solo los días que quedan). Si la promoción empezó en una semana que ya pasó (la das de alta o la guardas tarde), pide también, una sola vez, las de los días que quedan de la semana en curso; el aviso al guardar lo dice.
  - Al aprobar una, pasa a «En producción».
  - Al rechazarla, se pide un motivo, y ese motivo va a la memoria editorial.

  ![Propuestas](docs/manual/img/08-propuestas.jpg)

- **Tareas:** las de la fábrica para esta promoción.

  ![Tareas de la promoción](docs/manual/img/12-tareas.jpg)

- **Recursos:** las carpetas de Drive de la promoción (las que cambian respecto a la marca) y sus documentos.
- **Automatización:** tareas programadas, vías de publicación y qué modelo de Claude se usa para cada trabajo.

  ![Automatización](docs/manual/img/13-automatizacion.jpg)

- **Estilo visual:** campo opcional de la promoción («Navidad: rojo, dorado, nieve y estrellas», máximo 300 caracteres) que se ve en su ficha. Claude lo usa para dibujar los fondos de las piezas sin material y respeta los colores de la marca salvo que el estilo los cambie.
- **Métricas** y **Configuración:** las métricas de la promoción y sus parámetros. Las métricas reales de cada publicación se ven en la propia publicación.

### Resultado de cada publicación, duplicados y mover de hora

En la pestaña «Publicaciones», la columna «Resultado» dice si ha salido: **Publicada ✓**, **Falló**, **Retrasada**, **Pendiente** o **Sin confirmar**, con la hora real, la vía usada (API oficial, Publer, Publora o Manual) y el enlace «Ver post» cuando existe. Solo salen datos reales (el trabajo de publicación, el calendario que lee Claude y la API de Meta): si nadie ha confirmado que salió, pone «Sin confirmar». Cuando falla o se retrasa, el motivo y qué hacer salen en la misma fila y en «Necesita atención» (solo dentro de la app). La pestaña «Resumen» cuenta cuántas hay de cada.

Si dos publicaciones se parecen, la fila dice «Posible duplicado» y tiene «Descartar esta». Si una publicación ha perdido el margen o choca con otra (menos de 30 minutos con otra de la misma marca y red), tiene «Mover a la siguiente hora libre»: un diálogo enseña la hora actual y la nueva (la primera libre, en cuartos de hora, con el margen de publicación de ese ajuste) y **no mueve nada hasta que confirmes**. Si la hora nueva cae en otro día se avisa, y si pasa del fin de la promoción tienes que aceptarlo expresamente. Las programadas no se mueven así: abre su ficha y usa «Cambiar fecha», que la deja programada. Si ya está en Publer, pásala antes a «Aprobada», espera a que Claude la borre allí, cambia la fecha y vuelve a programarla. **«Mover» solo retrasa, nunca adelanta:** la hora nueva es siempre igual o posterior a la actual (o a «ahora» más el margen, si la hora actual ya no lo respeta); nunca se coloca antes de la hora que tenía.

### Editar una publicación

![Editor de una publicación](docs/manual/img/09-editor.jpg)

El editor tiene la red, el tipo, el título, la fecha y hora, la vía, el texto, los hashtags y las observaciones.
- **Tipo:** se elige de una lista (Carrusel, Historia, Reel, Clip). Con **Otro…** escribes el tuyo; si Claude propone un tipo que no está en la lista, sale ahí y no se pierde.
- **Vía:** solo salen las que valen para la red. En Instagram, API oficial, Publer y Publora; en TikTok, solo Publer.
- **Pedir textos a Claude:** pide a Claude el texto y los hashtags. Si lo pides tú a mano, el texto de Claude **sustituye el tuyo** (es una orden expresa); el tuyo se guarda y aparece **Recuperar mi texto anterior** para volver a él. Si el encargo sale solo (automático), nunca pisa un texto tuyo: el texto de Claude va a una incidencia.
- **Descartar texto:** borra el texto de Claude. Pide un motivo, que queda en la memoria editorial.
- Tus correcciones a los textos de Claude también quedan en la memoria, para que Claude imite tu estilo.

**Control de calidad**

![Control de calidad](docs/manual/img/10-control-de-calidad.jpg)

SocialHub comprueba solo:
- Que haya texto y que la longitud y el número de hashtags estén dentro de lo que admite cada red.
- La llamada a la acción y los hashtags fijos de la marca.
- Que no haya expresiones prohibidas ni textos duplicados.
- Que los archivos existan, con el formato, el peso y las proporciones de cada red.

- **Citas:** si Claude cita un verso o una letra, tiene que copiarlo literal de un documento de las carpetas de la promoción (por ejemplo, la carpeta «info»). SocialHub lo busca en el documento (txt, md, PDF con texto —indicando la página—, Word (.docx), OpenDocument (.odt) e imágenes (.png, .jpg) con OCR en español; sin diferencias de espacios, saltos, comillas ni tildes). Las imágenes necesitan **Tesseract** instalado en el PC; sin él, no se leen. Si no aparece, sale **«Cita no encontrada en el documento»** y la publicación queda bloqueada hasta que lo corrijas o pidas otro fragmento. Si el documento no se puede leer (PDF escaneado, otro formato, imagen sin Tesseract), sale **«Sin verificar: comprueba la cita en <archivo>, <ubicación>»**: SocialHub nunca la da por verificada; la miras tú y la aceptas con tu motivo.
- **Enlaces y texto repetido (solo informan, no bloquean):** cada enlace https del texto se prueba y sale **«Enlace OK»**, **«No responde»** o **«No comprobado»** (si no es https o apunta a una dirección local; solo se miran los 5 primeros). Si la marca ya usó exactamente ese texto en otra promoción, avisa **«Este texto ya se usó el <fecha>»**. El resultado de un enlace se recuerda un rato; pulsa «Comprobar de nuevo» para verlo actualizado.

Con **Revisar con Claude**, Claude revisa además el tono, la ortografía y las afirmaciones sin fuente.

Mientras quede un aviso abierto, la publicación **no pasa a «Aprobada» ni a «Programada»**. Cada aviso se corrige o se acepta con un motivo. **Aceptar solo vale mientras no cambie la publicación**: si cambias el texto, los hashtags o los archivos, las aceptaciones se anulan y los avisos se comprueban de nuevo (reaparecen si siguen fallando).

**Cuando Claude te pregunta algo**

Si Claude no puede seguir sin que decidas algo, la tarea queda en espera con «Claude pide a Raúl: …». Abre la tarjeta de la tarea: verás la pregunta, botones con las respuestas que propone Claude (si propuso alguna) y una caja para escribir la tuya. Al pulsar **Enviar respuesta a Claude**, SocialHub guarda la pregunta con tu respuesta y vuelve a enviar el encargo incluyéndola, así que Claude no repregunta. Una respuesta vacía no se envía y no cuenta como intento nuevo. «Marcar como hecho» y «Avisar a Raúl» siguen ahí.

**Vista previa**

En el editor de cada publicación, debajo del estado, está **Vista previa**:
- **Cómo queda:** el carrusel, la imagen o el vídeo con el texto y los hashtags, con la proporción y la estructura de Instagram o TikTok (es un esbozo, sin logos). Si hay varias piezas, las flechas pasan de una a otra.
- **Archivos:** cada uno tiene su botón **Ver imagen** o **Ver vídeo**; la imagen se ve grande y el vídeo con su reproductor (no se descarga hasta que le das al play).
- **Ver en Instagram / Ver en TikTok:** cuando está publicada, abre la publicación con el enlace que SocialHub guardó al confirmarla. Si no lo guardó, no hay botón y el editor lo dice.
- Si aún no hay archivos, sale «Aún no hay archivos» con el motivo (por ejemplo, que Claude todavía no ha generado las piezas).

**Archivos, publicación y métricas**

![Archivos](docs/manual/img/11-archivos.jpg)

- **Archivos:** salen de las carpetas de Drive de la promoción. Llegan solos con las piezas generadas o se añaden a mano.
- **Panel «Publicación»:** cuando está programada, muestra la vía, la ronda, el próximo intento, el enlace o el LEEME, y el historial.
- **Panel «Métricas»:** cuando está publicada, muestra reproducciones, alcance, me gusta, comentarios, guardados y compartidos, leídos a los 7 días. Lo que no se pudo ver sale como «Sin dato». En Instagram, si salió por la API oficial, SocialHub las lee directamente de Meta (sin pedírselas a Claude); si la API falla o la clave no tiene permiso de estadísticas, se piden a Claude con Chrome y el panel dice por qué. TikTok siempre por Chrome.
- **Incidencias:** si tiene una anotada, se da por resuelta con el botón **Resuelto**.

En una publicación **programada** solo se cambia la fecha, con «Cambiar fecha» (salvo si ya está en Publer: primero hay que pasarla a «Aprobada»). Para cambiar lo demás, vuelve a «Aprobada» y **acuérdate de programarla otra vez**: si no, no sale.

## 5. Ciclo de vida de una publicación

![Ciclo de vida de una publicación](docs/diagramas/ciclo-publicacion.svg)

- **Tuyos:** pasar de propuesta a producción, aprobar, programar, cancelar (con motivo) o devolver a un estado anterior.
- **De SocialHub:**
  - «Publicando», «Publicada» y «Error de publicación» solo los pone SocialHub.
  - «Publicada» solo llega con el enlace o el identificador de la red. Nunca se da por publicada sin comprobarlo.

## 6. Cómo se publica

![Vías de publicación](docs/diagramas/vias-publicacion.svg)

1. **API oficial de Instagram** es la vía principal de Instagram, cuando está configurada (clave de Meta en «Agentes y herramientas» y cuenta de Instagram en la ficha de la marca). Meta no programa: SocialHub la publica él mismo a su hora.
   - **Vídeos, reels y carruseles de vídeo:** los sube desde tu PC.
   - **Imágenes:** Meta las descarga de una URL pública. SocialHub deja una copia (JPEG) en la carpeta `publico` de Drive (la compartes tú a mano con «cualquier persona con el enlace») y Claude, en la nube, le da el id de Drive; SocialHub construye el enlace y comprueba que devuelve una imagen. Borra la copia al terminar.
   - **El corte previo** (entre 9 h y unas 13 h 40 min antes de la hora de publicación: 30 minutos antes de la última pasada de Claude con Chrome que cabe antes del límite de Publer, y nunca menos de 9 h): SocialHub comprueba todo (clave, cuenta, archivos y, en imágenes, los enlaces ya llegados). Si algo falla o el enlace no llega (o el encargo de enlaces va con retraso), la publicación pasa **a Publer** con el motivo a la vista en «Necesita atención».
   - **A la hora, si algo falla** (límite de 100 al día, contenedor con error, enlace que ya no es imagen, clave rechazada…): ya no hay otra vía que llegue. Sale en «Necesita atención» con el motivo y deja un LEEME: la hora ya pasó, publícala tú cuanto antes o cámbiale la fecha.
   - **Si SocialHub está cerrado a la hora,** la publica en cuanto se abre, aunque sea al día siguiente, y avisa en «Necesita atención» de cuánto retraso tuvo («Publicada con 3 h 20 min de retraso»).
   - **Si no se sabe** si Meta llegó a publicarla (corte, error al publicar, SocialHub cerrado a mitad), **no se reintenta**: queda en «Error de publicación» con «Revisar antes de reintentar… mira en Instagram». Lo mismo si Meta ya dio el identificador pero no llega el enlace en 24 h (se cuentan desde que se publicó de verdad).
   - **Antelación mínima con imágenes:** como los enlaces necesitan una pasada de Claude en la nube antes del corte, la programación de una imagen por la API oficial tiene que quedar con **entre 12,6 h y 18,5 h** de antelación según la hora de publicación; con menos, SocialHub ni lo pide y sigue por Publer.
   - **TikTok** no la usa.
2. **Publer** es la vía de respaldo de Instagram y la principal de TikTok. Su API es de pago, así que la programa Claude con Chrome en tu PC: la tarea «Publicar con Chrome» pasa cada 5 horas (00:50, 05:50, 10:50, 15:50 y 20:50).
   - Tiene que quedar programada **8 h antes**. SocialHub espera su resultado hasta 7 h antes.
   - Como la tarea pasa cada 5 horas, SocialHub solo pide el encargo si alguna pasada llega antes de ese límite; si no, sigue por otra vía o deja el LEEME. Por eso conviene programar con margen.
   - Si programas algo con menos de 8 h de margen, Publer se salta.
3. **Publora** es la siguiente vía, con su API y tu clave (plan gratuito: pocas publicaciones al mes).
   - SocialHub sube los archivos y la programa, hasta el margen mínimo de publicación antes de la hora.
   - Si la sacas de «Programada», SocialHub la borra él solo en Publora.
4. **Si fallan todas**, SocialHub reintenta cada hora mientras quede margen. Si no, deja un **LEEME** en la carpeta de aprobados para que la publiques tú, y te avisa.

**A la hora:**
- La publicación pasa a «Publicando».
- La comprobación empieza 15 minutos después (2 h si la publicas a mano):
  - En Publora, SocialHub la consulta por API cada 5 minutos.
  - Si va por Publer o a mano, la comprueba Claude con Chrome.
- Si no aparece, queda en «Error de publicación» con aviso.

**Posible duplicado:** si Publer la programa tarde, cuando SocialHub ya siguió por otra vía, la publicación queda marcada como «Posible duplicado» y avisa.

## 7. Encargos a Claude y tareas programadas

![Encargos a Claude](docs/diagramas/encargos-claude.svg)

Cada encargo es un archivo en la carpeta **Encargos** de la marca, en Drive.

**Carpeta `para-claude`.** La recoge la tarea programada **«Encargos de SocialHub»**, en la nube, cada 5 horas: 00:30, 05:30, 10:30, 15:30 y 20:30. Lleva estos encargos:
- Especificación de piezas por lotes (ya no es semanal).
- Textos y hashtags.
- Revisión de calidad.
- Balance semanal.
- Investigación.
- Propuestas de la semana.

**Carpeta `para-claude-pc`.** La recoge la tarea **«Publicar con Chrome (SocialHub)»** en tu PC, cada 5 horas, 20 minutos después de la de la nube: 00:50, 05:50, 10:50, 15:50 y 20:50. El PC no debe apagarse. Necesita el PC encendido, la app de Claude abierta y Chrome con tu sesión de Publer. Lleva estos encargos:
- Programar en Publer.
- Comprobar la publicación.
- Leer el calendario.
- Leer las métricas.

**Pasadas de día y de noche.** Para aprovechar las ventanas de uso de Claude, las pasadas de las 10:30 y las 15:30 (y las de las 10:50 y las 15:50 del PC) solo hacen los encargos **urgentes**; las de las 20:30, 00:30 y 05:30 (y las del PC 20:50, 00:50 y 05:50) lo hacen todo. Son urgentes: **lo que pides tú a mano** desde la interfaz (incluido «Volver a ejecutar» y los reintentos que pulsas), lo que vence antes de la pasada de la noche (programar en Publer, enlaces de imágenes) y el **spec, los textos y la revisión de calidad de publicaciones que salen en menos de 48 h**. Lo que pide SocialHub por su cuenta y no es urgente (propuestas semanales, balance, textos de publicaciones lejanas…) tarda hasta la pasada de la noche en llegar. SocialHub marca cada encargo (`urgent`) al escribirlo y lo recalcula mientras espera.

**Especificación de piezas por lotes.** SocialHub la pide por promoción, sin esperar al domingo, en cuanto hay **3 o más publicaciones pendientes de contenido** (en «En producción» y sin piezas) o la más próxima sale en **menos de 3 días** (aunque sean 1 o 2). El spec lleva solo esas publicaciones. Una publicación no entra en dos specs a la vez; si el spec falla del todo o lo cancelas, vuelve a contar como pendiente (ese mismo lote no se pide solo otra vez hasta pasadas 24 h; a mano sí). Si el spec se completa y, cuando terminan de generarse sus piezas, una publicación sigue sin ninguna, vuelve a contar como pendiente y entra sola en el siguiente spec, como mucho dos veces; después solo a mano. Las promociones **planificadas** también piden su spec, sin esperar a activarse. Si una publicación en producción sin piezas y fuera de cualquier spec abierto sale en menos de 3 días, en «Qué hacer ahora» aparece «{título} no tiene contenido» con el botón **«Pedir contenido ya»**, que pide un spec urgente de esa publicación (o de las de su promoción en la misma situación).

**Material que falta.** Ninguna pieza se queda sin fondo. Si una publicación no tiene imagen o vídeo en la carpeta Material, «Qué hacer ahora» lo avisa (solo informa, no bloquea) y SocialHub elige el fondo por este orden: tu imagen o vídeo > un fondo SVG que dibuja Claude (`fondo_svg`) > la portada de la marca > un fondo que genera SocialHub con el color de la marca y el título. **Sin color de marca no se generan fondos** (ni el SVG ni el de SocialHub): solo valen tu imagen o la portada de la marca. La **portada de la marca** es un archivo `portada.jpg`, `portada.jpeg` o `portada.png` (mayúsculas o minúsculas) en la raíz de la carpeta Material de la marca. Si la carpeta no está disponible en el ordenador, el aviso lo dice y no falla nada.

Los resultados vuelven a la carpeta `de-claude`. SocialHub los comprueba contra el contrato y los aplica; si un resultado no cumple el contrato, la tarea falla con el motivo.

![Encargos a Claude: ajustes](docs/manual/img/14-claude.jpg)

En la pantalla **Claude** se ajusta:
- El **margen mínimo de publicación** (minutos; por defecto 30; entre 5 y 1440). Nunca se publica al instante: una publicación solo se programa si su hora queda a este margen o más de ahora. Publer y Publora dependen de las pasadas de la tarea del PC (cada 5 h; de 08:00 a 18:00 solo las urgentes), así que con 30 minutos lo habitual es publicar por la API oficial con SocialHub abierto.
- El **margen mínimo de publicación en TikTok** (minutos; por defecto 480, es decir, 8 horas; entre 5 y 1440), justo debajo del general. TikTok solo se publica por Publer, que programa Claude con Chrome desde tu PC en sus pasadas; con menos de unas 8 horas puede no llegar y quedará para subirla a mano. Si pones menos de 480 minutos, la tarjeta avisa «Por debajo de 8 h, Publer no llega y quedará para subirla a mano», pero te deja guardar. Cada publicación usa el margen de su red: TikTok, el de TikTok; las demás, el general. Al elegir TikTok en el editor de una publicación se ve su margen, y Claude no propone TikTok a menos de ese margen.
- El **límite diario** de encargos. Los de publicación con Chrome no cuentan: tienen hora fija.
- El **modelo de cada tipo de encargo** (Haiku, Sonnet u Opus).
- Un **encargo a mano** a Claude.

![Registro de encargos](docs/manual/img/15-registro-de-encargos.jpg)

El **registro de envíos** dice cuándo salió cada encargo, con qué modelo, en qué intento, cómo acabó y cuánto tardó.

## 8. Marcas

![Marcas y promociones](docs/manual/img/16-marcas.jpg)

En **Marcas** se dan de alta las marcas y sus promociones. Dentro de cada marca hay cuatro partes.

**Avisos de la marca:** arriba de la ficha sale «Te falta por completar» con lo que aún no has hecho: la identidad (tono y público), las carpetas (sin configurar o no disponibles), la cuenta de Publer de Instagram y de TikTok, la cuenta de Instagram para la API oficial (solo si la clave de Meta está puesta) y compartir la carpeta «publico». Cada aviso tiene un botón que baja a su tarjeta. Si no falta nada, el bloque no sale. SocialHub no puede comprobar el permiso de «publico» en Drive: cuando ya la hayas compartido con «cualquier persona con el enlace», pulsa **Ya está compartida** y el aviso se oculta; vuelve si cambias la carpeta de Encargos de la marca.

**Identidad de la marca**

![Identidad de la marca](docs/manual/img/17-identidad.jpg)

Recoge:
- Tono, público, temas que no se tocan, expresiones preferidas y prohibidas.
- Colores, tipografía, logotipo, estilo visual y fotográfico.
- Llamada a la acción y hashtags fijos.

Va en cada encargo a Claude y la usa el control de calidad. «Temas que no se tocan» puede quedar vacío: significa que no hay temas vetados y no cuenta como identidad incompleta (el aviso «Falta rellenar la identidad» solo salta si faltan el tono o el público).

*Importar desde un .txt.* Con **Importar desde .txt** subes un archivo o pegas el texto. Antes de guardar, SocialHub enseña qué campos cambian (antes y después): los que vienen en el archivo sustituyen a los de la ficha y los que no vienen se quedan como estaban. Si algo está mal (campo desconocido, un límite superado), te lo dice y no guarda nada. **Copiar plantilla** copia al portapapeles una instrucción y la plantilla del formato (con los valores actuales si la marca ya tiene identidad) para pegarla en cualquier IA y pedirle que la rellene; lo que te devuelva lo importas aquí.

*Formato del .txt (versión 1).* Hay un ejemplo en `docs/ejemplos/identidad-marca.txt`.
- Cada campo empieza con una línea `## Nombre del campo`. Nombres (sin distinguir mayúsculas ni tildes): Tono, Público, Temas que no se tocan, Expresiones preferidas, Expresiones prohibidas, Colores, Tipografía, Logotipo, Estilo visual, Estilo fotográfico, Llamada a la acción, Hashtags fijos.
- Campos de texto (Tono, Público, Tipografía, Logotipo, Estilo visual, Estilo fotográfico, Llamada a la acción, Hashtags fijos): el texto que siga hasta el siguiente `##`.
- Campos de lista (Temas que no se tocan, Expresiones preferidas, Expresiones prohibidas, Colores): un elemento por línea, empezando por `- `.
- Las líneas que empiezan por `###` son comentarios y se ignoran. Un campo con `##` pero vacío se queda vacío; un campo que no aparece no se toca.
- Máximos: Tono, Público, Estilo visual y Estilo fotográfico 2000 caracteres; Tipografía 200; Logotipo 500; Llamada a la acción 500; Hashtags fijos 1000. Listas: Temas 50 elementos de 200 caracteres; Expresiones preferidas y prohibidas 100 de 200; Colores 20 de 40.

**Memoria editorial**

![Memoria editorial](docs/manual/img/18-memoria-editorial.jpg)

Tiene las decisiones editoriales de la marca, lo rechazado con su motivo y tus correcciones a los textos de Claude. A Claude le llegan las 8 últimas semanas de lo publicado, los 20 últimos rechazos y correcciones, y todas las decisiones.

**Carpetas de Drive y Publora**

![Carpetas de Drive y Publora](docs/manual/img/19-carpetas-y-publora.jpg)

- **Carpetas:** qué carpeta de Drive hace cada papel (material, borradores, generados, aprobados, publicados, informes y encargos). Las promociones las heredan y solo cambian las que necesiten.
  - Escribe la **carpeta raíz** de la marca (por ejemplo, `G:\Mi unidad\socialhub\eldelito`, en el disco sincronizado con Drive) y pulsa **Crear carpetas** (también puedes hacerlo al dar de alta la marca). SocialHub crea en ese disco la estructura y rellena los siete papeles: Material es la propia raíz; dentro van `borradores`, `generados`, `aprobados`, `publicados`, `informes` y `encargos`, y dentro de `encargos`: `para-claude`, `para-claude-pc`, `de-claude` y `publico`.
  - Las carpetas que ya existen se respetan: SocialHub nunca borra ni mueve nada. Repetir la acción no cambia nada. Si cambias la raíz, los siete papeles pasan a apuntar a la nueva (lo de la anterior se queda donde está).
  - Si la raíz no es accesible (por ejemplo, la unidad G: no está disponible o Google Drive para ordenador no está abierto), sale un error claro y no se crea nada.
  - Las rutas de cada papel siguen visibles y editables (avanzado) por si quieres una ruta distinta.
- **Instagram · API oficial:** en «Agentes y herramientas › Instagram · API oficial» pegas una sola vez el App ID y el App Secret de tu app de Meta, copias en ella la dirección de redireccionamiento que enseña la tarjeta y pulsas **«Conectar con Instagram»**: Meta te pide permiso, vuelves a SocialHub y este encuentra solo la cuenta de Instagram de cada marca (por su @usuario; si no coincide, se elige de una lista en la ficha, o se pega el identificador a mano). La conexión dura unos 60 días: cuando quedan 10 o menos, «Qué hacer ahora» avisa y **«Renovar conexión»** la renueva con un clic. La clave de «usuario del sistema» (no caduca) sigue valiendo como alternativa: la publicación usa la conexión mientras está vigente y, si no, esa clave. El App Secret y las claves se guardan solo en tu ordenador, como la de Publora.
- **Publora:** la clave de la API, que vale para todas las marcas, y la cuenta de Publora de la marca en cada red. La clave se comprueba antes de guardarla. Se guarda solo en tu ordenador, legible solo por tu usuario: nunca en la base de datos, en Drive ni en el repositorio.

### Dónde se saca cada dato externo

Junto a cada dato que SocialHub te pide y que se consigue fuera de él hay un desplegable **¿Dónde lo saco?** con los pasos y los enlaces directos (se abren en una pestaña nueva). Está en: la clave de Meta («Agentes y herramientas › Instagram · API oficial»), la ficha de la marca (cuenta, carpetas de Drive, cuentas de Publer, Instagram y Publora, y el aviso de «publico»), el alta de la marca, la pantalla de copias, el editor de la publicación, el encargo de piezas y la pantalla de Claude. Los pasos completos están en el [tutorial](docs/TUTORIAL.md#55-dónde-se-saca-cada-dato).

| Dato | Para qué | Dónde se saca | Enlace |
|---|---|---|---|
| App ID y App Secret de la app de Meta | Para «Conectar con Instagram»: SocialHub los usa para pedir permiso a Meta en tu nombre y detectar la cuenta de cada marca. Se pegan una sola vez. | Meta for Developers › tu app › Configuración de la app › Básica («Identificador de la app» y «Clave secreta de la app»). | [Tus apps de Meta para desarrolladores](https://developers.facebook.com/apps)<br>[Meta: API de Instagram con inicio de sesión de Facebook](https://developers.facebook.com/docs/instagram-platform/instagram-api-with-facebook-login) |
| Dirección de redireccionamiento OAuth (para Meta) | Meta solo devuelve a SocialHub a una dirección que tú hayas autorizado. Es la que sale en el campo de arriba: cópiala tal cual en tu app. | Meta for Developers › tu app › Inicio de sesión con Facebook › Configuración › «URI de redireccionamiento OAuth válidas». | [Meta: crear el inicio de sesión a mano (OAuth)](https://developers.facebook.com/docs/facebook-login/guides/advanced/manual-flow) |
| Clave de la API de Instagram (token de Meta) | Alternativa a «Conectar con Instagram»: la clave de un «usuario del sistema» no caduca y vale para todas las marcas. Se usa cuando no hay una conexión vigente. | Meta Business › Configuración › Usuarios › Usuarios del sistema › «Generar identificador» (caducidad «Nunca»; permisos instagram_basic e instagram_content_publish). | [Usuarios del sistema (Meta Business)](https://business.facebook.com/settings/system-users)<br>[Ayuda de Meta: añadir usuarios del sistema](https://www.facebook.com/business/help/503306463479099)<br>[Tus apps de Meta para desarrolladores](https://developers.facebook.com/apps)<br>[Meta: publicar contenido con la API de Instagram](https://developers.facebook.com/documentation/instagram-platform/content-publishing) |
| Identificador de la cuenta de Instagram (API oficial) | Decirle a Meta en qué cuenta publica esta marca. «Conectar con Instagram» lo rellena solo si el @usuario coincide; si no, elige la cuenta de la lista o pega aquí su número. | Meta Business › Configuración › Cuentas › Cuentas de Instagram › la cuenta de la marca › su ID (número largo). | [Configuración de Meta Business](https://business.facebook.com/settings)<br>[Ayuda de Publer: pasar Instagram a cuenta profesional](https://publer.com/help/en/article/how-to-switch-my-instagram-account-to-a-creatorbusiness-account-wc99en) |
| Cuenta de la marca | El nombre de usuario de la marca en la red. SocialHub lo muestra y lo usa para reconocer la marca. | Tu perfil de Instagram: el @usuario que sale arriba. | [Instagram en la web](https://www.instagram.com/) |
| Cuenta de Instagram en Publer | Claude programa en Publer con Chrome y busca la cuenta por este nombre. Sin ella, la publicación queda retenida. | Publer › lista de cuentas sociales: el nombre de la cuenta de Instagram, tal cual. | [Publer (iniciar sesión)](https://app.publer.com)<br>[Ayuda de Publer: pasar Instagram a cuenta profesional](https://publer.com/help/en/article/how-to-switch-my-instagram-account-to-a-creatorbusiness-account-wc99en) |
| Cuenta de TikTok en Publer | Claude programa los TikTok en Publer con Chrome y busca la cuenta por este nombre. Las dos marcas pueden usar la misma. | Publer › lista de cuentas sociales: el nombre de la cuenta de TikTok (@litoques.eldelito sale como «Lito · Litoques · El DeLito»). | [Ayuda de Publer: conectar TikTok](https://publer.com/help/en/article/how-to-connect-tiktok-accounts-4wlb4o/)<br>[Publer (iniciar sesión)](https://app.publer.com)<br>[Perfil de TikTok @litoques.eldelito](https://www.tiktok.com/@litoques.eldelito) |
| Clave de la API de Publora | Publicar por Publora cuando falla Publer. Vale para todas las marcas y se guarda solo en este ordenador. | Publora › «API» en la barra lateral › «Generate API Key» (se ve una sola vez). | [Publora (iniciar sesión)](https://publora.com)<br>[Documentación de Publora: autenticación](https://docs.publora.com/authentication) |
| Cuenta de Publora de la marca | Qué cuenta conectada en Publora usa esta marca en cada red. La lista sale de tu cuenta de Publora, una vez puesta la clave. | Publora › «Channels» › «Add Channel»; después se elige en SocialHub de la lista de cuentas conectadas. | [Publora (iniciar sesión)](https://publora.com)<br>[Documentación de Publora: autenticación](https://docs.publora.com/authentication) |
| Carpeta raíz de Drive de la marca | La carpeta donde SocialHub crea borradores, generados, aprobados, publicados, informes y encargos. Tiene que estar en el disco que sincroniza Google Drive. | Explorador de archivos › unidad G: (Google Drive para escritorio) › «Mi unidad» › la carpeta de la marca › copiar la ruta. | [Descargar Google Drive para escritorio](https://www.google.com/drive/download/)<br>[Google Drive en la web](https://drive.google.com) |
| Ruta de cada carpeta de Drive | Qué carpeta hace cada papel (material, borradores, encargos…). Con «Crear carpetas» se rellenan solas; cámbialas solo si quieres otra ruta. | Explorador de archivos › la carpeta de ese papel dentro de G: › copiar la ruta. | [Descargar Google Drive para escritorio](https://www.google.com/drive/download/) |
| Carpeta «publico» compartida | Meta descarga las imágenes de Instagram de un enlace público. SocialHub deja una copia en «publico» y la borra al terminar. SocialHub no puede comprobar este permiso. | drive.google.com › Mi unidad › la marca › encargos › publico › Compartir › «Cualquier persona con el enlace» (Lector). | [Google Drive en la web](https://drive.google.com)<br>[Ayuda de Google: compartir archivos y carpetas](https://support.google.com/drive/answer/7166529) |
| Carpeta de copias de seguridad | Dónde se guardan las copias de SocialHub. Si es una carpeta de Drive, la copia queda fuera de este ordenador. | Explorador de archivos › una carpeta de Drive en G: › copiar la ruta. | [Descargar Google Drive para escritorio](https://www.google.com/drive/download/) |
| Ruta de un archivo o carpeta del ordenador | SocialHub necesita la ruta completa de un archivo (un spec.json, una pieza, un documento) o de una carpeta de Drive. | Explorador de archivos › seleccionar el archivo o la carpeta › Ctrl + Mayús + C. | [Descargar Google Drive para escritorio](https://www.google.com/drive/download/) |
| Tareas programadas de Claude | Claude hace los encargos de SocialHub desde dos tareas programadas: «Encargos de SocialHub» (nube) y «Publicar con Chrome (SocialHub)» (tu PC). SocialHub no llama a Claude. | App de Claude › «Scheduled» en la barra izquierda. | [Descargar la app de Claude](https://claude.ai/download)<br>[Ayuda de Claude: tareas programadas](https://support.claude.com/en/articles/13854387-schedule-recurring-tasks-in-claude-cowork) |

Los enlaces son oficiales y se han abierto uno a uno. Los de **Meta Business** (`business.facebook.com`) piden iniciar sesión y por eso no se han podido abrir sin ella: la ruta de menús que acompaña a cada uno es la que vale si Meta cambia la dirección. Los valores reales (claves, identificadores) nunca se escriben en este documento ni se suben al repositorio.

## 9. Operaciones externas

![Operaciones externas](docs/manual/img/20-operaciones.jpg)

Cada llamada a algo de fuera queda registrada con su resultado y su duración, para saber qué falló y cuándo: PostgreSQL, Drive, Publora, herramientas locales…

Arriba, la pantalla enseña la **carpeta de registros** de SocialHub y un botón **Abrir carpeta de registros** (se abre en el Explorador de archivos). Qué hay en cada archivo: [Registros y qué mirar si algo falla](#registros-y-qué-mirar-si-algo-falla).

## 10. Copias de seguridad

![Copias de seguridad](docs/manual/img/21-copias.jpg)

Botón **Copias** en la barra de arriba.

- **Copia diaria:** al abrir SocialHub, si hoy no hay ninguna copia, hace una de la base de datos real. Si lo dejas abierto de un día para otro, la hace al cambiar de día. También puedes pulsar **Hacer copia ahora**.
- **Carpeta de copias:** es un ajuste general, no de una marca. Lo normal es una carpeta de Google Drive (G:). Mientras no elijas una, o si no está disponible, las copias se guardan solo en tu ordenador y sale un aviso en «Necesita atención».
- **Cuántas:** se guardan las 14 últimas de cada carpeta.
- **Restaurar:** pulsa **Restaurar…** en una copia y escribe su nombre para confirmar.
  1. Antes, SocialHub hace una copia de lo que hay («antes de restaurar»), por si hay que volver atrás.
  2. Cambia los datos de una vez: si algo falla, todo sigue como estaba.
  3. Al terminar, SocialHub se para (no guarda cambios ni trabaja) y te pide cerrarlo y volver a abrirlo.

El modo Demo no tiene copias: sus datos son de ejemplo.

## 11. Qué hace SocialHub solo y qué te toca a ti

| SocialHub, solo | Tú |
|---|---|
| Pide la especificación de piezas por lotes (3 pendientes, o la más próxima en menos de 3 días), cada lunes el balance y, el lunes a las 18:00, las propuestas | Apruebas o rechazas las propuestas, con motivo |
| Pide los textos de lo que está en producción sin texto | Corriges los textos si hace falta |
| Pide la revisión de calidad al pasar a «Pendiente de revisión» | Corriges o aceptas cada aviso de calidad |
| Reintenta los encargos fallidos a los 30 minutos, hasta el tercer intento (con un modelo más potente) | Pasas a «Aprobada» y a «Programada» |
| Programa en Publer o Publora, reintenta y, si no da tiempo, prepara el LEEME | Publicas a mano cuando hay LEEME |
| Comprueba lo publicado y lee las métricas a los 7 días | Das por resueltas las incidencias |
| Lee el calendario de fuera (Publora cada hora; Publer y la red una vez al día) | Mantienes abiertos el PC y Chrome para las tareas con Chrome |
| Hace la copia de seguridad diaria y guarda las 14 últimas | Eliges la carpeta de copias; restauras si hace falta |
| Te avisa con un globo de Windows (una vez por aviso) de lo que sale en «Necesita atención», si estás delante del PC | Lo resuelves; puedes desactivar los globos en ajustes |

## 12. Reglas que siempre se cumplen

- **Estado de las tareas de Claude (1 dic):** «Encargos de SocialHub» (la de la nube) está activa. «Publicar con Chrome» (la del PC) está desactivada desde el 24 nov y se reactiva al terminar la fase 13, con tu OK. Mientras tanto SocialHub no programa en Publer ni marca «Publicada». Las cuentas de Instagram y el TikTok actuales son de prueba.
- Nada se programa sin tu aprobación, sin pasar el control de calidad y sin el **margen mínimo de publicación** (30 minutos por defecto y 8 horas en TikTok, ajustables en «Encargos a Claude»). Nunca se publica al momento.
- Nunca se simula una publicación: «Publicada» exige el enlace o el identificador.
- Nunca se inventan cifras: lo que no se ve queda «Sin dato».
- Claude no envía correos ni mensajes, no inicia sesión por ti, no crea cuentas y no paga nada.
- Solo herramientas gratuitas. Las claves nunca se suben al repositorio.

## 13. Lo que aún no está

- **Fase 9:**
  - Instalador de macOS (`.dmg`): la prueba de arranque falla hoy (la app arranca pero no responde) y no se ha probado en un Mac real ([`docs/fase-9.md`](docs/fase-9.md)). Windows es la versión utilizable.
- **API oficial de TikTok:** aparcada ([`docs/fase-7.md`](docs/fase-7.md)). La de Instagram está comprobada en parte: la cuota (100 en 24 h), que Meta acepta los enlaces de Drive y una publicación real (23 nov, salió bien). Pero el 24 nov no salió ninguna de las cinco programadas por esa vía; la causa exacta no está confirmada y falta repetir la prueba real.
- **Sin probar con tus cuentas reales:** Publora, incluidas las historias de imagen. Publer sí está probado en TikTok (23 y 24 nov: las 6 publicaciones salieron, con 6 a 8 minutos de retraso).
