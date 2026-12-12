# EcoShop — Arquitectura Base y Contratos de Integración

**Versión 1.3** · 11 de diciembre de 2026 · Documento técnico · Repositorio `No-Country-simulation/s-1226-equipo-22`

> **Fuente de verdad.** Este documento manda cuando hay dudas. Los contratos OpenAPI (`docs/api/openapi.yaml` y `docs/api/ai-core.openapi.yaml`) son artefactos de implementación que se derivan de él; se crean al inicializar el repositorio y se actualizan en el mismo PR que este documento cuando estén presentes. Las cuotas gratuitas pueden variar: el Tech Lead las confirma al crear las cuentas y antes de la demo. Esta arquitectura define un prototipo funcional de hackathon, no una autorización para operar una tienda comercial.

## 0. Resumen, convenciones y stack

EcoShop es una tienda en línea **multimarca** de productos sostenibles. Cada producto muestra su impacto ambiental estimado (huella de carbono, materiales, origen y transporte), con transparencia sobre cómo se calculó. Las marcas administran su catálogo e inventario; EcoShop cobra y es el único vendedor ante la pasarela de pago. Un agente de IA en español responde preguntas frecuentes, explica la huella de un producto y sugiere alternativas de menor huella.

**Configuración de países:** México y Argentina están contemplados en el mismo despliegue y se habilitan por configuración. Para la demo se activa cada país solo después de cargar sus credenciales de prueba, precios, envíos y datos de impacto.

### 0.1 Convenciones

| Tema | Regla |
| --- | --- |
| Idioma | Documentación, issues y PRs en español. Código, endpoints, enums y campos JSON en inglés (`snake_case` en JSON). |
| IDs | UUID v7 como texto. Los pedidos además tienen `order_number` legible (`ECO-MX-000123`). |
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
| Correo | Gmail API, detrás de un puerto `EmailPort` | Backend & Cloud |
| Hosting | Cloudflare Pages (frontend), Render ×2 (backend e IA Core), Neon (base de datos), imágenes Docker desplegadas desde Render | Backend & Cloud |
| Monitoreo | UptimeRobot, logs de Render | Backend & Cloud |
| Anti-abuso | Cloudflare Turnstile | Backend & Cloud |

**Decisión:** imagen nativa única para el backend, sin variante JVM, la misma en todos los entornos. **Por qué:** Render gratis entrega 512 MB y 0,1 CPU; en mediciones públicas la memoria pico de un servicio Spring Boot real baja de ~400 MiB a ~120 MiB al pasar a nativo y el arranque de decenas de segundos a ~1,5 s. Un JVM con Hibernate quedaría al límite de la memoria. **Costo aceptado:** compilación más lenta, migraciones solo SQL y validación manual del ejecutable nativo antes de desplegar.

**Decisión de versión:** se fija Java 25, Spring Boot 4.1.3 y GraalVM Community 25 para generar la imagen nativa. El equipo validó esta combinación para el proyecto. La versión exacta queda fijada en Maven; cualquier actualización requiere compilar y ejecutar las pruebas del ejecutable nativo antes de aprobarla.

### 0.3 Perfil de entrega de demo en cuatro semanas

Este perfil prioriza una demo vertical y verificable para un equipo pequeño. No sustituye la arquitectura objetivo ni convierte todas sus capacidades en requisitos de esta entrega.

**Incluido en la demo:**

- Un solo país habilitado, el que tenga credenciales de prueba, precios, tarifa de envío y datos ambientales preparados. El otro permanece deshabilitado.
- Un catálogo pequeño de productos y una marca cargados como datos de demo; no se requiere completar las pantallas de administración para poblarlos.
- Consulta de catálogo y precio/stock en vivo, explicación transparente del impacto con factores y fuentes documentados.
- Inicio de sesión CUSTOMER, cotización previa, checkout idempotente, reserva de stock y confirmación del pago consultada a Mercado Pago mediante webhook o sincronización bajo demanda.
- Agente en español con contexto limitado a datos disponibles y respuesta de fallback. Si ofrece derivación humana, muestra el canal de contacto configurado; en este perfil no persiste conversaciones ni solicitudes.
- Prueba de extremo a extremo con credenciales de prueba y datos sintéticos. Nunca se marca un pedido como pagado por el retorno del navegador.

**Diferido después de la demo:** el segundo país; CRUD y paneles completos de marca y administración; revisión de certificaciones; artículos y páginas de contenido; gestión de contactos y correo transaccional; fulfillment editable por marca; reembolsos; reconciliación automática programada de pagos; métricas y dashboards; reconstrucción automática del frontend; eco-wallet y comparación independiente de productos. Las alternativas de menor huella sí forman parte de la experiencia de catálogo.

Los productos de demo no combinarán una certificación CARBON_NEUTRAL vigente con ausencia de línea base. La interpretación de ese caso sigue pendiente de decisión de Producto; esta versión no adopta la propuesta A-02 ni modifica las reglas de las secciones 6.1 y 9.4.

---

## 1. Arquitectura General y Flujo de Datos

Las solicitudes iniciadas por una persona (catálogo, checkout y chat) se procesan de forma **síncrona**. Los webhooks, el envío de correo, las reconciliaciones y las tareas de mantenimiento se procesan en segundo plano dentro del Backend. No se agrega un broker de mensajes al MVP; las tareas persistentes usan PostgreSQL y deben ser idempotentes.

