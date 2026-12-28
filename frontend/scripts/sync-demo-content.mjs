import { mkdir, readFile, writeFile } from "node:fs/promises";

const source = JSON.parse(
  await readFile(
    new URL("../../test-data/demo-faq-and-notices.json", import.meta.url),
    "utf8",
  ),
);
const content = {
  prototypeNotice: source.prototype_notice.footer,
  sources: source.sources.map(({ id, name, license }) => ({
    id,
    name,
    license,
  })),
  entries: source.faq_entries
    .filter((entry) => entry.published && entry.country_scope === "MX")
    .map(({ id, topic, question, answer }) => ({
      id,
      topic,
      question,
      answer,
    })),
};
const output = JSON.stringify(content, null, 2) + "\n";
const destination = new URL("../src/data/demo-content.json", import.meta.url);
if (process.argv.includes("--check")) {
  if ((await readFile(destination, "utf8")).replace(/\r\n/g, "\n") !== output) {
    throw new Error("El contenido de demo cambió. Ejecutá pnpm demo:generate.");
  }
} else {
  await mkdir(new URL("../src/data/", import.meta.url), { recursive: true });
  await writeFile(destination, output);
}
