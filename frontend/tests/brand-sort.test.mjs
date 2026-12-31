import test from "node:test";
import assert from "node:assert/strict";
import { parseMetric, sortBrandProducts } from "../src/lib/brand-sort.ts";

const products = [
  { id: "a", slug: "a", name: "Producto sin precio", skus: [{ id: "sku-a" }], impact: null },
  { id: "b", slug: "b", name: "Producto medio", skus: [{ id: "sku-b" }], impact: { footprint_kg_co2e: "0.90" } },
  { id: "c", slug: "c", name: "Producto caro", skus: [{ id: "sku-c" }], impact: { footprint_kg_co2e: "0.30" } },
  { id: "d", slug: "d", name: "Producto precio vacío", skus: [{ id: "sku-d" }], impact: { footprint_kg_co2e: "" } },
];

const prices = {
  "sku-b": { sku_id: "sku-b", price: { amount: "200.00", currency: "MXN" }, available_quantity: 2, in_stock: true },
  "sku-c": { sku_id: "sku-c", price: { amount: "500.00", currency: "MXN" }, available_quantity: 1, in_stock: true },
  "sku-d": { sku_id: "sku-d", price: { amount: "", currency: "MXN" }, available_quantity: 1, in_stock: true },
};

test("parseMetric rechaza cadenas vacías y valores no válidos", () => {
  assert.equal(parseMetric(null), null);
  assert.equal(parseMetric(undefined), null);
  assert.equal(parseMetric(""), null);
  assert.equal(parseMetric("   "), null);
  assert.equal(parseMetric("abc"), null);
  assert.equal(parseMetric("-1"), null);
  assert.equal(parseMetric("0.00"), 0);
  assert.equal(parseMetric("249.50"), 249.5);
});

test("price_asc deja productos sin precio al final", () => {
  const ordered = sortBrandProducts(products, prices, "price_asc").map((p) => p.id);
  assert.deepEqual(ordered, ["b", "c", "a", "d"]);
});

test("price_desc deja productos sin precio al final y ordena válidos de mayor a menor", () => {
  const ordered = sortBrandProducts(products, prices, "price_desc").map((p) => p.id);
  assert.deepEqual(ordered, ["c", "b", "a", "d"]);
});

test("impact_asc deja productos sin huella válida al final", () => {
  const ordered = sortBrandProducts(products, prices, "impact_asc").map((p) => p.id);
  assert.deepEqual(ordered, ["c", "b", "a", "d"]);
});

test("name_asc ordena alfabéticamente en español", () => {
  const ordered = sortBrandProducts(products, prices, "name_asc").map((p) => p.id);
  assert.deepEqual(ordered, ["c", "b", "d", "a"]);
});
