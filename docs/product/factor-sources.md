# Trazabilidad de factores 2026.1 (issue #5)

Registro **por factor** del indicador de origen, la variante, la unidad original, el valor
original, la conversión aplicada y la región geográfica. Complementa a
[environmental-factors-2026.1.md](environmental-factors-2026.1.md) §8.

> El esquema `emission_factors` (`V1__baseline_schema.sql`) no admite columnas de región,
> fila de origen ni valor original. Por eso esta información **no** se agrega como columnas
> al CSV/JSON; se documenta aquí y se resume en el campo `notes` de cada factor.

## Cómo leer esta tabla

- **Indicador de origen:** nombre exacto del indicador/actividad en la publicación.
- **Variante:** `Primary` (virgen/primaria) o `Closed-loop` (reciclada).
- **Unidad original / Valor original:** tal como se publica.
- **Conversión:** transformación aplicada para llegar a `value` del set.
- **Región:** ámbito geográfico del dato de origen.

## Materiales y embalaje — DEFRA/DESNZ GHG Conversion Factors 2026

Publicación: *Material use* (Reino Unido). Unidad publicada `kg CO2e/tonne`.
Conversión común: `÷ 1000` → `kg CO2e/kg` (redondeo a 6 decimales).
Región: **Reino Unido (UK)**.

| `code` | Indicador de origen | Variante | Unidad orig. | Valor orig. | Región |
| --- | --- | --- | --- | --- | --- |
| `HDPE_VIRGIN` | HDPE (High density polyethylene) | Primary | kg CO2e/tonne | 3092.893 | UK |
| `HDPE_RECYCLED` | HDPE (High density polyethylene) | Closed-loop | kg CO2e/tonne | 1768.472 | UK |
| `PET_VIRGIN` | PET (Polyethylene terephthalate) | Primary | kg CO2e/tonne | 3861.583 | UK |
| `PET_RECYCLED` | PET (Polyethylene terephthalate) | Closed-loop | kg CO2e/tonne | 2211.583 | UK |
| `PP_VIRGIN` | PP (Polypropylene) | Primary | kg CO2e/tonne | 2575.253 | UK |
| `PP_RECYCLED` | PP (Polypropylene) | Closed-loop | kg CO2e/tonne | 1310.253 | UK |
| `PLASTIC_MIX_VIRGIN` | Plastics (average) | Primary | kg CO2e/tonne | 3170.507 | UK |
| `PLASTIC_MIX_RECYCLED` | Plastics (average) | Closed-loop | kg CO2e/tonne | 1573.067 | UK |
| `FILM_MIX_VIRGIN` | Film (average) | Primary | kg CO2e/tonne | 2914.946 | UK |
| `FILM_MIX_RECYCLED` | Film (average) | Closed-loop | kg CO2e/tonne | 1101.247 | UK |
| `GLASS_CONTAINER_VIRGIN` | Glass (container, Other) | Primary | kg CO2e/tonne | 1402.767 | UK |
| `GLASS_CONTAINER_RECYCLED` | Glass (container) | Closed-loop | kg CO2e/tonne | 823.190 | UK |
| `PAPER_MIXED_VIRGIN` | Paper and board (mixed) | Primary | kg CO2e/tonne | 1287.017 | UK |
| `PAPER_MIXED_RECYCLED` | Paper and board (mixed) | Closed-loop | kg CO2e/tonne | 1067.288 | UK |
| `CARDBOARD_VIRGIN` | Board | Primary | kg CO2e/tonne | 1198.239 | UK |
| `CARDBOARD_RECYCLED` | Board | Closed-loop | kg CO2e/tonne | 1096.628 | UK |

## Materiales — European Aluminium EPR 2024 V2.0

Publicación: *Environmental Profile Report 2024 V2.0*, consumo europeo. Unidad `kg CO2e/kg`.
Sin conversión de unidad. Región: **Unión Europea (EU)**.

| `code` | Indicador de origen | Variante | Unidad orig. | Valor orig. | Frontera | Región |
| --- | --- | --- | --- | --- | --- | --- |
| `ALUMINIUM_PRIMARY` | Aluminium, EU consumption mix | Primary | kg CO2e/kg | 10.100000 | cradle-to-gate | EU |
| `ALUMINIUM_RECYCLED` | Aluminium (remelting) | Recycled | kg CO2e/kg | 0.260000 | gate-to-gate | EU |

### Fronteras, asignación y comparabilidad

