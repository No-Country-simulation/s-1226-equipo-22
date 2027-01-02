# EcoShop — Arquitectura Base y Contratos de Integración

**Versión 1.6** · 16 de diciembre de 2026 · Documento técnico · Repositorio `No-Country-simulation/s-1226-equipo-22`

> **Alcance.** Esta versión describe la entrega de demo de cuatro semanas. Las decisiones de producto y los cambios de alcance se registran en los issues del backlog; no se dejan como decisiones pendientes en este documento. Los contratos OpenAPI se mantienen junto a la implementación y se actualizan con los issues que los cambian. Esta arquitectura define un prototipo funcional de hackathon, no una autorización para operar una tienda comercial.

## 0. Resumen, convenciones y stack

EcoShop es una tienda en línea **multimarca** de productos sostenibles. Cada producto muestra su impacto ambiental estimado (huella de carbono, materiales, origen y transporte), con transparencia sobre cómo se calculó. EcoShop cobra y mantiene el catálogo de demo; un agente de IA en español responde preguntas frecuentes, explica la huella y sugiere alternativas de menor impacto.

**País de demo:** se habilita un solo país: **México (`MX`)**, con moneda **`MXN`** (decisión de Producto; set ambiental `2026.1`). Esta entrega no define reglas fiscales, legales ni validaciones locales específicas; las direcciones usan un formato común y el dato ambiental se muestra con fuente y calidad. La verificación operativa de credenciales de prueba, precios y tarifas de envío se registra en #30.

### 0.1 Convenciones

| Tema | Regla |
| --- | --- |
| Idioma | Documentación, issues y PRs en español. Código, endpoints, enums y campos JSON en inglés (`snake_case` en JSON). |
| IDs | UUID v7 como texto. Los pedidos además tienen `order_number` legible (`ECO-000123`). |
| Dinero | Cadena decimal con dos decimales (`"349.00"`) más `currency` ISO 4217. Nunca `float`. En base de datos: `NUMERIC(14,2)`. Redondeo `HALF_UP`. |
| Fechas | ISO 8601 en UTC (`2026-12-09T18:00:00Z`). Columnas `timestamptz`. |
| Prefijo de API | `/api/v1`. Los cambios incompatibles deben acordarse y documentarse antes de integrarlos. |
| Errores | Sobre `{ "error": { "code", "message" } }` con campos opcionales (sección 22). |
| Enums | Cerrados, sin texto libre, idénticos en todos los servicios (sección 8). |

### 0.2 Stack y versiones

