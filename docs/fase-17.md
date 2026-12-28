# Fase 17 · Pendientes técnicos tras Calidad II

Estado (28 dic 2026): **plan, sin empezar.** Se hace en una conversación nueva, con una rama y una PR por bloque (reglas de `CLAUDE.md`).

## Bloques

1. **`SafeProcess.stop`: carrera que puede dejar un hijo huérfano.** Se anotó en la fase 16 (`backend/src/main/java/com/socialhub/platform/process/SafeProcess.java`). Primero una prueba unitaria que lo reproduzca; si no se puede reproducir, se anota y se cierra. Si la solución cambia el comportamiento, se pregunta antes.
2. **Dependabot.** Se pausó «hasta que acabe la fase 16» (decisión 139). Hay que decidir con Raúl si se reactiva y con qué filtros: la PR #115 sigue abierta y PostgreSQL 19, TypeScript 7 y `three` siguen fuera. No se toca sin su OK.
3. **Las 18 clases de `application` de `publishing` que implementan puertos raíz.** Decide Raúl si se dejan o se mueven; no se hace nada antes.
4. **Subir `pieces` en PIT (opcional).** Hoy 84 %; `PieceGenerator` 70 %. Se mide en GitHub (`mutacion-semanal` a mano) y las pruebas nuevas de `PieceGenerator` usan clips, no reels.

## Fuera de la fase

Borrar las ramas remotas fusionadas (`docs/ramas-remotas-a-borrar.md`): lo hace Raúl, el proxy no lo permite.

## Cómo retomar

Leer `docs/estado.md`, este documento y las decisiones 126, 138 a 143.
