import fs from "node:fs";
import path from "node:path";
import http from "node:http";
import { createRequire } from "node:module";
import { chromium } from "@playwright/test";
import assert from "node:assert/strict";

const axe = createRequire(import.meta.url).resolve("axe-core/axe.min.js");
const { entries: infoEntries } = JSON.parse(
  fs.readFileSync(new URL("../src/data/demo-content.json", import.meta.url), "utf8"),
);
const root = path.resolve("out");
const types = {
  ".js": "text/javascript",
  ".css": "text/css",
  ".html": "text/html",
  ".woff2": "font/woff2",
  ".webp": "image/webp",
  ".txt": "text/plain",
};
const server = http.createServer((request, response) => {
  const pathname = new URL(request.url, "http://localhost").pathname;
  const file = path.resolve(
    root,
    "." + (pathname === "/" ? "/index.html" : pathname),
  );
  const resolved = path.extname(file) ? file : file + ".html";
  if (
    !resolved.startsWith(root + path.sep) ||
    !fs.statSync(resolved, { throwIfNoEntry: false })?.isFile()
  ) {
    response.writeHead(404);
    return response.end();
  }
  response.setHeader(
    "Content-Type",
    types[path.extname(resolved)] || "application/octet-stream",
  );
  fs.createReadStream(resolved).pipe(response);
});

