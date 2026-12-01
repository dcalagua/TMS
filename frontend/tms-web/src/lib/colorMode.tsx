import { createContext, useContext, useState, useMemo, useEffect, type ReactNode } from "react";
import { ThemeProvider, CssBaseline, GlobalStyles } from "@mui/material";
import { appEnv, DEFAULT_TILE_URL } from "../shared/config/env";
import { getTheme, type ColorMode, type ThemeKey, type Density, THEMES, DENSITY } from "../theme";

const KEY = "ebim-color-mode";
const THEME_KEY = "ebim-theme";
const DENSITY_KEY = "ebim-density";

const ColorModeCtx = createContext<{
  mode: ColorMode; toggle: () => void; setMode: (m: ColorMode) => void;
  themeKey: ThemeKey; setThemeKey: (k: ThemeKey) => void;
  brandAccent: string | null; setBrandAccent: (c: string | null) => void;
  density: Density; setDensity: (d: Density) => void;
}>({
  mode: "light", toggle: () => {}, setMode: () => {},
  themeKey: "forest", setThemeKey: () => {},
  brandAccent: null, setBrandAccent: () => {},
  density: "equilibrada", setDensity: () => {},
});
export const useColorMode = () => useContext(ColorModeCtx);

function initialMode(): ColorMode {
  try {
    const saved = localStorage.getItem(KEY);
    if (saved === "light" || saved === "dark") return saved;
  } catch { /* noop */ }
  return window.matchMedia?.("(prefers-color-scheme: dark)").matches ? "dark" : "light";
}
function initialTheme(): ThemeKey {
  try {
    const saved = localStorage.getItem(THEME_KEY);
    if (saved && (saved in THEMES || saved === "brand")) return saved as ThemeKey;
  } catch { /* noop */ }
  return "forest";
}
function initialDensity(): Density {
  try {
    const saved = localStorage.getItem(DENSITY_KEY);
    if (saved && saved in DENSITY) return saved as Density;
  } catch { /* noop */ }
  return "equilibrada";
}

export function ColorModeProvider({ children }: { children: ReactNode }) {
  const [mode, setMode] = useState<ColorMode>(initialMode);
  const [themeKey, setThemeKey] = useState<ThemeKey>(initialTheme);
  const [brandAccent, setBrandAccent] = useState<string | null>(null);
  const [density, setDensity] = useState<Density>(initialDensity);

  useEffect(() => { try { localStorage.setItem(KEY, mode); } catch { /* noop */ } }, [mode]);
  useEffect(() => { try { localStorage.setItem(THEME_KEY, themeKey); } catch { /* noop */ } }, [themeKey]);
  useEffect(() => {
    try { localStorage.setItem(DENSITY_KEY, density); } catch { /* noop */ }
    // Reflejar en <html> para CSS no-MUI y homologar el contrato de suite (data-density).
    try { document.documentElement.setAttribute("data-density", density); } catch { /* noop */ }
  }, [density]);

  const value = useMemo(() => ({
    mode,
    toggle: () => setMode((m) => (m === "light" ? "dark" : "light")),
    setMode,
    themeKey,
    setThemeKey,
    brandAccent,
    setBrandAccent,
    density,
    setDensity,
  }), [mode, themeKey, brandAccent, density]);

  const theme = useMemo(() => getTheme(mode, themeKey, brandAccent ?? undefined, density), [mode, themeKey, brandAccent, density]);

  return (
    <ColorModeCtx.Provider value={value}>
      <ThemeProvider theme={theme}>
        <CssBaseline />
        <GlobalStyles styles={(th) => ({
          // El acento IA sigue el color principal de la plataforma (y el del cliente en marca blanca):
          // la IA se reconoce por su glifo ✦ y la etiqueta «IA», no por un color propio. El degradado
          // oscurece el principal para que el texto blanco encima pase AA en claro y en oscuro.
          ":root": {
            "--tms-ai": th.palette.primary.main,
            "--tms-ai-soft": `color-mix(in srgb, ${th.palette.primary.main} ${th.palette.mode === "dark" ? 14 : 8}%, transparent)`,
            "--tms-ai-border": `color-mix(in srgb, ${th.palette.primary.main} ${th.palette.mode === "dark" ? 38 : 30}%, transparent)`,
            "--tms-ai-gradient": `linear-gradient(135deg, color-mix(in srgb, ${th.palette.primary.main} 45%, #000) 0%, color-mix(in srgb, ${th.palette.primary.main} 68%, #000) 100%)`,
            "--tms-ai-gradient-soft": `linear-gradient(135deg, color-mix(in srgb, ${th.palette.primary.main} ${th.palette.mode === "dark" ? 14 : 10}%, transparent) 0%, color-mix(in srgb, ${th.palette.primary.main} ${th.palette.mode === "dark" ? 6 : 4}%, transparent) 100%)`,
          },
          // `clip` y no `hidden`: `hidden` vuelve a #root un contenedor con scroll propio y ningún
          // `position: sticky` de adentro (la barra del portal, su buscador, la cabecera del viaje)
          // se queda fijo al desplazar la ventana. `clip` corta igual el desborde horizontal.
          "html, body, #root": { maxWidth: "100%", overflowX: "clip" },
          ".tnum": { fontFeatureSettings: '"tnum"' },
          ":focus-visible": { outline: `2px solid ${th.palette.primary.dark}`, outlineOffset: "2px", borderRadius: "6px" },
          // Diseño v2, estilo de mapa: en claro las teselas por defecto de OSM se apagan (casi en gris)
          // para que manden los marcadores de estado y no los colores del callejero. Solo con las
          // teselas por defecto; un despliegue con su propio estilo decide cómo se ve. El oscuro ya
          // lleva su propio filtro en cada mapa (DARK_TILE_FILTER).
          ...(th.palette.mode === "light" && appEnv.mapTileUrl === DEFAULT_TILE_URL
            ? { ".leaflet-container .leaflet-tile-pane": { filter: "grayscale(.72) saturate(.9) brightness(1.03) contrast(.94)" } }
            : {}),
          ".leaflet-container": { fontFamily: "inherit" },
          ":focus:not(:focus-visible)": { outline: "none" },
        })} />
        {children}
      </ThemeProvider>
    </ColorModeCtx.Provider>
  );
}
