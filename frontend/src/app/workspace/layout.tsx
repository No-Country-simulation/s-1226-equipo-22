import type { Metadata } from "next";
import type { ReactNode } from "react";

export const metadata: Metadata = {
  title: "Gestión de catálogo | EcoShop",
  description: "Administra productos y marcas en EcoShop.",
};

export default function WorkspaceRouteLayout({ children }: { children: ReactNode }) {
  return children;
}
