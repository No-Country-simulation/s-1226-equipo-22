import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import test from "node:test";
import ts from "typescript";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

const require = createRequire(import.meta.url);
const source = readFileSync(new URL("../src/components/account/AccountDetails.tsx", import.meta.url), "utf8");
const { outputText } = ts.transpileModule(source, {
  compilerOptions: {
    module: ts.ModuleKind.CommonJS,
    jsx: ts.JsxEmit.ReactJSX,
    esModuleInterop: true,
  },
});
const componentModule = { exports: {} };
const loadComponentDependency = (name) => {
  if (name.endsWith(".module.css")) return {};
  if (name.includes("/EmptyState/")) {
    return { EmptyState: ({ title, message }) => createElement("p", null, title, ": ", message) };
  }
  return require(name);
};
new Function("require", "module", "exports", outputText)(
  loadComponentDependency, componentModule, componentModule.exports,
);
const { AccountDetails } = componentModule.exports;

const profile = {
  id: "customer", email: "ana@example.com", email_verified: true,
  display_name: "Ana", created_at: "", updated_at: "",
};
const address = {
  id: "address", country: "MX", recipient_name: "Ana", line1: "Calle 1",
  city: "Ciudad de México", state_region: "CDMX", postal_code: "01020",
  phone: "5512345678", created_at: "", updated_at: "",
};
const callbacks = {
  onUpdateProfile: async () => true,
  onCreateAddress: async () => true,
  onDeleteAddress: async () => true,
};

test("presenta las direcciones y solo las acciones documentadas", () => {
  const html = renderToStaticMarkup(createElement(AccountDetails, {
    profile, addresses: [address], ...callbacks,
  }));
  assert.match(html, /Calle 1/);
  assert.match(html, /Agregar nueva dirección/);
  assert.match(html, /Eliminar/);
  assert.doesNotMatch(html, /predeterminada|Editar dirección/i);
});

test("presenta el estado vacío y comunica errores", () => {
  const html = renderToStaticMarkup(createElement(AccountDetails, {
    profile, addresses: [], error: "No se pudo guardar", ...callbacks,
  }));
  assert.match(html, /Sin direcciones/);
  assert.match(html, /role="alert"/);
  assert.match(html, /No se pudo guardar/);
});
