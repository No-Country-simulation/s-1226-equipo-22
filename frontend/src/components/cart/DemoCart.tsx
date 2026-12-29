"use client";

import {
  createContext,
  useContext,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { formatPrice, type HomeProduct } from "@/lib/home-data";
import styles from "./DemoCart.module.css";

type CartContextValue = {
  count: number;
  add: (product: HomeProduct) => void;
  open: () => void;
};
const CartContext = createContext<CartContextValue | null>(null);

export function useDemoCart() {
  const cart = useContext(CartContext);
  if (!cart) throw new Error("DemoCartProvider is required");
  return cart;
}

export function DemoCartProvider({ children }: { children: ReactNode }) {
  const [items, setItems] = useState<HomeProduct[]>([]);
  const dialog = useRef<HTMLDialogElement>(null);
  const add = (product: HomeProduct) =>
    setItems((current) => [...current, product]);
  return (
    <CartContext.Provider
      value={{
        count: items.length,
        add,
        open: () => dialog.current?.showModal(),
      }}
    >
      {children}
      <dialog
        ref={dialog}
        className={styles.dialog}
        aria-labelledby="cart-title"
      >
        <h2 id="cart-title">Carrito de demostración</h2>
        {items.length ? (
          <ul>
            {items.map((item, index) => (
              <li key={index}>
                <span>
                  {item.name} · {formatPrice(item.price, item.currency)}
                </span>
                <button
                  type="button"
                  onClick={() =>
                    setItems((current) => current.filter((_, i) => i !== index))
                  }
                >
                  Quitar
                </button>
              </li>
            ))}
          </ul>
        ) : (
          <p>Tu carrito está vacío.</p>
        )}
        <p>La compra se habilitará en el flujo de checkout.</p>
        <button type="button" onClick={() => dialog.current?.close()}>
          Cerrar
        </button>
      </dialog>
    </CartContext.Provider>
  );
}
