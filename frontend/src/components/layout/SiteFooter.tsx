import Link from "next/link";
import Image from "next/image";
import ThemeSwitcher from "@/components/ThemeSwitcher/ThemeSwitcher";
import styles from "./SiteFooter.module.css";

export default function SiteFooter() {
  return (
    <footer className={styles.footer}>
      <div className={styles.inner}>
        <div className={styles.brand}>
          <Image
            src="/home/logo.webp"
            width={168}
            height={60}
            alt="EcoShop"
            unoptimized
          />
          <span>Compra mejor. Elige con información.</span>
        </div>
        <div>
          <strong>Enlaces</strong>
          <Link href="/">Inicio</Link>
          <Link href="/catalog">Catálogo</Link>
          <Link href="/#impacto">Nuestro impacto</Link>
        </div>
        <div>
          <strong>Ayuda</strong>
          <Link href="/information#preguntas">Preguntas frecuentes</Link>
          <Link href="/information#compra">Compra de prueba</Link>
        </div>
        <div>
          <strong>Sobre EcoShop</strong>
          <Link href="/information">Nuestro impacto</Link>
          <Link href="/information#metodologia">Metodología</Link>
          <Link href="/information#fuentes">Fuentes</Link>
        </div>
        <div>
          <strong>Apariencia</strong>
          <ThemeSwitcher />
        </div>
        <div>
          <strong>Prototipo de demo</strong>
          <span>🇲🇽 México · MXN</span>
          <Link href="/information#aviso">Aviso de prototipo</Link>
        </div>
      </div>
    </footer>
  );
}
