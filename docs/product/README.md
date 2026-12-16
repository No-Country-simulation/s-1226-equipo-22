# Producto — datos ambientales (issue #5)

Conjunto versionado **2026.1** de factores ambientales para el único país de demo (**México, ISO 3166-1 alfa-2 `MX`**).

## País de demo

`MX` es el único país de este set; es una decisión del Squad Producto registrada en [environmental-factors-2026.1.md](environmental-factors-2026.1.md) §1.1. `ARCHITECTURE.md` §0.3 no fija un país todavía (deja "el que tenga credenciales de prueba…"); la propuesta de redacción para esa sección queda registrada en §1.1 y su edición corresponde a Arquitectura / #30.

## Entregables

| Archivo | Contenido |
| --- | --- |
| [environmental-factors-2026.1.md](environmental-factors-2026.1.md) | Metodología, frontera, fuentes y licencias confirmadas, transformaciones y trazabilidad. |
| [calculation-examples.md](calculation-examples.md) | Ejemplos numéricos alineados a `ARCHITECTURE.md` §9.2 y a las líneas base. |
| [missing-data.md](missing-data.md) | Datos faltantes identificados sin inventar cifras. |
| [factor-sources.md](factor-sources.md) | Trazabilidad ampliada por factor (indicador, variante, unidad y valor originales, conversión, región). |

| Archivo en `test-data/` | Contenido |
| --- | --- |
| `test-data/environmental-factors-2026.1.json` | Paquete versionado completo (set, fuentes, materiales, categorías, factores, distancias, líneas base y `impact_config`). |
| `test-data/materials-catalog.csv` | Catálogo cerrado de materiales. |
| `test-data/categories-catalog.csv` | Catálogo de categorías (`id`, `slug`, `name`, `parent_id`). |
| `test-data/emission-factors-2026.1.csv` | Factores de materiales, embalaje y transporte. |
| `test-data/country-distances.csv` | Distancias (`country_distances`). |
| `test-data/category-baselines-2026.1.csv` | Líneas base por categoría. |
| `test-data/load-and-verify-2026.1.sql` | Procedimiento reproducible de carga (upsert) y verificación contra PostgreSQL (conteos, FKs, correspondencia y único set activo). |

## Reglas

- No se cambia ninguna fórmula de `ARCHITECTURE.md` §9.2.
- Cada factor registra **unidad, año, fuente y licencia confirmada**, y su **trazabilidad por factor** (indicador de origen, variante, unidad y valor originales, conversión y región) en [factor-sources.md](factor-sources.md).
- Los datos faltantes no se inventan: se documentan en [missing-data.md](missing-data.md).
