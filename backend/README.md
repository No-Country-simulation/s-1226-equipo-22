# EcoShop backend

Base del servicio Java (issue #4): Spring Boot 4.1.3, Java 25, imagen nativa, Flyway solo SQL, PostgreSQL.

## Requisitos

- JDK 25 (para ejecutar pruebas y el perfil JVM de desarrollo)
- Docker (incluye GraalVM Community 25 en su etapa de build)
- Docker (PostgreSQL local) o una base Neon de desarrollo
- Maven Wrapper (`./mvnw`)

## Inicio local

1. Copia las variables de ejemplo (valores falsos; no subas un `.env` real):

   ```bash
   cp .env.example .env
   ```

2. Levanta PostgreSQL:

   ```bash
   docker compose up -d
   ```

   O apunta `SPRING_DATASOURCE_*` a Neon. El pool Hikari queda en máximo 5 conexiones y reintenta una vez al despertar la base.

3. Arranca la API:

   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
   ```

4. Comprueba:

   - `GET http://localhost:8080/health/live` — no toca la base
   - `GET http://localhost:8080/health/ready` — `SELECT 1`
   - Contrato: [`docs/api/openapi.yaml`](../docs/api/openapi.yaml) (`info.version: 1.1.0`)

## Identidad y autorización

Los endpoints de identidad (`/api/v1/me` y `/api/v1/me/addresses`) exigen un `Authorization: Bearer <JWT>`
emitido por Auth0. El servicio actúa como **OAuth2 Resource Server** y valida firma, emisor, audiencia y
expiración contra el JWKS del tenant (issue #7).

Configura las variables en `.env` (ver `.env.example`):

- `AUTH0_ISSUER_URI` — emisor del tenant, con barra final (ej. `https://example.us.auth0.com/`).
- `AUTH0_AUDIENCE` — identificador de la API en Auth0.
- `AUTH0_JWK_SET_URI` — (opcional) URL del JWKS del tenant. Si se define, el decoder usa `withJwkSetUri()`
  y no depende del descubrimiento OIDC al arrancar. Si se omite, se usa el descubrimiento OIDC de
  `AUTH0_ISSUER_URI` (`withIssuerLocation()`), que exige conectividad con Auth0 durante la construcción
  del bean y puede impedir el arranque si el proveedor no responde.

Con `AUTH0_ISSUER_URI` vacío, ningún token es válido y el arranque no depende de la red; el resto de
endpoints públicos (health, catálogo, contenido y webhooks) siguen disponibles.

Para permitir cargas de imágenes de catálogo a ImageKit (#46), configura `IMAGEKIT_PUBLIC_KEY` y
`IMAGEKIT_PRIVATE_KEY` en el entorno del Backend. La clave privada firma `POST /api/v1/uploads/auth`
y nunca se devuelve al navegador. `IMAGEKIT_UPLOAD_AUTH_TTL_SECONDS` es opcional, por defecto 300
segundos y debe ser menor de 3600. El endpoint rechaza la subida si faltan las claves o el TTL no es
válido. Configura `NEXT_PUBLIC_IMAGEKIT_URL_ENDPOINT` en el build del Frontend para mostrar las imágenes.

Para permitir cargas de imágenes de catálogo a ImageKit (#46), configura `IMAGEKIT_PUBLIC_KEY` y
`IMAGEKIT_PRIVATE_KEY` en el entorno del Backend. La clave privada firma `POST /api/v1/uploads/auth`
y nunca se devuelve al navegador. `IMAGEKIT_UPLOAD_AUTH_TTL_SECONDS` es opcional, por defecto 300
segundos y debe ser menor de 3600. El endpoint rechaza la subida si faltan las claves o el TTL no es
válido. Configura `NEXT_PUBLIC_IMAGEKIT_URL_ENDPOINT` en el build del Frontend para mostrar las imágenes.

Los claims de correo (`https://ecoshop.app/email` y `https://ecoshop.app/email_verified`) los añade una
Action de Auth0; si faltan, el servicio recurre a los claims estándar `email` / `email_verified`.

Endpoints:

- `POST /api/v1/me` — crea o sincroniza el perfil local (idempotente).
- `GET /api/v1/me` — devuelve el perfil del cliente.
- `PATCH /api/v1/me` — actualiza el nombre visible (`display_name`).
- `GET /api/v1/me/addresses` — lista las direcciones propias.
- `POST /api/v1/me/addresses` — crea una dirección propia (el país debe pertenecer al alcance de demo).
- `DELETE /api/v1/me/addresses/{id}` — elimina una dirección propia (404 si no existe o no pertenece al cliente).

## Inventario y reservas

`InventoryService` reserva las líneas de un pedido persistido mediante actualizaciones condicionales y transacciones. El checkout debe crear el pedido y sus líneas y llamar a `reserve` en la misma transacción. Para pagos y cancelaciones, el llamador debe actualizar el estado del pedido en la misma transacción que `consume` o `release`. `reholdReleased` permite intentar recuperar stock para un pedido expirado antes de consumirlo.

La variable `RESERVATION_TTL_MINUTES` tiene valor inicial 30. La tarea corre al arrancar y cada cinco minutos. Requiere un bean `ReservationPaymentProbe` para liberar reservas vencidas. La integración real se entrega en #18. Un fallo de consulta conserva la reserva para reintentar. Las pruebas usan un adaptador de prueba.

El ajuste de stock se expone en `PATCH /api/v1/brand/skus/{id}/stock` según el contrato OpenAPI.

## Migraciones

Flyway aplica `src/main/resources/db/migration/*.sql`. No hay generación ORM ni `ddl-auto`.

## Imagen nativa

```bash
docker build -t ecoshop-backend .
```

El `Dockerfile` compila el ejecutable Linux con GraalVM Community 25 en una etapa multi-stage y lo copia a una imagen Debian pequeña. La misma imagen se usa en todos los entornos y pasa `-Xmx320m` en el comando de arranque. Render usa esta receta mediante `render.yaml`; las claves y credenciales se configuran como variables de ejecución.