```text
Navegador (Next.js estático, Cloudflare Pages)
   │  HTTPS + JWT de Auth0
   ▼
Backend (Spring Boot nativo, Render cuenta #1) ───► Neon PostgreSQL
   │        │          │            │
   │        │          │            └─► ImageKit (firma de subidas, verificación, URLs firmadas)
   │        │          └─► Mercado Pago (crear preferencia, consultar pago, reembolsar)
   │        │                 ▲
   │        │                 └── webhook entrante /api/v1/webhooks/mercadopago
   │        └─► Gmail API (cola email_outbox)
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
4. Tras confirmar, el Frontend envía `POST /api/v1/checkout` con `Idempotency-Key` y el total cotizado. El Backend vuelve a validar precio, dirección y stock; si el total cambió, responde `409 PRICE_CHANGED` y no crea el pago.
5. Con valores vigentes, el Backend crea el pedido `PENDING_PAYMENT`, reserva stock, guarda snapshots de precio e impacto y crea la preferencia de Mercado Pago.
6. La persona paga y vuelve a `/checkout/result?order=<id>`. Mercado Pago notifica el webhook; el Backend verifica la firma y consulta el pago al proveedor antes de mover el pedido a `PAID`.
7. El Frontend consulta `GET /api/v1/orders/{id}` y puede forzar verificación con `POST /api/v1/orders/{id}/sync`.

**C. Agente de IA.** Frontend → Backend → IA Core → Gemini. El navegador **nunca** llama al IA Core. El Backend valida Turnstile y límites de uso, redacta datos personales, busca el contexto (FAQ, datos públicos de producto, alternativas) y se lo entrega completo al IA Core. El IA Core responde texto, intención, confianza y motivos semánticos de escalamiento; el Backend valida el contrato, decide el estado y añade motivos técnicos (sección 5 y 18).

**D. Reconstrucción del sitio.** En la arquitectura objetivo, los cambios de contenido público pre-generado marcan `catalog_state.dirty_at`. Una tarea programada comprueba cada 15 minutos si hay cambios y han pasado al menos 3 horas (configurable, `REBUILD_MIN_INTERVAL_HOURS=3`) desde la última reconstrucción; si es así, llama al *deploy hook* de Cloudflare Pages. Si la reconstrucción falla, queda publicada la versión anterior. Los cambios de precio y stock no marcan el catálogo como sucio: ambos se consultan en vivo. Durante el perfil de demo de cuatro semanas, la reconstrucción se realiza manualmente.

**E. Disponibilidad.** UptimeRobot consulta `/health/live` de cada servicio Render cada 5 minutos. `/health/live` **no toca la base de datos**, para que Neon pueda dormirse y no consuma sus horas de cómputo. El monitoreo ayuda a detectar interrupciones y puede reducir el *spin-down*; no evita reinicios ni garantiza disponibilidad en las capas gratuitas.

**Decisión:** monorepo, una imagen por servicio, contratos primero. **Por qué:** un único lugar para contratos y mocks, y despliegues independientes por servicio.

---

## 2. Ownership por Servicio

| Responsabilidad | Dueño |
| --- | --- |
| Catálogo, precios por país, inventario y reservas | Backend |
| Cálculo, versionado y publicación del impacto ambiental | Backend (`ImpactService`, único que escribe `product_impact`) |
| Pedidos, pagos, estados, reembolsos | Backend |
| Roles, pertenencia a marcas, invitaciones | Backend |
| Búsqueda de contexto para el agente (FAQ, producto, alternativas) | Backend |
| Validación de Turnstile, límites de uso y redacción de datos personales | Backend |
| Validación del contrato de respuesta de IA y motivos técnicos | Backend |
| Estado final del chat (`ANSWERED`, `NEEDS_HUMAN`, `FALLBACK`) | Backend |
| Firma de subidas, verificación de archivos y URLs firmadas | Backend |
| Envío de correo (cola, reintentos) | Backend |
| Reconstrucción del sitio | Backend |
| Interpretación del mensaje, redacción en español, intención, confianza y motivos semánticos de escalamiento | IA Core |
| Verificación de certificaciones (decisión humana) | PLATFORM_ADMIN, con persistencia del Backend |
| Datos de producto, inventario y avance de envíos de su marca | BRAND_ADMIN, con persistencia del Backend |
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

### 3.1 Públicos

| Método y ruta | Descripción |
| --- | --- |
| `GET /catalog/products` | Lista con filtros: `country`, `category`, `material`, `origin`, `brand`, `impact_level`, `q`, `sort`, `page`, `page_size` (máx. 48). |
| `GET /catalog/products/{slug}` | Ficha completa (respuesta canónica, sección 6.1). |
| `GET /catalog/products/{slug}/alternatives` | Hasta 3 alternativas activas, de la misma categoría, con menor huella y stock en el país indicado. |
| `GET /catalog/prices?country=MX&ids=...` | Precio y stock en vivo de hasta 50 SKUs. |
| `POST /checkout/quote` | Cotiza precios, envío e impacto sin crear pedido ni reservar stock; dirección opcional para CUSTOMER autenticado (sección 3.6). |
| `GET /catalog/filters` | Facetas disponibles (categorías, materiales, orígenes, marcas, niveles de impacto). |
| `GET /catalog/export` | Exportación completa de contenido público para el build. Requiere `X-Build-Key`, disponible solo como secreto de build y nunca expuesto al JavaScript del navegador ni al HTML publicado. |
| `GET /brands/{slug}` | Perfil público de una marca. |
| `GET /articles`, `GET /articles/{slug}` | Contenido educativo. |
| `GET /faq` | Preguntas frecuentes publicadas. |
| `POST /agent/chat` | Chat con el agente (Turnstile en el primer mensaje, sesión firmada después). |
| `POST /support/requests` | Contacto humano (Turnstile). |
| `POST /webhooks/mercadopago?country=MX` | Notificaciones de Mercado Pago (verificación de firma). |
| `GET /health/live`, `GET /health/ready`, `GET /health/email` | Salud (sección 16 y 19). Fuera de `/api/v1`. |

### 3.2 CUSTOMER

| Método y ruta | Descripción |
| --- | --- |
| `POST /me` | Crea o actualiza el perfil local a partir de la identidad (idempotente). |
| `GET /me`, `PATCH /me`, `DELETE /me` | Perfil y eliminación de cuenta (sección 13.5). |
| `GET /me/addresses`, `POST /me/addresses`, `DELETE /me/addresses/{id}` | Direcciones de envío. |
| `POST /checkout` | Crea pedido y preferencia de pago. Exige `Idempotency-Key`. |
| `GET /orders`, `GET /orders/{id}` | Historial y detalle (solo los propios). |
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
| `POST /admin/brands` | Crea una marca e invita a su propietario. |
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
  "expected_total": { "amount": "778.00", "currency": "MXN" }
}
```

Respuesta `201 Created`: el pedido canónico (sección 6.2) con `status = PENDING_PAYMENT`, `payment.redirect_url` y `reservation_expires_at`. Si el total cambió, `409 PRICE_CHANGED` con el nuevo total en `details`.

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

**Validaciones:** país habilitado, productos activos, precios y tarifas configurados, cantidades, stock y dirección. Errores: `400 INVALID_REQUEST` para entrada inválida, `401 UNAUTHENTICATED` sin sesión al enviar dirección, `403 FORBIDDEN` para dirección ajena, `404 ADDRESS_NOT_FOUND` si no existe, `409 INSUFFICIENT_STOCK` y `422 COUNTRY_NOT_ENABLED` o `422 ADDRESS_COUNTRY_MISMATCH`.

La cotización no garantiza disponibilidad ni precio futuros. `POST /checkout` vuelve a validar todo y compara el total esperado antes de reservar stock o llamar a Mercado Pago. Backend comparte las reglas de cálculo entre ambos endpoints. Actualizar OpenAPI en el mismo cambio.

---

## 4. Normalización Interna: DTOs de Checkout y de Agente

Cada frontera de integración se normaliza a un DTO interno único para mantener validaciones y reglas de negocio consistentes.

### 4.1 `CheckoutCommand` (interno, nunca expuesto)

