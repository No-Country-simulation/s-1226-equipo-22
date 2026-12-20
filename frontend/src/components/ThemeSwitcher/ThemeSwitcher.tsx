"use client";

import { useColorScheme } from "@mui/material/styles";
import styles from "./ThemeSwitcher.module.css";

export default function ThemeSwitcher() {
  const { mode, setMode } = useColorScheme();
  return (
    <label className={styles.control}>
      Apariencia
      <select
        value={mode ?? "system"}
        disabled={!mode}
        onChange={({ target: { value } }) => {
          if (value === "light" || value === "dark" || value === "system")
            setMode(value);
        }}
      >
        <option value="light">Claro</option>
        <option value="dark">Oscuro</option>
        <option value="system">Sistema</option>
      </select>
    </label>
  );
}