server.listen(0, "127.0.0.1", async () => {
  let browser;
  try {
    browser = await chromium.launch({
      channel: process.env.BROWSER_CHANNEL,
      headless: true,
    });
    const base = "http://127.0.0.1:" + server.address().port;
    for (const colorScheme of ["light", "dark"]) {
    for (const width of [320, 768, 1024, 1200]) {
        const page = await browser.newPage({
          colorScheme,
          viewport: { width, height: 800 },
          reducedMotion: "reduce",
        });
        const errors = [];
        page.on("pageerror", (error) => errors.push(error.message));
        const products = [
          { id: "bottle-product", slug: "botella-reutilizable", name: "Botella reutilizable", brand: { slug: "ecomarca", name: "EcoMarca" }, category: { slug: "hogar", name: "Hogar" }, images: [], skus: [{ id: "sku-bottle" }], impact: { footprint_kg_co2e: "0.28", quality: "ESTIMATED", level: "LOW_IMPACT" } },
          { id: "shirt-product", slug: "camiseta-algodon", name: "Camiseta de algodón", brand: { slug: "ecomoda", name: "EcoModa" }, category: { slug: "fashion", name: "Moda sostenible" }, images: [], skus: [{ id: "sku-shirt" }], impact: { footprint_kg_co2e: "0.42", quality: "ESTIMATED", level: "MEDIUM_IMPACT" } },
        ];
        const detail = {
          ...products[1],
          description: "Camiseta fabricada con algodón orgánico.",
          images: [
            { file_path: "/products/shirt/front.webp", alt: "Camiseta de frente" },
            { file_path: "/products/shirt/back.webp", alt: "Camiseta de espalda" },
          ],
          skus: [
            { id: "sku-detail", attributes: { color: "Verde" } },
            { id: "sku-detail-blue", attributes: { color: "Azul" } },
          ],
          materials: [{ name: "Algodón orgánico", mass_kg: "0.2", is_packaging: false }],
          origin_country: "MX",
          transport_mode: "ROAD",
          certifications: [
            { type: "FAIR_TRADE", issuer: "Sello vigente", valid_until: "2099-12-31" },
            { type: "EXPIRED", issuer: "Sello vencido", valid_until: "2000-01-01" },
          ],
        };
        const alternative = { ...products[0], id: "alternative-product", slug: "botella-alternativa", name: "Botella alternativa", skus: [{ id: "sku-alternative" }] };
        const priceRequests = [];
        const requestedPages = [];
        let agentReplyIndex = 0;
        const agentRequestBodies = [];
        let failNextPriceRequest = false;
        let failNextHomeProductsRequest = false;
        const environmentalCases = {
          "sin-huella": { impact: null, materials: [] },
          declarada: { impact: { footprint_kg_co2e: "1.20", quality: "DECLARED", level: "UNRATED" }, materials: [] },
          "sin-linea-base": { impact: { footprint_kg_co2e: "1.20", quality: "ESTIMATED", level: "UNRATED", category_baseline_kg_co2e: null, avoided_vs_baseline_kg_co2e: null }, materials: [] },
          "ahorro-cero": { impact: { footprint_kg_co2e: "1.20", quality: "ESTIMATED", level: "LOW_IMPACT", category_baseline_kg_co2e: "1.20", avoided_vs_baseline_kg_co2e: "0.00" }, materials: [] },
          "ahorro-negativo": { impact: { footprint_kg_co2e: "1.50", quality: "ESTIMATED", level: "HIGH_IMPACT", category_baseline_kg_co2e: "1.20", avoided_vs_baseline_kg_co2e: "-0.30" }, materials: [] },
          "ahorro-positivo": { impact: { footprint_kg_co2e: "0.90", quality: "ESTIMATED", level: "LOW_IMPACT", category_baseline_kg_co2e: "1.20", avoided_vs_baseline_kg_co2e: "0.30" }, materials: [] },
          "ahorro-positivo-sin-base": { impact: { footprint_kg_co2e: "0.90", quality: "ESTIMATED", level: "LOW_IMPACT", category_baseline_kg_co2e: null, avoided_vs_baseline_kg_co2e: "0.30" }, materials: [] },
          neutral: { impact: { footprint_kg_co2e: "1.20", quality: "VERIFIED", level: "NEUTRAL" }, materials: [] },
          incompleto: { impact: { footprint_kg_co2e: "1.20", quality: "ESTIMATED", level: "UNRATED" }, materials: [] },
        };
        await page.route("**/api/v1/catalog/**", async (route) => {
          const url = new URL(route.request().url());
          const pathname = url.pathname;
          if (pathname.endsWith("/filters")) return route.fulfill({ json: { categories: [{ slug: "fashion", name: "Moda sostenible" }], materials: ["COTTON"], origins: ["MX"], brands: [{ slug: "ecomarca", name: "EcoMarca" }], impact_levels: ["LOW_IMPACT"] } });
          if (pathname.endsWith("/prices")) {
            const ids = url.searchParams.get("ids")?.split(",") ?? [];
            priceRequests.push(ids);
            if (failNextPriceRequest) {
              failNextPriceRequest = false;
              return route.fulfill({ status: 503, json: { error: { code: "SERVICE_UNAVAILABLE", message: "No disponible" } } });
            }
            return route.fulfill({ json: ids.map((sku_id) => ({ sku_id, price: { amount: sku_id === "sku-detail-blue" ? "249.00" : "399.00", currency: "MXN" }, available_quantity: sku_id === "sku-detail" ? 0 : 4, in_stock: sku_id !== "sku-detail" })) });
          }
          const alternativesMatch = pathname.match(/\/catalog\/products\/([^/]+)\/alternatives$/);
          if (alternativesMatch) {
            if (alternativesMatch[1] === "sin-alternativas") return route.fulfill({ status: 503, json: { error: { code: "SERVICE_UNAVAILABLE", message: "No disponible" } } });
            return route.fulfill({ json: [alternative] });
          }
          const detailMatch = pathname.match(/\/catalog\/products\/([^/]+)$/);
          if (detailMatch) return route.fulfill({ json: { ...detail, ...environmentalCases[detailMatch[1]], slug: detailMatch[1] } });
          if (pathname.endsWith("/products")) {
            if (failNextHomeProductsRequest && url.searchParams.get("page_size") === "4") {
              failNextHomeProductsRequest = false;
              return route.fulfill({ status: 503, json: { error: { code: "SERVICE_UNAVAILABLE", message: "No disponible" } } });
            }
            let items = products;
            requestedPages.push(url.searchParams.get("page") ?? "0");
            if (url.searchParams.get("category")) items = items.filter((item) => item.category.slug === url.searchParams.get("category"));
            if (url.searchParams.get("brand")) items = items.filter((item) => item.brand.slug === url.searchParams.get("brand"));
            if (url.searchParams.get("q") === "inexistente") items = [];
            return route.fulfill({ json: { items, page: Number(url.searchParams.get("page") ?? 0), page_size: 24, total: url.searchParams.get("q") === "paginacion" ? 25 : items.length } });
          }
          return route.fulfill({ status: 404, json: { error: { code: "NOT_FOUND", message: "No encontrado" } } });
        });
        await page.route("**/api/v1/agent/chat", async (route) => {
          const replies = [
            { status: "ANSWERED", answer: "La huella mostrada es una estimación." },
            { status: "NEEDS_HUMAN", answer: "Puedo orientarte con el equipo." },
            { status: "FALLBACK", answer: "No encontré información suficiente." },
          ];
          const requestBody = route.request().postDataJSON();
          agentRequestBodies.push(requestBody);
          if (agentReplyIndex === 0 || agentReplyIndex === 2) {
            agentReplyIndex += 1;
            return route.fulfill({ status: 403, json: { error: { code: "CAPTCHA_FAILED", message: "No se pudo verificar el captcha." } } });
          }
          if (agentReplyIndex === 5) {
            agentReplyIndex += 1;
            return route.fulfill({ status: 429, json: { error: { code: "RATE_LIMITED", message: "Límite alcanzado" } } });
          }
          const replyIndex = agentReplyIndex === 1 ? 0 : agentReplyIndex === 3 ? 1 : 2;
          const reply = replies[replyIndex];
          agentReplyIndex += 1;
          return route.fulfill({
            json: {
              session_token: "test-signed-session",
              status: reply.status,
              answer: reply.answer,
              escalation_reasons: reply.status === "ANSWERED" ? [] : ["NO_CONTEXT_FOUND"],
              handoff: { offered: reply.status !== "ANSWERED" },
              sources: [],
            },
          });
        });
        await page.route("**/api/v1/checkout/quote", async (route) => {
          const request = route.request().postDataJSON();
          const items = request.lines.map((line) => ({ ...line, unit_price: "399.00", line_total: (399 * line.quantity).toFixed(2), available_quantity: 8 }));
          return route.fulfill({ json: { country: "MX", currency: "MXN", items, totals: { items: items.reduce((sum, item) => sum + Number(item.line_total), 0).toFixed(2), shipping: null, total: null }, impact_summary: { footprint_kg_co2e: "0.28", avoided_vs_baseline_kg_co2e: null, method_note: "Estimación del Backend", factor_set_version: "2026.1" }, shipping_pending: true } });
        });
        await page.route("https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit", (route) =>
          route.fulfill({
            contentType: "application/javascript",
            body: "window.__turnstileRenderCount=0;window.__turnstileResetCount=0;window.turnstile={render:function(target,options){window.__turnstileOptions=options;window.__turnstileRenderCount+=1;return 'test-widget-'+window.__turnstileRenderCount},reset:function(){window.__turnstileResetCount+=1},remove:function(){}};",
          }),
        );
        page.setDefaultTimeout(15000);
        const audit = async () => {
          await page.waitForFunction(() => document.title.trim().length > 0);
          await page.addScriptTag({ path: axe });
          const result = await page.evaluate(async (expectedWidth) => ({
            scrollWidth: document.documentElement.scrollWidth,
            overflow: [...document.body.querySelectorAll("*")].filter((element) => element.getBoundingClientRect().right > expectedWidth + 1).map((element) => ({ tag: element.tagName, className: typeof element.className === "string" ? element.className : "", text: element.textContent?.trim().slice(0, 50), right: Math.round(element.getBoundingClientRect().right), width: Math.round(element.getBoundingClientRect().width) })).slice(0, 8),
            violations: (
              await axe.run({
                runOnly: {
                  type: "tag",
                  values: ["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"],
                },
              })
            ).violations.map((v) => ({
              id: v.id,
              targets: v.nodes.map((node) => node.target),
            })),
          }), width);
          assert.equal(result.scrollWidth, width, JSON.stringify(result.overflow));
          assert.deepEqual(result.violations, []);
        };
        await page.goto(base + "/");
        await page.getByRole("link", { name: /Abrir carrito/ }).waitFor();
        await page.getByRole("heading", { name: /Compra mejor/ }).waitFor();
        await audit();
        await page.keyboard.press("Tab");
        assert.equal(
          await page.evaluate(
            () => getComputedStyle(document.activeElement).outlineStyle,
          ),
          "solid",
        );
        const agentLauncher = page.getByRole("button", { name: "¿Necesitas ayuda?" });
        await agentLauncher.click();
        const agentDialog = page.getByRole("dialog", { name: "Asistente EcoShop" });
        await agentDialog.waitFor();
        await page.waitForFunction(() => Boolean(window.__turnstileOptions));
        const agentInput = agentDialog.getByLabel("Escribe tu pregunta");
        const sendAgentMessage = agentDialog.getByRole("button", { name: "Enviar mensaje" });
        assert.equal(await sendAgentMessage.isDisabled(), true);
        await agentInput.fill("¿Cómo calculan el impacto?");
        assert.equal(await sendAgentMessage.isDisabled(), true);
        await page.evaluate(() => window.__turnstileOptions.callback("test-turnstile-token"));
        await sendAgentMessage.click();
        await agentDialog.getByRole("alert").getByText(/No se pudo validar Turnstile/).waitFor();
        await page.waitForFunction(() => window.__turnstileResetCount === 1);
        assert.equal(agentRequestBodies[0].session_token, null);
        assert.equal(agentRequestBodies[0].turnstile_token, "test-turnstile-token");
        assert.equal(await sendAgentMessage.isDisabled(), true);
        assert.equal(await agentInput.inputValue(), "¿Cómo calculan el impacto?");
        await page.evaluate(() => window.__turnstileOptions.callback("test-turnstile-token-retry"));
        await sendAgentMessage.click();
        await agentDialog.getByText("La huella mostrada es una estimación.").waitFor();
        assert.equal(agentRequestBodies[1].session_token, null);
        assert.equal(agentRequestBodies[1].turnstile_token, "test-turnstile-token-retry");
        assert.equal(await page.evaluate(() => window.__turnstileRenderCount), 1);
        assert.equal(await agentDialog.getByRole("link", { name: /Hablar con una persona/ }).count(), 0);
        await agentInput.fill("Necesito ayuda humana");
        await sendAgentMessage.click();
        await agentDialog.getByRole("alert").getByText(/La sesión del chat expiró/).waitFor();
        await page.waitForFunction(() => window.__turnstileRenderCount === 2);
        assert.equal(agentRequestBodies[2].session_token, "test-signed-session");
        assert.equal(agentRequestBodies[2].turnstile_token, null);
        assert.equal(await sendAgentMessage.isDisabled(), true);
        assert.equal(await agentInput.inputValue(), "Necesito ayuda humana");
        await page.evaluate(() => window.__turnstileOptions.callback("test-turnstile-token-renewed-session"));
        await sendAgentMessage.click();
        const contactLink = agentDialog.getByRole("link", { name: /Hablar con una persona/ });
        await contactLink.waitFor();
        assert.equal(agentRequestBodies[3].session_token, null);
        assert.equal(agentRequestBodies[3].turnstile_token, "test-turnstile-token-renewed-session");
        assert.equal(await contactLink.getAttribute("href"), "mailto:ecoshop.marketplace@gmail.com");
        await agentInput.fill("Dame información sin contexto");
        await sendAgentMessage.click();
        await agentDialog.getByText("Respuesta de respaldo · no verificada").waitFor();
        await agentInput.fill("Un mensaje más");
        await sendAgentMessage.click();
        await agentDialog.getByRole("alert").getByText(/Llegaste al límite temporal/).waitFor();
        assert.equal(await agentInput.inputValue(), "Un mensaje más");
        await audit();
        await page.keyboard.press("Escape");
        await agentDialog.waitFor({ state: "hidden" });
        assert.equal(await agentLauncher.getAttribute("aria-expanded"), "false");
        assert.equal(await agentLauncher.evaluate((element) => document.activeElement === element), true);
        if (width === 320) {
          await page
            .getByRole("button", { name: "Abrir menú de navegación" })
            .click();
          await page
            .getByRole("dialog", { name: "Menú de navegación" })
            .waitFor();
          await page.keyboard.press("Escape");
          await page
            .getByRole("dialog", { name: "Menú de navegación" })
            .waitFor({ state: "hidden" });
        }
        await page
          .getByRole("button", { name: "Agregar al carrito" })
          .first()
          .click();
        await page
          .getByRole("link", { name: "Abrir carrito, 1 producto" })
          .click();
        await page.getByRole("heading", { name: "Tu carrito", exact: true }).waitFor();
        await page.getByText("Botella reutilizable").waitFor();
        await audit();
        await page.reload();
        await page.getByRole("heading", { name: "Tu carrito", exact: true }).waitFor();
        await page.getByText("Botella reutilizable").waitFor();
        // Recorrido del checkout simulado: sin una sesión CUSTOMER el carrito
        // enlaza al checkout, que exige iniciar sesión antes de cotizar o crear
        // el pedido. Las pantallas de pedidos y de resultado se auditan igual.
        await page
          .getByRole("link", { name: /Continuar con la compra/ })
          .click();
        await page.waitForURL(/\/checkout$/);
        await page
          .getByRole("heading", { name: "Inicia sesión para continuar" })
          .waitFor();
        await page.goto(base + "/account/orders");
        await page
          .getByRole("heading", { name: "Inicia sesión para ver tus pedidos" })
          .waitFor();
        await page.goto(base + "/checkout/result");
        await page
          .getByRole("heading", { name: "No se encontró el pedido" })
          .waitFor();
        await page.goto(base + "/cart");
        await page
          .getByRole("heading", { name: "Tu carrito", exact: true })
          .waitFor();
        await page.getByRole("button", { name: "Eliminar" }).click();
        await page.getByRole("heading", { name: "Tu carrito está vacío" }).waitFor();
        failNextHomeProductsRequest = true;
        await page.goto(base + "/?catalogFailure=1");
        await page.getByRole("heading", { name: "Ahorro cero" }).waitFor();
        await page.getByText(/Se conserva el contenido pre-generado/).waitFor();
        failNextPriceRequest = true;
        await page.goto(base + "/?priceFailure=1");
        await page.getByRole("heading", { name: "Botella reutilizable" }).waitFor();
        await page.getByText("Precio no disponible").first().waitFor();
        await page.getByText("Disponibilidad no disponible").first().waitFor();
        await page.getByRole("link", { name: "Moda sostenible" }).waitFor();
        await page.locator("#marcas").getByRole("link", { name: /EcoMarca/ }).click();
        await page.waitForURL(/\/brands\/ecomarca$/);
        await page.getByRole("heading", { name: "EcoMarca" }).waitFor();
        assert.equal(await page.getByText("MARCA VERIFICADA").count(), 0);
        await page.getByText("Botella reutilizable").waitFor();
        await audit();
        const brandTab = page.getByRole("tab", { name: /Catálogo de productos/ });
        await brandTab.focus();
        await page.keyboard.press("ArrowRight");
        assert.equal(
          await page.getByRole("tab", { name: /Certificaciones verificadas/ }).getAttribute("aria-selected"),
          "true",
        );
        await page.getByRole("heading", { name: "Sin certificaciones verificadas" }).waitFor();
        await page.keyboard.press("ArrowRight");
        await page.getByRole("heading", { name: /Cómo se calcula el impacto/ }).waitFor();
        await page.goto(base + "/brands/ecomoda");
        await page.getByRole("heading", { name: "EcoModa" }).waitFor();
        await page.getByText("Sello vigente").first().waitFor();
        assert.equal(await page.getByText("Sello vencido").count(), 0);
        await page.getByText(/249[.,]00/).first().waitFor();
        await page.getByText("Disponible").first().waitFor();
        await page.getByRole("combobox", { name: /Ordenar por/ }).selectOption("price_desc");
        await page.getByRole("combobox", { name: /Ordenar por/ }).selectOption("price_asc");
        await audit();
        await page.goto(base + "/");
        const categoryLink = page.getByRole("link", { name: "Moda sostenible" });
        assert.equal(await categoryLink.getAttribute("href"), "/catalog?category=fashion");
        await page.goto(base + (await categoryLink.getAttribute("href")));
        await page
          .getByRole("heading", { name: "Camiseta de algodón" })
          .waitFor();
        await audit();
        await page.goto(base + "/product/camiseta-algodon");
        await page.getByRole("heading", { name: "Camiseta de algodón" }).waitFor();
        await page.getByText(/399[.,]00/).first().waitFor();
        assert.equal(await page.getByText(/9876[.,]54/).count(), 0);
        await page.getByText("Sello vigente").waitFor();
        assert.equal(await page.getByText("Sello vencido").count(), 0);
        await page.getByRole("button", { name: "Ver imagen 2 de 2" }).click();
        assert.equal(await page.getByRole("button", { name: "Ver imagen 2 de 2" }).getAttribute("aria-pressed"), "true");
        const changedSkuPrice = page.waitForResponse((response) => response.url().includes("/catalog/prices") && response.url().includes("sku-detail-blue"));
        await page.getByRole("combobox", { name: "Variante" }).selectOption("sku-detail-blue");
        await changedSkuPrice;
        await page.getByText(/249[.,]00/).first().waitFor();
        await page.getByRole("heading", { name: "Alternativas de menor impacto" }).waitFor();
        await page.getByText("Botella alternativa").waitFor();
        assert.ok(priceRequests.every((ids) => ids.length <= 50));
        await page.goto(base + "/product/sin-alternativas");
        await page.getByRole("heading", { name: "Camiseta sin alternativas" }).waitFor();
        assert.equal(await page.getByRole("heading", { name: "Alternativas de menor impacto" }).count(), 0);
        await page.goto(base + "/product/sin-huella");
        await page.getByText("Sin dato disponible").waitFor();
        assert.equal(await page.getByText(/Ahorro estimado/).count(), 0);
        await page.goto(base + "/product/declarada");
        await page.getByText(/Declarada por la marca/).first().waitFor();
        await page.goto(base + "/product/sin-linea-base");
        await page.getByText(/Sin nivel de referencia/).waitFor();
        assert.equal(await page.getByText(/Ahorro estimado/).count(), 0);
        await page.goto(base + "/product/ahorro-cero");
        assert.equal(await page.getByText(/Ahorro estimado/).count(), 0);
        await page.goto(base + "/product/ahorro-negativo");
        assert.equal(await page.getByText(/Ahorro estimado/).count(), 0);
        await page.goto(base + "/product/ahorro-positivo");
        await page.getByText("Ahorro estimado de 0.30 kg CO₂e frente a un producto de referencia de la categoría.").waitFor();
        await page.getByText("Estimada · Menor impacto").waitFor();
        await page.goto(base + "/product/ahorro-positivo-sin-base");
        assert.equal(await page.getByText(/Ahorro estimado/).count(), 0);
        await page.goto(base + "/product/neutral");
        await page.getByText(/Compensado según certificación verificada/).waitFor();
        await page.goto(base + "/product/incompleto");
        await page.getByText("Sin información disponible").first().waitFor();
        await audit();
        await page
          .getByRole("combobox", { name: "Apariencia" })
          .selectOption(colorScheme === "dark" ? "light" : "dark");
        await page.reload();
        await page.waitForSelector(
          colorScheme === "dark" ? "html.light" : "html.dark",
        );
        await page.goto(base + "/catalog");
        const filterSidebar = page.getByRole("complementary", { name: "Filtros del catálogo" });
        for (const filterName of ["Categoría", "Material", "Origen", "Marca", "Impacto ambiental"]) {
          await filterSidebar.getByText(filterName, { exact: true }).waitFor();
        }
        await page.goto(base + "/catalog?brand=ecomarca&page=1");
        const sort = page.getByRole("combobox", { name: "Ordenar por" });
        await sort.waitFor();
        assert.equal(await sort.isVisible(), true);
        assert.deepEqual(await sort.locator("option").evaluateAll((options) => options.map((option) => [option.value, option.textContent])), [
          ["name_asc", "Nombre"],
          ["price_asc", "Precio menor"],
          ["price_desc", "Precio mayor"],
          ["impact_asc", "Menor impacto"],
        ]);
        for (const value of ["name_asc", "price_asc", "price_desc", "impact_asc"]) {
          await sort.selectOption(value);
          await page.waitForURL((url) => url.searchParams.get("sort") === value);
          assert.equal(new URL(page.url()).searchParams.get("brand"), "ecomarca");
          assert.equal(new URL(page.url()).searchParams.get("page"), "0");
        }
        await page.goto(base + "/catalog?q=paginacion&page=0");
        await page.getByText("Página 1 de 2").waitFor();
        await page.getByRole("button", { name: "Siguiente" }).click();
        await page.waitForURL(/page=1/);
        await page.getByText("Página 2 de 2").waitFor();
        assert.ok(requestedPages.includes("1"));
        await page.getByRole("button", { name: "Anterior" }).click();
        await page.waitForURL(/page=0/);
        await page.getByText("Página 1 de 2").waitFor();
        await page.goto(base + "/catalog");
        await page
          .getByRole("textbox", { name: "Buscar en el catálogo" })
          .fill("inexistente");
        await page
          .getByRole("button", { name: "Buscar" })
          .last()
          .click();
        await page
          .getByRole("heading", { name: "No encontramos productos" })
          .waitFor();
        await page.goto(base + "/information");
        await page.getByRole("heading", { name: "Impacto ambiental y metodología de cálculo" }).waitFor();
        assert.ok(await page.getByLabel("Aviso de prototipo de demostración").isVisible());
        const questions = await page.locator("summary").allTextContents();
        assert.equal(new Set(questions).size, questions.length);
        assert.deepEqual(
          [...questions].sort(),
          infoEntries.map((entry) => entry.question).sort(),
        );
        await audit();
        assert.deepEqual(errors, []);
        console.log(width, colorScheme, "OK");
        await page.close();
      }
    }
  } catch (error) {
    console.error(error.stack);
    process.exitCode = 1;
  } finally {
    if (browser) await browser.close();
    server.close();
  }
});
