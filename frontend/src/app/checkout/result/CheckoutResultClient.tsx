"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { OrderView } from "@/components/orders/OrderView";
import styles from "@/components/orders/Orders.module.css";

export default function CheckoutResultClient() {
  const orderId = useSearchParams().get("order");
  return orderId ? (
    <OrderView orderId={orderId} verifyOnLoad />
  ) : (
    <section className={styles.empty} role="alert">
      <h2>No se encontró el pedido</h2>
      <p>Vuelve al historial para consultar una compra.</p>
      <Link className={styles.primary} href="/account/orders">
        Ver mis pedidos
      </Link>
    </section>
  );
}
