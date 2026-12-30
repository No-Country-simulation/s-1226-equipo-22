"use client";

import Image from "next/image";
import Link from "next/link";
import Hero from "@/components/home/Hero";
import ProductCard from "@/components/home/ProductCard";
import SiteIcon from "@/components/layout/SiteIcon";
import type { HomeData } from "@/lib/home-data";
import { useHomeData } from "@/lib/use-home-data";
import { ErrorState } from "@/components/feedback/ErrorState/ErrorState";
import { LoadingState } from "@/components/feedback/LoadingState/LoadingState";
import { ProductImage } from "@/components/ProductImage/ProductImage";
import styles from "@/components/home/Home.module.css";

export default function HomeContent({
  initialData,
}: {
  initialData: HomeData;
}) {
  const { data, error, loading, retry } = useHomeData(initialData);
  return (
    <>
      <Hero />
      <div className={styles.content}>
        <section id="categorias" className={styles.section}>
          <div className={styles.heading}>
            <h2>Explora por categoría</h2>
            <Link href="/catalog">Ver todas las categorías →</Link>
          </div>
          <div className={styles.categories}>
            {data.categories.map((category) => (
              <Link
                key={category.id}
                href={`/catalog?category=${category.id}`}
                className={styles.category}
              >
                {category.image ? (
                  <Image
                    src={`/home/${category.image}.webp`}
                    width={250}
                    height={75}
                    alt=""
                    unoptimized
                  />
                ) : (
                  <ProductImage
                    filePath={category.filePath ?? null}
                    alt={category.name}
                    variant="thumbnail"
                  />
                )}
                <span>{category.name}</span>
              </Link>
            ))}
          </div>
          {loading && <LoadingState />}
          {error && <ErrorState message="No pudimos cargar las categorías." onRetry={retry} />}
        </section>
        <section className={styles.section}>
          <div className={styles.heading}>
            <h2>Productos destacados</h2>
            <Link href="/catalog">Ver todos los productos →</Link>
          </div>
          {data.source === "demo" && (
            <p className={styles.demoNote}>
              Contenido de demostración · Precios ilustrativos en MXN
            </p>
          )}
          {loading ? <LoadingState /> : data.products.length > 0 ? <>
            {error && <p className={styles.demoNote} role="status">No se pudo actualizar el catálogo. Se conserva el contenido pre-generado y el precio vigente no está disponible.</p>}
            <div className={styles.products}>{data.products.map((product) => <ProductCard key={product.id} product={product} />)}</div>
          </> : error ? <ErrorState message="No pudimos cargar los productos destacados." onRetry={retry} /> : null}
        </section>
        <section id="impacto" className={styles.impact}>
          <Image
            src="/home/impact-globe.webp"
            width={216}
            height={77}
            alt=""
            unoptimized
          />
          <div>
            <h2>La sostenibilidad también se mide</h2>
            <p>
              Conoce los materiales, el origen, el transporte y la metodología
              detrás de la huella ambiental de cada producto.
            </p>
          </div>
          <Link className={styles.primary} href="/information">
            Conocer más <span aria-hidden="true">→</span>
          </Link>
          <Image
            src="/home/impact-leaves.webp"
            width={130}
            height={77}
            alt=""
            unoptimized
          />
        </section>
        <div
          className={styles.benefits}
          aria-label="Características de EcoShop"
        >
          <span>
            <SiteIcon name="leaf" /> Productos sostenibles
            <br /> de múltiples marcas
          </span>
          <span>
            <SiteIcon name="shield" /> Información ambiental
            <br /> transparente
          </span>
          <span>
            <SiteIcon name="truck" /> Envíos de prueba en México
          </span>
          <span>
            <SiteIcon name="lock" /> Compra segura
          </span>
        </div>
        <section id="marcas" className={styles.section}>
          <div className={styles.heading}>
            <h2>Marcas destacadas</h2>
            <Link href="/catalog">Ver todas las marcas →</Link>
          </div>
          <div className={styles.brands}>
            {data.brands.map((brand) => (
              <Link
                key={brand.slug}
                href={`/catalog?brand=${encodeURIComponent(brand.slug)}`}
              >
                <SiteIcon name="leaf" /> {brand.name}
              </Link>
            ))}
          </div>
        </section>
      </div>
    </>
  );
}
