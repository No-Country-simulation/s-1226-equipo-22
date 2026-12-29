/**
 * Configuración pública del cliente SPA de Auth0 (ARCHITECTURE §13.1).
 *
 * Solo se leen variables `NEXT_PUBLIC_*`: son identificadores públicos del
 * cliente (dominio, client_id y audience) que viajan en el bundle por diseño.
 * Ningún secreto (client secret, tokens) debe colocarse aquí ni en variables
 * `NEXT_PUBLIC_*`.
 */
function authDomain(value: string) {
  const host = value.trim().toLowerCase();
  if (!/^[a-z0-9-]+(\.[a-z0-9-]+)*\.auth0\.com$/.test(host)) {
    throw new Error(
      "NEXT_PUBLIC_AUTH0_DOMAIN debe ser el dominio del tenant (p. ej. tenant.us.auth0.com).",
    );
  }
  return host;
}

function authClientId(value: string) {
  const clientId = value.trim();
  if (!clientId || /\s/.test(clientId)) {
    throw new Error("NEXT_PUBLIC_AUTH0_CLIENT_ID es inválido.");
  }
  return clientId;
}

function authAudience(value: string) {
  const url = new URL(value.trim());
  if (
    url.protocol !== "https:" ||
    url.username ||
    url.password ||
    url.search ||
    url.hash
  ) {
    throw new Error(
      "NEXT_PUBLIC_AUTH0_AUDIENCE debe ser una URL HTTPS sin credenciales, parámetros ni fragmentos.",
    );
  }
  return url.href.replace(/\/+$/, "");
}

const domain = process.env.NEXT_PUBLIC_AUTH0_DOMAIN;
const clientId = process.env.NEXT_PUBLIC_AUTH0_CLIENT_ID;
const audience = process.env.NEXT_PUBLIC_AUTH0_AUDIENCE;

/**
 * Configuración lista para `Auth0Client`, o `undefined` cuando la identidad aún
 * no está configurada (permite compilar y desplegar sin Auth0).
 */
export const authConfig =
  domain && clientId && audience
    ? {
        domain: authDomain(domain),
        clientId: authClientId(clientId),
        audience: authAudience(audience),
      }
    : undefined;

export const isAuthConfigured = Boolean(authConfig);
