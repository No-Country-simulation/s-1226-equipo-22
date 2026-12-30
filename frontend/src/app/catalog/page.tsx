import { Suspense } from "react";
import Link from "next/link";
import CatalogResults from "@/components/catalog/CatalogResults";
import { LoadingState } from "@/components/feedback/LoadingState/LoadingState";

export default function CatalogPage() {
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
        <CatalogResults />
      </Suspense>
    </section>
  );
}
