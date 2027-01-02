# Runbook — Despliegue de identidad y cuenta (issue #15)

Pasos para dejar operativa la autenticación y la experiencia de cuenta en los entornos
desplegados. En local basta con `frontend/.env.local` y `backend/.env`; este runbook cubre la
demo de `develop` y la estable de `main` (Cloudflare Pages + Render).

Referencias: ARCHITECTURE §13 (identidad) y §19 (despliegue), `backend/README.md` y
`frontend/README.md`.

No contiene secretos ni identificadores reales: los valores concretos se cargan en cada
plataforma. El repositorio solo guarda valores de ejemplo en los `.env.example`.

## 1. Configuración del tenant de Auth0 (una sola vez)

### 1.1 API (el audience)

`Applications → APIs → Create API`:

- **Identifier:** identificador propio de la API; este proyecto usa `https://api.ecoshop.app`.
  Es una cadena opaca: no es un secreto y no necesita resolver a un dominio real.
- **Signing Algorithm:** `RS256`.
- **Permissions:** ninguna. El backend autoriza por `authenticated()` en `/api/v1/me/**`
  ([SecurityConfig](../../backend/src/main/java/app/ecoshop/backend/security/SecurityConfig.java))
  y resuelve los roles en la base de datos (ARCHITECTURE §13.2), no en el token.

> El identificador debe ser **idéntico** en Auth0, en `AUTH0_AUDIENCE` (backend) y en
> `NEXT_PUBLIC_AUTH0_AUDIENCE` (frontend). En Auth0 no se puede modificar una vez creado.

### 1.2 Aplicación SPA

Una aplicación de tipo **Single Page Application** (cliente público, **sin client secret**).
Anotar su **Client ID**: es un identificador público, no un secreto.

### 1.3 Action de claims de correo

El access token de una API propia no incluye `email` por defecto, y el backend lo necesita para
crear el perfil. Sin esta Action, `POST /api/v1/me` responde `400` con
`identity does not include an email address` (ARCHITECTURE §13.1).

`Actions → Library → Create Action` (trigger `Login / Post Login`, runtime Node) y pegar:

```javascript
exports.onExecutePostLogin = async (event, api) => {
  const namespace = "https://ecoshop.app";
  if (event.user.email) {
    api.accessToken.setCustomClaim(`${namespace}/email`, event.user.email);
    api.accessToken.setCustomClaim(
      `${namespace}/email_verified`,
      Boolean(event.user.email_verified),
    );
  }
};
```

Desplegar la Action (**Deploy**) y añadirla al flujo **Login** después del bloque de inicio
(**Apply**).

### 1.4 URLs permitidas

En `Applications → la SPA → Settings`, usando el dominio real del frontend (`<frontend>`):

| Campo | Valor |
| --- | --- |
| Allowed Callback URLs | `https://<frontend>/account` |
| Allowed Logout URLs | `https://<frontend>/` |
| Allowed Web Origins | `https://<frontend>` |

Mantener también las de local (`http://localhost:3000/account` y `http://localhost:3000/`) si se
prueba en desarrollo. La ruta de retorno siempre es `/account`
([AuthProvider](../../frontend/src/providers/AuthProvider.tsx)).

## 2. Variables de entorno

### 2.1 Frontend — Cloudflare Pages (variables de **build**)

Con `output: "export"`, las variables `NEXT_PUBLIC_*` se incorporan al bundle **durante
`next build`**, no en tiempo de ejecución. Hay que definirlas en el entorno de compilación del
proyecto y **reconstruir** después de cambiarlas.

- `NEXT_PUBLIC_AUTH0_DOMAIN` — dominio del tenant, p. ej. `<tenant>.us.auth0.com`.
- `NEXT_PUBLIC_AUTH0_CLIENT_ID` — Client ID de la SPA.
- `NEXT_PUBLIC_AUTH0_AUDIENCE` — mismo identificador que en Auth0 y en el backend.
- `NEXT_PUBLIC_API_URL` — URL pública del backend.
- `NEXT_PUBLIC_IMAGEKIT_URL_ENDPOINT` — endpoint público de ImageKit.

