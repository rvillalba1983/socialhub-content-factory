# SocialHub · estado actual (para retomar)

Última actualización: 4 dic 2026, noche (fase 16, bloque 1 hecho: gateways HTTP unificados, PR #120; decisiones 129 y 130). Antes, 4 dic 2026, tarde (plan de la fase 16 escrito; decisiones 126 a 128). Antes, 4 dic 2026 (fase 15 cerrada: PR #103 a #114 en `main`; el cierre es la PR de la documentación). Antes, 2 dic 2026, tarde (fase 13: todos los bloques en `main`, tareas programadas actualizadas y reactivadas, falta la «prueba de cero»; bloque 8 cerrado con las decisiones 82 a 101; antes: 25 nov, mediodía, bloque 4 y decisiones 56 a 60). Cómo se trabaja: `docs/como-trabajar.md` (una fase por conversación).

**Orden de trabajo (Raúl, 22 nov):** pruebas de la fase 12 (en curso) → fase 13 entera, con la lista de pendientes como bloque 8 → prueba de cero. **No hay fase 14** (se fusionó en la 13 el 22 nov, ~23:00).

## Dónde estamos

Las fases 0 a 12 están hechas y en `main`:

| Fase | Documento | Estado |
|---|---|---|
| 0 · Análisis y decisiones | `fase-0.md` | ✅ |
| 1 · Prototipo visual | `prototipos/` | ✅ Propuesta «Moderna» |
| 2 · Backend, persistencia y frontal | `fase-2.md` | ✅ |
| 3 · Motor de tareas y herramientas locales | `fase-3.md` | ✅ |
| 4 y 5 · Drive y encargos a Claude | `fase-4-5.md` | ✅ |
| 6 · Producción editorial | `fase-6.md` | ✅ |
| 7 · Publicación | `fase-7.md` | ✅ Publer, Publora y calendario |
| 8 · Métricas y autonomía | `fase-8.md` | ✅ |
| 9 · Copias e instaladores | `fase-9.md` | ✅ |
| 10 · Primera semana real | `fase-10.md` | ✅ |
| 11 · Arreglos de la primera semana | `fase-11.md` | ✅ |
| 12 · Todo lo pendiente | `fase-12.md` | ✅ Código hecho y en `main` (PR #36 a #78). Pruebas de uso en curso; falta la «prueba de cero» con Raúl |
| 13 · Skills de diseño y contenido en el flujo de Claude, más pendientes | `fase-13.md` | **Código hecho y en `main`** (bloque 1: PR #81; 2: #83; 3: #84; 4: #85; 5: #86; 7: #87; 8: #88 a #95, 1 dic). Falta el cierre (bloque 6): reactivar «Publicar con Chrome» con tu OK y la «prueba de cero» con Raúl |
| 14 | `fase-14.md` | Fusionada en la 13 (solo queda un aviso) |
| 15 · Calidad: arquitectura, pruebas y código | `fase-15.md` | **Cerrada en código y en `main`** (PR #103 a #114, 2 a 4 dic). Medición fiable de PIT, arquitectura (28 reglas de ArchUnit con 24 sondas, fugas de tipos anidados cerradas), pruebas puras de la lógica de negocio, limpieza de código sin usar y actualización de la CI. **PIT global del backend: del 31 % al 51 %** (3595 de 7055 mutantes matados); producción 90 %, publicación 59 % |
| 16 · Calidad II: gateways unificados y PIT hacia el 100 % | `fase-16.md` | **En curso: bloque 1 hecho (4 dic, PR #120).** Quedan `publishing`, `pieces` y `ai`, módulos bajos, módulos altos y cierre. Sin umbral de PIT, pero cada PR sube el porcentaje de las clases que toca (decisión 126) |

## Fase 16 · Calidad II

**Dónde estamos:** bloques 1 y 2 hechos y bloque 3 hecho (PR #161, en `main`); bloque 4 hecho (PR #166 y #167, en `main`); bloque 5 en curso (rama `fase-16-bloque-5`: `promotion`, `brandkit`, `factory` y `production`, 11 clases cerradas; ver `fase-16.md`). Bloque 1 (rama `fase-16-gateways`, PR #120): lo que compartían `HttpInstagramGateway`, `HttpMetaOAuthGateway` y `HttpPubloraGateway` está en `publishing.adapter.out.http.ApiHttp`, con 162 pruebas unitarias nuevas (las que fijan el comportamiento, escritas antes de tocar el código). PIT de los tres: de 58 %, 0 % y 0 % a 100 % los tres; `publishing`, del 59 % al 63 %. Sin cambios de comportamiento ni de contrato.

**Cómo retomar:** conversación nueva; los bloques 3b y 3c (PR #163 y #164) están en `main` y el 3d (PR #165) también; los bloques 4 y 4b (módulos pequeños, PR #166 y #167) están en `main`; el bloque 5 está en curso en `fase-16-bloque-5` (ver `fase-16.md`); después queda el bloque 6 (cierre y PIT completo, y decidir qué clases ligadas al entorno se excluyen); queda en `pieces` `PieceGenerator` (168 sin matar: `reel` 50, `carousel` 25, `clip` 13, `generate` 8, `validate` 7, y las escenas con plantilla sin cobertura), y los supervivientes de `ai`; el bloque 2 (`publishing`) está cerrado salvo lo anotado. Historia del bloque 2: Los dos arreglos de las decisiones 131 y 132 están en la PR #122, ya en `main`: no hay que repetirlos. Las PR E (`fase-16-publicacion-vivos`: Drive, Publer y motor; #123), F (`fase-16-publicacion-calidad`: `QualityChecker` y `FileDocumentReader`; #124) y G (`fase-16-publicacion-enlaces`: `HttpLinkProbe`) están en `main` y detalladas en `fase-16.md`. La PR H (#126, decisión 134) acota el bloqueo de `192.0.x.x` a `192.0.0.0/24` y ya está en `main`. Después, lo que queda por lista de mutantes vivos y sin cobertura por clase (los servicios de Instagram y los demás grupos; `FileSecretStore` queda cerrada en la PR J, #128, `PublicationCitations` en la PR K, #129, en `main`, `CitationService` en la PR L, #130, en `main`; `CitationChecks` en la PR M, #131, en `main`; y `CaptionsHandler` en la PR N, #132, en `main`; y `LinkChecks` en la PR O, #133, en `main`; y `PublishRoute` en la PR P, #134, en `main`; y `QualityIssue` en la PR Q, #135, en `main`; y `PublishingSchedules` en la PR R, #136, en `main`; y `MetaPageAccount` y `PubloraConnectionInfo` en la PR S, #137, en `main`; y `PublishingRoundsService` en la PR T, #138, en `main`; y `RejectionReason` en la PR U, #139, en `main`; y `WeeklyBalanceHandler` en la PR V, #140, en `main`; y `QualityReviewHandler` en la PR W, #141, en `main`; y `CalendarReadHandler` en la PR X, #142, en `main`; y `QualityService` en la PR Y, #143, en `main`; y `PublicLinkHandler` en la PR Z, #144, en `main`; y `PubloraService` en la PR AA, #145, en `main`; y `PublicationMetrics` en la PR AB, #146, en `main`; y `InstagramOAuthService` en la PR AC, #147, en `main`; y `InstagramService` en la PR AD, #148, en `main`; y `AutoRequests` en la PR AE, #149, en `main`; y `ExternalCalendarService` en la PR AF, #150, en `main`; y la PR AG, #151, saca de PIT los adaptadores web y de persistencia, decisión 136, en `main`; y `InstagramCredentials` en la PR AH, #152, en `main`; y `PublishCheckHandler` en la PR AI, #153, en `main`; y `PublerAccountService` en la PR AJ, #154, en `main`; y el primer grupo de clases pequeñas en la PR AK, #157, en `main`, con `publishing` medido en 2539 de 2599 matados, 97,7 %; la PR AL, de herramientas de CI y del script `scripts/entorno/pit-clase.sh`, decisión 140, en `main`; el PIT incremental, PR AM, #159, en `main`; y el segundo grupo de clases pequeñas con el arreglo de la mutación de varias clases, PR AN, #160, en `main`; con eso `publishing` queda cerrado salvo las 18 clases de `application` que implementan puertos raíz). **Bloque 3 (`pieces` y `ai`)** en la rama `fase-16-pieces-ai` (una PR para el bloque): `ai` medido en 588 de 606, 97,0 % (partía de 49,7 %) y `pieces` en 938 de 1401, 67,0 % (partía de 41,7 %). Quedan los 168 mutantes sin matar de `PieceGenerator` (ver `fase-16.md`). Las cifras de partida están en `docs/fase-16.md`. Los hallazgos de `HttpLinkProbe` están cerrados: `192.0.x.x` en la PR H (#126, en `main`) y NAT64 e IPv6 `::/8` en la PR I (#127, decisión 135, en `main`). Leer `docs/fase-16.md` y las decisiones 122 y 126 a 140. Para medir un módulo: `-Dpit.targetClasses='com.socialhub.publishing.*'` (unos 8 minutos en la nube).

**Pendiente de Raúl:** nada bloquea. Decidido el 21 dic (decisiones 137 a 141): las PR van por grupos en `publishing` y por bloque en los bloques 3 a 5, «Calidad II» se queda, el arranque y la demostración se prueban en lo posible, los `id` repetidos en un encargo de textos se rechazan (por hacer, PR aparte) y dependabot se pausa con el filtro del workflow de mutación (por hacer, PR aparte). Sin decidir: las 18 clases de `application` que implementan puertos raíz.

## Fase 15 · Calidad

**Dónde estamos:** fase 15 cerrada. Bloques 1 (medición, PR #104), 2 (arquitectura, #105 y #106), 3 (pruebas, #107 a #112), 4 (código, #113, `0bc0a62`) y 5 (actualizaciones, #114, `36483fc`) en `main`; el 6 (cierre) es la PR de esta documentación. Base de PIT el 3 dic (con 4 pruebas de `pieces` excluidas): 7057 mutantes, 2183 matados (31 %); pasada completa del 4 dic con `main` a punto de cerrar: 7055 mutantes, 3595 matados, 714 sobreviven y 2745 sin cobertura (**51 %**). Por módulo: `production` 90 %, `updates` 72 %, `factory` 69 %, `brandkit` 64 %, `publishing` 59 %, `settings` 49 %, `ai` 47 %, `pieces` 42 %; los que quedan en 0 a 36 % (`armory`, `demo`, `operations`, `backup`, `platform`, `drive`, `launcher`, `promotion`, `tools`) son adaptadores, arranque y demostración.

**Cómo retomar:** la fase 15 está cerrada; el trabajo de calidad sigue en la **fase 16** (arriba). Si se quiere seguir subiendo PIT, el sitio con más mutantes sin cobertura es `publishing` (1025; sobre todo adaptadores) y `ai` (`AiResultReader`, 103); cada PR mide antes y después por clase (decisión 122). Leer `docs/fase-15.md` («Cierre») y las decisiones 106 a 125.

**Reglas nuevas:**
- PIT solo mide pruebas unitarias sin Spring (decisión 111); una prueba pesada nueva va en `excludedTestClasses` y `PitUnitProfileGuardTest` lo vigila.
- Pirámide de pruebas (decisión 112, en `CLAUDE.md`): la lógica nueva lleva primero prueba unitaria sin Spring.
- JaCoCo es solo informativo, sin umbral.
- No se impone el umbral del 75 % de PIT sin el OK de Raúl.
- La CI de las PR sí se lanza sola (decisión 118).
- Un puerto secundario no declara tipos anidados (decisión 120): sus tipos son del dominio, con nombre propio.
- Una interfaz del dominio que implementa código de fuera es puerto de salida y lleva `@SecondaryPort`; los puertos de salida del dominio los implementa `adapter.out` (decisión 121).

**Pendiente de Raúl:** nada bloquea. Decidido el 4 dic: sin umbral de PIT pero con mejora en cada tarea hasta cerca del 100 % (126) y gateways HTTP unificados (127); el plan está en `docs/fase-16.md` (se trabaja en una conversación nueva, una fase por conversación). Sigue sin decidir: las 18 clases de `application` que implementan puertos raíz (nota del bloque 2 de la fase 15). Dependabot empezará a abrir PR semanales de versiones: cada una pasa por la CI y el mismo proceso.

## Fase 12: cerrada en código

Todo el código está en `main`. Últimas PR: #69 (arranque con Windows, bandeja, métricas de Instagram, «Renovar conexión», aviso de versión, textos a mano), #73 (pantalla final del instalador y lanzadores con aviso), #74 (módulo de ajustes, margen mínimo ajustable de 5 min a 24 h, fondos SVG, fondo propio de SocialHub), #75 (margen de TikTok aparte, 8 h), #76 (estado de publicaciones, duplicados, «Mover»), #77 (respuestas de Claude, citas verificadas, enlaces, «este texto ya se usó»; migraciones V31 y V32) y #78 (aviso del margen de TikTok, color de marca obligatorio, duplicados más estrictos). Después, en la fase 13: #81 (bloque 1). Detalle en `fase-12.md` y `decisiones.md`.

Ojo: lo que no se ha probado en real (publicaciones reales, tareas de Claude con las reglas nuevas) no está dado por hecho.

## Pruebas de uso en Chrome (22-24 nov)

El 22 nov se probó SocialHub 1.2.61 con El DeLito y «Primera»: «Prueba 1» (Instagram, API oficial, lun 23 nov 15:00) y «Prueba 2» (TikTok, Publer, lun 23 nov 19:00), ambas programadas. Hallazgos en `traspaso-pruebas.md`; los que hay que arreglar están ya en la fase 13 (bloques 3, 4 y 7). Lo que salga de la prueba real del lunes se suma después.

**Resultado del lunes 23 nov:** la Prueba 1 (Instagram, API oficial) se publicó a las 15:01, sin música; la Prueba 2 (TikTok, Publer) se publicó hacia las 19:00 y la tarea de Chrome la cerró como «Publicada» a las 20:57. Ambas bien y sin la palabra «prueba» en la red. **Tanda del martes 24 nov:** se prepararon 10 publicaciones de «Primera» (5 de Instagram por API oficial: 2 carruseles, 2 historias, 1 reel; 5 de TikTok por Publer: 3 carruseles, 2 reels), de 19:00 a 21:00 cada 30 minutos (ids `2026-11-24-instagram` a `-5` y `2026-11-24-tiktok` a `-5`), con piezas, spec y textos generados y todas en «En producción». **Aprobadas esa misma noche (23 nov, ~23:00):** Raúl pidió que Claude las revisara y aprobara con Chrome y eligió «aprobar y programar las 10». Comprobado por la API: las 10 están en «Programada» (19:00, 19:30, 20:00, 20:30 y 21:00, una de Instagram y una de TikTok en cada hora), sin avisos de calidad abiertos ni alertas y sin música de Litoques (decisión 23). Defecto aceptado: en la historia instagram-4 la llamada a la acción en rojo se lee mal sobre la letra manuscrita. **Perfiles:** Raúl dio permiso a Claude para mejorar los de Instagram (@elde_lito, @litoques) y TikTok (@litoques.eldelito); Claude cambió la foto y la descripción de TikTok y la descripción de @litoques y de @elde_lito (esta última con el permiso expreso de Raúl para cambiar de cuenta en Chrome, 22:34). Con el permiso de Raúl (22:43) Claude creó destacados en Instagram (4 en @elde_lito y 3 en @litoques). TikTok se queda como cuenta personal: la de empresa exige ser empresa real (decisión 32, Raúl). Detalle en las decisiones 30 a 32. Hallazgos nuevos (numerados del 1 al 23) en `claude/hallazgos-23-nov.md` del proyecto de Claude; se pasan a la fase 13 (bloques 3, 4, 5 y 7) al empezar a programar.

**Resultado de la tanda del martes 24 nov (revisión de la noche):** de las 10 publicaciones programadas, **ninguna de las 5 de Instagram (API oficial) se publicó** (a las 21:08 seguían en «Aprobada»; causa por determinar) y **las 5 de TikTok (Publer) sí salieron**, con 6 a 8 minutos de retraso. Cuatro de ellas figuran como «Cancelada» en SocialHub (de las de 20:00 y 21:00, Raúl decidió dejarlas salir: decisión 34). Un reel salió por error a media mañana (09:37; debía ir a las 20:30). Causa de los fallos de TikTok: las dos tareas programadas no tienen permiso sobre la unidad G: (`generados`) y SocialHub no lo avisó. Queda **otra copia del carrusel «un poema corto» programada en Publer para el 25 nov a las 19:00**, que Raúl decide dejar salir (decisión 44). Detalle en `claude/hallazgos-24-nov.md` y `claude/pendientes-24-nov.md` del proyecto de Claude y, resumido, en `fase-13.md` (decisiones 33 a 42 y «Hallazgos de las pruebas del 23 y 24 nov»).

## Situación de las cuentas y tareas (decisiones de Raúl; comprobado el 1 dic)

- Las cuentas de Instagram (@litoques, @elde_lito) y el TikTok compartido son **de prueba**. Nunca se publica al instante.
- **«Encargos de SocialHub»** (la de la nube): **activa** desde el 25 nov (~10:59, con `socialhub.brand-kit` en su texto); última ejecución correcta el 1 dic a las 19:45 UTC.
- **«Publicar con Chrome»** (la del PC): estuvo desactivada desde el 24 nov (decisión 45). **Actualizada y reactivada el 2 dic**, con el OK de Raúl, con el texto de la fase 13 (incluido `socialhub.publer-cancel`) y permiso sobre la carpeta `G:\Mi unidad\socialhub` (decisión 42). Su próxima pasada es la de las 20:50. Sin probar aún con una publicación real.
- **«Encargos de SocialHub»** (la de la nube): actualizada el 2 dic con el texto del bloque 4 (skills, reglas fijas, citas, textos); sigue activa.
- Se cancelaron las 27 publicaciones de prueba y las tareas de espera de la app.

## Siguiente

1. **Raúl (no es código):** ver el globo de Windows con el `.msi` nuevo (bloque 8b, nº 9); mirar en Instagram si sus cuentas tienen programar desde la web (nº 10); programar la historia de imagen de prueba en Publora, con el margen mínimo (nº 14); borrar a mano en GitHub las releases `v1.0.0` y `v0.9.0`; confirmar que están hechos los nº 4 a 7 del 8.2 (el nº 8, la torre HP, se descartó); y confirmar el punto pendiente de la decisión 99 (el nº 15 no pide los días ya pasados de la semana en curso) y de la 92.
2. **Cerrar la fase 13** (bloque 6, esta PR): estado, manual y copias al proyecto de Claude.
3. ~~Actualizar y reactivar las tareas programadas~~ **Hecho el 2 dic** (ver arriba). Queda vigilar la primera pasada de cada una (20:30 la nube, 20:50 el PC).
4. **Prueba de cero, con Raúl** (una sola, con todo): desinstalar; carpetas de Drive nuevas; configurar con Chrome; comprobar si las skills están disponibles en las tareas programadas y medir los tokens de un kit y de un spec; publicaciones reales de prueba en Instagram y TikTok respetando el margen.
5. ~~**Después de cerrar la 13 (decisión 77):** revisión de arquitectura, PIT y actualización de dependencias~~ **Hecho en la fase 15** (3 y 4 dic). Queda a decidir por Raúl el umbral del 75 % de PIT.
6. **Aparcado:** el `.dmg` de macOS falla en la prueba de arranque (la app arranca pero no responde; pasó por última vez el 22 nov) y no se ha probado en un Mac real (nº 20). Registros del 1 dic (2 dic): la app llega a «Tomcat started» en 18,6 s, igual que el 22 nov (18,2 s), y atiende una sola petición a los 7 s; después no registra nada en 7 min, ni siquiera las tareas que el 22 nov salieron a los 16 s (Drive, FFmpeg, copia). La prueba esconde el error de `curl` (`2>/dev/null`), así que no se sabe si la petición se colgó, falló o se agotó el tiempo. Para saberlo hace falta una ejecución en macOS (cuesta ×10 minutos) que muestre el código HTTP de `curl` y un volcado de hilos al fallar; se pide permiso a Raúl antes de lanzarla; «Publicar con Chrome»; TikTok por API oficial, OpenCode, Whisper, presupuestos y varias instalaciones, descartados (decisiones 94 a 96, 98).

## Pendientes anotados el 2 dic 2026 (a petición de Raúl, tras el recorrido de pruebas de la versión 1.2.66)

Recorrido de solo lectura por la SocialHub instalada (1.2.66, commit `28f5e0b`): todas las pantallas cargan, sin errores de consola ni llamadas fallidas. De ahí y de la conversación salen:

1. **Posible fallo real, sin confirmar:** el 24 nov ninguna de las 5 publicaciones de Instagram por la API oficial salió. Hay que repetir una prueba real, con margen, en la «prueba de cero».
2. **Mirar tras la pasada de las 20:30 del 2 dic:** el «Balance semanal» de El DeLito (encargo de la nube, enviado el 30 nov) sigue «Esperando a Claude» mientras el de Litoques se completó. Si sigue así, investigar por qué la tarea de la nube no lo recoge. Los encargos del PC que esperan (calendario, métricas, comprobaciones) se explican porque «Publicar con Chrome» estuvo parada hasta el 2 dic; los cerrará la pasada de las 20:50.
3. **Arreglos pequeños (una sola PR):**
   - Pestaña «Configuración» de la promoción: tabla vacía sin mensaje.
   - «Qué hacer ahora»: tarjetas muy apretadas con la ventana estrecha (800×600); a 1366×768 se ven bien.
   - Este `estado.md`: la fila de la fase 13 todavía dice que falta reactivar «Publicar con Chrome», y las dos viñetas de «Situación de las cuentas y tareas» sobre las tareas están repetidas.
   - Proyecto de Claude: `claude/decisiones.md` está desactualizado (faltan las decisiones 102 a 105); copiarlo entero.
4. ~~**Después de cerrar la fase 13 (decisión 77):** revisión de arquitectura, versiones de las acciones de GitHub~~ **Hecho en la fase 15** (arquitectura, PIT por clase y versiones de las acciones). Siguen abiertos: el umbral del 75 % de PIT (nº 12, decisión de Raúl) y PostgreSQL 19 (necesita `pg_upgrade` y decisión de Raúl).
5. **Aparcado, con el OK de Raúl antes de empezar:** ejecución en macOS para diagnosticar el `.dmg` (cuesta ×10 minutos) y borrado automático de los artefactos antiguos del mapa en `mapa-codigo.yml`.
6. **Hecho el 2 dic:** tema oscuro siempre (decisión 105, PR #101); llegará a Chrome con el siguiente instalador (no se ha generado: Raúl dijo «da igual»).

**Revisión de pendientes (23 nov, ~10:45):** se leyeron todos los documentos del proyecto (salvo los prototipos HTML) y se contrastó el borrador original `socialhub.txt` con lo construido. Salieron tres ideas del borrador sin decisión (Whisper.cpp, presupuestos y paradas de seguridad, varias instalaciones con exclusión), ahora en `fase-13.md`, bloque 8.3, números 25 a 27, y varias copias desfasadas (se corrigen en el cierre). La contradicción de las fuentes (plan «solo Lora» frente a las tres de `main`) quedó resuelta con Raúl. Del repositorio se leyeron solo los documentos principales; lo demás, con búsquedas de texto. **No se puede asegurar que no haya más pendientes en el código.** Detalle en `fase-13.md`, «Revisión de pendientes».
