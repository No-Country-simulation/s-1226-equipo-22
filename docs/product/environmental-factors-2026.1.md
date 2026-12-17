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

### 1.1 País de demo y registro de decisión

Este set fija **México (`MX`)**, moneda **`MXN`**, como país y moneda del único demo. Es una decisión del Squad Producto dentro del alcance del issue #5 y queda registrada aquí, con sus condiciones:

- `ARCHITECTURE.md` v1.6 §0.3/§17.1 fijan **México (`MX`)** y `MXN` como único país y moneda habilitados de la demo. Este documento materializa esa decisión y aporta los datos ambientales requeridos (set `2026.1`).
- La **verificación operativa** de credenciales de pago, precios y tarifas de envío corresponde a los squads de Backend & Cloud y Frontend & UX y se registra en #30; no la cubre este set de datos. Los datos sintéticos se identifican en `missing-data.md` (en particular, la distancia `MX → MX`).

## 2. Correspondencia con el esquema (`V1__baseline_schema.sql`, §15.2 y §15.3)

Todas las tablas destino exigen `id uuid PRIMARY KEY`. Los UUID deterministas del paquete son los IDs canónicos para instalaciones nuevas. En bases existentes, cada UPSERT conserva el ID encontrado por clave natural; las relaciones dependientes (por ejemplo `category_baselines.category_id`) se resuelven contra la clave natural efectiva. Así, el ID lógico del paquete puede diferir del ID efectivo de PostgreSQL sin perder integridad referencial.

| Artefacto `test-data/` | Tabla destino | Campos |
| --- | --- | --- |
| `environmental-factors-2026.1.json` (`factor_set`) | `emission_factor_sets` | `id`, `version`, `status`, `published_at` |
| `materials-catalog.csv` | `materials` | `id`, `code`, `name_es`, `kind` |
| `categories-catalog.csv` | `categories` | `id`, `slug`, `name`, `parent_id` |
| `emission-factors-2026.1.csv` | `emission_factors` | `id`, `set_version`, `code`, `kind`, `unit`, `value`, `source_name`, `source_year`, `notes` |
| `country-distances.csv` | `country_distances` | `id`, `origin_country`, `destination_country`, `mode`, `distance_km` |
| `category-baselines-2026.1.csv` | `category_baselines` | `id`, `category_id`, `factor_set_version`, `kg_co2e_per_unit`, `source_name`, `source_year` |
| `environmental-factors-2026.1.json` | `impact_config` | `id`, `key` (`LOW_MAX_RATIO` = `0.75`, `MEDIUM_MAX_RATIO` = `1.25`), `value` |

`kind` solo toma los valores `MATERIAL` y `TRANSPORT`, tal como exige el `CHECK` de `emission_factors`.
Los códigos de transporte (`ROAD`, `SEA`, `AIR`, `RAIL`) coinciden con los valores del enum `TransportMode` (§8, §9.1).

### 2.1 Estrategia de identificadores

- Cada `id` es un UUID **fijo y determinista** definido en el paquete (no se genera al cargar). El prefijo `01a27c26-1400-` fija el timestamp Unix en milisegundos de 2026-12-16T00:00:00Z conforme a UUIDv7 y el bloque identificador agrupa por tabla:

| Tabla | Bloque identificador | Rango |
| --- | --- | --- |
| `emission_factor_sets` | `…-0000-7000-8000-…` | `…0001` |
| `materials` | `…-1111-7000-8000-…` | `…0001`–`…0016` (`…0017`, `…0018` retirados) |
| `emission_factors` | `…-2222-7000-8000-…` | `…0001`–`…0022` (`…0017`, `…0018` retirados) |
| `country_distances` | `…-3333-7000-8000-…` | `…0001` |
| `impact_config` | `…-4444-7000-8000-…` | `…0001`–`…0002` |
| `category_baselines` | `…-5555-7000-8000-…` | `…0001`–`…0005` |
| `categories` | `…-8888-7000-8000-…` | `…0001`–`…0005` |

- Los `category_id` de `category_baselines` referencian los `id` de `categories`; los `code` de `emission_factors` referencian los `code` de `materials`.
- Un `id` publicado no se reutiliza ni se reasigna entre versiones del set.
- **Contrato UUIDv7.** El bloque temporal de 48 bits (`01a27c261400`) representa 2026-12-16T00:00:00Z, instante de publicación del set. El resto de bits UUIDv7 se fija determinísticamente en el snapshot para que los mismos IDs aparezcan en JSON, CSV y SQL.

### 2.2 Orden de carga e idempotencia

Orden de carga obligatorio (respeta las claves foráneas del esquema):

1. `emission_factor_sets`
2. `categories`
3. `materials`
4. `emission_factors`
5. `country_distances`
6. `impact_config`
7. `category_baselines`

