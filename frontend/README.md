# EcoShop web

Base estática de Next.js, React, TypeScript y Material UI. Usá Node 22.21.1 o superior y pnpm 9.15.0, la versión indicada en packageManager. El mínimo de Node permite ejecutar las pruebas que importan TypeScript directamente.

```sh
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

Abrí http://localhost:3000. La portada sigue la referencia visual de EcoShop. Los recortes WebP de public/home proceden de los mockups proporcionados para el proyecto. La navegación móvil y el carrito de demostración usan diálogos nativos. Apariencia permite seguir el sistema o elegir un tema manual.

## Datos y alcance

- src/lib/home-data.ts define el modelo y el proveedor de datos de demostración. La portada y el catálogo identifican estos datos como ilustrativos. Los precios no son comerciales vigentes y la interfaz aún no consulta stock real. El catálogo funcional corresponde al issue #22, tras el contrato del #13. El carrito es temporal, se reinicia al recargar y no procesa compras.
- El contrato público de exportación y precios de catálogo corresponde al issue #13. Cuando esté publicado, regenerá el cliente y sustituí el proveedor de demostración por un adaptador al contrato. La arquitectura exige obtener precios y stock vigentes al abrir cada pantalla y usar una sola consulta de precios por pantalla. El HTML estático por sí solo no garantiza valores vigentes.
- src/components/workspace/WorkspaceLayout.tsx ofrece una estructura adaptable para futuros paneles de empresa y plataforma. src/lib/api/brand-metrics.ts usa el contrato existente de métricas de marca. La identidad y las operaciones de panel corresponden a sus tickets. El cliente configurado por el flujo de identidad podrá proporcionarse al adaptador.
- Las rutas de cuenta y la compra quedan pendientes de sus respectivos flujos.
- El contenido informativo se genera desde ../test-data/demo-faq-and-notices.json con pnpm demo:generate. Verificá su sincronización con pnpm demo:check.

## Configuración pública

Copiá .env.example a .env.local antes de iniciar o compilar. Los valores NEXT_PUBLIC_ se incorporan al navegador durante el build. Usá solo URLs públicas sin credenciales ni parámetros y volvé a compilar al cambiarlas.

- NEXT_PUBLIC_API_URL apunta a la raíz del backend y usa http://localhost:8080 por defecto.
- NEXT_PUBLIC_IMAGEKIT_URL_ENDPOINT es el endpoint HTTPS público de ImageKit. Sin configuración, ProductImage muestra un marcador.
- NEXT_PUBLIC_AUTH0_DOMAIN, NEXT_PUBLIC_AUTH0_CLIENT_ID y NEXT_PUBLIC_AUTH0_AUDIENCE son identificadores públicos del cliente SPA de Auth0; no son secretos y nunca deben contener credenciales. Sin ellos la aplicación compila y /account muestra «Cuenta no habilitada». El audience debe coincidir con el identificador de la API en Auth0. El despliegue se detalla en ../docs/runbooks/despliegue-identidad.md.

## Contrato y componentes

La fuente de verdad es ../docs/api/openapi.yaml. Tras modificarla ejecutá pnpm api:generate e incluí src/lib/api/schema.d.ts en el cambio. pnpm api:check comprueba la sincronización.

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

Publicá out/ en un host estático que resuelva las rutas sin extensión a sus archivos .html. La compilación no requiere un backend activo. En PowerShell podés usar Edge instalado con `$env:BROWSER_CHANNEL="msedge"` antes de ejecutar las pruebas de navegador.

El presupuesto de JavaScript inicial es de 170 000 bytes comprimidos por ruta. scripts/size.mjs suma los archivos externos únicos del HTML moderno comprimidos con Brotli. Excluye scripts nomodule, código inline y cargas posteriores. Agregá las rutas nuevas al script.

Las pruebas de navegador cubren 320 y 1200 px, ambos temas, foco, menú con teclado, carrito, filtros, búsqueda, persistencia de apariencia y reglas automáticas de axe hasta WCAG 2.2 AA con movimiento reducido. La automatización cubre las reglas disponibles en axe. Complementala con revisión manual de teclado, foco, contraste AA, lector de pantalla y dispositivos reales.
