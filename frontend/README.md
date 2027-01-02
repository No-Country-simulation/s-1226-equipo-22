# EcoShop web

Base estática de Next.js, React, TypeScript y Material UI. Usá Node 22.21.1 o superior y pnpm 9.15.0, la versión indicada en packageManager. El mínimo de Node permite ejecutar las pruebas que importan TypeScript directamente.

```sh
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

Abrí http://localhost:3000. La portada sigue la referencia visual de EcoShop. Los recortes WebP de public/home proceden de los mockups proporcionados para el proyecto. La navegación móvil usa un diálogo nativo. Apariencia permite seguir el sistema o elegir un tema manual.

## Datos y alcance

### Catálogo de marca y plataforma (#25)

`/workspace` separa el registro de marcas, la gestión de la empresa propia y la administración de plataforma según los permisos que devuelve el Backend. Permite crear y publicar productos, editar el impacto, organizar la galería, administrar variantes, precios e inventario y revisar errores de validación. La publicación sigue requiriendo aprobación de la marca. Los clientes conservan su experiencia de cuenta y compra.

Las imágenes pueden subirse directamente desde el navegador a ImageKit con credenciales de un solo uso firmadas por el Backend, o registrarse con `file_id` y ruta/URL pública existente. Solo se guardan referencias y metadatos. Cada archivo se valida como JPEG, PNG, WebP o AVIF y tiene un máximo de 5 MiB.

### Panel de operaciones (#26)

`/operations` reúne los envíos por marca, la revisión de certificaciones y el cierre de solicitudes de contacto. Es una funcionalidad posterior a la demo. Reutiliza `WorkspaceLayout` y el cliente autenticado existente.

El panel consulta las rutas protegidas y muestra las secciones autorizadas por el Backend. La pertenencia a una marca se resuelve en la base de datos. Los pedidos incluyen únicamente sus renglones. Los cambios de envío respetan las transiciones de ARCHITECTURE §7.3 y registran auditoría.

La revisión solicita una URL temporal para consultar el documento privado. El rechazo exige un motivo y una explicación cuando se elige “Otro motivo”. El cierre de contacto usa una clave de idempotencia y encola la respuesta mediante el mecanismo del #21. El estado de entrega del correo depende del worker de ese servicio.

Las rutas de envío por marca y sus esquemas se documentan en `docs/api/openapi.yaml`. La interfaz utiliza la estructura visual compartida de paneles. La presentación y los contratos quedan sujetos a revisión de integración.

- El build obtiene `GET /api/v1/catalog/export` con el secreto de servidor `ECOSHOP_CATALOG_BUILD_KEY` y pre-genera la portada, el catálogo y una ficha `/product/<slug>` por producto publicado. La información ambiental y editorial se sirve desde ese HTML; precio y stock se consultan después con `GET /api/v1/catalog/prices` y nunca se presentan como vigentes desde la instantánea del build. Las búsquedas, filtros y páginas no iniciales consultan el contrato `../docs/api/catalog.yaml`.
- `/catalog` implementa búsqueda, filtros por categoría, material, origen, marca e impacto, ordenamiento, paginación y estado vacío. `/product/<slug>` presenta datos ambientales, calidad, materiales, origen, transporte, metodología, certificaciones autorizadas y hasta tres alternativas que devuelve el Backend.
- `src/components/workspace/WorkspaceLayout.tsx` ofrece la estructura compartida para los paneles de catálogo y operaciones.
- El carrito `/cart` conserva SKU, cantidad y datos de presentación en `localStorage` para sobrevivir a la autenticación y al retorno del proveedor de pago. Los precios, importes y el impacto que muestra el carrito proceden de `POST /api/v1/checkout/quote`; el carrito no calcula importes.
- `/checkout` requiere una sesión CUSTOMER y una dirección propia de México. Permite elegir una dirección guardada o crear otra, vuelve a cotizar los cambios y envía los importes confirmados con una `Idempotency-Key`. Ante `PRICE_CHANGED`, presenta la nueva cotización y exige confirmación explícita antes de volver a enviar.
- `/checkout/result?order=<id>` consulta el pedido y solicita al Backend sincronizar el pago pendiente. `/account/orders` y `/account/orders/detail?order=<id>` consumen el historial y detalle de pedidos propios.
- El contenido informativo se genera desde ../test-data/demo-faq-and-notices.json con pnpm demo:generate. Verificá su sincronización con pnpm demo:check.

## Configuración pública

Copiá .env.example a .env.local antes de iniciar o compilar. Los valores NEXT_PUBLIC_ se incorporan al navegador durante el build. Usá solo URLs públicas sin credenciales ni parámetros y volvé a compilar al cambiarlas.

- NEXT_PUBLIC_API_URL apunta a la raíz del backend y usa http://localhost:8080 por defecto.
- `ECOSHOP_CATALOG_BUILD_KEY` es obligatorio durante `pnpm build`; debe coincidir con el secreto del Backend. Es una variable privada del entorno de compilación, nunca debe usar el prefijo `NEXT_PUBLIC_` ni formar parte del hosting estático.
- NEXT_PUBLIC_IMAGEKIT_URL_ENDPOINT es el endpoint HTTPS público de ImageKit. Sin configuración, ProductImage muestra un marcador.
- El Backend firma `POST /api/v1/uploads/auth`; configura allí `IMAGEKIT_PUBLIC_KEY` y `IMAGEKIT_PRIVATE_KEY`. La clave privada nunca debe llegar al navegador. `IMAGEKIT_UPLOAD_AUTH_TTL_SECONDS` usa 300 segundos por defecto y debe ser menor a 3600.
- NEXT_PUBLIC_AUTH0_DOMAIN, NEXT_PUBLIC_AUTH0_CLIENT_ID y NEXT_PUBLIC_AUTH0_AUDIENCE son identificadores públicos del cliente SPA de Auth0; no son secretos y nunca deben contener credenciales. Sin ellos la aplicación compila y /account muestra «Cuenta no habilitada». El audience debe coincidir con el identificador de la API en Auth0. El despliegue se detalla en ../docs/runbooks/despliegue-identidad.md.
- `NEXT_PUBLIC_TURNSTILE_SITE_KEY` es la **site key pública** del widget Turnstile de Cloudflare y se incorpora al frontend durante el build. Créala en Cloudflare Turnstile y registra los hosts donde se publicará la tienda. No es la secret key: configura la secret key únicamente en Backend como `ECOSHOP_AGENT_TURNSTILE_SECRET`. Mientras falte la site key, la tienda y su navegación siguen disponibles y el widget explica que el chat todavía no está habilitado.
- `NEXT_PUBLIC_AGENT_CONTACT_EMAIL` define el correo que se presenta cuando Backend ofrece contacto humano. El valor por defecto `ecoshop.marketplace@gmail.com` es el canal elegido para esta demo y también está registrado en `ARCHITECTURE.md` §12.2. El enlace abre el cliente de correo de la persona; EcoShop no envía ni confirma solicitudes.

El widget envía el primer mensaje a `POST /api/v1/agent/chat` con el token Turnstile. El Backend valida el token y devuelve una sesión firmada de 30 minutos; los mensajes posteriores usan esa sesión. El frontend mantiene la sesión y el contexto conversacional solo en memoria y los descarta al cerrar o recargar; no almacena una transcripción como historial. El Backend puede conservar el mensaje actual ya redactado y métricas técnicas de cada interacción por hasta 30 días para operación; no se conserva el historial conversacional. El estado `FALLBACK` se marca como respuesta de respaldo no verificada. El frontend nunca llama al IA Core.

## Contrato y componentes

La fuente de verdad es ../docs/api/openapi.yaml, que incorpora los contratos de catálogo de ../docs/api/catalog.yaml. Regenerá `src/lib/api/schema.d.ts` con `pnpm api:generate` y verificá su sincronización con `pnpm api:check`.

El cliente tipado está en src/lib/api/client.ts. LoadingState anuncia la carga, ErrorState admite onRetry y EmptyState admite una acción con onAction y actionLabel. Pasá callbacks desde un componente cliente.

ProductImage recibe filePath, alt y variant. Usa transformaciones de ImageKit en WebP y conserva el espacio del marcador ante fallos. Los presupuestos por imagen son 150 KB para miniaturas y 400 KB para fichas. Comprobá los tamaños de los originales reales en la pestaña Red con la caché desactivada.

## Exportación y validación

```sh
pnpm api:check
pnpm demo:check
pnpm lint
pnpm test
pnpm build
pnpm size
pnpm exec playwright install chromium
pnpm test:browser
```

Publicá out/ en un host estático que resuelva las rutas sin extensión a sus archivos .html. Durante la compilación el Backend debe estar accesible para la exportación protegida; si falla o falta el secreto, el build falla en vez de publicar páginas incompletas. `pnpm build:fixture` ejecuta un build local contra una exportación de prueba y comprueba que el secreto no llegue a los archivos publicados. En PowerShell podés usar Edge instalado con `$env:BROWSER_CHANNEL="msedge"` antes de ejecutar las pruebas de navegador.

El presupuesto de JavaScript inicial es de 170 000 bytes comprimidos por ruta. scripts/size.mjs suma los archivos externos únicos del HTML moderno comprimidos con Brotli. Excluye scripts nomodule, código inline y cargas posteriores. Agregá las rutas nuevas al script.

Las pruebas de navegador cubren 320, 768, 1024 y 1200 px, ambos temas, foco, menú con teclado, carrito, filtros, búsqueda, persistencia de apariencia y reglas automáticas de axe hasta WCAG 2.2 AA con movimiento reducido. La automatización cubre las reglas disponibles en axe. Complementala con revisión manual de teclado, foco, contraste AA, lector de pantalla y dispositivos reales.