Regla de idempotencia: la carga es **upsert por clave natural** (`ON CONFLICT … DO UPDATE`) usando la clave única de cada tabla, de modo que reaplicar el paquete no duplica registros:

| Tabla | Clave natural (`UNIQUE`) |
| --- | --- |
| `emission_factor_sets` | `version` |
| `categories` | `slug` |
| `materials` | `code` |
| `emission_factors` | `(set_version, code, kind)` |
| `country_distances` | `(origin_country, destination_country, mode)` |
| `impact_config` | `key` |
| `category_baselines` | `(category_id, factor_set_version)` |

Verificación de no-duplicación: tras aplicar el paquete dos veces, el conteo por tabla debe ser estable (`16` materiales, `20` factores, `1` distancia, `2` filas de `impact_config`, `5` líneas base, `5` categorías).

### 2.3 Fuente canónica y artefactos derivados

El **snapshot canónico** del set es `test-data/environmental-factors-2026.1.json` (paquete todo-en-uno): es el artefacto autoritativo de `id`, `code`, `kind`, `unit`, `value`, `source_*` y las relaciones entre registros. Los demás artefactos son **vistas derivadas** del mismo snapshot y deben mantenerse en correspondencia uno-a-uno:

| Artefacto | Rol | Derivación |
| --- | --- | --- |
| `environmental-factors-2026.1.json` | **Canónico** | — |
| `materials-catalog.csv`, `emission-factors-2026.1.csv`, `categories-catalog.csv`, `category-baselines-2026.1.csv`, `country-distances.csv` | Vistas por tabla | Extraídas del JSON por colección |
| `load-and-verify-2026.1.sql` | Representación ejecutable | Carga con valores derivados del JSON + aserciones de **consistencia interna** (conteos, FKs, `code`/`kind`/`unit`/`value`/`source_name`/`source_year` y `kg_co2e_per_unit`). No lee el JSON. |
| `validate-2026.1.py` | **Validador canónico de correspondencia** | Lee el JSON y compara JSON ↔ CSV (todos los campos) y JSON ↔ SQL (`id`, `code`, `kind`, `unit`, `value`, `source_name`, `source_year`, `notes`, nombre de categoría y metadatos del conjunto). Los nombres de materiales se comparan sin acentos. Termina con exit code ≠ 0 ante cualquier discrepancia. |

Regla: todo cambio de datos se hace **primero en el JSON** y se propaga a CSV y SQL. El gate que garantiza la correspondencia con la fuente canónica es `validate-2026.1.py` (`python test-data/validate-2026.1.py`); `load-and-verify-2026.1.sql` verifica idempotencia e integridad de la carga en PostgreSQL, pero **no** sustituye la validación contra el JSON.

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

Ningún factor se publica sin fuente registrada. Las fuentes descartadas por licencia no redistribuible se listan en `missing-data.md`.

**Factores de aluminio retirados por licencia.** El *Environmental Profile Report 2024 V2.0* de European Aluminium no publica una licencia abierta ni una autorización explícita de redistribución de sus datos. Como el issue #5 exige licencia confirmada y no se dispone de evidencia verificable de reutilización, los factores de aluminio (`ALUMINIUM_PRIMARY`, `ALUMINIUM_RECYCLED`) se retiraron del set y se registran en `missing-data.md`. Los productos de referencia que los usaban (`botellas-termos` y `cuidado-personal`) se recalcularon con `PP_RECYCLED` (DEFRA, OGL).

**Advertencia de representatividad geográfica.** Los factores de materiales, embalaje y transporte provienen de DEFRA/DESNZ (Reino Unido), una fuente que **no** es de México. Se usan como **aproximaciones** para una demostración con país `MX`, no como mediciones específicas de México. La distancia (`MX → MX`, `ROAD = 1000 km`) sí es de alcance mexicano, pero es un escenario sintético. En consecuencia, `E_total` no debe presentarse como la huella real de operaciones mexicanas, sino como una **estimación** con incertidumbre por traslado geográfico. Backend y Frontend deben acompañar cada cifra con su `quality` y su metodología (§9.6), sin afirmar representatividad local.

**Sobre la EPA (§9.5).** §9.5 indica DEFRA/DESNZ como fuente base y la EPA de EE. UU. como respaldo cuando falta un material. En este set **no fue necesario** recurrir a la EPA: DEFRA 2026 cubre todos los materiales plásticos, film, vidrio y papel/cartón del alcance. El aluminio se retiró por licencia no verificable (ver `missing-data.md`). Los materiales sin factor trazable (fibras naturales: algodón, yute, bambú; **acero inoxidable**; y **aluminio**) se declaran **faltantes** en `missing-data.md` en lugar de estimarse con una fuente no verificada.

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

La trazabilidad ampliada por factor (indicador de origen, variante, unidad original, valor original, conversión y región) está en [factor-sources.md](factor-sources.md).

## 9. Líneas base por categoría

