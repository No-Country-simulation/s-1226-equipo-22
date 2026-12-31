import type { components } from "./schema";
import createClient from "openapi-fetch";
import type { paths } from "./schema";
import { apiUrl } from "@/config/public";
import { createAuthedClient } from "./authed-client";
import { SessionExpiredError } from "./session";

export type Address = components["schemas"]["Address"];
export type AddressCreate = components["schemas"]["AddressCreate"];
export type Quote = components["schemas"]["QuoteResponse"];
export type CheckoutRequest = components["schemas"]["CheckoutRequest"];
export type Order = components["schemas"]["CheckoutResponse"];
export type CheckoutLine = CheckoutRequest["items"][number];
export type ApiResult<T> =
  | { ok: true; data: T }
  | {
      ok: false;
      error: string;
      status: number;
      code?: string;
      details?: Record<string, unknown>[];
    };

const FALLBACK_ERROR = "No se pudo completar la operación. Inténtalo de nuevo.";
const UNAVAILABLE_ERROR =
  "No se pudo conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.";
const SESSION_ERROR =
  "Tu sesión expiró. Inicia sesión de nuevo para continuar.";

function apiError(body: unknown) {
  const error = (body as components["schemas"]["Error"] | undefined)?.error;
  return {
    message:
      typeof error?.message === "string" && error.message.trim()
        ? error.message
        : FALLBACK_ERROR,
    code: error?.code,
    details: error?.details,
  };
}

export function createCheckoutApi(getToken: () => Promise<string>) {
  const client = createAuthedClient(getToken);
  const publicClient = createClient<paths>({ baseUrl: apiUrl });
  async function safe<T>(
    run: () => Promise<ApiResult<T>>,
  ): Promise<ApiResult<T>> {
    try {
      return await run();
    } catch (error) {
      return error instanceof SessionExpiredError
        ? { ok: false, error: SESSION_ERROR, status: 401 }
        : { ok: false, error: UNAVAILABLE_ERROR, status: 0 };
    }
  }
  return {
    listAddresses: () =>
      safe(async () => {
        const { data, error, response } = await client.GET(
          "/api/v1/me/addresses",
        );
        if (response.ok && data) return { ok: true, data };
        const parsed = apiError(error);
        return {
          ok: false,
          error: parsed.message,
          status: response.status,
          code: parsed.code,
        };
      }),
    createAddress: (body: AddressCreate) =>
      safe(async () => {
        const { data, error, response } = await client.POST(
          "/api/v1/me/addresses",
          { body },
        );
        if (response.ok && data) return { ok: true, data };
        const parsed = apiError(error);
        return {
          ok: false,
          error: parsed.message,
          status: response.status,
          code: parsed.code,
        };
      }),
    quote: (lines: CheckoutLine[], shippingAddressId?: string) =>
      safe(async () => {
        const { data, error, response } = await (
          shippingAddressId ? client : publicClient
        ).POST("/api/v1/checkout/quote", {
          body: {
            country: "MX",
            lines,
            ...(shippingAddressId
              ? { shipping_address_id: shippingAddressId }
              : {}),
          },
        });
        if (response.ok && data) return { ok: true, data };
        const parsed = apiError(error);
        return {
          ok: false,
          error: parsed.message,
          status: response.status,
          code: parsed.code,
          details: parsed.details,
        };
      }),
    checkout: (body: CheckoutRequest, key: string) =>
      safe(async () => {
        const { data, error, response } = await client.POST(
          "/api/v1/checkout",
          {
            body,
            params: { header: { "Idempotency-Key": key } },
          },
        );
        if (response.ok && data) return { ok: true, data };
        const parsed = apiError(error);
        return {
          ok: false,
          error: parsed.message,
          status: response.status,
          code: parsed.code,
          details: parsed.details,
        };
      }),
    listOrders: (page = 0) =>
      safe(async () => {
        const { data, error, response } = await client.GET("/api/v1/orders", {
          params: { query: { page, size: 20 } },
        });
        if (response.ok && data) return { ok: true, data };
        const parsed = apiError(error);
        return {
          ok: false,
          error: parsed.message,
          status: response.status,
          code: parsed.code,
        };
      }),
    getOrder: (id: string) =>
      safe(async () => {
        const { data, error, response } = await client.GET(
          "/api/v1/orders/{id}",
          { params: { path: { id } } },
        );
        if (response.ok && data) return { ok: true, data };
        const parsed = apiError(error);
        return {
          ok: false,
          error: parsed.message,
          status: response.status,
          code: parsed.code,
        };
      }),
    syncOrder: (id: string) =>
      safe(async () => {
        const { data, error, response } = await client.POST(
          "/api/v1/orders/{id}/sync",
          { params: { path: { id } } },
        );
        if (response.ok && data) return { ok: true, data };
        const parsed = apiError(error);
        return {
          ok: false,
          error: parsed.message,
          status: response.status,
          code: parsed.code,
        };
      }),
  };
}

export function formatMoney(
  value: string | null | undefined,
  currency: string,
) {
  if (value == null) return "Por calcular";
  const amount = Number(value);
  return Number.isFinite(amount)
    ? `${new Intl.NumberFormat("es-MX", { style: "currency", currency }).format(amount)} ${currency}`
    : "Por calcular";
}
