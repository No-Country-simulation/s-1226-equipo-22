import createClient, { type Middleware } from "openapi-fetch";
import { apiUrl } from "@/config/public";
import type { paths } from "./schema";

/**
 * Cliente del contrato OpenAPI que añade el `Bearer` del token de Auth0 a cada
 * solicitud. `getToken` se resuelve en cada llamada para usar el token vigente
 * (renovación silenciosa incluida).
 */
export function createAuthedClient(getToken: () => Promise<string>) {
  const client = createClient<paths>({ baseUrl: apiUrl });
  const bearer: Middleware = {
    async onRequest({ request }) {
      const token = await getToken();
      request.headers.set("Authorization", `Bearer ${token}`);
      return request;
    },
  };
  client.use(bearer);
  return client;
}
