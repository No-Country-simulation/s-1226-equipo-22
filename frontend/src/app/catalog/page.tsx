import { EmptyState } from "@/components/feedback/EmptyState/EmptyState";

export default function CatalogPage() {
  return (
    <section className="catalog">
      <h1>Catálogo de productos</h1>
      <EmptyState
        title="Estamos preparando el catálogo"
        message="Pronto vas a poder explorar los productos y consultar su impacto ambiental."
      />
    </section>
  );
}
