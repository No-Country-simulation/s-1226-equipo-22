import type { Metadata } from "next";
import { notFound } from "next/navigation";
import ProductDetail from "@/components/catalog/ProductDetail";
import { getCatalogExport } from "@/lib/catalog-build-data";

type PageProps = { params: Promise<{ slug: string }> };

export async function generateStaticParams() {
  const catalog = await getCatalogExport();
  return (catalog.products ?? []).flatMap((product) =>
    product.slug ? [{ slug: product.slug }] : [],
  );
}

export async function generateMetadata({ params }: PageProps): Promise<Metadata> {
  const { slug } = await params;
  const catalog = await getCatalogExport();
  const product = catalog.products?.find((item) => item.slug === slug);
  return {
    title: product?.name ? `${product.name} | EcoShop` : "Producto | EcoShop",
    description: product?.description ?? "Ficha de producto y su información ambiental en EcoShop.",
  };
}

export default async function ProductPage({ params }: PageProps) {
  const { slug } = await params;
  const catalog = await getCatalogExport();
  const product = catalog.products?.find((item) => item.slug === slug);
  if (!product) notFound();
  return <ProductDetail initialProduct={product} />;
}
