import { getFacets, getProducts, livePrices } from "./catalog";
import { categoryImage, type HomeDataProvider } from "./home-data";

export const homeDataProvider: HomeDataProvider = {
  source: "api",
  async load(signal) {
    const query = new URLSearchParams({ sort: "name_asc", page_size: "4" });
    const [page, facets] = await Promise.all([getProducts(query, signal), getFacets(signal)]);
    const products = page.items ?? [];
    let prices: Awaited<ReturnType<typeof livePrices>> = [];
    try {
      prices = await livePrices(products.map((item) => item.skus?.[0]?.id ?? ""), signal);
    } catch (error) {
      if (signal?.aborted) throw error;
    }
    const current = new Map(prices.map((price) => [price.sku_id, price]));
    return {
      source: "api",
      categories: (facets.categories ?? []).map((category) => ({ id: category.slug ?? "", name: category.name ?? "", image: categoryImage(category.name ?? ""), filePath: null })),
      products: products.map((product) => {
        const sku = product.skus?.[0];
        const price = current.get(sku?.id ?? "");
        return { id: product.id ?? sku?.id ?? "", name: product.name ?? "", brand: product.brand?.name ?? "", price: Number(price?.price?.amount ?? 0), currency: price?.price?.currency ?? "MXN", image: null, filePath: product.images?.[0]?.file_path ?? null, category: product.category?.slug ?? "", skuId: sku?.id, livePrice: price?.price?.amount ?? null, inStock: price?.in_stock ?? null, footprint: product.impact?.footprint_kg_co2e ?? null, impactQuality: product.impact?.quality ?? null };
      }),
      brands: (facets.brands ?? []).flatMap((brand) => brand.slug && brand.name ? [{ slug: brand.slug, name: brand.name }] : []),
    };
  },
};
