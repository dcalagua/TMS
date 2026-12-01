import type { ReactNode } from "react";
import {
  Box, IconButton, ToggleButton, ToggleButtonGroup, Typography, useMediaQuery, useTheme,
} from "@mui/material";
import { alpha, lighten } from "@mui/material/styles";
import { keyframes } from "@mui/system";
import {
  AutoAwesomeRounded, DarkModeRounded, LightModeRounded, ReceiptLongRounded, SatelliteAltRounded,
  SmartphoneRounded, VerifiedUserRounded,
} from "@mui/icons-material";
import { EbimMark, ProductLockup } from "./EbimLogo";
import { useColorMode } from "../../lib/colorMode";
import { getLang, setLang, t } from "../../lib/i18n";
import { FONT_DISPLAY, R, SIDEBAR, T, brandSidebar, type ThemeKey } from "../../theme";

/** Qué hace el producto, en sus propias palabras. Cuatro: lo que cabe sin que el panel se
 * convierta en una lista de características que nadie lee. Sin cifras de marketing: este panel
 * no puede demostrarlas y por eso no las promete. */
const FEATURES = [
  { icon: <AutoAwesomeRounded />, title: "IA que planifica y explica", text: "Pedidos desde un correo, plan optimizado y un resumen del turno que se puede verificar." },
  { icon: <SatelliteAltRounded />, title: "Mapa en vivo y ETA por parada", text: "Cada camión contra la ventana de su próxima entrega, con avisos antes del retraso." },
  { icon: <ReceiptLongRounded />, title: "Liquidación de fletes auditada", text: "Factura contra tarifa y viaje ejecutado: cada diferencia, explicada." },
  { icon: <SmartphoneRounded />, title: "Portal del transportista", text: "Entregas, fotos y firmas desde el teléfono, también sin señal." },
] as const;

/* ── La ilustración: un plano de ciudad con dos rutas vivas ─────────────────────────────────── */

const ROUTE_A = "M60 259 C 150 230, 170 177, 260 171 S 400 130, 430 83 S 520 36, 600 30";
const ROUTE_B = "M60 259 C 120 288, 260 300, 330 259 S 470 230, 560 241 S 640 288, 700 276";

const dash = keyframes`
  to { stroke-dashoffset: -64; }
`;
const drive = keyframes`
  from { offset-distance: 0%; }
  to { offset-distance: 100%; }
`;
const pulse = keyframes`
  0% { r: 6; opacity: .55; }
  100% { r: 22; opacity: 0; }
`;

/**
 * El plano de la portada: calles tenues, dos rutas que salen del mismo almacén y un camión que
 * recorre cada una. Solo SVG y CSS — nada de fotos de marcas reales — y quieto para quien pidió al
 * sistema reducir el movimiento. Decorativo: `aria-hidden`.
 */
