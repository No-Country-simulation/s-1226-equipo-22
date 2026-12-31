import Link from "next/link";
import demoContent from "@/data/demo-content.json";
import SiteIcon from "./SiteIcon";
import styles from "./PrototypeBanner.module.css";

export default function PrototypeBanner() {
  return (
    <aside
      className={styles.banner}
      aria-label="Aviso de prototipo de demostración"
    >
      <div className={styles.inner}>
        <p className={styles.text}>
          <SiteIcon name="shield" />
          <span>{demoContent.prototypeBanner}</span>
        </p>
        <Link className={styles.link} href="/information#aviso">
          Ver aviso completo
        </Link>
      </div>
    </aside>
  );
}
