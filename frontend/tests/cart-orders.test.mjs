import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import test, { beforeEach } from "node:test";
import ts from "typescript";
import { createElement } from "react";

const require = createRequire(import.meta.url);

// Estado mutable que las pruebas redefinen antes de montar cada componente.
let ordersResult;
let quoteResult;
let addressesResult;
let createAddressResult;
let checkoutResult;
let checkoutCalls;
let cart;
let quantityCalls;
let clearCalls;
let authState;

// Stubs compartidos del entorno del navegador simulado.
const TestNextLink = ({ href, children, ...props }) =>
  createElement("a", { href, ...props }, children);
const noop = async () => {};
const defaultAuth = {
  configured: true,
  ready: true,
  authenticated: true,
  login: noop,
  logout: noop,
  getToken: async () => "token",
};
const useAuth = () => authState;
const createCheckoutApi = () => ({
  quote: async () => quoteResult,
  listOrders: async () => ordersResult,
  listAddresses: async () => addressesResult,
  createAddress: async () => createAddressResult,
  checkout: async (body, key) => {
    checkoutCalls.push({ body, key });
    return checkoutResult;
  },
  syncOrder: async () => checkoutResult,
});
const formatMoney = (value, currency) =>
  value == null ? "Por calcular" : `${value} ${currency}`;
const livePrices = async () => [];
const useDemoCart = () => cart;

const loadDependency = (name) => {
  if (name.endsWith(".module.css")) return {};
  if (name === "next/link") return TestNextLink;
  if (name === "next/navigation") return { useRouter: () => ({ push: noop }) };
  if (name === "@/providers/AuthProvider") return { useAuth };
  if (name === "@/lib/api/checkout") return { createCheckoutApi, formatMoney };
  if (name === "@/lib/catalog") return { livePrices };
  if (name === "@/components/cart/DemoCart") return { useDemoCart };
  if (name === "@/components/ProductImage/ProductImage")
    return { ProductImage: () => createElement("span") };
  return require(name);
};

function loadComponent(relativePath) {
  const source = readFileSync(new URL(relativePath, import.meta.url), "utf8");
  const { outputText } = ts.transpileModule(source, {
    compilerOptions: {
      module: ts.ModuleKind.CommonJS,
      jsx: ts.JsxEmit.ReactJSX,
      esModuleInterop: true,
    },
  });
  const componentModule = { exports: {} };
  new Function("require", "module", "exports", outputText)(
    loadDependency,
    componentModule,
    componentModule.exports,
  );
  return componentModule.exports.default;
}

const OrdersPage = loadComponent("../src/app/account/orders/page.tsx");
const CartPage = loadComponent("../src/app/cart/page.tsx");
const CheckoutPage = loadComponent("../src/app/checkout/page.tsx");

// Reproduce el arnés de account-details.test.mjs: monta el componente sobre un
// DOM de happy-dom y permite observar las interacciones reales.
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

