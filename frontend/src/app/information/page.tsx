import demoContent from "@/data/demo-content.json";

export default function InformationPage() {
  const entries = demoContent.entries;
  return (
    <article className="catalog">
      <h1>Información de EcoShop</h1>
      <section id="aviso">
        <h2>Aviso de prototipo</h2>
        <p>{demoContent.prototypeNotice}</p>
      </section>
      <section id="metodologia">
        <h2>Impacto ambiental y metodología</h2>
        {entries
          .filter((entry) => entry.topic === "methodology_impact")
          .map((entry) => (
            <details key={entry.id}>
              <summary>{entry.question}</summary>
              <p>{entry.answer}</p>
            </details>
          ))}
      </section>
      <section id="fuentes">
        <h2>Fuentes</h2>
        <ul>
          {demoContent.sources.map((source) => (
            <li key={source.id}>
              {source.name} · {source.license}
            </li>
          ))}
        </ul>
      </section>
      <section id="compra">
        <h2>Compra de prueba</h2>
        {entries
          .filter((entry) => entry.topic === "test_checkout")
          .map((entry) => (
            <details key={entry.id}>
              <summary>{entry.question}</summary>
              <p>{entry.answer}</p>
            </details>
          ))}
      </section>
      <section id="preguntas">
        <h2>Preguntas frecuentes</h2>
        {entries
          .filter(
            (entry) =>
              entry.topic !== "methodology_impact" &&
              entry.topic !== "test_checkout",
          )
          .map((entry) => (
            <details key={entry.id}>
              <summary>{entry.question}</summary>
              <p>{entry.answer}</p>
            </details>
          ))}
      </section>
    </article>
  );
}
