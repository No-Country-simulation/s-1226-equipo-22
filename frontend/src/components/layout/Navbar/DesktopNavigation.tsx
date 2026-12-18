"use client";
import Box from "@mui/material/Box";
import Link from "next/link";
import { navigationItems } from "@/config/navigation";
import { usePathname } from "next/navigation";

export function DesktopNavigation() {
  const pathname = usePathname();

  return (
    <Box
      component="nav"
      aria-label="Navegación principal"
      sx={{
        display: {
          xs: "none",
          md: "flex",
        },
        gap: 3,
        alignItems: "center",
        "& a": {
          color: "text.primary",
          textDecoration: "none",
          fontWeight: 500,
          py: 1,
          px: 1,
        },
        "& a:hover": {
          color: "primary.main",
          textDecoration: "underline",
        },
        "& a[aria-current='page']": {
          color: "primary.main",
          fontWeight: 700,
          textDecoration: "underline",
          textUnderlineOffset: "6px",
          textDecorationThickness: "2px",
        },
        "& a:focus-visible": {
          outline: "2px solid",
          outlineColor: "primary.main",
          outlineOffset: "4px",
          borderRadius: 1,
        },
      }}
    >
      {navigationItems.map((item) => {
        const isActive = pathname === item.href;
        return (
          <Link
            key={item.href}
            href={item.href}
            aria-current={isActive ? "page" : undefined}
          >
            {item.label}
          </Link>
        );
      })}
    </Box>
  );
}
