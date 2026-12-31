"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { createCheckoutApi, formatMoney, type Order } from "@/lib/api/checkout";
import { useAuth } from "@/providers/AuthProvider";
import styles from "./Orders.module.css";

const statuses: Record<string, string> = {
  PENDING_PAYMENT: "Pendiente de pago",
  PAID: "Pagado",
  CANCELLED: "Cancelado",
  EXPIRED: "Vencido",
  REFUNDED: "Reembolsado",
};
const fulfillmentStatuses: Record<string, string> = {
  PENDING: "Pendiente",
  PROCESSING: "En preparación",
  SHIPPED: "Enviado",
  DELIVERED: "Entregado",
  CANCELLED: "Cancelado",
};

export function OrderView({
  orderId,
  verifyOnLoad = false,
}: {
  orderId: string;
  verifyOnLoad?: boolean;
}) {
  const { ready, authenticated, configured, login, getToken } = useAuth();
  const api = useMemo(() => createCheckoutApi(getToken), [getToken]);
  const [order, setOrder] = useState<Order>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const requestedSync = useRef(false);

  const load = useCallback(
    async (sync: boolean) => {
      setBusy(true);
      setError(undefined);
      const initial = await api.getOrder(orderId);
      if (!initial.ok) {
        setBusy(false);
        setError(initial.error);
        return;
      }
      if (sync && initial.data.status === "PENDING_PAYMENT") {
        const result = await api.syncOrder(orderId);
        if (result.ok) setOrder(result.data);
        else {
          setOrder(initial.data);
          setError(result.error);
        }
      } else setOrder(initial.data);
      setBusy(false);
    },
    [api, orderId],
  );

  useEffect(() => {
    if (!ready || !authenticated) return;
    if (verifyOnLoad) {
      if (requestedSync.current) return;
      requestedSync.current = true;
      void Promise.resolve().then(() => load(true));
    } else void Promise.resolve().then(() => load(false));
  }, [ready, authenticated, verifyOnLoad, load]);

  if (!configured)
    return <p>El inicio de sesión no está configurado en este entorno.</p>;
  if (!ready) return <p role="status">Verificando tu sesión…</p>;
  if (!authenticated)
    return (
      <div className={styles.empty}>
        <h2>Inicia sesión para consultar el pedido</h2>
        <button type="button" onClick={() => void login()}>
          Iniciar sesión
        </button>
      </div>
    );
  if (!order && busy)
    return <p role="status">Consultando el estado del pedido…</p>;
  if (!order)
    return (
      <div className={styles.empty} role="alert">
        <h2>No se pudo consultar el pedido</h2>
        <p>{error}</p>
        <button type="button" onClick={() => void load(verifyOnLoad)}>
          Reintentar
        </button>
      </div>
    );

  return (
    <div className={styles.detail}>
      <header>
        <span className={styles.eyebrow}>Pedido {order.order_number}</span>
        <h1>{statuses[order.status] ?? order.status}</h1>
        <p>Creado {new Date(order.created_at).toLocaleString("es-MX")}</p>
      </header>
      {verifyOnLoad && (
        <p
          className={order.status === "PAID" ? styles.success : styles.notice}
          role="status"
        >
          {order.status === "PAID"
            ? "Pago confirmado por el Backend. Gracias por tu compra."
            : order.status === "PENDING_PAYMENT"
              ? "El pago aún está pendiente. El Backend seguirá confirmando el estado; el regreso desde Mercado Pago no confirma el pago."
              : `Estado del pedido: ${statuses[order.status] ?? order.status}.`}
        </p>
      )}
      {error && (
        <p className={styles.notice} role="alert">
          {error}
        </p>
      )}
      <section className={styles.card}>
        <h2>Productos</h2>
        <ul>
          {order.items.map((item, index) => (
            <li key={`${item.sku_id}-${index}`}>
              <div>
                <span className={styles.itemName}>
                  <strong>
                    {item.name} × {item.quantity}
                  </strong>
                  {item.footprint_kg_co2e_unit && (
                    <small>{item.footprint_kg_co2e_unit} kg CO₂e</small>
                  )}
                </span>
                <span>{formatMoney(item.line_total, order.currency)}</span>
              </div>
            </li>
          ))}
        </ul>
        <p className={styles.row}>
          <span>Subtotal</span>
          <strong>{formatMoney(order.totals.items, order.currency)}</strong>
        </p>
        <p className={styles.row}>
          <span>Envío</span>
          <strong>{formatMoney(order.totals.shipping, order.currency)}</strong>
        </p>
        <p className={styles.total}>
          <span>Total</span>
          <strong>{formatMoney(order.totals.total, order.currency)}</strong>
        </p>
      </section>
      <section className={styles.card}>
        <h2>Impacto ambiental estimado</h2>
        <strong>
          {order.impact_summary.footprint_kg_co2e
            ? `${order.impact_summary.footprint_kg_co2e} kg CO₂e`
            : "No disponible"}
        </strong>
        {order.impact_summary.avoided_vs_baseline_kg_co2e && (
          <p>
            {order.impact_summary.avoided_vs_baseline_kg_co2e} kg CO₂e evitados
            frente a un producto de referencia de la categoría.
          </p>
        )}
        <p>{order.impact_summary.method_note}</p>
      </section>
      {order.shipping_address && (
        <section className={styles.card}>
          <h2>Dirección de entrega</h2>
          <p>{order.shipping_address.recipient_name}</p>
          <p>
            {order.shipping_address.line1}
            {order.shipping_address.line2
              ? `, ${order.shipping_address.line2}`
              : ""}
          </p>
          <p>
            {order.shipping_address.city}, {order.shipping_address.state_region}{" "}
            · {order.shipping_address.postal_code}
          </p>
        </section>
      )}
      {order.fulfillments.length > 0 && (
        <section className={styles.card}>
          <h2>Seguimiento de envío</h2>
          {order.fulfillments.map((fulfillment) => (
            <article className={styles.fulfillment} key={fulfillment.id}>
              <strong>{fulfillment.brand_name}</strong>
              <span>
                {fulfillmentStatuses[fulfillment.status] ?? fulfillment.status}
              </span>
              {fulfillment.tracking_code && (
                <span>Guía: {fulfillment.tracking_code}</span>
              )}
            </article>
          ))}
        </section>
      )}
      {order.status === "PENDING_PAYMENT" && order.payment?.redirect_url && (
        <a
          className={styles.primary}
          href={order.payment.redirect_url}
          rel="noopener noreferrer"
        >
          Continuar con Mercado Pago
        </a>
      )}
      {order.status === "PENDING_PAYMENT" && (
        <button
          className={styles.primary}
          type="button"
          disabled={busy}
          onClick={() => void load(true)}
        >
          {busy ? "Consultando…" : "Verificar estado del pago"}
        </button>
      )}
      <Link className={styles.back} href="/account/orders">
        Ver historial de pedidos
      </Link>
    </div>
  );
}
