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
  new URL("../src/lib/api/account.ts", import.meta.url),
  "utf8",
);
const { outputText } = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, esModuleInterop: true },
});

// Sustituye al cliente real. `getToken` se resuelve antes de cada solicitud,
// igual que el middleware `Bearer` de authed-client.ts.
let respond = async () => ({
  data: undefined,
  response: { ok: false, status: 500 },
});
const createAuthedClient = (getToken) => {
  const request = async () => {
    await getToken();
    return respond();
  };
  return {
    POST: request,
    PATCH: request,
    GET: request,
    DELETE: request,
  };
};

const componentModule = { exports: {} };
const loadDependency = (name) => {
  if (name === "./session") return { SessionExpiredError };
  if (name === "./authed-client") return { createAuthedClient };
  return require(name);
};
new Function("require", "module", "exports", outputText)(
  loadDependency,
  componentModule,
  componentModule.exports,
);
const { createAccountApi } = componentModule.exports;

const profile = { id: "customer", email: "ana@example.com" };

test("propaga la respuesta exitosa del contrato", async () => {
  respond = async () => ({
    data: profile,
    response: { ok: true, status: 200 },
  });
  const api = createAccountApi(async () => "token");
  assert.deepEqual(await api.upsertProfile(), { ok: true, data: profile });
});

test("un fallo de red no se informa como sesión expirada", async () => {
  respond = async () => {
    throw new TypeError("Failed to fetch");
  };
  const api = createAccountApi(async () => "token");
  const result = await api.upsertProfile();
  assert.equal(result.ok, false);
  assert.notEqual(result.status, 401, "un fallo de red no es un 401");
  assert.match(result.error, /conectar/i);
});

test("un fallo al obtener el token que no es de sesión no es un 401", async () => {
  const api = createAccountApi(async () => {
    throw new Error("Timeout");
  });
  const result = await api.listAddresses();
  assert.equal(result.ok, false);
  assert.notEqual(result.status, 401);
  assert.match(result.error, /conectar/i);
});

test("la ausencia de sesión se informa como 401", async () => {
  const api = createAccountApi(async () => {
    throw new SessionExpiredError();
  });
  const result = await api.listAddresses();
  assert.equal(result.ok, false);
  assert.equal(result.status, 401);
  assert.match(result.error, /sesión/i);
});

test("un 401 del servidor conserva su estado y su mensaje", async () => {
  respond = async () => ({
    error: { error: { message: "Token inválido" } },
    response: { ok: false, status: 401 },
  });
  const api = createAccountApi(async () => "token");
  const result = await api.upsertProfile();
  assert.equal(result.ok, false);
  assert.equal(result.status, 401);
  assert.equal(result.error, "Token inválido");
});