async function mount(Component, props, options = {}) {
  const { Window } = await import("happy-dom");
  const window = new Window({ url: "http://localhost/" });
  if (options.location) {
    // Sustituye la navegación real por un espía al probar la redirección al
    // proveedor de pago.
    Object.defineProperty(window, "location", {
      configurable: true,
      value: options.location,
    });
  }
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
    root.render(createElement(Component, props));
  });
  // Deja resolver las promesas encadenadas de los efectos (carga de datos).
  for (let round = 0; round < 5; round += 1)
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 0));
    });

  return {
    container,
    act,
    window,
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

const order = {
  id: "order-1",
  order_number: "ECO-000123",
  status: "PENDING_PAYMENT",
  currency: "MXN",
  created_at: "2026-12-16T18:05:00Z",
  items: [
    {
      sku_id: "sku-a",
      name: "Botella reutilizable",
      quantity: 2,
      unit_price: "399.00",
      line_total: "798.00",
    },
  ],
  totals: { items: "798.00", shipping: "80.00", total: "878.00" },
  impact_summary: {
    footprint_kg_co2e: "0.28",
    avoided_vs_baseline_kg_co2e: null,
    method_note: "Estimación",
    factor_set_version: "2026.1",
  },
  fulfillments: [],
};

const address = {
  id: "addr-1",
  country: "MX",
  recipient_name: "Ana",
  line1: "Calle 1",
  city: "Ciudad de México",
  state_region: "CDMX",
  postal_code: "01020",
  phone: "5512345678",
};

test("historial: el error no muestra el estado vacío", async () => {
  ordersResult = { ok: false, error: "No se pudo cargar el historial", status: 500 };
  const { container, teardown } = await mount(OrdersPage, {});
  try {
    const text = container.textContent;
    assert.match(text, /No se pudo cargar el historial/);
    assert.doesNotMatch(
      text,
      /Aún no tienes pedidos/,
      "un fallo de la API no debe mostrarse como un historial vacío",
    );
  } finally {
    await teardown();
  }
});

test("historial: una consulta correcta y vacía sí muestra el estado vacío", async () => {
  ordersResult = { ok: true, data: [] };
  const { container, teardown } = await mount(OrdersPage, {});
  try {
    assert.match(container.textContent, /Aún no tienes pedidos/);
    assert.doesNotMatch(container.textContent, /No se pudo cargar/);
  } finally {
    await teardown();
  }
});

test("historial: una consulta correcta lista los pedidos", async () => {
  ordersResult = { ok: true, data: [order] };
  const { container, teardown } = await mount(OrdersPage, {});
  try {
    const text = container.textContent;
    assert.match(text, /ECO-000123/);
    assert.match(text, /Pendiente de pago/);
    assert.doesNotMatch(text, /Aún no tienes pedidos/);
  } finally {
    await teardown();
  }
});

test("historial: sin sesión pide iniciar sesión y no consulta la API", async () => {
  authState = { ...defaultAuth, authenticated: false };
  ordersResult = { ok: true, data: [order] };
  const { container, teardown } = await mount(OrdersPage, {});
  try {
    assert.match(container.textContent, /Inicia sesión para ver tus pedidos/);
    assert.doesNotMatch(container.textContent, /ECO-000123/);
  } finally {
    await teardown();
  }
});

const lines = [
  {
    product: {
      id: "p-a",
      skuId: "sku-a",
      name: "Botella reutilizable",
      brand: "EcoMarca",
      category: "hogar",
      price: 399,
      currency: "MXN",
      image: null,
      filePath: null,
    },
    quantity: 2,
  },
  {
    product: {
      id: "p-b",
      skuId: "sku-b",
      name: "Tenis sostenibles",
      brand: "GreenLife",
      category: "fashion",
      price: 249,
      currency: "MXN",
      image: null,
      filePath: null,
    },
    quantity: 1,
  },
];

function buildCart() {
  quantityCalls = [];
  clearCalls = [];
  return {
    lines,
    count: 3,
    add: () => {},
    setQuantity: (skuId, quantity) => quantityCalls.push([skuId, quantity]),
    remove: () => {},
    clear: () => clearCalls.push("clear"),
  };
}

const quoteData = {
  country: "MX",
  currency: "MXN",
  items: [
    { sku_id: "sku-a", quantity: 2, unit_price: "399.00", line_total: "798.00", available_quantity: 8 },
    { sku_id: "sku-b", quantity: 1, unit_price: "249.00", line_total: "249.00", available_quantity: 5 },
  ],
  totals: { items: "1047.00", shipping: null, total: null },
  impact_summary: {
    footprint_kg_co2e: "1.34",
    avoided_vs_baseline_kg_co2e: null,
    method_note: "Estimación del Backend",
    factor_set_version: "2026.1",
  },
  shipping_pending: true,
};

// Cotización ya resuelta (con envío y total) para el flujo de pago.
const resolvedQuote = {
  ...quoteData,
  totals: { items: "1047.00", shipping: "99.00", total: "1146.00" },
  shipping_pending: false,
};

const checkoutOrder = {
  ...order,
  payment: { redirect_url: "https://www.mercadopago.com.mx/checkout" },
};

beforeEach(() => {
  authState = { ...defaultAuth };
  ordersResult = { ok: true, data: [] };
  quoteResult = { ok: true, data: quoteData };
  addressesResult = { ok: true, data: [address] };
  createAddressResult = { ok: true, data: address };
  checkoutResult = { ok: true, data: checkoutOrder };
  checkoutCalls = [];
  cart = buildCart();
});

test("carrito: la huella agregada se muestra una sola vez", async () => {
  const { container, teardown } = await mount(CartPage, {});
  try {
    const text = container.textContent;
    const occurrences = text.split("1.34").length - 1;
    assert.equal(
      occurrences,
      1,
      "la huella total no debe repetirse por cada producto del carrito",
    );
  } finally {
    await teardown();
  }
});

test("carrito: los controles de cantidad ajustan una unidad con −/+", async () => {
  const { container, act, teardown } = await mount(CartPage, {});
  try {
    const decrease = container.querySelector(
      'button[aria-label="Reducir cantidad de Botella reutilizable"]',
    );
    const increase = container.querySelector(
      'button[aria-label="Aumentar cantidad de Botella reutilizable"]',
    );
    assert.ok(decrease, "debe existir el control para reducir la cantidad");
    assert.ok(increase, "debe existir el control para aumentar la cantidad");
    await act(async () => decrease.click());
    assert.deepEqual(quantityCalls, [["sku-a", 1]]);
    assert.equal(
      container.querySelector("select"),
      null,
      "la cantidad ya no se controla con un <select>",
    );
  } finally {
    await teardown();
  }
});

function findButton(container, pattern) {
  return [...container.querySelectorAll("button")].find((button) =>
    pattern.test(button.textContent ?? ""),
  );
}

async function flush(act) {
  await act(async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
  });
}

