import { test } from "node:test";
import assert from "node:assert/strict";
import { imageKitUrl } from "../src/lib/imagekit.ts";

const endpoint = "https://ik.imagekit.io/store";
test("transformaciones para miniatura y ficha", () => {
  assert.equal(
    imageKitUrl(endpoint, "/catalog/botella azul.jpg", "thumbnail"),
    endpoint + "/catalog/botella%20azul.jpg?tr=w-400,q-75,f-webp",
  );
  assert.equal(
    imageKitUrl(endpoint, "/item.jpg", "detail"),
    endpoint + "/item.jpg?tr=w-1000,q-80,f-webp",
  );
});

test("usa el marcador si faltan datos o la ruta intenta salir del endpoint", () => {
  assert.equal(imageKitUrl(undefined, "/item.jpg", "thumbnail"), null);
  for (const path of [
    "",
    "//other.host/img",
    "/../img",
    "https://other.host",
    "/file?tr=x",
    "/a\\b",
  ]) {
    assert.equal(imageKitUrl(endpoint, path, "detail"), null);
  }
});
