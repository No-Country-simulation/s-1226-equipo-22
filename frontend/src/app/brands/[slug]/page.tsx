import { notFound } from "next/navigation";
import BrandProfile from "@/components/brand/BrandProfile";
import { getCatalogExport } from "@/lib/catalog-build-data";

export async function generateStaticParams() {
  const catalog = await getCatalogExport();
  return catalog.brands
    .map((brand) => brand.slug)
    .filter((slug): slug is string => Boolean(slug))
    .map((slug) => ({ slug }));
}

export default async function BrandPage({
  params,
}: {
  params: Promise<{ slug: string }>;
}) {
  const { slug } = await params;
  const catalog = await getCatalogExport();
  const brand = catalog.brands.find((entry) => entry.slug === slug);
  if (!brand) notFound();
  const products = catalog.products.filter(
    (product) => product.brand?.slug === slug,
  );
  return <BrandProfile brand={brand} products={products} />;
}