test("checkout: sin sesión no permite pagar y solo ofrece iniciar sesión", async () => {
  authState = { ...defaultAuth, authenticated: false };
  const { container, teardown } = await mount(CheckoutPage, {});
  try {
    assert.match(container.textContent, /Inicia sesión para continuar/);
    assert.equal(
      findButton(container, /al pago/),
      undefined,
      "sin sesión no debe existir el botón de pago",
    );
  } finally {
    await teardown();
  }
});

test("checkout: el pago queda bloqueado hasta aceptar los términos", async () => {
  quoteResult = { ok: true, data: resolvedQuote };
  const { container, act, teardown } = await mount(CheckoutPage, {});
  try {
    const terms = container.querySelector('input[type="checkbox"]');
    assert.ok(terms, "debe existir la casilla de términos y aviso de privacidad");
    assert.match(
      container.textContent,
      /Términos de uso y el Aviso de privacidad/,
    );
    const payButton = findButton(container, /Continuar al pago/);
    assert.ok(payButton, "debe existir el botón de pago");
    assert.equal(payButton.disabled, true, "sin aceptar términos no se puede pagar");
    await act(async () => terms.click());
    assert.equal(
      findButton(container, /Continuar al pago/).disabled,
      false,
      "al aceptar los términos se habilita el pago",
    );
  } finally {
    await teardown();
  }
});

test("checkout: al crear el pedido limpia el carrito y redirige a Mercado Pago", async () => {
  quoteResult = { ok: true, data: resolvedQuote };
  const navigations = [];
  const { container, act, window, teardown } = await mount(CheckoutPage, {}, {
    location: {
      href: "http://localhost/checkout",
      assign: (url) => navigations.push(url),
    },
  });
  try {
    await act(async () => container.querySelector('input[type="checkbox"]').click());
    await flush(act);
    await act(async () => findButton(container, /Continuar al pago/).click());
    await flush(act);
    assert.equal(clearCalls.length, 1, "el carrito debe vaciarse tras el 201");
    assert.deepEqual(navigations, ["https://www.mercadopago.com.mx/checkout"]);
    assert.equal(
      window.sessionStorage.getItem("ecoshop.checkout.idempotency"),
      null,
      "la clave idempotente se descarta tras un pedido creado",
    );
    assert.equal(checkoutCalls.length, 1);
    assert.equal(checkoutCalls[0].body.shipping_address_id, "addr-1");
    assert.ok(checkoutCalls[0].key, "debe enviarse una Idempotency-Key");
  } finally {
    await teardown();
  }
});

