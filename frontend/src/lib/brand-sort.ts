import type { LivePrice, Product } from "./catalog";

export type BrandSortKey = "impact_asc" | "name_asc" | "price_asc" | "price_desc";

export const MAX_PRICE_BATCH_SIZE = 50;

export interface ProductPricingSummary {
  hasPriceData: boolean;
  inStock: boolean;
  price: LivePrice["price"] | null;
  numericPrice: number | null;
  hasMultiplePrices: boolean;
}

export function parseMetric(value?: string | null): number | null {
  if (typeof value !== "string" || value.trim() === "") return null;
  const parsed = Number(value);
  return Number.isFinite(parsed) && parsed >= 0 ? parsed : null;
}

export function chunkSkuIds(
  skuIds: string[],
  batchSize = MAX_PRICE_BATCH_SIZE,
): string[][] {
  const unique = [...new Set(skuIds.filter(Boolean))];
  const size = Math.max(1, Math.min(batchSize, MAX_PRICE_BATCH_SIZE));
  const chunks: string[][] = [];
  for (let index = 0; index < unique.length; index += size) {
    chunks.push(unique.slice(index, index + size));
  }
  return chunks;
}

export function resolveProductPricing(
  product: Product,
  prices: Record<string, LivePrice>,
): ProductPricingSummary {
  const entries = (product.skus ?? [])
    .map((sku) => (sku.id ? prices[sku.id] : undefined))
    .filter((entry): entry is LivePrice => Boolean(entry));

  if (!entries.length) {
    return {
      hasPriceData: false,
      inStock: false,
      price: null,
      numericPrice: null,
      hasMultiplePrices: false,
    };
  }

  const withValidPrice = entries
    .map((entry) => ({
      entry,
      numeric: parseMetric(entry.price?.amount),
    }))
    .filter(
      (item): item is { entry: LivePrice; numeric: number } =>
        item.numeric !== null && Boolean(item.entry.price?.currency),
    );

  const inStockEntries = withValidPrice.filter(
    (item) => item.entry.in_stock === true,
  );
  const candidates = inStockEntries.length ? inStockEntries : withValidPrice;
  const distinctPrices = new Set(candidates.map((item) => item.numeric));

  let best: { entry: LivePrice; numeric: number } | null = null;
  for (const item of candidates) {
    if (!best || item.numeric < best.numeric) {
      best = item;
    }
  }

  return {
    hasPriceData: true,
    inStock: entries.some((entry) => entry.in_stock === true),
    price: best?.entry.price ?? null,
    numericPrice: best?.numeric ?? null,
    hasMultiplePrices: distinctPrices.size > 1,
  };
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
    const pa = resolveProductPricing(a, prices).numericPrice;
    const pb = resolveProductPricing(b, prices).numericPrice;
    if (pa === null && pb === null) return 0;
    if (pa === null) return 1;
    if (pb === null) return -1;
    return sort === "price_asc" ? pa - pb : pb - pa;
  });
  return copy;
}
