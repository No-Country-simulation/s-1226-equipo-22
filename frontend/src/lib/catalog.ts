import type { components, paths } from "./api/schema";
import { apiUrl } from "@/config/public";

export type Product = components["schemas"]["Product"];
export type LivePrice = components["schemas"]["LivePrice"];
export type Facets = paths["/api/v1/catalog/filters"]["get"]["responses"][200]["content"]["application/json"];
export type ProductPage = paths["/api/v1/catalog/products"]["get"]["responses"][200]["content"]["application/json"];

export async function catalogRequest<T>(path: string, signal?: AbortSignal): Promise<T> {
  const response = await fetch(`${apiUrl}/api/v1/catalog/${path}`, { signal, cache: "no-store" });
  if (!response.ok) throw new Error(`Catalog request failed (${response.status})`);
  return response.json() as Promise<T>;
}

export async function getProducts(query: URLSearchParams, signal?: AbortSignal) {
  const params = new URLSearchParams(query);
  params.set("country", "MX");
  if (!params.has("page_size")) params.set("page_size", "24");
  return catalogRequest<ProductPage>(`products?${params}`, signal);
}

export async function getFacets(signal?: AbortSignal) {
  return catalogRequest<Facets>("filters?country=MX", signal);
}

export async function getProduct(slug: string, signal?: AbortSignal) {
  return catalogRequest<Product>(`products/${encodeURIComponent(slug)}?country=MX`, signal);
}

export async function getAlternatives(slug: string, signal?: AbortSignal) {
  return catalogRequest<Product[]>(`products/${encodeURIComponent(slug)}/alternatives?country=MX`, signal);
}

export async function livePrices(ids: string[], signal?: AbortSignal) {
  const unique = [...new Set(ids)].filter(Boolean);
  if (!unique.length) return [];
  const query = new URLSearchParams({ ids: unique.join(","), country: "MX" });
  return catalogRequest<LivePrice[]>(`prices?${query}`, signal);
}

export function money(price?: components["schemas"]["Price"] | null) {
  return price?.amount && price.currency
    ? new Intl.NumberFormat("es-MX", { style: "currency", currency: price.currency }).format(Number(price.amount)) + ` ${price.currency}`
    : "Precio no disponible";
}

export function impactLabel(level?: string) {
  return ({ LOW_IMPACT: "Menor impacto", MEDIUM_IMPACT: "Impacto medio", HIGH_IMPACT: "Impacto alto", NEUTRAL: "Compensado según certificación verificada", UNRATED: "Sin nivel de referencia" } as Record<string, string>)[level ?? ""] ?? "Sin nivel de referencia";
}

export function qualityLabel(quality?: string) {
  return ({ VERIFIED: "Verificada", DECLARED: "Declarada por la marca", ESTIMATED: "Estimada" } as Record<string, string>)[quality ?? ""] ?? "Sin información";
}

export function currentCertifications(product: Product) {
  const today = new Date().toISOString().slice(0, 10);
  return (product.certifications ?? []).filter((certification) =>
    !certification.valid_until || certification.valid_until >= today,
  );
}
