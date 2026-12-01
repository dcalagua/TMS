import type { ReactNode } from "react";
import "dayjs/locale/es";
import "dayjs/locale/en-gb";
import { LocalizationProvider } from "@mui/x-date-pickers/LocalizationProvider";
import { AdapterDayjs } from "@mui/x-date-pickers/AdapterDayjs";
import { enUS, esES } from "@mui/x-date-pickers/locales";
import { getLang } from "../../../lib/i18n";

/**
 * Proveedor único: idioma del calendario y textos ("Hoy", "Limpiar") según el idioma activo.
 *
 * En su propio módulo y no junto a los selectores (`DateInputs.tsx`) porque lo monta el arranque
 * de la app: importarlo desde allí metía los ~400 kB de `@mui/x-date-pickers` en el primer trozo
 * que descarga cualquiera, incluido el login.
 */
export function DatePickersProvider({ children }: { children: ReactNode }) {
  const lang = getLang();
  const texts = (lang === "en" ? enUS : esES).components.MuiLocalizationProvider.defaultProps.localeText;
  return (
    <LocalizationProvider
      dateAdapter={AdapterDayjs}
      adapterLocale={lang === "en" ? "en-gb" : "es"}
      localeText={texts}
    >
      {children}
    </LocalizationProvider>
  );
}
