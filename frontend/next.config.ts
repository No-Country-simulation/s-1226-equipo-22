import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  /* Serán archivos estáticos para desplegar en Cloudflare Pages - En ARCHITECTURE.md definimos usar SSG*/
  output: "export",
};

export default nextConfig;
