import { apiClient } from "./client";
import type { BrandMetrics } from "./types";

// The panel supplies the configured API client when identity is integrated.
export async function getBrandMetrics(
  brandId: string,
  client: typeof apiClient = apiClient,
): Promise<BrandMetrics> {
  const { data, response } = await client.GET("/api/v1/brand/metrics", {
    params: { query: { brand_id: brandId } },
  });
  if (!response.ok || !data)
    throw new Error("No se pudieron cargar las métricas de la marca.");
  return data;
}
