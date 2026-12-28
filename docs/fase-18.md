# Fase 18 · Pendientes sin el PC

Estado (28 dic 2026): **en curso.** Raúl no tenía el PC disponible para la «prueba de cero» y pidió seguir con los desarrollos pendientes. Sale de la lista del 2 de diciembre de `estado.md`.

## Bloque 1 · Por qué no salió Instagram el 24 nov, y arreglos pequeños

**Lo que dice el código (`main` del 23 nov, `7639910`):** ningún proceso automático bajaba una publicación de «Programada» a «Aprobada». Solo lo hacía el cambio de estado pedido desde la interfaz o la API (`PublishingService.changeStatus`). El motor cambiaba de vía, reintentaba o dejaba un LEEME, pero sin tocar ese estado; y aprobar una revisión solo afecta a las que están en revisión.

**Causa más probable, no demostrada:** aquel día, cambiar la fecha exigía tres pasos: pasar a «Aprobada», cambiarla y volver a programar. Sin el último, la publicación no sale, y ese día se movieron y cancelaron varias. Encaja con las tres primeras de Instagram; de las otras dos no se sabe si llegaron a bajar de «Programada» igual. No hay indicio de que fallara la API de Meta.

**Para confirmarlo, en el PC y ANTES de desinstalar en la prueba de cero:** mirar el registro de cada publicación `2026-11-24-instagram` (a `-5`). El motor apuntaba «Raúl la ha pasado a «Aprobada»» con su hora. Desinstalar puede llevarse esos datos.

**Qué se ha hecho:**
- **Aviso nuevo en «Qué hacer ahora»** (`PUBLICATION_NOT_SCHEDULED`, decisión 148): una publicación aprobada y sin programar avisa desde 24 horas antes de que se acabe el plazo para programarla (su hora menos el margen de su red). Antes solo se avisaba cuando ya no quedaba margen. El cambio de fecha en un paso ya estaba hecho (decisión 39).
- **Mensaje corregido:** al pedir hora libre para una programada, SocialHub mandaba volver a «Aprobada» (el camino de los tres pasos); ahora manda a «Cambiar fecha».
- **«Qué hacer ahora» apretado:** los botones laterales dejaban el texto sin sitio, y no solo en ventanas estrechas (a 1366 px, el aviso de duplicados se quedaba en 24 px de ancho). Ahora van debajo del texto. Comprobado con capturas del componente a 800, 1000 y 1366 px, con datos de ejemplo.
- **Pestaña «Configuración» vacía:** dice «Esta promoción no tiene parámetros configurados».

| Clase | Antes | Después |
|---|---|---|
| `FactoryRecommendations` | 110/117 | 119/126 |
| `PublicationInsights` | 43/44 | 43/44 (solo cambia un texto) |
| `PublishingQueriesService` | 112/112 | 118/118 |

Los vivos son anteriores a este bloque; el código nuevo queda cubierto entero.
