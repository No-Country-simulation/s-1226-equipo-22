"use client";

import { useState } from "react";
import Link from "next/link";
import styles from "./Home.module.css";

const slides = [
  {
    title: (
      <>
        Compra mejor.
        <br />
        Elige con información.
      </>
    ),
    description:
      "Descubre productos sostenibles de distintas marcas y conoce su información ambiental antes de comprar.",
    action: "Explorar catálogo",
    href: "/catalog",
  },
  {
    title: <>Explora por categoría</>,
    description: "Conocé las categorías de productos sostenibles de EcoShop.",
    action: "Ver categorías",
    href: "/#categorias",
  },
  {
    title: <>Conoce el impacto ambiental</>,
    description:
      "Descubre cómo se presenta la información ambiental de los productos.",
    action: "Nuestro impacto",
    href: "/#impacto",
  },
];

export default function Hero() {
  const [active, setActive] = useState(0);
  const slide = slides[active];
  return (
    <section className={styles.hero} aria-label="Bienvenida a EcoShop">
      <div className={styles.heroInner}>
        <div className={styles.heroText}>
          <h1>{slide.title}</h1>
          <p>{slide.description}</p>
          <Link className={styles.primary} href={slide.href}>
            {slide.action} <span aria-hidden="true">›</span>
          </Link>
          <div className={styles.dots} aria-label="Seleccionar presentación">
            {slides.map((_, index) => (
              <button
                key={index}
                type="button"
                aria-label={`Presentación ${index + 1}`}
                aria-pressed={index === active}
                onClick={() => setActive(index)}
              />
            ))}
          </div>
        </div>
      </div>
    </section>
  );
}
