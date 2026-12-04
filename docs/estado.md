# SocialHub · estado actual (para retomar)

Última actualización: 3 dic 2026 (fase 15: bloque 1 hecho y en `main`, PR #104; bloque 2a hecho y en `main`, PR #105; bloque 2b hecho y en `main`, PR #106; bloque 2 cerrado, bloque 3 siguiente). Antes, 2 dic 2026, tarde (fase 13: todos los bloques en `main`, tareas programadas actualizadas y reactivadas, falta la «prueba de cero»; bloque 8 cerrado con las decisiones 82 a 101; antes: 25 nov, mediodía, bloque 4 y decisiones 56 a 60). Cómo se trabaja: `docs/como-trabajar.md` (una fase por conversación).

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
| 15 · Calidad: arquitectura, pruebas y código | `fase-15.md` | **En curso.** Bloque 1 (medición fiable) hecho y en `main` (PR #104, 3 dic). Bloque 2a (arquitectura, tipos anidados de puertos secundarios) hecho y en `main` (PR #105, 3 dic, `ce36260`). 2b (fugas) hecho y en `main` (PR #106, 3 dic, `4279978`). **Bloque 2 cerrado** |

## Fase 15 · Calidad

**Dónde estamos:** bloque 1 (medición fiable) cerrado y en `main` (PR #104, mergeada el 3 dic, commit `1127bee`, CI en verde con 23 comprobaciones, tras la revisión del `revisor` y con permiso de Raúl). Medición base de PIT: 7057 mutantes, 2183 matados (31 %); la lógica de publicación, producción y promoción casi no tiene unitarias puras. Bloque 2 (arquitectura) cerrado y en `main`: 2a PR #105 y 2b PR #106 (3 dic). Bloque 3 (calidad de las pruebas) cerrado y en `main` (PR #107 a #112, 3 y 4 dic). Bloque 4 (calidad del código) cerrado y en `main` (PR #113, `0bc0a62`). Bloque 5 (actualizaciones) en curso.

**Cómo retomar:** bloque 3 (rama `fase-15-pruebas-*` desde `main`): medir cada PR con PIT por clase, antes y después (decisión 122). 3a (estados: `Task`, `Publication`, `PublicationOutcome`) hecho en la rama `fase-15-pruebas-estados` (PR #107): PIT de 55 / 62 / 63 % a 100 / 100 / 100 %, sin tocar código de producción. 3a mergeada con `d4b1fe7`. 3b-1 (`PublishJob` y `PublishingEngine`) hecho (PR #108, merge `b04a8fd`): PIT del motor de 19 % a 99 % y de `PublishJob` a 100 %. 3b-2 (`PubloraRoute`, `PublishingService`, `InstagramRoute`) hecho (PR #109, merge `45b8652`): PIT a 100 / 100 / 99 %, sin tocar código de producción. 3c (`TaskEngine`, `ProductionService`, `AiAutoOrders`) hecho (PR #110, merge `55106c6`): PIT a 100 / 100 / 96 % (los 4 mutantes que quedan son equivalentes), sin tocar código de producción. 3d (márgenes, que viven en `PublishSettingsService`, y `PromotionService`) hecho (PR #111, merge `289f91f`): PIT a 100 % y 98 %. 3e (las clases que deciden con el margen: `PublerRoute`, `PublerScheduleHandler`, `WeeklyProposalsHandler`, `PublishingQueriesService`, `PublicationInsights`) hecho (PR #112, merge `a2ccc32`): PIT a 100 / 100 / 96 / 100 / 98 %, sin tocar código de producción; con eso termina el bloque 3. Siguiente: bloque 5 (actualizaciones), rama `fase-15-actualizaciones`. Después, el bloque 6 (cierre). Leer `docs/fase-15.md` y las decisiones 106 a 124.

**Reglas nuevas:**
- PIT solo mide pruebas unitarias sin Spring (decisión 111); una prueba pesada nueva va en `excludedTestClasses` y `PitUnitProfileGuardTest` lo vigila.
- Pirámide de pruebas (decisión 112, en `CLAUDE.md`): la lógica nueva lleva primero prueba unitaria sin Spring.
- JaCoCo es solo informativo, sin umbral.
- No se impone el umbral del 75 % de PIT sin el OK de Raúl.
- La CI de las PR sí se lanza sola (decisión 118).
- Un puerto secundario no declara tipos anidados (decisión 120): sus tipos son del dominio, con nombre propio.
- Una interfaz del dominio que implementa código de fuera es puerto de salida y lleva `@SecondaryPort`; los puertos de salida del dominio los implementa `adapter.out` (decisión 121).

**Pendiente de Raúl:** nada abierto en la fase 15 (el 3 dic eligió cómo medir PIT en el bloque 3, decisión 122).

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
5. **Después de cerrar la 13 (decisión 77):** revisión de arquitectura (ArchUnit y Spring Modulith en todos los módulos, con los tipos anidados del nº 16), PIT con el umbral del 75 % (nº 12) y actualización de dependencias y versiones.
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
4. **Después de cerrar la fase 13 (decisión 77):** revisión de arquitectura (ArchUnit y Spring Modulith, tipos anidados nº 16), PIT con el umbral del 75 % (nº 12), versiones de las acciones de GitHub sin comprobar y PostgreSQL 19 (necesita `pg_upgrade` y decisión de Raúl).
5. **Aparcado, con el OK de Raúl antes de empezar:** ejecución en macOS para diagnosticar el `.dmg` (cuesta ×10 minutos) y borrado automático de los artefactos antiguos del mapa en `mapa-codigo.yml`.
6. **Hecho el 2 dic:** tema oscuro siempre (decisión 105, PR #101); llegará a Chrome con el siguiente instalador (no se ha generado: Raúl dijo «da igual»).

**Revisión de pendientes (23 nov, ~10:45):** se leyeron todos los documentos del proyecto (salvo los prototipos HTML) y se contrastó el borrador original `socialhub.txt` con lo construido. Salieron tres ideas del borrador sin decisión (Whisper.cpp, presupuestos y paradas de seguridad, varias instalaciones con exclusión), ahora en `fase-13.md`, bloque 8.3, números 25 a 27, y varias copias desfasadas (se corrigen en el cierre). La contradicción de las fuentes (plan «solo Lora» frente a las tres de `main`) quedó resuelta con Raúl. Del repositorio se leyeron solo los documentos principales; lo demás, con búsquedas de texto. **No se puede asegurar que no haya más pendientes en el código.** Detalle en `fase-13.md`, «Revisión de pendientes».
