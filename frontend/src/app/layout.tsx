import type { Metadata } from "next";
import "./globals.css";
import AppProviders from "@/providers/AppProviders";
import InitColorSchemeScript from "@mui/material/InitColorSchemeScript";
import Navbar from "@/components/layout/Navbar/Navbar";
import PrototypeBanner from "@/components/layout/PrototypeBanner";
import SiteFooter from "@/components/layout/SiteFooter";
import AgentWidget from "@/components/agent/AgentWidget";

export const metadata: Metadata = {
  title: "EcoShop",
  description:
    "Tienda online de productos sostenibles con mediciones sobre el impacto ambiental",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="es" suppressHydrationWarning>
      <body>
        <InitColorSchemeScript attribute="class" />
        <AppProviders>
          <Navbar />
          <PrototypeBanner />
          <main>{children}</main>
          <SiteFooter />
          <AgentWidget />
        </AppProviders>
      </body>
    </html>
  );
}
