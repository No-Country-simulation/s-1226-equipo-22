import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import test from "node:test";
import ts from "typescript";

const require = createRequire(import.meta.url);

// Misma clase que usa el código bajo prueba, para que `instanceof` coincida
// con la que lanza la capa de sesión.
class SessionExpiredError extends Error {}

const source = readFileSync(
  new URL("../src/lib/api/checkout.ts", import.meta.url),
  "utf8",
);
const { outputText } = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, esModuleInterop: true },
});

// Respuesta que devuelve el cliente simulado. Cada prueba la redefine.
let respond = async () => ({
  data: undefined,
  response: { ok: false, status: 500 },
});
// Última llamada observada, para comprobar ruta, cuerpo y cabeceras.
let lastCall;

// Cliente autenticado simulado: resuelve el token antes de responder, igual
// que el middleware `Bearer` de authed-client.ts.
const createAuthedClient = (getToken) => {
  const request = async (path, init) => {
    await getToken();
    lastCall = { path, init };
    return respond();
  };
  return { GET: request, POST: request };
};

// Cliente público simulado (openapi-fetch) usado por la cotización sin sesión.
const createClient = () => {
  const request = async (path, init) => {
    lastCall = { path, init };
    return respond();
  };
  return { GET: request, POST: request };
};

const componentModule = { exports: {} };
const loadDependency = (name) => {
  if (name === "./session") return { SessionExpiredError };
  if (name === "./authed-client") return { createAuthedClient };
  if (name === "openapi-fetch") return { __esModule: true, default: createClient };
  if (name === "@/config/public") return { apiUrl: "http://localhost:8080" };
  return require(name);
};
new Function("require", "module", "exports", outputText)(
  loadDependency,
  componentModule,
  componentModule.exports,
);
const { createCheckoutApi, formatMoney } = componentModule.exports;

const token = async () => "token";
const body = {
  country: "MX",
  items: [{ sku_id: "sku-1", quantity: 2 }],
  shipping_address_id: "addr-1",
  payment_provider: "MERCADO_PAGO",
  expected_items: [],
  expected_shipping: "80.00",
  expected_total: { amount: "160.00", currency: "MXN" },
};

test("checkout envía la clave de idempotencia y devuelve el pedido creado", async () => {
  const order = { id: "order-1", status: "PENDING_PAYMENT" };
  respond = async () => ({ data: order, response: { ok: true, status: 201 } });
  const api = createCheckoutApi(token);
  const result = await api.checkout(body, "key-123");
  assert.deepEqual(result, { ok: true, data: order });
  assert.equal(lastCall.path, "/api/v1/checkout");
  assert.equal(lastCall.init.params.header["Idempotency-Key"], "key-123");
  assert.deepEqual(lastCall.init.body, body);
});

test("la cotización sin dirección no exige sesión", async () => {
  respond = async () => ({
    data: { items: [] },
    response: { ok: true, status: 200 },
  });
  const api = createCheckoutApi(async () => {
    throw new SessionExpiredError();
  });
  const result = await api.quote([{ sku_id: "sku-1", quantity: 2 }]);
  assert.equal(result.ok, true);
  assert.equal(lastCall.init.body.country, "MX");
  assert.deepEqual(lastCall.init.body.lines, [{ sku_id: "sku-1", quantity: 2 }]);
  assert.equal(lastCall.init.body.shipping_address_id, undefined);
});

test("la cotización con dirección incluye shipping_address_id", async () => {
  respond = async () => ({ data: {}, response: { ok: true, status: 200 } });
  const api = createCheckoutApi(token);
  await api.quote([{ sku_id: "sku-1", quantity: 1 }], "addr-9");
  assert.equal(lastCall.path, "/api/v1/checkout/quote");
  assert.equal(lastCall.init.body.shipping_address_id, "addr-9");
});

test("un 409 PRICE_CHANGED conserva el código del contrato", async () => {
  respond = async () => ({
    error: { error: { message: "Cambió el precio", code: "PRICE_CHANGED" } },
    response: { ok: false, status: 409 },
  });
  const api = createCheckoutApi(token);
  const result = await api.checkout(body, "key-123");
  assert.equal(result.ok, false);
  assert.equal(result.status, 409);
  assert.equal(result.code, "PRICE_CHANGED");
  assert.equal(result.error, "Cambió el precio");
});

test("un 409 INSUFFICIENT_STOCK conserva el código y el detalle", async () => {
  respond = async () => ({
    error: {
      error: {
        message: "Sin unidades disponibles",
        code: "INSUFFICIENT_STOCK",
        details: [{ sku_id: "sku-1", available_quantity: 0 }],
      },
    },
    response: { ok: false, status: 409 },
  });
  const api = createCheckoutApi(token);
  const result = await api.checkout(body, "key-123");
  assert.equal(result.status, 409);
  assert.equal(result.code, "INSUFFICIENT_STOCK");
  assert.deepEqual(result.details, [
    { sku_id: "sku-1", available_quantity: 0 },
  ]);
});

test("un fallo de red se informa como estado 0, no como 401", async () => {
  respond = async () => {
    throw new TypeError("Failed to fetch");
  };
  const api = createCheckoutApi(token);
  const result = await api.checkout(body, "key-123");
  assert.equal(result.ok, false);
  assert.equal(result.status, 0);
  assert.match(result.error, /conectar/i);
});

test("la ausencia de sesión se informa como 401", async () => {
  const api = createCheckoutApi(async () => {
    throw new SessionExpiredError();
  });
  const result = await api.listOrders(0);
  assert.equal(result.ok, false);
  assert.equal(result.status, 401);
  assert.match(result.error, /sesión/i);
});

test("el historial solicita la página y el tamaño del contrato", async () => {
  respond = async () => ({ data: [], response: { ok: true, status: 200 } });
  const api = createCheckoutApi(token);
  await api.listOrders(2);
  assert.equal(lastCall.path, "/api/v1/orders");
  assert.deepEqual(lastCall.init.params.query, { page: 2, size: 20 });
});

test("la sincronización de pago llama al endpoint de sync del pedido", async () => {
  respond = async () => ({
    data: { id: "order-9" },
    response: { ok: true, status: 200 },
  });
  const api = createCheckoutApi(token);
  await api.syncOrder("order-9");
  assert.equal(lastCall.path, "/api/v1/orders/{id}/sync");
  assert.deepEqual(lastCall.init.params.path, { id: "order-9" });
});

test("formatMoney refleja los importes nulos como pendientes", () => {
  assert.equal(formatMoney(null, "MXN"), "Por calcular");
  assert.equal(formatMoney(undefined, "MXN"), "Por calcular");
  assert.match(formatMoney("1234.50", "MXN"), /1,234\.50/);
});
