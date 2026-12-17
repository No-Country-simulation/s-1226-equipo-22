# Validación PostgreSQL del set 2026.1

Ejecución de validación en PostgreSQL 16 (`postgres:16-alpine`) el 16 de diciembre de 2026, con el esquema `V1__baseline_schema.sql` y el archivo definitivo `test-data/load-and-verify-2026.1.sql`.

## Resultados

| Escenario | Resultado | Código de salida |
| --- | --- | ---: |
| Esquema limpio, primera carga | 16 materiales, 20 factores, 1 distancia, 2 configuraciones, 5 líneas base, 5 categorías y 1 set activo. Pasaron las aserciones de integridad y correspondencia. | 0 |
| Esquema limpio, segunda carga consecutiva | Mismos conteos y aserciones; no se duplicaron filas. | 0 |
| Datos preexistentes con claves naturales coincidentes y UUID distintos | La carga pasó para las siete tablas con UPSERT. Se conservaron sus UUID existentes; las líneas base apuntaron a las categorías existentes por `slug`. | 0 |
| Registros ajenos (`categories.unrelated-category`, `materials.UNRELATED`) | Ambos conservaron su fila durante la carga. | 0 |
| Prueba negativa: cambiar `HDPE_VIRGIN` de `3.092893` a `3.092894` solo en el SQL | El validador reportó la diferencia JSON↔SQL. | 1 (esperado) |
| Prueba negativa: cambiar `HDPE_VIRGIN` a `HDPE_CHANGED` solo en el SQL | El validador reportó la diferencia JSON↔SQL. | 1 (esperado) |

El escenario preexistente también confirmó IDs efectivos distintos a los del paquete para `emission_factor_sets`, `categories`, `materials`, `emission_factors`, `country_distances`, `impact_config` y `category_baselines`; cada identidad existente se preservó por clave natural. La regla del SQL de retirar otros sets `ACTIVE` se aplica intencionalmente para cumplir el índice único de set activo.

La prueba inicial detectó que los IDs entonces presentes en el paquete no eran UUID válidos. Se corrigieron al formato UUIDv7 (`8-4-4-4-12`), con versión 7, variante RFC y timestamp `01a27c261400` (2026-12-16T00:00:00Z). El validador ahora verifica ese contrato antes de comparar artefactos.

## Repetir la validación

1. Crear una base PostgreSQL 16 limpia y aplicar `backend/src/main/resources/db/migration/V1__baseline_schema.sql`.
2. Ejecutar dos veces consecutivas:

   ```sh
   psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f test-data/load-and-verify-2026.1.sql
   ```

3. Ejecutar `python test-data/validate-2026.1.py` para verificar JSON↔CSV↔SQL. Las alteraciones negativas de esta validación se hicieron temporalmente y se restauraron; no forman parte de los artefactos.
