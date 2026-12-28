"use client";

import { useState } from "react";
import Image from "next/image";
import { useDemoCart } from "@/components/cart/DemoCart";
import SiteIcon from "@/components/layout/SiteIcon";
import { ProductImage } from "@/components/ProductImage/ProductImage";
import { formatPrice, type HomeProduct } from "@/lib/home-data";
import styles from "./Home.module.css";

export default function ProductCard({ product }: { product: HomeProduct }) {
  const cart = useDemoCart();
  const [added, setAdded] = useState(false);
  return (
    <article className={styles.product}>
      {product.image ? (
        <Image
          src={`/home/${product.image}.webp`}
          width={136}
          height={157}
          alt=""
          unoptimized
        />
      ) : (
        <ProductImage
          filePath={product.filePath ?? null}
          alt={product.name}
          variant="thumbnail"
        />
      )}
      <div className={styles.productBody}>
        <h3>{product.name}</h3>
        <span className={styles.brandName}>{product.brand}</span>
        <strong>{formatPrice(product.price, product.currency)}</strong>
        <span className={styles.footprint}>
          <SiteIcon name="leaf" /> Huella ambiental
          <br /> estimada
        </span>
        <button
          type="button"
          onClick={() => {
            cart.add(product);
            setAdded(true);
          }}
        >
          <SiteIcon name="cart" /> Agregar al carrito
        </button>
        <span className={styles.srOnly} role="status">
          {added ? "Producto agregado al carrito de demostración." : ""}
        </span>
      </div>
    </article>
  );
}
