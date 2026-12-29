# Impacto ambiental (#11)

ImpactService concentra el cálculo y la escritura de product_impact. El resultado se calcula por unidad y país habilitado con el conjunto activo. Los insumos se leen de products y product_materials. Se requieren masas positivas, origen, modo y distancia, además de factores con unidades y fuente válidas. Si faltan datos se devuelve un error y no se guarda una cifra.

La vista previa usa GET /api/v1/brand/products/{id}/impact-preview?country=MX. La publicación explícita usa POST /api/v1/brand/products/{id}/impact?country=MX. La respuesta incluye calidad, metodología, fuentes y versión. Para integrar la publicación del catálogo, llamar a `ImpactService.publishIfChanged(id, country)` dentro de la transacción de publicación.

POST /api/v1/admin/emission-factor-sets/{version}/activate activa el conjunto y recalcula en una transacción. POST /api/v1/admin/impact/recalculate recalcula con el conjunto activo. Los pedidos y sus líneas permanecen como snapshots. Si un producto no tiene insumos suficientes, la operación falla y revierte la transacción.

GET /api/v1/me/impact agrega pedidos pagados por mes UTC. GET /api/v1/brand/metrics?brand_id={id} agrega las líneas pagadas de la marca. Las cifras ausentes se conservan como ausentes en los promedios. Las fórmulas y límites de representatividad están en ARCHITECTURE.md §9 y docs/product/environmental-factors-2026.1.md.

Solo se consideran certificaciones verificadas, vigentes y pertenecientes a la marca del producto. Sin línea base de categoría, `baseline_kg_co2e` se devuelve como `null` y el nivel es `UNRATED`, salvo que corresponda `NEUTRAL` por una certificación válida. Los reportes devuelven `null` para el ahorro cuando no hay líneas con línea base y para la huella media de marca cuando no hay huellas disponibles.

Con huella declarada, `declared_footprint_kg_co2e` contiene la cifra de la marca antes del transporte. `kg_materials` y `kg_packaging` son `null` porque no se calculan por separado. El total suma la huella declarada y el transporte. Sin huella declarada, ambos componentes se calculan y el campo declarado es `null`. La migración V2 reclasifica los resultados declarados existentes.

Los endpoints de vista previa y publicación responden HTTP 422 con `COUNTRY_NOT_ENABLED` si el país solicitado no está habilitado.

La publicación y el recálculo administrativo mantienen bloqueos compartidos sobre los conjuntos de factores durante la transacción. La activación adquiere bloqueos exclusivos en el mismo orden y espera a las publicaciones en curso. La publicación del catálogo adquiere primero estos bloqueos y después los del producto.

Al republicar se comparan los insumos ambientales, factores, línea base, umbrales y certificaciones vigentes mediante una firma persistida. Si no cambian, se conserva el resultado y su fecha de cálculo. La migración V3 reconcilia los totales declarados existentes y deja las firmas antiguas pendientes de regeneración.

La publicación bloquea primero los conjuntos de factores y después el producto. La migración V4 hace que las ediciones de materiales y asociaciones de certificaciones adquieran el bloqueo del producto. Las transacciones que editen y publiquen deben adquirir primero los bloqueos de factores.

En el reporte del cliente, cada total y cada valor mensual exige que todos los pedidos pagados del período tengan esa cifra. Si falta alguno, la cifra correspondiente es `null`. Sin pedidos, la huella total es cero y el ahorro es `null`.
