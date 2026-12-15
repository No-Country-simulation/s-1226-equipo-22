# Ejemplos de cálculo (set 2026.1)

Reproducen `ARCHITECTURE.md` §9.2 **sin cambiar las fórmulas**. El cálculo usa 3 decimales (`HALF_UP`); la presentación usa 2.
Los valores intermedios se muestran con precisión completa para permitir la comprobación.

Datos usados (de `emission-factors-2026.1.csv`):

| Código | Factor | Unidad |
| --- | --- | --- |
| `STAINLESS_STEEL` | 6.883000 | kg CO2e/kg |
| `PP_VIRGIN` | 2.575253 | kg CO2e/kg |
| `PP_RECYCLED` | 1.310253 | kg CO2e/kg |
| `PET_RECYCLED` | 2.211583 | kg CO2e/kg |
| `GLASS_CONTAINER_VIRGIN` | 1.402767 | kg CO2e/kg |
| `ALUMINIUM_RECYCLED` | 0.260000 | kg CO2e/kg |
| `CARDBOARD_VIRGIN` | 1.198239 | kg CO2e/kg |
| `ROAD` | 0.097490 | kg CO2e/t-km |

Distancia: `country_distances` → `MX → MX`, `ROAD` = 1000.00 km.

## Ejemplo A — Botella térmica (calidad `ESTIMATED`)

Entrada: destino `MX`, `transport_mode = ROAD`.
- materiales: `STAINLESS_STEEL` 0.280 kg, `PP_VIRGIN` 0.030 kg
- embalaje: `CARDBOARD_VIRGIN` 0.030 kg

```text
E_materiales = (0.280 × 6.883000) + (0.030 × 2.575253)
             = 1.927240 + 0.077258 = 2.004498   [kg CO2e]
E_empaque    = 0.030 × 1.198239 = 0.035947      [kg CO2e]
masa_total   = 0.280 + 0.030 + 0.030 = 0.340    [kg]
E_transporte = (0.340 / 1000) × 1000.00 × 0.097490 = 0.033147   [kg CO2e]
E_total      = 2.004498 + 0.035947 + 0.033147 = 2.073591
             → 2.074 (3 decimales) → "2.07" (presentación)
```

Nivel: `r = 2.074 / 2.074 = 1.00` → `MEDIUM_IMPACT` (porque `0.75 < r ≤ 1.25`).

## Ejemplo B — Huella declarada por la marca (calidad `DECLARED`)

`declared_footprint_kg_co2e = 1.500`; mismos materiales y embalaje que A.

```text
masa_total   = 0.280 + 0.030 + 0.030 = 0.340    [kg]
E_transporte = (0.340 / 1000) × 1000.00 × 0.097490 = 0.033147   [kg CO2e]
E_total      = 1.500 + 0.033147 = 1.533147
             → 1.533 (3 decimales) → "1.53" (presentación)
```

El declarado **reemplaza** materiales y embalaje; solo se suma el transporte (§9.2).

## Casos de las líneas base por categoría

Cada línea base es la `E_total` de un producto de referencia de la categoría, con este mismo set y país `MX`.

| Categoría | Materiales | Embalaje | masa_total (kg) | E_materiales | E_empaque | E_transporte | E_total (3 dec) |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `botellas-termos` | `STAINLESS_STEEL` 0.280 + `PP_VIRGIN` 0.030 | `CARDBOARD_VIRGIN` 0.030 | 0.340 | 2.004498 | 0.035947 | 0.033147 | 2.074 |
| `bolsas-reutilizables` | `PP_RECYCLED` 0.080 | — | 0.080 | 0.104820 | 0.000000 | 0.007799 | 0.113 |
| `textiles-hogar` | `PET_RECYCLED` 0.900 | `CARDBOARD_VIRGIN` 0.050 | 0.950 | 1.990425 | 0.059912 | 0.092616 | 2.143 |
| `cuidado-personal` | `GLASS_CONTAINER_VIRGIN` 0.180 + `ALUMINIUM_RECYCLED` 0.012 | `CARDBOARD_VIRGIN` 0.030 | 0.222 | 0.255618 | 0.035947 | 0.021643 | 0.313 |
| `cocina-sostenible` | `STAINLESS_STEEL` 0.350 + `PP_VIRGIN` 0.060 | `CARDBOARD_VIRGIN` 0.120 | 0.530 | 2.563565 | 0.143789 | 0.051670 | 2.759 |

Notas:
- Los `E_*` intermedios se muestran redondeados a 6 decimales solo para lectura; el redondeo a 3 decimales se aplica al `E_total`.
- Todos los `E_total` son estrictamente mayores que cero, como exige el esquema (`CHECK (footprint_kg_co2e > 0)`).
- Al ser productos de referencia y no promedios de mercado, la calidad de la línea base es `ESTIMATED`.
