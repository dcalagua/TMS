import { Suspense, useCallback, useEffect, useState } from "react";
import { Outlet, useLocation, useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import {
  AppBar, Box, ButtonBase, Collapse, Drawer, IconButton, List, ListItemButton, ListItemIcon, ListItemText,
  Toolbar, Tooltip, Typography, useMediaQuery, useTheme,
} from "@mui/material";
import { ThemeProvider, lighten } from "@mui/material/styles";
import { keyframes } from "@mui/system";
import {
  MenuRounded, ChevronLeftRounded, ChevronRightRounded, LightModeRounded, DarkModeRounded,
  CorporateFareRounded, ExpandMoreRounded, SearchRounded, KeyboardDoubleArrowLeftRounded,
  KeyboardDoubleArrowRightRounded,
} from "@mui/icons-material";
import { MOTION, R, T, getTheme, SIDEBAR, brandSidebar, type ThemeKey } from "../../theme";
import { useColorMode } from "../../lib/colorMode";
import { t } from "../../lib/i18n";
import { fetchControlTower, type ControlTowerSummaryView } from "../api/controlTowerApi";
import { useCompany } from "../company/CompanyContext";
import { LoadingState } from "./components/states";
import { EbimMark, ProductLockup } from "./EbimLogo";
import { AccountMenu } from "./AccountMenu";
import { AskTmsButton } from "./AskTmsPanel";
import { CommandPalette, Kbd, isMacPlatform, useCommandPaletteShortcut } from "./CommandPalette";
import { CompanySelector } from "./CompanySelector";
import { NotificationsMenu } from "./NotificationsMenu";
import { TenantSuspendedBanner } from "./TenantSuspendedBanner";
import { ConnectivityBanner } from "./ConnectivityBanner";
import { RouteErrorBoundary } from "../errors/RouteErrorBoundary";
import { prefetchRoute } from "../../app/routePrefetch";
import {
  OVERVIEW_NAV, leafAllowed, leafOf, sectionOf, visibleSections, type NavBadgeKey, type NavLeaf, type NavSection,
} from "./navConfig";

const DRAWER_WIDTH = 264;
const RAIL_WIDTH = 72;
const COLLAPSE_KEY = "ebim-sidebar-collapsed";
const GROUPS_KEY = "ebim-nav-groups";
/** Mismo intervalo y clave que el inicio y la torre: los contadores del menú no cuestan otra consulta. */
const TOWER_POLL_MS = 60_000;

/**
 * El texto del menú lateral.
 *
 * Es el mismo valor que `palette.sidebarText`, pero va como constante: el degradado del
 * marco se pinta con un color fijo y no con el papel del tema, así que este par tiene que
 * quedar resuelto aquí y no depender del modo claro/oscuro del lienzo.
 */
const SIDEBAR_TEXT = "rgba(237,247,241,.86)";
const SIDEBAR_MUTED = "rgba(237,247,241,.58)";

/** Grupos que arrancan plegados: los que se mantienen de vez en cuando, no cada día. */
const COLLAPSED_BY_DEFAULT = new Set(["Maestros", "Configuración"]);

/**
 * La entrada de una pantalla: se funde desde transparente y sube unos píxeles.
 *
 * Dos animaciones y no una, porque cada una pide su curva. El desplazamiento frena al final
 * (sale rápido y se asienta); la opacidad va pareja de principio a fin. Sin rebote: es una pista de
 * que el contenido cambió, no un efecto que haya que esperar. Solo opacidad y desplazamiento, que el
 * navegador anima sin recalcular el diseño. El estado final es `transform: none`, así que al
 * terminar no queda ningún transform que cambie cómo se posicionan los `fixed` o `sticky`.
 */
const PAGE_ENTER_MS = MOTION.page;
const pageFade = keyframes`
  from { opacity: 0; }
  to { opacity: 1; }
`;
const pageRise = keyframes`
  from { transform: translateY(6px); }
  to { transform: none; }
`;

function readGroups(): Record<string, boolean> {
  try {
    const raw = localStorage.getItem(GROUPS_KEY);
    return raw ? (JSON.parse(raw) as Record<string, boolean>) : {};
  } catch {
    return {};
  }
}

/** Un contador del menú: «99+» por encima de 99, nada en cero. */
function badgeText(value: number | null | undefined): string | null {
  if (value === null || value === undefined || value <= 0) return null;
  return value > 99 ? "99+" : String(value);
}

/** Tono del contador: rojo lo que pide acción, ámbar lo pendiente, neutro lo informativo. */
const BADGE_TONE: Record<NavBadgeKey, "error" | "warning" | "info"> = {
  tripsOverdue: "error",
  openExceptions: "error",
  ordersUnplanned: "warning",
  tripsInTransit: "info",
};

const BADGE_LABEL: Record<NavBadgeKey, string> = {
  tripsOverdue: "{{n}} viajes vencidos sin salir",
  openExceptions: "{{n}} incidencias abiertas",
  ordersUnplanned: "{{n}} pedidos por planificar",
  tripsInTransit: "{{n}} viajes en ruta",
};

/**
 * El armazón de la aplicación (diseño v2): barra lateral por trabajos, barra superior con la paleta
 * de comandos y el hueco donde vive cada pantalla.
 *
 * La lateral es SIEMPRE oscura y lleva la tinta del tema activo: el marco es identidad de producto y
 * no cambia con el modo, que solo gobierna el lienzo. La barra superior va sobre el papel y separada
 * por una línea, de modo que las migas y el buscador pertenecen al contenido y no al marco.
 *
 * El menú se filtra por capability de la empresa activa. Esconder es solo UX: cada endpoint
 * detrás de cada pantalla vuelve a comprobar el permiso contra el `X-Company-Id` que le llegue.
 */
export function AppLayout() {
  const navigate = useNavigate();
  const location = useLocation();
  const theme = useTheme();
  const isMobile = useMediaQuery(theme.breakpoints.down("md"));
  const isNarrow = useMediaQuery(theme.breakpoints.down("lg"));
  const { mode, toggle: toggleMode, themeKey, brandAccent } = useColorMode();
  const { hasCapability, hasPermission, status, selected, profile } = useCompany();

  // Marco premium: oscuro siempre, tintado por el tema.
  const shellTheme = getTheme("dark", themeKey, brandAccent ?? undefined);
  const shellBg = themeKey === "brand"
    ? (brandAccent ? brandSidebar(brandAccent) : SIDEBAR.forest)
    : SIDEBAR[themeKey as Exclude<ThemeKey, "brand">];

  /** El acento claro del indicador de activo: el del lockup, derivado del tema elegido. */
  const activeAccent = lighten(theme.palette.primary.main, theme.palette.mode === "dark" ? 0.25 : 0.5);

  const [drawerOpen, setDrawerOpen] = useState(!isMobile);
  const [collapsed, setCollapsed] = useState(() => {
    try { return localStorage.getItem(COLLAPSE_KEY) === "1"; } catch { return false; }
  });
  const [groups, setGroups] = useState<Record<string, boolean>>(readGroups);
  const [paletteOpen, setPaletteOpen] = useState(false);
  const openPalette = useCallback(() => setPaletteOpen(true), []);
  useCommandPaletteShortcut(openPalette);

  useEffect(() => {
    try { localStorage.setItem(COLLAPSE_KEY, collapsed ? "1" : "0"); } catch { /* noop */ }
  }, [collapsed]);
  useEffect(() => {
    try { localStorage.setItem(GROUPS_KEY, JSON.stringify(groups)); } catch { /* noop */ }
  }, [groups]);

  // Sincroniza el drawer con el viewport: escritorio → siempre abierto (persistente); móvil →
  // cerrado por defecto. Evita que la lateral quede oculta sin forma de reabrirla al pasar de
  // móvil a escritorio, donde el botón ☰ solo colapsa y no abre.
  useEffect(() => { setDrawerOpen(!isMobile); }, [isMobile]);

  const isCollapsed = collapsed && !isMobile;
  const drawerW = isCollapsed ? RAIL_WIDTH : DRAWER_WIDTH;

  const access = { ready: status === "ready", hasCapability, hasPermission };
  const overview = OVERVIEW_NAV.filter((leaf) => leafAllowed(leaf, access));
  const sections = visibleSections(access);

  // Contadores del menú: el resumen de la torre de control, con la clave del inicio y de la torre.
  const companyId = selected?.id ?? "";
  const canMonitor = status === "ready" && companyId !== "" && hasCapability("TRANSPORT_MONITOR_VIEW");
  const tower = useQuery({
    queryKey: ["control-tower", companyId, ""],
    queryFn: ({ signal }) => fetchControlTower({ companyId, date: undefined, signal }),
    enabled: canMonitor,
    refetchInterval: TOWER_POLL_MS,
    retry: false,
  });
  const summary: ControlTowerSummaryView | undefined = tower.data?.summary;

  // Migas: sección › pantalla, en una sola línea. `leafOf` casa por prefijo, así que
  // `/trips/{id}` sigue diciendo "Viajes" en lugar de quedarse sin título.
  const leaf = leafOf(location.pathname);
  const currentSection = sectionOf(leaf?.to ?? location.pathname);
  const currentTitle = leaf ? t(leaf.label) : "eTMS";

  // El grupo de la pantalla abierta siempre está desplegado, aunque la persona lo plegara.
  const groupOpen = (title: string) =>
    title === currentSection || (groups[title] ?? !COLLAPSED_BY_DEFAULT.has(title));
  const toggleGroup = (title: string) => setGroups((current) => ({ ...current, [title]: !groupOpen(title) }));

  /** Los iconos de la barra superior, sobre papel: neutros en reposo y con realce al pasar. */
  const topIconSx = {
    color: "text.secondary", borderRadius: `${R.sm}px`, width: 36, height: 36,
    transition: `background-color ${MOTION.fast}ms ease, color ${MOTION.fast}ms ease, transform ${MOTION.fast}ms ease`,
    "&:hover": { bgcolor: "action.hover", color: "text.primary" },
    "&:active": { transform: "scale(0.94)" },
    "& svg": { fontSize: 19 },
  };

  const renderBadge = (key: NavBadgeKey | undefined, compact: boolean) => {
    if (!key || !summary) return null;
    const text = badgeText(summary[key] as number | null | undefined);
    if (!text) return null;
    const tone = BADGE_TONE[key];
    const color = tone === "error" ? "#FF8A80" : tone === "warning" ? "#FFD27A" : "#9FD0F2";
    const bg = tone === "error" ? "rgba(255,92,92,.18)" : tone === "warning" ? "rgba(255,193,7,.16)" : "rgba(90,176,238,.16)";
    const label = t(BADGE_LABEL[key], { n: String(summary[key] ?? 0) });
    if (compact) {
      return (
        <Box component="span" role="img" aria-label={label} sx={{
          position: "absolute", top: 6, right: 12, width: 8, height: 8, borderRadius: "50%",
          bgcolor: color, boxShadow: "0 0 0 2px rgba(8,32,28,.9)",
        }} />
      );
    }
    return (
      <Box component="span" aria-label={label} sx={{
        ml: "auto", minWidth: 22, height: 20, px: 0.75, borderRadius: 999, display: "inline-grid", placeItems: "center",
        fontSize: 10.5, fontWeight: 800, fontVariantNumeric: "tabular-nums", color, bgcolor: bg, flexShrink: 0,
      }}>
        {text}
      </Box>
    );
  };

  /**
   * Un ítem del menú, con el icono desnudo.
   *
   * El realce del ítem activo es el fondo del propio enlace y una barra del acento, no una pastilla
   * de color detrás del icono: con cuarenta entradas, cuarenta cuadraditos de colores convierten el
   * menú en una paleta y hacen que el ítem donde uno está deje de destacar.
   */
  const renderItem = (item: NavLeaf) => {
    // La hoja más específica que casa con la ruta: en `/settlement/tolerances` se realza
    // Tolerancias y no también Auditoría de flete, aunque una ruta cuelgue de la otra.
    const active = leafOf(location.pathname)?.to === item.to;
    const button = (
      <ListItemButton
        key={item.to}
        onClick={() => { navigate(item.to); if (isMobile) setDrawerOpen(false); }}
        // Descarga el código de la pantalla al pasar el ratón o el foco: al hacer clic ya está.
        onMouseEnter={() => prefetchRoute(item.to)}
        onFocus={() => prefetchRoute(item.to)}
        selected={active}
        aria-current={active ? "page" : undefined}
        sx={{
          position: "relative",
          mx: "10px", my: "1px", py: 0, minHeight: 36, borderRadius: "9px",
          gap: isCollapsed ? 0 : "11px",
          px: isCollapsed ? 1 : "12px",
          justifyContent: isCollapsed ? "center" : "flex-start",
          color: SIDEBAR_TEXT,
          transition: `background-color ${MOTION.fast}ms ease, color ${MOTION.fast}ms ease`,
          "&:hover": { bgcolor: "rgba(255,255,255,.06)", color: "#fff" },
          // Activo: fondo claro al 10 %, texto blanco, icono en el acento y una barra a la izquierda.
          "&.Mui-selected": {
            bgcolor: "rgba(255,255,255,.10)", color: "#fff",
            "& .MuiListItemIcon-root": { color: activeAccent },
            "&:hover": { bgcolor: "rgba(255,255,255,.14)" },
            "&::before": {
              content: '""', position: "absolute", left: -10, top: "50%", transform: "translateY(-50%)",
              width: 3, height: 20, borderRadius: "0 3px 3px 0", bgcolor: activeAccent,
            },
          },
          "&.Mui-focusVisible": { outline: "2px solid #fff", outlineOffset: "-2px" },
        }}
      >
        <ListItemIcon sx={{
          minWidth: 0, color: "inherit", justifyContent: "center", opacity: active ? 1 : 0.86, "& svg": { fontSize: 19 },
        }}>
          {item.icon}
        </ListItemIcon>
        {!isCollapsed && (
          <ListItemText
            primary={t(item.label)}
            slotProps={{ primary: { noWrap: true, sx: { fontSize: T.bodyStrong, fontWeight: active ? 700 : 500, letterSpacing: "-0.005em" } } }}
          />
        )}
        {renderBadge(item.badge, isCollapsed)}
      </ListItemButton>
    );
    return isCollapsed
      ? <Tooltip key={item.to} title={t(item.label)} placement="right">{button}</Tooltip>
      : button;
  };

  const renderSection = (section: NavSection) => {
    if (isCollapsed) {
      return (
        <Box key={section.title} role="group" aria-label={t(section.title)} sx={{ mb: "4px" }}>
          <Box aria-hidden sx={{ my: 1.1, mx: "auto", width: 22, height: "2px", borderRadius: "4px", bgcolor: "rgba(255,255,255,0.14)" }} />
          {section.items.map(renderItem)}
        </Box>
      );
    }
    const open = groupOpen(section.title);
    const regionId = `nav-group-${section.title}`;
    return (
      <Box key={section.title} sx={{ mb: "2px" }}>
        <ButtonBase
          onClick={() => toggleGroup(section.title)}
          aria-expanded={open}
          aria-controls={regionId}
          sx={{
            width: "calc(100% - 20px)", mx: "10px", mt: "10px", mb: "2px", px: "12px", py: "6px", borderRadius: "8px",
            display: "flex", alignItems: "center", gap: "8px", justifyContent: "flex-start",
            color: SIDEBAR_MUTED, transition: `color ${MOTION.fast}ms ease, background-color ${MOTION.fast}ms ease`,
            "&:hover": { color: SIDEBAR_TEXT, bgcolor: "rgba(255,255,255,.04)" },
            "&.Mui-focusVisible": { outline: "2px solid #fff", outlineOffset: "-2px" },
          }}
        >
          <Typography component="span" sx={{
            textTransform: "uppercase", letterSpacing: ".12em", fontWeight: 800, fontSize: T.micro + 0.5,
            color: "inherit", whiteSpace: "nowrap",
          }}>
            {t(section.title)}
          </Typography>
          <Box aria-hidden sx={{ flex: 1, height: "1px", bgcolor: "rgba(255,255,255,.08)" }} />
          <ExpandMoreRounded aria-hidden sx={{
            fontSize: 16, transition: `transform ${MOTION.base}ms ${MOTION.ease}`, transform: open ? "none" : "rotate(-90deg)",
          }} />
        </ButtonBase>
        <Collapse in={open} timeout={MOTION.base} unmountOnExit={false}>
          <Box id={regionId} role="group" aria-label={t(section.title)}>
            {section.items.map(renderItem)}
          </Box>
        </Collapse>
      </Box>
    );
  };

  const drawer = (
    <ThemeProvider theme={shellTheme}>
      <Box sx={{
        display: "flex", flexDirection: "column", height: "100%", position: "relative",
        background: shellBg, color: SIDEBAR_TEXT,
        // Un brillo muy suave arriba: da profundidad al marco sin volver al degradado saturado.
        "&::before": {
          content: '""', position: "absolute", inset: "0 0 auto 0", height: 220, pointerEvents: "none",
          background: `radial-gradient(120% 80% at 0% 0%, ${lighten(theme.palette.primary.main, 0.1)}26 0%, transparent 70%)`,
        },
      }}>
        {/* Cabecera: la marca y, debajo, la organización a la que se ha entrado. */}
        <Box sx={{
          position: "relative", display: "flex", alignItems: "center", justifyContent: isCollapsed ? "center" : "space-between",
          px: isCollapsed ? 1 : "18px", pt: "18px", pb: "8px",
        }}>
          {isCollapsed ? (
            <EbimMark size={28} color="#fff" animated />
          ) : (
            <>
              <Box sx={{ minWidth: 0, flex: 1 }}>
                <ProductLockup name="eTMS" color="#fff" accentColor={activeAccent} animated />
                <Box sx={{
                  mt: "14px", display: "flex", alignItems: "center", gap: "8px",
                  px: "10px", py: "8px", borderRadius: "10px", bgcolor: "rgba(255,255,255,.05)",
                  border: "1px solid rgba(255,255,255,.07)",
                  fontSize: T.label + 0.5, fontWeight: 600, color: "rgba(255,255,255,.85)",
                }}>
                  <CorporateFareRounded sx={{ fontSize: 16, opacity: 0.75, flexShrink: 0 }} />
                  <Box component="span" sx={{ minWidth: 0, whiteSpace: "nowrap", overflow: "hidden", textOverflow: "ellipsis" }}>
                    {selected?.organization.name ?? t("Organización")}
                  </Box>
                </Box>
              </Box>
              {isMobile && (
                <IconButton onClick={() => setDrawerOpen(false)} size="small" sx={{ color: "inherit", ml: 1 }} aria-label={t("Cerrar menú")}>
                  <ChevronLeftRounded />
                </IconButton>
              )}
            </>
          )}
        </Box>

        {/* Navegación. El pie lleva un degradado anclado con `background-attachment: local`: el
            navegador lo dibuja solo mientras queda contenido debajo y lo retira al llegar al final. */}
        <List
          component="div"
          aria-label={t("Navegación principal")}
          sx={{
            position: "relative", flex: 1, minHeight: 0, pt: "6px", pb: 2, overflowY: "auto", overflowX: "hidden",
            backgroundImage: "linear-gradient(to top, rgba(0,0,0,.28), rgba(0,0,0,0) 34px)",
            backgroundRepeat: "no-repeat",
            backgroundAttachment: "local",
            backgroundPosition: "bottom",
            backgroundSize: "100% 34px",
            scrollbarWidth: "thin",
            scrollbarColor: "transparent transparent",
            "&:hover": { scrollbarColor: "rgba(255,255,255,.24) transparent" },
            "&::-webkit-scrollbar": { width: 6 },
            "&::-webkit-scrollbar-track": { background: "transparent" },
            "&::-webkit-scrollbar-thumb": { background: "transparent", borderRadius: 999 },
            "&:hover::-webkit-scrollbar-thumb": { background: "rgba(255,255,255,.24)" },
          }}
        >
          {overview.map(renderItem)}
          {sections.map(renderSection)}
        </List>

        {/* Pie: plegar el menú en escritorio. En móvil el cajón se cierra con su propio botón. */}
        {!isMobile && (
          <Box sx={{ position: "relative", borderTop: "1px solid rgba(255,255,255,.07)", px: isCollapsed ? 1 : "10px", py: "8px" }}>
            <Tooltip title={isCollapsed ? t("Expandir menú") : t("Contraer menú")} placement="right">
              <ListItemButton
                onClick={() => setCollapsed((value) => !value)}
                aria-label={isCollapsed ? t("Expandir menú") : t("Contraer menú")}
                sx={{
                  minHeight: 36, borderRadius: "9px", px: isCollapsed ? 1 : "12px", gap: "11px", color: SIDEBAR_MUTED,
                  justifyContent: isCollapsed ? "center" : "flex-start",
                  "&:hover": { bgcolor: "rgba(255,255,255,.06)", color: "#fff" },
                }}
              >
                {isCollapsed ? <KeyboardDoubleArrowRightRounded sx={{ fontSize: 19 }} /> : <KeyboardDoubleArrowLeftRounded sx={{ fontSize: 19 }} />}
                {!isCollapsed && (
                  <Typography component="span" sx={{ fontSize: T.body, fontWeight: 600, color: "inherit", flex: 1, minWidth: 0 }} noWrap>
                    {selected?.name ?? profile?.email ?? t("Contraer menú")}
                  </Typography>
                )}
              </ListItemButton>
            </Tooltip>
          </Box>
        )}
      </Box>
    </ThemeProvider>
  );

  const searchHint = isMacPlatform() ? "⌘K" : "Ctrl K";

  return (
    <Box sx={{ display: "flex", minHeight: "100vh" }}>
      <AppBar
        position="fixed"
        elevation={0}
        sx={{
          zIndex: (th) => th.zIndex.drawer + 1,
          bgcolor: (th) => (th.palette.mode === "dark" ? "rgba(23,35,32,.86)" : "rgba(255,255,255,.86)"),
          backdropFilter: "saturate(1.4) blur(10px)",
          color: "text.primary",
          borderBottom: "1px solid",
          borderColor: "divider",
          width: { md: drawerOpen ? `calc(100% - ${drawerW}px)` : "100%" },
          ml: { md: drawerOpen ? `${drawerW}px` : 0 },
          transition: `width ${MOTION.base}ms ${MOTION.easeInOut}, margin-left ${MOTION.base}ms ${MOTION.easeInOut}`,
        }}
      >
        <Toolbar sx={{ minHeight: { xs: 58, md: 60 }, px: { xs: 1.5, md: 3 }, gap: { xs: 0.5, md: 1 } }}>
          <Tooltip title={t("Menú")}>
            <IconButton
              edge="start" sx={{ ...topIconSx, mr: 0.5 }}
              onClick={() => { if (isMobile) setDrawerOpen((v) => !v); else setCollapsed((v) => !v); }}
              aria-label={t("Menú")}
            >
              <MenuRounded />
            </IconButton>
          </Tooltip>

          {/* Migas de pan: sección › pantalla, dos niveles y no más, en un `<nav>` con nombre. */}
          <Box
            component="nav"
            aria-label={t("Ubicación")}
            sx={{
              display: "flex", alignItems: "center", gap: "6px", minWidth: 0,
              fontSize: T.body, color: "text.secondary", mr: 1.5,
            }}
          >
            {currentSection && !isNarrow && (
              <>
                <Box component="span" sx={{ whiteSpace: "nowrap" }}>{t(currentSection)}</Box>
                <ChevronRightRounded sx={{ fontSize: 14 }} aria-hidden />
              </>
            )}
            <Box component="span" aria-current="page" sx={{
              color: "text.primary", fontWeight: 700, fontSize: 15.5, letterSpacing: "-0.01em", whiteSpace: "nowrap",
              overflow: "hidden", textOverflow: "ellipsis",
            }}>
              {currentTitle}
            </Box>
          </Box>

          {/* El ámbito va junto al título: dice sobre qué empresa trabaja la pantalla. */}
          {!isMobile && <CompanySelector />}

          {/* Centro: el disparador de la paleta de comandos. Parece un buscador porque es lo
              primero que se busca; abre la paleta, que además busca registros y pregunta a la IA. */}
          <Box sx={{ flex: 1, display: "flex", justifyContent: "center", minWidth: 0, px: { md: 1 } }}>
            {isMobile ? (
              <Tooltip title={t("Buscar")}>
                <IconButton onClick={openPalette} sx={topIconSx} aria-label={t("Buscar o ejecutar un comando")}>
                  <SearchRounded />
                </IconButton>
              </Tooltip>
            ) : (
              <ButtonBase
                onClick={openPalette}
                aria-label={t("Buscar o ejecutar un comando")}
                aria-keyshortcuts="Control+K Meta+K"
                sx={(th) => ({
                  width: "100%", maxWidth: 520, height: 38, px: 1.5, gap: 1, justifyContent: "flex-start",
                  borderRadius: `${R.md}px`, border: "1px solid", borderColor: "divider",
                  bgcolor: th.palette.mode === "dark" ? "rgba(255,255,255,.04)" : "background.default",
                  color: "text.secondary", fontSize: T.body, fontWeight: 500,
                  transition: `border-color ${MOTION.fast}ms ease, background-color ${MOTION.fast}ms ease, box-shadow ${MOTION.fast}ms ease`,
                  "&:hover": { borderColor: "text.disabled", bgcolor: "background.paper", boxShadow: "0 1px 2px rgba(0,0,0,.04)" },
                })}
              >
                <SearchRounded sx={{ fontSize: 18 }} aria-hidden />
                <Box component="span" sx={{ flex: 1, textAlign: "left", whiteSpace: "nowrap", overflow: "hidden", textOverflow: "ellipsis" }}>
                  {t("Buscar pedidos, viajes, pantallas…")}
                </Box>
                <Kbd>{searchHint}</Kbd>
              </ButtonBase>
            )}
          </Box>

          {/* Derecha: IA, apariencia, avisos y cuenta. */}
          <Box sx={{ display: "flex", alignItems: "center", justifyContent: "flex-end", gap: 0.5, flexShrink: 0 }}>
            {/* «Pregúntale al TMS» (ADR-035, adenda): solo con AI_COPILOT_VIEW. */}
            <AskTmsButton iconSx={topIconSx} variant={isNarrow ? "icon" : "pill"} />

            <Tooltip title={mode === "dark" ? t("Modo claro") : t("Modo oscuro")}>
              <IconButton onClick={toggleMode} sx={topIconSx} aria-label={t("Apariencia")}>
                {mode === "dark" ? <LightModeRounded /> : <DarkModeRounded />}
              </IconButton>
            </Tooltip>

            <NotificationsMenu iconSx={topIconSx} />

            <Box sx={{ width: 6 }} />
            <AccountMenu />
          </Box>
        </Toolbar>
      </AppBar>

      <CommandPalette open={paletteOpen} onClose={() => setPaletteOpen(false)} />

      {/* Barra lateral: temporal en móvil, permanente en escritorio */}
      <Box component="nav" aria-label={t("Menú")} sx={{ width: { md: drawerOpen ? drawerW : 0 }, flexShrink: { md: 0 } }}>
        <Drawer
          variant={isMobile ? "temporary" : "persistent"}
          open={drawerOpen}
          onClose={() => setDrawerOpen(false)}
          ModalProps={{ keepMounted: true }}
          sx={{
            /**
             * En móvil el cajón es modal y va SOBRE la barra superior; en escritorio es
             * persistente y se queda debajo. Se cuenta desde `zIndex.drawer` porque la barra de
             * aquí arriba se sube a `drawer + 1`; los dos valores tienen que moverse juntos.
             */
            ...(isMobile ? { zIndex: (th) => th.zIndex.drawer + 2 } : {}),
            "& .MuiDrawer-paper": {
              width: drawerW, boxSizing: "border-box", border: "none",
              transition: `width ${MOTION.base}ms ${MOTION.easeInOut}`, overflowX: "hidden",
            },
          }}
        >
          {drawer}
        </Drawer>
      </Box>

      <Box
        component="main"
        sx={{
          flexGrow: 1, minWidth: 0, bgcolor: "background.default",
          p: { xs: 2, md: 3 },
          width: { md: drawerOpen ? `calc(100% - ${drawerW}px)` : "100%" },
          transition: `width ${MOTION.base}ms ${MOTION.easeInOut}`,
        }}
      >
        <Toolbar sx={{ minHeight: { xs: 58, md: 60 } }} />
        {/**
         * El contenido tiene un ancho máximo, y se centra al superarlo: 1600 px deja sitio a una
         * tabla de doce columnas y evita las líneas de texto de un metro.
         */}
        <Box sx={{ maxWidth: 1600, mx: "auto", width: "100%" }}>
          {/* Sin red o sin servidor: lo que se ve es de antes, y se dice. */}
          <ConnectivityBanner />
          {/* ADR-021: aviso fijo mientras MasterAdmin tenga suspendida la organización. */}
          <TenantSuspendedBanner company={selected} />
          {/* El límite de error de la pantalla, dentro del armazón: si una pantalla falla al
              pintarse (o su código no se pudo descargar), el menú y la barra siguen ahí y el
              hueco ofrece Reintentar / Volver al inicio. Se reinicia solo al cambiar de ruta. */}
          <RouteErrorBoundary>
            {/* El único límite de Suspense de la app: el armazón se queda mientras se descarga una pantalla. */}
            <Suspense fallback={<LoadingState minHeight="50vh" />}>
              {/* La clave es la ruta y no la URL entera: cambiar de pantalla anima la entrada, pero
                  cambiar un filtro —que vive en el `?`— no la vuelve a montar. Quien pidió al sistema
                  reducir el movimiento no la ve. */}
              <Box key={location.pathname} sx={{
                animation: `${pageFade} ${PAGE_ENTER_MS}ms ease-in-out both, ${pageRise} ${PAGE_ENTER_MS}ms ${MOTION.ease} both`,
                "@media (prefers-reduced-motion: reduce)": { animation: "none" },
              }}>
                <Outlet />
              </Box>
            </Suspense>
          </RouteErrorBoundary>
        </Box>
      </Box>
    </Box>
  );
}

