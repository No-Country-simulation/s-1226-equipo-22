"use client";

import { useState } from "react";
import Image from "next/image";
import { useDemoCart } from "@/components/cart/DemoCart";
import SiteIcon from "@/components/layout/SiteIcon";
import { ProductImage } from "@/components/ProductImage/ProductImage";
import { qualityLabel } from "@/lib/catalog";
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
        <strong>{product.livePrice && product.inStock !== null && product.inStock !== undefined ? formatPrice(Number(product.livePrice), product.currency) : product.livePrice === null ? "Precio no disponible" : formatPrice(product.price, product.currency)}</strong>
        {product.livePrice !== undefined && <span>{product.livePrice === null || product.inStock === null ? "Disponibilidad no disponible" : product.inStock ? "En stock" : "Agotado"}</span>}
        <span className={styles.footprint}>
          <SiteIcon name="leaf" />
          {product.footprint
            ? `Huella ambiental ${qualityLabel(product.impactQuality ?? undefined).toLowerCase()}: ${product.footprint} kg CO₂e`
            : product.livePrice !== undefined
              ? "Huella ambiental no disponible"
              : "Huella ambiental estimada"}
        </span>
        <button
          type="button"
          disabled={product.livePrice !== undefined && (!product.livePrice || !product.inStock)}
          onClick={() => {
            cart.add({ ...product, id: product.skuId ?? product.id });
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
