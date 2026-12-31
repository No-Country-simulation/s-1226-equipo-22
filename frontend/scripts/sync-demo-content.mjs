import { mkdir, readFile, writeFile } from "node:fs/promises";

const source = JSON.parse(
  await readFile(
    new URL("../../test-data/demo-faq-and-notices.json", import.meta.url),
    "utf8",
  ),
);
const content = {
  version: source.version,
  country: source.country,
  currency: source.currency,
  factorSetVersion: source.factor_set_version,
  prototypeBanner: source.prototype_notice.banner,
  prototypeNotice: source.prototype_notice.footer,
  chatPrivacy: source.prototype_notice.chat_privacy,
  sources: source.sources.map(({ id, name, year, license, url, path }) => ({
    id,
    name,
    year,
    license,
    ...(url ? { url } : {}),
    ...(path ? { path } : {}),
  })),
  entries: source.faq_entries
    .filter((entry) => entry.published && entry.country_scope === "MX")
    .map(({ id, topic, question, answer, source_ids }) => ({
      id,
      topic,
      question,
      answer,
      sourceIds: source_ids,
    })),
};
const output = JSON.stringify(content, null, 2) + "\n";
const privacyOutput = JSON.stringify({ chatPrivacy: content.chatPrivacy }, null, 2) + "\n";
const destination = new URL("../src/data/demo-content.json", import.meta.url);
const privacyDestination = new URL("../src/data/chat-privacy.json", import.meta.url);
if (process.argv.includes("--check")) {
  if ((await readFile(destination, "utf8")).replace(/\r\n/g, "\n") !== output) {
    throw new Error("El contenido de demo cambió. Ejecutá pnpm demo:generate.");
  }
  if ((await readFile(privacyDestination, "utf8")).replace(/\r\n/g, "\n") !== privacyOutput) {
    throw new Error("El aviso del agente cambió. Ejecutá pnpm demo:generate.");
  }
} else {
  await mkdir(new URL("../src/data/", import.meta.url), { recursive: true });
  await writeFile(destination, output);
  await writeFile(privacyDestination, privacyOutput);
}
