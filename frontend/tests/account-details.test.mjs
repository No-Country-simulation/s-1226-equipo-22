import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import test from "node:test";
import ts from "typescript";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

const require = createRequire(import.meta.url);
const source = readFileSync(
  new URL("../src/components/account/AccountDetails.tsx", import.meta.url),
  "utf8",
);
const { outputText } = ts.transpileModule(source, {
  compilerOptions: {
    module: ts.ModuleKind.CommonJS,
    jsx: ts.JsxEmit.ReactJSX,
    esModuleInterop: true,
  },
});
function TestNextLink({ href, children, ...props }) {
  return createElement("a", { href, ...props }, children);
}
const componentModule = { exports: {} };
const loadComponentDependency = (name) => {
  if (name.endsWith(".module.css")) return {};
  if (name === "next/link") return TestNextLink;
  if (name.includes("/EmptyState/")) {
    return {
      EmptyState: ({ title, message }) =>
        createElement("p", null, title, ": ", message),
    };
  }
  return require(name);
};
new Function("require", "module", "exports", outputText)(
  loadComponentDependency,
  componentModule,
  componentModule.exports,
);
const { AccountDetails } = componentModule.exports;

const profile = {
  id: "customer",
  email: "ana@example.com",
  email_verified: true,
  display_name: "Ana",
  created_at: "",
  updated_at: "",
};
const address = {
  id: "address",
  country: "MX",
  recipient_name: "Ana",
  line1: "Calle 1",
  city: "Ciudad de México",
  state_region: "CDMX",
  postal_code: "01020",
  phone: "5512345678",
  created_at: "",
  updated_at: "",
};
const callbacks = {
  onUpdateProfile: async () => true,
  onCreateAddress: async () => true,
  onDeleteAddress: async () => true,
};

test("presenta las direcciones y solo las acciones documentadas", () => {
  const html = renderToStaticMarkup(
    createElement(AccountDetails, { profile, addresses: [address], ...callbacks }),
  );
  assert.match(html, /Calle 1/);
  assert.match(html, /Agregar nueva dirección/);
  assert.match(html, /Ver historial de pedidos/);
  assert.match(html, /Eliminar/);
  assert.doesNotMatch(html, /predeterminada|Editar dirección/i);
});

test("presenta el estado vacío y comunica errores", () => {
  const html = renderToStaticMarkup(
    createElement(AccountDetails, {
      profile,
      addresses: [],
      error: "No se pudo guardar",
      ...callbacks,
    }),
  );
  assert.match(html, /Sin direcciones/);
  assert.match(html, /role="alert"/);
  assert.match(html, /No se pudo guardar/);
});

// Monta el componente sobre un DOM de happy-dom y devuelve utilidades para
// disparar interacciones reales (clics, envíos de formulario) y observar los
// callbacks que recibe el contenedor.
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

async function mount(props) {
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
  await act(async () => {
    root.render(createElement(AccountDetails, props));
  });

  return {
    window,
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

test("agrega una dirección: valida el teléfono y envía los datos al callback", async () => {
  const calls = [];
  const { window, container, act, teardown } = await mount({
    profile,
    addresses: [],
    onUpdateProfile: async () => true,
    onCreateAddress: async (value) => {
      calls.push(value);
      return true;
    },
    onDeleteAddress: async () => true,
  });
  try {
    const add = buttonByText(container, "+ Agregar nueva dirección");
    assert.ok(add, "debe existir el botón para agregar una dirección");
    await act(async () => add.click());

    const form = container.querySelector("form");
    assert.ok(form, "debe aparecer el formulario de dirección");
    assert.equal(
      form.querySelector('input[name="phone"]').getAttribute("maxlength"),
      "30",
      "el teléfono debe limitarse a 30 caracteres (contrato OpenAPI)",
    );

    const values = {
      recipient_name: "Ana",
      line1: "Calle 1",
      line2: "",
      city: "Ciudad de México",
      state_region: "CDMX",
      postal_code: "01020",
      phone: "5512345678",
    };
    for (const [name, value] of Object.entries(values)) {
      form.querySelector(`input[name="${name}"]`).value = value;
    }
    await act(async () => {
      form.dispatchEvent(
        new window.Event("submit", { bubbles: true, cancelable: true }),
      );
    });

    assert.deepEqual(calls, [{ ...values, country: "MX" }]);
    assert.equal(
      container.querySelector("form"),
      null,
      "el formulario se cierra tras guardar",
    );
  } finally {
    await teardown();
  }
});

test("actualiza el nombre visible mediante onUpdateProfile", async () => {
  const calls = [];
  const { window, container, act, teardown } = await mount({
    profile,
    addresses: [address],
    onUpdateProfile: async (value) => {
      calls.push(value);
      return true;
    },
    onCreateAddress: async () => true,
    onDeleteAddress: async () => true,
  });
  try {
    await act(async () => buttonByText(container, "Datos de cuenta").click());
    const form = container.querySelector("form");
    assert.ok(form, "debe aparecer el formulario de perfil");
    form.querySelector('input[name="display_name"]').value = "Ana María";
    await act(async () => {
      form.dispatchEvent(
        new window.Event("submit", { bubbles: true, cancelable: true }),
      );
    });
    assert.deepEqual(calls, [{ display_name: "Ana María" }]);
  } finally {
    await teardown();
  }
});

test("elimina una dirección solo tras confirmar", async () => {
  const calls = [];
  const { container, act, teardown } = await mount({
    profile,
    addresses: [address],
    onUpdateProfile: async () => true,
    onCreateAddress: async () => true,
    onDeleteAddress: async (id) => {
      calls.push(id);
      return true;
    },
  });
  try {
    await act(async () => buttonByText(container, "Eliminar").click());
    const confirm = buttonByText(container, "Confirmar eliminación");
    assert.ok(confirm, "debe pedir confirmación antes de eliminar");
    assert.deepEqual(calls, [], "no elimina hasta confirmar");
    await act(async () => confirm.click());
    assert.deepEqual(calls, [address.id]);
  } finally {
    await teardown();
  }
});
