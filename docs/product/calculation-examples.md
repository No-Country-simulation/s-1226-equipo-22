# Ejemplos de cálculo (set 2026.1)

Reproducen `ARCHITECTURE.md` §9.2 **sin cambiar las fórmulas**. El cálculo usa 3 decimales (`HALF_UP`); la presentación usa 2.
Los valores intermedios se muestran con precisión completa para permitir la comprobación.

Datos usados (de `emission-factors-2026.1.csv`):

| Código | Factor | Unidad |
| --- | --- | --- |
| `PP_VIRGIN` | 2.575253 | kg CO2e/kg |
| `PP_RECYCLED` | 1.310253 | kg CO2e/kg |
| `PET_RECYCLED` | 2.211583 | kg CO2e/kg |
| `GLASS_CONTAINER_VIRGIN` | 1.402767 | kg CO2e/kg |
| `CARDBOARD_VIRGIN` | 1.198239 | kg CO2e/kg |
| `ROAD` | 0.097490 | kg CO2e/t-km |

Distancia: `country_distances` → `MX → MX`, `ROAD` = 1000.00 km.

## Ejemplo A — Producto de referencia de `botellas-termos` (calidad `ESTIMATED`)

Entrada: destino `MX`, `transport_mode = ROAD`.
- materiales: `PP_RECYCLED` 0.280 kg, `PP_VIRGIN` 0.030 kg
- embalaje: `CARDBOARD_VIRGIN` 0.030 kg

```text
E_materiales = (0.280 × 1.310253) + (0.030 × 2.575253)
             = 0.36687084 + 0.07725759 = 0.44412843   [kg CO2e]
E_empaque    = 0.030 × 1.198239 = 0.03594717          [kg CO2e]
masa_total   = 0.280 + 0.030 + 0.030 = 0.340          [kg]
E_transporte = (0.340 / 1000) × 1000.00 × 0.097490 = 0.0331466   [kg CO2e]
E_total      = 0.44412843 + 0.03594717 + 0.0331466 = 0.5132222
             → 0.513 (3 decimales) → "0.51" (presentación)
```

Nivel: `r = 0.513 / 0.513 = 1.00` → `MEDIUM_IMPACT` (porque `0.75 < r ≤ 1.25`).

## Ejemplo B — Huella declarada por la marca (calidad `DECLARED`)

`declared_footprint_kg_co2e = 1.500`; mismos materiales y embalaje que A.

```text
masa_total   = 0.280 + 0.030 + 0.030 = 0.340    [kg]
E_transporte = (0.340 / 1000) × 1000.00 × 0.097490 = 0.033147   [kg CO2e]
E_total      = 1.500 + 0.033147 = 1.533147
             → 1.533 (3 decimales) → "1.53" (presentación)
```

El declarado **reemplaza** materiales y embalaje; solo se suma el transporte (§9.2).

## Ejemplo C — Ficha de `ARCHITECTURE.md` §6.1 (no es la línea base)

Producto de catálogo distinto del producto de referencia de `botellas-termos` (ejemplo A, `E_total` 0.513). Destino `MX`, `transport_mode = ROAD`, distancia 1000.00 km.

- materiales (`is_packaging = false`): `PP_RECYCLED` 0.150 kg, `PP_VIRGIN` 0.020 kg
- embalaje (`is_packaging = true`): `CARDBOARD_VIRGIN` 0.020 kg

```text
E_materiales = (0.150 × 1.310253) + (0.020 × 2.575253)
             = 0.19653795 + 0.05150506 = 0.24804301   [kg CO2e]
E_empaque    = 0.020 × 1.198239 = 0.02396478          [kg CO2e]
masa_total   = 0.150 + 0.020 + 0.020 = 0.190          [kg]
E_transporte = (0.190 / 1000) × 1000.00 × 0.097490 = 0.0185231   [kg CO2e]
E_total      = 0.24804301 + 0.02396478 + 0.0185231 = 0.29053089
             → 0.291 (3 decimales) → "0.29" (presentación)
```

Desglose guardado a 3 decimales y mostrado a 2 (`HALF_UP`): materiales `0.248` → `"0.25"`, embalaje `0.024` → `"0.02"`, transporte `0.019` → `"0.02"`. La suma de las cifras de presentación coincide con `"0.29"`.

Frente a la línea base `0.513`: ahorro `0.513 − 0.291 = 0.222` → `"0.22"`. `r = 0.291 / 0.513 ≈ 0.57` → `LOW_IMPACT` (`r ≤ 0.75`). Con cantidad 2: huella `0.582` → `"0.58"` y ahorro `0.444` → `"0.44"` (`ARCHITECTURE.md` §6.2).

## Casos de las líneas base por categoría

Cada línea base es la `E_total` de un producto de referencia de la categoría, con este mismo set y país `MX`. La descripción, unidad funcional y condición de comparabilidad de cada producto de referencia están en `environmental-factors-2026.1.md` §9.1; la comparación de impacto solo es válida entre productos **funcionalmente comparables**.

| Categoría | Materiales | Embalaje | masa_total (kg) | E_materiales | E_empaque | E_transporte | E_total (3 dec) |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `botellas-termos` | `PP_RECYCLED` 0.280 + `PP_VIRGIN` 0.030 | `CARDBOARD_VIRGIN` 0.030 | 0.340 | 0.444128 | 0.035947 | 0.033147 | 0.513 |
| `bolsas-reutilizables` | `PP_RECYCLED` 0.080 | — | 0.080 | 0.104820 | 0.000000 | 0.007799 | 0.113 |
| `textiles-hogar` | `PET_RECYCLED` 0.900 | `CARDBOARD_VIRGIN` 0.050 | 0.950 | 1.990425 | 0.059912 | 0.092616 | 2.143 |
| `cuidado-personal` | `GLASS_CONTAINER_VIRGIN` 0.180 + `PP_RECYCLED` 0.012 | `CARDBOARD_VIRGIN` 0.030 | 0.222 | 0.268221 | 0.035947 | 0.021643 | 0.326 |
| `cocina-sostenible` | `GLASS_CONTAINER_VIRGIN` 0.350 + `PP_VIRGIN` 0.060 | `CARDBOARD_VIRGIN` 0.120 | 0.530 | 0.645484 | 0.143789 | 0.051670 | 0.841 |

Notas:
- Los `E_*` intermedios se muestran redondeados a 6 decimales solo para lectura; el redondeo a 3 decimales se aplica al `E_total`.
- Todos los `E_total` son estrictamente mayores que cero, como exige el esquema (`CHECK (footprint_kg_co2e > 0)`).
- Al ser productos de referencia y no promedios de mercado, la calidad de la línea base es `ESTIMATED`.
- Los productos de referencia de `botellas-termos` y `cocina-sostenible` se **redefinieron sin acero inoxidable** (`STAINLESS_STEEL` se retiró por falta de factor trazable; ver `missing-data.md`), sustituyendo ese insumo por materiales con factor verificado. Los `E_total` no incluyen ningún resultado atribuible a "acero reciclado".
- Los productos de referencia de `botellas-termos` y `cuidado-personal` se **redefinieron sin aluminio** (`ALUMINIUM_PRIMARY`/`ALUMINIUM_RECYCLED` se retiraron por licencia no verificable; ver `missing-data.md`), sustituyendo ese insumo por `PP_RECYCLED` (factor verificado). Los `E_total` no incluyen ningún resultado atribuible a aluminio.
