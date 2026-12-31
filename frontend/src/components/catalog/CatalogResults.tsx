"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useDemoCart } from "@/components/cart/DemoCart";
import { getProducts, livePrices, money, impactLabel, type Facets, type LivePrice, type Product } from "@/lib/catalog";
import type { HomeProduct } from "@/lib/home-data";
import { ProductImage } from "@/components/ProductImage/ProductImage";
import styles from "./Catalog.module.css";

const filters = [
  ["category", "Categoría", "categories"],
  ["material", "Material", "materials"],
  ["origin", "Origen", "origins"],
  ["brand", "Marca", "brands"],
  ["impact_level", "Impacto ambiental", "impact_levels"],
] as const;

function label(value: string) {
  const labels: Record<string, string> = { LOW_IMPACT: "Menor impacto", MEDIUM_IMPACT: "Impacto medio", HIGH_IMPACT: "Mayor impacto", UNRATED: "Sin referencia", NEUTRAL: "Compensado verificado", MX: "México", INT: "Internacional" };
  return labels[value] ?? value.replaceAll("_", " ");
}

function ProductCard({ product, price }: { product: Product; price?: LivePrice }) {
  const cart = useDemoCart();
  const [added, setAdded] = useState(false);
  const sku = product.skus?.[0];
  const current = price?.price;
  const stock = price?.in_stock === true;
  return (
    <article className={styles.card}>
      <Link className={styles.cardImage} href={`/product/${encodeURIComponent(product.slug ?? "")}`} aria-label={`Ver ${product.name ?? "producto"}`}>
        <ProductImage filePath={product.images?.[0]?.file_path ?? null} alt={product.images?.[0]?.alt || product.name || "Producto"} variant="thumbnail" />
        {product.impact?.level && <span className={styles.badge}>{impactLabel(product.impact.level)}</span>}
      </Link>
      <div className={styles.cardBody}>
        <span className={styles.brand}>{product.brand?.name}</span>
        <h2><Link href={`/product/${encodeURIComponent(product.slug ?? "")}`}>{product.name}</Link></h2>
        <strong>{money(current)}</strong>
        <span className={styles.footprint}>{product.impact?.footprint_kg_co2e ? `${product.impact.footprint_kg_co2e} kg CO₂e · ${product.impact.quality ?? "Estimación"}` : "Huella no disponible"}</span>
        <span className={stock ? styles.inStock : styles.outStock}>{price ? (stock ? `En stock · ${price.available_quantity ?? ""}` : "Agotado") : "Disponibilidad no disponible"}</span>
        <button className={styles.add} type="button" disabled={!sku?.id || !stock || !current?.amount || !current.currency} onClick={() => { const item: HomeProduct = { id: sku?.id ?? "", skuId: sku?.id, name: product.name ?? "Producto", brand: product.brand?.name ?? "", category: product.category?.slug ?? "", image: null, filePath: product.images?.[0]?.file_path ?? null, price: Number(current?.amount), currency: current?.currency ?? "MXN" }; cart.add(item); setAdded(true); }}>Agregar al carrito</button>
        <span className={styles.srOnly} role="status">{added ? "Producto agregado al carrito de demostración." : ""}</span>
        {sku?.id && !price && <span className={styles.srOnly}>Consultando precio y disponibilidad vigentes</span>}
      </div>
    </article>
  );
}

