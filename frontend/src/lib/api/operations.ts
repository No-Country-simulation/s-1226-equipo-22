import type { components } from "./schema";
import { createAuthedClient } from "./authed-client";
import { SessionExpiredError } from "./session";
import type { ApiResult } from "./account";

export type Certification = components["schemas"]["CertificationSummary"];
export type CertificationReview = components["schemas"]["CertificationReviewRequest"];
export type SupportRequest = components["schemas"]["SupportRequest"];
export type SupportClosure = components["schemas"]["SupportClosureRequest"];
export type Shipment = components["schemas"]["BrandFulfillment"];
export type BrandOrder = components["schemas"]["BrandOrder"];

export function createOperationsApi(getToken: () => Promise<string>) {
  const client = createAuthedClient(getToken);
  async function safe<T>(run: () => Promise<{ data?: T; error?: unknown; response: Response }>): Promise<ApiResult<T>> {
    try {
      const { data, error, response } = await run();
      if (response.ok && data !== undefined) return { ok: true, data };
      const message = (error as components["schemas"]["Error"] | undefined)?.error?.message;
      return { ok: false, status: response.status, error: message || "No se pudo completar la operación." };
    } catch (error) {
      return error instanceof SessionExpiredError
        ? { ok: false, status: 401, error: "Tu sesión expiró. Inicia sesión nuevamente." }
        : { ok: false, status: 0, error: "No se pudo conectar con el servidor." };
    }
  }
  return {
    brandOrders: () => safe(() => client.GET("/api/v1/brand/orders", { cache: "no-store" })),
    updateShipment: (id: string, status: components["schemas"]["BrandFulfillmentUpdate"]["status"], trackingCode?: string) =>
      safe(() => client.PATCH("/api/v1/brand/fulfillments/{id}", {
        params: { path: { id } }, body: { status, tracking_code: trackingCode },
      })),
    certifications: () => safe(() => client.GET("/api/v1/admin/certifications", { params: { query: { status: "PENDING_REVIEW" } }, cache: "no-store" })),
    certification: (id: string) => safe(() => client.GET("/api/v1/admin/certifications/{id}", { params: { path: { id } }, cache: "no-store" })),
    document: (id: string) => safe(() => client.GET("/api/v1/admin/certifications/{id}/document", { params: { path: { id } }, cache: "no-store" })),
    review: (id: string, body: CertificationReview) => safe(() => client.PATCH("/api/v1/admin/certifications/{id}/review", { params: { path: { id } }, body })),
    support: () => safe(() => client.GET("/api/v1/admin/support-requests", { cache: "no-store" })),
    close: (id: string, body: SupportClosure) => safe(() => client.PATCH("/api/v1/admin/support-requests/{id}", { params: { path: { id } }, body })),
  };
}