Los dos factores **no comparten la misma frontera del ciclo de vida**, por lo que no son directamente intercambiables ni comparables sin explicitar la diferencia:

1. **Frontera de cada factor.**
   - `ALUMINIUM_PRIMARY` = **cradle-to-gate**: cubre desde la extracción de bauxita y producción de alúmina hasta el lingote de aluminio primario puesto en el mercado europeo (*consumption mix*, que incluye importaciones).
   - `ALUMINIUM_RECYCLED` = **gate-to-gate**: cubre únicamente el **remelting**, es decir, desde la chatarra de aluminio en la puerta de la planta hasta el lingote reciclado. No incluye recolección, clasificación ni acondicionamiento previo de la chatarra.

2. **Tratamiento de la chatarra como materia prima.** En el remelting, la chatarra entra como insumo con carga ambiental **cero** (enfoque de residuo). Las cargas de obtener esa chatarra (recolección, separación, transporte) quedan **fuera** del factor.

3. **Regla de asignación: cut-off.** Los impactos de la producción primaria previa (minería, alúmina, electrólisis) **no** se asignan al aluminio reciclado; se truncan en la frontera. Precisamente por eso el valor reciclado (0.26) es tan bajo frente al primario (10.1).

4. **Procesos excluidos.** Quedan fuera del factor reciclado: recolección y logística de chatarra, clasificación/separación, y cualquier etapa posterior al lingote (semi-fabricación: laminado, extrusión, etc.).

5. **Limitación de comparabilidad.** Restar o comparar `ALUMINIUM_RECYCLED` contra `ALUMINIUM_PRIMARY` mezcla alcances distintos (gate-to-gate vs cradle-to-gate). Una comparación de "beneficio del reciclaje" sería metodológicamente incorrecta con estos valores tal como están. Este set los usa **solo** como factores de entrada para `E_materiales` de la fórmula §9.2, por unidad de masa, no para calcular ahorro entre variantes.

### Evidencia de licencia

- **Editor:** European Aluminium (Bruselas), *Environmental Profile Report 2024 V2.0*.
- **Acceso:** Executive Summary público en `https://european-aluminium.eu/wp-content/uploads/2025/07/Environmental-Profile-Report_2024-V20.pdf`; informe completo tras registro.
- **Condición declarada:** uso libre con **atribución**; el editor **no** publica una licencia abierta (tipo OGL/CC). No hay declaración explícita que autorice redistribuir los datos en un repositorio.
- **Decisión del set:** se conservan los factores con la condición documentada y se registra la atribución. Si una revisión determina que la redistribución no está permitida, ambos se retiran y sus líneas base se recalculan.

## Transporte — DEFRA/DESNZ GHG Conversion Factors 2026

Publicación: *Freighting goods*. Unidad publicada `g CO2e/t-km`.
Conversión común: `÷ 1000` → `kg CO2e/t-km`. Frontera **WTW** (TTW + WTT).
Región: **Reino Unido (UK)** salvo indicación.

| `code` | Indicador de origen | Unidad orig. | Valor orig. | Región |
| --- | --- | --- | --- | --- |
| `ROAD` | Freighting goods, HGV (average laden) | g CO2e/t-km | 97.490 | UK |
| `RAIL` | Freighting goods, rail freight | g CO2e/t-km | 32.740 | UK |
| `SEA` | Freighting goods, container ship (average) | g CO2e/t-km | 19.770 | UK / international |
| `AIR` | Freighting goods, air freight (international, non-UK, without radiative forcing) | g CO2e/t-km | 666.460 | international |

## Distancias — escenario sintético

| Ruta | Modo | Distancia | Origen del dato |
| --- | --- | --- | --- |
| `MX → MX` | `ROAD` | 1000.00 km | Escenario sintético de demo (no es ruta real). Justificación en `missing-data.md`. |

## Factores sin trazabilidad (retirados del set)

| `code` previo | Estado | Motivo |
| --- | --- | --- |
| `STAINLESS_STEEL` | Faltante | Sin factor genérico trazable; el valor previo (6.883) no fue reproducible en las publicaciones de ÖKOBAUDAT. Ver `missing-data.md`. |

## Cómo se cierra un factor nuevo

1. `source_name` y `source_year` registrados.
2. **Licencia confirmada** (redistribuible o con condiciones documentadas).
3. Unidad declarada y transformación anotada.
4. **Fila/indicador exacto, variante, unidad original, valor original y región** documentados en esta tabla.
