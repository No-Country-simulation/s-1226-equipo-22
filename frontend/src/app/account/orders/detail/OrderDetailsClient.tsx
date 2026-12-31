"use client";

import { useSearchParams } from "next/navigation";
import { OrderView } from "@/components/orders/OrderView";
import styles from "@/components/orders/Orders.module.css";

export default function OrderDetailsClient() {
  const orderId = useSearchParams().get("order");
  return orderId ? (
    <OrderView orderId={orderId} />
  ) : (
    <section className={styles.empty} role="alert">
      <h2>No se encontró el pedido</h2>
      <p>Vuelve al historial para elegir una compra.</p>
    </section>
  );
}