Se usa la regla **"producto de referencia por categoría"**: la huella `E_total` de un producto representativo de la categoría, calculada con este mismo set y país `MX`. La calidad es `ESTIMATED` (no es un promedio de mercado). El detalle numérico está en `calculation-examples.md`.

**Alineado con `ARCHITECTURE.md` v1.6 §9.5/§9.6.** La línea base es un **producto de referencia** (calidad `ESTIMATED`), **no** un promedio de mercado. §9.5 define la línea base como producto de referencia y §9.6 (regla 2) exige la expresión "estimado frente a un producto de referencia de la categoría". Los consumidores (Backend #11, Frontend) deben usar esa redacción y **no** presentar la comparación como "promedio de la categoría".

| Categoría (`categories.slug`) | `kg_co2e_per_unit` |
| --- | --- |
| `botellas-termos` | 0.513 |
| `bolsas-reutilizables` | 0.113 |
| `textiles-hogar` | 2.143 |
| `cuidado-personal` | 0.326 |
| `cocina-sostenible` | 0.841 |

*Nota de representatividad (H-04).* La línea base de `textiles-hogar` usa `PET_RECYCLED` como **proxy de material** para un producto textil sintético: el factor DEFRA corresponde a PET, no a fibra textil, y no cuantifica procesos específicos de transformación textil. **No** representa a todos los textiles del hogar (faltan algodón, yute y bambú, ver `missing-data.md`). Backend y Frontend deben conservar esta limitación al clasificar productos y no presentar la línea base como promedio de la categoría.

### 9.1 Ficha de los productos de referencia

Cada línea base se calcula a partir de un **producto de referencia documentado**. La comparación de impacto solo es válida entre productos **funcionalmente comparables** dentro de la categoría (misma unidad funcional y características equivalentes); comparar por unidad productos con función, tamaño o vida útil muy distintos puede inducir conclusiones engañosas.

| Categoría (`slug`) | Producto de referencia | Unidad funcional (1 unidad) | Materiales / embalaje | Condición de comparabilidad |
| --- | --- | --- | --- | --- |
| `botellas-termos` | Botella/termo reutilizable de plástico | 1 envase reutilizable | `PP_RECYCLED` 0.280 kg + `PP_VIRGIN` 0.030 kg; `CARDBOARD_VIRGIN` 0.030 kg | Envase reutilizable de uso personal; no comparar con vajilla ni con envases de un solo uso |
| `bolsas-reutilizables` | Bolsa reutilizable de plástico | 1 bolsa reutilizable | `PP_RECYCLED` 0.080 kg | Bolsa de transporte reutilizable; no comparar con bolsas de un solo uso |
| `textiles-hogar` | Artículo textil de hogar (fibra sintética) | 1 pieza textil | `PET_RECYCLED` 0.900 kg; `CARDBOARD_VIRGIN` 0.050 kg | Textil sintético de tamaño medio; **no** representa fibras naturales ni piezas de gran formato (ver `missing-data.md`) |
| `cuidado-personal` | Envase de cuidado personal con tapa de plástico | 1 envase | `GLASS_CONTAINER_VIRGIN` 0.180 kg + `PP_RECYCLED` 0.012 kg; `CARDBOARD_VIRGIN` 0.030 kg | Envase de contenido personal; no comparar con envases de gran capacidad |
| `cocina-sostenible` | Recipiente de vidrio para cocina (con parte de plástico) | 1 recipiente | `GLASS_CONTAINER_VIRGIN` 0.350 kg + `PP_VIRGIN` 0.060 kg; `CARDBOARD_VIRGIN` 0.120 kg | Recipiente de vidrio de uso doméstico para cocina; no comparar con vajilla de vidrio templado, electrodomésticos ni con menaje desechable |

Las masas y el cálculo de cada referencia están en `calculation-examples.md`. Las fichas **no** están avaladas por una LCA externa: la calidad de la línea base es `ESTIMATED`, no un promedio de mercado ni un valor certificado.

## 10. Límites conocidos

- `ARCHITECTURE.md` v1.6 §6.1 usa la botella de polipropileno calculable con este set (ejemplo C de `calculation-examples.md`). La familia de acero inoxidable sigue siendo faltante (no trazable en el set 2026.1); ningún resultado debe presentarse como "acero reciclado". Detalle en `missing-data.md`.
- El aluminio se retira del set por falta de licencia de redistribución verificable (European Aluminium); sus usos en los productos de referencia se sustituyeron por `PP_RECYCLED`.
- Las distancias son un **escenario sintético** de demo para la ruta doméstica `MX → MX` (§9.2); no son rutas reales. Detalle y justificación en `missing-data.md`. La metodología mostrada al usuario (Frontend) debe identificar expresamente este valor como escenario sintético, no como una ruta efectiva de reparto.
- Los datos faltantes se listan sin inventar cifras en `missing-data.md`.
