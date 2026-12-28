"use client";

import { useSearchParams } from "next/navigation";
import ProductCard from "@/components/home/ProductCard";
import { EmptyState } from "@/components/feedback/EmptyState/EmptyState";
import type { HomeData } from "@/lib/home-data";
import { useHomeData } from "@/lib/use-home-data";
import { LoadingState } from "@/components/feedback/LoadingState/LoadingState";
import { ErrorState } from "@/components/feedback/ErrorState/ErrorState";
import styles from "@/components/home/Home.module.css";

export default function CatalogResults({
  data: initialData,
}: {
  data: HomeData;
}) {
  const { data, loading, error, retry } = useHomeData(initialData);
  const params = useSearchParams();
  const search = (params.get("search") ?? "").trim().toLocaleLowerCase("es");
  const category = params.get("category");
  const brand = params.get("brand");
  const products = data.products.filter(
    (product) =>
      (!category || product.category === category) &&
      (!brand || product.brand === brand) &&
      (!search ||
        `${product.name} ${product.brand}`
          .toLocaleLowerCase("es")
          .includes(search)),
  );
  if (loading) return <LoadingState />;
  if (error)
    return (
      <ErrorState message="No pudimos cargar el catálogo." onRetry={retry} />
    );
  return (
    <>
      {data.source === "demo" && (
        <p>Contenido de demostración · Precios ilustrativos en MXN</p>
      )}
      {products.length ? (
        <div className={styles.products}>
          {products.map((product) => (
            <ProductCard key={product.id} product={product} />
          ))}
        </div>
      ) : (
        <EmptyState
          title="No encontramos productos"
          message="Probá con otra búsqueda o categoría."
        />
      )}
    </>
  );
}
