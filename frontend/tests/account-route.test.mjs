import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import test from "node:test";
import ts from "typescript";

const require = createRequire(import.meta.url);
const { createElement, StrictMode } = require("react");

const source = readFileSync(
  new URL("../src/components/account/AccountRoute.tsx", import.meta.url),
  "utf8",
);
const { outputText } = ts.transpileModule(source, {
  compilerOptions: {
    module: ts.ModuleKind.CommonJS,
    jsx: ts.JsxEmit.ReactJSX,
    esModuleInterop: true,
  },
});

const auth = {
  configured: true,
  ready: true,
  authenticated: true,
  login: async () => {},
  logout: async () => {},
  getToken: async () => "token",
};

function MuiButton({ children, onClick }) {
  return createElement("button", { onClick }, children);
}

let api;
const componentModule = { exports: {} };
const loadDependency = (name) => {
  if (name === "@/lib/api/account") return { createAccountApi: () => api };
  if (name === "@/providers/AuthProvider") return { useAuth: () => auth };
  if (name.includes("/EmptyState/")) {
    return {
      EmptyState: ({ title, message, actionLabel, onAction }) =>
        createElement(
          "div",
          null,
          createElement("p", null, title),
          message ? createElement("p", null, message) : null,
          actionLabel
            ? createElement("button", { onClick: onAction }, actionLabel)
            : null,
        ),
    };
  }
  if (name === "./AccountDetails") {
    return {
      AccountDetails: ({ profile }) =>
        createElement("p", null, "Perfil: ", profile.display_name),
    };
  }
  if (name === "@mui/material/Button") return MuiButton;
  return require(name);
};
new Function("require", "module", "exports", outputText)(
  loadDependency,
  componentModule,
  componentModule.exports,
);
const { AccountRoute } = componentModule.exports;

const profile = {
  id: "customer",
  email: "ana@example.com",
  email_verified: true,
  display_name: "Ana",
  created_at: "",
  updated_at: "",
};

function apiStub(overrides = {}) {
  return {
    upsertProfile: async () => ({ ok: true, data: profile }),
    listAddresses: async () => ({ ok: true, data: [] }),
    updateProfile: async () => ({ ok: true, data: profile }),
    createAddress: async () => ({ ok: true, data: null }),
    deleteAddress: async () => ({ ok: true, data: null }),
    ...overrides,
  };
}

const domGlobals = [
  "window",
  "document",
  "navigator",
  "HTMLElement",
  "HTMLFormElement",
  "HTMLInputElement",
  "Element",
  "Node",
  "Event",
  "CustomEvent",
  "FormData",
];
const domMethods = ["getComputedStyle", "requestAnimationFrame", "cancelAnimationFrame"];

async function mount() {
  const { Window } = await import("happy-dom");
  const window = new Window({ url: "http://localhost/account" });
  const saved = new Map();
  const replace = (name, value) => {
    saved.set(name, Object.getOwnPropertyDescriptor(globalThis, name));
    Object.defineProperty(globalThis, name, {
      value,
      configurable: true,
      writable: true,
    });
  };
  for (const name of domGlobals) replace(name, window[name]);
  for (const name of domMethods) replace(name, window[name].bind(window));
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;

  const { act } = require("react");
  const { createRoot } = require("react-dom/client");
  const container = window.document.createElement("div");
  window.document.body.append(container);
  const root = createRoot(container);
  // Strict Mode repite el ciclo setup/cleanup/setup de los efectos en
  // desarrollo: es el escenario que debe soportar la inicialización.
  await act(async () => {
    root.render(createElement(StrictMode, null, createElement(AccountRoute)));
  });

  return {
    container,
    act,
    async teardown() {
      await act(async () => root.unmount());
      container.remove();
      globalThis.IS_REACT_ACT_ENVIRONMENT = undefined;
      for (const [name, descriptor] of saved) {
        if (descriptor) Object.defineProperty(globalThis, name, descriptor);
        else delete globalThis[name];
      }
    },
  };
}

function buttonByText(container, label) {
  return [...container.querySelectorAll("button")].find(
    (button) => button.textContent.trim() === label,
  );
}

test("inicializa la cuenta bajo React Strict Mode y permite reintentar", async () => {
  let failing = true;
  let calls = 0;
  api = apiStub({
    upsertProfile: async () => {
      calls += 1;
      return failing
        ? { ok: false, error: "No se pudo conectar con el servidor.", status: 0 }
        : { ok: true, data: profile };
    },
  });
  const { container, act, teardown } = await mount();
  try {
    assert.ok(
      calls > 1,
      "Strict Mode repite el efecto: la carga debe iniciarse más de una vez",
    );
    assert.match(container.textContent, /No se pudo cargar tu cuenta/);
    assert.doesNotMatch(
      container.textContent,
      /Cargando tu cuenta/,
      "Strict Mode no debe dejar la pantalla bloqueada en la carga",
    );

    failing = false;
    await act(async () => buttonByText(container, "Reintentar").click());
    assert.match(container.textContent, /Perfil: Ana/);
  } finally {
    await teardown();
  }
});

test("una sesión expirada pide volver a iniciar sesión", async () => {
  api = apiStub({
    upsertProfile: async () => ({
      ok: false,
      error: "Tu sesión expiró.",
      status: 401,
    }),
  });
  const { container, teardown } = await mount();
  try {
    assert.match(container.textContent, /Sesión expirada/);
    assert.ok(buttonByText(container, "Iniciar sesión"));
  } finally {
    await teardown();
  }
});
