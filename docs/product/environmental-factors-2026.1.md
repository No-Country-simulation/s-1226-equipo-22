# Factores ambientales 2026.1 (Squad Producto — issue #5)

Conjunto **versionado** de datos ambientales para el único país de demo (**México, ISO 3166-1 alfa-2 `MX`**).
No modifica ninguna fórmula de `ARCHITECTURE.md` §9.2; solo provee los datos que esas fórmulas consumen.

## 1. Alcance

- Factores de **materiales y embalaje** (`kind = MATERIAL`, unidad `kg CO2e/kg`).
- Factores de **transporte** (`kind = TRANSPORT`, unidad `kg CO2e/t-km`).
- **Distancias** (`country_distances`) y **líneas base** (`category_baselines`).
- **Catálogo de categorías** (`categories`) con `id` estable, para que las líneas base referencien `category_id` de forma determinista.
- Cada factor registra **unidad, año, fuente y licencia confirmada**; cualquier transformación aplicada se anota en `notes`.

No incluye implementación de código (corresponde al issue #11, Squad Backend & Cloud).

## 2. Correspondencia con el esquema (`V1__baseline_schema.sql`, §15.3)

| Artefacto `test-data/` | Tabla destino | Campos |
| --- | --- | --- |
| `environmental-factors-2026.1.json` (`factor_set`) | `emission_factor_sets` | `version`, `status`, `published_at` |
| `materials-catalog.csv` | `materials` | `code`, `name_es`, `kind` |
| `categories-catalog.csv` | `categories` | `id`, `slug`, `name`, `parent_id` |
| `emission-factors-2026.1.csv` | `emission_factors` | `set_version`, `code`, `kind`, `unit`, `value`, `source_name`, `source_year`, `notes` |
| `country-distances.csv` | `country_distances` | `origin_country`, `destination_country`, `mode`, `distance_km` |
| `category-baselines-2026.1.csv` | `category_baselines` | `category_id`, `factor_set_version`, `kg_co2e_per_unit`, `source_name`, `source_year` |
| `environmental-factors-2026.1.json` | `impact_config` | `LOW_MAX_RATIO` = `0.75`, `MEDIUM_MAX_RATIO` = `1.25` |

`kind` solo toma los valores `MATERIAL` y `TRANSPORT`, tal como exige el `CHECK` de `emission_factors`.
Los códigos de transporte (`ROAD`, `SEA`, `AIR`, `RAIL`) coinciden con los valores del enum `TransportMode` (§8, §9.1).

## 3. Fórmulas (§9.2, sin cambios)

```text
E_materiales = Σ ( masa_kg_i × FE_material_i )                      [kg CO2e]
E_empaque    = Σ ( masa_kg_j × FE_material_j )                      [kg CO2e]
masa_total   = Σ masa_kg_i + Σ masa_kg_j                            [kg]
E_transporte(c) = ( masa_total / 1000 ) × D(origen, c, modo) × FE_transporte(modo)
                                                                     [kg CO2e]
E_total(c)   = E_materiales + E_empaque + E_transporte(c)
```

- Con `declared_footprint_kg_co2e`: `E_total(c) = declared + E_transporte(c)`.
- Cálculo con 3 decimales (`HALF_UP`); presentación con 2. `kg_co2e_per_unit` estrictamente mayor que cero.

## 4. Fuentes y licencias confirmadas

| Fuente | Se usa para | Licencia | ¿Redistribuible? |
| --- | --- | --- | --- |
| DEFRA/DESNZ GHG Conversion Factors 2026 (Reino Unido) | Materiales, embalaje y transporte | Open Government Licence v3.0 (OGL) | Sí, con atribución |
| European Aluminium EPR 2024 (V2.0) | Aluminio primario y reciclado | Uso libre con atribución | Sí, con atribución |

Ningún factor se publica sin fuente registrada. Las fuentes descartadas por licencia no redistribuible se listan en `missing-data.md`.

**Sobre la EPA (§9.5).** §9.5 indica DEFRA/DESNZ como fuente base y la EPA de EE. UU. como respaldo cuando falta un material. En este set **no fue necesario** recurrir a la EPA: DEFRA 2026 cubre todos los materiales plásticos, film, vidrio y papel/cartón del alcance; el aluminio se toma de European Aluminium. Los materiales sin factor trazable (fibras naturales: algodón, yute, bambú; y **acero inoxidable**) se declaran **faltantes** en `missing-data.md` en lugar de estimarse con una fuente no verificada.

## 5. GWP e integridad del cálculo

- DEFRA 2026 usa **IPCC AR5 GWP-100** (CH₄ = 28, N₂O = 265). Estos valores ya vienen incorporados; **no** se aplica ningún GWP adicional (evita doble conteo).
- Los factores del set son de **Scope 3 / cadena de suministro** (materiales y transporte), coherentes con el cálculo de huella del producto.

## 6. Frontera del factor de transporte

Los factores de carga provienen de la tabla **"Freighting goods"** de DEFRA 2026 y se registran en la frontera **WTW = TTW + WTT** (combustión + ciclo de vida del combustible), para reflejar la huella completa del transporte.

| Modo | Código | Valor (kg CO2e/t-km) |
| --- | --- | --- |
| Carretera (HGV, carga media) | `ROAD` | 0.097490 |
| Ferrocarril (carga, Reino Unido) | `RAIL` | 0.032740 |
| Marítimo (buque portacontenedores, media) | `SEA` | 0.019770 |
| Aéreo (carga internacional, sin forzamiento radiativo) | `AIR` | 0.666460 |

La API pública consultada de DEFRA 2026 no expone esta tabla; los valores se transcriben de la publicación oficial (véase §8).

## 7. Transformaciones aplicadas

- DEFRA publica materiales en `kg CO2e/tonne`: se convierten a `kg CO2e/kg` **dividiendo entre 1000** (redondeo a 6 decimales).
- DEFRA publica transporte en `g CO2e/t-km`: se convierte a `kg CO2e/t-km` **dividiendo entre 1000**.
- `value` cabe en `numeric(18, 6)` del esquema.

## 8. Trazabilidad

| Dato | Publicación | Referencia |
| --- | --- | --- |
| Materiales DEFRA 2026 | GHG Conversion Factors 2026 ("Material use"), publicada el 11 de junio de 2026 | https://www.gov.uk/government/collections/government-conversion-factors-for-company-reporting |
| Transporte DEFRA 2026 | GHG Conversion Factors 2026 ("Freighting goods") | https://www.gov.uk/government/publications/greenhouse-gas-reporting-conversion-factors-2026 |
| Aluminio | European Aluminium, Environmental Profile Report 2024 (V2.0) | https://european-aluminium.eu/ |

La trazabilidad ampliada por factor (indicador de origen, variante, unidad original, valor original, conversión y región) está en [factor-sources.md](factor-sources.md).

## 9. Líneas base por categoría

Se usa la regla **"producto de referencia por categoría"**: la huella `E_total` de un producto representativo de la categoría, calculada con este mismo set y país `MX`. La calidad es `ESTIMATED` (no es un promedio de mercado). El detalle numérico está en `calculation-examples.md`.

| Categoría (`categories.slug`) | `kg_co2e_per_unit` |
| --- | --- |
| `botellas-termos` | 0.219 |
| `bolsas-reutilizables` | 0.113 |
| `textiles-hogar` | 2.143 |
| `cuidado-personal` | 0.313 |
| `cocina-sostenible` | 0.841 |

## 10. Límites conocidos

- El material de ejemplo `STAINLESS_STEEL_RECYCLED` de `ARCHITECTURE.md` §6.1 **no** tiene factor verificado; se documenta en `missing-data.md`. La familia de acero inoxidable se marca íntegramente como faltante (no trazable en el set 2026.1); ningún resultado debe presentarse como "acero reciclado".
- Las distancias son un **escenario sintético** de demo para la ruta doméstica `MX → MX` (§9.2); no son rutas reales. Detalle y justificación en `missing-data.md`.
- Los datos faltantes se listan sin inventar cifras en `missing-data.md`.
