import type { LivePrice, Product } from "./catalog";

export type BrandSortKey = "impact_asc" | "name_asc" | "price_asc" | "price_desc";

export function parseMetric(value?: string | null): number | null {
  if (typeof value !== "string" || value.trim() === "") return null;
  const parsed = Number(value);
  return Number.isFinite(parsed) && parsed >= 0 ? parsed : null;
}

export function sortBrandProducts(
  products: Product[],
  prices: Record<string, LivePrice>,
  sort: BrandSortKey,
): Product[] {
  const copy = [...products];
  copy.sort((a, b) => {
    if (sort === "name_asc") {
      return (a.name ?? "").localeCompare(b.name ?? "", "es");
    }
    if (sort === "impact_asc") {
      const fa = parseMetric(a.impact?.footprint_kg_co2e);
      const fb = parseMetric(b.impact?.footprint_kg_co2e);
      if (fa === null && fb === null) return 0;
      if (fa === null) return 1;
      if (fb === null) return -1;
      return fa - fb;
    }
    const pa = parseMetric(prices[a.skus?.[0]?.id ?? ""]?.price?.amount);
    const pb = parseMetric(prices[b.skus?.[0]?.id ?? ""]?.price?.amount);
    if (pa === null && pb === null) return 0;
    if (pa === null) return 1;
    if (pb === null) return -1;
    return sort === "price_asc" ? pa - pb : pb - pa;
  });
  return copy;
}
