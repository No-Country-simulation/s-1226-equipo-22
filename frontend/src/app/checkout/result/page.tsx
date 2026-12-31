import Link from "next/link";
import { Suspense } from "react";
import CheckoutResultClient from "./CheckoutResultClient";
import styles from "@/components/orders/Orders.module.css";

export default function CheckoutResultPage() {
  return (
    <main className={`catalog ${styles.page}`}>
      <p>
        <Link href="/">Inicio</Link> › Resultado de la compra
      </p>
      <header className={styles.heading}>
        <div>
          <span className={styles.eyebrow}>Confirmación</span>
          <h1>Resultado de la compra</h1>
          <p>Consultamos el estado directamente con EcoShop.</p>
        </div>
      </header>
      <Suspense
        fallback={<p role="status">Consultando el estado del pedido…</p>}
      >
        <CheckoutResultClient />
      </Suspense>
    </main>
  );
}
