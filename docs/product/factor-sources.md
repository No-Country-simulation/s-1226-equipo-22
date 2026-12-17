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

## Materiales — aluminio retirado (European Aluminium EPR 2024 V2.0)

Los factores `ALUMINIUM_PRIMARY` y `ALUMINIUM_RECYCLED` se **retiraron** del set. El editor (European Aluminium) no publica una licencia abierta ni autoriza explícitamente la redistribución en un repositorio; el issue #5 exige licencia confirmada y no hay evidencia verificable de reutilización. Detalle en `missing-data.md`.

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
| `ALUMINIUM_PRIMARY`, `ALUMINIUM_RECYCLED` | Retirado por licencia | European Aluminium EPR 2024 V2.0 sin autorización explícita de redistribución; sin evidencia verificable de reutilización. Ver `missing-data.md`. |

## Edición oficial consultada

La tabla anterior identifica cada indicador, variante, unidad y valor originales; junto con la
conversión y región, esa trazabilidad satisface el alcance del issue #5. Para reproducir la
consulta se usó el archivo oficial **“Conversion factors 2026: flat file (for automatic
processing only) - updated July 2026”**, hoja `Factors by Category`, publicado por DESNZ el 11 de
junio de 2026 y actualizado el 31 de julio de 2026 para corregir valores inicialmente publicados
como cero. El archivo se descarga desde la [publicación oficial](https://www.gov.uk/government/publications/greenhouse-gas-reporting-conversion-factors-2026)
([XLSX revisado](https://assets.publishing.service.gov.uk/media/6a6c9748862aaf18d9c62ac9/ghg-conversion-factors-2026-flat-format-revised.xlsx)).

SHA-256 del archivo revisado consultado: `A9A455AB396DAE226D510C7BE6233748416D490C41A5D20F3DC7A0C45FEECD5E`.
La publicación no expone coordenadas de celda en su página de descarga; por eso se conserva la
identificación por indicador de origen en vez de inventar números de fila. Un cruce por ID interno
de fila y columna del XLSX puede añadirse en una versión futura para facilitar auditorías
célula-a-célula, pero no es un dato faltante para la aceptación ni bloquea este set.

## Cómo se cierra un factor nuevo

1. `source_name` y `source_year` registrados.
2. **Licencia confirmada** (redistribuible o con condiciones documentadas).
3. Unidad declarada y transformación anotada.
4. **Indicador exacto, variante, unidad original, valor original y región** documentados en esta tabla.
5. Publicación consultada identificable; registrar coordenadas de celda cuando la fuente las haga estables y fácilmente localizables.


## Atribución y licencia

Contains public sector information licensed under the Open Government Licence v3.0.

Source: UK Government GHG Conversion Factors 2026, Department for Energy Security and Net Zero (DESNZ). © Crown copyright 2026.

Adapted values: converted from the original published units as documented in this repository.

Licence: https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/
