# Fase 16 · Calidad II: gateways unificados y PIT hacia el 100 %

Estado (4 dic 2026): **plan escrito, pendiente de confirmar por Raúl. Sin código todavía.** Es la continuación de la fase 15: Raúl decidió el 4 dic (decisiones 126 y 127) que **no se impone el umbral del 75 %, pero que cada tarea suba el porcentaje de PIT hasta llegar cerca del 100 %**, y que **se unifican los gateways HTTP** que la fase 15 dejó sin tocar (decisión 124). El nombre «Calidad II» es provisional: Raúl puede cambiarlo.

Reglas de la fase (las de siempre, más la nueva): sin cambios de comportamiento para el usuario ni del contrato OpenAPI (si algo los exige, se pregunta antes); solo herramientas gratuitas y ninguna librería sin preguntar; nada de secretos; no se tocan las tareas programadas; una rama y una PR por bloque, commit y push tras cada paso que funcione, nunca force push; el merge lo hace la sesión principal con la CI en verde y el SHA de cabeza verificado (decisión 123), después del `revisor` (Opus). **Regla nueva (decisión 126): cada PR sube el porcentaje de PIT de las clases que toca y lo anota, antes y después, en este documento; sin umbral obligatorio.**

## Punto de partida (pasada completa del 4 dic 2026, `main` en `2d5d910`)

Todo el backend, perfil `pit-unitarias` (solo pruebas unitarias sin Spring, decisión 111): 7055 mutantes, **3595 matados (51 %)**, 714 sobreviven, 2745 sin cobertura, 1 otros.

Por módulo (cierre de la fase 15; el total de mutantes es el de la base del 3 dic, que varía poco): `production` 90 %, `updates` 72 %, `factory` 69 %, `brandkit` 64 %, `publishing` 59 % (2840 mutantes), `settings` 49 %, `ai` 47 % (637), `pieces` 42 % (1404), `tools` 36 %, `promotion` 35 %, `launcher` 31 %, `drive` 30 %, `platform` 25 % (420), `backup` 7 %, `armory`, `demo` y `operations` 0 %.

Dónde están los mutantes que faltan (estado.md y `fase-15.md`): sobre todo `publishing` (unos 1025 sin cobertura, sobre todo adaptadores) y `ai` (`AiResultReader`, 103); `pieces` sube poco porque `PieceGeneratorTest` y `PieceScenesTest` están excluidos de PIT (FFmpeg real). Las clases de negocio principales ya están entre el 96 y el 100 %.

## Qué significa «cerca del 100 %»

- Se mide por clase, antes y después de cada PR, con `-Dpit.targetClasses` (una clase por ejecución, `/tmp/pit_clase.sh`); la CI da el global por módulo en la pasada semanal.
- El objetivo de cada clase es matar todos los mutantes que se pueden matar. Los **mutantes equivalentes** (los que no cambian el comportamiento) se anotan con su motivo en la tabla del bloque y no cuentan: el porcentaje de la clase es matados entre (total menos equivalentes anotados).
- No se baja nunca el porcentaje de un módulo: si una PR toca una clase, el antes y el después de esa clase y del módulo van en la tabla.
- Sin umbral: `PIT_UMBRAL` sigue vacío (decisión 98). Si algún día Raúl quiere fijarlo, es una decisión aparte.

## Bloques (una rama y una PR por bloque)

| # | Bloque | Rama | Qué incluye |
|---|---|---|---|
| 1 | Unificar los gateways HTTP | `fase-16-gateways` | `HttpInstagramGateway` (290 líneas), `HttpMetaOAuthGateway` (196) y `HttpPubloraGateway` (224) comparten el envío y la lectura de la respuesta. **Primero pruebas** unitarias sin Spring (servidor HTTP local de JUnit) que fijen el comportamiento actual, sobre todo cómo `check()` clasifica el error en Instagram y en el inicio de sesión de Meta, y que Publora no clasifica; después se extrae la parte común sin cambiar nada de lo que se ve. Se valora si `GithubReleases` y `HttpLinkProbe` encajan; si no, quedan fuera. Mide PIT de las tres clases antes y después |
| 2 | `publishing` | `fase-16-publicacion-*` (varias PR) | El módulo con más mutantes (2840). Se empieza por la lista de mutantes vivos y sin cobertura por clase y se reparte en PR pequeñas: rutas y motor que queden, adaptadores de salida que se puedan probar sin Spring (con réplicas en memoria o servidor local), servicios de consulta y de calidad. Se concreta al empezar, con la medición por clase |
| 3 | `pieces` y `ai` | `fase-16-piezas-ia-*` | `ai`: `AiResultReader` y el resto de manejadores con mutantes vivos. `pieces`: lo que se pueda probar sin FFmpeg real (los dos tests con FFmpeg real siguen fuera de PIT); si una clase no se deja probar, se parte antes |
| 4 | Módulos pequeños y bajos | `fase-16-modulos-bajos` | `platform` (25 %), `launcher` (31 %), `drive` (30 %), `tools` (36 %), `backup` (7 %), `settings` (49 %), `operations`, `armory` y `demo` (0 %). Muchos son adaptadores, arranque o datos de demostración: ver «Preguntas abiertas» |
| 5 | Subir los altos | `fase-16-modulos-altos` | `promotion` (35 %), `brandkit` (64 %), `factory` (69 %), `updates` (72 %) y `production` (90 %): rematar lo que queda hasta cerca del 100 % |
| 6 | Cierre | `fase-16-cierre` | Este documento, `estado.md`, `decisiones.md`, copias al proyecto de Claude y resultado de la fase con la pasada completa de PIT |

Orden: 1 primero, porque los gateways viven en `publishing` y no conviene escribir pruebas dos veces sobre código que luego se mueve; después 2 (el que más mutantes tiene), 3, 4, 5 y 6. Cada bloque se puede partir en más de una PR si la lista de mutantes lo pide.

## Cómo se comprueba cada bloque

- **1:** pruebas nuevas de los tres gateways en verde antes y después de extraer lo común (no cambia ninguna); `ModularityTest` y `ArchitectureProbesTest` en verde; PIT de las tres clases sube; el contrato OpenAPI no cambia.
- **2 a 5:** cada PR trae su tabla antes/después por clase (matados, sobreviven, sin cobertura, equivalentes anotados); el porcentaje de las clases tocadas sube y el del módulo no baja; la batería completa en verde en la CI.
- **6:** pasada completa de PIT (CI) con el resultado por módulo comparado con el punto de partida.

## Qué no entra

- Imponer un umbral de PIT (`PIT_UMBRAL`): sigue sin imponerse (decisión 98).
- Las 18 clases de `application` que implementan puertos de la raíz de otro módulo (decisión 121): Raúl no ha decidido cambiarlas; si lo hace, es un bloque aparte.
- Partir clases solo por su longitud.
- PostgreSQL 19, las tareas programadas, la «prueba de cero» y el `.dmg` de macOS.
- Cualquier cambio de comportamiento o de contrato OpenAPI.

## Preguntas abiertas

- **Código que solo se puede probar con Spring y PostgreSQL** (adaptadores de persistencia, arranque, demostración): PIT no lo mide (decisión 111), así que no puede llegar al 100 % con pruebas unitarias puras. ¿Se excluye de la medición, como ya se hace con los `*MapperImpl`, o se deja contando como «sin cobertura»? Se pregunta a Raúl al empezar el bloque 4, con la lista de clases delante.
- **Nombre de la fase:** «Calidad II» es provisional.
