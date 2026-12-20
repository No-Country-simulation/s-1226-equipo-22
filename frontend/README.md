# EcoShop web

Desde la raíz del repositorio, con Node 24 y pnpm 9.15.0 (versión de packageManager), ejecutá lo siguiente.

```sh
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

Abrí http://localhost:3000 y /catalog. El catálogo presenta un estado vacío hasta integrar el contrato de productos. La navegación móvil usa un diálogo nativo. Probá Tab, Enter y Escape. Apariencia permite seguir al sistema o guardar un tema manual.

## Configuración pública

Para cambiar los valores, copiá .env.example a .env.local antes de iniciar o compilar. Next inserta los valores NEXT_PUBLIC_ en el navegador durante el build. Usá exclusivamente URLs públicas sin tokens, claves, credenciales ni parámetros. Volvé a compilar al cambiarlas.

- NEXT_PUBLIC_API_URL apunta a la raíz del backend. Por defecto usa http://localhost:8080. En despliegues configurá HTTPS. El contrato ya incluye /api/v1 donde corresponda.
- NEXT_PUBLIC_IMAGEKIT_URL_ENDPOINT es el endpoint HTTPS público del proyecto. Si se omite se muestra un marcador.

## Contrato y componentes

La fuente de verdad es ../docs/api/openapi.yaml. Tras un cambio ejecutá `pnpm api:generate` e incluí src/lib/api/schema.d.ts en el mismo cambio. El cliente openapi-fetch de src/lib/api/client.ts usa esas rutas y respuestas. Ejemplo de uso en una función asíncrona con el backend disponible.

```ts
import { apiClient } from "@/lib/api/client";

const { data, error, response } = await apiClient.GET("/health/ready");
```

En src/components/feedback, LoadingState anuncia la carga, ErrorState acepta onRetry y EmptyState admite una acción con onAction y actionLabel. Pasá los callbacks desde un componente cliente. FeedbackContainer comparte distribución y roles.

ProductImage recibe filePath (ruta pública original con barra inicial), alt descriptivo y variant (thumbnail o detail). Usa [transformaciones de ImageKit](https://imagekit.io/docs/image-transformation) con WebP y reserva un marco cuadrado. Si falta la ruta o falla la descarga, mantiene el marco con un texto alternativo. Verificá cada recurso real en Red con la caché desactivada. El tamaño depende del original. Máximos de 150 KB por miniatura y 400 KB por ficha.

## Verificación y exportación estática

```sh
pnpm api:check
pnpm lint
pnpm test
pnpm build
pnpm size
pnpm exec playwright install chromium
pnpm test:browser
```

Publicá el contenido de out/ en un host estático que resuelva /catalog como /catalog.html. La aplicación se genera sin un backend activo. La prueba de navegador sirve out/ en loopback y usa Chromium. Si ya tenés Edge, podés omitir la instalación de Chromium y ejecutar `$env:BROWSER_CHANNEL="msedge"` en PowerShell antes de la prueba.

El presupuesto de JS inicial es de 170 KB comprimidos por ruta. El script suma los archivos JS externos únicos referenciados por el HTML de cada ruta moderna, comprimidos individualmente con Brotli. Excluye scripts nomodule, código inline y cargas posteriores. Agregá las rutas nuevas a scripts/size.mjs.

La prueba de navegador revisa inicio y catálogo a 320 y 1200 px, temas claro y oscuro, foco, teclado, toque, persistencia y reglas automáticas de axe con movimiento reducido. Complementá con revisión manual de contraste AA, lector de pantalla y dispositivos reales.
