import Link from "next/link";
import SiteIcon from "@/components/layout/SiteIcon";
import demoContent from "@/data/demo-content.json";
import styles from "./Information.module.css";

const pillars = [
  {
    icon: "leaf" as const,
    title: "Huella de carbono (CO₂e)",
    description:
      "Medida en kg CO₂e por unidad. Suma materiales del producto, embalaje y transporte estimado hasta México usando el set versionado 2026.1.",
  },
  {
    icon: "shield" as const,
    title: "Materiales",
    description:
      "Masa declarada de cada material multiplicada por factores públicos verificados. Si un material no tiene factor abierto, no se inventa una cifra.",
  },
  {
    icon: "cart" as const,
    title: "Embalaje",
    description:
      "Considera el empaque declarado del producto o señala expresamente cuando no utiliza embalaje, con factores públicos DEFRA/DESNZ 2026.",
  },
  {
    icon: "truck" as const,
    title: "Origen y transporte",
    description:
      "Estimación del traslado hasta México con factores de carga públicos. La distancia doméstica usa una referencia sintética de 1000 km por carretera.",
  },
];

const stages = [
  {
    icon: "leaf" as const,
    title: "Materiales",
    detail: "Componentes del producto según masa y factor público 2026.1",
  },
  {
    icon: "shield" as const,
    title: "Embalaje",
    detail: "Materiales de empaque declarados por cada producto",
  },
  {
    icon: "truck" as const,
    title: "Transporte",
    detail: "Estimación de traslado hasta México (MX)",
  },
];

