"use client";
import Drawer from "@mui/material/Drawer";
import IconButton from "@mui/material/IconButton";
import MenuIcon from "@mui/icons-material/Menu";
import CloseIcon from "@mui/icons-material/Close";
import Box from "@mui/material/Box";
import List from "@mui/material/List";
import ListItem from "@mui/material/ListItem";
import ListItemButton from "@mui/material/ListItemButton";
import ListItemText from "@mui/material/ListItemText";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { navigationItems } from "@/config/navigation";
import { useTheme } from "@mui/material/styles";
import useMediaQuery from "@mui/material/useMediaQuery";

import { useState } from "react";

export function MobileNavigation() {
  const theme = useTheme();
  const isDesktop = useMediaQuery(theme.breakpoints.up("md"));

  if (isDesktop) {
    return null;
  }

  return <MobileMenu />;
}

function MobileMenu() {
  const [isOpen, setIsOpen] = useState(false);
  const pathname = usePathname();

  return (
    <>
      <IconButton
        aria-label="Abrir menú de navegación"
        aria-expanded={isOpen}
        color="inherit"
        onClick={() => {
          setIsOpen(true);
        }}
        sx={{
          display: {
            xs: "inline-flex",
            md: "none",
          },
        }}
      >
        <MenuIcon />
      </IconButton>
      <Drawer
        anchor="left"
        variant="temporary"
        open={isOpen}
        onClose={() => setIsOpen(false)}
      >
        <Box
          sx={{
            width: 280,
            maxWidth: "85vw",
            p: 2,
          }}
        >
          <IconButton
            aria-label="Cerrar menú de navegación"
            onClick={() => setIsOpen(false)}
          >
            <CloseIcon />
          </IconButton>

          <Box component="nav" aria-label="Navegación móvil">
            <List>
              {navigationItems.map((item) => {
                const isActive = pathname === item.href;

                return (
                  <ListItem key={item.href} disablePadding>
                    <ListItemButton
                      component={Link}
                      href={item.href}
                      selected={isActive}
                      aria-current={isActive ? "page" : undefined}
                      onClick={() => setIsOpen(false)}
                    >
                      <ListItemText primary={item.label} />
                    </ListItemButton>
                  </ListItem>
                );
              })}
            </List>
          </Box>
        </Box>
      </Drawer>
    </>
  );
}
