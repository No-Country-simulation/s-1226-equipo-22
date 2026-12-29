import test from "node:test";
import assert from "node:assert/strict";
import { stat } from "node:fs/promises";
import { demoHomeProvider, formatPrice } from "../src/lib/home-data.ts";

test("la portada identifica sus datos de demostración y sus categorías", async () => {
  const data = await demoHomeProvider.load();
  assert.equal(data.source, "demo");
  const categories = new Set(data.categories.map((category) => category.id));
  assert.equal(categories.size, data.categories.length);
  assert.ok(data.products.every((product) => categories.has(product.category)));
  assert.match(formatPrice(299, "MXN"), /299[.,]00.*MXN/);
});

test("los recortes de la portada cumplen el presupuesto de miniaturas", async () => {
  const data = await demoHomeProvider.load();
  const images = [...data.categories, ...data.products]
    .map((item) => item.image)
    .filter(Boolean);
  for (const image of images) {
    const file = await stat(
      new URL(`../public/home/${image}.webp`, import.meta.url),
    );
    assert.ok(file.size <= 150000, `${image} supera 150 KB`);
  }
  const hero = await stat(new URL("../public/home/hero.webp", import.meta.url));
  assert.ok(hero.size <= 400000);
});
