# EcoShop — Flujo de contribución

Guía breve para las cuatro semanas restantes del proyecto, desde el lunes 14 de diciembre de 2026. Los squads organizan el trabajo; cada persona toma issues pequeños y coordina dependencias con los demás squads.

## Ramas

El trabajo se integra en `develop`. `main` se mantiene para la demo estable. Toda rama de trabajo nace de `develop` y vuelve mediante Pull Request.

| Tipo | Uso | Ejemplo |
| --- | --- | --- |
| `feature/` | Funcionalidad nueva | `feature/12-product-catalog` |
| `fix/` | Corrección de un defecto | `fix/18-stock-reservation` |
| `task/` | Documentación, configuración y otras tareas | `task/24-update-readme` |

Incluye el número del issue y una descripción breve en minúsculas con guiones.

## Commits

Usa un prefijo que describa el cambio:

- `feat:` funcionalidad nueva
- `fix:` corrección
- `docs:` documentación
- `test:` pruebas
- `refactor:` mejora interna
- `chore:` configuración y mantenimiento

Ejemplos: `feat: add product catalog`, `docs: simplify contribution guide`. Mantén cada commit enfocado y no incluyas secretos.

## Pull Requests

Abre un PR desde tu rama hacia `develop`. Para promover un hito estable, abre un PR de `develop` hacia `main`.

**Título:** `[#<issue>] <descripción>`

Incluye en la descripción:

- Issue relacionado.
- Resumen breve de los cambios.
- Cómo se validaron (pruebas o revisión manual).

Vincula el issue desde la sección **Development** del PR. Revisa los cambios manualmente antes de solicitar revisión. Ejecuta y reporta las validaciones definidas en el issue; el repositorio no tiene checks automáticos de CI configurados.

Se requiere **una aprobación** de otra persona antes de integrar. Atiende los comentarios que señalen defectos o incumplimientos del issue. Quien abre el PR no lo aprueba.

## Flujo de trabajo

1. Toma un issue del tablero y coordina con el squad responsable si hay dependencias.
2. Crea una rama desde `develop` con el formato indicado.
3. Implementa el alcance del issue y valida manualmente los cambios pertinentes.
4. Abre el PR, solicita una revisión y atiende los comentarios.
5. Tras una aprobación, integra el PR en `develop` y cierra el issue.

El trabajo se considera terminado cuando está integrado y validado. Mantén las tareas acotadas para que el equipo de tres personas pueda avanzar durante las cuatro semanas restantes.

Cada issue debe indicar si pertenece a la demo de cuatro semanas o a una fase posterior, su prioridad, squad, responsable, dependencias y validación. La arquitectura registra decisiones implementables; el trabajo pendiente se mantiene en issues del tablero.

## Tablero

El equipo usa **EcoShop - Development Board** (Project #613). Mueve cada tarea según su estado: `Backlog`, `Ready`, `In Progress`, `In Review` o `Done`. Asigna responsables y registra bloqueos o dependencias en el issue.

## Idioma

La documentación, los issues y los PRs se escriben en español. Las ramas, los commits y los identificadores de código se escriben en inglés.

## Plantillas

Las plantillas de issue, ticket, PR y revisión están en [`docs/plantillas/`](docs/plantillas/).
