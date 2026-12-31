"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import {
  currentCertifications,
  impactLabel,
  livePrices,
  money,
  qualityLabel,
  type LivePrice,
  type Product,
} from "@/lib/catalog";
import {
  chunkSkuIds,
  parseMetric,
  resolveProductPricing,
  sortBrandProducts,
  type BrandSortKey,
} from "@/lib/brand-sort";
import { ProductImage } from "@/components/ProductImage/ProductImage";
import SiteIcon from "@/components/layout/SiteIcon";
import styles from "./BrandProfile.module.css";

export interface PublicBrand {
  id?: string;
  slug?: string;
  name?: string;
  logo_path?: string | null;
  description?: string | null;
}

type TabKey = "catalog" | "certifications" | "methodology";

const tabOrder: TabKey[] = ["catalog", "certifications", "methodology"];

export default function BrandProfile({
  brand,
  products,
}: {
  brand: PublicBrand;
  products: Product[];
}) {
  const [activeTab, setActiveTab] = useState<TabKey>("catalog");
  const [sort, setSort] = useState<BrandSortKey>("impact_asc");
  const [prices, setPrices] = useState<Record<string, LivePrice>>({});
  const tabRefs = useRef<Partial<Record<TabKey, HTMLButtonElement | null>>>({});

  useEffect(() => {
    const allSkuIds = products.flatMap((product) =>
      (product.skus ?? []).map((sku) => sku.id ?? ""),
    );
    const batches = chunkSkuIds(allSkuIds);
    if (!batches.length) return;
    const controller = new AbortController();
    Promise.allSettled(
      batches.map((batch) => livePrices(batch, controller.signal)),
    ).then((results) => {
      if (controller.signal.aborted) return;
      const merged: Record<string, LivePrice> = {};
      for (const result of results) {
        if (result.status !== "fulfilled") continue;
        for (const entry of result.value) {
          if (entry.sku_id) merged[entry.sku_id] = entry;
        }
      }
      setPrices(merged);
    });
    return () => controller.abort();
  }, [products]);

  const certifications = useMemo(() => {
    const seen = new Set<string>();
    const list: Array<{ type: string; issuer: string; validUntil: string | null }> = [];
    for (const product of products) {
      for (const cert of currentCertifications(product)) {
        const type = cert.type ?? "";
        const issuer = cert.issuer ?? "";
        const validUntil = cert.valid_until ?? null;
        const key = `${type}|${issuer}|${validUntil ?? ""}`;
        if (!type || seen.has(key)) continue;
        seen.add(key);
        list.push({ type, issuer, validUntil });
      }
    }
    return list;
  }, [products]);

  const averageFootprint = useMemo(() => {
    const values = products
      .map((product) => parseMetric(product.impact?.footprint_kg_co2e))
      .filter((value): value is number => value !== null);
    if (!values.length) return null;
    return (values.reduce((sum, value) => sum + value, 0) / values.length).toFixed(2);
  }, [products]);

  const origins = useMemo(
    () =>
      [...new Set(products.map((product) => product.origin_country).filter(Boolean))] as string[],
    [products],
  );

  const materials = useMemo(() => {
    const names = new Set<string>();
    for (const product of products) {
      for (const material of product.materials ?? []) {
        const name = material.name ?? material.code;
        if (name) names.add(name);
      }
    }
    return [...names];
  }, [products]);

  const transportModes = useMemo(
    () =>
      [...new Set(products.map((product) => product.transport_mode).filter(Boolean))] as string[],
    [products],
  );

  const factorVersions = useMemo(
    () =>
      [
        ...new Set(
          products.map((product) => product.impact?.factor_set_version).filter(Boolean),
        ),
      ] as string[],
    [products],
  );

  const sortedProducts = useMemo(
    () => sortBrandProducts(products, prices, sort),
    [products, prices, sort],
  );

  const handleTabKeyDown = (event: React.KeyboardEvent, current: TabKey) => {
    if (event.key !== "ArrowRight" && event.key !== "ArrowLeft") return;
    event.preventDefault();
    const index = tabOrder.indexOf(current);
    const next =
      event.key === "ArrowRight"
        ? tabOrder[(index + 1) % tabOrder.length]
        : tabOrder[(index - 1 + tabOrder.length) % tabOrder.length];
    setActiveTab(next);
    tabRefs.current[next]?.focus();
  };

  return (
    <section className={styles.page}>
      <div className={styles.topRow}>
        <nav className={styles.breadcrumb} aria-label="Ruta de navegación">
          <Link href="/">Inicio</Link>
          <span aria-hidden="true"> › </span>
          <Link href="/#marcas">Marcas</Link>
          <span aria-hidden="true"> › </span>
          <span>{brand.name ?? brand.slug}</span>
        </nav>
        <span className={styles.demoTag}>Datos de demostración</span>
      </div>

      <header className={styles.heroCard}>
        <div className={styles.heroStrip} aria-hidden="true" />
        <div className={styles.heroBody}>
          <div className={styles.brandIdentity}>
            <div className={styles.brandHeader}>
              <div className={styles.logoBox}>
                {brand.logo_path ? (
                  <ProductImage
                    filePath={brand.logo_path}
                    alt={`Logo de ${brand.name ?? brand.slug}`}
                    variant="thumbnail"
                  />
                ) : (
                  <SiteIcon name="leaf" />
                )}
              </div>
              <h1>{brand.name ?? brand.slug}</h1>
            </div>
            <p className={styles.brandDescription}>
              {brand.description?.trim()
                ? brand.description
                : "Sin descripción pública disponible para esta marca."}
            </p>
            {certifications.length > 0 && (
              <div className={styles.certBadges}>
                {certifications.map((cert) => (
                  <p
                    key={`${cert.type}-${cert.issuer}-${cert.validUntil ?? ""}`}
                    className={styles.certBadge}
                  >
                    ✓ {cert.type} · Verificado{" "}
                    <span>
                      {cert.issuer ? `| ${cert.issuer}` : ""}
                      {cert.validUntil ? ` · válido hasta ${cert.validUntil}` : ""}
                    </span>
                  </p>
                ))}
              </div>
            )}
          </div>

          <div className={styles.statsGrid} aria-label="Resumen de la marca">
            <div className={styles.statCard}>
              <span>Productos activos</span>
              <strong>
                {products.length} {products.length === 1 ? "producto" : "productos"}
              </strong>
            </div>
            <div className={styles.statCard}>
              <span>Huella promedio</span>
              <strong>
                {averageFootprint ? `${averageFootprint} kg CO₂e` : "Sin dato"}
              </strong>
            </div>
            <div className={styles.statCard}>
              <span>Origen declarado</span>
              <strong>
                {origins.length ? origins.join(", ") : "Sin información"}
              </strong>
            </div>
            <div className={styles.statCard}>
              <span>Set de factores</span>
              <strong>
                {factorVersions.length ? factorVersions.join(", ") : "Sin dato"}
              </strong>
            </div>
          </div>
        </div>
      </header>

      <div className={styles.tabs} role="tablist" aria-label="Secciones de la marca">
        <button
          id="tab-catalog"
          ref={(node) => {
            tabRefs.current.catalog = node;
          }}
          type="button"
          role="tab"
          aria-selected={activeTab === "catalog"}
          aria-controls="panel-catalog"
          tabIndex={activeTab === "catalog" ? 0 : -1}
          className={styles.tab}
          onClick={() => setActiveTab("catalog")}
          onKeyDown={(event) => handleTabKeyDown(event, "catalog")}
        >
          Catálogo de productos ({products.length})
        </button>
        <button
          id="tab-certifications"
          ref={(node) => {
            tabRefs.current.certifications = node;
          }}
          type="button"
          role="tab"
          aria-selected={activeTab === "certifications"}
          aria-controls="panel-certifications"
          tabIndex={activeTab === "certifications" ? 0 : -1}
          className={styles.tab}
          onClick={() => setActiveTab("certifications")}
          onKeyDown={(event) => handleTabKeyDown(event, "certifications")}
        >
          Certificaciones verificadas ({certifications.length})
        </button>
        <button
          id="tab-methodology"
          ref={(node) => {
            tabRefs.current.methodology = node;
          }}
          type="button"
          role="tab"
          aria-selected={activeTab === "methodology"}
          aria-controls="panel-methodology"
          tabIndex={activeTab === "methodology" ? 0 : -1}
          className={styles.tab}
          onClick={() => setActiveTab("methodology")}
          onKeyDown={(event) => handleTabKeyDown(event, "methodology")}
        >
          Metodología de cálculo
        </button>
      </div>

      <div className={styles.contentGrid}>
        <div>
          {activeTab === "catalog" && (
            <div id="panel-catalog" role="tabpanel" aria-labelledby="tab-catalog">
              <div className={styles.toolbar}>
                <p>
                  Mostrando {sortedProducts.length}{" "}
                  {sortedProducts.length === 1 ? "producto" : "productos"} de{" "}
                  {brand.name ?? brand.slug}
                </p>
                <label className={styles.sortLabel} htmlFor="brand-sort">
                  Ordenar por:
                  <select
                    id="brand-sort"
                    value={sort}
                    onChange={(event) => setSort(event.target.value as BrandSortKey)}
                  >
                    <option value="impact_asc">Menor huella de carbono</option>
                    <option value="name_asc">Nombre</option>
                    <option value="price_asc">Precio menor</option>
                    <option value="price_desc">Precio mayor</option>
                  </select>
                </label>
              </div>
              {sortedProducts.length > 0 ? (
                <div className={styles.productGrid}>
                  {sortedProducts.map((product) => {
                    const pricing = resolveProductPricing(product, prices);
                    const impact = product.impact;
                    const priceLabel = pricing.price
                      ? pricing.hasMultiplePrices
                        ? `Desde ${money(pricing.price)}`
                        : money(pricing.price)
                      : "Precio no disponible";
                    return (
                      <article key={product.id ?? product.slug} className={styles.productCard}>
                        <Link href={`/product/${encodeURIComponent(product.slug ?? "")}`}>
                          <div className={styles.imageWrap}>
                            <ProductImage
                              filePath={product.images?.[0]?.file_path ?? null}
                              alt={product.images?.[0]?.alt || product.name || "Producto"}
                              variant="thumbnail"
                            />
                          </div>
                        </Link>
                        <div className={styles.cardBody}>
                          <Link
                            className={styles.cardTitle}
                            href={`/product/${encodeURIComponent(product.slug ?? "")}`}
                          >
                            {product.name}
                          </Link>
                          <span className={styles.cardBrand}>
                            {brand.name ?? brand.slug}
                          </span>
                          <span className={styles.cardPrice}>{priceLabel}</span>
                          <span
                            className={
                              pricing.hasPriceData
                                ? pricing.inStock
                                  ? styles.inStock
                                  : styles.outStock
                                : styles.cardMeta
                            }
                          >
                            {pricing.hasPriceData
                              ? pricing.inStock
                                ? "Disponible"
                                : "Agotado"
                              : "Disponibilidad no disponible"}
                          </span>
                          <span className={styles.impactChip}>
                            {impact?.footprint_kg_co2e
                              ? `${impact.footprint_kg_co2e} kg CO₂e · ${impactLabel(impact.level)}`
                              : "Huella no disponible"}
                          </span>
                          <span className={styles.cardMeta}>
                            {impact
                              ? `Calidad: ${qualityLabel(impact.quality)}`
                              : "Sin información de calidad"}
                          </span>
                          <Link
                            className={styles.viewLink}
                            href={`/product/${encodeURIComponent(product.slug ?? "")}`}
                          >
                            Ver producto
                          </Link>
                        </div>
                      </article>
                    );
                  })}
                </div>
              ) : (
                <div className={styles.emptyState} role="status">
                  <h3>No hay productos publicados</h3>
                  <p>
                    Esta marca aún no tiene productos activos visibles en
                    México.
                  </p>
                </div>
              )}
            </div>
          )}

          {activeTab === "certifications" && (
            <div
              id="panel-certifications"
              role="tabpanel"
              aria-labelledby="tab-certifications"
              className={styles.panelCard}
            >
              <h2>Certificaciones verificadas y vigentes</h2>
              <p>
                EcoShop únicamente muestra sellos cuando el Backend los entrega
                como verificados y dentro de su periodo de vigencia.
              </p>
              {certifications.length > 0 ? (
                <div className={styles.certList}>
                  {certifications.map((cert) => (
                    <div
                      key={`${cert.type}-${cert.issuer}-${cert.validUntil ?? ""}`}
                      className={styles.certRow}
                    >
                      <strong>{cert.type}</strong>
                      <span>
                        Emisor: {cert.issuer || "No especificado"}
                        {cert.validUntil
                          ? ` · Vigente hasta ${cert.validUntil}`
                          : " · Vigencia sin fecha límite"}
                      </span>
                    </div>
                  ))}
                </div>
              ) : (
                <div className={styles.emptyState} role="status">
                  <h3>Sin certificaciones verificadas</h3>
                  <p>
                    No hay sellos verificados y vigentes publicados para los
                    productos de esta marca.
                  </p>
                </div>
              )}
            </div>
          )}

          {activeTab === "methodology" && (
            <div
              id="panel-methodology"
              role="tabpanel"
              aria-labelledby="tab-methodology"
              className={styles.panelCard}
            >
              <h2>Cómo se calcula el impacto de esta marca</h2>
              <p>
                La huella ambiental estimada (kg CO₂e por unidad) se calcula
                exclusivamente en el Backend sumando materiales, embalaje y
                transporte con factores públicos versionados (set 2026.1,
                DEFRA/DESNZ 2026 bajo Open Government Licence v3.0).
              </p>
              <p>
                Las cifras son estimaciones del prototipo comparadas frente a un
                producto de referencia de cada categoría y no sustituyen un
                análisis de ciclo de vida certificado.
              </p>
              <Link className={styles.sidebarLink} href="/information#metodologia">
                Ver metodología completa, fuentes y límites →
              </Link>
            </div>
          )}
        </div>

        <aside className={styles.sidebar} aria-labelledby="transparency-title">
          <h2 id="transparency-title">Transparencia ambiental</h2>
          <p>
            Información pública obtenida directamente del catálogo de EcoShop
            para México (MX).
          </p>
          <div>
            <h3>Materiales declarados</h3>
            {materials.length > 0 ? (
              <ul>
                {materials.map((material) => (
                  <li key={material}>{material}</li>
                ))}
              </ul>
            ) : (
              <p>Sin información disponible.</p>
            )}
          </div>
          <div>
            <h3>Transporte</h3>
            <p>
              {transportModes.length > 0
                ? transportModes.join(", ")
                : "Sin información disponible."}
            </p>
          </div>
          <div>
            <h3>Certificaciones</h3>
            <p>
              {certifications.length > 0
                ? `${certifications.length} ${certifications.length === 1 ? "sello verificado y vigente" : "sellos verificados y vigentes"}.`
                : "Sin certificaciones verificadas publicadas."}
            </p>
          </div>
          <Link className={styles.sidebarLink} href="/information#metodologia">
            Ver metodología y fuentes →
          </Link>
        </aside>
      </div>
    </section>
  );
}
