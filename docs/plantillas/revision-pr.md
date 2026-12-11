# Plantilla para revisar un Pull Request

Usa esta estructura para presentar una revisión clara y lista para comentar. Revisa el HEAD y la base actuales, el diff completo, el issue relacionado, el CONTRIBUTING vigente y las validaciones disponibles. Lee todos los archivos antes de pedir correcciones y evita repetir hallazgos.

## Formato de cada hallazgo

### Comentario [N] de [M] — [hallazgo concreto]

**Severidad:** [🔴 Bloqueante / 🟠 Importante / 🟡 Mejora]

**Archivo:** `[ruta]`  
**Líneas:** [rango preciso]  
**Tipo:** [Comentario / Suggested Change]

#### Código revisado

```[lenguaje]
[Fragmento real del HEAD revisado]
```

#### Problema

[Explicación concreta, su impacto y fundamento en los requisitos o el contrato aplicable. Distingue defectos de sugerencias.]

#### Comentario para GitHub — Copiar y pegar

```text
[Texto exacto, profesional y respetuoso para publicar]
```

**Acción:** [Add review comment / Suggested Change]

## Suggested Change

Usa una sugerencia solo para un reemplazo pequeño y localizado. El bloque `suggestion` debe contener únicamente el código de reemplazo, con la indentación correcta; explica el motivo fuera del bloque.

## Cierre de revisión

Resume todos los hallazgos y su estado. Indica validaciones ejecutadas y sus resultados; no afirmes haber ejecutado lo que solo revisaste de forma estática. Recomienda una sola revisión general: `APPROVE`, `COMMENT` o `REQUEST CHANGES`, según la evidencia.
