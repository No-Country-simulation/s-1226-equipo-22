import type { Metadata } from "next";
import "./globals.css";
import AppProviders from "@/providers/AppProviders";
import InitColorSchemeScript from "@mui/material/InitColorSchemeScript";
import Navbar from "@/components/layout/Navbar/Navbar";
import SiteFooter from "@/components/layout/SiteFooter";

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
          <main>{children}</main>
          <SiteFooter />
        </AppProviders>
      </body>
    </html>
  );
}
