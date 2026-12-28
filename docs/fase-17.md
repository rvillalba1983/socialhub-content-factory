# Fase 17 · Pendientes técnicos tras Calidad II

Estado (28 dic 2026): **FASE CERRADA.** Bloque 1, PR #187; bloques 2 y 3 y cierre, PR #188; el 4 (opcional) no se hace (decisión 147). Una rama y una PR por bloque (reglas de `CLAUDE.md`).

## Bloques

1. **`SafeProcess.stop`: carrera que puede dejar un hijo huérfano.** Se anotó en la fase 16 (`backend/src/main/java/com/socialhub/platform/process/SafeProcess.java`). Primero una prueba unitaria que lo reproduzca; si no se puede reproducir, se anota y se cierra. Si la solución cambia el comportamiento, se pregunta antes.
2. **Dependabot.** Se pausó «hasta que acabe la fase 16» (decisión 139). Hay que decidir con Raúl si se reactiva y con qué filtros: la PR #115 sigue abierta y PostgreSQL 19, TypeScript 7 y `three` siguen fuera. No se toca sin su OK.
3. **Las 18 clases de `application` de `publishing` que implementan puertos raíz.** Decide Raúl si se dejan o se mueven; no se hace nada antes.
4. **Subir `pieces` en PIT (opcional).** Hoy 84 %; `PieceGenerator` 70 %. Se mide en GitHub (`mutacion-semanal` a mano) y las pruebas nuevas de `PieceGenerator` usan clips, no reels.

## Bloque 1 · Lo hallado

Rama `fase-17-procesos`. **La carrera se reproduce:** `stop` mataba primero a los descendientes y al final al padre; si el padre esperaba a uno de ellos, al verlo morir podía lanzar otro que ya no estaba en la lista. Con un guion `sh` que relanza a su hijo y tiene veinte más abiertos, quedó un huérfano en 5 de 10 repeticiones. Con un solo hijo no se reprodujo.

- **Arreglo:** se toma la lista, se mata al padre y después a los descendientes, de arriba abajo. 20 de 20 repeticiones sin huérfanos. No cambian resultados, mensajes ni tiempos.
- **Lo que queda:** un hijo lanzado justo entre tomar la lista y matar al padre aún podría escapar. Java no ofrece grupos de procesos para cerrarlo del todo. FFmpeg y ffprobe, los únicos programas que se ejecutan así, no lanzan hijos por su cuenta.
- **Revisión (Opus):** una primera versión volvía a mirar los hijos de cada descendiente; se quitó porque en Windows, con un PID reutilizado, podía parar programas ajenos a SocialHub.
- **Prueba:** `SafeProcessUnitTest.aProgramThatRelaunchesItsChildLeavesNoOrphan` (5 repeticiones; usa `sh`, no corre en Windows).

| Clase | Antes | Después |
|---|---|---|
| `SafeProcess` | 15/16 | 15/16 (el que queda es el equivalente anotado en la fase 16: `<=` con 4000 caracteres exactos) |

## Bloque 2 · Dependabot

Rama `fase-17-dependabot`. Reactivado una vez al mes, con filtros (decisión 145). Cada PR pasa por la CI y el proceso de siempre.

**Primera tanda (28 dic), en `main`:** #115 (acciones), #190 (npm) y #189 (Maven: Spring Boot 4.2.1, PostgreSQL 18.7, PIT 1.31.1 y otras). PIT 1.31.1 funciona con `pitest-history-plugin` 0.0.1: con `PublerCapacity`, la segunda pasada reutiliza los 19 mutantes y da el mismo 19 de 19. Al mergear, los recorridos fallaron una vez por un 429 de Maven Central y pasaron al relanzarlos.

## Bloque 3 · Las 18 clases de `application`

Se quedan donde están (decisión 146); no hay cambio de código. Corrección al plan: no son todas de `publishing`, sino 11 de `publishing`, 2 de `ai`, 2 de `brandkit`, 2 de `pieces` y 1 de `tools`.

## Fuera de la fase

Borrar las ramas remotas fusionadas (`docs/ramas-remotas-a-borrar.md`): lo hace Raúl, el proxy no lo permite.

## Cómo retomar

La fase está cerrada. Lo siguiente es la «prueba de cero» (`docs/estado.md`, «Siguiente»). Decisiones de la fase: 143 a 147.
