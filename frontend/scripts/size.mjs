import fs from "node:fs";
import { brotliCompressSync } from "node:zlib";

for (const route of ["index", "catalog", "product", "account", "information"]) {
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