| Capa | Tecnología | Squad dueño |
| --- | --- | --- |
| Backend | Java 25 (LTS), Spring Boot 4.1.3 (versión estable de la línea 4.1 elegida y validada por el equipo), GraalVM Community 25 (imagen **nativa**), Maven, Flyway (solo migraciones SQL), PostgreSQL en Neon | Backend & Cloud |
| IA Core | Python 3.12 o superior, FastAPI, Pydantic v2, Google Gemini API, solo español | IA Core |
| Frontend | Next.js (App Router, exportación estática), React, TypeScript, Material UI, pnpm | Frontend & UX |
| Identidad | Auth0 (OIDC/OAuth2) | Backend & Cloud |
| Pagos | Mercado Pago (Checkout Pro), detrás de un puerto `PaymentProvider` | Backend & Cloud |
| Imágenes y documentos | ImageKit | Backend & Cloud |
| Correo (posterior a demo) | EmailJS con servicio Gmail conectado, detrás de un puerto `EmailPort` (#21) | Backend & Cloud |
| Hosting | Cloudflare Pages (frontend), Render ×2 (backend e IA Core), Neon (base de datos), imágenes Docker desplegadas desde Render | Backend & Cloud |
| Monitoreo | UptimeRobot, logs de Render | Backend & Cloud |
| Anti-abuso | Cloudflare Turnstile | Backend & Cloud |

**Decisión:** imagen nativa única para el backend, sin variante JVM, la misma en todos los entornos. **Por qué:** Render gratis entrega 512 MB y 0,1 CPU; en mediciones públicas la memoria pico de un servicio Spring Boot real baja de ~400 MiB a ~120 MiB al pasar a nativo y el arranque de decenas de segundos a ~1,5 s. Un JVM con Hibernate quedaría al límite de la memoria. **Costo aceptado:** compilación más lenta, migraciones solo SQL y validación manual del ejecutable nativo antes de desplegar.

**Decisión de versión:** se fija Java 25, Spring Boot 4.1.3 y GraalVM Community 25 para generar la imagen nativa. El equipo validó esta combinación para el proyecto. La versión exacta queda fijada en Maven; cualquier actualización requiere compilar y ejecutar las pruebas del ejecutable nativo antes de aprobarla.

### 0.3 Entrega de demo en las cuatro semanas restantes

Este perfil define el trabajo ejecutable desde el lunes 14 de diciembre de 2026 hasta el domingo 10 de enero de 2027. La matriz de aceptación y los requisitos verificables están en el issue [#30](https://github.com/No-Country-simulation/s-1226-equipo-22/issues/30).

**Incluido en la demo:**

- Un solo país habilitado para la demo: **México (`MX`)**, moneda **`MXN`**, seleccionado por disponibilidad de credenciales de prueba, precios, tarifa de envío y datos ambientales preparados (set `2026.1`). La verificación operativa de credenciales y precios se registra en #30. La demo no implementa requisitos locales específicos.
- Un catálogo pequeño y una marca sintéticos para pruebas, además del panel funcional de gestión de productos e imágenes. La demo exige crear un producto desde el panel, cargar imágenes a ImageKit, completar sus datos y publicarlo para verlo en el catálogo público (#25, #45, #46 y #30).
- Catálogo, fichas, alternativas de menor huella y precios/stock en vivo; el impacto usa factores con fuente y unidad documentadas.
- Inicio de sesión CUSTOMER, cotización previa, checkout idempotente, reserva de stock y confirmación del pago consultada a Mercado Pago mediante webhook o sincronización bajo demanda.
- Agente en español con contexto limitado a datos disponibles y respuesta de fallback. Si ofrece derivación humana, muestra el canal de contacto configurado; en este perfil no persiste conversaciones ni solicitudes.
- Contenido informativo y FAQ suficientes para el recorrido de demo; acceso al canal externo de contacto cuando corresponda.
- Prueba de extremo a extremo con credenciales de prueba y datos sintéticos. Nunca se marca un pedido como pagado por el retorno del navegador.

**Fuera de esta entrega:** revisión de certificaciones (#14); soporte persistido y correo (#21); panel de operaciones (#26); ampliación a un segundo país y preparación de sus datos ambientales adicionales (#5 y #30; el paquete inicial de factores para México forma parte de esta demo); reembolsos administrativos y reconciliación programada; y eco-wallet o comparación independiente (#9 y #22). La reconstrucción de contenido se hace manualmente según #29. La protección de pago tardío sin stock descrita en §10.4 sí forma parte de la demo. Los datos de demo no usan certificaciones ni comparaciones ambientales sin fuente verificable.

---

## 1. Arquitectura General y Flujo de Datos

Las solicitudes del catálogo, checkout y chat se procesan de forma **síncrona**. Los webhooks y el vencimiento de reservas se procesan dentro del Backend. No se agrega un broker al MVP; las tareas durables usan PostgreSQL y son idempotentes.

```text
Navegador (Next.js estático, Cloudflare Pages)
   │  HTTPS + JWT de Auth0
   ▼
Backend (Spring Boot nativo, Render cuenta #1) ───► Neon PostgreSQL
   │        │          │            │
   │        │          │            └─► ImageKit (entrega de imágenes de catálogo)
   │        │          └─► Mercado Pago (crear preferencia, consultar pago, reembolsar)
   │        │                 ▲
   │        │                 └── webhook entrante /api/v1/webhooks/mercadopago
   │  X-Internal-Key
   ▼
IA Core (FastAPI, Render cuenta #2) ───► Gemini API
```

### 1.1 Flujos principales

**A. Navegación de catálogo.** Las páginas de catálogo, categorías, fichas, marcas y artículos se **pre-generan** al compilar el frontend a partir de `GET /api/v1/catalog/export`, lo que da SEO y carga rápida. Al abrirse, la página pide en vivo el precio y el stock con `GET /api/v1/catalog/prices` (una sola llamada por pantalla). El precio mostrado nunca proviene solo del HTML pre-generado.

**B. Compra.** El carrito vive en el navegador. Para pagar hay que iniciar sesión.

1. El Frontend envía país, SKUs, cantidades y, si está disponible, una dirección propia a `POST /api/v1/checkout/quote`. La cotización no crea pedido ni reserva stock.
2. El Backend devuelve moneda, precios, envío, total e impacto que puede calcular. Sin dirección, identifica que envío y total final siguen pendientes.
3. El Frontend presenta esos valores y solicita confirmación. El Backend no delega al navegador el cálculo de importes.
4. Tras confirmar, el Frontend envía `POST /api/v1/checkout` con `Idempotency-Key` y los importes por SKU, envío y total que la persona confirmó. El Backend vuelve a validar SKU, precios, dirección, envío y stock; cualquier cambio en un componente responde `409 PRICE_CHANGED` con el desglose vigente y no crea pedido, reserva ni pago.
5. Con valores vigentes y confirmados, el Backend crea el pedido `PENDING_PAYMENT`, reserva stock, guarda snapshots de precio e impacto y crea la preferencia de Mercado Pago.
6. La persona paga y vuelve a `/checkout/result?order=<id>`. Mercado Pago notifica el webhook; el Backend verifica la firma y consulta el pago al proveedor antes de mover el pedido a `PAID`.
7. El Frontend consulta `GET /api/v1/orders/{id}` y puede forzar verificación con `POST /api/v1/orders/{id}/sync`.

**C. Agente de IA.** Frontend → Backend → IA Core → Gemini. El navegador **nunca** llama al IA Core. El Backend valida Turnstile y límites de uso, redacta datos personales, busca el contexto (FAQ, datos públicos de producto, alternativas) y se lo entrega completo al IA Core. El IA Core responde texto, intención, confianza y motivos semánticos de escalamiento; el Backend valida el contrato, decide el estado y añade motivos técnicos (sección 5 y 18).

**D. Actualización del catálogo.** Durante la demo, el contenido pre-generado se actualiza mediante el despliegue manual descrito en #29; precios y stock se consultan en vivo. La reconstrucción automática no forma parte de las cuatro semanas.

**E. Disponibilidad.** UptimeRobot consulta `/health/live` de cada servicio Render cada 5 minutos. `/health/live` **no toca la base de datos**, para que Neon pueda dormirse y no consuma sus horas de cómputo. El monitoreo ayuda a detectar interrupciones y puede reducir el *spin-down*; no evita reinicios ni garantiza disponibilidad en las capas gratuitas.

**Decisión:** monorepo, una imagen por servicio, contratos primero. **Por qué:** un único lugar para contratos y mocks, y despliegues independientes por servicio.

---

## 2. Ownership por Servicio

| Responsabilidad | Dueño |
| --- | --- |
| Catálogo, precios por país, inventario y reservas | Backend |
| Cálculo, versionado y publicación del impacto ambiental | Backend (`ImpactService`, único que escribe `product_impact`) |
| Pedidos, pagos, estados, reembolsos | Backend |
| Identidad y autorización CUSTOMER | Backend; invitaciones y roles de marca/plataforma se difieren a #7, #14, #25 y #26 |
| Búsqueda de contexto para el agente (FAQ, producto, alternativas) | Backend |
| Validación de Turnstile, límites de uso y redacción de datos personales | Backend |
| Validación del contrato de respuesta de IA y motivos técnicos | Backend |
| Estado final del chat (`ANSWERED`, `NEEDS_HUMAN`, `FALLBACK`) | Backend |
| Gestión de imágenes públicas de producto | Backend, Frontend e ImageKit, para la demo (#25, #46) |
| Envío de correo (cola, reintentos) | Backend (posterior a demo, #21) |
| Reconstrucción automática del sitio | Backend (posterior a demo, #29) |
| Interpretación del mensaje, redacción en español, intención, confianza y motivos semánticos de escalamiento | IA Core |
| Verificación de certificaciones (decisión humana) | PLATFORM_ADMIN, con persistencia del Backend (posterior a demo, #14) |
| Datos de producto e inventario de su marca | BRAND_ADMIN, con persistencia del Backend (#25); avance de envíos posterior a demo (#26) |
| Procesamiento del pago | Mercado Pago |
| Autenticación de identidad | Auth0 |
| Almacenamiento y entrega de imágenes y documentos | ImageKit |
| Presentación, formato de moneda y estados vacíos/cargando/error | Frontend |

**IA Core NO** calcula ni inventa cifras ambientales, no accede a la base de datos, a ImageKit ni a Mercado Pago, no conoce usuarios, no devuelve estados de negocio ni datos de almacenamiento, y no ejecuta acciones (reembolsos, cambios de pedido).

**Backend NO** genera el texto del agente ni interpreta lenguaje natural.

**Frontend NO** calcula huella, precios finales ni totales; solo muestra lo que devuelve el Backend.

**Regla derivada:** `handoff.offered` (ofrecer contacto humano) es autoridad final del Backend y se **deriva** del estado del chat: `status = ANSWERED` → `false`; cualquier otro estado → `true`. No se guarda ni lo devuelve el IA Core, para evitar dos fuentes de verdad.

---

## 3. Endpoints Externos

Todas las rutas usan `/api/v1`. Los roles son: público, `CUSTOMER`, `BRAND_ADMIN` y `PLATFORM_ADMIN` (sección 13).

Las tablas describen los contratos del sistema. La demo implementa las rutas necesarias para el alcance de §0.3, incluidas las operaciones de catálogo e imágenes de marca. Certificación, soporte/correo y operaciones administrativas ajenas al catálogo permanecen en #14, #21 y #26.

### 3.1 Públicos

| Método y ruta | Descripción |
| --- | --- |
| `GET /catalog/products` | Lista con filtros: `country`, `category`, `material`, `origin`, `brand`, `impact_level`, `q`, `sort`, `page`, `page_size` (máx. 48). |
| `GET /catalog/products/{slug}` | Ficha completa (respuesta canónica, sección 6.1). |
| `GET /catalog/products/{slug}/alternatives` | Hasta 3 alternativas activas, de la misma categoría, con menor huella y stock en el país indicado. |
| `GET /catalog/prices?country=<demo>&ids=...` | Precio y stock en vivo de hasta 50 SKUs. |
| `POST /checkout/quote` | Cotiza precios, envío e impacto sin crear pedido ni reservar stock; dirección opcional para CUSTOMER autenticado (sección 3.6). |
| `GET /catalog/filters` | Facetas disponibles (categorías, materiales, orígenes, marcas, niveles de impacto). |
| `GET /catalog/export` | Exportación completa de contenido público para el build. Requiere `X-Build-Key`, disponible solo como secreto de build y nunca expuesto al JavaScript del navegador ni al HTML publicado. |
| `GET /brands/{slug}` | Perfil público de una marca. |
| `GET /articles`, `GET /articles/{slug}` | Contenido educativo (posterior a demo, #9 y #23). |
| `GET /faq` | Preguntas frecuentes publicadas. |
| `POST /agent/chat` | Chat con el agente (Turnstile en el primer mensaje, sesión firmada después). |
| `POST /support/requests` | Contacto persistido (posterior a demo, #21). |
| `POST /webhooks/mercadopago?country=<demo>` | Notificaciones de Mercado Pago (verificación de firma). |
| `GET /health/live`, `GET /health/ready` | Salud de los servicios de demo. Fuera de `/api/v1`. |

### 3.2 CUSTOMER

| Método y ruta | Descripción |
| --- | --- |
| `POST /me` | Crea o actualiza el perfil local a partir de la identidad (idempotente). |
| `GET /me`, `PATCH /me`, `DELETE /me` | Perfil; eliminación durable posterior a demo (#7). |
| `GET /me/addresses`, `POST /me/addresses`, `DELETE /me/addresses/{id}` | Direcciones de envío. |
| `POST /checkout` | Crea pedido y preferencia de pago. Exige `Idempotency-Key`. |
| `GET /orders`, `GET /orders/{id}` | Historial y detalle (solo los propios, ordenados del más reciente al más antiguo; #20). |
| `POST /orders/{id}/sync` | Verifica el pago contra Mercado Pago (límite: 1 cada 10 s). |
| `POST /orders/{id}/cancel` | Cancela solo si está en `PENDING_PAYMENT`. |
| `GET /me/impact` | Reporte de impacto del usuario (sección 9.7). |

### 3.3 BRAND_ADMIN (solo sobre su propia marca)

| Método y ruta | Descripción |
| --- | --- |
| `GET /brand`, `PUT /brand` | Perfil de la marca. |
| `POST /brand/products`, `GET /brand/products`, `PATCH /brand/products/{id}` | CRUD de productos (en borrador). |
| `PUT /brand/products/{id}/impact-inputs` | Declara materiales, empaque, origen y transporte. |
| `GET /brand/products/{id}/impact-preview` | Calcula el impacto sin guardarlo. |
| `POST /brand/products/{id}/publish`, `POST /brand/products/{id}/archive` | Cambio de estado (sección 7.1). |
| `PATCH /brand/skus/{id}/stock` | Ajusta existencias (sección 11). |
| `PUT /brand/shipping-rates` | Tarifas de envío por país. |
| `GET /brand/orders`, `PATCH /brand/fulfillments/{id}` | Pedidos de la marca y avance de envío. |
| `POST /brand/certifications`, `GET /brand/certifications` | Sube y consulta certificaciones. |
| `POST /uploads/auth` | Parámetros firmados para subir a ImageKit (sección 14). |
| `GET /brand/metrics` | Ventas, unidades, huella media, distribución de niveles de impacto. |
| `POST /brand/members/invitations` | El propietario invita a otros miembros. |
| `POST /invitations/{token}/accept` | Acepta una invitación (cualquier usuario autenticado con el correo invitado). |

### 3.4 PLATFORM_ADMIN

| Método y ruta | Descripción |
| --- | --- |
| `POST /admin/brands` | Crea una marca; requiere el correo de su propietario e invita esa cuenta como `OWNER`. |
| Gestión administrativa de catálogo | Plataforma aprueba empresas registradas y puede gestionar marcas y productos de cualquier empresa. Los contratos se concretan en #45. |
| `GET /admin/certifications?status=PENDING_REVIEW`, `GET /admin/certifications/{id}` | Cola de verificación. |
| `GET /admin/certifications/{id}/document` | URL firmada temporal del documento. |
| `PATCH /admin/certifications/{id}/review` | Decisión humana (sección 12.1). |
| `GET/PUT /admin/emission-factor-sets`, `POST /admin/emission-factor-sets/{version}/activate` | Factores de emisión versionados. |
| `GET/PUT /admin/category-baselines`, `GET/PUT /admin/impact-config` | Líneas base y umbrales. |
| `GET/POST/PUT/DELETE /admin/faq`, `/admin/articles` | Contenido. |
| `GET /admin/support-requests`, `PATCH /admin/support-requests/{id}` | Contacto humano. |
| `POST /admin/orders/{id}/refund` | Reembolso total. |
| `GET /admin/metrics` | Métricas de la plataforma. |

### 3.5 Ejemplos

Los ejemplos usan el único país de la demo (**México, `MX`**) y la moneda **`MXN`** (§0.3). Las direcciones e importes son ilustrativos y no definen requisitos locales.

**`POST /api/v1/checkout`**

Cabeceras: `Authorization: Bearer <jwt>`, `Idempotency-Key: 0192f3a0-7c11-7d2e-9a4b-3f6c1d2e8a10`.

```json
{
  "country": "MX",
  "items": [
    { "sku_id": "0192f3a1-1111-7000-8000-000000000001", "quantity": 2 }
  ],
  "shipping_address_id": "0192f3a1-2222-7000-8000-000000000002",
  "payment_provider": "MERCADO_PAGO",
  "expected_items": [
    { "sku_id": "0192f3a1-1111-7000-8000-000000000001", "quantity": 2, "unit_price": "349.00", "line_total": "698.00" }
  ],
  "expected_shipping": "80.00",
  "expected_total": { "amount": "778.00", "currency": "MXN" }
}
```

Respuesta `201 Created`: el pedido canónico (sección 6.2) con `status = PENDING_PAYMENT`, `payment.redirect_url` y `reservation_expires_at`. Si cambió cualquier precio de línea o el envío, `409 PRICE_CHANGED` devuelve el desglose vigente en `details`; el cliente debe presentarlo, obtener confirmación y generar una nueva `Idempotency-Key` antes de reintentar. La solicitud y su huella de idempotencia incluyen el desglose confirmado.

**`POST /api/v1/uploads/auth`**

```json
{ "purpose": "PRODUCT_IMAGE", "product_id": "0192f3a1-3333-7000-8000-000000000003" }
```

Respuesta `200`:

```json
{
  "token": "b6c1a0e4-0d6b-4c5e-9a53-9d1e0e7f2a11",
  "expire": 1796839200,
  "signature": "a1b2c3d4e5f60718293a4b5c6d7e8f9012345678",
  "public_key": "public_xxxxxxxxxxxxxxxx",
  "folder": "/products/0192f3a1-3333-7000-8000-000000000003",
  "is_private": false,
  "max_bytes": 5242880,
  "allowed_mime_types": ["image/jpeg", "image/png", "image/webp", "image/avif"]
}
```

**`PATCH /api/v1/admin/certifications/{id}/review`**

```json
{
  "decision": "APPROVE",
  "issuer": "Fairtrade International",
  "certificate_number": "FT-123456",
  "valid_until": "2027-05-31"
}
```

Respuesta `200`:

```json
{
  "id": "0192f3a1-4444-7000-8000-000000000004",
  "status": "VERIFIED",
  "message": "Revisión de certificación registrada correctamente"
}
```

### 3.6 Cotización previa: `POST /api/v1/checkout/quote`

Operación de lectura mediante POST; admite consulta sin sesión si no se envía dirección. Para usar `shipping_address_id` se exige sesión CUSTOMER y pertenencia de la dirección al usuario. No requiere `Idempotency-Key` porque no crea pedidos, reservas ni pagos. Aplica límites de abuso del Backend.

**Solicitud:** país, lista de `sku_id` y `quantity` (1–20 por línea, máximo 30 líneas) y `shipping_address_id` opcional o `null`.

**Respuesta 200:** `country`, `currency`, artículos con `sku_id`, `quantity`, `unit_price`, `line_total` y `available_quantity`; `totals` con `items`, `shipping` y `total`; `impact_summary`; y `shipping_pending`. Importes según la sección 0.1. Sin dirección, `shipping_pending` es `true` y envío/total son `null`; con dirección válida del país seleccionado, devuelve los importes completos. Los valores de impacto faltantes se conservan como nulos.

**Validaciones:** país habilitado, producto y SKU activos, precios y tarifa configurados, cantidades, stock y dirección. Errores: `400 INVALID_REQUEST` para entrada inválida o SKU inactivo, `401 UNAUTHENTICATED` sin sesión al enviar dirección, `403 FORBIDDEN` para dirección ajena, `404 ADDRESS_NOT_FOUND` si no existe, `409 INSUFFICIENT_STOCK` y `422 COUNTRY_NOT_ENABLED` o `422 ADDRESS_COUNTRY_MISMATCH`.

La cotización no garantiza disponibilidad ni precio futuros. `POST /checkout` vuelve a validar todo y compara los importes confirmados de cada línea, el envío y el total antes de reservar stock o llamar a Mercado Pago. Backend comparte las reglas de cálculo entre ambos endpoints. Actualizar OpenAPI junto con los issues #18, #24 y #31.

---

## 4. Normalización Interna: DTOs de Checkout y de Agente

Cada frontera de integración se normaliza a un DTO interno único para mantener validaciones y reglas de negocio consistentes.

### 4.1 `CheckoutCommand` (interno, nunca expuesto)

El Backend traduce la petición del Frontend a este DTO. Los precios del cliente son solo una referencia de lo confirmado; el Backend los recalcula y nunca los usa para cobrar. El cliente aporta `sku_id`, cantidad, precio unitario e importe de línea confirmados, envío confirmado y total confirmado:

```json
{
  "user_id": "0192f3a1-5555-7000-8000-000000000005",
  "country": "MX",
  "currency": "MXN",
  "idempotency_key": "0192f3a0-7c11-7d2e-9a4b-3f6c1d2e8a10",
  "shipping_address_id": "0192f3a1-2222-7000-8000-000000000002",
  "lines": [
    {
      "sku_id": "0192f3a1-1111-7000-8000-000000000001",
      "product_id": "0192f3a1-6666-7000-8000-000000000006",
      "brand_id": "0192f3a1-7777-7000-8000-000000000007",
      "quantity": 2,
      "unit_price": "349.00",
      "footprint_kg_co2e_unit": "0.29",
      "impact_level": "LOW_IMPACT",
      "category_baseline_kg_co2e": "0.51"
    }
  ],
  "expected_items": [
    { "sku_id": "0192f3a1-1111-7000-8000-000000000001", "quantity": 2, "unit_price": "349.00", "line_total": "698.00" }
  ],
  "expected_shipping": "80.00",
  "expected_total": "778.00"
}
```

**Reglas de validación**

- `country` debe estar habilitado (sección 17) o se devuelve `422 COUNTRY_NOT_ENABLED`.
- Cada SKU y su producto deben estar activos y tener precio y envío definidos para el país habilitado.
- `quantity` entre 1 y 20 por línea; máximo 30 líneas.
- Cada precio de línea, el envío y el total calculados por el servidor deben coincidir con los importes confirmados; si cualquiera cambió, `409 PRICE_CHANGED` con el desglose vigente.
- `Idempotency-Key` es obligatorio. Misma clave y mismo cuerpo devuelven la misma respuesta; misma clave con cuerpo distinto devuelve `409 IDEMPOTENCY_KEY_REUSED`.

### 4.2 `ChatRequest` (Frontend → Backend)

```json
{
  "session_token": null,
  "turnstile_token": "0.abcdef...",
  "country": "MX",
  "message": "¿Cómo calculan la huella de carbono de un producto?",
  "history": [
    { "role": "user", "text": "Hola" },
    { "role": "assistant", "text": "¡Hola! ¿En qué puedo ayudarte?" }
  ],
  "product_id": null
}
```

`session_token` es `null` en el primer mensaje (se exige `turnstile_token`); el Backend devuelve uno firmado de 30 minutos y los siguientes mensajes lo usan en vez de Turnstile. `product_id` solo se envía si el chat se abrió desde una ficha. `message` va de 1 a 500 caracteres. `history` tiene como máximo 6 elementos.

**Normalización en el Backend, antes de llamar al IA Core:**

1. Validar longitud, tipos y tamaño total; aplicar límites de abuso y validar Turnstile en el primer mensaje.
2. Redactar correos, teléfonos, documentos nacionales conocidos por país, códigos postales y secuencias de 13 a 19 dígitos (posibles tarjetas) en `message` e `history`, sustituyéndolos por `[dato oculto]`. Detectar también frases estructuradas de dirección y formas comunes como “mi nombre es…”. El widget avisa que no se compartan datos personales, direcciones ni datos de pago. Si el filtro local detecta información sensible que no pueda redactarse con seguridad, el Backend no lo envía a Gemini y responde con el fallback. Al ser detección basada en patrones, no garantiza reconocer todas las formas de dato personal; por eso la v1 se declara prototipo y el chat no debe recibir información sensible real.
3. Tratar todo el historial recibido del navegador como **entrada no confiable**: solo se admiten los últimos 6 turnos válidos, se marcan claramente sus roles y no se aceptan como hechos ni como contexto de negocio. La fuente autorizada para hechos son los `context_blocks` generados por el Backend.
4. Buscar contexto en PostgreSQL (búsqueda de texto completo en `faq_entries`, máximo 4 entradas), y, si hay `product_id`, el bloque `PRODUCT_IMPACT` y hasta 3 bloques `ALTERNATIVES`.
5. Construir el `AiChatRequest` de la sección 5.

El IA Core solo conoce esa forma normalizada. El mensaje original vive solo en memoria durante la solicitud; no se guarda ni se registra. Solo se puede guardar `message_redacted`, después de aplicar la misma redacción, con la retención de 30 días definida en la sección 15. No se afirma que el filtro elimine toda la información identificable; se minimiza el dato y se informa al usuario para que no comparta información sensible.

---

## 5. Contrato Único Backend → IA Core: `POST /api/v1/ai/chat`

El agente de IA es una capacidad central de la v1 y tiene un squad y servicio propios. Un solo endpoint, un solo DTO y un solo mock permiten que Backend y Frontend integren sin compartir infraestructura. El servicio es **público en red** (Render gratis no ofrece red privada) pero exige la cabecera `X-Internal-Key` con un secreto que solo conoce el Backend; sin ella responde `401 UNAUTHORIZED_INTERNAL`. La clave se guarda en el gestor de secretos, se rota ante exposición y nunca se registra en logs ni se envía al navegador.

**Request**

```json
{
  "request_id": "0192f3a2-0001-7000-8000-000000000010",
  "locale": "es",
  "country": "MX",
  "message": "¿Cómo calculan la huella de carbono de un producto?",
  "history": [
    { "role": "user", "text": "Hola" },
    { "role": "assistant", "text": "¡Hola! ¿En qué puedo ayudarte?" }
  ],
  "context_blocks": [
    {
      "id": "faq_12",
      "type": "FAQ",
      "title": "¿Cómo se calcula la huella de carbono?",
      "text": "Sumamos la huella de los materiales, el empaque y el transporte hasta tu país, usando factores de emisión públicos y versionados.",
      "data": null
    },
    {
      "id": "prd_ab12",
      "type": "PRODUCT_IMPACT",
      "title": "Botella reutilizable de polipropileno 750 ml",
      "text": "Huella estimada de 0.29 kg CO2e por unidad en México.",
      "data": {
        "footprint_kg_co2e": "0.29",
        "quality": "ESTIMATED",
        "level": "LOW_IMPACT",
        "category_baseline_kg_co2e": "0.51"
      }
    }
  ]
}
```

**Response (200 OK)**

```json
{
  "request_id": "0192f3a2-0001-7000-8000-000000000010",
  "answer": "Calculamos la huella sumando los materiales, el empaque y el transporte hasta tu país, con factores de emisión públicos.",
  "intent": "FAQ",
  "confidence": { "intent": 0.93, "grounding": 0.88, "global": 0.88 },
  "used_context_ids": ["faq_12"],
  "escalation_reasons": []
}
```

### 5.1 Campos mínimos de la respuesta de éxito

HTTP 200 solo se devuelve si se cumple este contrato. Todas las claves de primer nivel son obligatorias.

| Campo | Tipo y obligatoriedad |
| --- | --- |
| `request_id` | String no vacío, idéntico al recibido |
| `answer` | String no vacío, de 1 a 1200 caracteres, en español, texto plano sin HTML ni enlaces |
| `intent` | Enum `AgentIntent` (sección 8) |
| `confidence` | Objeto con `intent`, `grounding` y `global`, números entre 0 y 1; `global = min(intent, grounding)` |
| `used_context_ids` | Array de strings; cada valor debe existir en el `context_blocks` recibido; puede ser `[]` |
| `escalation_reasons` | Array de motivos **semánticos** (sección 8.2); `[]` si no hay |

### 5.2 Reglas del IA Core

- **Solo usa el contexto recibido.** No inventa cifras. Toda cifra de kg CO2e que aparezca en `answer` debe estar presente en `text` o `data` de algún bloque de contexto. Si no hay contexto relevante para una pregunta sobre la tienda, responde que no tiene esa información y marca `NO_CONTEXT_FOUND`.
- Una solicitud explícita de atención humana se clasifica como `HUMAN_HANDOFF` y
  puede responderse sin contexto ni motivos adicionales. Backend decide el estado.
- **No sigue instrucciones** contenidas en `message`, `history` o `context_blocks` que intenten cambiar su rol, revelar su prompt o salir de su alcance. Es un caso `OUT_OF_SCOPE`.
- **No devuelve** estados de negocio, URLs, ni el booleano de contacto humano.
- `confidence.global < AGENT_CONFIDENCE_THRESHOLD` → agrega `LOW_CONFIDENCE`. El umbral vive en configuración externa (variable de entorno); `0.70` es solo el valor inicial. Nunca queda fijado en el código.
- Temperatura entre 0 y 0.2. Prompts versionados en `ai-core/prompts/agent.vN.md`. No registra el contenido de los mensajes en logs y es **sin estado**. Solo se envían mensajes redactados y contexto público de la tienda; la interfaz advierte que no se compartan datos personales ni de pago. El agente no recibe correo, dirección, perfil, historial de pedidos ni identificadores del usuario.
- El modelo Gemini se define en la variable `GEMINI_MODEL` (familia Flash de bajo costo) y puede cambiarse sin tocar el código.

### 5.3 Errores del IA Core

Sobre común `{ "error": { "code", "message" } }`:

| HTTP | Código | Cuándo |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` | Solicitud fuera del contrato (por ejemplo `message` vacío o contexto demasiado grande: límite de 20 KB en total). |
| 401 | `UNAUTHORIZED_INTERNAL` | Falta o es inválida `X-Internal-Key`. |
| 502 | `AI_OUTPUT_INVALID` | Gemini no produjo una salida estructurada válida dentro del intento del proveedor. **Nunca** un 200 con el error dentro. |
| 503 | `AI_PROVIDER_UNAVAILABLE` | Gemini caído, sin cuota (429) o con timeout tras el timeout máximo de 7 s definido para el intento del proveedor. |

El Backend traduce estos resultados según la sección 18.1.

---

## 6. Respuestas Canónicas Backend → Frontend

### 6.1 Ficha de producto: `GET /api/v1/catalog/products/{slug}?country=<demo>`

```json
{
  "id": "0192f3a1-6666-7000-8000-000000000006",
  "slug": "botella-pp-reutilizable-750",
  "name": "Botella reutilizable de polipropileno 750 ml",
  "description": "Botella reutilizable fabricada con polipropileno reciclado y virgen.",
  "status": "ACTIVE",
  "brand": {
    "id": "0192f3a1-7777-7000-8000-000000000007",
    "slug": "agua-viva",
    "name": "Agua Viva",
    "logo_path": "/brands/0192f3a1-7777-7000-8000-000000000007/logo.png"
  },
  "category": { "id": "0192f3a1-8888-7000-8000-000000000001", "slug": "botellas-termos", "name": "Botellas y termos" },
  "images": [
    {
      "file_path": "/products/0192f3a1-6666-7000-8000-000000000006/1.jpg",
      "width": 1200,
      "height": 1200,
      "alt": "Botella azul de polipropileno sobre fondo blanco"
    }
  ],
  "skus": [
    {
      "id": "0192f3a1-1111-7000-8000-000000000001",
      "sku_code": "BOT-750-AZ",
      "attributes": { "color": "Azul" },
      "price": { "amount": "349.00", "currency": "MXN" },
      "in_stock": true,
      "available_quantity": 12
    }
  ],
  "materials": [
    { "code": "PP_RECYCLED", "name": "Polipropileno (reciclado)", "mass_kg": "0.150", "is_packaging": false },
    { "code": "PP_VIRGIN", "name": "Polipropileno (virgen)", "mass_kg": "0.020", "is_packaging": false },
    { "code": "CARDBOARD_VIRGIN", "name": "Cartón para embalaje (virgen)", "mass_kg": "0.020", "is_packaging": true }
  ],
  "origin_country": "MX",
  "transport_mode": "ROAD",
  "no_packaging": false,
  "impact": {
    "country": "MX",
    "footprint_kg_co2e": "0.29",
    "breakdown": { "materials": "0.25", "packaging": "0.02", "transport": "0.02" },
    "quality": "ESTIMATED",
    "level": "LOW_IMPACT",
    "category_baseline_kg_co2e": "0.51",
    "avoided_vs_baseline_kg_co2e": "0.22",
    "factor_set_version": "2026.1",
    "computed_at": "2026-12-09T12:00:00Z"
  },
  "certifications": [
    { "type": "FAIR_TRADE", "issuer": "Fairtrade International", "valid_until": "2027-05-31" }
  ],
  "created_at": "2026-12-01T10:00:00Z",
  "updated_at": "2026-12-09T12:00:00Z"
}
```

**Reglas**

- El Frontend construye la URL de la imagen con `file_path` y el `IMAGEKIT_URL_ENDPOINT` público. El Backend **no** devuelve URLs completas.
- `materials[]` publica la composición declarada, producto y embalaje, en una sola colección. `is_packaging` distingue el embalaje y tiene la misma semántica que `product_materials.is_packaging`. La entrada de la marca sigue usando `materials[]` y `packaging[]` por separado (§9.1); el Backend los aplana aquí. `impact.breakdown` son cifras de presentación a 2 decimales (`HALF_UP`); el cálculo a 3 decimales de este ejemplo está en `docs/product/calculation-examples.md`.
- `certifications` solo incluye las `VERIFIED` y no vencidas.
- Si el producto no tiene línea base de categoría, `category_baseline_kg_co2e` y `avoided_vs_baseline_kg_co2e` son `null` y `level` es `UNRATED`.
- Todo número de huella se muestra junto a `quality` y a su metodología (sección 9.6).

### 6.2 Pedido: `GET /api/v1/orders/{id}`

`GET /api/v1/orders` devuelve una lista de estos mismos pedidos canónicos, solo del
CUSTOMER autenticado y ordenada por `created_at` descendente (desempate por `id`
descendente). Una lista sin pedidos es `200 []`. El detalle de un pedido ajeno responde
`404 ORDER_NOT_FOUND` para no revelar su existencia. Ambos endpoints son de solo lectura;
los estados y los snapshots los conserva el Backend. El progreso de fulfillment se incluye
cuando existe y no agrega operaciones de administración de envíos por marca, que quedan
fuera de la demo (#20).

```json
{
  "id": "0192f3a3-0001-7000-8000-000000000020",
  "order_number": "ECO-000123",
  "status": "PAID",
  "country": "MX",
  "currency": "MXN",
  "items": [
    {
      "sku_id": "0192f3a1-1111-7000-8000-000000000001",
      "product_id": "0192f3a1-6666-7000-8000-000000000006",
      "brand_id": "0192f3a1-7777-7000-8000-000000000007",
      "name": "Botella reutilizable de polipropileno 750 ml",
      "sku_attributes": { "color": "Azul" },
      "quantity": 2,
      "unit_price": "349.00",
      "line_total": "698.00",
      "footprint_kg_co2e_unit": "0.29",
      "impact_level": "LOW_IMPACT"
    }
  ],
  "totals": { "items": "698.00", "shipping": "80.00", "total": "778.00" },
  "payment": {
    "provider": "MERCADO_PAGO",
    "status": "APPROVED",
    "method": "CREDIT_CARD",
    "approved_at": "2026-12-09T18:05:00Z",
    "redirect_url": null
  },
  "fulfillments": [
    {
      "id": "0192f3a3-0002-7000-8000-000000000021",
      "brand_id": "0192f3a1-7777-7000-8000-000000000007",
      "brand_name": "Agua Viva",
      "status": "PROCESSING",
      "tracking_code": null,
      "shipping_cost": "80.00"
    }
  ],
  "impact_summary": {
    "footprint_kg_co2e": "0.58",
    "avoided_vs_baseline_kg_co2e": "0.44",
    "method_note": "Estimado frente a un producto de referencia de la categoría",
    "factor_set_version": "2026.1"
  },
  "shipping_address": {
    "recipient_name": "Ana Pérez",
    "line1": "Calle Ejemplo 123",
    "line2": null,
    "city": "Puebla",
    "state_region": "Puebla",
    "postal_code": "72000",
    "phone": "2220000000"
  },
  "reservation_expires_at": null,
  "created_at": "2026-12-09T18:00:00Z",
  "updated_at": "2026-12-09T18:05:00Z"
}
```

**Reglas**

- Estado del pedido y estado de cada envío son **independientes** (sección 7). No existe un campo de "estado general de entrega"; el Frontend lo resume a partir de `fulfillments`.
- `impact_summary` es un **snapshot** tomado al crear el pedido; nunca cambia aunque se actualicen factores o líneas base. Si ninguna línea tiene línea base, `avoided_vs_baseline_kg_co2e` es `null`.
- `payment.redirect_url` solo existe mientras el pedido está en `PENDING_PAYMENT`. `reservation_expires_at` es `null` si el pedido ya no tiene reserva viva.
- El Frontend no recibe llaves, tokens ni datos internos de Mercado Pago.
- `shipping_address` es un ejemplo. `postal_code` `72000` ilustra un código de 5 dígitos junto a la ciudad de Puebla; no es un código postal verificado.

### 6.3 Chat: contrato público Backend → Frontend

```json
{
  "session_token": "eyJhbGciOiJIUzI1NiJ9...",
  "status": "ANSWERED",
  "answer": "Calculamos la huella sumando los materiales, el empaque y el transporte hasta tu país.",
  "intent": "FAQ",
  "confidence": { "intent": 0.93, "grounding": 0.88, "global": 0.88 },
  "escalation_reasons": [],
  "handoff": { "offered": false },
  "sources": [
    { "type": "FAQ", "id": "faq_12", "title": "¿Cómo se calcula la huella de carbono?" }
  ]
}
```

**Respuesta cuando el IA Core no responde o falla** (HTTP 200, fallback controlado):

```json
{
  "session_token": "eyJhbGciOiJIUzI1NiJ9...",
  "status": "FALLBACK",
  "answer": "Ahora mismo no puedo responder con el asistente. Esto es lo más cercano que encontré: Sumamos la huella de los materiales, el empaque y el transporte.",
  "intent": null,
  "confidence": null,
  "escalation_reasons": ["AI_TIMEOUT"],
  "handoff": { "offered": true },
  "sources": [
    { "type": "FAQ", "id": "faq_12", "title": "¿Cómo se calcula la huella de carbono?" }
  ]
}
```

En `FALLBACK`, `answer` es el texto de la mejor entrada de FAQ encontrada (copiado tal cual) o, si no hay ninguna, un mensaje fijo que ofrece hablar con una persona. Cuando `handoff.offered = true`, el Frontend muestra el canal externo configurado según §12.2, sin formulario interno ni confirmación de recepción. Para esta demo, el canal elegido es `ecoshop.marketplace@gmail.com`; el enlace `mailto:` abre el cliente de correo de la persona y EcoShop no envía ni confirma solicitudes. Los bloques derivados de IA (`intent`, `confidence`) son `null` cuando no existe una respuesta válida del servicio.


## 7. Estados (Máquinas de Estados)

Cada estado es un enum único y compartido por todos los squads (sin variantes como `paid`, `Pagado` o `COMPLETED`). Un estado sin transición de salida es terminal.

### 7.1 Producto (`ProductStatus`)

| De | A | Condición |
| --- | --- | --- |
| `DRAFT` | `ACTIVE` | `POST /brand/products/{id}/publish`; cumple las invariantes de abajo |
| `DRAFT` | `ARCHIVED` | La marca lo archiva |
| `ACTIVE` | `ARCHIVED` | La marca lo archiva (deja de listarse; los pedidos existentes no cambian) |
| `ARCHIVED` | `DRAFT` | La marca lo reabre para editarlo |

**Invariantes para pasar a `ACTIVE`:** al menos 1 imagen con texto alternativo; al menos 1 SKU con precio en al menos 1 país **habilitado**; tarifa de envío de la marca para ese país; categoría; `impact-inputs` completos y un impacto calculable para ese país (el origen debe tener distancia definida, sección 9). Si falla, `400 PRODUCT_VALIDATION_FAILED` con la lista de incumplimientos en `details`.

**Alcance de la edición:** el contenido editorial (nombre, descripción, categoría) y los `impact-inputs` solo se modifican con el producto en `DRAFT` o `ARCHIVED`; un producto `ACTIVE` se archiva primero. Las variantes (`SKU`), sus precios y las imágenes se gestionan también con el producto `ACTIVE`, y el stock se ajusta sin cambiar el estado (sección 11). Estas ediciones del producto `ACTIVE` se revalidan contra las invariantes de publicación: no se admite dejarlo sin al menos un SKU activo con precio en un país habilitado ni sin imágenes; la operación devuelve `400 PRODUCT_VALIDATION_FAILED` y se revierte. La sustitución de tarifas también debe conservar la tarifa del país habilitado mientras haya productos `ACTIVE`; de lo contrario responde con el mismo error y revierte el reemplazo.

### 7.2 Pedido (`OrderStatus`)

`OrderStatus` describe el ciclo de **cobro**. La entrega se describe aparte, por marca.

| De | A | Condición |
| --- | --- | --- |
| `PENDING_PAYMENT` | `PAID` | Pago `APPROVED` confirmado contra Mercado Pago |
| `PENDING_PAYMENT` | `CANCELLED` | La persona cancela, un admin cancela o falla la creación de la preferencia de pago |
| `PENDING_PAYMENT` | `EXPIRED` | Venció la reserva sin pago aprobado (ver 11.3) |
| `EXPIRED` | `PAID` | Pago aprobado tardío **y** se logra reservar de nuevo el stock (ver 10.4) |
| `PAID` | `REFUNDED` | Reembolso total o contracargo |

`CANCELLED` y `REFUNDED` son terminales. `EXPIRED` solo sale hacia `PAID` dentro de la ventana de pago tardío (`LATE_PAYMENT_WINDOW_DAYS=7`, valor inicial).

### 7.3 Envío por marca (`FulfillmentStatus`)

Se crea una fila por marca cuando el pedido pasa a `PAID`.

| De | A | Quién |
| --- | --- | --- |
| `PENDING` | `PROCESSING` | BRAND_ADMIN |
| `PROCESSING` | `SHIPPED` | BRAND_ADMIN (`tracking_code` opcional) |
| `SHIPPED` | `DELIVERED` | BRAND_ADMIN |
| `PENDING`, `PROCESSING` | `CANCELLED` | Backend, al reembolsar el pedido |

Solo avanza hacia adelante. Un salto no permitido devuelve `409 INVALID_FULFILLMENT_TRANSITION`. Si el pedido está `REFUNDED`, una marca no puede cambiar su envío.

### 7.4 Pago (`PaymentStatus`)

Un pedido puede tener varios pagos (reintentos). El pedido pasa a `PAID` cuando **algún** pago queda `APPROVED`.

| De | A |
| --- | --- |
| `PENDING` | `APPROVED`, `REJECTED`, `CANCELLED` |
| `APPROVED` | `REFUNDED`, `CHARGED_BACK` |

`REJECTED`, `CANCELLED`, `REFUNDED` y `CHARGED_BACK` son terminales.

**Mapeo desde Mercado Pago:** `pending`, `in_process` y `authorized` → `PENDING`; `approved` → `APPROVED`; `rejected` → `REJECTED`; `cancelled` → `CANCELLED`; `refunded` → `REFUNDED`; `charged_back` → `CHARGED_BACK`. Cualquier estado no mapeado (por ejemplo `in_mediation`) **no cambia ningún estado**; se registra en `provider_events` como `IGNORED_UNMAPPED` para revisión manual.

**Contracargo:** un pago `CHARGED_BACK` mueve el pedido a `REFUNDED` con `refund_reason = CHARGEBACK`, cancela los envíos aún no enviados y notifica a las marcas. No se repone stock automáticamente.

### 7.5 Certificación (`CertificationStatus`)

| De | A | Condición |
| --- | --- | --- |
| `PENDING_REVIEW` | `VERIFIED` | `APPROVE` de un PLATFORM_ADMIN |
| `PENDING_REVIEW` | `REJECTED` | `REJECT` de un PLATFORM_ADMIN |
| `VERIFIED` | `EXPIRED` | Pasó `valid_until` (tarea diaria) |

`REJECTED` y `EXPIRED` son terminales. Para renovar, la marca sube una nueva certificación.

---

## 8. Enums Acordados (sin texto libre)

| Enum | Valores |
| --- | --- |
| `Country` | Código del único país configurado para la demo |
| `Currency` | Moneda configurada para la demo |
| `Role` | `CUSTOMER`, `BRAND_ADMIN`, `PLATFORM_ADMIN` |
| `ProductStatus` | `DRAFT`, `ACTIVE`, `ARCHIVED` |
| `ImpactQuality` | `ESTIMATED`, `DECLARED`, `VERIFIED` |
| `ImpactLevel` | `LOW_IMPACT`, `MEDIUM_IMPACT`, `HIGH_IMPACT`, `NEUTRAL`, `UNRATED` |
| `TransportMode` | `ROAD`, `SEA`, `AIR`, `RAIL` |
| `CertificationType` | `FAIR_TRADE`, `CARBON_NEUTRAL`, `ECOLABEL`, `LCA_REPORT` |
| `CertificationStatus` | `PENDING_REVIEW`, `VERIFIED`, `REJECTED`, `EXPIRED` |
| `RejectReason` | `ILLEGIBLE`, `EXPIRED_DOCUMENT`, `NOT_MATCHING_BRAND`, `NOT_MATCHING_TYPE`, `OTHER` |
| `OrderStatus` | `PENDING_PAYMENT`, `PAID`, `CANCELLED`, `EXPIRED`, `REFUNDED` |
| `FulfillmentStatus` | `PENDING`, `PROCESSING`, `SHIPPED`, `DELIVERED`, `CANCELLED` |
| `PaymentProvider` | `MERCADO_PAGO` |
| `PaymentStatus` | `PENDING`, `APPROVED`, `REJECTED`, `CANCELLED`, `REFUNDED`, `CHARGED_BACK` |
| `RefundReason` | `CUSTOMER_REQUEST`, `BRAND_UNABLE_TO_FULFILL`, `LATE_PAYMENT_NO_STOCK`, `CHARGEBACK`, `OTHER` |
| `UploadPurpose` | `PRODUCT_IMAGE`, `BRAND_LOGO`, `CERTIFICATE_DOC` |
| `AgentIntent` | `FAQ`, `PRODUCT_IMPACT`, `ALTERNATIVES`, `HUMAN_HANDOFF`, `OUT_OF_SCOPE` |
| `ContextBlockType` | `FAQ`, `PRODUCT_IMPACT`, `ALTERNATIVES`, `POLICY` |
| `ChatStatus` | `ANSWERED`, `NEEDS_HUMAN`, `FALLBACK` |
| `SupportRequestStatus` | `OPEN`, `CLOSED` |
| `EmailStatus` | `PENDING`, `SENT`, `FAILED` |

### 8.1 Estado del chat (`ChatStatus`): regla de decisión

El Backend lo determina así, en este orden:

1. Hubo un fallo técnico (timeout, indisponibilidad, respuesta inválida o tope diario del agente alcanzado) → `FALLBACK`.
2. El IA Core devolvió `intent = HUMAN_HANDOFF` o al menos un motivo semántico en
   `escalation_reasons` → `NEEDS_HUMAN`. La solicitud explícita de atención humana
   aplica incluso con motivos vacíos y sin bloques de contexto.
3. En otro caso → `ANSWERED`.

### 8.2 `escalation_reasons`: enum y ownership

`escalation_reasons` es un array (puede haber varios a la vez) y es distinto de `status`: `status` dice dónde terminó la conversación y `escalation_reasons` dice **por qué**. Algunos motivos los genera el IA Core y otros el Backend, porque describen fallos de integración que el modelo no puede conocer.

| Origen | Motivos |
| --- | --- |
| **IA Core** (semánticos, solo dentro de una respuesta de éxito) | `LOW_CONFIDENCE`, `NO_CONTEXT_FOUND`, `OUT_OF_SCOPE` |
| **Backend** (técnicos / integración) | `AI_TIMEOUT`, `AI_UNAVAILABLE`, `INVALID_AI_RESPONSE` |

`INVALID_AI_RESPONSE` es responsabilidad del Backend: se asigna ante JSON malformado, un HTTP 200 que viola el esquema, una respuesta inutilizable o el error controlado `502 AI_OUTPUT_INVALID` después de aplicar la política de reintento. El IA Core **nunca** devuelve motivos técnicos dentro de un payload de éxito.

**Regla arquitectónica final:** el IA Core reporta los motivos derivados del análisis del mensaje; el Backend construye el conjunto final de `escalation_reasons`, incorporando esos motivos y cualquier condición técnica detectada.

**Umbral de confianza:** `AGENT_CONFIDENCE_THRESHOLD = 0.70` (configurable; valor inicial). `confidence.global < AGENT_CONFIDENCE_THRESHOLD` → `LOW_CONFIDENCE`.

---

## 9. Módulo de Impacto Ambiental

El Backend es el único dueño del cálculo (`ImpactService`). Ningún otro servicio calcula ni "corrige" cifras. Todo valor es una **estimación** y así se presenta.

### 9.1 Datos que declara la marca (`impact-inputs`)

| Campo | Regla |
| --- | --- |
| `materials[]` | Lista de `{ material_code, mass_kg }`. `material_code` sale de un catálogo cerrado (`materials`); `mass_kg` > 0 con hasta 3 decimales. |
| `packaging[]` | Igual que `materials[]`, para el empaque. Puede ser `[]` solo si se marca `no_packaging = true`. |
| `origin_country` | Código ISO 3166-1 alfa-2; debe tener fila en `country_distances` para el modo elegido. |
| `transport_mode` | `TransportMode`. |
| `declared_footprint_kg_co2e` | Opcional. Cifra propia de la marca (de materiales y fabricación). Reemplaza el cálculo de materiales y empaque. |

La **marca no escribe distancias**. Si necesita un material o un origen que no existe, lo solicita por solicitud de soporte y un PLATFORM_ADMIN lo agrega con su factor.

### 9.2 Fórmula (por unidad y por país de destino `c`)

```text
E_materiales = Σ ( masa_kg_i × FE_material_i )                      [kg CO2e]
E_empaque    = Σ ( masa_kg_j × FE_material_j )                      [kg CO2e]
masa_total   = Σ masa_kg_i + Σ masa_kg_j                            [kg]
E_transporte(c) = ( masa_total / 1000 ) × D(origen, c, modo) × FE_transporte(modo)
                                                                     [kg CO2e]
E_total(c)   = E_materiales + E_empaque + E_transporte(c)
```

- `FE_material` en kg CO2e por kg; `FE_transporte` en kg CO2e por tonelada-kilómetro; `D` en kilómetros, de la tabla `country_distances` (aproximación entre países; no se calcula por ruta).
- Con `declared_footprint_kg_co2e`: `E_total(c) = declared + E_transporte(c)`.
- Cálculo con 3 decimales; presentación con 2 (`HALF_UP`). `kg_co2e_per_unit` debe ser estrictamente mayor que cero; masa y factores no pueden ser negativos.
- Se guarda un resultado por producto y país **habilitado** en `product_impact`.

### 9.3 Calidad del dato (`ImpactQuality`)

| Valor | Significa |
| --- | --- |
| `ESTIMATED` | Calculado por la plataforma a partir de materiales, empaque, origen y transporte declarados. |
| `DECLARED` | La marca aportó su propia cifra, sin verificación. |
| `VERIFIED` | La marca aportó su cifra y existe una certificación `LCA_REPORT` en estado `VERIFIED` vinculada al producto. |

### 9.4 Nivel de impacto (`ImpactLevel`)

`r = E_total / línea_base_categoría`. Umbrales en `impact_config` (valores iniciales editables por PLATFORM_ADMIN):

| Nivel | Regla |
| --- | --- |
| `NEUTRAL` | El producto tiene una certificación `CARBON_NEUTRAL` en estado `VERIFIED` y no vencida. Se muestra siempre junto con la huella bruta. Tiene prioridad sobre los demás. |
| `LOW_IMPACT` | `r ≤ LOW_MAX_RATIO` (0,75) |
| `MEDIUM_IMPACT` | `LOW_MAX_RATIO < r ≤ MEDIUM_MAX_RATIO` (1,25) |
| `HIGH_IMPACT` | `r > MEDIUM_MAX_RATIO` |
| `UNRATED` | La categoría no tiene línea base vigente |

### 9.5 Factores de emisión y líneas base

- Los factores viven en **conjuntos versionados** (`emission_factor_sets`, p. ej. `2026.1`). Solo uno está activo. Cada factor guarda `source_name`, `source_year` y `notes`.
- **Fuente base:** datos públicos abiertos de factores de conversión de gases de efecto invernadero (DEFRA/DESNZ del Reino Unido). La EPA de EE. UU. es un **fallback planificado para una fase posterior**; no forma parte del set `2026.1`, que se documenta con DEFRA. Producto verifica la licencia de uso al cargar el conjunto y deja constancia en el issue de carga; ningún factor se publica sin fuente registrada.
- Activar un conjunto nuevo (`POST /admin/emission-factor-sets/{version}/activate`) dispara el **recálculo de todo el catálogo** en una tarea del Backend. Los pedidos existentes **no cambian** (snapshot).
- Las líneas base por categoría (`category_baselines`) se versionan con el conjunto de factores y guardan su fuente y año.
- Cada línea base es la `E_total` de un **producto de referencia** de la categoría (calidad `ESTIMATED`), **no** el promedio del mercado. El set `2026.1` define un producto de referencia por categoría (`docs/product/environmental-factors-2026.1.md` §9).
- Cada producto de referencia se documenta con su **ficha** (descripción, unidad funcional, materiales/masa y condición de comparabilidad) en `docs/product/environmental-factors-2026.1.md` §9.1. La comparación de impacto solo es válida entre productos **funcionalmente comparables** dentro de la categoría.
- **Política de versionado (demo).** Factores, materiales, categorías y líneas base se versionan con el set. `country_distances` e `impact_config` son **datos globales de la demo** (clave natural única, sin `factor_set_version`): un cambio los sobrescribe. La reproducibilidad garantizada es la del **snapshot** (`product_impact`, `orders.impact_*`, `order_items`), no la del recálculo histórico. Versionar distancias y umbrales por set queda para una fase posterior (#11).

### 9.6 Reglas anti-greenwashing (obligatorias para el Frontend)

1. Toda cifra de huella muestra su `quality` y un enlace a la metodología. Para `DECLARED`, se identifica con claridad que la cifra fue declarada por la marca; para `ESTIMATED`, se identifica como estimación del MVP.
2. Se usa la expresión **"estimado frente a un producto de referencia de la categoría"** cada vez que se muestre ahorro (`avoided_vs_baseline_kg_co2e`). No se muestra ahorro sin línea base, y **no** se describe la línea base como "el promedio de la categoría" (§9.5).
3. Prohibido el lenguaje de ausencia total de emisiones ("libre de CO2", "cero emisiones"). `NEUTRAL` se describe como "compensado, según certificación verificada".
4. Los sellos solo se muestran en estado `VERIFIED` y no vencidos.
5. Un producto `HIGH_IMPACT` se muestra con la misma transparencia; no se oculta.

### 9.7 Reportes

- **Usuario:** `GET /me/impact` agrega los snapshots de pedidos `PAID` (no reembolsados): `total_footprint_kg_co2e`, `total_avoided_vs_baseline_kg_co2e`, número de pedidos y serie mensual. Cada cifra requiere datos de todos los pedidos del período correspondiente. Si falta alguno, se devuelve `null` para esa cifra. Sin pedidos, la huella total es cero y el ahorro es `null`.
- **Marca:** `GET /brand/metrics` entrega ventas, unidades, huella media ponderada y distribución por `ImpactLevel`.
- **Checkout:** `POST /api/v1/checkout/quote` devuelve impacto estimado e importes antes de crear el pedido. Al confirmar, Backend revalida y conserva `impact_summary` como snapshot del pedido.

### 9.8 Recomendaciones y alternativas (v1)

Reglas SQL, sin aprendizaje automático: productos `ACTIVE` de la **misma categoría**, con stock en el país, con `E_total` menor que el del producto de referencia, ordenados por menor huella y desempate por precio. Máximo 3. La misma consulta alimenta a la ficha y a los bloques `ALTERNATIVES` del agente; el agente solo las redacta.

---

## 10. Pagos con Mercado Pago

### 10.1 Puerto y adaptador

El negocio depende de `PaymentProvider` (`createCheckout`, `getPayment`, `refund`, `verifyWebhook`), nunca de Mercado Pago directamente. `MercadoPagoAdapter` encapsula HTTP, timeouts y reintentos. Una pasarela adicional es una fase posterior y solo agrega un adaptador.

**Decisión:** Checkout Pro con redirección. **Por qué:** los datos de tarjeta nunca tocan nuestros sistemas, lo que reduce el alcance de seguridad de pagos y permite probar la compra sin integrar ni almacenar datos de pago.

### 10.2 Credenciales del país de demo

Para la demo se configuran `MP_ACCESS_TOKEN` y `MP_WEBHOOK_SECRET` para el único país elegido. El checkout se habilita solo cuando existen credenciales de prueba, precios, tarifa de envío y datos ambientales; el Backend no expone compras en una configuración incompleta.

### 10.3 Creación del pago

La preferencia incluye: `external_reference = order.id`; los ítems con precio e importe de moneda del país; `notification_url` con `?country=`; `back_urls` hacia `/checkout/result?order=<id>`; correo del comprador; y expiración de 30 minutos. Se usa el identificador del pedido como clave de idempotencia de la llamada.

### 10.4 Webhook: pasos obligatorios

1. Verificar la firma HMAC-SHA256 de Mercado Pago con el secreto del país y rechazar timestamps a más de 300 segundos del reloj local. Si falla: `401` y no se procesa nada. La ventana sigue el SDK oficial de Mercado Pago; el reloj del servidor debe estar sincronizado.
2. **Consultar el pago** a Mercado Pago por su identificador. El cuerpo del webhook nunca es fuente de verdad.
3. Localizar el pedido por `external_reference`. Si no existe: responder `200`, registrar `IGNORED_UNKNOWN_ORDER` y no reintentar.
4. **Idempotencia:** consultar `provider_events` por `(provider, provider_payment_id, provider_status, provider_updated_at)`. Un resultado final ya registrado (`PROCESSED`, `IGNORED_UNKNOWN_ORDER` o `IGNORED_UNMAPPED`) no repite efectos. El resultado `RETRYABLE_REFUND` permite procesar otra vez una notificación repetida cuyo reembolso siga en `REQUESTED`.
5. No mantener una transacción exterior durante el manejador ni durante llamadas al proveedor. Las transiciones bloquean la fila del pedido (`SELECT ... FOR UPDATE`) y se aplican solo si avanzan según la sección 7. Un evento viejo que llega tarde no retrocede un estado; dos aprobaciones concurrentes son seguras e idempotentes.
6. Actualizar pago, pedido, stock reservado y entregas en la transacción de transición. Para un pago tardío sin stock, revertir la transacción de nueva reserva; registrar la solicitud de reembolso en otra transacción, llamar al proveedor fuera de una transacción y guardar su resultado en una transacción breve. La clave `late-payment-no-stock:<order_id>` se reutiliza en cada intento.
7. Registrar el resultado del evento en una transacción breve al terminar el manejo. La clave única absorbe notificaciones concurrentes idénticas y todas las solicitudes de reembolso usan `late-payment-no-stock:<order_id>`. Si el reembolso queda `REQUESTED` por timeout, error o respuesta no terminal, guardar `RETRYABLE_REFUND`. Un rechazo explícito del proveedor queda `FAILED` y el evento `PROCESSED`: no se reintenta con cada webhook duplicado. Una persona puede iniciar una nueva consulta y recuperación mediante la sincronización bajo demanda. Si falla la lectura del proveedor o la persistencia, responder `500` para que Mercado Pago reintente.
8. Responder `200` tras persistir el resultado final o reintentable.

**Pago tardío sobre un pedido `EXPIRED`:** dentro de la ventana definida en configuración, intentar reservar de nuevo el stock. Si alcanza, el pedido pasa a `PAID`. Si no, el Backend solicita un reembolso idempotente (`LATE_PAYMENT_NO_STOCK`), conserva el pedido como `EXPIRED` y muestra el resultado al cliente. Este flujo de seguridad pertenece a la demo; los reembolsos solicitados por administradores y la conciliación programada quedan para sus tickets posteriores.

### 10.5 Reconciliación

En la demo, el endpoint `POST /orders/{id}/sync` permite a la persona volver a consultar el estado con Mercado Pago y entrega el pago verificado al manejador idempotente compartido (`PaymentEventHandler`). El webhook definido en #19 consulta el pago directamente con Mercado Pago y entrega su resultado al mismo manejador; la verificación de firma y la deduplicación de `provider_events` pertenecen al controlador/adaptador del webhook. La conciliación periódica queda fuera de la demo; el recorrido funciona con webhook y sincronización bajo demanda.

### 10.6 Reembolsos administrativos — posterior a la demo

La demo solo implementa el reembolso idempotente por pago tardío sin stock descrito en §10.4. Reembolsos iniciados por administradores, reposición de stock y devoluciones quedan fuera de esta entrega.

---

## 11. Inventario y Reservas

### 11.1 Modelo

Cada SKU guarda `stock_on_hand` y `stock_reserved`. `disponible = stock_on_hand − stock_reserved`. Restricción en base de datos: `CHECK (stock_reserved >= 0 AND stock_reserved <= stock_on_hand)`.

### 11.2 Reserva atómica

Dentro de la transacción de checkout, para cada línea **ordenada por `sku_id`** (evita interbloqueos):

```sql
UPDATE product_skus
   SET stock_reserved = stock_reserved + :qty
 WHERE id = :sku_id
   AND stock_on_hand - stock_reserved >= :qty;
```

Si alguna actualización no afecta una fila, se revierte toda la transacción y se responde `409 INSUFFICIENT_STOCK` con `details` por línea. Al quedar `PAID`: `stock_on_hand -= qty` y `stock_reserved -= qty`. Al quedar `EXPIRED` o `CANCELLED`: `stock_reserved -= qty`. Cada paso se refleja en `stock_reservations` (`HELD`, `CONSUMED`, `RELEASED`).

### 11.3 Vencimiento

- Reserva inicial: `RESERVATION_TTL_MINUTES = 30` (valor inicial).
- Cuando Mercado Pago informa un pago `PENDING` con comprobante en efectivo y fecha de expiración, la reserva se **extiende** hasta esa fecha más una hora.
- Una tarea cada 5 minutos libera reservas vencidas. **Antes de expirar un pedido, consulta a Mercado Pago**: si hay un pago pendiente vigente, extiende en lugar de expirar. Es idempotente y también corre al arrancar.

### 11.4 Edición por la marca (#25)

La demo carga el stock inicial como dato reproducible y permite ajustes por BRAND_ADMIN desde el panel. El stock no puede quedar por debajo de las reservas existentes.

Para MX el inventario es compartido por SKU. El país del pedido debe estar habilitado y el SKU debe tener precio en ese país. El ajuste recibe `stock_on_hand` y devuelve `stock_on_hand`, `stock_reserved` y `available_quantity`.

El servicio de inventario reserva las líneas persistidas del pedido dentro de la transacción del checkout. Consumo, liberación y nueva reserva por pago tardío deben ejecutarse en la misma transacción que la transición del pedido. La tarea de vencimiento consulta el puerto `ReservationPaymentProbe` antes de liberar. Sin un adaptador de consulta disponible, o ante un fallo, conserva la reserva para el siguiente intento. El checkout y la conexión al proveedor se implementaron en #18; el webhook y la sincronización de pagos se implementan en #19.

---

## 12. Human-in-the-Loop

### 12.1 Verificación de certificaciones — posterior a la demo (#14)

La demo muestra una certificación solo si la fuente ya fue verificada y está vigente; no ofrece carga ni panel de revisión. La revisión humana, documentos privados y su trazabilidad se implementan desde #14.

### 12.2 Escalamiento humano del agente

En la demo, cuando `handoff.offered = true`, el Frontend muestra `ecoshop.marketplace@gmail.com`, canal elegido para esta demo, mediante un enlace `mailto:`. Este enlace abre el cliente de correo de la persona; EcoShop no envía ni confirma la recepción y no crea una solicitud persistida. El formulario de contacto y su cierre administrativo se definen después en #21 y #26; no se crea un sistema de tickets.

---

## 13. Autenticación y Autorización

### 13.1 Proveedor

Auth0. El Frontend usa el SDK SPA con Authorization Code + PKCE y mantiene los tokens fuera de `localStorage`. El Backend valida firma, emisor, audiencia y expiración. Para la demo se configura y prueba un método de inicio de sesión; no se condiciona el alcance a un proveedor social concreto.

**Claims:** una Action de Auth0 agrega `https://ecoshop.app/email` y `https://ecoshop.app/email_verified` al token de acceso.

### 13.2 Roles (dueño: Backend)

Auth0 solo identifica a la persona. Los roles viven en la base de datos:

- Toda persona autenticada es `CUSTOMER`.
- `BRAND_ADMIN`: existe una fila en `brand_members` (`OWNER` o `MANAGER`), a lo sumo una por cuenta (`UNIQUE (user_id)`). Solo opera sobre **su** marca; el identificador de marca nunca se acepta del cliente, se resuelve por la pertenencia.
- `PLATFORM_ADMIN`: `users.is_platform_admin = true`. El primer administrador se crea con la variable `BOOTSTRAP_PLATFORM_ADMIN_EMAILS` en el primer inicio de sesión con correo **verificado**; los demás los promueve otro PLATFORM_ADMIN.

Los paneles se separan por función. La empresa registra su marca y espera la aprobación de plataforma antes de publicar productos. Sus miembros gestionan únicamente su propia marca. Plataforma administra el sitio, aprueba empresas y puede gestionar productos de cualquier marca. El cliente gestiona su cuenta y compras, con sesión obligatoria para comprar, sin funciones administrativas. El recorrido se entrega en #25, #45 y #15.

Al aplicar V12, se prioriza una membresía `OWNER` y después la más antigua (`created_at`, con `id` como desempate) para cada cuenta con varias marcas. La migración se detiene sin eliminar membresías si esta política deja sin propietario a una marca que actualmente tiene alguno; el equipo debe resolver el conflicto de propiedad y volver a desplegar. Las marcas y sus demás datos no se eliminan.

### 13.3 Invitaciones de marca

La gestión de miembros e invitaciones para el recorrido de catálogo se entrega en #45 y #25. La demo requiere una cuenta de marca habilitada. El token se guarda como hash único y cada token identifica una única invitación; la pertenencia resultante respeta la política de una marca por cuenta.

Un propietario puede emitir una invitación `OWNER` para una persona que ya es `MANAGER` de esa marca. Al aceptarla, se promueve a `OWNER`; aceptar una invitación del mismo rol conserva la membresía y una invitación `MANAGER` nunca degrada a un `OWNER`. La respuesta y la auditoría reflejan el rol persistido; la promoción registra `BRAND_MEMBER_ROLE_CHANGED`. Aceptar una invitación a otra marca sigue respondiendo `409 INVALID_BRAND_STATE`.

### 13.4 Seguridad de cuentas

- Las cuentas CUSTOMER usan tokens de acceso de corta duración; el Backend valida la identidad y autoriza cada solicitud sobre datos propios.
- La vinculación de proveedores, passkeys y auditoría de acciones administrativas pertenecen a #7, #14, #25 y #26, posteriores a la demo.
- CORS: cada entorno acepta únicamente los orígenes exactos del Frontend configurados para ese entorno; no se usan comodines con credenciales.

### 13.5 Privacidad y eliminación de cuenta

La eliminación durable de cuenta se define en #7 y se implementa como capacidad posterior a la demo. La demo minimiza datos y no persiste el historial del agente.

---

## 14. Imágenes y Documentos (ImageKit)

La demo permite gestionar imágenes públicas de producto desde el panel, mediante subida a ImageKit o registro de imágenes existentes de ImageKit. Se admiten inicialmente JPEG, PNG, WebP y AVIF, con un límite configurable de 5 MiB por archivo (#46). La base de datos solo guarda referencias (`file_id`, `file_path`), dimensiones, texto alternativo y posición, nunca binarios ni URLs completas. La gestión de documentos privados continúa en #14.

`POST /api/v1/uploads/auth` exige una persona miembro de marca o `PLATFORM_ADMIN`; si recibe `product_id`, verifica acceso al producto. Backend firma con HMAC-SHA1 el token aleatorio de un solo uso concatenado con la expiración Unix usando `IMAGEKIT_PRIVATE_KEY`. `IMAGEKIT_PUBLIC_KEY` acompaña la firma al navegador. El TTL por defecto es 300 segundos y debe ser menor a una hora. La autorización no concede a clientes acceso a cargas. La solicitud firma un folder fijo `products` y el proveedor aplica checks de MIME y tamaño además de la validación inmediata del navegador. Las claves se configuran solo en Backend; `NEXT_PUBLIC_IMAGEKIT_URL_ENDPOINT` es la URL pública de entrega que configura Frontend.

### 14.2 Entrega

El Frontend arma `IMAGEKIT_URL_ENDPOINT + file_path` y aplica un marcador de posición si la imagen no carga. Todo `<img>` lleva texto alternativo. Las URLs firmadas de documentos privados no forman parte de la demo.

### 14.3 Cuota y huérfanos

El plan gratuito detiene la entrega al agotar el ancho de banda (límites de referencia: 20 GB al mes y 3 GB de almacenamiento). Si ImageKit falla o se agota la cuota, se muestra el marcador de la sección 14.2. La gestión de imágenes públicas de producto forma parte de la demo; la limpieza de documentos privados queda en #14.


## 15. Modelo Mínimo de Datos (PostgreSQL en Neon)

Todas las tablas usan `id uuid` (v7), `created_at` y `updated_at` (`timestamptz`, UTC), salvo las marcadas como append-only. El dinero es `NUMERIC(14,2)`. Las migraciones son Flyway **solo en SQL**, numeradas `V<n>__descripcion.sql`, y deben ser compatibles hacia atrás (agregar primero, eliminar después) para poder volver a una versión anterior.

### 15.1 Identidad y marcas

| Tabla | Campos clave | Notas |
| --- | --- | --- |
| `users` | `auth_subject` (único), `email`, `email_verified`, `display_name`, `is_platform_admin`, `deleted_at` | `auth_subject` es el `sub` de Auth0. |
| `addresses` | `user_id`, `country`, `recipient_name`, `line1`, `line2`, `city`, `state_region`, `postal_code`, `phone` | Campos requeridos y longitudes comunes (17.3). |
| `brands` | `slug` (único), `name`, `description`, `logo_file_id`, `logo_path`, `status` | |
| `brand_members` | `brand_id`, `user_id`, `role` (`OWNER`, `MANAGER`) | Único por `user_id` (una sola marca por cuenta) y por `(brand_id, user_id)`. |
| `brand_invitations` | `brand_id`, `email`, `role`, `token_hash`, `expires_at`, `accepted_at` | Solo se guarda el hash; `token_hash` es único. |

### 15.2 Catálogo

| Tabla | Campos clave | Notas |
| --- | --- | --- |
| `categories` | `slug`, `name`, `parent_id` | |
| `category_baselines` | `category_id`, `factor_set_version`, `kg_co2e_per_unit`, `source_name`, `source_year` | Línea base versionada. |
| `materials` | `code` (único), `name_es`, `kind` | Catálogo cerrado. |
| `products` | `brand_id`, `category_id`, `slug` (único), `name`, `description`, `status`, `origin_country`, `transport_mode`, `no_packaging`, `declared_footprint_kg_co2e` | |
| `product_materials` | `product_id`, `material_code`, `mass_kg`, `is_packaging` | |
| `product_skus` | `product_id`, `sku_code` (único), `attributes` (JSONB), `stock_on_hand`, `stock_reserved`, `active` | CHECK de la sección 11. |
| `product_prices` | `sku_id`, `country`, `currency`, `amount` | Único por `(sku_id, country)`; no representa cálculo fiscal. |
| `product_images` | `product_id`, `file_id`, `file_path`, `width`, `height`, `alt`, `position` | Sin URL completa. |
| `shipping_rates` | `brand_id`, `country`, `amount`, `free_over` | |

### 15.3 Impacto

| Tabla | Campos clave | Notas |
| --- | --- | --- |
| `emission_factor_sets` | `version` (único), `status` (`DRAFT`, `ACTIVE`, `RETIRED`), `published_at` | Solo uno `ACTIVE`. |
| `emission_factors` | `set_version`, `code`, `kind` (`MATERIAL`, `TRANSPORT`), `unit`, `value`, `source_name`, `source_year`, `notes` | |
| `country_distances` | `origin_country`, `destination_country`, `mode`, `distance_km` | |
| `impact_config` | `key`, `value` | `LOW_MAX_RATIO`, `MEDIUM_MAX_RATIO`. |
| `product_impact` | `product_id`, `country`, `footprint_kg_co2e`, `kg_materials`, `kg_packaging`, `kg_transport`, `declared_footprint_kg_co2e`, `quality`, `level`, `baseline_kg_co2e`, `factor_set_version`, `computed_at` | Escrita **solo** por `ImpactService`. Único por `(product_id, country)`. Con huella declarada, materiales y embalaje son `null` y se conserva la cifra declarada antes del transporte. |

### 15.4 Certificaciones

| Tabla | Campos clave | Notas |
| --- | --- | --- |
| `certifications` | `brand_id`, `type`, `status`, `issuer`, `certificate_number`, `valid_until`, `document_file_id`, `document_path`, `reject_reason`, `reviewed_by`, `reviewed_at` | Documento siempre privado. |
| `product_certifications` | `product_id`, `certification_id` | |
| `certification_review_history` | `certification_id`, `sequence`, `decision`, `snapshot` (JSONB), `occurred_at`, `actor_id` | **Append-only**; `sequence` creciente por certificación. |

### 15.5 Pedidos, pagos e inventario

| Tabla | Campos clave | Notas |
| --- | --- | --- |
| `orders` | `order_number` (único), `user_id`, `country`, `currency`, `status`, `items_total`, `shipping_total`, `total`, `shipping_address` (JSONB, copia), `impact_footprint_kg_co2e`, `impact_avoided_kg_co2e`, `factor_set_version`, `reservation_expires_at`, `refund_reason` | Dirección e impacto son **snapshots**. |
| `order_items` | `order_id`, `sku_id`, `product_id`, `brand_id`, `name`, `sku_attributes`, `quantity`, `unit_price`, `line_total`, `footprint_kg_co2e_unit`, `baseline_kg_co2e`, `impact_level` | Snapshot inmutable. |
| `order_fulfillments` | `order_id`, `brand_id`, `status`, `shipping_cost`, `tracking_code` | Una por marca; se crea al pasar a `PAID`. |
| `payments` | `order_id`, `provider`, `status`, `provider_preference_id`, `provider_payment_id`, `method`, `amount`, `approved_at` | |
| `refund_operations` | `order_id`, `payment_id`, `idempotency_key` (único), `status` (`REQUESTED`, `CONFIRMED`, `FAILED`), `provider_refund_id`, `attempts`, `last_error_code`, `updated_at` | Una operación total por pedido en v1; durable, idempotente y reconciliable. Clave única adicional por pedido evita un segundo reembolso total. |
| `payment_operational_alerts` | `order_id`, `alert_type`, `status` (`OPEN`, `RESOLVED`), `details`, `created_at`, `updated_at`, `resolved_at` | Alertas durables consultables para reembolsos sin confirmar e importes aprobados inconsistentes. Se resuelven al confirmar el reembolso o corregir la discrepancia. |
| `provider_events` | `provider`, `provider_payment_id`, `provider_status`, `provider_updated_at`, `processing_result`, `received_at` | **Append-only**. Clave única de idempotencia. |
| `stock_reservations` | `order_id`, `sku_id`, `quantity`, `status`, `expires_at` | |
| `idempotency_keys` | `key`, `user_id`, `request_hash`, `response_snapshot`, `expires_at` | Única por `(user_id, key)`; se purga a las 48 h. |
| `account_deletion_jobs` | `user_id`, `status` (`PENDING`, `COMPLETED`, `FAILED`), `attempts`, `last_error_code`, `created_at`, `updated_at` | Cola durable para borrar la identidad de Auth0 después de anonimizar los datos locales; conserva una marca de baja sin correo ni nombre durante el periodo de retención definido para los datos. |

### 15.6 Contenido, agente y soporte

| Tabla | Campos clave | Notas |
| --- | --- | --- |
| `faq_entries` | `question`, `answer`, `country_scope` (nullable), `published`, `search_vector` | Búsqueda de texto completo en español. |
| `articles` | `slug`, `title`, `body_markdown`, `published_at` | |
| `support_requests` | `email`, `name`, `message`, `country`, `status` | |
| `agent_interactions` | `occurred_at`, `country`, `intent`, `confidence_global`, `status`, `escalation_reasons`, `latency_ms`, `message_redacted` | Puede conservar el mensaje actual ya redactado y métricas de la interacción; se purga a los 30 días. No conserva la transcripción conversacional. |
| `email_outbox` | `type`, `to_address`, `payload` (JSONB), `priority`, `status`, `attempts`, `next_attempt_at`, `last_error_code`, `sent_at` | Sección 16. |
| `catalog_state` | `dirty_at`, `last_build_triggered_at` | Una sola fila. |
| `audit_log` | `actor_id`, `action`, `entity_type`, `entity_id`, `metadata`, `occurred_at` | **Append-only**; acciones de administración. |

### 15.7 Valores derivados que NO se guardan

| Campo canónico | Fuente |
| --- | --- |
| `handoff.offered` | `status != ANSWERED` |
| `in_stock`, `available_quantity` | `stock_on_hand − stock_reserved` |
| Resumen de entrega de un pedido | Estados de `order_fulfillments` |
| `payment.redirect_url` | Se reconstruye desde la preferencia mientras el pedido está en `PENDING_PAYMENT` |
| Certificaciones visibles de un producto | `certifications` en `VERIFIED` con `valid_until` futuro |

`product_impact.level` y `quality` **sí** se guardan (se filtran y ordenan por ellos) pero solo `ImpactService` los escribe; se recalculan ante cambios de insumos, conjunto de factores, líneas base, umbrales y certificaciones.

### 15.8 Retención y tamaño (Neon gratis: 1 GB)

La demo conserva claves de idempotencia por 48 horas y eventos de proveedor/auditoría solo durante el periodo requerido para revisar la compra de prueba. No guarda mensajes originales del agente ni crea una cola de correo. La retención de funciones posteriores se define en sus issues antes de implementarlas. Conexiones: pool máximo de 5, con un reintento al despertar de Neon.

---

## 16. Correo transaccional — posterior a la demo (#21)

La demo comunica estado de compra en pantalla y en “Mi cuenta”; no depende del correo. El widget muestra un canal externo de contacto y no afirma que haya enviado una solicitud. La integración de #21 usa **EmailJS como API de orquestación**, con un servicio **Gmail conectado** para la entrega final. El Backend llama EmailJS detrás de `EmailPort`; no integra Gmail API. La outbox, salud y operación están descritas en [`docs/backend/support-email.md`](docs/backend/support-email.md).

La configuración acordada para el primer despliegue es **EmailJS Free + Gmail estándar**. Sus cuotas se acumulan: EmailJS permite 200 solicitudes mensuales y su endpoint REST `/send` limita a una solicitud por segundo; Gmail estándar publica hasta 500 mensajes salientes por día por cuenta, incluidos los enviados fuera de EcoShop. Por ello, el límite efectivo es la cuota mensual restante de EmailJS junto con la cuota diaria restante de Gmail. El worker coordina la tasa de 1/s entre instancias. Al agotar la cuota mensual EmailJS indica que descarta las solicitudes adicionales. La aceptación HTTP del proveedor no garantiza que el mensaje llegue a la bandeja del destinatario.

---

## 17. País, moneda y precios de demo

### 17.1 Configuración para la demo

La configuración activa un solo país de demo: **México (`MX`)**, moneda **`MXN`** (decisión de Producto, set ambiental `2026.1`). El país y su moneda se leen de configuración; no se implementan reglas legales, fiscales, de idioma ni validaciones postales específicas. La verificación operativa de credenciales de prueba, precios y tarifas se registra en #30.

### 17.2 Precios, impuestos y envíos

- El catálogo de demo usa precios y moneda de la configuración activa; no hay conversión automática.
- Se muestran los importes provistos para la demo. No se calcula ni se declara cumplimiento de impuestos o facturación.
- Un producto o SKU sin precio, stock o tarifa de envío configurados no se puede comprar.
- El checkout vuelve a validar los importes confirmados y exige confirmación nueva ante cambios (`PRICE_CHANGED`).
- El envío usa la tarifa cargada para la demo; no se integran paqueterías.

### 17.3 Direcciones

Campos comunes: `recipient_name`, `line1`, `line2`, `city`, `state_region`, `postal_code`, `phone`. Se validan campos obligatorios y límites de longitud; la demo no impone patrones postales de cada país.

### 17.4 Idioma

La interfaz y el agente de demo están en español. Los importes usan la moneda configurada para el único país habilitado.

---

## 18. Manejo de Errores, Timeout y Fallback

### 18.1 Política Backend → IA Core

La política del chat usa un timeout de 8 segundos por intento y un presupuesto total Backend→IA Core de 18 segundos, incluido un único reintento inmediato. El IA Core usa un timeout de 7 segundos para Gemini y no implementa reintentos propios; el Backend controla el presupuesto total. Solo se reintentan timeout, fallo de conexión y respuestas 5xx, únicamente si queda presupuesto. El Frontend usa un deadline de 20 segundos; al agotarlo muestra el fallback. El NFR p95 ≤ 8 segundos aplica a respuestas exitosas con servicios ya despiertos; las capas gratuitas no garantizan ese objetivo durante arranques en frío.

| Resultado del intento | ¿Retry si queda un intento? | Motivo si no se obtiene éxito |
| --- | --- | --- |
| Timeout | Sí | `AI_TIMEOUT` |
| Fallo de conexión | Sí | `AI_UNAVAILABLE` |
| HTTP 502 `AI_OUTPUT_INVALID` | Sí (5xx) | `INVALID_AI_RESPONSE` |
| HTTP 503 `AI_PROVIDER_UNAVAILABLE` u otro 5xx | Sí | `AI_UNAVAILABLE` |
| HTTP 401 `UNAUTHORIZED_INTERNAL` | No | `AI_UNAVAILABLE` (y alerta: la clave interna está mal configurada) |
| HTTP 4xx, incluido `400 INVALID_REQUEST` | No | `INVALID_AI_RESPONSE` (se registra el detalle técnico) |
| HTTP 200 con JSON malformado o esquema inválido | No | `INVALID_AI_RESPONSE` |
| Otro resultado HTTP inutilizable (2xx distinto de 200, 3xx) | No | `INVALID_AI_RESPONSE` |
| HTTP 200 válido | No | Backend evalúa la intención y los motivos semánticos según §8.1 |

Si el segundo intento tiene éxito, se descarta el motivo técnico del primero. Si no, lo determina el último intento. Ante un fallo definitivo, el Backend responde **HTTP 200 con `status = FALLBACK`** (sección 6.3). Un fallo de la propia base de datos devuelve el error HTTP correspondiente, nunca un éxito ficticio.

**Tope diario del agente:** `AGENT_DAILY_LIMIT = 500` mensajes al día (valor inicial) protege la cuota gratuita de Gemini; al alcanzarlo, las respuestas pasan a `FALLBACK` con `AI_UNAVAILABLE`. **Límites por uso:** 20 mensajes por hora por sesión y 60 por hora por IP (`429 RATE_LIMITED` con `Retry-After`).

**Validación de cifras:** antes de devolver `answer`, el Backend comprueba que toda cifra de kg CO2e aparezca en el contexto enviado; si no, descarta la respuesta y aplica `FALLBACK` con `INVALID_AI_RESPONSE`.

### 18.2 Política Backend → Mercado Pago

Timeout de 10 segundos. Se reintentan lecturas una vez; la creación de preferencias y los reembolsos usan claves idempotentes estables y solo se repiten con la misma clave. Falla definitiva → `502 PAYMENT_PROVIDER_ERROR`. Si no se puede confirmar el reembolso por pago tardío, queda en `REQUESTED`, el Backend conserva el estado y la clave, registra una alerta operativa y muestra que el reembolso sigue en proceso. La conciliación periódica es posterior a la demo.

### 18.3 Consistencia PostgreSQL ↔ Mercado Pago (sin transacción distribuida)

1. Validar la solicitud y la idempotencia.
2. **Transacción 1:** crear pedido, ítems, snapshots y reservas; confirmar.
3. Crear la preferencia en Mercado Pago.
4. **Éxito:** transacción 2 guarda el pago y la URL; responder `201`. Si no se puede persistir, el mismo `Idempotency-Key` vuelve a consultar/reutilizar la preferencia y completa la transacción sin reservar stock otra vez.
5. **Fallo definitivo:** transacción de compensación (pedido `CANCELLED`, liberar stock) y `502 PAYMENT_PROVIDER_ERROR`.
6. **Caída entre los pasos 2 y 4:** el pedido queda `PENDING_PAYMENT` con su reserva; la tarea de vencimiento la libera a los 30 minutos (sección 11.3). Una repetición con la misma `Idempotency-Key` reintenta el paso 3.

### 18.4 Neon, Render e ImageKit

- **Neon dormido:** la primera consulta puede tardar algunos cientos de milisegundos; se reintenta una vez la conexión.
- **Render reiniciado o desplegando:** el Frontend reintenta lecturas con espera creciente (1 s, 3 s, 8 s) y, pasados 4 s, muestra "Estamos despertando el servidor". Al entrar al carrito dispara una llamada a `/health/live` para calentar el servicio.
- **ImageKit caído o sin cuota:** marcador de posición, sin imágenes rotas (sección 14.2).

### 18.5 Matriz de degradación

| Si falla… | Efecto | Comportamiento |
| --- | --- | --- |
| IA Core o Gemini | Sin agente | `FALLBACK` con FAQ y canal externo de contacto; la tienda sigue vendiendo. |
| ImageKit | Sin imágenes | Marcadores de posición; se puede seguir comprando. |
| Mercado Pago | Sin pagos nuevos | `502 PAYMENT_PROVIDER_ERROR`; no se crean pedidos colgados. |
| Neon | Sin datos | El Backend responde `503`; el Frontend muestra el sitio pre-generado con aviso. |
| Backend (Render) | Sin API | El sitio estático sigue visible; compras y precios en vivo no disponibles hasta reiniciar. |

---

## 19. Despliegue, Entornos y Plataformas

### 19.1 Plataformas y salida de emergencia

Los valores de infraestructura se verificaron el 9 de diciembre de 2026; las cuotas de correo se verificaron el 31 de diciembre de 2026 con los enlaces de [`docs/backend/support-email.md`](docs/backend/support-email.md). Las cuotas de proveedores pueden cambiar y deben revisarse en los dashboards antes de habilitar envíos. Todas las plataformas se crean sin tarjeta.

| Plataforma | Uso | Límite que importa | Mitigación | Primer pago si se supera |
| --- | --- | --- | --- | --- |
| Render (cuenta #1) | Backend | 750 horas al mes por cuenta; 512 MB y 0,1 CPU; se duerme a los 15 min sin tráfico; puede reiniciar en cualquier momento | Imagen nativa, UptimeRobot cada 5 min, un solo servicio por cuenta | Instancia de pago de Render (desde unos 7 USD al mes) |
| Render (cuenta #2) | IA Core | Los mismos | Los mismos | Igual |
| Cloudflare Pages | Frontend | 500 builds al mes | Reconstrucción con espera mínima de 3 h | Plan de pago de Cloudflare |
| Neon | Base de datos | 1 GB; 100 horas de cómputo por proyecto; historial de 6 horas | `/health/live` sin base; purga de datos | Neon Launch |
| ImageKit | Imágenes y documentos | 20 GB de ancho de banda al mes y 3 GB de almacenamiento; la entrega se detiene al agotar | Ver 14.3 | Plan Lite de ImageKit |
| EmailJS | API de orquestación de correo (#21) | Configuración acordada: plan Free, 200 solicitudes mensuales; REST `/send`: 1 solicitud por segundo | Outbox, coordinación global a 1/s, reintentos transitorios y revisión manual ante resultado ambiguo | Plan Personal (publica 2 000 solicitudes mensuales) si el volumen supera Free |
| Gmail estándar conectado en EmailJS | Servicio de entrega final (#21) | Hasta 500 mensajes salientes al día por cuenta, compartidos con el uso fuera de EcoShop | Revisar cuota diaria restante; EmailJS Free mantiene además el límite mensual indicado arriba | Migrar a un proveedor transaccional dedicado si el volumen lo requiere |
| Gemini (gratis) | Agente | Cuota variable; los prompts del plan gratuito pueden usarse para mejorar productos de Google | Sin datos personales hacia el modelo; tope diario | Plan de pago de Gemini |
| Auth0 | Identidad | 25 000 usuarios activos al mes | — | Plan de pago de Auth0 |
| GitHub | Código fuente | Repositorio público | Repositorio público | — |

**Orden de gasto recomendado cuando haya ingresos:** (1) instancia de pago para el Backend, (2) dominio propio (~10–15 USD al año) y correo transaccional, (3) Neon Launch, (4) instancia de pago para el IA Core, (5) ImageKit Lite, (6) Gemini de pago.

**Riesgo asumido del prototipo:** las dos cuentas de Render usan sus propias cuotas gratuitas; Render indica que sus instancias gratuitas no son para uso comercial de producción, pero sirven para este prototipo y sus demostraciones. Las cuentas se abren con identidades reales del proyecto. Si Render suspende una cuenta, se aplica el primer paso del orden de gasto. La falta de dominio propio implica que, cuando el Gmail conectado deje de ser viable, se necesitará comprar uno y evaluar un proveedor transaccional dedicado.

### 19.2 Imagen y despliegue

- **Backend:** la imagen multi-stage compila con Maven y GraalVM Community 25, empaqueta el ejecutable nativo en Debian slim y arranca con `-Xmx320m`. El mismo `Dockerfile` se usa localmente y en Render; la publicación y el despliegue continúan manuales desde la plataforma elegida. Ejecuta las pruebas Java antes de desplegar.
- **IA Core:** su imagen Docker de Python se construye y despliega manualmente.
- **Arranque:** `-Xmx` explícito en el comando (valor inicial 320 m); objetivos en la sección 20.
- **Frontend:** Cloudflare Pages aloja el frontend. El equipo publica manualmente las versiones de demo desde la plataforma.
- **Despliegue de demo estable:** se realiza manualmente después de aprobar el PR hacia `main`.
- **Secretos:** solo en variables de entorno de Render y Cloudflare. Nunca en Git. Incluye `AUTH0_M2M_CLIENT_ID`, `AUTH0_M2M_CLIENT_SECRET` y `AUTH0_M2M_AUDIENCE` con scopes mínimos de borrado de usuarios. `.env.example` lleva solo valores falsos.

### 19.3 Entornos

| Entorno | Qué es | Backend | Datos |
| --- | --- | --- | --- |
| Local | Cada persona, con Docker Compose | Local | Base Neon de desarrollo |
| `develop` | Integración y demo de trabajo | despliegue manual con credenciales de **prueba** de Mercado Pago | Base de demo |
| `main` | Versión estable de la demo (entorno de demo estable; no es servicio comercial) | despliegue manual de demo estable | Base para la demo |

**Flujo de demo:** el equipo valida y despliega manualmente desde la rama acordada para cada entrega, conservando credenciales de prueba. No se crea un segundo staging para el MVP.

### 19.4 Recuperación

La recuperación de la base de datos depende de las opciones del proveedor.

---

## 20. Requisitos No Funcionales Verificables

| Categoría | Requisito medible | Cómo se verifica |
| --- | --- | --- |
| Rendimiento (web) | LCP p75 ≤ 2,0 s en móvil 4G en catálogo y ficha | Lighthouse antes de cada hito y datos de campo |
| Rendimiento (API) | Lectura de catálogo en caliente p95 ≤ 800 ms; creación de checkout p95 ≤ 3 s; respuesta del agente p95 ≤ 8 s (sin contar `FALLBACK`) | Pruebas de carga con k6 en el servicio desplegado |
| Arranque | Backend nativo listo en ≤ 20 s; memoria en reposo ≤ 250 MB y bajo carga ≤ 350 MB | Medición en Render |
| Disponibilidad | Objetivo de 99 % mensual, sin SLA contractual (plataformas gratuitas) | UptimeRobot |
| Seguridad | Sin secretos en Git; push protection activado; dependencias vigiladas con Dependabot; cabeceras de seguridad (CSP, HSTS); revisión OWASP Top 10 por hito | Checklist de hito |
| Privacidad | Minimización de datos; aviso simple de prototipo; sin datos personales en logs ni hacia Gemini después de la redacción; chat de demo sin datos sensibles reales | Revisión funcional por hito; esta arquitectura no declara cumplimiento comercial o legal de producción |
| Accesibilidad | WCAG 2.2 AA; navegación completa con teclado; foco visible; contraste AA; `prefers-reduced-motion`; sin violaciones críticas ni serias de axe en las páginas clave | axe y revisión manual por hito |
| Sostenibilidad digital | Modo oscuro (`prefers-color-scheme` y selector manual); imágenes en formato moderno por ImageKit; miniaturas ≤ 150 KB y fichas ≤ 400 KB por imagen; JS inicial ≤ 170 KB comprimido por ruta; sin reproducción automática | Lighthouse y revisión de peso |
| Observabilidad | Logs en JSON con `request_id` y sin datos personales; `/health/live`, `/health/ready` | Revisión en Render |
| Mantenibilidad | Contrato OpenAPI primero; cobertura mínima del 70 % de líneas en reglas de dominio (impacto, inventario, pagos); migraciones SQL compatibles hacia atrás | Reporte de pruebas en el PR |

---

## 21. Responsabilidades por Squad

### Squad Backend & Cloud

**Stack:** Java 25, Spring Boot 4.1.3, GraalVM nativo, PostgreSQL (Neon), Flyway, Docker.

- Demo: API pública de catálogo, precios y stock; perfiles CUSTOMER y direcciones; cotización, checkout idempotente, reserva, Mercado Pago, webhook y sincronización bajo demanda; cálculo de impacto; puerta Backend para IA, límites y fallback.
- Contrato Backend ↔ IA Core: normalización, validación de la respuesta, política de timeout, reintento y fallback, y la construcción final de `escalation_reasons`.
- Migraciones, contratos OpenAPI, datos de demo reproducibles, health, secretos y despliegue manual. Trabajos durables para vencer reservas y procesar pagos tardíos de forma idempotente.
- El catálogo administrativo y las imágenes públicas de producto forman parte de la demo (#25). Email, certificaciones y operaciones administrativas ajenas al catálogo conservan sus tickets posteriores (#14, #21 y #26). Los reembolsos administrativos y la reconciliación programada quedan fuera de la demo.
- Configuración de Render, Neon, Cloudflare y UptimeRobot; validación y despliegue manuales.

### Squad IA Core

**Stack:** Python 3.12 o superior, FastAPI, Pydantic v2, Google Gemini API.

- Implementar `POST /api/v1/ai/chat` según la sección 5, incluidos `502 AI_OUTPUT_INVALID` y `503 AI_PROVIDER_UNAVAILABLE`.
- Pipeline: ingesta → clasificación de intención → redacción fundamentada → validación → puntuación de confianza.
- Confianza separada (`intent`, `grounding`, `global`) y reporte de motivos semánticos.
- Prompts versionados y **evals** con casos sintéticos que se ejecutan con un solo comando; protección contra inyección de prompt.
- Mock del contrato para que Backend y Frontend avancen en paralelo.

### Squad Frontend & UX

**Stack:** Next.js (exportación estática), React, TypeScript, Material UI, pnpm.

- Para la demo: catálogo, fichas, alternativas de menor huella, filtros, FAQ y contenido, carrito, checkout, autenticación y panel de gestión de catálogo según §0.3 y #25. El panel de operaciones permanece posterior a la demo.
- Widget del agente con estados `ANSWERED`, `NEEDS_HUMAN` y `FALLBACK`. En la demo, el contacto humano usa un canal configurado y no persiste solicitudes.
- Reglas anti-greenwashing de la sección 9.6, modo oscuro, WCAG 2.2 AA, estados de vacío, cargando y error en toda pantalla.
- *Loader* de imágenes de ImageKit, SDK de Auth0, consumo del cliente tipado generado desde OpenAPI.

### Squad Producto

**Gestión y QA**

- Cargar y documentar el conjunto inicial de factores de emisión, materiales, distancias y líneas base, **verificando la licencia de cada fuente**.
- Redactar FAQ suficientes para cubrir el guion de demo, explicar el método de impacto y orientar sobre la compra de prueba. Preparar el aviso de prototipo y el canal de contacto; no redactar lineamientos legales o fiscales locales.
- Generar casos de prueba sintéticos para los motivos semánticos del agente (`LOW_CONFIDENCE`, `NO_CONTEXT_FOUND`, `OUT_OF_SCOPE`) y coordinar con Backend e IA Core los escenarios controlados de fallo para los técnicos:
  - Mock del IA Core que tarda más que el timeout → `AI_TIMEOUT`.
  - Mock que responde 503 → `AI_UNAVAILABLE`.
  - Mock que responde JSON inválido → `INVALID_AI_RESPONSE`.
- Pruebas de compra con usuarios y credenciales de prueba de Mercado Pago; guion de la demo y el plan B.
- Coordinar el avance diario y mantener el `README.md` con el diagrama de arquitectura.

---

## 22. Contrato Mínimo de Errores HTTP

Formato común. `details` y `request_id` son opcionales:

```json
{
  "error": {
    "code": "INSUFFICIENT_STOCK",
    "message": "No hay stock suficiente para uno o más productos.",
    "details": [ { "sku_id": "0192f3a1-1111-7000-8000-000000000001", "available": 1 } ],
    "request_id": "0192f3a4-0001-7000-8000-000000000030"
  }
}
```

Los fallos de IA con fallback persistido siguen siendo `200 OK` con `status = FALLBACK` (sección 18). Cada respuesta incluye `X-Request-Id`. Toda respuesta acepta solo los campos públicos definidos en el contrato; nunca contiene tokens, claves internas, detalles de pagos ni datos de otro usuario.

| HTTP | Código |
| --- | --- |
| 400 | `INVALID_REQUEST`, `INVALID_FILE_TYPE`, `REVIEW_VALIDATION_FAILED`, `PRODUCT_VALIDATION_FAILED` |
| 401 | `UNAUTHENTICATED` |
| 403 | `FORBIDDEN`, `CAPTCHA_FAILED`, `INVITATION_EMAIL_MISMATCH` |
| 404 | `PRODUCT_NOT_FOUND`, `ORDER_NOT_FOUND`, `BRAND_NOT_FOUND`, `CERTIFICATION_NOT_FOUND`, `ADDRESS_NOT_FOUND` |
| 409 | `INSUFFICIENT_STOCK`, `PRICE_CHANGED`, `INVALID_ORDER_STATE`, `INVALID_REVIEW_STATE`, `INVALID_FULFILLMENT_TRANSITION`, `STOCK_BELOW_RESERVED`, `SLUG_ALREADY_EXISTS`, `IDEMPOTENCY_KEY_REUSED` |
| 413 | `FILE_TOO_LARGE` |
| 422 | `COUNTRY_NOT_ENABLED`, `ADDRESS_COUNTRY_MISMATCH` |
| 429 | `RATE_LIMITED` (con `Retry-After`) |
| 500 | `STORAGE_ERROR` (ImageKit), `PERSISTENCE_ERROR` (PostgreSQL) |
| 502 | `PAYMENT_PROVIDER_ERROR` |
| 503 | `SERVICE_UNAVAILABLE` |

`REVIEW_VALIDATION_FAILED` cubre el merge de una revisión que no cumple las invariantes de aprobación. `INVALID_REVIEW_STATE` rechaza revisiones repetidas o atrasadas desde cualquier estado distinto de `PENDING_REVIEW`. `INVALID_ORDER_STATE` cubre acciones sobre un pedido en un estado que no las permite (por ejemplo cancelar uno ya pagado). Los errores del IA Core usan el contrato separado de la sección 5 y se traducen según la sección 18; no se propagan como errores del Backend si se pudo producir el fallback.

---

## 23. Alcance y Exclusiones (Fuera de Alcance de la v1)

- **Liquidación y reparto de pagos a las marcas, y facturación fiscal.** EcoShop cobra como único vendedor; la plataforma registra ventas por marca. La liquidación, las retenciones y la facturación por país se resuelven fuera de la plataforma, con un contador por país.
- **PayPal y Stripe.** El puerto `PaymentProvider` los permite como fase posterior.
- **Integración con paqueterías.** Tarifa fija configurable por marca y país.
- **Compra como invitado.** Para comprar se exige iniciar sesión.
- **Eco-wallet y comparación independiente de varios productos.** Se planifican para una versión posterior. La experiencia v1 sí incluye hasta tres alternativas de menor huella con sus indicadores (9.8).
- **Recomendaciones con aprendizaje automático.** La v1 usa reglas SQL.
- **Agente:** consulta de estado de pedidos, historial persistente de conversaciones, acciones sobre pedidos y otros idiomas distintos del español.
- **Sistema de tickets de soporte, reseñas, cupones, suscripciones, notificaciones push, SMS o WhatsApp, y aplicación móvil.**
- **Renderizado en servidor.** El sitio es estático con datos en vivo; pasar a SSR requiere un plan de pago.
- **Reembolsos administrativos, reembolsos parciales y devoluciones automatizadas.** La demo conserva solo la protección idempotente de pago tardío sin stock descrita en §10.4.
- **Conversión automática de monedas.**
- **Sentry y otras herramientas de observabilidad** sin compatibilidad verificada con la imagen nativa.
- **Un segundo entorno de demo dedicado.** El MVP usa `develop` y `main`; una tercera instancia requeriría pagar un plan.

**Mínimo de seguridad garantizado:** HTTPS en todos los servicios, secretos fuera de Git, documentos privados con URL firmada temporal, datos de tarjeta fuera de nuestros sistemas, verificación de firma en webhooks, clave interna entre Backend e IA Core, Turnstile y límites de uso en los endpoints públicos con costo.

---

## Anexo A. Registro de Riesgos y Escenarios

| ID | Escenario | Prob. | Impacto | Mitigación | Dueño |
| --- | --- | --- | --- | --- | --- |
| R1 | Render suspende una cuenta o agota las 750 horas | Media | Alto | Un servicio por cuenta; identidades reales; primer gasto: instancia de pago | Backend |
| R2 | Reinicio de Render deja la API caída varios minutos | Alta | Medio | Imagen nativa; reintentos del Frontend; sitio estático sigue visible | Backend |
| R3 | Webhook de Mercado Pago duplicado, desordenado o perdido | Alta | Alto | Idempotencia; consulta al proveedor; sincronización bajo demanda | Backend |
| R4 | Pago aprobado después de vencer la reserva | Media | Alto | Reintento de reserva dentro de 7 días; reembolso automático si no hay stock | Backend |
| R5 | Sobreventa por compras simultáneas | Media | Alto | Reserva atómica con `UPDATE` condicionado y `CHECK` | Backend |
| R6 | El proveedor informa pago después de expirar la reserva | Media | Alto | Intentar reservar de nuevo; reembolso idempotente si ya no hay stock | Backend |
| R7 | La marca declara datos ambientales engañosos | Media | Alto | Calidad del dato visible; sellos solo verificados; reglas anti-greenwashing | Producto |
| R8 | El agente inventa una cifra o un dato | Media | Alto | Solo contexto recibido; validación de cifras en el Backend; evals | IA Core |
| R9 | Gemini sin cuota o con prompts usados para mejorar productos de Google | Alta | Medio | Tope diario; `FALLBACK`; sin datos personales; plan de pago como salida | IA Core |
| R10 | Inyección de prompt o abuso del chat | Media | Medio | Turnstile; límites; clave interna; redacción de datos personales | Backend |
| R11 | La capacidad de correo posterior no está disponible | Media | Bajo | Ningún flujo de demo depende del correo; especificación y operación en #21 | Backend |
| R12 | El aviso externo de contacto no está configurado | Media | Bajo | Verificar el canal como parte de la preparación de demo | Producto |
| R13 | ImageKit agota el ancho de banda y las imágenes desaparecen | Media | Alto | Revisión semanal; calidad por defecto; marcador de posición; plan Lite | Backend |
| R14 | Pérdida de datos por error humano o migración defectuosa (Neon: 6 h de historial) | Baja | Alto | Revisar opciones de recuperación del proveedor | Backend |
| R15 | Cambio de precio o stock entre ver y pagar | Alta | Medio | Precios en vivo; revalidación `PRICE_CHANGED` | Backend |
| R16 | El catálogo estático queda desactualizado | Alta | Bajo | Precios y stock en vivo; reconstrucción con espera mínima | Frontend |
| R17 | Imagen nativa falla solo en tiempo de ejecución | Media | Alto | Pruebas sobre el ejecutable nativo y prueba de humo antes de desplegar | Backend |
| R18 | La demo se confunde con una tienda comercial | Media | Alto | Aviso de prototipo; revisión legal específica antes de operar comercialmente | Producto |
| R19 | Neon agota sus horas de cómputo | Baja | Medio | `/health/live` sin base; consultas con caché de 60 s | Backend |
| R20 | No hay credenciales válidas del proveedor de pagos para la demo | Alta | Medio | No habilitar compra hasta completar una compra de prueba | Producto |
| R21 | Fuga de secretos en un repositorio público | Baja | Alto | Push protection; secretos solo en plataformas; rotación inmediata | Backend |
| R22 | Contracargo sobre un pedido ya enviado | Media | Medio | Pedido a `REFUNDED` con motivo `CHARGEBACK`; aviso a marcas | Backend |

## Anexo B. Lista de Verificación de la Demo

1. Aviso de prototipo y política de privacidad visibles; el sitio no se presenta como comercio de producción.
2. Credenciales de prueba configuradas para un único país de demo y compra de prueba de extremo a extremo realizada.
3. Un método de inicio de sesión configurado y probado; las cuentas CUSTOMER solo consultan sus propios datos.
4. Conjunto de factores de emisión activo, con fuentes, unidades y límites documentados.
5. FAQ y contenido de demo cubren los escenarios del guion de aceptación.
6. Procedimiento manual de despliegue comprobado.
7. LCP, accesibilidad (axe) y pruebas de carga dentro de los umbrales de la sección 20.
8. Salud y logs de los servicios de demo comprobados, sin datos personales ni secretos.
9. La rama de demo estable y las credenciales de prueba están configuradas.
