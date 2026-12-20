import fs from "node:fs";
import path from "node:path";
import http from "node:http";
import { createRequire } from "node:module";
import { chromium } from "@playwright/test";
import assert from "node:assert/strict";
const axe = createRequire(import.meta.url).resolve("axe-core/axe.min.js");
const server = http.createServer((q, r) => {
  let u = new URL(q.url, "http://localhost").pathname;
  const f = path.resolve(
    "out",
    "." + (u === "/" ? "/index.html" : u === "/catalog" ? "/catalog.html" : u),
  );
  if (
    !f.startsWith(path.resolve("out") + path.sep) ||
    !fs.statSync(f, { throwIfNoEntry: false })?.isFile()
  ) {
    r.writeHead(404);
    return r.end();
  }
  r.setHeader(
    "Content-Type",
    {
      ".js": "text/javascript",
      ".css": "text/css",
      ".html": "text/html",
      ".woff2": "font/woff2",
      ".txt": "text/plain",
    }[path.extname(f)] || "application/octet-stream",
  );
  fs.createReadStream(f).pipe(r);
});
server.listen(0, "127.0.0.1", async () => {
  let b;
  try {
    b = await chromium.launch({
      channel: process.env.BROWSER_CHANNEL,
      headless: true,
    });
    for (const colorScheme of ["light", "dark"])
      for (const width of [320, 1200]) {
        const p = await b.newPage({
          colorScheme,
          viewport: { width, height: 760 },
          hasTouch: true,
          reducedMotion: "reduce",
        });
        p.setDefaultTimeout(10000);
        p.on("pageerror", (e) => {
          console.error(e.message);
          process.exitCode = 1;
        });
        const base = "http://127.0.0.1:" + server.address().port;
        const audit = async () => {
          await p.addScriptTag({ path: axe });
          const [scrollWidth, violations] = await p.evaluate(async () => [
            document.documentElement.scrollWidth,
            (
              await axe.run({
                runOnly: {
                  type: "tag",
                  values: ["wcag2a", "wcag2aa", "wcag21aa"],
                },
              })
            ).violations.map((v) => v.id + ":" + v.nodes[0].target),
          ]);
          assert.equal(scrollWidth, width);
          assert.deepEqual(violations, []);
          console.log(width, colorScheme, p.url(), "OK");
        };
        await p.goto(base + "/");
        await p.waitForSelector("select:enabled");
        await audit();
        await p.keyboard.press("Tab");
        assert.equal(
          await p.evaluate(
            () => getComputedStyle(document.activeElement).outlineStyle,
          ),
          "solid",
        );
        if (width === 320) {
          await p.keyboard.press("Enter");
          await p.waitForSelector("dialog[open]");
          await p.keyboard.press("Escape");
          await p.waitForSelector("dialog[open]", { state: "hidden" });
          await p.locator("button[aria-haspopup]").tap();
          await p.locator('dialog a[href="/catalog"]').tap();
        } else {
          await p.keyboard.press("Tab");
          await p.keyboard.press("Enter");
        }
        await p.waitForURL("**/catalog");
        await p.waitForSelector("main [role=status]");
        await audit();
        await p.selectOption(
          "select",
          colorScheme === "dark" ? "light" : "dark",
        );
        await p.reload();
        await p.waitForSelector(
          colorScheme === "dark" ? "html.light" : "html.dark",
        );
        await p.close();
      }
  } catch (e) {
    console.error(e.stack);
    process.exitCode = 1;
  } finally {
    if (b) await b.close();
    server.close();
  }
});
