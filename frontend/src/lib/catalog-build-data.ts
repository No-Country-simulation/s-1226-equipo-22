import "server-only";
import { apiUrl } from "@/config/public";
import type { components, paths } from "./api/schema";

export type CatalogExport = paths["/api/v1/catalog/export"]["get"]["responses"][200]["content"]["application/json"];
export type ExportProduct = components["schemas"]["Product"];

export async function getCatalogExport(): Promise<CatalogExport> {
  const buildKey = process.env.ECOSHOP_CATALOG_BUILD_KEY;
  if (!buildKey) {
    throw new Error("ECOSHOP_CATALOG_BUILD_KEY is required to pre-generate catalog pages.");
  }

  const response = await fetch(`${apiUrl}/api/v1/catalog/export?country=MX`, {
    headers: { "X-Build-Key": buildKey },
    cache: "force-cache",
  });
  if (!response.ok) {
    throw new Error(`Catalog export failed during build (${response.status}).`);
  }
  return response.json() as Promise<CatalogExport>;
}

