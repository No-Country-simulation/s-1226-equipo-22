import type { paths } from "./api/schema";

type CatalogExport = paths["/api/v1/catalog/export"]["get"]["responses"][200]["content"]["application/json"];

export type HomeCategory = {
  id: string;
  name: string;
  image: string | null;
  filePath?: string | null;
};
export type HomeProduct = {
  id: string;
  name: string;
  brand: string;
  price: number;
  currency: string;
  image: string | null;
  filePath?: string | null;
  category: string;
  skuId?: string;
  livePrice?: string | null;
  inStock?: boolean | null;
  footprint?: string | null;
  impactQuality?: string | null;
};
export type HomeBrand = { slug: string; name: string };
export type HomeData = {
  source: "demo" | "api";
  categories: HomeCategory[];
  products: HomeProduct[];
  brands: HomeBrand[];
};

export interface HomeDataProvider {
  source: HomeData["source"];
  load(signal?: AbortSignal): Promise<HomeData>;
}

export const demoHomeProvider: HomeDataProvider = {
  source: "demo",
  async load() {
    return {
      source: "demo",
      categories: [
        { id: "fashion", name: "Moda sostenible", image: "category-fashion" },
        { id: "shoes", name: "Calzado ecológico", image: "category-shoes" },
        { id: "home", name: "Hogar sostenible", image: "category-home" },
        { id: "care", name: "Cuidado personal", image: "category-care" },
        { id: "kitchen", name: "Cocina sostenible", image: "category-kitchen" },
      ],
      products: [
        {
          id: "bottle",
          name: "Botella reutilizable",
          brand: "EcoMarca",
          price: 299,
          currency: "MXN",
          image: "product-bottle",
          category: "home",
        },
        {
          id: "shirt",
          name: "Camiseta de algodón",
          brand: "EcoModa",
          price: 399,
          currency: "MXN",
          image: "product-shirt",
          category: "fashion",
        },
        {
          id: "bag",
          name: "Bolsa reutilizable",
          brand: "EcoMarca",
          price: 249,
          currency: "MXN",
          image: "product-bag",
          category: "fashion",
        },
        {
          id: "shoes",
          name: "Tenis sostenibles",
          brand: "EcoStep",
          price: 1249,
          currency: "MXN",
          image: "product-shoes",
          category: "shoes",
        },
      ],
      brands: ["EcoMarca", "GreenLife", "NaturePlus", "Sustenta", "VidaVerde"].map((name) => ({ slug: name.toLocaleLowerCase("es").replaceAll(" ", "-"), name })),
    };
  },
};

export function categoryImage(name: string) {
  const value = name.toLocaleLowerCase("es");
  if (value.includes("moda") || value.includes("textil")) return "category-fashion";
  if (value.includes("calzado") || value.includes("zapato")) return "category-shoes";
  if (value.includes("cuidado") || value.includes("personal")) return "category-care";
  if (value.includes("cocina")) return "category-kitchen";
  if (value.includes("hogar") || value.includes("casa")) return "category-home";
  return null;
}

export function toHomeData(catalog: CatalogExport): HomeData {
  const products = [...(catalog.products ?? [])]
    .sort((left, right) => (left.name ?? "").localeCompare(right.name ?? "", "es"))
    .slice(0, 4);
  return {
    source: "api",
    categories: (catalog.categories ?? []).map((category) => ({
      id: category.slug ?? "",
      name: category.name ?? "",
      image: categoryImage(category.name ?? ""),
      filePath: null,
    })),
    products: products.map((product) => {
      const sku = product.skus?.[0];
      return {
        id: product.id ?? sku?.id ?? "",
        name: product.name ?? "",
        brand: product.brand?.name ?? "",
        price: 0,
        currency: "MXN",
        image: null,
        filePath: product.images?.[0]?.file_path ?? null,
        category: product.category?.slug ?? "",
        skuId: sku?.id,
        livePrice: null,
        inStock: null,
        footprint: product.impact?.footprint_kg_co2e ?? null,
        impactQuality: product.impact?.quality ?? null,
      };
    }),
    brands: (catalog.brands ?? []).flatMap((brand) =>
      brand.slug && brand.name ? [{ slug: brand.slug, name: brand.name }] : [],
    ),
  };
}

export function formatPrice(price: number, currency: string) {
  return (
    new Intl.NumberFormat("es-MX", { style: "currency", currency }).format(
      price,
    ) +
    " " +
    currency
  );
}