function RouteIllustration({ accent }: { accent: string }) {
  const stops: Array<[number, number]> = [[260, 171], [430, 83], [600, 30], [330, 259], [560, 241], [700, 276]];
  const moving = {
    animation: `${drive} 9s linear infinite`,
    "@media (prefers-reduced-motion: reduce)": { animation: "none", offsetDistance: "62%" },
  };
  return (
    <Box
      component="svg"
      aria-hidden
      viewBox="0 0 760 320"
      preserveAspectRatio="xMidYMin meet"
      sx={{ position: "absolute", inset: "0 0 auto 0", width: "100%", height: "auto", mt: 9, pointerEvents: "none" }}
    >
      <defs>
        <pattern id="tms-grid" width="38" height="38" patternUnits="userSpaceOnUse">
          <path d="M38 0H0V38" fill="none" stroke="rgba(255,255,255,.045)" strokeWidth="1" />
        </pattern>
        <radialGradient id="tms-glow" cx="70%" cy="20%" r="70%">
          <stop offset="0%" stopColor={alpha(accent, 0.28)} />
          <stop offset="100%" stopColor="transparent" />
        </radialGradient>
      </defs>
      <rect width="760" height="320" fill="url(#tms-grid)" />
      <rect width="760" height="320" fill="url(#tms-glow)" />
      {/* Calles: trazos largos y suaves, como un plano visto de lejos. */}
      <g stroke="rgba(255,255,255,.06)" strokeWidth="10" fill="none" strokeLinecap="round">
        <path d="M-20 220 C 180 205, 360 240, 780 190" />
        <path d="M200 -20 C 230 100, 160 220, 240 340" />
        <path d="M520 -20 C 480 100, 560 220, 500 340" />
      </g>
      {/* Las dos rutas: base tenue y, encima, el trazo discontinuo que avanza. */}
      {[ROUTE_A, ROUTE_B].map((d, index) => (
        <g key={d}>
          <path d={d} fill="none" stroke={alpha(accent, 0.22)} strokeWidth="6" strokeLinecap="round" />
          <Box
            component="path" d={d} fill="none" stroke={index === 0 ? accent : "#9FD0F2"} strokeWidth="2.5"
            strokeLinecap="round" strokeDasharray="10 22"
            sx={{ animation: `${dash} 2.4s linear infinite`, "@media (prefers-reduced-motion: reduce)": { animation: "none" } }}
          />
        </g>
      ))}
      {/* Paradas. */}
      {stops.map(([cx, cy]) => (
        <g key={`${cx}-${cy}`}>
          <circle cx={cx} cy={cy} r="7" fill="#0B2B25" stroke="rgba(255,255,255,.75)" strokeWidth="2.5" />
        </g>
      ))}
      {/* El almacén, con un pulso. */}
      <Box component="circle" cx="60" cy="259" r="6" fill="none" stroke={accent} strokeWidth="2"
        sx={{ animation: `${pulse} 2.2s ease-out infinite`, "@media (prefers-reduced-motion: reduce)": { animation: "none", opacity: 0 } }} />
      <rect x="46" y="245" width="28" height="28" rx="8" fill={accent} />
      <path d="M53 263v-6l7-5 7 5v6h-4v-4h-6v4z" fill="#0B2B25" />
      {/* Los camiones: un punto con halo que recorre cada ruta (offset-path). */}
      {[ROUTE_A, ROUTE_B].map((d, index) => (
        <Box
          key={`truck-${d}`}
          component="g"
          sx={{ offsetPath: `path("${d}")`, offsetRotate: "0deg", ...moving, animationDelay: index ? "-4s" : "0s" }}
        >
          <circle r="13" fill={alpha(index === 0 ? accent : "#9FD0F2", 0.22)} />
          <circle r="6.5" fill={index === 0 ? accent : "#9FD0F2"} stroke="#fff" strokeWidth="2" />
        </Box>
      ))}
    </Box>
  );
}

/**
 * El marco de las pantallas sin sesión (acceso y nueva contraseña), diseño v2.
 *
 * Partido a sangre: a la izquierda la marca sobre la tinta del menú, con el plano animado y lo que
 * el producto hace; a la derecha el formulario, estrecho a propósito y sobre el papel.
 *
 * Por debajo de `lg` el panel de marca se quita en vez de apilarse: en un teléfono solo empujaría
 * los campos por debajo del pliegue. Los textos de marca sobre papel van en `accentDeep`, la
 * variante que pasa AA como texto.
 */
