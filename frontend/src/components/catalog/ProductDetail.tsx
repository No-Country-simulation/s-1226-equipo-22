"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { getAlternatives, getProduct, livePrices, money, impactLabel, qualityLabel, currentCertifications, type LivePrice, type Product } from "@/lib/catalog";
import { ProductImage } from "@/components/ProductImage/ProductImage";
import { useDemoCart } from "@/components/cart/DemoCart";
import type { HomeProduct } from "@/lib/home-data";
import { ErrorState } from "@/components/feedback/ErrorState/ErrorState";
import { LoadingState } from "@/components/feedback/LoadingState/LoadingState";
import styles from "./ProductDetail.module.css";

export default function ProductDetail() {
  const slug = useSearchParams().get("slug") ?? "";
  const cart = useDemoCart();
  const [product, setProduct] = useState<Product | null>(null);
  const [alternatives, setAlternatives] = useState<Product[]>([]);
  const [prices, setPrices] = useState<Record<string, LivePrice>>({});
  const [pricedSku, setPricedSku] = useState<string | null>(null);
  const [selectedSkuId, setSelectedSkuId] = useState<string | null>(null);
  const [imageIndex, setImageIndex] = useState(0);
  const [quantity, setQuantity] = useState(1);
  const [loadedSlug, setLoadedSlug] = useState<string | null>(null);
  const [errorSlug, setErrorSlug] = useState<string | null>(null);
  const [added, setAdded] = useState(false);
  const loading = Boolean(slug) && loadedSlug !== slug;
  const error = !slug || errorSlug === slug;

  useEffect(() => {
    if (!slug) return;
    const controller = new AbortController();
    Promise.all([getProduct(slug, controller.signal), getAlternatives(slug, controller.signal).catch(() => [])])
      .then(([item, options]) => {
        setProduct(item); setAlternatives(options); setImageIndex(0);
        setSelectedSkuId(item.skus?.[0]?.id ?? null);
        if (!controller.signal.aborted) setLoadedSlug(slug);
      })
      .catch(() => { if (!controller.signal.aborted) { setErrorSlug(slug); setLoadedSlug(slug); } });
    return () => controller.abort();
  }, [slug]);

  useEffect(() => {
    if (!product || product.slug !== slug || !selectedSkuId) return;
    const controller = new AbortController();
    const ids = [selectedSkuId, ...alternatives.map((entry) => entry.skus?.[0]?.id ?? "")];
    livePrices(ids, controller.signal).then((live) => {
      if (controller.signal.aborted) return;
      setPrices(Object.fromEntries(live.map((price) => [price.sku_id, price])));
      setPricedSku(selectedSkuId);
    }).catch(() => {
      if (controller.signal.aborted) return;
      setPrices({});
      setPricedSku(selectedSkuId);
    });
    return () => controller.abort();
  }, [alternatives, product, selectedSkuId, slug]);

  if (loading) return <LoadingState />;
  if (error || !product) return <ErrorState title="Producto no disponible" message="No pudimos cargar esta ficha. Puede que el producto ya no esté publicado." onRetry={() => location.reload()} />;

  const images = product.images ?? [];
  const skus = product.skus ?? [];
  const sku = skus.find((item) => item.id === selectedSkuId) ?? skus[0];
  const live = pricedSku === sku?.id ? prices[sku?.id ?? ""] : undefined;
  const certs = currentCertifications(product);
  const impact = product.impact;
  const avoided = Number(impact?.avoided_vs_baseline_kg_co2e);
  const baseline = Number(impact?.category_baseline_kg_co2e);
  const hasPositiveSavings = Boolean(
    impact?.avoided_vs_baseline_kg_co2e?.trim() &&
      impact.category_baseline_kg_co2e?.trim() &&
      Number.isFinite(avoided) && avoided > 0 &&
      Number.isFinite(baseline) && baseline > 0,
  );
  const add = () => {
    if (!sku?.id || !live?.in_stock || !live.price?.amount || !live.price.currency) return;
    const cartProduct: HomeProduct = { id: sku.id, name: product.name ?? "Producto", brand: product.brand?.name ?? "", category: product.category?.slug ?? "", image: null, filePath: images[0]?.file_path ?? null, price: Number(live.price.amount), currency: live.price.currency };
    for (let count = 0; count < quantity; count++) cart.add(cartProduct);
    setAdded(true);
  };

  return (
    <section className={styles.page}>
      <p className={styles.breadcrumb}><Link href="/">Inicio</Link>　›　<Link href="/catalog">Catálogo</Link>　›　{product.name}</p>
      <div className={styles.product}>
        <div className={styles.gallery}>
          <div className={styles.thumbnails}>{images.map((image, index) => <button key={`${image.file_path}-${index}`} type="button" aria-label={`Ver imagen ${index + 1} de ${images.length}`} aria-pressed={imageIndex === index} onClick={() => setImageIndex(index)}><ProductImage filePath={image.file_path ?? null} alt={image.alt || product.name || "Producto"} variant="thumbnail" /></button>)}</div>
          <div className={styles.mainImage}><ProductImage filePath={images[imageIndex]?.file_path ?? null} alt={images[imageIndex]?.alt || product.name || "Producto"} variant="detail" /></div>
        </div>
        <div className={styles.purchase}>
          <Link className={styles.brand} href={`/catalog?brand=${encodeURIComponent(product.brand?.slug ?? "")}`}>{product.brand?.name}</Link>
          <h1>{product.name}</h1>
          <p className={styles.price}>{money(live?.price)}</p>
          {impact?.footprint_kg_co2e ? <p className={styles.impactChip}>Huella ambiental {qualityLabel(impact.quality).toLowerCase()}: {impact.footprint_kg_co2e} kg CO₂e</p> : <p className={styles.impactChip}>Huella ambiental no disponible</p>}
          <p className={live?.in_stock ? styles.inStock : styles.outStock}>{live ? (live.in_stock ? `En stock · ${live.available_quantity ?? ""} unidades disponibles` : "Agotado") : "Precio y disponibilidad no disponibles"}</p>
          {skus.length > 1 ? <label className={styles.variant} htmlFor="product-variant">Variante<select id="product-variant" value={sku?.id ?? ""} onChange={(event) => { setSelectedSkuId(event.target.value); setQuantity(1); setAdded(false); }}><option value="" disabled>Elige una variante</option>{skus.map((option) => <option key={option.id} value={option.id}>{Object.entries(option.attributes ?? {}).map(([key, value]) => `${key}: ${String(value)}`).join(" · ") || option.sku_code || "Variante"}</option>)}</select></label> : sku?.attributes && Object.entries(sku.attributes).map(([key, value]) => <p key={key}><strong>{key}:</strong> {String(value)}</p>)}
          <div className={styles.quantity}><label htmlFor="quantity">Cantidad</label><button type="button" aria-label="Reducir cantidad" disabled={quantity <= 1} onClick={() => setQuantity((value) => Math.max(1, value - 1))}>−</button><output id="quantity">{quantity}</output><button type="button" aria-label="Aumentar cantidad" disabled={quantity >= (live?.available_quantity ?? 1)} onClick={() => setQuantity((value) => value + 1)}>+</button></div>
          <button className={styles.add} type="button" disabled={!live?.in_stock || !live.price?.amount} onClick={add}>Agregar al carrito</button>
          <p className={styles.status} role="status">{added ? "Producto agregado al carrito de demostración." : ""}</p>
          <p className={styles.description}>{product.description}</p>
        </div>
        <aside className={styles.impactPanel} aria-labelledby="impact-title">
          <h2 id="impact-title">Impacto ambiental</h2>
          <strong className={styles.footprint}>{impact?.footprint_kg_co2e ? `${impact.footprint_kg_co2e} kg CO₂e` : "Sin dato disponible"}</strong>
          <p>{impact ? `${qualityLabel(impact.quality)} · ${impactLabel(impact.level)}` : "No se publica una estimación para este producto."}</p>
          {hasPositiveSavings && <p>Ahorro estimado de {impact?.avoided_vs_baseline_kg_co2e} kg CO₂e frente a un producto de referencia de la categoría.</p>}
          <dl><dt>Materiales</dt><dd>{product.materials?.length ? product.materials.map((material) => `${material.name ?? material.code}${material.is_packaging ? " (empaque)" : ""}`).join(", ") : "Sin información disponible"}</dd><dt>Origen</dt><dd>{product.origin_country ?? "Sin información disponible"}</dd><dt>Transporte</dt><dd>{product.transport_mode ?? "Sin información disponible"}</dd></dl>
          <Link href="/information">Ver metodología, fuentes y límites ambientales →</Link>
          {certs.length > 0 && <div className={styles.certs}><h3>Certificaciones verificadas y vigentes</h3>{certs.map((cert, index) => <p key={`${cert.type}-${index}`}>{cert.type} · {cert.issuer}{cert.valid_until ? ` · Válida hasta ${cert.valid_until}` : ""}</p>)}</div>}
        </aside>
      </div>
      {alternatives.length > 0 && <section className={styles.alternatives}><div><h2>Alternativas de menor impacto</h2><p>Opciones que el Backend identificó con menor huella y disponibilidad.</p></div><div className={styles.alternativeGrid}>{alternatives.slice(0, 3).map((alternative) => { const alternativeSku = alternative.skus?.[0]; const price = prices[alternativeSku?.id ?? ""]; return <article className={styles.alternativeCard} key={alternative.id}><Link href={`/product?slug=${encodeURIComponent(alternative.slug ?? "")}`}><ProductImage filePath={alternative.images?.[0]?.file_path ?? null} alt={alternative.images?.[0]?.alt || alternative.name || "Producto alternativo"} variant="thumbnail" /><span>{alternative.brand?.name}</span><strong>{alternative.name}</strong></Link><b>{money(price?.price)}</b><p>{alternative.impact?.footprint_kg_co2e ? `${alternative.impact.footprint_kg_co2e} kg CO₂e · ${qualityLabel(alternative.impact.quality)}` : "Huella no disponible"}</p></article>; })}</div></section>}
    </section>
  );
}
