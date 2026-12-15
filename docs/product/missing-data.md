# Datos faltantes (set 2026.1)

Registro de los datos **no incluidos por no disponer de factor con licencia confirmada**. No se inventa ninguna cifra: lo que falta se declara como faltante.

## Materiales sin factor verificado

| Material | Estado | Motivo |
| --- | --- | --- |
| Algodón (fibra) | Faltante | No aparece en DEFRA 2026 "Material use" ni en una fuente equivalente de licencia confirmada. |
| Yute | Faltante | Sin factor de material-use verificado. |
| Bambú | Faltante | Solo aparece en conjuntos agroalimentarios o de uso no redistribuible; sin factor publicable. |
| Acero inoxidable reciclado (`STAINLESS_STEEL_RECYCLED`, §6.1) | Parcial | Solo existe el módulo `A1-A3` de "acero inoxidable" (ÖKOBAUDAT 2024-I, 6.883 kg CO2e/kg). No hay variante reciclada verificada. El set usa `STAINLESS_STEEL` como aproximación documentada. |

## Fuentes evaluadas y descartadas

| Fuente | Motivo de descarte |
| --- | --- |
| worldsteel (Life Cycle Inventory) | Licencia **no redistribuible**; impide publicar y reproducir las cifras en el repositorio. |
| Isotipo/generadores no oficiales | Sin trazabilidad ni licencia confirmada. |

## Distancias

- `country_distances` contiene **solo** la ruta doméstica `MX → MX` en modo `ROAD`. Los modos `SEA`, `AIR` y `RAIL` domésticos no aplican al alcance de un único país.
- La distancia es una **aproximación representativa** de demo, no una ruta real (§9.2).

## Líneas base

- Son **productos de referencia** calculados por el equipo, no promedios de mercado. Por eso se marcan con calidad `ESTIMATED`.
- Las categorías con dependencia de fibras naturales (p. ej. textil de algodón) no pueden modelarse hasta tener un factor verificado; la categoría `textiles-hogar` se cubre con `PET_RECYCLED`.

## Cómo se cierran estos faltantes

Un nuevo material, distancia o línea base solo puede publicarse en un **nuevo set versionado** cuando cumpla:
1. `source_name` y `source_year` registrados.
2. **Licencia confirmada** (redistribuible o con condiciones documentadas).
3. Unidad declarada y, si aplica, la transformación anotada en `notes`.
