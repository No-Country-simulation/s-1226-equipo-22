# Datos faltantes (set 2026.1)

Registro de los datos **no incluidos por no disponer de factor con licencia confirmada**. No se inventa ninguna cifra: lo que falta se declara como faltante.

## Materiales sin factor verificado

| Material | Estado | Motivo |
| --- | --- | --- |
| Algodón (fibra) | Faltante | No aparece en DEFRA 2026 "Material use" ni en una fuente equivalente de licencia confirmada. |
| Yute | Faltante | Sin factor de material-use verificado. |
| Bambú | Faltante | Solo aparece en conjuntos agroalimentarios o de uso no redistribuible; sin factor publicable. |
| Acero inoxidable (`STAINLESS_STEEL`) | Faltante | No se dispone de un **factor genérico trazable** de acero inoxidable. La familia de datasets ÖKOBAUDAT es **específica por producto** (p. ej. tornillos, chapa laminada en frío) y no equivale al material genérico; además el valor antes usado (6.883 kg CO2e/kg) **no fue reproducible** en las publicaciones consultadas. Se retira del set 2026.1. |
| Acero inoxidable reciclado (`STAINLESS_STEEL_RECYCLED`, §6.1) | Faltante | Derivado del anterior: sin variante genérica ni reciclada verificada. **Ningún resultado del set debe presentarse como "acero reciclado".** |
| Aluminio (`ALUMINIUM_PRIMARY`, `ALUMINIUM_RECYCLED`) | Retirado por licencia | El editor (European Aluminium, *Environmental Profile Report 2024 V2.0*) no publica una licencia abierta ni autoriza explícitamente la redistribución de sus datos en un repositorio. Sin evidencia verificable de reutilización, se retiran ambos factores (el issue #5 exige licencia confirmada). Los productos de referencia que los usaban se recalcularon con `PP_RECYCLED` (DEFRA, OGL). |

## Fuentes evaluadas y descartadas

| Fuente | Motivo de descarte |
| --- | --- |
| ÖKOBAUDAT 2024-I (acero inoxidable) | No ofrece un dataset de **acero inoxidable genérico**: sus entradas son **específicas por producto** (tornillos, chapa laminada en frío). No se pudo reproducir el valor usado (6.883 kg CO2e/kg) ni justificar su equivalencia con el material genérico. |
| European Aluminium (*Environmental Profile Report 2024 V2.0*) | Licencia **no abierta y sin autorización explícita de redistribución**; no se pudo acreditar la reutilización de los datos en el repositorio. |
| worldsteel (Life Cycle Inventory) | Licencia **no redistribuible**; impide publicar y reproducir las cifras en el repositorio. |
| Isotipo/generadores no oficiales | Sin trazabilidad ni licencia confirmada. |

## Distancias

- `country_distances` contiene **solo** la ruta doméstica `MX → MX` en modo `ROAD` con `distance_km = 1000.00`.
- Es un **escenario sintético de demo**, no una ruta real. `ARCHITECTURE.md` §9.2 define `D` como una aproximación **entre países (country → country)**, no una ruta calculada a nivel ciudad, por lo que la tabla no lleva ciudad de origen/destino.
- **Justificación de los 1000 km:** valor representativo elegido por el equipo para una distancia doméstica de larga distancia en México (orden de magnitud de un envío interregional en carretera). Al ser un dato de demo, no se atribuye a una fuente externa; cualquier valor definitivo requerirá una fuente citada en un nuevo set versionado.
- **Política de versionado (H-03).** `country_distances` **no** lleva `factor_set_version`: es un dato **global de la demo** con clave natural única `(origin_country, destination_country, mode)`. Si se cambia la distancia, la carga la **sobrescribe**; no se conserva un histórico por set. Lo mismo aplica a `impact_config` (umbrales por `key`). La reproducibilidad garantizada es la del **snapshot** (`product_impact`, `orders.impact_*`, `order_items`): los valores ya calculados no cambian. Reproducir un cálculo histórico con los datos originales requeriría versionar distancias y umbrales por set, lo que queda para una fase posterior (#11).
- **Modos de transporte:** el set **sí provee** factores para `ROAD`, `RAIL`, `SEA` y `AIR`. Para la ruta doméstica `MX → MX` de esta versión solo se modela `ROAD`; `SEA`, `AIR` y `RAIL` **no están modelados como ruta doméstica en esta versión**, lo que **no** significa que esas modalidades no existan o no apliquen dentro del país. Se incorporarán como nuevas rutas cuando el alcance lo requiera.

## Líneas base

- Son **productos de referencia** calculados por el equipo, no promedios de mercado. Por eso se marcan con calidad `ESTIMATED`. La ficha de cada producto de referencia (unidad funcional y condición de comparabilidad) está en `environmental-factors-2026.1.md` §9.1.
- Estas líneas base **no** deben presentarse como "el promedio de la categoría": son productos de referencia. `ARCHITECTURE.md` v1.6 §9.5/§9.6 (regla 2) exige la redacción "estimado frente a un producto de referencia de la categoría" (`environmental-factors-2026.1.md` §9).
- Las categorías con dependencia de fibras naturales (p. ej. textil de algodón) no pueden modelarse hasta tener un factor verificado; la categoría `textiles-hogar` se cubre con `PET_RECYCLED`.
- Tras retirar `STAINLESS_STEEL`, las líneas base `botellas-termos` y `cocina-sostenible` se recalcularon con un **producto de referencia sin acero inoxidable** (vidrio y PP), de modo que no queden categorías dependientes de un material faltante.
- Tras retirar el aluminio, las líneas base `botellas-termos` (0.513) y `cuidado-personal` (0.326) se recalcularon sustituyendo `ALUMINIUM_RECYCLED` por `PP_RECYCLED` (factor verificado DEFRA, OGL), de modo que no queden categorías dependientes de un material retirado.

## Coordinación con `ARCHITECTURE.md` §6.1 y datos de demo

- El ejemplo de ficha de producto de `ARCHITECTURE.md` §6.1 usa el material `STAINLESS_STEEL_RECYCLED` (0.280 kg) y muestra `footprint_kg_co2e = 1.84` con `quality = ESTIMATED`. Ese ejemplo es **ilustrativo**: **no es calculable con el set 2026.1**, porque el acero inoxidable (y su variante reciclada) se retiran del set por no tener factor trazable (ver la tabla anterior). Ninguna línea base de este paquete depende de ese material.
- Acción propuesta (fuera del alcance del issue #5): que Arquitectura marque el ejemplo §6.1 como **ilustrativo / no calculable con 2026.1** o lo sustituya por un producto con materiales del set. La edición de `ARCHITECTURE.md` corresponde a su dueño.
- Los datos de demo del issue #10 **no** deben usar `STAINLESS_STEEL` ni `STAINLESS_STEEL_RECYCLED` esperando un resultado calculado; si se usan, el impacto debe quedar sin calcular. Coordinar con los squads de Backend & Cloud (#11) y de datos de demo (#10).

## Cómo se cierran estos faltantes

Un nuevo material, distancia o línea base solo puede publicarse en un **nuevo set versionado** cuando cumpla:
1. `source_name` y `source_year` registrados.
2. **Licencia confirmada** (redistribuible o con condiciones documentadas).
3. Unidad declarada y, si aplica, la transformación anotada en `notes`.
