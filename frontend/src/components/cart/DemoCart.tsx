"use client";

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import type { HomeProduct } from "@/lib/home-data";

export type CartLine = { product: HomeProduct; quantity: number };
type CartContextValue = {
  lines: CartLine[];
  count: number;
  add: (product: HomeProduct) => void;
  setQuantity: (skuId: string, quantity: number) => void;
  remove: (skuId: string) => void;
  clear: () => void;
};
const CartContext = createContext<CartContextValue | null>(null);
const STORAGE_KEY = "ecoshop.cart.v1";

function isCartLine(value: unknown): value is CartLine {
  if (!value || typeof value !== "object") return false;
  const line = value as Partial<CartLine>;
  const product = line.product;
  return (
    Number.isInteger(line.quantity) &&
    Number(line.quantity) >= 1 &&
    Number(line.quantity) <= 20 &&
    Boolean(product) &&
    typeof product?.id === "string" &&
    typeof product.skuId === "string" &&
    typeof product.name === "string" &&
    typeof product.brand === "string" &&
    typeof product.category === "string" &&
    typeof product.price === "number" &&
    Number.isFinite(product.price) &&
    typeof product.currency === "string" &&
    (product.image === null || typeof product.image === "string") &&
    (product.filePath === undefined ||
      product.filePath === null ||
      typeof product.filePath === "string")
  );
}

export function useDemoCart() {
  const cart = useContext(CartContext);
  if (!cart) throw new Error("DemoCartProvider is required");
  return cart;
}

export function DemoCartProvider({ children }: { children: ReactNode }) {
  const [lines, setLines] = useState<CartLine[]>([]);
  const [ready, setReady] = useState(false);

  useEffect(() => {
    try {
      const raw = window.localStorage.getItem(STORAGE_KEY);
      if (raw) {
        const value: unknown = JSON.parse(raw);
        if (Array.isArray(value)) {
          const stored = value.filter(isCartLine);
          void Promise.resolve().then(() => setLines(stored));
        }
      }
    } catch {
      window.localStorage.removeItem(STORAGE_KEY);
    } finally {
      setReady(true);
    }
  }, []);

  useEffect(() => {
    if (ready) window.localStorage.setItem(STORAGE_KEY, JSON.stringify(lines));
  }, [lines, ready]);

  const add = useCallback((product: HomeProduct) => {
    const skuId = product.skuId ?? product.id;
    setLines((current) => {
      const found = current.find(
        (line) => (line.product.skuId ?? line.product.id) === skuId,
      );
      return found
        ? current.map((line) =>
            (line.product.skuId ?? line.product.id) === skuId
              ? { ...line, quantity: Math.min(20, line.quantity + 1) }
              : line,
          )
        : [...current, { product: { ...product, skuId }, quantity: 1 }];
    });
  }, []);

  const setQuantity = useCallback((skuId: string, quantity: number) => {
    setLines((current) =>
      quantity < 1
        ? current.filter(
            (line) => (line.product.skuId ?? line.product.id) !== skuId,
          )
        : current.map((line) =>
            (line.product.skuId ?? line.product.id) === skuId
              ? { ...line, quantity: Math.min(20, quantity) }
              : line,
          ),
    );
  }, []);
  const remove = useCallback(
    (skuId: string) => setQuantity(skuId, 0),
    [setQuantity],
  );
  const clear = useCallback(() => setLines([]), []);
  const value = useMemo(
    () => ({
      lines,
      count: lines.reduce((sum, line) => sum + line.quantity, 0),
      add,
      setQuantity,
      remove,
      clear,
    }),
    [lines, add, setQuantity, remove, clear],
  );
  return <CartContext.Provider value={value}>{children}</CartContext.Provider>;
}
