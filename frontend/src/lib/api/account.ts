import type { components } from "./schema";
import { createAuthedClient } from "./authed-client";
import { SessionExpiredError } from "./session";

export type Profile = components["schemas"]["Profile"];
export type ProfileUpdate = components["schemas"]["ProfileUpdate"];
export type Address = components["schemas"]["Address"];
export type AddressCreate = components["schemas"]["AddressCreate"];

export type ApiResult<T> =
  | { ok: true; data: T }
  | { ok: false; error: string; status: number };

const FALLBACK_ERROR = "No se pudo completar la operación. Inténtalo de nuevo.";
const SESSION_ERROR = "Tu sesión expiró. Inicia sesión de nuevo para continuar.";
const UNAVAILABLE_ERROR =
  "No se pudo conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.";
/** No hubo respuesta HTTP: el fallo es de transporte, no de sesión. */
const NO_RESPONSE = 0;

function messageFrom(body: unknown) {
  const message = (body as components["schemas"]["Error"] | undefined)?.error
    ?.message;
  return typeof message === "string" && message.trim() ? message : FALLBACK_ERROR;
}

/**
 * Operaciones de cuenta del cliente autenticado sobre `/api/v1/me`
 * (perfil y direcciones, ARCHITECTURE §3.2).
 */
export function createAccountApi(getToken: () => Promise<string>) {
  const client = createAuthedClient(getToken);

  // Solo la sesión expirada se informa como 401. Un fallo de red, un timeout o
  // un error inesperado conservan un estado distinto para que la interfaz
  // pueda avisar y permitir reintentar sin obligar a autenticarse de nuevo.
  async function safe<T>(run: () => Promise<ApiResult<T>>): Promise<ApiResult<T>> {
    try {
      return await run();
    } catch (error) {
      return error instanceof SessionExpiredError
        ? { ok: false, error: SESSION_ERROR, status: 401 }
        : { ok: false, error: UNAVAILABLE_ERROR, status: NO_RESPONSE };
    }
  }

  return {
    /** Crea o sincroniza el perfil local desde el token (idempotente). */
    upsertProfile: () =>
      safe(async () => {
        const { data, error, response } = await client.POST("/api/v1/me");
        return response.ok && data
          ? { ok: true, data }
          : { ok: false, error: messageFrom(error), status: response.status };
      }),

    updateProfile: (body: ProfileUpdate) =>
      safe(async () => {
        const { data, error, response } = await client.PATCH("/api/v1/me", {
          body,
        });
        return response.ok && data
          ? { ok: true, data }
          : { ok: false, error: messageFrom(error), status: response.status };
      }),

    listAddresses: () =>
      safe(async () => {
        const { data, error, response } =
          await client.GET("/api/v1/me/addresses");
        return response.ok && data
          ? { ok: true, data }
          : { ok: false, error: messageFrom(error), status: response.status };
      }),

    createAddress: (body: AddressCreate) =>
      safe(async () => {
        const { data, error, response } = await client.POST(
          "/api/v1/me/addresses",
          { body },
        );
        return response.ok && data
          ? { ok: true, data }
          : { ok: false, error: messageFrom(error), status: response.status };
      }),

    deleteAddress: (id: string) =>
      safe(async () => {
        const { error, response } = await client.DELETE(
          "/api/v1/me/addresses/{addressId}",
          { params: { path: { addressId: id } } },
        );
        return response.ok
          ? { ok: true, data: null }
          : { ok: false, error: messageFrom(error), status: response.status };
      }),
  };
}
