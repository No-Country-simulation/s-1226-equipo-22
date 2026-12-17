"use client";
import { useColorScheme } from "@mui/material/styles";
import FormControl from "@mui/material/FormControl";
import InputLabel from "@mui/material/InputLabel";
import Select from "@mui/material/Select";
import MenuItem from "@mui/material/MenuItem";

export default function ThemeSwitcher() {
  const { mode, setMode } = useColorScheme();

  if (!mode) {
    return null;
  }

  return (
    <FormControl
      size="small"
      sx={{
        minWidth: "120px",
      }}
    >
      <InputLabel id="theme-select-label">Apariencia</InputLabel>
      <Select
        id="theme-select"
        labelId="theme-select-label"
        label="Apariencia"
        value={mode}
        onChange={(event) => setMode(event.target.value)}
      >
        <MenuItem value="light"> Claro </MenuItem>
        <MenuItem value="dark"> Oscuro </MenuItem>
        <MenuItem value="system"> Sistema </MenuItem>
      </Select>
    </FormControl>
  );
}
