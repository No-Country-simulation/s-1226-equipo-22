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

## Catálogo administrativo (issue #45)

Las operaciones de gestión viven bajo `/api/v1/brand` (marca del usuario) y `/api/v1/admin` (plataforma). Ambas requieren JWT de Auth0; la autorización fina se resuelve en el servicio:

| Área | Rutas |
| --- | --- |
| Registro y perfil de marca | `POST /brand/registrations`, `GET/PUT /brand` |
| Tarifas de envío | `GET/PUT /brand/shipping-rates` |
| Miembros e invitaciones | `GET /brand/members`, `POST /brand/members/invitations`, `POST /invitations/{token}/accept` |
| Productos de la marca | `GET/POST /brand/products`, `GET/PATCH/DELETE /brand/products/{id}` |
| Insumos e imágenes | `PUT /brand/products/{id}/impact-inputs`, `PUT /brand/products/{id}/images` |
| Ciclo de vida | `POST /brand/products/{id}/{publish,archive,reopen}` |
| Variantes y precios | `POST /brand/products/{id}/skus`, `PATCH/DELETE /brand/skus/{id}`, `PUT /brand/skus/{id}/prices` |
| Plataforma (marcas) | `POST/GET /admin/brands`, `GET/PATCH /admin/brands/{id}`, `GET/POST /admin/brands/{id}/products` |
| Plataforma (productos) | `GET/PATCH/DELETE /admin/products/{id}`, `PUT /admin/products/{id}/{impact-inputs,images}`, `POST /admin/products/{id}/{publish,archive,reopen}`, `POST /admin/products/{id}/skus`, `PATCH/DELETE /admin/skus/{id}`, `PUT /admin/skus/{id}/prices` |

Reglas clave:

- Una empresa recién registrada queda en `PENDING_APPROVAL`; el `PLATFORM_ADMIN` la aprueba con `PATCH /admin/brands/{id}` (`status: ACTIVE`). Publicar un producto de una marca no aprobada devuelve `400 PRODUCT_VALIDATION_FAILED` con `field: brand_status` en `details`.
- `POST /admin/brands` requiere `owner_email` e invita a esa cuenta como `OWNER`, de acuerdo con ARCHITECTURE §3.4. La creación de una marca sin propietario se rechaza.
- El slug de marca es único global, se deriva del nombre si se omite y es inmutable tras la creación.
- El `BRAND_ADMIN` opera solo su marca (resuelta por `brand_members`); el `PLATFORM_ADMIN` puede operar cualquier marca.
- Las invitaciones solo persisten `token_hash`. El token en claro se devuelve una única vez (demo sin correo transaccional) y solo acepta la cuenta cuyo correo coincide (`403 INVITATION_EMAIL_MISMATCH`); una invitación ya aceptada o expirada responde `409 INVALID_BRAND_STATE`.
- El propietario puede emitir una invitación `OWNER` para un `MANAGER` existente y promoverlo al aceptarla. Una invitación del mismo rol se consume sin alterar la membresía; una invitación `MANAGER` no degrada a `OWNER` y responde `409 INVALID_BRAND_STATE`. La respuesta y auditoría usan el rol persistido.
- `PUT /brand/products/{id}/impact-inputs` escribe solo los campos de entrada de ARCHITECTURE §9.1. El impacto (`product_impact`) se recalcula únicamente al publicar, vía `ImpactService`, que sigue siendo el único escritor del resultado.
- Borrado: solo se eliminan productos en `DRAFT` sin pedidos asociados (si no, `409 INVALID_PRODUCT_STATE`); un SKU con pedidos o reservas tampoco se elimina (`409`).
- `GET /brand/products/{id}/impact-preview` y `POST /brand/products/{id}/impact` aceptan a un miembro de la marca del producto o a un `PLATFORM_ADMIN` (§13.2). La vista previa es de solo lectura; `POST …/impact` persiste `product_impact`, cuyo único escritor sigue siendo `ImpactService`.
- Variantes (`SKU`), precios e imágenes se gestionan también con el producto `ACTIVE`; el contenido editorial (nombre, descripción, categoría) y los `impact-inputs` exigen `DRAFT` o `ARCHIVED` (si no, `409 INVALID_PRODUCT_STATE`). El stock se ajusta por `PATCH /brand/skus/{id}/stock` sin cambiar el estado.
- Toda edición de SKU, precios o imágenes de un producto `ACTIVE` revalida las invariantes de publicación (§7.1): no se admite dejar el producto sin imágenes ni sin un SKU activo con precio para el país habilitado. La operación responde `400 PRODUCT_VALIDATION_FAILED` y se revierte, de modo que un producto activo no desaparece del catálogo público sin archivarse.
- La sustitución de tarifas de envío se serializa con la publicación bloqueando la marca. Si hay productos `ACTIVE`, la petición debe conservar la tarifa del país habilitado; de otro modo responde `400 PRODUCT_VALIDATION_FAILED` y el reemplazo se revierte.
- Una sola marca por cuenta: la pertenencia se protege con un índice único por `user_id` en `brand_members`, por lo que el registro y la aceptación de invitaciones concurrentes no pueden dejar a una cuenta en dos marcas (la operación perdedora responde `409 INVALID_BRAND_STATE`). Las transiciones administrativas de marca y la publicación bloquean la fila de la marca (`FOR UPDATE`) para evitar carreras.
- Al migrar una base con membresías históricas en varias marcas, V12 prioriza `OWNER` y luego la fila más antigua por cuenta (`created_at`, desempate por `id`). Si alguna marca que tiene propietario quedaría sin `OWNER`, V12 se detiene sin eliminar membresías; resuelve la propiedad de esa marca y vuelve a desplegar.

Validación local: desde `backend/` con JDK 25 y Docker, ejecutar `.\mvnw.cmd "-Dtest=BrandCatalogControllerTest,BrandAdminCatalogIntegrationTest,FlywayMigrationTest" test`. El slice verifica los contratos HTTP; la integración levanta PostgreSQL con Testcontainers y carga `test-data/load-and-verify-2026.1.sql` para categorías, materiales y factores.
