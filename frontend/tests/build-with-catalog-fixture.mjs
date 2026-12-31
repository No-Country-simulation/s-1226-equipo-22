import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { createRequire } from "node:module";
import fs from "node:fs";
import http from "node:http";
import path from "node:path";
import { fileURLToPath } from "node:url";

const require = createRequire(import.meta.url);
const frontendRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const buildKey = "catalog-build-fixture-secret";
const fixture = JSON.parse(fs.readFileSync(new URL("./catalog-export-fixture.json", import.meta.url), "utf8"));
let exportRequests = 0;
const server = http.createServer((request, response) => {
  const url = new URL(request.url, "http://localhost");
  if (url.pathname !== "/api/v1/catalog/export" || request.headers["x-build-key"] !== buildKey) {
    response.writeHead(401, { "content-type": "application/json" });
    response.end(JSON.stringify({ error: { code: "UNAUTHORIZED" } }));
    return;
  }
  exportRequests += 1;
  response.writeHead(200, { "content-type": "application/json" });
  response.end(JSON.stringify(fixture));
});

server.listen(0, "127.0.0.1", () => {
  const apiUrl = `http://127.0.0.1:${server.address().port}`;
  const nextBin = require.resolve("next/dist/bin/next");
  const child = spawn(process.execPath, [nextBin, "build"], {
    cwd: frontendRoot,
    stdio: "inherit",
    env: {
      ...process.env,
      NEXT_PUBLIC_API_URL: apiUrl,
      NEXT_PUBLIC_TURNSTILE_SITE_KEY: "test-turnstile-site-key",
      // Identificadores públicos de prueba para que el build estático ejerza
      // las pantallas que exigen una sesión CUSTOMER (checkout y pedidos) sin
      // depender de credenciales reales. No son secretos.
      NEXT_PUBLIC_AUTH0_DOMAIN: "test-tenant.us.auth0.com",
      NEXT_PUBLIC_AUTH0_CLIENT_ID: "test-client-id",
      NEXT_PUBLIC_AUTH0_AUDIENCE: "https://api.ecoshop.test",
      ECOSHOP_CATALOG_BUILD_KEY: buildKey,
    },
  });
  child.on("error", (error) => {
    console.error(error);
    process.exitCode = 1;
    server.close();
  });
  child.on("exit", (code) => {
    if (code !== 0) process.exitCode = code ?? 1;
    else {
      assert.ok(exportRequests > 0, "the build must request the protected catalog export");
      const outputRoot = path.join(frontendRoot, "out");
      const productHtml = path.join(outputRoot, "product", "camiseta-algodon.html");
      assert.ok(fs.existsSync(productHtml), "the product detail must be pre-generated");
      assert.match(fs.readFileSync(productHtml, "utf8"), /Camiseta de algodón/);
      assert.match(fs.readFileSync(productHtml, "utf8"), /Precio no disponible/, "the static product HTML must not present snapshot prices as live");
      assert.match(fs.readFileSync(path.join(outputRoot, "catalog.html"), "utf8"), /Camiseta de algodón/, "the catalog content must be present in its static HTML");
      assert.match(fs.readFileSync(path.join(outputRoot, "index.html"), "utf8"), /Ahorro cero/, "the home content must be present in its static HTML");
      const files = [];
      const visit = (directory) => {
        for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
          const file = path.join(directory, entry.name);
          if (entry.isDirectory()) visit(file);
          else files.push(file);
        }
      };
      visit(outputRoot);
      assert.ok(files.every((file) => !fs.readFileSync(file).toString("utf8").includes(buildKey)), "the build secret must not be published");
    }
    server.close();
  });
});
