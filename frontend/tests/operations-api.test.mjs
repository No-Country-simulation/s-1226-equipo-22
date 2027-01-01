import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import ts from "typescript";

class SessionExpiredError extends Error {}
let calls = [];
let result;
const request = async (path, options) => {
  calls.push({ path, options });
  return result;
};
const source = readFileSync(new URL("../src/lib/api/operations.ts", import.meta.url), "utf8");
const compiled = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS },
}).outputText;
const compiledModule = { exports: {} };
const dependency = (name) => {
  if (name === "./session") return { SessionExpiredError };
  if (name === "./authed-client") return { createAuthedClient: () => ({ GET: request, PATCH: request }) };
  throw new Error(`Unexpected dependency: ${name}`);
};
new Function("require", "module", "exports", compiled)(dependency, compiledModule, compiledModule.exports);
const api = compiledModule.exports.createOperationsApi(async () => "test");

test("consulta las colas y los pedidos mediante las rutas protegidas sin caché", async () => {
  calls = [];
  result = { data: [], response: { ok: true, status: 200 } };
  await api.brandOrders();
  await api.certifications();
  await api.support();
  assert.deepEqual(calls.map(c => c.path), [
    "/api/v1/brand/orders", "/api/v1/admin/certifications", "/api/v1/admin/support-requests",
  ]);
  assert.ok(calls.every(c => c.options.cache === "no-store"));
});

test("envía decisiones y claves de cierre al contrato correspondiente", async () => {
  calls = [];
  result = { data: { status: "CLOSED" }, response: { ok: true, status: 200 } };
  await api.updateShipment("shipment", "SHIPPED", "tracking");
  await api.review("cert", { decision: "REJECT", reason: "ILLEGIBLE" });
  await api.close("request", { response: "Respuesta", idempotency_key: "stable" });
  assert.deepEqual(calls[0].options.body, { status: "SHIPPED", tracking_code: "tracking" });
  assert.equal(calls[1].options.body.reason, "ILLEGIBLE");
  assert.equal(calls[2].options.body.idempotency_key, "stable");
});

test("conserva la denegación del servidor", async () => {
  result = { error: { error: { message: "Access is denied." } }, response: { ok: false, status: 403 } };
  assert.deepEqual(await api.support(), { ok: false, status: 403, error: "Access is denied." });
});
