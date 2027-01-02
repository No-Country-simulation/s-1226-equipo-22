import fs from "node:fs";
import { brotliCompressSync } from "node:zlib";

const productRoutes = fs.readdirSync("out/product")
  .filter((file) => file.endsWith(".html"))
  .map((file) => "product/" + file.slice(0, -5));
const brandRoutes = fs.existsSync("out/brands")
  ? fs.readdirSync("out/brands")
      .filter((file) => file.endsWith(".html"))
      .map((file) => "brands/" + file.slice(0, -5))
  : [];
for (const route of ["index", "catalog", ...productRoutes, ...brandRoutes, "account", "account/orders", "account/orders/detail", "cart", "checkout", "checkout/result", "information", "operations"]) {
  const html = fs.readFileSync("out/" + route + ".html", "utf8");
  const scripts = new Set(
    [...html.matchAll(/<script(?![^>]*nomodule)[^>]+src="([^"]+\.js)"/gi)].map(
      (match) => match[1],
    ),
  );
  if (!scripts.size) throw new Error("No se encontraron scripts en " + route);
  let bytes = 0;
  for (const src of scripts)
    bytes += brotliCompressSync(fs.readFileSync("out" + src)).length;
  console.log(route, bytes, "bytes de JS inicial (Brotli)");
  if (bytes > 170000) process.exitCode = 1;
}
