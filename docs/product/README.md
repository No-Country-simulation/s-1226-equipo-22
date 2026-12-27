# Producto — datos ambientales y catálogo demo (issues #5, #9 y #10)

Conjunto versionado **2026.1** de factores ambientales para el único país de demo (**México, ISO 3166-1 alfa-2 `MX`**).

## País de demo

`MX` es el único país de este set y de la demo, con moneda `MXN`; es una decisión del Squad Producto registrada en [environmental-factors-2026.1.md](environmental-factors-2026.1.md) §1.1 y fijada en `ARCHITECTURE.md` v1.6 §0.3/§17.1. La verificación operativa de credenciales de pago, precios y tarifas de envío se registra en #30.

## Entregables

| Archivo | Contenido |
| --- | --- |
| [environmental-factors-2026.1.md](environmental-factors-2026.1.md) | Metodología, frontera, fuentes y licencias confirmadas, transformaciones y trazabilidad. |
| [calculation-examples.md](calculation-examples.md) | Ejemplos numéricos alineados a `ARCHITECTURE.md` §9.2 y a las líneas base. |
| [missing-data.md](missing-data.md) | Datos faltantes identificados sin inventar cifras. |
| [factor-sources.md](factor-sources.md) | Trazabilidad ampliada por factor (indicador, variante, unidad y valor originales, conversión, región). |
| [postgres-validation-2026.1.md](postgres-validation-2026.1.md) | Salidas y códigos de terminación de las cargas repetidas, preexistentes y negativas en PostgreSQL 16. |
| [demo-faq-and-notices.md](demo-faq-and-notices.md) | FAQ de la demo, aviso breve de prototipo (`MX`/`MXN`), fuentes y checklist de Producto (issue #9). |

| Archivo en `test-data/` | Contenido |
| --- | --- |
| `test-data/environmental-factors-2026.1.json` | Paquete versionado completo (set, fuentes, materiales, categorías, factores, distancias, líneas base y `impact_config`). |
| `test-data/materials-catalog.csv` | Catálogo cerrado de materiales. |
| `test-data/categories-catalog.csv` | Catálogo de categorías (`id`, `slug`, `name`, `parent_id`). |
| `test-data/emission-factors-2026.1.csv` | Factores de materiales, embalaje y transporte. |
| `test-data/country-distances.csv` | Distancias (`country_distances`). |
| `test-data/category-baselines-2026.1.csv` | Líneas base por categoría. |
| `test-data/load-and-verify-2026.1.sql` | Procedimiento reproducible de carga (upsert) y verificación de consistencia interna contra PostgreSQL (conteos, FKs y valores esperados). |
| `test-data/validate-2026.1.py` | Validador canónico de correspondencia: lee el JSON, verifica UUIDv7 y compara JSON ↔ CSV ↔ SQL (IDs, códigos, unidades, valores, fuentes y notas). Termina con exit code ≠ 0 ante cualquier discrepancia. |
| `test-data/load-demo-catalog.sql` | Carga idempotente de una marca y seis productos sintéticos con materiales, SKUs, precios MXN, stock, envío e imágenes con texto alternativo. Verifica la carga y no escribe `product_impact`. |
| `test-data/test-demo-catalog.sql` | Prueba de regresión en PostgreSQL con una base vacía y desechable. Verifica recargas con stock agotado, reservas e imágenes adicionales. |
| `test-data/test-demo-catalog-brand-status.sql` | Prueba que una marca preexistente inactiva impide la carga sin modificar sus datos. |
| `test-data/demo-faq-and-notices.json` | Paquete estructurado de FAQ y avisos de prototipo para la demo (`MX`/`MXN`, issue #9). |
| `test-data/load-demo-faq.sql` | Carga idempotente (upsert) y verificación de las FAQ de demo en `faq_entries` (issue #9). |
| `test-data/validate-demo-faq.py` | Validador de correspondencia JSON ↔ SQL, UUIDv7 y reglas anti-greenwashing/alcance del issue #9. |

## Carga reproducible del demo

En una base inicializada con `backend/src/main/resources/db/migration/V1__baseline_schema.sql`, ejecutar primero `test-data/load-and-verify-2026.1.sql` y después `test-data/load-demo-catalog.sql`. La segunda carga usa las categorías y materiales del set `2026.1` y falla con una excepción explícita si falta alguno de sus prerrequisitos. Los productos nuevos quedan en `DRAFT`.

El catálogo es sintético y está limitado a `MX`/`MXN`. La botella Agua Viva conserva los principales datos comerciales y materiales del ejemplo de `ARCHITECTURE.md` §6.1 y utiliza las referencias del conjunto ambiental `2026.1`; no reproduce todos los campos de presentación de ese ejemplo. Los otros productos se alinean con materiales y categorías documentados; el producto textil señala el uso de PET reciclado como proxy. Los `file_path` son rutas de demostración, no credenciales ni referencias a documentos privados. Cada imagen incluye texto alternativo. En recargas, la carga conserva el stock existente para no restaurar inventario ya vendido o reservado. El endpoint público debe exponer productos `ACTIVE`; la carga no añade operaciones de edición de marca ni endpoints.

Los registros de `product_materials` son **insumos**. No se precargan cifras en `product_impact`: el cálculo y su publicación corresponden exclusivamente a `ImpactService` del issue #11.

Después de cargar el SQL, ejecutar el backend contra la misma base con Java 25 y las variables de conexión configuradas. Desde `backend`, empaquetar con `./mvnw package -DskipTests` y ejecutar

```sh
java -jar target/backend-0.1.0-SNAPSHOT.jar --server.port=0 --ecoshop.demo.country=MX --ecoshop.demo.currency=MXN --ecoshop.demo.publish-catalog=true
```

La opción explícita publica los seis productos de Agua Viva en una sola transacción. Se comprueban imagen, SKU, precio y envío; `ImpactService` calcula y guarda el impacto antes del cambio a `ACTIVE`. Si falla cualquier cálculo, se revierte la publicación completa. Una repetición conserva los resultados ya publicados. El arranque normal no ejecuta esta operación. Detener el proceso tras el mensaje «Catálogo demo publicado correctamente».

La prueba `DemoCatalogPublicationIntegrationTest` verifica la carga real, el rechazo y la reversión ante un origen sin distancia, la publicación de los seis productos y la repetición sin modificar impactos.

Para ejecutar la regresión, usar `psql -v ON_ERROR_STOP=1 -f test-data/test-demo-catalog.sql` con la conexión configurada hacia una base vacía y desechable. El script inicializa el esquema y carga los datos de prueba.

Ejecutar `psql -v ON_ERROR_STOP=1 -f test-data/test-demo-catalog-brand-status.sql` en otra base vacía y desechable para comprobar el rechazo de una marca inactiva. La prueba provoca errores de SQL esperados y verifica la reversión al finalizar.

La carga inserta registros faltantes y conserva los existentes ante conflictos. Si los datos existentes dejan de cumplir las condiciones del fixture, la validación informa el problema y revierte esa carga. No restablece precios, descripciones, inventario ni metadatos editados.

Las rutas `demo-catalog` son referencias sintéticas y no acreditan archivos disponibles en ImageKit. Antes de la demo se debe comprobar la entrega de las imágenes utilizadas con el endpoint configurado. El panel permitirá registrar imágenes existentes o subir las elegidas por la marca y publicar el producto desde la aplicación.

## Reglas

- No se cambia ninguna fórmula de `ARCHITECTURE.md` §9.2.
- Cada factor registra **unidad, año, fuente y licencia confirmada**, y su **trazabilidad por factor** (indicador de origen, variante, unidad y valor originales, conversión y región) en [factor-sources.md](factor-sources.md).
- Los datos faltantes no se inventan: se documentan en [missing-data.md](missing-data.md).