test("checkout: un error de red reintenta con la misma clave idempotente", async () => {
  quoteResult = { ok: true, data: resolvedQuote };
  checkoutResult = { ok: false, error: "No se pudo conectar", status: 0 };
  const { container, act, teardown } = await mount(CheckoutPage, {});
  try {
    await act(async () => container.querySelector('input[type="checkbox"]').click());
    await flush(act);
    await act(async () => findButton(container, /Continuar al pago/).click());
    await flush(act);
    await act(async () => findButton(container, /Continuar al pago/).click());
    await flush(act);
    assert.equal(checkoutCalls.length, 2);
    assert.equal(
      checkoutCalls[0].key,
      checkoutCalls[1].key,
      "reintentar el mismo cuerpo debe reutilizar la clave idempotente",
    );
    assert.equal(clearCalls.length, 0, "un fallo no debe vaciar el carrito");
  } finally {
    await teardown();
  }
});

test("checkout: PRICE_CHANGED exige reconfirmar y usa una clave idempotente nueva", async () => {
  quoteResult = { ok: true, data: resolvedQuote };
  checkoutResult = { ok: false, error: "No se pudo conectar", status: 0 };
  const navigations = [];
  const { container, act, window, teardown } = await mount(CheckoutPage, {}, {
    location: {
      href: "http://localhost/checkout",
      assign: (url) => navigations.push(url),
    },
  });
  try {
    await act(async () => container.querySelector('input[type="checkbox"]').click());
    await flush(act);
    await act(async () => findButton(container, /Continuar al pago/).click());
    await flush(act);
    const initialKey = checkoutCalls[0].key;

    checkoutResult = {
      ok: false,
      code: "PRICE_CHANGED",
      error: "Los importes cambiaron",
      status: 409,
    };
    await act(async () => findButton(container, /Continuar al pago/).click());
    await flush(act);
    assert.ok(
      findButton(container, /Confirmar nuevos importes/),
      "ante PRICE_CHANGED debe exigirse una confirmación explícita",
    );
    assert.equal(clearCalls.length, 0, "un cambio de precio no debe vaciar el carrito");
    assert.equal(
      checkoutCalls[1].key,
      initialKey,
      "mientras el cuerpo no cambie se reutiliza la clave idempotente",
    );
    assert.equal(
      window.sessionStorage.getItem("ecoshop.checkout.idempotency"),
      null,
      "tras el cambio de importes se descarta la clave para forzar una nueva",
    );

    checkoutResult = { ok: true, data: checkoutOrder };
    await act(async () =>
      findButton(container, /Confirmar nuevos importes/).click(),
    );
    await flush(act);
    assert.equal(checkoutCalls.length, 3);
    assert.notEqual(
      checkoutCalls[2].key,
      initialKey,
      "tras reconfirmar debe usarse una clave idempotente nueva",
    );
    assert.equal(clearCalls.length, 1, "el pedido reconfirmado sí vacía el carrito");
    assert.deepEqual(navigations, ["https://www.mercadopago.com.mx/checkout"]);
  } finally {
    await teardown();
  }
});

test("checkout: INSUFFICIENT_STOCK ofrece revisar la disponibilidad sin vaciar el carrito", async () => {
  quoteResult = { ok: true, data: resolvedQuote };
  checkoutResult = {
    ok: false,
    code: "INSUFFICIENT_STOCK",
    error: "Ya no hay unidades suficientes",
    status: 409,
  };
  const { container, act, teardown } = await mount(CheckoutPage, {});
  try {
    await act(async () => container.querySelector('input[type="checkbox"]').click());
    await flush(act);
    await act(async () => findButton(container, /Continuar al pago/).click());
    await flush(act);
    assert.match(container.textContent, /Ya no hay unidades suficientes/);
    assert.ok(
      findButton(container, /disponibilidad/),
      "debe ofrecerse volver a consultar la disponibilidad",
    );
    assert.equal(clearCalls.length, 0);
  } finally {
    await teardown();
  }
});
