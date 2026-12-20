"use client";

import { useEffect, useRef } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { navigationItems } from "@/config/navigation";
import styles from "./MobileNavigation.module.css";

export function MobileNavigation() {
  const dialog = useRef<HTMLDialogElement>(null);
  const pathname = usePathname();

  useEffect(() => {
    const desktop = window.matchMedia("(min-width: 900px)");
    const close = () => dialog.current?.close();
    desktop.addEventListener("change", close);
    return () => desktop.removeEventListener("change", close);
  }, []);

  return (
    <div className={styles.mobile}>
      <button
        type="button"
        aria-label="Abrir menú de navegación"
        aria-haspopup="dialog"
        onClick={() => dialog.current?.showModal()}
      >
        <svg width="24" height="24" viewBox="0 0 24 24" aria-hidden="true">
          <path
            d="M2 5h20M2 12h20M2 19h20"
            stroke="currentColor"
            strokeWidth="2"
          />
        </svg>
      </button>
      <dialog
        ref={dialog}
        aria-label="Menú de navegación"
        onClick={(event) => {
          if (event.target === event.currentTarget) dialog.current?.close();
        }}
      >
        <nav aria-label="Navegación móvil">
          <button
            type="button"
            aria-label="Cerrar menú de navegación"
            onClick={() => dialog.current?.close()}
          >
            ×
          </button>
          {navigationItems.map(({ href, label }) => (
            <Link
              key={href}
              href={href}
              aria-current={pathname === href ? "page" : undefined}
              onClick={() => dialog.current?.close()}
            >
              {label}
            </Link>
          ))}
        </nav>
      </dialog>
    </div>
  );
}
