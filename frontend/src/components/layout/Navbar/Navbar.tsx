"use client";

import { useRef } from "react";
import Image from "next/image";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useDemoCart } from "@/components/cart/DemoCart";
import { useAuth } from "@/providers/AuthProvider";
import SiteIcon from "../SiteIcon";
import styles from "./Navbar.module.css";

const links = [
  { href: "/", label: "Inicio" },
  { href: "/catalog", label: "Catálogo" },
  { href: "/#categorias", label: "Categorías" },
  { href: "/#marcas", label: "Marcas" },
  { href: "/#impacto", label: "Nuestro impacto" },
];

export default function Navbar() {
  const pathname = usePathname();
  const menu = useRef<HTMLDialogElement>(null);
  const cart = useDemoCart();
  const { configured, authenticated, login, logout } = useAuth();
  const visibleLinks = authenticated
    ? [...links, { href: "/workspace", label: "Gestión" }]
    : links;
  return (
    <header className={styles.header}>
      <div className={styles.inner}>
        <Link className={styles.logo} href="/" aria-label="EcoShop, inicio">
          <Image
            src="/home/logo.webp"
            width={170}
            height={38}
            alt=""
            unoptimized
          />
        </Link>
        <nav className={styles.desktop} aria-label="Navegación principal">
          {visibleLinks.map(({ href, label }) => (
            <Link
              key={href}
              href={href}
              aria-current={pathname === href ? "page" : undefined}
            >
              {label}
              {label === "Categorías" && <span aria-hidden="true">⌄</span>}
            </Link>
          ))}
        </nav>
        <form
          className={styles.search}
          action="/catalog"
          method="get"
          role="search"
        >
          <label className={styles.srOnly} htmlFor="product-search">
            Buscar productos
          </label>
          <button type="submit" aria-label="Buscar">
            <SiteIcon name="search" />
          </button>
          <input
            id="product-search"
            name="search"
            placeholder="Buscar productos..."
          />
        </form>
        <div className={styles.actions}>
          {configured && (
            <button
              type="button"
              onClick={() => void (authenticated ? logout() : login())}
              aria-label={authenticated ? "Cerrar sesión" : "Iniciar sesión"}
            >
              <SiteIcon name={authenticated ? "logout" : "login"} />
            </button>
          )}
          <Link href="/account" aria-label="Mi cuenta">
            <SiteIcon name="account" />
          </Link>
          <Link
            href="/cart"
            aria-label={`Abrir carrito, ${cart.count} ${cart.count === 1 ? "producto" : "productos"}`}
          >
            <SiteIcon name="cart" />
            <span className={styles.badge}>{cart.count}</span>
          </Link>
          <button
            className={styles.menuButton}
            type="button"
            aria-label="Abrir menú de navegación"
            aria-haspopup="dialog"
            onClick={() => menu.current?.showModal()}
          >
            <SiteIcon name="menu" />
          </button>
        </div>
        <dialog
          ref={menu}
          className={styles.dialog}
          aria-label="Menú de navegación"
        >
          <button type="button" onClick={() => menu.current?.close()}>
            Cerrar menú
          </button>
          <nav aria-label="Navegación móvil">
            {visibleLinks.map(({ href, label }) => (
              <Link
                key={href}
                href={href}
                onClick={() => menu.current?.close()}
                aria-current={pathname === href ? "page" : undefined}
              >
                {label}
              </Link>
            ))}
          </nav>
        </dialog>
      </div>
    </header>
  );
}