Sin las tres variables de Auth0, `authConfig` queda en `undefined` y la aplicación compila y se
despliega con normalidad: `/account` muestra «Cuenta no habilitada» en lugar del flujo de sesión
([auth.ts](../../frontend/src/config/auth.ts)).

### 2.2 Backend — Render (variables de **ejecución**)

- `AUTH0_ISSUER_URI` — emisor del tenant, **con barra final** (`https://<tenant>.us.auth0.com/`).
- `AUTH0_AUDIENCE` — el mismo identificador de la API.
- `AUTH0_JWK_SET_URI` — (recomendado) `https://<tenant>.us.auth0.com/.well-known/jwks.json`. Si
  se define, el arranque no depende del descubrimiento OIDC en línea.
- `ECOSHOP_CORS_ALLOWED_ORIGINS` — debe incluir el origen del frontend.
- `IMAGEKIT_PUBLIC_KEY` y `IMAGEKIT_PRIVATE_KEY` — credenciales de ImageKit para firmar subidas
  directas; la privada se guarda solo como variable secreta del Backend en Render.
- `IMAGEKIT_UPLOAD_AUTH_TTL_SECONDS` — opcional; 300 por defecto, menor a 3600.

En el build de Frontend define `NEXT_PUBLIC_IMAGEKIT_URL_ENDPOINT` con el endpoint público de
ImageKit para presentar imágenes. No agregues la clave privada al entorno de build del Frontend.

Con `AUTH0_ISSUER_URI` vacío ningún token es válido y el arranque no depende de la red; los
endpoints públicos (health, catálogo, contenido, webhooks) siguen disponibles.

### 2.3 Secretos

Solo en las variables de las plataformas, nunca en Git. `NEXT_PUBLIC_*` viaja en el bundle del
navegador por diseño: no coloques secretos ahí. El Client Secret de la aplicación
Machine-to-Machine (`AUTH0_M2M_*`, ARCHITECTURE §19.2) no lo usa el frontend ni este flujo.

## 3. Orden de despliegue

1. Crear la API, la SPA y la Action en Auth0 (§1) si aún no existen.
2. Cargar las variables del backend en Render y desplegar; comprobar `/health/ready`.
3. Registrar las Callback/Logout URLs con el dominio real del frontend (§1.4).
4. Cargar las variables de build del frontend en Cloudflare Pages y publicar.
5. Verificar (§4).

## 4. Verificación

- `GET /health/live` y `GET /health/ready` responden `200` en el backend desplegado.
- En `/account`, iniciar sesión redirige a Auth0 y vuelve a `/account` con el perfil cargado.
- Decodificar el access token (p. ej. en `jwt.io`) y comprobar:
  - `aud` = identificador de la API,
  - `iss` = dominio del tenant,
  - presencia del claim `https://ecoshop.app/email`.
- Una llamada sin `Authorization` a `/api/v1/me` responde `401`.
- Iniciar y cerrar sesión desde la barra de navegación actualiza el estado sin recargar.

## 5. Problemas frecuentes

| Síntoma | Causa probable | Acción |
| --- | --- | --- |
| `/account` muestra «Cuenta no habilitada» | Faltan las variables `NEXT_PUBLIC_AUTH0_*` en el build | Definirlas en Cloudflare Pages y **volver a compilar** |
| El login entra, pero el perfil da `400` «identity does not include an email address» | Falta la Action de claims (§1.3) | Crear/adjuntar la Action al flujo Login |
| `401` con un token aparentemente válido | `AUTH0_AUDIENCE` no coincide con el identificador de Auth0 | Alinear el identificador en los tres sitios |
| El backend no arranca | `AUTH0_ISSUER_URI` incorrecto o sin conectividad al descubrimiento OIDC | Revisar la barra final y definir `AUTH0_JWK_SET_URI` |
| Error de callback tras el login | Callback URL no registrada para el dominio real | Completar §1.4 |