export default function CatalogResults({ initialProducts, initialTotal, initialFacets }: { initialProducts: Product[]; initialTotal: number; initialFacets: Facets }) {
  const searchParams = useSearchParams();
  const queryKey = searchParams.toString();
  const facets = initialFacets;
  const [products, setProducts] = useState<Product[]>(initialProducts);
  const [prices, setPrices] = useState<Record<string, LivePrice>>({});
  const [pricesQuery, setPricesQuery] = useState<string | null>(null);
  const [total, setTotal] = useState(initialTotal);
  const [loadedQuery, setLoadedQuery] = useState(":0");
  const [errorQuery, setErrorQuery] = useState<string | null>(null);
  const [reloadCount, setReloadCount] = useState(0);
  const requestKey = `${queryKey}:${reloadCount}`;
  const loading = loadedQuery !== requestKey;
  const error = errorQuery === requestKey;

  function update(key: string, value: string | null) {
    const params = new URLSearchParams(window.location.search);
    if (value) params.set(key, value); else params.delete(key);
    params.delete("search");
    if (key !== "page") params.set("page", "0");
    window.history.pushState(null, "", `/catalog?${params.toString()}`);
  }

  function clearFilters() { window.history.replaceState(null, "", "/catalog"); }

  useEffect(() => {
    const controller = new AbortController();
    if (!queryKey) {
      livePrices(initialProducts.map((item) => item.skus?.[0]?.id ?? ""), controller.signal).then((live) => {
        if (controller.signal.aborted) return;
        setPrices(Object.fromEntries(live.map((item) => [item.sku_id, item])));
        setPricesQuery(requestKey);
        setLoadedQuery(requestKey);
      }).catch(() => {
        if (controller.signal.aborted) return;
        setPrices({});
        setPricesQuery(requestKey);
        setLoadedQuery(requestKey);
      });
      return () => controller.abort();
    }
    const params = new URLSearchParams(queryKey);
    if (params.has("search") && !params.has("q")) params.set("q", params.get("search") ?? "");
    params.delete("search");
    getProducts(params, controller.signal).then(async (result) => {
      const items = result.items ?? [];
      setProducts(items); setTotal(result.total ?? 0);
      try {
        const live = await livePrices(items.map((item) => item.skus?.[0]?.id ?? ""), controller.signal);
        setPrices(Object.fromEntries(live.map((item) => [item.sku_id, item])));
        setPricesQuery(requestKey);
      } catch { if (!controller.signal.aborted) { setPrices({}); setPricesQuery(requestKey); } }
      if (!controller.signal.aborted) setLoadedQuery(requestKey);
    }).catch(() => { if (!controller.signal.aborted) { setErrorQuery(requestKey); setLoadedQuery(requestKey); } });
    return () => controller.abort();
  }, [initialProducts, queryKey, requestKey]);

  const page = Number(searchParams.get("page") ?? "0");
  const pageCount = Math.max(1, Math.ceil(total / 24));
  const active = filters.flatMap(([key, title]) => searchParams.get(key) ? [{ key, title, value: searchParams.get(key)! }] : []);

  return (
    <div className={styles.catalogLayout}>
      <aside className={styles.sidebar} aria-label="Filtros del catálogo">
        <div className={styles.filterHeader}><h2>Filtros</h2><button type="button" onClick={clearFilters}>Limpiar filtros</button></div>
        {filters.map(([key, title, facetKey]) => {
          const values = (facets?.[facetKey] ?? []) as (string | { slug?: string; name?: string })[];
          return <details key={key} open><summary>{title}</summary><div className={styles.options}>{values.map((item) => {
            const value = typeof item === "string" ? item : (key === "category" || key === "brand" ? item.slug : item.name) ?? "";
            const text = typeof item === "string" ? label(item) : item.name ?? item.slug ?? "";
            return <label key={value}><input type="checkbox" checked={searchParams.get(key) === value} onChange={(event) => update(key, event.target.checked ? value : null)} />{text}</label>;
          })}</div></details>;
        })}
      </aside>
      <section className={styles.results} aria-label="Productos">
        <form className={styles.toolbar} role="search" onSubmit={(event) => { event.preventDefault(); update("q", String(new FormData(event.currentTarget).get("q") ?? "").trim() || null); }}>
          <label className={styles.srOnly} htmlFor="catalog-search">Buscar en el catálogo</label>
          <input key={queryKey} id="catalog-search" name="q" defaultValue={searchParams.get("q") ?? searchParams.get("search") ?? ""} maxLength={100} placeholder="Buscar en el catálogo..." />
          <button type="submit">Buscar</button>
          <label className={styles.sort}>Ordenar por <select value={searchParams.get("sort") ?? "name_asc"} onChange={(event) => update("sort", event.target.value)}><option value="name_asc">Nombre</option><option value="price_asc">Precio menor</option><option value="price_desc">Precio mayor</option><option value="impact_asc">Menor impacto</option></select></label>
        </form>
        {active.length > 0 && <div className={styles.activeFilters}><span>Filtros activos:</span>{active.map(({ key, title, value }) => <button key={key} type="button" onClick={() => update(key, null)}>{title}: {label(value)} <span aria-hidden="true">×</span></button>)}<button className={styles.clear} type="button" onClick={clearFilters}>Limpiar filtros</button></div>}
        <p className={styles.count} aria-live="polite">{loading ? "Cargando productos…" : `${total} ${total === 1 ? "producto" : "productos"}`}</p>
        {error ? <div className={styles.feedback} role="alert"><h2>No se pudo cargar el catálogo</h2><p>Revisa tu conexión e inténtalo de nuevo.</p><button type="button" onClick={() => setReloadCount((count) => count + 1)}>Reintentar</button></div> : loading ? <div className={styles.loading} role="status">Cargando productos…</div> : products.length ? <div className={styles.grid}>{products.map((product) => <ProductCard key={product.id} product={product} price={pricesQuery === requestKey ? prices[product.skus?.[0]?.id ?? ""] : undefined} />)}</div> : <div className={styles.feedback} role="status"><h2>No encontramos productos</h2><p>Prueba con otra búsqueda o quita alguno de los filtros.</p><button type="button" onClick={clearFilters}>Limpiar filtros</button></div>}
        {!loading && !error && pageCount > 1 && <nav className={styles.pagination} aria-label="Paginación del catálogo"><button type="button" disabled={page <= 0} onClick={() => update("page", String(page - 1))}>Anterior</button><span>Página {page + 1} de {pageCount}</span><button type="button" disabled={page + 1 >= pageCount} onClick={() => update("page", String(page + 1))}>Siguiente</button></nav>}
      </section>
    </div>
  );
}
