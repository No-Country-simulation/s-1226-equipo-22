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

export const emptyHomeData: HomeData = { source: "api", categories: [], products: [], brands: [] };

export function formatPrice(price: number, currency: string) {
  return (
    new Intl.NumberFormat("es-MX", { style: "currency", currency }).format(
      price,
    ) +
    " " +
    currency
  );
}