export function AuthShell({ children }: { children: ReactNode }) {
  const theme = useTheme();
  const isNarrow = useMediaQuery(theme.breakpoints.down("lg"));
  const { mode, toggle: toggleMode, themeKey, brandAccent } = useColorMode();
  const lang = getLang();
  const brandText = theme.palette.accentDeep;
  const accent = lighten(theme.palette.primary.main, theme.palette.mode === "dark" ? 0.1 : 0.35);
  const ink = themeKey === "brand"
    ? (brandAccent ? brandSidebar(brandAccent) : SIDEBAR.forest)
    : SIDEBAR[themeKey as Exclude<ThemeKey, "brand">] ?? SIDEBAR.forest;

  return (
    <Box sx={{
      minHeight: "100vh", display: "grid", bgcolor: "background.default",
      gridTemplateColumns: { xs: "1fr", lg: "minmax(0, 1.08fr) minmax(480px, 0.92fr)" },
    }}>
      {!isNarrow && (
        <Box
          component="aside"
          aria-label={t("Sobre eTMS")}
          sx={{
            position: "relative", overflow: "hidden", background: ink, color: "#fff",
            display: "flex", flexDirection: "column", justifyContent: "space-between",
            px: { lg: 6, xl: 8 }, py: 6, minHeight: "100vh",
          }}
        >
          <RouteIllustration accent={accent} />
          {/* Un velo de abajo hacia arriba: el texto se lee sobre el plano sin tapar las rutas. */}
          <Box aria-hidden sx={{
            position: "absolute", inset: 0, pointerEvents: "none",
            background: "linear-gradient(180deg, rgba(6,20,17,.15) 0%, rgba(6,20,17,0) 30%, rgba(6,20,17,.55) 52%, rgba(6,20,17,.9) 70%, rgba(6,20,17,.96) 100%)",
          }} />

          <Box sx={{ position: "relative" }}>
            <ProductLockup name="eTMS" color="#fff" accentColor={accent} animated />
          </Box>

          <Box sx={{ position: "relative", maxWidth: 680, mt: "auto", mb: 4 }}>
            <Box sx={{
              display: "inline-flex", alignItems: "center", gap: 0.75, px: 1.25, py: 0.5, mb: 2.25, borderRadius: 999,
              bgcolor: "rgba(255,255,255,.08)", border: "1px solid rgba(255,255,255,.14)",
              fontSize: T.label + 0.5, fontWeight: 700, letterSpacing: ".04em", color: "rgba(255,255,255,.9)",
            }}>
              <Box aria-hidden sx={{ width: 6, height: 6, borderRadius: "50%", bgcolor: accent }} />
              {t("Gestión de transporte (TMS)")}
            </Box>
            <Typography component="p" sx={{
              fontFamily: FONT_DISPLAY, fontSize: { lg: 36, xl: 42 }, fontWeight: 800, lineHeight: 1.08, maxWidth: 560,
              letterSpacing: "-0.035em", color: "#fff",
            }}>
              {t("Toda la operación de transporte, bajo control.")}
            </Typography>
            <Typography sx={{ mt: 2, fontSize: 15.5, lineHeight: 1.6, color: "rgba(255,255,255,.78)", maxWidth: 500 }}>
              {t("Del pedido a la factura del transportista en un solo sistema: planifica, sigue y liquida con cada empresa viendo solo lo suyo.")}
            </Typography>

            <Box component="ul" sx={{
              listStyle: "none", p: 0, m: 0, mt: 4, display: "grid", gap: 1.5,
              gridTemplateColumns: "1fr 1fr",
            }}>
              {FEATURES.map((feature) => (
                <Box component="li" key={feature.title} sx={{
                  display: "flex", gap: 1.5, alignItems: "flex-start", p: 1.5, borderRadius: `${R.lg}px`,
                  bgcolor: "rgba(255,255,255,.05)", border: "1px solid rgba(255,255,255,.09)", backdropFilter: "blur(6px)",
                }}>
                  <Box aria-hidden sx={{
                    width: 34, height: 34, borderRadius: "10px", flexShrink: 0, display: "grid", placeItems: "center",
                    bgcolor: alpha(accent, 0.18), color: accent, "& svg": { fontSize: 18 },
                  }}>
                    {feature.icon}
                  </Box>
                  <Box sx={{ minWidth: 0 }}>
                    <Typography sx={{ fontWeight: 700, fontSize: 14, lineHeight: 1.35, color: "#fff" }}>{t(feature.title)}</Typography>
                    <Typography sx={{ fontSize: T.body, color: "rgba(255,255,255,.72)", lineHeight: 1.45, mt: 0.25 }}>{t(feature.text)}</Typography>
                  </Box>
                </Box>
              ))}
            </Box>
          </Box>

          <Typography sx={{
            position: "relative", display: "flex", alignItems: "center", gap: 1, fontSize: 12.5, fontWeight: 500,
            color: "rgba(255,255,255,.7)",
          }}>
            <VerifiedUserRounded sx={{ fontSize: 15, color: accent }} />
            {t("Conexión cifrada · Datos aislados por compañía")}
          </Typography>
        </Box>
      )}

      <Box sx={{ position: "relative", display: "flex", flexDirection: "column", minHeight: "100vh", bgcolor: "background.paper" }}>
        {/* Mobiliario de la visita, no del formulario: idioma y apariencia en la esquina. */}
        <Box sx={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 1, px: { xs: 2, sm: 3 }, pt: { xs: 2, sm: 2.5 } }}>
          <Box sx={{ lineHeight: 0 }}>
            {isNarrow && <EbimMark size={28} color={brandText} />}
          </Box>
          <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
            <ToggleButtonGroup
              size="small"
              exclusive
              value={lang}
              onChange={(_, next: string | null) => next && setLang(next as "es" | "en")}
              aria-label={t("Idioma")}
              sx={{
                bgcolor: "background.default", border: 1, borderColor: "divider", borderRadius: R.pill, p: 0.375,
                "& .MuiToggleButton-root": {
                  border: 0, borderRadius: R.pill, px: 1.35, py: 0.2, minHeight: 0,
                  fontSize: T.micro, fontWeight: 800, color: "text.secondary",
                },
                "& .Mui-selected": { bgcolor: (th) => `${alpha(th.palette.primary.main, 0.14)} !important`, color: brandText },
              }}
            >
              <ToggleButton value="es">ES</ToggleButton>
              <ToggleButton value="en">EN</ToggleButton>
            </ToggleButtonGroup>

            <IconButton
              size="small"
              onClick={toggleMode}
              aria-label={mode === "dark" ? t("Modo claro") : t("Modo oscuro")}
              title={mode === "dark" ? t("Modo claro") : t("Modo oscuro")}
              sx={{ bgcolor: "background.default", border: 1, borderColor: "divider", borderRadius: `${R.sm}px` }}
            >
              {mode === "dark" ? <LightModeRounded fontSize="small" /> : <DarkModeRounded fontSize="small" />}
            </IconButton>
          </Box>
        </Box>

        <Box component="main" sx={{
          flex: 1, px: { xs: 3, sm: 7 }, py: { xs: 3, sm: 5 },
          display: "flex", flexDirection: "column", justifyContent: "center", alignItems: "center",
        }}>
          <Box sx={{ width: "100%", maxWidth: 400 }}>
            {children}
          </Box>
        </Box>

        {/* La firma cierra el panel: discreta y legible (AA). */}
        <Box sx={{ display: "flex", alignItems: "center", justifyContent: "center", gap: 1, pb: 3 }}>
          <EbimMark size={16} color={brandText} />
          <Typography sx={{ fontSize: 12, fontWeight: 600, color: "text.secondary" }}>
            {t("eTMS por EBIM · {{year}}", { year: String(new Date().getFullYear()) })}
          </Typography>
        </Box>
      </Box>
    </Box>
  );
}

/** Un campo con su etiqueta encima, no dentro del borde: se lee antes y mientras se escribe. */
export function LabelledField({ id, label, children }: { id: string; label: string; children: ReactNode }) {
  return (
    <Box sx={{ mb: 2.25 }}>
      <Typography
        component="label"
        htmlFor={id}
        sx={{ display: "block", mb: 1, fontSize: T.bodyStrong, fontWeight: 700, color: "text.primary" }}
      >
        {label}
      </Typography>
      {children}
    </Box>
  );
}
