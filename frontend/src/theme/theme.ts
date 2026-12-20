import { createTheme } from "@mui/material/styles";

export const theme = createTheme({
  colorSchemes: {
    light: {
      palette: {
        primary: {
          main: "#173E32",
          contrastText: "#FFFFFF",
        },
        secondary: {
          main: "#047857",
        },
        background: {
          default: "#FAFAF9",
          paper: "#FFFFFF",
        },
        text: {
          primary: "#18181B",
        },
        warning: {
          main: "#B45309",
        },
      },
    },
    dark: {
      palette: {
        primary: {
          main: "#86EFAC",
          contrastText: "#173E32",
        },
        secondary: {
          main: "#6EE7B7",
        },
        background: {
          default: "#101914",
          paper: "#19261F",
        },
        text: {
          primary: "#F0FDF4",
        },
        warning: {
          main: "#FBBF24",
        },
      },
    },
  },
  cssVariables: {
    colorSchemeSelector: "class",
  },
  motion: {
    reducedMotion: "system",
  },
});
