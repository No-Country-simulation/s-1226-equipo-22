# API pública de catálogo

Las rutas se publican bajo `/api/v1`. El país omitido usa el configurado para la demo. Un país distinto devuelve `422 COUNTRY_NOT_ENABLED`.

| Ruta GET | Resultado |
| --- | --- |
| `/catalog/products` | Página de productos activos con precio para el país |
| `/catalog/products/{slug}` | Ficha del producto |
| `/catalog/products/{slug}/alternatives` | Hasta tres productos de la misma categoría con menor huella y stock disponible |
| `/catalog/filters` | Categorías, códigos de materiales, orígenes, marcas y niveles disponibles |
| `/catalog/prices` | Precios y existencias actuales para los UUID de `ids` |
| `/catalog/export` | Contenido público para el build; exige `X-Build-Key` |
| `/brands/{slug}` | Perfil de una marca activa |

El listado acepta `country`, `category` (slug), `material` (código), `origin` (dos letras), `brand` (slug), `impact_level`, `q`, `sort`, `page` y `page_size`. La página comienza en cero, su tamaño predeterminado es 24 y el máximo es 48. Los órdenes disponibles son `name_asc`, `price_asc`, `price_desc` e `impact_asc`. La búsqueda de texto admite hasta 100 caracteres.

En precios, `ids` admite hasta 50 UUID distintos separados por comas. La respuesta incluye únicamente SKUs activos con precio para el país. Los importes se expresan como cadenas decimales y la disponibilidad descuenta las reservas. Los productos sin impacto publicado no generan alternativas.

Los errores usan el sobre común de la API. Los filtros inválidos devuelven `400 INVALID_REQUEST`. Un producto o marca inexistente devuelve `404 PRODUCT_NOT_FOUND` o `404 BRAND_NOT_FOUND`. Un UUID mal formado, un `ids` ausente o un parámetro numérico inválido también devuelven `400 INVALID_REQUEST`.

## Exportación para el build

`GET /api/v1/catalog/export` entrega el contenido público visible del país: fichas canónicas, marcas activas con productos visibles y categorías. Sirve para pregenerar páginas. El precio y el stock de esa respuesta son una instantánea; la tienda debe seguir leyendo los valores vigentes con `GET /api/v1/catalog/prices`.

La ruta exige la cabecera `X-Build-Key`. El servidor lee el secreto desde `ECOSHOP_CATALOG_BUILD_KEY` y no lo escribe en respuestas, logs de aplicación ni en este repositorio. Configúralo en el gestor de secretos del despliegue o en el entorno local, fuera de Git y fuera del bundle del frontend. El valor de `.env.example` es un marcador falso y no debe usarse en un entorno compartido.

Si la cabecera falta, no coincide o la variable no está configurada, la respuesta es siempre `401 UNAUTHORIZED` con el mensaje `No autorizado.` No indica cuál de las tres comprobaciones falló.

Ejemplo local, con el secreto solo en la variable de entorno:

```powershell
curl.exe -s -D - -H "X-Build-Key: $env:ECOSHOP_CATALOG_BUILD_KEY" "http://localhost:8080/api/v1/catalog/export?country=MX"
```

Comprueba también la ausencia de cabecera y un valor distinto: ambos deben responder `401` y el cuerpo no debe contener el secreto. Con la clave configurada, la misma ruta responde `200` e incluye `country`, `products`, `brands` y `categories`.

## Validación local

Desde `backend/` con JDK 25, ejecutar `.\mvnw.cmd "-Dtest=CatalogServiceTest,CatalogControllerTest,CatalogRepositoryIntegrationTest" test` en PowerShell. La integración utiliza PostgreSQL mediante Testcontainers y requiere Docker.
