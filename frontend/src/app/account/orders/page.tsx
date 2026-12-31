"use client";

import Link from "next/link";
import { useCallback, useEffect, useMemo, useState } from "react";
import { createCheckoutApi, formatMoney, type Order } from "@/lib/api/checkout";
import { useAuth } from "@/providers/AuthProvider";
import styles from "@/components/orders/Orders.module.css";

const statusLabels: Record<string, string> = {
  PENDING_PAYMENT: "Pendiente de pago",
  PAID: "Pagado",
  CANCELLED: "Cancelado",
  EXPIRED: "Vencido",
  REFUNDED: "Reembolsado",
};

export default function OrdersPage() {
  const { ready, authenticated, configured, login, getToken } = useAuth();
  const api = useMemo(() => createCheckoutApi(getToken), [getToken]);
  const [orders, setOrders] = useState<Order[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string>();
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const load = useCallback(
    async (nextPage = 0, append = false) => {
      setLoading(true);
      setError(undefined);
      const result = await api.listOrders(nextPage);
      setLoading(false);
      if (result.ok) {
        setOrders((current) =>
          append ? [...current, ...result.data] : result.data,
        );
        setPage(nextPage);
        setHasMore(result.data.length === 20);
      } else setError(result.error);
    },
    [api],
  );
  useEffect(() => {
    if (ready && authenticated) void Promise.resolve().then(() => load(0));
  }, [ready, authenticated, load]);

  if (!configured)
    return (
      <main className={`catalog ${styles.page}`}>
        <h1>Historial no disponible</h1>
        <p>El inicio de sesión no está configurado en este entorno.</p>
      </main>
    );
  if (!ready)
    return (
      <main className={`catalog ${styles.page}`}>
        <p role="status">Verificando tu sesión…</p>
      </main>
    );
  if (!authenticated)
    return (
      <main className={`catalog ${styles.page}`}>
        <h1>Inicia sesión para ver tus pedidos</h1>
        <button className={styles.primary} onClick={() => void login()}>
          Iniciar sesión
        </button>
      </main>
    );
  return (
    <main className={`catalog ${styles.page}`}>
      <p>
        <Link href="/account">Mi cuenta</Link> › Pedidos
      </p>
      <header className={styles.heading}>
        <div>
          <h1>Historial de pedidos</h1>
          <p>Consulta el estado y el detalle de tus compras.</p>
        </div>
        <Link href="/catalog">Seguir comprando</Link>
      </header>
      {error && (
        <p className={styles.notice} role="alert">
          {error}{" "}
          <button type="button" onClick={() => void load(0)}>
            Reintentar
          </button>
        </p>
      )}
      {loading && !orders.length ? (
        <p role="status">Cargando pedidos…</p>
      ) : !orders.length ? (
        // El estado vacío solo es válido si la consulta terminó bien. Ante un
        // error se muestra únicamente el aviso con la opción de reintentar.
        error ? null : (
          <section className={styles.empty}>
            <h2>Aún no tienes pedidos</h2>
            <p>Cuando completes una compra, aparecerá aquí.</p>
            <Link className={styles.primary} href="/catalog">
              Explorar catálogo
            </Link>
          </section>
        )
      ) : (
        <div className={styles.list}>
          {orders.map((order) => (
            <article className={styles.order} key={order.id}>
              <div>
                <span className={styles.eyebrow}>{order.order_number}</span>
                <h2>{statusLabels[order.status] ?? order.status}</h2>
                <p>
                  {new Date(order.created_at).toLocaleDateString("es-MX")} ·{" "}
                  {order.items.length}{" "}
                  {order.items.length === 1 ? "artículo" : "artículos"}
                </p>
              </div>
              <strong>{formatMoney(order.totals.total, order.currency)}</strong>
              <Link
                href={`/account/orders/detail?order=${encodeURIComponent(order.id)}`}
              >
                Ver detalle →
              </Link>
            </article>
          ))}
        </div>
      )}
      {hasMore && (
        <button
          className={styles.secondary}
          type="button"
          disabled={loading}
          onClick={() => void load(page + 1, true)}
        >
          {loading ? "Cargando…" : "Cargar más pedidos"}
        </button>
      )}
    </main>
  );
}