export default function InformationPage() {
  const entries = demoContent.entries;
  const methodologyEntries = entries.filter(
    (entry) => entry.topic === "methodology_impact",
  );
  const checkoutEntries = entries.filter(
    (entry) => entry.topic === "test_checkout",
  );
  const otherEntries = entries.filter(
    (entry) =>
      entry.topic !== "methodology_impact" && entry.topic !== "test_checkout",
  );

  return (
    <article className={styles.page}>
      <nav className={styles.breadcrumb} aria-label="Ruta de navegación">
        <Link href="/">Inicio</Link>
        <span aria-hidden="true"> › </span>
        <Link href="/information#metodologia">Nuestro impacto</Link>
        <span aria-hidden="true"> › </span>
        <span>Metodología e información</span>
      </nav>

      <header className={styles.hero}>
        <h1>Impacto ambiental y metodología de cálculo</h1>
        <p>
          Transparencia y fuentes públicas: cómo estimamos, validamos y
          reportamos la huella ambiental de cada producto en EcoShop México (
          {demoContent.country} · {demoContent.currency}).
        </p>
      </header>

      <section className={styles.callout} aria-labelledby="callout-title">
        <div className={styles.calloutIcon} aria-hidden="true">
          <SiteIcon name="leaf" />
        </div>
        <div>
          <h2 id="callout-title">Transparencia total contra el greenwashing</h2>
          <p>
            En EcoShop no inventamos cifras ni exhibimos sellos sin respaldo.
            Todas las estimaciones ambientales usan factores públicos
            versionados ({demoContent.factorSetVersion}, DEFRA/DESNZ 2026 bajo
            Open Government Licence v3.0) y se comparan frente a un producto de
            referencia de la misma categoría.
          </p>
        </div>
      </section>

      <section className={styles.pillars} aria-label="Componentes de la huella">
        {pillars.map((pillar) => (
          <div key={pillar.title} className={styles.pillarCard}>
            <div className={styles.pillarHeader}>
              <span className={styles.pillarBadge} aria-hidden="true">
                <SiteIcon name={pillar.icon} />
              </span>
              <h3>{pillar.title}</h3>
            </div>
            <p>{pillar.description}</p>
          </div>
        ))}
      </section>

      <div className={styles.twoCol}>
        <section className={styles.panel} aria-labelledby="ciclo-title">
          <h2 id="ciclo-title">Ciclo evaluado en la demo ({demoContent.factorSetVersion})</h2>
          <p className={styles.panelIntro}>
            Etapas sumadas por el Backend para calcular kg CO₂e por unidad:
          </p>
          <div className={styles.stages}>
            {stages.map((stage) => (
              <div key={stage.title} className={styles.stage}>
                <span className={styles.stageIcon} aria-hidden="true">
                  <SiteIcon name={stage.icon} />
                </span>
                <strong>{stage.title}</strong>
                <span>{stage.detail}</span>
              </div>
            ))}
          </div>
          <div className={styles.limitsBox}>
            <strong>Límites conocidos del set {demoContent.factorSetVersion}:</strong>{" "}
            son estimaciones del prototipo y no sustituyen un análisis de ciclo
            de vida certificado. La distancia doméstica en México usa un valor
            sintético de 1000 km por carretera, los textiles del hogar usan PET
            reciclado como aproximación y materiales sin factor abierto
            verificable (como acero inoxidable o aluminio) no forman parte de
            este conjunto.
          </div>
        </section>

        <section className={styles.panel} aria-labelledby="calidad-title">
          <h2 id="calidad-title">Calidad y validación de los datos</h2>
          <p className={styles.panelIntro}>
            Cada huella se acompaña del nivel de confiabilidad reportado por el
            Backend:
          </p>
          <div className={styles.qualityList}>
            <div className={styles.qualityRow}>
              <span className={`${styles.qualityPill} ${styles.verified}`}>
                Verificada
              </span>
              <p>
                Cuenta con un informe LCA verificado y vigente respaldado en la
                plataforma.
              </p>
            </div>
            <div className={styles.qualityRow}>
              <span className={`${styles.qualityPill} ${styles.estimated}`}>
                Estimada
              </span>
              <p>
                Calculada por el Backend con los factores públicos versionados
                del conjunto {demoContent.factorSetVersion} (DEFRA/DESNZ 2026).
              </p>
            </div>
            <div className={styles.qualityRow}>
              <span className={`${styles.qualityPill} ${styles.declared}`}>
                Declarada
              </span>
              <p>
                Aportada directamente por la marca sin verificación externa
                independiente.
              </p>
            </div>
          </div>
        </section>
      </div>

      <section
        id="fuentes"
        className={styles.sourcesPanel}
        aria-labelledby="fuentes-title"
      >
        <h2 id="fuentes-title">
          Fuentes documentadas para México ({demoContent.country}) y el set{" "}
          {demoContent.factorSetVersion}
        </h2>
        <ul className={styles.sourceList}>
          {demoContent.sources.map((source) => (
            <li key={source.id} className={styles.sourceItem}>
              {source.url ? (
                <a href={source.url} target="_blank" rel="noopener noreferrer">
                  {source.name}
                </a>
              ) : (
                <strong>{source.name}</strong>
              )}
              <span>
                {source.license}
                {source.path ? ` · ${source.path}` : ""}
              </span>
            </li>
          ))}
        </ul>
      </section>

      <section id="metodologia" className={styles.faqSection}>
        <h2>Impacto ambiental y metodología</h2>
        <div className={styles.faqCard}>
          {methodologyEntries.map((entry) => (
            <details key={entry.id} className={styles.faqItem}>
              <summary>{entry.question}</summary>
              <p>{entry.answer}</p>
            </details>
          ))}
        </div>
      </section>

      <section id="compra" className={styles.faqSection}>
        <h2>Compra de prueba</h2>
        <div className={styles.faqCard}>
          {checkoutEntries.map((entry) => (
            <details key={entry.id} className={styles.faqItem}>
              <summary>{entry.question}</summary>
              <p>{entry.answer}</p>
            </details>
          ))}
        </div>
      </section>

      <section id="preguntas" className={styles.faqSection}>
        <h2>Preguntas frecuentes</h2>
        <div className={styles.faqCard}>
          {otherEntries.map((entry) => (
            <details key={entry.id} className={styles.faqItem}>
              <summary>{entry.question}</summary>
              <p>{entry.answer}</p>
            </details>
          ))}
        </div>
      </section>

      <section id="aviso" className={styles.noticeCard}>
        <h2>Aviso de prototipo ({demoContent.country} — {demoContent.currency})</h2>
        <p>{demoContent.prototypeNotice}</p>
        <p>
          <strong>Privacidad en el asistente:</strong> {demoContent.chatPrivacy}
        </p>
      </section>

      <section className={styles.cta} aria-labelledby="cta-title">
        <div>
          <h2 id="cta-title">
            ¿Buscas reducir tu huella? Compara alternativas de menor impacto
          </h2>
          <p>
            Cada ficha de producto muestra hasta tres opciones de la misma
            categoría con menor huella estimada y stock disponible.
          </p>
        </div>
        <Link className={styles.ctaButton} href="/catalog?sort=impact_asc">
          Explorar menor impacto <span aria-hidden="true">→</span>
        </Link>
      </section>
    </article>
  );
}
