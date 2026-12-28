# API pública de catálogo

Las rutas se publican bajo `/api/v1`. El país omitido usa el configurado para la demo. Un país distinto devuelve `422 COUNTRY_NOT_ENABLED`.

| Ruta GET | Resultado |
| --- | --- |
| `/catalog/products` | Página de productos activos con precio para el país |
| `/catalog/products/{slug}` | Ficha del producto |
| `/catalog/products/{slug}/alternatives` | Hasta tres productos de la misma categoría con menor huella y stock disponible |
| `/catalog/filters` | Categorías, códigos de materiales, orígenes, marcas y niveles disponibles |
| `/catalog/prices` | Precios y existencias actuales para los UUID de `ids` |
| `/brands/{slug}` | Perfil de una marca activa |

El listado acepta `country`, `category` (slug), `material` (código), `origin` (dos letras), `brand` (slug), `impact_level`, `q`, `sort`, `page` y `page_size`. La página comienza en cero, su tamaño predeterminado es 24 y el máximo es 48. Los órdenes disponibles son `name_asc`, `price_asc`, `price_desc` e `impact_asc`. La búsqueda de texto admite hasta 100 caracteres.

En precios, `ids` admite hasta 50 UUID distintos separados por comas. La respuesta incluye únicamente SKUs activos con precio para el país. Los importes se expresan como cadenas decimales y la disponibilidad descuenta las reservas. Los productos sin impacto publicado no generan alternativas.

Los errores usan el sobre común de la API. Los filtros inválidos devuelven `400 INVALID_REQUEST`. Un producto o marca inexistente devuelve `404 PRODUCT_NOT_FOUND` o `404 BRAND_NOT_FOUND`.

## Validación local

Desde `backend/` con JDK 25, ejecutar `.\mvnw.cmd "-Dtest=CatalogServiceTest,CatalogRepositoryIntegrationTest" test` en PowerShell. La integración utiliza PostgreSQL mediante Testcontainers y requiere Docker.
