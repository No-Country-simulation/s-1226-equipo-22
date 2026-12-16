import styles from "./page.module.css";

export default function Home() {
  return (
    <div className={styles.page}>
      <h1>
        Productos sostenibles para un consumo consciente
      </h1>
      <p>
        Explorá productos de distintas marcas y conocé su impacto ambiental para tomar decisiones de compra más responsables.
      </p>
    </div>
  );
}
