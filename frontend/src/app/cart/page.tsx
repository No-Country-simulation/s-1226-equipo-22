"use client";

import Link from "next/link";
import { useEffect, useMemo, useState } from "react";
import { ProductImage } from "@/components/ProductImage/ProductImage";
import { useDemoCart } from "@/components/cart/DemoCart";
import { createCheckoutApi, formatMoney, type Quote } from "@/lib/api/checkout";
import { useAuth } from "@/providers/AuthProvider";
import styles from "./Cart.module.css";

export default function CartPage() {
  const cart = useDemoCart();
  const { getToken } = useAuth();
  const api = useMemo(() => createCheckoutApi(getToken), [getToken]);
  const [quote, setQuote] = useState<Quote>();
  const [quoteError, setQuoteError] = useState<string>();
  const [quoting, setQuoting] = useState(false);
  const [refresh, setRefresh] = useState(0);

  useEffect(() => {
    if (!cart.lines.length) {
      void Promise.resolve().then(() => {
        setQuote(undefined);
        setQuoteError(undefined);
      });
      return;
    }
    let active = true;
    void Promise.resolve()
      .then(() => {
        if (active) {
          setQuoting(true);
          setQuoteError(undefined);
        }
        return api.quote(
          cart.lines.map(({ product, quantity }) => ({
            sku_id: product.skuId ?? product.id,
            quantity,
          })),
        );
      })
      .then((result) => {
        if (!active) return;
        if (result.ok) setQuote(result.data);
        else {
          setQuote(undefined);
          setQuoteError(result.error);
        }
        setQuoting(false);
      });
    return () => {
      active = false;
    };
  }, [api, cart.lines, refresh]);

  const quoteItems = new Map(
    (quote?.items ?? []).map((item) => [item.sku_id, item]),
  );
  return (
    <div className={`catalog ${styles.page}`}>
      <p className={styles.breadcrumb}>
        <Link href="/">Inicio</Link> › Carrito de compras
      </p>
      <header className={styles.heading}>
        <h1>Tu carrito</h1>
        <span>
          {cart.count} {cart.count === 1 ? "producto" : "productos"}
        </span>
      </header>
      {!cart.lines.length ? (
        <section className={styles.empty}>
          <h2>Tu carrito está vacío</h2>
          <p>Explora productos sostenibles y agrégalos para continuar.</p>
          <Link className={styles.primary} href="/catalog">
            Explorar catálogo
          </Link>
        </section>
      ) : (
        <div className={styles.columns}>
          <section className={styles.lines} aria-label="Productos del carrito">
            {cart.lines.map(({ product, quantity }) => {
              const sku = product.skuId ?? product.id;
              const item = quoteItems.get(sku);
              return (
                <article className={styles.line} key={sku}>
                  <div className={styles.image}>
                    <ProductImage
                      filePath={product.filePath ?? null}
                      alt={product.name}
                      variant="thumbnail"
                    />
                  </div>
                  <div className={styles.details}>
                    <span>{product.brand}</span>
                    <h2>{product.name}</h2>
                    <p>
                      {item
                        ? `${formatMoney(item.unit_price, quote?.currency ?? "MXN")} c/u`
                        : quoting
                          ? "Consultando precio vigente…"
                          : "Precio no disponible"}
                    </p>
                    <p className={styles.impact}>
                      {quote?.impact_summary.footprint_kg_co2e
                        ? `${quote.impact_summary.footprint_kg_co2e} kg CO₂e · estimación del Backend`
                        : "Huella ambiental no disponible"}
                    </p>
                  </div>
                  <div className={styles.actions}>
                    <label>
                      Cantidad{" "}
                      <select
                        aria-label={`Cantidad de ${product.name}`}
                        value={quantity}
                        onChange={(event) =>
                          cart.setQuantity(sku, Number(event.target.value))
                        }
                      >
                        {Array.from(
                          { length: 20 },
                          (_, index) => index + 1,
                        ).map((value) => (
                          <option key={value} value={value}>
                            {value}
                          </option>
                        ))}
                      </select>
                    </label>
                    <strong>
                      {item
                        ? formatMoney(item.line_total, quote?.currency ?? "MXN")
                        : "—"}
                    </strong>
                    <button type="button" onClick={() => cart.remove(sku)}>
                      Eliminar
                    </button>
                  </div>
                </article>
              );
            })}
            <Link className={styles.back} href="/catalog">
              ← Seguir explorando el catálogo
            </Link>
            {quoteError && (
              <p className={styles.error} role="alert">
                {quoteError}{" "}
                <button
                  type="button"
                  onClick={() => setRefresh((value) => value + 1)}
                >
                  Volver a cotizar
                </button>
              </p>
            )}
          </section>
          <aside className={styles.summary} aria-label="Resumen de compra">
            <h2>Resumen de compra</h2>
            <p>
              <span>Subtotal</span>
              <strong>
                {formatMoney(quote?.totals.items, quote?.currency ?? "MXN")}
              </strong>
            </p>
            <p>
              <span>Envío</span>
              <em>
                {quote?.shipping_pending || !quote
                  ? "Por calcular en checkout"
                  : formatMoney(quote.totals.shipping, quote.currency)}
              </em>
            </p>
            <div className={styles.total}>
              <span>Total estimado</span>
              <strong>
                {formatMoney(quote?.totals.total, quote?.currency ?? "MXN")}
              </strong>
            </div>
            <section className={styles.impactBox}>
              <h3>Impacto ambiental estimado</h3>
              <strong>
                {quote?.impact_summary.footprint_kg_co2e
                  ? `${quote.impact_summary.footprint_kg_co2e} kg CO₂e`
                  : "No disponible"}
              </strong>
              <p>
                {quote?.impact_summary.method_note ??
                  "La huella se calcula con datos disponibles del catálogo."}
              </p>
              <Link href="/information">Ver metodología y fuentes</Link>
            </section>
            <Link className={styles.primary} href="/checkout">
              Continuar con la compra →
            </Link>
            <small>Pago seguro con Mercado Pago al confirmar</small>
          </aside>
        </div>
      )}
      <p className={styles.note}>
        Los precios, la disponibilidad y el costo de envío se confirman con la
        cotización del Backend.
      </p>
    </div>
  );
}
