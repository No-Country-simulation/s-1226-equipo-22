import test from "node:test";
import assert from "node:assert/strict";
import {
  chunkSkuIds,
  parseMetric,
  resolveProductPricing,
  sortBrandProducts,
} from "../src/lib/brand-sort.ts";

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

test("chunkSkuIds deduplica, descarta vacíos y agrupa de hasta 50", () => {
  const ids = ["", "sku-1", "sku-1", ...Array.from({ length: 119 }, (_, index) => `sku-${index + 2}`)];
  const chunks = chunkSkuIds(ids);
  assert.deepEqual(
    chunks.map((chunk) => chunk.length),
    [50, 50, 20],
  );
});

test("resolveProductPricing usa el menor precio disponible aunque el primer SKU esté agotado", () => {
  const multiSkuProduct = {
    id: "shirt",
    slug: "camiseta",
    name: "Camiseta",
    skus: [{ id: "sku-green" }, { id: "sku-blue" }, { id: "sku-black" }],
  };
  const multiPrices = {
    "sku-green": { sku_id: "sku-green", price: { amount: "199.00", currency: "MXN" }, available_quantity: 0, in_stock: false },
    "sku-blue": { sku_id: "sku-blue", price: { amount: "299.00", currency: "MXN" }, available_quantity: 5, in_stock: true },
    "sku-black": { sku_id: "sku-black", price: { amount: "349.00", currency: "MXN" }, available_quantity: 3, in_stock: true },
  };
  const summary = resolveProductPricing(multiSkuProduct, multiPrices);
  assert.equal(summary.hasPriceData, true);
  assert.equal(summary.inStock, true);
  assert.equal(summary.numericPrice, 299);
  assert.equal(summary.price?.amount, "299.00");
  assert.equal(summary.hasMultiplePrices, true);
});

test("resolveProductPricing marca agotado cuando ningún SKU tiene stock", () => {
  const outProduct = {
    id: "out",
    slug: "agotado",
    name: "Producto agotado",
    skus: [{ id: "sku-1" }, { id: "sku-2" }],
  };
  const outPrices = {
    "sku-1": { sku_id: "sku-1", price: { amount: "450.00", currency: "MXN" }, available_quantity: 0, in_stock: false },
    "sku-2": { sku_id: "sku-2", price: { amount: "399.00", currency: "MXN" }, available_quantity: 0, in_stock: false },
  };
  const summary = resolveProductPricing(outProduct, outPrices);
  assert.equal(summary.hasPriceData, true);
  assert.equal(summary.inStock, false);
  assert.equal(summary.numericPrice, 399);
  assert.equal(summary.hasMultiplePrices, true);
});

test("resolveProductPricing ignora stock de SKU con precio inválido al calcular disponibilidad", () => {
  const mixedProduct = {
    id: "mixed",
    slug: "mixto",
    name: "Producto mixto",
    skus: [{ id: "sku-invalid" }, { id: "sku-out" }],
  };
  const mixedPrices = {
    "sku-invalid": { sku_id: "sku-invalid", price: { amount: "", currency: "MXN" }, available_quantity: 5, in_stock: true },
    "sku-out": { sku_id: "sku-out", price: { amount: "399.00", currency: "MXN" }, available_quantity: 0, in_stock: false },
  };
  const summary = resolveProductPricing(mixedProduct, mixedPrices);
  assert.equal(summary.hasPriceData, true);
  assert.equal(summary.inStock, false);
  assert.equal(summary.numericPrice, 399);
  assert.equal(summary.price?.amount, "399.00");
  assert.equal(summary.hasMultiplePrices, false);
});

test("resolveProductPricing distingue ausencia de datos vs todos los precios inválidos", () => {
  const product = {
    id: "p",
    slug: "p",
    name: "Producto",
    skus: [{ id: "sku-1" }],
  };
  const noData = resolveProductPricing(product, {});
  assert.deepEqual(noData, {
    hasPriceData: false,
    inStock: false,
    price: null,
    numericPrice: null,
    hasMultiplePrices: false,
  });

  const allInvalid = resolveProductPricing(product, {
    "sku-1": { sku_id: "sku-1", price: { amount: "N/A", currency: "MXN" }, available_quantity: 3, in_stock: true },
  });
  assert.deepEqual(allInvalid, {
    hasPriceData: false,
    inStock: false,
    price: null,
    numericPrice: null,
    hasMultiplePrices: false,
  });
});

test("sortBrandProducts ordena productos multi-SKU usando la variante disponible más barata", () => {
  const multiProducts = [
    { id: "shirt", slug: "camiseta", name: "Camiseta", skus: [{ id: "sku-green" }, { id: "sku-blue" }] },
    { id: "bottle", slug: "botella", name: "Botella", skus: [{ id: "sku-bottle" }] },
    { id: "none", slug: "sin-precio", name: "Sin precio", skus: [{ id: "sku-none" }] },
  ];
  const multiPrices = {
    "sku-green": { sku_id: "sku-green", price: { amount: "999.00", currency: "MXN" }, available_quantity: 0, in_stock: false },
    "sku-blue": { sku_id: "sku-blue", price: { amount: "299.00", currency: "MXN" }, available_quantity: 4, in_stock: true },
    "sku-bottle": { sku_id: "sku-bottle", price: { amount: "350.00", currency: "MXN" }, available_quantity: 2, in_stock: true },
  };
  assert.deepEqual(
    sortBrandProducts(multiProducts, multiPrices, "price_asc").map((p) => p.id),
    ["shirt", "bottle", "none"],
  );
  assert.deepEqual(
    sortBrandProducts(multiProducts, multiPrices, "price_desc").map((p) => p.id),
    ["bottle", "shirt", "none"],
  );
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
