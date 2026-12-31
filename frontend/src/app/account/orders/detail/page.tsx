import { Suspense } from "react";
import OrderDetailsClient from "./OrderDetailsClient";
import styles from "@/components/orders/Orders.module.css";

export default function OrderDetailsPage() {
  return (
    <main className={`catalog ${styles.page}`}>
      <Suspense fallback={<p role="status">Cargando pedido…</p>}>
        <OrderDetailsClient />
      </Suspense>
    </main>
  );
}
