# Impacto ambiental (#11)

ImpactService concentra el cálculo y la escritura de product_impact. El resultado se calcula por unidad y país habilitado con el conjunto activo. Los insumos se leen de products y product_materials. Se requieren masas positivas, origen, modo y distancia, además de factores con unidades y fuente válidas. Si faltan datos se devuelve un error y no se guarda una cifra.

La vista previa usa GET /api/v1/brand/products/{id}/impact-preview?country=MX. La publicación explícita usa POST /api/v1/brand/products/{id}/impact?country=MX. La respuesta incluye calidad, metodología, fuentes y versión. Para integrar la publicación del producto, llamar a ImpactService.publish dentro de la transacción de publicación.

POST /api/v1/admin/emission-factor-sets/{version}/activate activa el conjunto y recalcula en una transacción. POST /api/v1/admin/impact/recalculate recalcula con el conjunto activo. Los pedidos y sus líneas permanecen como snapshots. Si un producto no tiene insumos suficientes, la operación falla y revierte la transacción.

GET /api/v1/me/impact agrega pedidos pagados por mes UTC. GET /api/v1/brand/metrics?brand_id={id} agrega las líneas pagadas de la marca. Las cifras ausentes se conservan como ausentes en los promedios. Las fórmulas y límites de representatividad están en ARCHITECTURE.md §9 y docs/product/environmental-factors-2026.1.md.
