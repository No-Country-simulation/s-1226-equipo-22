# Producto — datos ambientales y contenido de demo (issues #5 y #9)

Conjunto versionado **2026.1** de factores ambientales para el único país de demo (**México, ISO 3166-1 alfa-2 `MX`**).

## País de demo

`MX` es el único país de este set y de la demo, con moneda `MXN`; es una decisión del Squad Producto registrada en [environmental-factors-2026.1.md](environmental-factors-2026.1.md) §1.1 y fijada en `ARCHITECTURE.md` v1.6 §0.3/§17.1. La verificación operativa de credenciales de pago, precios y tarifas de envío se registra en #30.

## Entregables

| Archivo | Contenido |
| --- | --- |
| [environmental-factors-2026.1.md](environmental-factors-2026.1.md) | Metodología, frontera, fuentes y licencias confirmadas, transformaciones y trazabilidad. |
| [calculation-examples.md](calculation-examples.md) | Ejemplos numéricos alineados a `ARCHITECTURE.md` §9.2 y a las líneas base. |
| [missing-data.md](missing-data.md) | Datos faltantes identificados sin inventar cifras. |
| [factor-sources.md](factor-sources.md) | Trazabilidad ampliada por factor (indicador, variante, unidad y valor originales, conversión, región). |
| [postgres-validation-2026.1.md](postgres-validation-2026.1.md) | Salidas y códigos de terminación de las cargas repetidas, preexistentes y negativas en PostgreSQL 16. |
| [demo-faq-and-notices.md](demo-faq-and-notices.md) | FAQ de la demo, aviso breve de prototipo (`MX`/`MXN`), fuentes y checklist de Producto (issue #9). |

| Archivo en `test-data/` | Contenido |
| --- | --- |
| `test-data/environmental-factors-2026.1.json` | Paquete versionado completo (set, fuentes, materiales, categorías, factores, distancias, líneas base y `impact_config`). |
| `test-data/materials-catalog.csv` | Catálogo cerrado de materiales. |
| `test-data/categories-catalog.csv` | Catálogo de categorías (`id`, `slug`, `name`, `parent_id`). |
| `test-data/emission-factors-2026.1.csv` | Factores de materiales, embalaje y transporte. |
| `test-data/country-distances.csv` | Distancias (`country_distances`). |
| `test-data/category-baselines-2026.1.csv` | Líneas base por categoría. |
| `test-data/load-and-verify-2026.1.sql` | Procedimiento reproducible de carga (upsert) y verificación de consistencia interna contra PostgreSQL (conteos, FKs y valores esperados). |
| `test-data/validate-2026.1.py` | Validador canónico de correspondencia: lee el JSON, verifica UUIDv7 y compara JSON ↔ CSV ↔ SQL (IDs, códigos, unidades, valores, fuentes y notas). Termina con exit code ≠ 0 ante cualquier discrepancia. |
| `test-data/demo-faq-and-notices.json` | Paquete estructurado de FAQ y avisos de prototipo para la demo (`MX`/`MXN`, issue #9). |
| `test-data/load-demo-faq.sql` | Carga idempotente (upsert) y verificación de las FAQ de demo en `faq_entries` (issue #9). |
| `test-data/validate-demo-faq.py` | Validador de correspondencia JSON ↔ SQL, UUIDv7 y reglas anti-greenwashing/alcance del issue #9. |

## Reglas

- No se cambia ninguna fórmula de `ARCHITECTURE.md` §9.2.
- Cada factor registra **unidad, año, fuente y licencia confirmada**, y su **trazabilidad por factor** (indicador de origen, variante, unidad y valor originales, conversión y región) en [factor-sources.md](factor-sources.md).
- Los datos faltantes no se inventan: se documentan en [missing-data.md](missing-data.md).