El Backend traduce la petición del Frontend a este DTO, con datos **autoritativos del servidor** (el cliente solo aporta `sku_id`, cantidad y el total esperado):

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
      "footprint_kg_co2e_unit": "1.84",
      "impact_level": "LOW_IMPACT",
      "category_baseline_kg_co2e": "3.10"
    }
  ],
  "expected_total": "778.00"
}
```

**Reglas de validación**

- `country` debe estar habilitado (sección 17) o se devuelve `422 COUNTRY_NOT_ENABLED`.
- Cada SKU debe pertenecer a un producto `ACTIVE` con precio y envío definidos para `country`.
- `quantity` entre 1 y 20 por línea; máximo 30 líneas.
- El total calculado por el servidor debe coincidir con `expected_total`; si no, `409 PRICE_CHANGED`.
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
      "title": "Botella de acero reciclado 750 ml",
      "text": "Huella estimada de 1.84 kg CO2e por unidad en México.",
      "data": {
        "footprint_kg_co2e": "1.84",
        "quality": "ESTIMATED",
        "level": "LOW_IMPACT",
        "category_baseline_kg_co2e": "3.10"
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

### 6.1 Ficha de producto: `GET /api/v1/catalog/products/{slug}?country=MX`

```json
{
  "id": "0192f3a1-6666-7000-8000-000000000006",
  "slug": "botella-acero-reciclado-750",
  "name": "Botella de acero reciclado 750 ml",
  "description": "Botella térmica fabricada con acero inoxidable reciclado.",
  "status": "ACTIVE",
  "brand": {
    "id": "0192f3a1-7777-7000-8000-000000000007",
    "slug": "agua-viva",
    "name": "Agua Viva",
    "logo_path": "/brands/0192f3a1-7777-7000-8000-000000000007/logo.png"
  },
  "category": { "id": "0192f3a1-8888-7000-8000-000000000008", "slug": "botellas", "name": "Botellas" },
  "images": [
    {
      "file_path": "/products/0192f3a1-6666-7000-8000-000000000006/1.jpg",
      "width": 1200,
      "height": 1200,
      "alt": "Botella azul de acero sobre fondo blanco"
    }
  ],
  "skus": [
    {
      "id": "0192f3a1-1111-7000-8000-000000000001",
      "sku_code": "BOT-750-AZ",
      "attributes": { "color": "Azul" },
      "price": { "amount": "349.00", "currency": "MXN", "tax_included": true },
      "in_stock": true,
      "available_quantity": 12
    }
  ],
  "materials": [
    { "code": "STAINLESS_STEEL_RECYCLED", "name": "Acero inoxidable reciclado", "mass_kg": "0.280" }
  ],
  "origin_country": "MX",
  "impact": {
    "country": "MX",
    "footprint_kg_co2e": "1.84",
    "breakdown": { "materials": "1.20", "packaging": "0.18", "transport": "0.46" },
    "quality": "ESTIMATED",
    "level": "LOW_IMPACT",
    "category_baseline_kg_co2e": "3.10",
    "avoided_vs_baseline_kg_co2e": "1.26",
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
- `certifications` solo incluye las `VERIFIED` y no vencidas.
- Si el producto no tiene línea base de categoría, `category_baseline_kg_co2e` y `avoided_vs_baseline_kg_co2e` son `null` y `level` es `UNRATED`.
- Todo número de huella se muestra junto a `quality` y a su metodología (sección 9.6).

### 6.2 Pedido: `GET /api/v1/orders/{id}`

```json
{
  "id": "0192f3a3-0001-7000-8000-000000000020",
  "order_number": "ECO-MX-000123",
  "status": "PAID",
  "country": "MX",
  "currency": "MXN",
  "items": [
    {
      "sku_id": "0192f3a1-1111-7000-8000-000000000001",
      "product_id": "0192f3a1-6666-7000-8000-000000000006",
      "brand_id": "0192f3a1-7777-7000-8000-000000000007",
      "name": "Botella de acero reciclado 750 ml",
      "sku_attributes": { "color": "Azul" },
      "quantity": 2,
      "unit_price": "349.00",
      "line_total": "698.00",
      "footprint_kg_co2e_unit": "1.84",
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
    "footprint_kg_co2e": "3.68",
    "avoided_vs_baseline_kg_co2e": "2.52",
    "method_note": "Estimado frente al promedio de la categoría",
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

En `FALLBACK`, `answer` es el texto de la mejor entrada de FAQ encontrada (copiado tal cual) o, si no hay ninguna, un mensaje fijo que invita a usar el formulario de contacto. Los bloques derivados de IA (`intent`, `confidence`) son `null` cuando no existe una respuesta válida del servicio.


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
| `Country` | `MX`, `AR` |
| `Currency` | `MXN`, `ARS` |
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
2. El IA Core devolvió al menos un motivo semántico en `escalation_reasons` → `NEEDS_HUMAN`.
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
- **Fuente base:** datos públicos abiertos de factores de conversión de gases de efecto invernadero (DEFRA/DESNZ del Reino Unido) y, si falta un material, de la EPA de EE. UU. Producto verifica la licencia de uso al cargar el conjunto y deja constancia en el issue de carga; ningún factor se publica sin fuente registrada.
- Activar un conjunto nuevo (`POST /admin/emission-factor-sets/{version}/activate`) dispara el **recálculo de todo el catálogo** en una tarea del Backend. Los pedidos existentes **no cambian** (snapshot).
- Las líneas base por categoría (`category_baselines`) se versionan con el conjunto de factores y guardan su fuente y año.

### 9.6 Reglas anti-greenwashing (obligatorias para el Frontend)

1. Toda cifra de huella muestra su `quality` y un enlace a la metodología. Para `DECLARED`, se identifica con claridad que la cifra fue declarada por la marca; para `ESTIMATED`, se identifica como estimación del MVP.
2. Se usa la expresión **"estimado frente al promedio de la categoría"** cada vez que se muestre ahorro (`avoided_vs_baseline_kg_co2e`). No se muestra ahorro sin línea base.
3. Prohibido el lenguaje de ausencia total de emisiones ("libre de CO2", "cero emisiones"). `NEUTRAL` se describe como "compensado, según certificación verificada".
4. Los sellos solo se muestran en estado `VERIFIED` y no vencidos.
5. Un producto `HIGH_IMPACT` se muestra con la misma transparencia; no se oculta.

### 9.7 Reportes

- **Usuario:** `GET /me/impact` agrega los snapshots de pedidos `PAID` (no reembolsados): `total_footprint_kg_co2e`, `total_avoided_vs_baseline_kg_co2e` (solo de líneas con línea base), número de pedidos y serie mensual.
- **Marca:** `GET /brand/metrics` entrega ventas, unidades, huella media ponderada y distribución por `ImpactLevel`.
- **Checkout:** `POST /api/v1/checkout/quote` devuelve impacto estimado e importes antes de crear el pedido. Al confirmar, Backend revalida y conserva `impact_summary` como snapshot del pedido.

### 9.8 Recomendaciones y alternativas (v1)

Reglas SQL, sin aprendizaje automático: productos `ACTIVE` de la **misma categoría**, con stock en el país, con `E_total` menor que el del producto de referencia, ordenados por menor huella y desempate por precio. Máximo 3. La misma consulta alimenta a la ficha y a los bloques `ALTERNATIVES` del agente; el agente solo las redacta.

---

## 10. Pagos con Mercado Pago

### 10.1 Puerto y adaptador

El negocio depende de `PaymentProvider` (`createCheckout`, `getPayment`, `refund`, `verifyWebhook`), nunca de Mercado Pago directamente. `MercadoPagoAdapter` encapsula HTTP, timeouts y reintentos. Una pasarela adicional (Stripe México, por ejemplo) es una fase posterior y solo agrega un adaptador.

**Decisión:** Checkout Pro con redirección. **Por qué:** los datos de tarjeta nunca tocan nuestros sistemas, lo que reduce al mínimo el alcance de seguridad de pagos; y la misma integración cubre los métodos locales de México y Argentina.

### 10.2 Credenciales por país

Cada cuenta de Mercado Pago se registra en un país, así que hay credenciales independientes por país en variables de entorno: `MP_ACCESS_TOKEN_MX`, `MP_WEBHOOK_SECRET_MX`, `MP_ACCESS_TOKEN_AR` y `MP_WEBHOOK_SECRET_AR`. México y Argentina están soportados por configuración; solo se habilita checkout en los países que tengan credenciales locales completas, precios, tarifas, distancias y una compra de prueba aprobada. Una configuración que habilite un país sin credenciales completas impide el arranque del Backend. La misma aplicación atiende ambos países; no se crean despliegues separados.

### 10.3 Creación del pago

La preferencia incluye: `external_reference = order.id`; los ítems con precio e importe de moneda del país; `notification_url` con `?country=`; `back_urls` hacia `/checkout/result?order=<id>`; correo del comprador; y expiración de 30 minutos. Se usa el identificador del pedido como clave de idempotencia de la llamada.

### 10.4 Webhook: pasos obligatorios

1. Verificar la firma HMAC-SHA256 de Mercado Pago con el secreto del país. Si falla: `401` y no se procesa nada.
2. **Consultar el pago** a Mercado Pago por su identificador. El cuerpo del webhook nunca es fuente de verdad.
3. Localizar el pedido por `external_reference`. Si no existe: responder `200`, registrar `IGNORED_UNKNOWN_ORDER` y no reintentar.
4. **Idempotencia:** insertar en `provider_events` con clave única `(provider, provider_payment_id, provider_status, provider_updated_at)`. Si ya existía, responder `200` sin hacer nada.
5. Bloquear la fila del pedido (`SELECT ... FOR UPDATE`) y aplicar la transición solo si es **hacia adelante** según la sección 7. Un evento viejo que llega tarde no retrocede un estado.
6. En la misma transacción: actualizar el pago, el pedido, consumir el stock reservado, crear los envíos por marca y encolar los correos.
7. Responder `200`. Si falla la consulta a Mercado Pago o la base de datos: `500`, para que Mercado Pago reintente.

**Pago tardío sobre un pedido `EXPIRED`:** dentro de la ventana de 7 días, intentar reservar de nuevo el stock. Si alcanza, el pedido pasa a `PAID`. Si no, se reembolsa automáticamente el pago (`LATE_PAYMENT_NO_STOCK`), el pedido permanece `EXPIRED` y se notifica a la persona.

### 10.5 Reconciliación

Una tarea cada 10 minutos consulta a Mercado Pago (búsqueda por `external_reference`) los pedidos en `PENDING_PAYMENT` con más de 10 minutos y los procesa con **el mismo manejador** del webhook. Cubre webhooks perdidos y reinicios del Backend. El endpoint `POST /orders/{id}/sync` hace lo mismo bajo demanda.

### 10.6 Reembolsos

`POST /admin/orders/{id}/refund` (solo PLATFORM_ADMIN, reembolso total en v1) primero crea una operación durable de reembolso en PostgreSQL con una clave de idempotencia única por pedido y operación. Después llama a `PaymentProvider.refund`. Solo tras confirmación del proveedor mueve pago y pedido a `REFUNDED`, cancela los envíos pendientes y encola el correo. Si hay timeout o falla la escritura posterior, la operación permanece pendiente y una tarea de reconciliación consulta al proveedor y reintenta con la misma clave; nunca se repite un reembolso con una clave nueva para la misma operación. Si el proveedor confirma un fallo definitivo, la operación queda `FAILED` y el pedido conserva su estado previo. La reposición de stock es una decisión explícita (`restock = true|false`) del admin y se aplica una sola vez al confirmar. Los reembolsos parciales quedan fuera de v1.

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

### 11.4 Edición por la marca

`PATCH /brand/skus/{id}/stock` con `{ "op": "SET", "quantity": 40 }`. Si `quantity < stock_reserved`, se responde `409 STOCK_BELOW_RESERVED`. Cambios de stock marcan el catálogo como modificado solo si el SKU pasa de agotado a disponible o viceversa.

---

## 12. Human-in-the-Loop

### 12.1 Verificación de certificaciones

La marca sube un documento privado (PDF, JPG o PNG, hasta 5 MB) y los datos de la certificación; queda en `PENDING_REVIEW`. La decisión de un admin es manual; el agente de IA nunca valida certificaciones ni modifica su estado. Un PLATFORM_ADMIN consulta `GET /admin/certifications?status=PENDING_REVIEW`, abre el documento con una URL firmada de 5 minutos y decide con `PATCH /admin/certifications/{id}/review`.

**Request**

```json
{
  "decision": "APPROVE",
  "issuer": "Fairtrade International",
  "certificate_number": "FT-123456",
  "valid_until": "2027-05-31"
}
```

Valores de `decision`: `APPROVE` o `REJECT`. `REJECT` exige `reject_reason` (`RejectReason`) y admite `note`. `decision` es obligatorio. El admin puede **corregir** `issuer`, `certificate_number` y `valid_until` en la misma petición; el Backend aplica la corrección y luego valida. Se rechazan campos fuera de este contrato: el admin no modifica `status` directamente.

**Invariantes de `APPROVE`:** `issuer` y `certificate_number` no vacíos; `valid_until` posterior a hoy (UTC); documento adjunto, privado y con tipo permitido (verificado contra ImageKit). Si falla una condición: `400 REVIEW_VALIDATION_FAILED` sin guardar nada.

**Control atómico de estado:** la revisión solo es válida desde `PENDING_REVIEW`. En una transacción PostgreSQL el Backend bloquea la fila (`SELECT ... FOR UPDATE`), comprueba el estado y mantiene el bloqueo hasta confirmar o revertir. Cualquier otro estado devuelve `409 INVALID_REVIEW_STATE`. Una solicitud repetida o atrasada no duplica efectos ni historial.

**Efectos de `VERIFIED`:** se recalcula el impacto de los productos vinculados (`NEUTRAL` si es `CARBON_NEUTRAL`; `VERIFIED` en calidad si es `LCA_REPORT`), se marca el catálogo como modificado y se encola el correo a la marca. El resultado y su historial se confirman juntos en `certification_review_history` (append-only).

**Qué ve el público:** solo certificaciones `VERIFIED` y no vencidas. Una tarea diaria mueve a `EXPIRED` las vencidas y recalcula los productos afectados.

### 12.2 Escalamiento humano del agente

Cuando `handoff.offered = true`, el Frontend muestra "Hablar con una persona", que abre `POST /support/requests` con: `email` (obligatorio), `name` (opcional), `message` (hasta 1000 caracteres), `country` y el `session_token` si lo hay. Valida Turnstile y límites de uso. El Backend guarda la solicitud (`OPEN`), encola un correo de confirmación a la persona y otro a la bandeja del equipo (`SUPPORT_INBOX_ADDRESS`).

En v1 **no existe un sistema de tickets**: el equipo responde desde su propio correo y un PLATFORM_ADMIN marca la solicitud como `CLOSED` en el panel. El mensaje de la solicitud es del propio usuario y se guarda tal cual; el contenido del chat no se envía.

---

## 13. Autenticación y Autorización

### 13.1 Proveedor

Auth0 (plan gratuito). El Frontend usa el SDK de Auth0 para SPA con Authorization Code + PKCE y **refresh tokens con rotación**, con los tokens en memoria (sin cookies propias entre dominios). El Backend es un *OAuth2 Resource Server*: valida firma RS256 mediante JWKS, `iss`, `aud` y expiración (tolerancia de 60 s). Las acciones de eliminación de identidad usan una aplicación M2M separada con el permiso mínimo de borrar el usuario indicado; sus credenciales viven solo como secretos del Backend.

**Inicio de sesión de v1:** Google, Facebook y Microsoft. Correo y contraseña se habilita **solo si** Auth0 puede enviar sus correos de verificación a través de la cuenta de Gmail de la tienda; si no, v1 funciona solo con inicio social y se registra en un ADR. LinkedIn, Instagram y TikTok quedan fuera de v1 (Instagram no ofrece autenticación a terceros; TikTok solo entrega nombre y avatar en su permiso base).

**Claims:** una Action de Auth0 agrega `https://ecoshop.app/email` y `https://ecoshop.app/email_verified` al token de acceso.

### 13.2 Roles (dueño: Backend)

Auth0 solo identifica a la persona. Los roles viven en la base de datos:

- Toda persona autenticada es `CUSTOMER`.
- `BRAND_ADMIN`: existe una fila en `brand_members` (`OWNER` o `MANAGER`). Solo opera sobre **su** marca; el identificador de marca nunca se acepta del cliente, se resuelve por la pertenencia.
- `PLATFORM_ADMIN`: `users.is_platform_admin = true`. El primer administrador se crea con la variable `BOOTSTRAP_PLATFORM_ADMIN_EMAILS` en el primer inicio de sesión con correo **verificado**; los demás los promueve otro PLATFORM_ADMIN.

### 13.3 Invitaciones de marca

`brand_invitations` guarda el hash SHA-256 de un token aleatorio de 32 bytes, la marca, el correo y el rol; vence a los 7 días y es de un solo uso. Aceptar exige un usuario autenticado cuyo correo **verificado** coincida (sin distinguir mayúsculas); si no, `403 INVITATION_EMAIL_MISMATCH`.

### 13.4 Seguridad de cuentas

- No se enlazan cuentas sociales automáticamente solo porque compartan correo. El usuario debe iniciar un flujo explícito de vinculación con ambos proveedores autenticados; ambos correos deben estar verificados.
- Las cuentas con rol `PLATFORM_ADMIN` o `BRAND_ADMIN` se crean mediante invitación o lista de arranque controlada y usan **passkeys de Auth0** como método de acceso principal. No se declara MFA obligatorio en Auth0 Free porque Pro MFA no forma parte de ese plan; no se considera prueba de MFA una afirmación no verificada del proveedor social. Si el plan o disponibilidad de passkeys cambia, se vuelve a validar antes de conceder roles privilegiados.
- Los tokens de acceso son de corta duración; el Backend verifica en cada solicitud que el usuario local siga activo y no haya sido eliminado. Para reembolsos, revisión de certificaciones y promoción de admins se requiere sesión autenticada vigente y auditoría del actor.
- CORS: cada entorno acepta únicamente los orígenes exactos del Frontend configurados para ese entorno; no se usan comodines con credenciales.

### 13.5 Privacidad y eliminación de cuenta

`DELETE /me` responde HTTP `202 Accepted` con `status = DELETION_PENDING` y es idempotente. En una sola transacción local: marca el usuario como eliminado, reemplaza nombre/correo/teléfono por valores neutros, elimina direcciones, anonimiza los datos personales copiados en `orders.shipping_address`, elimina sus solicitudes de soporte y cancela o redacta mensajes aún pendientes de la cola de correo. Conserva pedidos y snapshots comerciales sin datos identificativos. En esa misma transacción crea `account_deletion_jobs`; un trabajador elimina después la identidad mediante Auth0 Management API y reintenta ante fallos. El Backend bloquea de inmediato al usuario eliminado, incluso mientras Auth0 procesa la baja. Los mensajes originales del agente nunca se persisten. Si se restaura una copia de la base de datos, el runbook aplica las bajas que consten en `account_deletion_jobs` antes de reabrir el servicio. La cola de correo purga el payload de todas las filas, incluido `FAILED`, después de 30 días.

---

## 14. Imágenes y Documentos (ImageKit)

**Decisión:** ImageKit para todo (imágenes públicas y documentos privados); la base de datos solo guarda **referencias**, nunca binarios ni URLs completas. **Por qué:** sirve y optimiza imágenes por URL (formato moderno, tamaño y calidad), lo que ayuda al rendimiento y al requisito de imágenes comprimidas.

### 14.1 Subida

1. El cliente llama a `POST /uploads/auth` con `purpose`. El Backend comprueba el rol y la pertenencia y devuelve parámetros firmados de un solo uso (`token`, `expire`, `signature`), la carpeta fija, si el archivo es privado, el tamaño máximo (5 MB) y los tipos permitidos. La clave privada de ImageKit **nunca** llega al navegador.
2. El navegador sube directamente a ImageKit.
3. El cliente informa al Backend (`file_id`, `file_path`) al guardar el producto, el logo o la certificación. El Backend **verifica con la API de ImageKit** que el archivo existe, su tamaño y su tipo, y recién entonces lo vincula. Si no cumple, lo elimina y devuelve `400 INVALID_FILE_TYPE` o `413 FILE_TOO_LARGE`.

| Propósito | Carpeta | Privado | Tipos |
| --- | --- | --- | --- |
| `PRODUCT_IMAGE` | `/products/{product_id}` | No | `image/jpeg`, `image/png`, `image/webp`, `image/avif` |
| `BRAND_LOGO` | `/brands/{brand_id}` | No | Los mismos |
| `CERTIFICATE_DOC` | `/certificates/{brand_id}` | **Sí** | `application/pdf`, `image/jpeg`, `image/png` |

### 14.2 Entrega

- Públicas: el Frontend arma `IMAGEKIT_URL_ENDPOINT + file_path` con transformaciones (`w-<ancho>`, `q-<calidad>`, `f-auto`) mediante un *loader* propio de imágenes. Todo `<img>` lleva texto alternativo (obligatorio al subir).
- Privadas: solo el Backend genera una URL firmada de **5 minutos**, y únicamente para un PLATFORM_ADMIN o para la marca propietaria del documento.
- Si ImageKit falla o se agota la cuota, el Frontend muestra un marcador de posición (nunca una imagen rota) y registra el evento.

### 14.3 Cuota y huérfanos

- El plan gratuito (límites verificados el 9 de dic de 2026: 20 GB de ancho de banda al mes, 3 GB de almacenamiento, subidas de 20 a 25 MB) **detiene la entrega** al agotar el ancho de banda. El Tech Lead revisa el consumo cada semana en el panel de ImageKit y aplica este plan: al 70 %, bajar calidad por defecto; al 90 %, reducir tamaños de miniaturas y aviso al equipo; si se supera, pasar al plan de pago de ImageKit.
- Una tarea semanal elimina los archivos subidos hace más de 24 horas que no estén vinculados a ningún registro.
- ImageKit es el único almacén de imágenes y **no hay respaldo propio**; las marcas deben conservar sus originales (se indica en los términos para marcas).


## 15. Modelo Mínimo de Datos (PostgreSQL en Neon)

Todas las tablas usan `id uuid` (v7), `created_at` y `updated_at` (`timestamptz`, UTC), salvo las marcadas como append-only. El dinero es `NUMERIC(14,2)`. Las migraciones son Flyway **solo en SQL**, numeradas `V<n>__descripcion.sql`, y deben ser compatibles hacia atrás (agregar primero, eliminar después) para poder volver a una versión anterior.

### 15.1 Identidad y marcas

| Tabla | Campos clave | Notas |
| --- | --- | --- |
| `users` | `auth_subject` (único), `email`, `email_verified`, `display_name`, `is_platform_admin`, `deleted_at` | `auth_subject` es el `sub` de Auth0. |
| `addresses` | `user_id`, `country`, `recipient_name`, `line1`, `line2`, `city`, `state_region`, `postal_code`, `phone` | Validación de código postal por país (17.3). |
| `brands` | `slug` (único), `name`, `description`, `logo_file_id`, `logo_path`, `status` | |
| `brand_members` | `brand_id`, `user_id`, `role` (`OWNER`, `MANAGER`) | Único por `(brand_id, user_id)`. |
| `brand_invitations` | `brand_id`, `email`, `role`, `token_hash`, `expires_at`, `accepted_at` | Solo se guarda el hash. |

### 15.2 Catálogo

| Tabla | Campos clave | Notas |
| --- | --- | --- |
| `categories` | `slug`, `name`, `parent_id` | |
| `category_baselines` | `category_id`, `factor_set_version`, `kg_co2e_per_unit`, `source_name`, `source_year` | Línea base versionada. |
| `materials` | `code` (único), `name_es`, `kind` | Catálogo cerrado. |
| `products` | `brand_id`, `category_id`, `slug` (único), `name`, `description`, `status`, `origin_country`, `transport_mode`, `no_packaging`, `declared_footprint_kg_co2e` | |
| `product_materials` | `product_id`, `material_code`, `mass_kg`, `is_packaging` | |
| `product_skus` | `product_id`, `sku_code` (único), `attributes` (JSONB), `stock_on_hand`, `stock_reserved`, `active` | CHECK de la sección 11. |
| `product_prices` | `sku_id`, `country`, `currency`, `amount`, `tax_included` (siempre `true` en v1) | Único por `(sku_id, country)`. |
| `product_images` | `product_id`, `file_id`, `file_path`, `width`, `height`, `alt`, `position` | Sin URL completa. |
| `shipping_rates` | `brand_id`, `country`, `amount`, `free_over` | |

### 15.3 Impacto

| Tabla | Campos clave | Notas |
| --- | --- | --- |
| `emission_factor_sets` | `version` (único), `status` (`DRAFT`, `ACTIVE`, `RETIRED`), `published_at` | Solo uno `ACTIVE`. |
| `emission_factors` | `set_version`, `code`, `kind` (`MATERIAL`, `TRANSPORT`), `unit`, `value`, `source_name`, `source_year`, `notes` | |
| `country_distances` | `origin_country`, `destination_country`, `mode`, `distance_km` | |
| `impact_config` | `key`, `value` | `LOW_MAX_RATIO`, `MEDIUM_MAX_RATIO`. |
| `product_impact` | `product_id`, `country`, `footprint_kg_co2e`, `kg_materials`, `kg_packaging`, `kg_transport`, `quality`, `level`, `baseline_kg_co2e`, `factor_set_version`, `computed_at` | Escrita **solo** por `ImpactService`. Único por `(product_id, country)`. |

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
| `agent_interactions` | `occurred_at`, `country`, `intent`, `confidence_global`, `status`, `escalation_reasons`, `latency_ms`, `message_redacted` | Texto ya redactado; se purga a los 30 días. |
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

`agent_interactions` 30 días; `idempotency_keys` 48 horas; payload y destinatario de `email_outbox` 30 días en cualquier estado; `provider_events` y `audit_log` 12 meses. Las filas de `refund_operations` se conservan sin datos de tarjeta para reconciliación y auditoría. Una tarea semanal purga. Conexiones: pool máximo de 5, con un reintento de conexión al despertar de Neon.

---

## 16. Correo (Gmail API)

### 16.1 Puerto y adaptador

El negocio depende de `EmailPort`. `GmailApiEmailSender` envía por la API HTTPS de Gmail desde una cuenta dedicada de la tienda (`GMAIL_SENDER_ADDRESS`). No se usa SMTP porque Render gratis bloquea esos puertos. Los correos están en español, con variantes por país.

**Decisión:** solo Gmail API, sin respaldo. **Por qué:** es la única opción gratuita sin dominio propio cuyos mensajes salen firmados por Google y llegan a bandeja con un remitente reconocible. **Límite:** unos 500 destinatarios al día en una cuenta gratuita; los correos propios de Auth0, si se usan, comparten ese cupo.

### 16.2 Cola (`email_outbox`)

- Cada correo se inserta en `email_outbox` **dentro de la misma transacción** del cambio de negocio que lo origina. Así nunca se pierde ni se envía un correo de algo que no se confirmó.
- Un trabajador cada 30 segundos toma pendientes con `FOR UPDATE SKIP LOCKED`, ordenados por prioridad.
- Reintentos con espera creciente: 1 min, 5 min, 30 min, 2 h, 6 h y 12 h (6 intentos, unas 24 horas). Luego `FAILED` y se registra.
- Prioridad 1: invitaciones, pedido pagado, reembolso. Prioridad 2: aviso de pedido nuevo a la marca, pedido enviado, resultado de certificación. Prioridad 3: acuses de soporte. Con `EMAIL_DAILY_SOFT_LIMIT = 450` envíos en 24 horas, solo se envían los de prioridad 1 hasta el límite duro de 500.

### 16.3 Salud y operación

`GET /health/email` devuelve `{ "status": "OK|DEGRADED|DOWN", "last_success_at", "last_error_code", "pending_count", "failed_24h" }`. Responde `503` solo en `DOWN` (tres fallos seguidos por `invalid_grant`, o sin envíos exitosos en 24 horas habiendo pendientes), para que UptimeRobot avise por correo al equipo.

- La aplicación de Google Cloud debe estar publicada **en producción**: en modo de prueba los tokens caducan a los 7 días. El token también se invalida si cambia la contraseña de la cuenta, si se revoca el acceso o tras 6 meses sin uso.
- **Runbook de recuperación:** reautorizar en OAuth Playground con la cuenta de la tienda, actualizar `GMAIL_REFRESH_TOKEN` en Render y verificar `/health/email`.
- Ningún flujo crítico depende del correo: el estado del pedido se ve en pantalla y en "Mi cuenta".
- **Salida a futuro:** al comprar un dominio propio se agrega un adaptador de un proveedor transaccional con dominio autenticado y se retira Gmail; solo cambia el adaptador.

---

## 17. Multipaís, Moneda y Precios

### 17.1 Configuración por país

| País | Moneda | Locale | Pago en v1 |
| --- | --- | --- | --- |
| `MX` | `MXN` | `es-MX` | Mercado Pago México — **habilitable** con credenciales de prueba |
| `AR` | `ARS` | `es-AR` | Mercado Pago Argentina — implementado, **apagado por defecto** |

`COUNTRIES_ENABLED=MX` es la configuración inicial de la demo. Argentina puede habilitarse con una cuenta local de Mercado Pago, credenciales de prueba, precios, tarifas de envío, distancias y una compra de prueba. Los países sin configuración completa permanecen desactivados.

### 17.2 Precios, impuestos y envíos

- Cada SKU tiene un precio **por país y moneda** (`product_prices`). No hay conversión automática entre monedas.
- Los precios se muestran **con impuestos incluidos** (`tax_included = true`). La plataforma no calcula desglose de impuestos en v1; la facturación fiscal queda fuera de la plataforma (sección 23).
- Un producto sin precio o sin tarifa de envío para un país no se lista ni se puede comprar allí.
- El checkout revalida el precio al pagar (`PRICE_CHANGED`), lo que cubre cambios frecuentes de precio, por ejemplo en Argentina.
- El envío por marca es una tarifa configurable por país, con un umbral opcional de envío gratis. Las integraciones con paqueterías quedan para versiones posteriores.

### 17.3 Direcciones

Campos comunes: `recipient_name`, `line1`, `line2`, `city`, `state_region`, `postal_code`, `phone`. Código postal: México `^\d{5}$`, Argentina `^([A-Z]\d{4}[A-Z]{3}|\d{4})$`.

### 17.4 Idioma

Solo español neutro de Latinoamérica, con formato de moneda y fecha del locale del país. El agente responde únicamente en español.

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
| HTTP 200 válido | No | Solo los motivos semánticos presentes en ese resultado |

Si el segundo intento tiene éxito, se descarta el motivo técnico del primero. Si no, lo determina el último intento. Ante un fallo definitivo, el Backend responde **HTTP 200 con `status = FALLBACK`** (sección 6.3). Un fallo de la propia base de datos devuelve el error HTTP correspondiente, nunca un éxito ficticio.

**Tope diario del agente:** `AGENT_DAILY_LIMIT = 500` mensajes al día (valor inicial) protege la cuota gratuita de Gemini; al alcanzarlo, las respuestas pasan a `FALLBACK` con `AI_UNAVAILABLE`. **Límites por uso:** 20 mensajes por hora por sesión y 60 por hora por IP (`429 RATE_LIMITED` con `Retry-After`).

**Validación de cifras:** antes de devolver `answer`, el Backend comprueba que toda cifra de kg CO2e aparezca en el contexto enviado; si no, descarta la respuesta y aplica `FALLBACK` con `INVALID_AI_RESPONSE`.

### 18.2 Política Backend → Mercado Pago

Timeout de 10 segundos. Se reintentan lecturas una vez; la creación de preferencias y los reembolsos usan claves idempotentes estables y solo se repiten con la misma clave. Falla definitiva → `502 PAYMENT_PROVIDER_ERROR`. Los reembolsos no confirmados quedan en `REQUESTED` y la tarea de reconciliación continúa hasta confirmar o marcar fallo definitivo.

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
| IA Core o Gemini | Sin agente | `FALLBACK` con FAQ y formulario de contacto; la tienda sigue vendiendo. |
| Gmail | Sin correos | Cola con reintentos; el estado del pedido sigue visible en pantalla; alerta por UptimeRobot. |
| ImageKit | Sin imágenes | Marcadores de posición; se puede seguir comprando. |
| Mercado Pago | Sin pagos nuevos | `502 PAYMENT_PROVIDER_ERROR`; no se crean pedidos colgados. |
| Neon | Sin datos | El Backend responde `503`; el Frontend muestra el sitio pre-generado con aviso. |
| Backend (Render) | Sin API | El sitio estático sigue visible; compras y precios en vivo no disponibles hasta reiniciar. |
| Reconstrucción del sitio | Catálogo estático desactualizado | Se mantiene la versión anterior; los precios siguen en vivo. |

---

## 19. Despliegue, Entornos y Plataformas

### 19.1 Plataformas y salida de emergencia

Valores verificados el 9 de diciembre de 2026. Todas se crean sin tarjeta.

| Plataforma | Uso | Límite que importa | Mitigación | Primer pago si se supera |
| --- | --- | --- | --- | --- |
| Render (cuenta #1) | Backend | 750 horas al mes por cuenta; 512 MB y 0,1 CPU; se duerme a los 15 min sin tráfico; puede reiniciar en cualquier momento | Imagen nativa, UptimeRobot cada 5 min, un solo servicio por cuenta | Instancia de pago de Render (desde unos 7 USD al mes) |
| Render (cuenta #2) | IA Core | Los mismos | Los mismos | Igual |
| Cloudflare Pages | Frontend | 500 builds al mes | Reconstrucción con espera mínima de 3 h | Plan de pago de Cloudflare |
| Neon | Base de datos | 1 GB; 100 horas de cómputo por proyecto; historial de 6 horas | `/health/live` sin base; purga de datos | Neon Launch |
| ImageKit | Imágenes y documentos | 20 GB de ancho de banda al mes y 3 GB de almacenamiento; la entrega se detiene al agotar | Ver 14.3 | Plan Lite de ImageKit |
| Gmail API | Correo | ~500 destinatarios al día | Cola y prioridades | Dominio propio y proveedor transaccional |
| Gemini (gratis) | Agente | Cuota variable; los prompts del plan gratuito pueden usarse para mejorar productos de Google | Sin datos personales hacia el modelo; tope diario | Plan de pago de Gemini |
| Auth0 | Identidad | 25 000 usuarios activos al mes | — | Plan de pago de Auth0 |
| GitHub | Código fuente | Repositorio público | Repositorio público | — |

**Orden de gasto recomendado cuando haya ingresos:** (1) instancia de pago para el Backend, (2) dominio propio (~10–15 USD al año) y correo transaccional, (3) Neon Launch, (4) instancia de pago para el IA Core, (5) ImageKit Lite, (6) Gemini de pago.

**Riesgo asumido del prototipo:** las dos cuentas de Render usan sus propias cuotas gratuitas; Render indica que sus instancias gratuitas no son para uso comercial de producción, pero sirven para este prototipo y sus demostraciones. Las cuentas se abren con identidades reales del proyecto. Si Render suspende una cuenta, se aplica el primer paso del orden de gasto. La falta de dominio propio implica que, cuando Gmail deje de ser viable, se necesitará comprar uno.

### 19.2 Imagen y despliegue

- **Backend:** Maven con perfil `native`; antes de desplegar, el equipo compila con GraalVM Community 25, ejecuta las pruebas sobre el ejecutable nativo y verifica que la imagen arranque. La publicación y el despliegue se realizan manualmente desde la plataforma elegida.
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
| Privacidad | Minimización de datos; aviso simple de prototipo; sin datos personales conocidos en logs ni hacia Gemini después de la redacción; eliminación local idempotente; mensajes redactados y purgados a los 30 días; chat de demostración sin datos sensibles reales | Revisión funcional por hito; esta arquitectura no declara cumplimiento comercial o legal de producción |
| Accesibilidad | WCAG 2.2 AA; navegación completa con teclado; foco visible; contraste AA; `prefers-reduced-motion`; sin violaciones críticas ni serias de axe en las páginas clave | axe y revisión manual por hito |
| Sostenibilidad digital | Modo oscuro (`prefers-color-scheme` y selector manual); imágenes en formato moderno por ImageKit; miniaturas ≤ 150 KB y fichas ≤ 400 KB por imagen; JS inicial ≤ 170 KB comprimido por ruta; sin reproducción automática | Lighthouse y revisión de peso |
| Observabilidad | Logs en JSON con `request_id` y sin datos personales; `/health/live`, `/health/ready`, `/health/email` | Revisión en Render |
| Mantenibilidad | Contrato OpenAPI primero; cobertura mínima del 70 % de líneas en reglas de dominio (impacto, inventario, pagos); migraciones SQL compatibles hacia atrás | Reporte de pruebas en el PR |

---

## 21. Responsabilidades por Squad

### Squad Backend & Cloud

**Stack:** Java 25, Spring Boot 4.1.3, GraalVM nativo, PostgreSQL (Neon), Flyway, Docker.

- Todos los endpoints de la sección 3, `ImpactService`, pagos, inventario, correo, imágenes, autenticación y roles.
- Contrato Backend ↔ IA Core: normalización, validación de la respuesta, política de timeout, reintento y fallback, y la construcción final de `escalation_reasons`.
- Tablas y migraciones de la sección 15; tareas programadas (vencimiento de reservas, reconciliación de pagos y reembolsos, correo, reconstrucción, purgas, expiración de certificaciones y bajas de Auth0).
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

- Para la demo: catálogo, fichas, alternativas de menor huella, filtros, carrito, checkout y autenticación CUSTOMER. Los paneles de marca y administración se difieren según la sección 0.3.
- Widget del agente con estados `ANSWERED`, `NEEDS_HUMAN` y `FALLBACK`. En la demo, el contacto humano usa un canal configurado y no persiste solicitudes.
- Reglas anti-greenwashing de la sección 9.6, modo oscuro, WCAG 2.2 AA, estados de vacío, cargando y error en toda pantalla.
- *Loader* de imágenes de ImageKit, SDK de Auth0, consumo del cliente tipado generado desde OpenAPI.

### Squad Producto

**Gestión y QA**

- Cargar y documentar el conjunto inicial de factores de emisión, materiales, distancias y líneas base, **verificando la licencia de cada fuente**.
- Redactar las FAQ iniciales (mínimo 20), artículos educativos y los avisos simples de prototipo, términos de compra y devoluciones para los países activados. El despliegue de hackathon no se presenta como un servicio comercial ni como una revisión de cumplimiento legal de producción.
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
- **Reembolsos parciales y devoluciones automatizadas.** Reembolso total manual por un PLATFORM_ADMIN.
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
| R3 | Webhook de Mercado Pago duplicado, desordenado o perdido | Alta | Alto | Idempotencia; consulta al proveedor; reconciliación cada 10 min | Backend |
| R4 | Pago aprobado después de vencer la reserva | Media | Alto | Reintento de reserva dentro de 7 días; reembolso automático si no hay stock | Backend |
| R5 | Sobreventa por compras simultáneas | Media | Alto | Reserva atómica con `UPDATE` condicionado y `CHECK` | Backend |
| R6 | Pago en efectivo (OXXO, Rapipago) tarda días | Alta | Medio | Extender reserva según la expiración del comprobante | Backend |
| R7 | La marca declara datos ambientales engañosos | Media | Alto | Calidad del dato visible; sellos solo verificados; reglas anti-greenwashing | Producto |
| R8 | El agente inventa una cifra o un dato | Media | Alto | Solo contexto recibido; validación de cifras en el Backend; evals | IA Core |
| R9 | Gemini sin cuota o con prompts usados para mejorar productos de Google | Alta | Medio | Tope diario; `FALLBACK`; sin datos personales; plan de pago como salida | IA Core |
| R10 | Inyección de prompt o abuso del chat | Media | Medio | Turnstile; límites; clave interna; redacción de datos personales | Backend |
| R11 | Gmail bloquea la cuenta o el token caduca | Media | Medio | Cola con reintentos; `/health/email` con alerta; runbook; el pedido se ve en pantalla | Backend |
| R12 | Correos a Outlook/Hotmail llegan a spam o se rechazan sin dominio autenticado | Media | Medio | Ningún flujo crítico depende del correo; comprar dominio cuando haya ingresos | Producto |
| R13 | ImageKit agota el ancho de banda y las imágenes desaparecen | Media | Alto | Revisión semanal; calidad por defecto; marcador de posición; plan Lite | Backend |
| R14 | Pérdida de datos por error humano o migración defectuosa (Neon: 6 h de historial) | Baja | Alto | Revisar opciones de recuperación del proveedor | Backend |
| R15 | Cambio de precio o stock entre ver y pagar | Alta | Medio | Precios en vivo; revalidación `PRICE_CHANGED` | Backend |
| R16 | El catálogo estático queda desactualizado | Alta | Bajo | Precios y stock en vivo; reconstrucción con espera mínima | Frontend |
| R17 | Imagen nativa falla solo en tiempo de ejecución | Media | Alto | Pruebas sobre el ejecutable nativo y prueba de humo antes de desplegar | Backend |
| R18 | Incumplimiento legal por país (privacidad, retracto, publicidad ambiental) | Media | Alto | Aviso de prototipo, credenciales locales, tarifas y prueba de compra; países sin configuración permanecen apagados | Producto |
| R19 | Neon agota sus horas de cómputo | Baja | Medio | `/health/live` sin base; consultas con caché de 60 s | Backend |
| R20 | Cuenta de Mercado Pago de un país no disponible | Alta | Medio | Países apagados por configuración hasta tener cuenta local | Producto |
| R21 | Fuga de secretos en un repositorio público | Baja | Alto | Push protection; secretos solo en plataformas; rotación inmediata | Backend |
| R22 | Contracargo sobre un pedido ya enviado | Media | Medio | Pedido a `REFUNDED` con motivo `CHARGEBACK`; aviso a marcas | Backend |

## Anexo B. Lista de Verificación de la Demo

1. Aviso de prototipo, términos de compra y política de privacidad visibles en los países que se activen; no presentar el sitio como comercio de producción.
2. Credenciales de prueba de Mercado Pago cargadas y compra de prueba de extremo a extremo realizada en cada país habilitado.
3. Consentimiento de OAuth de Google configurado para el prototipo y `/health/email` en `OK`.
4. Aplicaciones de Facebook, Google y Microsoft en modo activo en Auth0; passkeys habilitadas para los admins.
5. Conjunto de factores de emisión activo, con licencias de fuentes verificadas y líneas base cargadas.
6. FAQ inicial (mínimo 20 entradas) publicada.
7. Procedimiento manual de despliegue comprobado.
8. LCP, accesibilidad (axe) y pruebas de carga dentro de los umbrales de la sección 20.
9. UptimeRobot con los monitores de ambos servicios y alertas por correo.
10. La rama de demo estable y las credenciales de prueba están configuradas.
