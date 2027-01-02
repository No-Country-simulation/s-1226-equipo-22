import type { components } from "./schema";
import { createAuthedClient } from "./authed-client";
import type { ApiResult } from "./account";
import { SessionExpiredError } from "./session";

type Schemas = components["schemas"];
export type BrandView = Schemas["BrandView"];
export type ProductView = Schemas["ProductView"];
export type Category = Schemas["Category"];
export type MaterialInput = Schemas["MaterialInput"];
export type ImageInput = Schemas["ImageInput"];
export type SkuView = Schemas["SkuView"];
export type ImpactResult = Schemas["ImpactResult"];
export type ImageKitUploadAuth = Schemas["ImageKitUploadAuth"];

export function createCatalogAdminApi(getToken: () => Promise<string>) {
  const client = createAuthedClient(getToken);

  async function safe<T>(
    run: () => Promise<{ data?: T; error?: unknown; response: Response }>,
  ): Promise<ApiResult<T>> {
    try {
      const { data, error, response } = await run();
      if (response.ok) return { ok: true, data: data as T };
      const message = (error as Schemas["Error"] | undefined)?.error?.message;
      return {
        ok: false,
        status: response.status,
        error: message || "No se pudo completar la operación.",
      };
    } catch (error) {
      return error instanceof SessionExpiredError
        ? { ok: false, status: 401, error: "Tu sesión expiró. Inicia sesión nuevamente." }
        : { ok: false, status: 0, error: "No se pudo conectar con el servidor." };
    }
  }

  return {
    listPlatformBrands: (status?: Schemas["BrandView"]["status"]) => safe(() =>
      client.GET("/api/v1/admin/brands", {
        params: status ? { query: { status } } : undefined,
        cache: "no-store",
      })),
    createPlatformBrand: (body: Schemas["BrandCreate"]) => safe(() =>
      client.POST("/api/v1/admin/brands", { body })),
    updatePlatformBrand: (id: string, body: Schemas["BrandUpdate"]) => safe(() =>
      client.PATCH("/api/v1/admin/brands/{id}", { params: { path: { id } }, body })),
    listPlatformProducts: (brandId: string) => safe(() =>
      client.GET("/api/v1/admin/brands/{id}/products", {
        params: { path: { id: brandId } }, cache: "no-store",
      })),
    createPlatformProduct: (brandId: string, body: Schemas["ProductCreate"]) => safe(() =>
      client.POST("/api/v1/admin/brands/{id}/products", {
        params: { path: { id: brandId } }, body,
      })),
    registerBrand: (body: Schemas["BrandRegistration"]) => safe(() =>
      client.POST("/api/v1/brand/registrations", { body })),
    getBrandProfile: () => safe(() => client.GET("/api/v1/brand", { cache: "no-store" })),
    updateBrandProfile: (body: Schemas["BrandUpdate"]) => safe(() =>
      client.PUT("/api/v1/brand", { body })),
    getShippingRates: () => safe(() => client.GET("/api/v1/brand/shipping-rates", { cache: "no-store" })),
    replaceShippingRates: (body: Schemas["RatesRequest"]) => safe(() =>
      client.PUT("/api/v1/brand/shipping-rates", { body })),
    listBrandProducts: () => safe(() => client.GET("/api/v1/brand/products", { cache: "no-store" })),
    createBrandProduct: (body: Schemas["ProductCreate"]) => safe(() =>
      client.POST("/api/v1/brand/products", { body })),
    getProduct: (id: string) => safe(() =>
      client.GET("/api/v1/brand/products/{id}", { params: { path: { id } }, cache: "no-store" })),
    updateProduct: (id: string, body: Schemas["ProductUpdate"]) => safe(() =>
      client.PATCH("/api/v1/brand/products/{id}", { params: { path: { id } }, body })),
    deleteProduct: (id: string) => safe(() =>
      client.DELETE("/api/v1/brand/products/{id}", { params: { path: { id } } })),
    setImpactInputs: (id: string, body: Schemas["ImpactInputs"]) => safe(() =>
      client.PUT("/api/v1/brand/products/{id}/impact-inputs", { params: { path: { id } }, body })),
    replaceImages: (id: string, images: ImageInput[]) => safe(() =>
      client.PUT("/api/v1/brand/products/{id}/images", {
        params: { path: { id } }, body: { images },
      })),
    previewImpact: (id: string, country: string) => safe(() =>
      client.GET("/api/v1/brand/products/{id}/impact-preview", {
        params: { path: { id }, query: { country } }, cache: "no-store",
      })),
    publishProduct: (id: string) => safe(() =>
      client.POST("/api/v1/brand/products/{id}/publish", { params: { path: { id } } })),
    archiveProduct: (id: string) => safe(() =>
      client.POST("/api/v1/brand/products/{id}/archive", { params: { path: { id } } })),
    reopenProduct: (id: string) => safe(() =>
      client.POST("/api/v1/brand/products/{id}/reopen", { params: { path: { id } } })),
    createSku: (productId: string, body: Schemas["SkuCreate"]) => safe(() =>
      client.POST("/api/v1/brand/products/{id}/skus", {
        params: { path: { id: productId } }, body,
      })),
    updateSku: (id: string, body: Schemas["SkuUpdate"]) => safe(() =>
      client.PATCH("/api/v1/brand/skus/{id}", { params: { path: { id } }, body })),
    deleteSku: (id: string) => safe(() =>
      client.DELETE("/api/v1/brand/skus/{id}", { params: { path: { id } } })),
    replaceSkuPrices: (id: string, prices: Schemas["PriceInput"][]) => safe(() =>
      client.PUT("/api/v1/brand/skus/{id}/prices", {
        params: { path: { id } }, body: { prices },
      })),
    updateSkuStock: (id: string, stockOnHand: number) => safe(() =>
      client.PATCH("/api/v1/brand/skus/{id}/stock", {
        params: { path: { id } }, body: { stock_on_hand: stockOnHand },
      })),
    categories: () => safe(() => client.GET("/api/v1/catalog/filters", { cache: "no-store" })),
    imageUploadAuth: (productId?: string) => safe(() => client.POST("/api/v1/uploads/auth", {
      body: { purpose: "PRODUCT_IMAGE", product_id: productId ?? null },
    })),
  };
}
