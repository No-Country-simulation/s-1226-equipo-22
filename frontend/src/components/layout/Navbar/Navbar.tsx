import AppBar from "@mui/material/AppBar";
import Toolbar from "@mui/material/Toolbar";
import Typography from "@mui/material/Typography";
import Box from "@mui/material/Box";
import ThemeSwitcher from "@/components/ThemeSwitcher/ThemeSwitcher";
import { DesktopNavigation } from "./DesktopNavigation";
import { MobileNavigation } from "./MobileNavigation";

export default function Navbar() {
  return (
    <AppBar
      position="static"
      component="header"
      color="default"
      elevation={0}
      sx={{
        color: "text.primary",
        bgcolor: "background.paper",
        borderBottom: 1,
        borderColor: "divider",
      }}
    >
      <Toolbar
        sx={{
          py: 1.5,
          gap: 2,
        }}
      >
        <Typography
          variant="h6"
          component="span"
          sx={{
            color: "primary.main",
            fontWeight: 700,
            letterSpacing: "0.5px",
          }}
        >
          EcoShop
        </Typography>
        <DesktopNavigation />
        <MobileNavigation />
        <Box sx={{ flex: 1 }} />
        <ThemeSwitcher />
      </Toolbar>
    </AppBar>
  );
}
