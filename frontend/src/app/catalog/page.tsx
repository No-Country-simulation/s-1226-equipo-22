import { Suspense } from "react";
import CatalogResults from "@/components/catalog/CatalogResults";
import { LoadingState } from "@/components/feedback/LoadingState/LoadingState";
import { demoHomeProvider } from "@/lib/home-data";

export default async function CatalogPage() {
  const data = await demoHomeProvider.load();
  return (
    <section className="catalog">
      <h1>Catálogo de productos</h1>
      <Suspense fallback={<LoadingState />}>
        <CatalogResults data={data} />
      </Suspense>
    </section>
  );
}
