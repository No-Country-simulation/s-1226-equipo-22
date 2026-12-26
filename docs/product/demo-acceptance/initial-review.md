# Revisión inicial de la demo

## Referencias documentales

- `develop`: `f97f0c9a97e5f0b736563c1f5500ae72c5bfa30d`, consultado el 26 de diciembre de 2026.
- Architecture 1.6 §0.3 y §17.1 define México y MXN para la demo.
- `docs/product/calculation-examples.md` y `docs/product/missing-data.md`
  documentan el set 2026.1, sus límites y los datos sintéticos.
- El ejemplo C documenta 0.29053089 kg CO2e antes del redondeo,
  0.291 almacenados y 0.29 en pantalla. La referencia es 0.513 y
  el ahorro calculado es 0.222 kg CO2e.

## Dependencias consultadas

Estado de GitHub al 26 de diciembre de 2026. Los commits siguientes son
las cabeceras de los PR consultados. Un PR abierto no acredita integración.

| Issue | PR | Commit | Estado |
| --- | --- | --- | --- |
| #8 | [38](https://github.com/No-Country-simulation/s-1226-equipo-22/pull/38) | `f1f1d70` | Abierto |
| #10 | [39](https://github.com/No-Country-simulation/s-1226-equipo-22/pull/39) | `e706d24` | Abierto |
| #9 | [40](https://github.com/No-Country-simulation/s-1226-equipo-22/pull/40) | `7fa1a9a` | Abierto |
| #17 | [42](https://github.com/No-Country-simulation/s-1226-equipo-22/pull/42) | `5da17a8` | Abierto |
| #28 | [43](https://github.com/No-Country-simulation/s-1226-equipo-22/pull/43) | `f678f79` | Abierto |

Antes de la sesión, comprobar los estados y registrar los commits realmente
desplegados. El issue #30 también depende de #4, #5, #6, #7, #11, #12, #13,
#15, #16, #18, #19, #20, #22, #24, #27, #29 y #31. Confirmar con cada
responsable la disponibilidad de su parte del recorrido.

## Verificaciones pendientes

- Cargar esquema, datos ambientales y catálogo en una base de prueba.
- Confirmar publicación de impacto, cotización, reserva, pago y sincronización.
- Confirmar configuración de prueba de identidad, pagos y agente sin registrar secretos.
- Ejecutar los casos de interfaz, privacidad, seguridad, accesibilidad y rendimiento.
- Registrar evidencias y decisiones en la matriz durante la sesión.

La lectura documental no acredita ejecución de la demo. No se ejecutaron
servicios externos, pagos, cargas de base de datos ni mediciones de rendimiento
como parte de esta revisión. Todos los casos operativos permanecen pendientes.
