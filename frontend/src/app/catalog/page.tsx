import { Suspense } from "react";
import Link from "next/link";
import CatalogResults from "@/components/catalog/CatalogResults";
import { LoadingState } from "@/components/feedback/LoadingState/LoadingState";
import { getCatalogExport } from "@/lib/catalog-build-data";
import type { Facets } from "@/lib/catalog";

export default async function CatalogPage() {
  const catalog = await getCatalogExport();
  const products = [...(catalog.products ?? [])].sort((left, right) =>
    (left.name ?? "").localeCompare(right.name ?? "", "es"),
  );
  const initialFacets: Facets = {
    categories: catalog.categories,
    brands: catalog.brands,
    materials: [...new Set(products.flatMap((product) => product.materials?.map((material) => material.code ?? "") ?? []).filter(Boolean))],
    origins: [...new Set(products.map((product) => product.origin_country ?? "").filter(Boolean))],
    impact_levels: [...new Set(products.map((product) => product.impact?.level ?? "").filter(Boolean))],
  };
  return (
    <section className="catalog">
      <header className="catalogHeading">
        <div>
          <p className="catalogBreadcrumb"><Link href="/">Inicio</Link>　›　Catálogo</p>
          <h1>Catálogo de productos</h1>
          <p>Descubre productos sostenibles de distintas marcas y conoce su impacto ambiental.</p>
        </div>
        <aside aria-label="Compra consciente"><strong>Compra consciente</strong><span>Cada elección cuenta para un planeta más verde.</span></aside>
      </header>
      <Suspense fallback={<LoadingState />}>
        <CatalogResults initialProducts={products.slice(0, 24)} initialTotal={products.length} initialFacets={initialFacets} />
      </Suspense>
    </section>
  );
}
