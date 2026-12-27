"use client";
import type { ReactNode } from "react";
import { AppRouterCacheProvider } from "@mui/material-nextjs/v16-appRouter";
import { ThemeProvider } from "@mui/material/styles";
import { theme } from "@/theme/theme";
import CssBaseline from "@mui/material/CssBaseline";
import { DemoCartProvider } from "@/components/cart/DemoCart";

export default function AppProviders({ children }: { children: ReactNode }) {
  return (
    <AppRouterCacheProvider>
      <ThemeProvider theme={theme}>
        <CssBaseline />
        <DemoCartProvider>{children}</DemoCartProvider>
      </ThemeProvider>
    </AppRouterCacheProvider>
  );
}
