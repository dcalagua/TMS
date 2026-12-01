import { Suspense, lazy, useMemo, type ReactNode } from "react";
import { useQuery } from "@tanstack/react-query";
import { Link as RouterLink, useNavigate } from "react-router-dom";
import { Alert, Box, Button, ButtonBase, Link, Paper, Skeleton, Typography } from "@mui/material";
import { alpha, useTheme, type Theme } from "@mui/material/styles";
import {
  ArrowForwardRounded, AutoAwesomeRounded, CheckCircleRounded, ChevronRightRounded, DirectionsRunRounded,
  DoneAllRounded, HourglassBottomRounded, InboxRounded, LocalShippingRounded, PriorityHighRounded,
  ReportProblemRounded, RouteRounded, SatelliteAltRounded, ScheduleRounded, TimerRounded, ViewKanbanRounded,
  BlockRounded, PendingActionsRounded, RefreshRounded,
} from "@mui/icons-material";
import { fetchControlTower, type ControlTowerSummaryView } from "../shared/api/controlTowerApi";
import { fetchControlTowerBriefing, type BriefingFindingView, type FindingSeverity } from "../shared/api/intelligenceApi";
import { fetchKpiReport } from "../shared/api/reportingApi";
import { fetchLiveFleet, liveFleetKey } from "../shared/api/liveFleetApi";
import { fetchLocations } from "../shared/api/locationsApi";
import { fetchOrders } from "../shared/api/ordersApi";
import { fetchSystemInfo } from "../shared/api/systemApi";
import { CAPABILITY } from "../shared/api/meApi";
import { useAuth } from "../shared/auth/AuthContext";
import { useCompany } from "../shared/company/CompanyContext";
import { CountUp } from "../shared/ui/components/CountUp";
import { StatusChip } from "../shared/ui/components/StatusChip";
import {
  AI_ACCENT, AI_BORDER, AI_GRADIENT, AI_GRADIENT_SOFT, AiBadge, AiDisclaimer, AiGlyph,
} from "../shared/ui/AiInsightCard";
import { askAi } from "../shared/ui/askAiBus";
import { getLang, t } from "../lib/i18n";
import { fmtDateTime, fmtPercent, fmtQuantity, fmtTime, localeFor } from "../lib/locale";
import { FONT_DISPLAY, MOTION, R, T } from "../theme";
import { aiStatusMessage, findingAction, findingTitle, itemLabel, SEVERITY_TONE, severityLabel } from "./control-tower/copilotFindings";
import { LIVE_STATE_COLOR, LIVE_STATE_LABEL, LIVE_STATE_ORDER, countByState, toMapVehicles } from "./live-map/liveMap";
import { HomeAiWidgets, useHomeValueKpis } from "./home/homeSlots";

/**
 * El mapa de la tarjeta «Flota en ruta», perezoso: Leaflet pesa ~150 kB y el inicio es lo primero
 * que se descarga. Así llega después del resto de la pantalla, y solo si la tarjeta se muestra.
 */
const LiveFleetMap = lazy(() => import("../shared/maps/LiveFleetMap").then((m) => ({ default: m.LiveFleetMap })));

/** Mismo intervalo que la Torre de control: los dos leen la misma consulta y la misma caché. */
const TOWER_POLL_MS = 60_000;

type Tone = "warning" | "info" | "success" | "error" | "neutral";

const SEVERITY_RANK: Record<FindingSeverity, number> = { CRITICAL: 0, HIGH: 1, MEDIUM: 2, LOW: 3 };

/**
 * Inicio (diseño v2): el tablero de un jefe de operaciones al empezar el turno.
 *
 * De arriba abajo, en el orden en que se lee un turno:
 * 1. **Saludo y acciones rápidas** — quién, qué empresa, qué día, y los tres atajos del día.
 * 2. **Resumen del turno por IA** — el briefing del copiloto (mismo endpoint y clave de caché que la
 *    torre de control), con sus hallazgos principales. Solo con `AI_COPILOT_VIEW`.
 * 3. **KPIs** — puntualidad (7 días, del reporte de KPIs), viajes en ruta, pedidos por planificar,
 *    incidencias abiertas y km ahorrados. Cada cifra es un número que el backend ya calculó.
 * 4. **Flota en ruta** (mini mapa) y **Atención ahora** (riesgos, diferencias, vencimientos).
 * 5. **Flujo de pedidos** y **Hoy en la operación**.
 * 6. **Centro de IA**: `AiValueSummaryCard` y `AiInsightsFeed` (ver `home/homeSlots.tsx`), y los km
 *    ahorrados de la fila de KPIs salen del mismo informe de «Valor generado».
 *
 * Todo carga con esqueletos de su forma final, y cada bloque desaparece si la cuenta no puede ver
 * su dato: esconder es UX, el backend vuelve a comprobar cada llamada.
 */
export function DashboardPage() {
  const { user } = useAuth();
  const { profile, selected, hasCapability, hasPermission, status: companyStatus } = useCompany();

  const backend = useQuery({
    queryKey: ["system", "info"],
    queryFn: ({ signal }) => fetchSystemInfo(signal),
    retry: false,
  });

  const companyId = selected?.id ?? "";
  const ready = Boolean(companyId) && companyStatus === "ready";
  const canSeeOrders = hasCapability("ORDERS_VIEW");
  const canMonitor = hasCapability("TRANSPORT_MONITOR_VIEW");
  const canAi = hasCapability(CAPABILITY.AI_COPILOT_VIEW);

  /** Un conteo, pedido tan barato como la API lo permite. */
  function useCount(key: string, enabled: boolean, run: (signal: AbortSignal) => Promise<{ totalElements: number }>) {
    return useQuery({
      queryKey: ["kpi", key, companyId],
      queryFn: ({ signal }) => run(signal),
      enabled: ready && enabled,
      select: (page) => page.totalElements,
      staleTime: 30_000,
    });
  }

  const ordersReady = useCount("orders-ready", canSeeOrders, (signal) =>
    fetchOrders({ companyId, size: 1, status: "READY_FOR_PLANNING", signal }));
  const ordersNotReady = useCount("orders-not-ready", canSeeOrders, (signal) =>
    fetchOrders({ companyId, size: 1, status: "NOT_READY", signal }));
  const ordersPlanned = useCount("orders-planned", canSeeOrders, (signal) =>
    fetchOrders({ companyId, size: 1, status: "PLANNED", signal }));
  // Una empresa sin ninguna ubicación acaba de llegar: lo primero es traer sus maestros.
  const canImport = hasPermission("masterdata.location:manage");
  const anyLocation = useCount("locations-any", canImport, (signal) => fetchLocations({ companyId, size: 1, signal }));

  // Misma clave que ControlTowerPage con el día por defecto ("" = hoy para el backend).
  const tower = useQuery({
    queryKey: ["control-tower", companyId, ""],
    queryFn: ({ signal }) => fetchControlTower({ companyId, date: undefined, signal }),
    enabled: ready && canMonitor,
    refetchInterval: TOWER_POLL_MS,
  });

  // Misma clave que el copiloto de la torre: abrir la torre después no repite la consulta.
  const briefing = useQuery({
    queryKey: ["intelligence", "briefing", companyId, ""],
    queryFn: ({ signal }) => fetchControlTowerBriefing(companyId, undefined, signal),
    enabled: ready && canAi,
    retry: false,
    staleTime: 5 * 60_000,
  });

  // Puntualidad de los últimos 7 días: el reporte de KPIs decide qué es «a tiempo» (KpiRate).
  const kpis = useQuery({
    queryKey: ["home", "kpis-7d", companyId],
    queryFn: ({ signal }) => {
      const to = new Date();
      const from = new Date(to.getTime() - 6 * 86_400_000);
      return fetchKpiReport({ companyId, from: from.toISOString().slice(0, 10), to: to.toISOString().slice(0, 10), signal });
    },
    enabled: ready && canMonitor,
    retry: false,
    staleTime: 5 * 60_000,
  });

  const value = useHomeValueKpis();
  const summary = tower.data?.summary;

  const now = new Date();
  const today = new Intl.DateTimeFormat(localeFor(getLang()), {
    weekday: "long", day: "numeric", month: "long", timeZone: selected?.timeZone,
  }).format(now);
  const hour = Number(new Intl.DateTimeFormat("en-GB", { hour: "numeric", hourCycle: "h23", timeZone: selected?.timeZone }).format(now));
  const greeting = hour < 12 ? t("Buenos días") : hour < 19 ? t("Buenas tardes") : t("Buenas noches");
  const firstName = (profile?.fullName || "").split(" ")[0] || user?.email || "";

  const onTime = kpis.data?.service.onTimeServicePercent ?? kpis.data?.shipments.onTimeDeparturePercent ?? null;

  return (
    <Box sx={{ display: "grid", gap: { xs: 2, md: 2.5 } }}>
      {/* 1 · Saludo, contexto y acciones rápidas */}
      <HomeHero
        dateLabel={today}
        greeting={selected ? `${greeting}, ${firstName}` : t("Hola, {{name}}", { name: firstName })}
        companyName={selected?.name}
        apiStatus={backend.isError ? "down" : backend.isSuccess ? "up" : "checking"}
        actions={(
          <QuickActions
            canAiOrders={canSeeOrders && hasPermission("orders.order:manage") && hasPermission("intelligence.copilot:read")}
            canPlan={hasCapability("PLANNING_VIEW")}
            canMonitor={canMonitor}
          />
        )}
      />

      {!selected && (
        <Alert severity="info">{t("Todavía no hay una empresa seleccionada.")}</Alert>
      )}

      {backend.isError && (
        <Alert severity="warning">
          {t("No se pudo contactar con el backend. Revisa que esté levantado y que VITE_API_BASE_URL apunte a él.")}
        </Alert>
      )}

      {/* Empresa vacía: la bienvenida de la «Importación inteligente» va antes que todo lo demás. */}
      {canImport && ready && anyLocation.data === 0 && <OnboardingImportCard />}

      {/* 2 · Resumen del turno por IA */}
      {canAi && ready && (
        <ShiftBriefingCard
          loading={briefing.isPending}
          error={briefing.isError}
          summary={briefing.data?.summary ?? null}
          statusMessage={briefing.data ? aiStatusMessage(briefing.data.aiStatus) : null}
          generatedAt={briefing.data?.generatedAt}
          model={briefing.data?.aiModel}
          cached={briefing.data?.aiCached}
          findings={briefing.data?.findings ?? []}
          onRefresh={() => void briefing.refetch()}
        />
      )}

      {/* 3 · KPIs */}
      {(canMonitor || canSeeOrders) && ready && (
        <Box
          component="section"
          aria-label={t("Indicadores clave")}
          sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "repeat(2, minmax(0,1fr))", md: "repeat(3, minmax(0,1fr))", lg: "repeat(5, minmax(0,1fr))" } }}
        >
          {canMonitor && (
            <StatTile
              label={t("Puntualidad")} sub={t("Entregas dentro de ventana · 7 días")}
              icon={<TimerRounded />} tone="success"
              value={onTime === null ? null : fmtPercent(onTime, 1)} loading={kpis.isPending}
              progress={onTime ?? undefined} to="/reporting"
            />
          )}
          {canMonitor && (
            <StatTile
              label={t("Viajes en ruta")} sub={summary ? t("{{n}} completados hoy", { n: fmtQuantity(summary.tripsCompleted) }) : t("Hoy")}
              icon={<LocalShippingRounded />} tone="info" live
              value={summary ? fmtQuantity(summary.tripsInTransit) : null} loading={tower.isPending} to="/live-map"
            />
          )}
          {canSeeOrders && (
            <StatTile
              label={t("Pedidos por planificar")} sub={t("Liberados y listos para un viaje")}
              icon={<InboxRounded />} tone="warning"
              value={ordersReady.data === undefined ? null : fmtQuantity(ordersReady.data)} loading={ordersReady.isPending}
              to={hasCapability("PLANNING_VIEW") ? "/planning" : "/orders"}
            />
          )}
          {canMonitor && (
            <StatTile
              label={t("Incidencias abiertas")} sub={t("En envíos de hoy")}
              icon={<ReportProblemRounded />} tone={(summary?.openExceptions ?? 0) > 0 ? "error" : "neutral"}
              value={summary ? fmtQuantity(summary.openExceptions) : null} loading={tower.isPending} to="/control-tower"
            />
          )}
          <StatTile
            label={t("Km ahorrados")}
            sub={value.kmSaved === undefined ? t("Se mide al optimizar secuencias") : t("Valor generado · 30 días")}
            icon={<RouteRounded />} tone="success"
            value={value.kmSaved === undefined || value.kmSaved === null ? null : fmtQuantity(Math.round(value.kmSaved))}
            loading={value.loading} to={hasCapability("PLANNING_VIEW") ? "/planning" : undefined}
          />
        </Box>
      )}

      {/* 4 · Flota en ruta + Atención ahora */}
      {canMonitor && ready && (
        <Box sx={{ display: "grid", gap: 2, alignItems: "stretch", gridTemplateColumns: { xs: "1fr", lg: "minmax(0,1.55fr) minmax(0,1fr)" } }}>
          <LiveFleetCard companyId={companyId} />
          <AttentionCard
            loading={tower.isPending || (canAi && briefing.isPending)}
            error={tower.isError}
            summary={summary}
            findings={canAi ? briefing.data?.findings : undefined}
          />
        </Box>
      )}

      {/* 6 · Centro de IA en el inicio: «Valor generado» y el hilo de hallazgos (ADR-035, adenda «AI hub»). */}
      {ready && <HomeAiWidgets />}

      {/* 5 · Flujo de pedidos + Hoy en la operación */}
      {(canSeeOrders || canMonitor) && ready && (
        <Box sx={{ display: "grid", gap: 2, alignItems: "start", gridTemplateColumns: { xs: "1fr", lg: canSeeOrders && canMonitor ? "minmax(0,1.55fr) minmax(0,1fr)" : "1fr" } }}>
          {canSeeOrders && (
            <OrderFlowCard
              notReady={ordersNotReady.data}
              ready={ordersReady.data}
              planned={ordersPlanned.data}
              loading={ordersReady.isPending || ordersNotReady.isPending || ordersPlanned.isPending}
              canSchedule={hasCapability("ORDERS_VIEW")}
              canPlan={hasCapability("PLANNING_VIEW")}
              canSeeTrips={hasCapability("TRIPS_VIEW")}
            />
          )}
          {canMonitor && (
            <TodayCard
              loading={tower.isPending}
              error={tower.isError}
              generatedAt={tower.data?.generatedAt}
              inTransit={summary?.tripsInTransit}
              scheduled={summary?.tripsScheduled}
              completed={summary?.tripsCompleted}
            />
          )}
        </Box>
      )}
    </Box>
  );
}

/* ─────────────────────────────── piezas ─────────────────────────────── */

function toneMain(theme: Theme, tone: Tone): string {
  return tone === "neutral" ? theme.palette.text.secondary : theme.palette[tone].main;
}

/**
 * La bienvenida de una empresa vacía (sin ninguna ubicación): traer los maestros desde Drivin u otro
 * sistema con la «Importación inteligente», empezando por los clientes. Solo con permiso de gestionar
 * ubicaciones, que es lo que pide el asistente para empezar.
 */
function OnboardingImportCard() {
  return (
    <Paper
      component="section"
      variant="outlined"
      aria-label={t("Empiece trayendo sus maestros")}
      sx={{
        position: "relative", overflow: "hidden", borderRadius: `${R.xl - 2}px`, borderColor: AI_BORDER,
        background: AI_GRADIENT_SOFT, p: { xs: 2, md: 2.5 },
        "&::before": { content: '""', position: "absolute", inset: "0 0 auto 0", height: 3, background: AI_GRADIENT },
      }}
    >
      <Box sx={{ display: "flex", alignItems: "flex-start", gap: 1.5, flexWrap: "wrap" }}>
        <AiGlyph size={36} />
        <Box sx={{ flex: 1, minWidth: 240 }}>
          <Typography component="h2" sx={{ fontFamily: FONT_DISPLAY, fontWeight: 800, fontSize: 17, letterSpacing: "-0.01em" }}>
            {t("Empiece trayendo sus maestros")}
          </Typography>
          <Typography sx={{ fontSize: T.bodyStrong, color: "text.secondary", mt: 0.5, maxWidth: 720 }}>
            {t("¿Viene de Drivin u otro sistema? Suba su exportación de clientes, flota o conductores: la IA propone el mapeo de columnas, TMS valida cada fila y usted confirma.")}
          </Typography>
        </Box>
        <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap", alignSelf: "center" }}>
          <Button
            variant="contained" component={RouterLink} to="/masters/smart-import?target=CUSTOMERS"
            sx={{ background: AI_GRADIENT, color: "#fff", "&:hover": { background: AI_GRADIENT, filter: "brightness(1.06)" } }}
          >
            {t("Importar clientes")}
          </Button>
          <Button variant="outlined" component={RouterLink} to="/masters/smart-import">
            {t("Ver qué se puede importar")}
          </Button>
        </Box>
      </Box>
    </Paper>
  );
}

function Card({ children, sx, component, ariaLabel }: { children: ReactNode; sx?: object; component?: "section" | "div"; ariaLabel?: string }) {
  return (
    <Paper
      variant="outlined"
      component={component ?? "section"}
      aria-label={ariaLabel}
      sx={{ p: { xs: 2, md: 2.5 }, borderRadius: `${R.xl - 2}px`, display: "flex", flexDirection: "column", gap: 2, minWidth: 0, ...sx }}
    >
      {children}
    </Paper>
  );
}

function IconBox({ tone, size = 34, children }: { tone: Tone; size?: number; children: ReactNode }) {
  const theme = useTheme();
  const main = toneMain(theme, tone);
  return (
    <Box aria-hidden sx={{
      width: size, height: size, flexShrink: 0, borderRadius: "10px", display: "grid", placeItems: "center",
      bgcolor: alpha(main, theme.palette.mode === "dark" ? 0.2 : 0.12), color: main,
      "& svg": { fontSize: Math.round(size * 0.53) },
    }}>
      {children}
    </Box>
  );
}

function GoLink({ to, children }: { to: string; children: ReactNode }) {
  return (
    <Link
      component={RouterLink}
      to={to}
      underline="hover"
      sx={{
        display: "inline-flex", alignItems: "center", gap: 0.5, alignSelf: "flex-start", whiteSpace: "nowrap",
        fontSize: T.bodyStrong - 1, fontWeight: 700, color: "accentDeep",
        "& svg": { transition: `transform ${MOTION.fast}ms ease` }, "&:hover svg": { transform: "translateX(2px)" },
      }}
    >
      {children}
      <ArrowForwardRounded sx={{ fontSize: 15 }} aria-hidden />
    </Link>
  );
}

function BigValue({ value, loading, size = 32 }: { value?: number; loading: boolean; size?: number }) {
  if (loading) return <Skeleton variant="text" width={64} sx={{ fontSize: size }} />;
  return (
    <Typography sx={{
      fontFamily: FONT_DISPLAY, fontSize: size, fontWeight: 800, letterSpacing: "-0.03em", lineHeight: 1,
      fontVariantNumeric: "tabular-nums",
    }}>
      <CountUp value={value === undefined ? "-" : fmtQuantity(value)} />
    </Typography>
  );
}

function CardHeader({ title, subtitle, action, icon }: { title: string; subtitle?: string; action?: ReactNode; icon?: ReactNode }) {
  return (
    <Box sx={{ display: "flex", alignItems: "flex-start", gap: 1.25 }}>
      {icon}
      <Box sx={{ flex: 1, minWidth: 0 }}>
        <Typography component="h2" sx={{ fontFamily: FONT_DISPLAY, fontSize: 16, fontWeight: 800, letterSpacing: "-0.01em" }}>{title}</Typography>
        {subtitle && <Typography sx={{ fontSize: T.body - 0.5, color: "text.secondary" }}>{subtitle}</Typography>}
      </Box>
      {action}
    </Box>
  );
}

/** El saludo: fecha, nombre, empresa y las acciones rápidas del día. */
function HomeHero({ dateLabel, greeting, companyName, apiStatus, actions }: {
  dateLabel: string; greeting: string; companyName?: string; apiStatus: "up" | "down" | "checking"; actions: ReactNode;
}) {
  const theme = useTheme();
  const dark = theme.palette.mode === "dark";
  return (
    <Box
      component="header"
      sx={{
        position: "relative", overflow: "hidden", borderRadius: `${R.xl}px`, border: "1px solid", borderColor: "divider",
        px: { xs: 2.25, md: 3.5 }, py: { xs: 2.25, md: 3 },
        bgcolor: "background.paper",
        backgroundImage: dark
          ? `radial-gradient(90% 140% at 100% 0%, ${alpha(theme.palette.primary.main, 0.16)} 0%, transparent 60%)`
          : `radial-gradient(90% 140% at 100% 0%, ${alpha(theme.palette.primary.main, 0.10)} 0%, transparent 60%)`,
        display: "flex", alignItems: { xs: "flex-start", lg: "center" }, gap: 2.5, flexDirection: { xs: "column", lg: "row" },
      }}
    >
      {/* Ruta decorativa: una línea punteada con tres paradas, la firma visual del producto. */}
      <Box component="svg" aria-hidden viewBox="0 0 420 120" sx={{
        position: "absolute", right: -30, bottom: -46, width: 420, height: 120, opacity: dark ? 0.3 : 0.42,
        display: { xs: "none", md: "block" }, pointerEvents: "none",
      }}>
        <path d="M10 100 C 90 20, 170 120, 250 60 S 380 30, 410 70" fill="none" stroke={alpha(theme.palette.primary.main, 0.45)} strokeWidth="2" strokeDasharray="4 7" strokeLinecap="round" />
        {[[10, 100], [250, 60], [410, 70]].map(([cx, cy]) => (
          <circle key={`${cx}`} cx={cx} cy={cy} r="5" fill={theme.palette.background.paper} stroke={alpha(theme.palette.primary.main, 0.6)} strokeWidth="2" />
        ))}
      </Box>

      <Box sx={{ flex: 1, minWidth: 0, position: "relative" }}>
        <Typography sx={{
          fontSize: T.label, fontWeight: 800, letterSpacing: ".14em", textTransform: "uppercase", color: "accentDeep", mb: 0.75,
        }}>
          {dateLabel}
        </Typography>
        <Typography component="h1" sx={{
          fontFamily: FONT_DISPLAY, fontSize: { xs: 24, md: 30 }, fontWeight: 800, letterSpacing: "-0.03em", lineHeight: 1.12,
        }}>
          {greeting}
        </Typography>
        <Box sx={{ display: "flex", alignItems: "center", gap: 1.25, mt: 1, flexWrap: "wrap", color: "text.secondary", fontSize: T.bodyStrong }}>
          {companyName && <span>{companyName}</span>}
          {apiStatus === "down"
            ? <StatusChip label={t("API no disponible")} tone="overdue" />
            : apiStatus === "up"
              ? <StatusChip label={t("Sistema operativo")} tone="done" />
              : <StatusChip label={t("Comprobando API")} tone="neutral" />}
        </Box>
      </Box>
      <Box sx={{ position: "relative", width: { xs: "100%", lg: "auto" } }}>{actions}</Box>
    </Box>
  );
}

function QuickActions({ canAiOrders, canPlan, canMonitor }: { canAiOrders: boolean; canPlan: boolean; canMonitor: boolean }) {
  const navigate = useNavigate();
  const actions: Array<{ key: string; label: string; icon: ReactNode; to: string; ai?: boolean }> = [];
  if (canAiOrders) actions.push({ key: "ai", label: t("Crear pedidos con IA"), icon: <AutoAwesomeRounded />, to: "/orders?intake=ai", ai: true });
  if (canPlan) actions.push({ key: "plan", label: t("Optimizar plan"), icon: <ViewKanbanRounded />, to: "/planning" });
  if (canMonitor) actions.push({ key: "map", label: t("Mapa en vivo"), icon: <SatelliteAltRounded />, to: "/live-map" });
  if (actions.length === 0) return null;
  return (
    <Box component="nav" aria-label={t("Acciones rápidas")} sx={{
      display: "grid", gap: 1, gridTemplateColumns: { xs: "1fr", sm: `repeat(${actions.length}, minmax(0, auto))` },
    }}>
      {actions.map((action) => (
        <Button
          key={action.key}
          onClick={() => navigate(action.to)}
          variant={action.ai ? "contained" : "outlined"}
          startIcon={action.icon}
          sx={action.ai ? {
            background: AI_GRADIENT, color: "#fff", whiteSpace: "nowrap",
            boxShadow: "0 8px 20px -10px rgba(91,63,208,.7)",
            "&:hover": { background: AI_GRADIENT, filter: "brightness(1.06)", boxShadow: "0 10px 24px -10px rgba(91,63,208,.8)" },
          } : { whiteSpace: "nowrap" }}
        >
          {action.label}
        </Button>
      ))}
    </Box>
  );
}

/** El resumen del turno que redacta la IA, con sus tres hallazgos principales. */
function ShiftBriefingCard(props: {
  loading: boolean; error: boolean; summary: string | null; statusMessage: string | null;
  generatedAt?: string; model?: string | null; cached?: boolean; findings: BriefingFindingView[]; onRefresh: () => void;
}) {
  const top = [...props.findings].sort((a, b) => SEVERITY_RANK[a.severity] - SEVERITY_RANK[b.severity]).slice(0, 3);
  return (
    <Paper
      component="section"
      variant="outlined"
      aria-label={t("Resumen del turno por IA")}
      aria-busy={props.loading}
      sx={{
        position: "relative", overflow: "hidden", borderRadius: `${R.xl - 2}px`, borderColor: AI_BORDER,
        background: AI_GRADIENT_SOFT, p: { xs: 2, md: 2.5 }, display: "grid", gap: 1.5,
        "&::before": { content: '""', position: "absolute", inset: "0 0 auto 0", height: 3, background: AI_GRADIENT },
      }}
    >
      <Box sx={{ display: "flex", alignItems: "center", gap: 1.25, flexWrap: "wrap" }}>
        <AiGlyph size={32} />
        <Box sx={{ flex: 1, minWidth: 0 }}>
          <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
            <Typography component="h2" sx={{ fontFamily: FONT_DISPLAY, fontSize: 16, fontWeight: 800, letterSpacing: "-0.01em" }}>
              {t("Resumen del turno")}
            </Typography>
            <AiBadge />
          </Box>
          <Typography sx={{ fontSize: T.label + 1, color: "text.secondary" }}>
            {props.generatedAt ? t("Calculado a las {{time}}", { time: fmtTime(props.generatedAt) }) : t("Copiloto de la torre de control")}
          </Typography>
        </Box>
        <Box sx={{ display: "flex", gap: 0.5, width: { xs: "100%", sm: "auto" }, ml: { xs: -0.75, sm: 0 } }}>
          <Button size="small" startIcon={<RefreshRounded />} onClick={props.onRefresh} disabled={props.loading} sx={{ color: AI_ACCENT }}>
            {t("Actualizar")}
          </Button>
          <Button size="small" onClick={() => askAi(t("¿Qué es lo más urgente de este turno y qué hago primero?"))} startIcon={<AutoAwesomeRounded />} sx={{ color: AI_ACCENT }}>
            {t("Preguntar")}
          </Button>
        </Box>
      </Box>

      {props.loading ? (
        <Box>
          <Skeleton width="96%" />
          <Skeleton width="88%" />
          <Skeleton width="60%" />
        </Box>
      ) : props.error ? (
        <Alert severity="info" variant="outlined">{t("No se pudo cargar el resumen del turno.")}</Alert>
      ) : props.summary ? (
        <Box>
          <Typography sx={{ fontSize: { xs: 14, md: 15 }, lineHeight: 1.65, color: "text.primary", maxWidth: 1100 }}>
            {props.summary}
          </Typography>
          <AiDisclaimer model={props.model} cached={props.cached} />
        </Box>
      ) : props.statusMessage ? (
        <Alert severity="info" variant="outlined" sx={{ py: 0 }}>{props.statusMessage}</Alert>
      ) : null}

      {!props.loading && top.length > 0 && (
        <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap" }}>
          {top.map((finding) => (
            <ButtonBase
              key={finding.code}
              component={RouterLink}
              to={finding.link ?? "/control-tower"}
              sx={(th) => ({
                display: "inline-flex", alignItems: "center", gap: 1, px: 1.25, py: 0.75, borderRadius: 999,
                bgcolor: th.palette.background.paper, border: "1px solid", borderColor: "divider",
                fontSize: T.body, fontWeight: 600, color: "text.primary",
                transition: `border-color ${MOTION.fast}ms ease, transform ${MOTION.fast}ms ease`,
                "&:hover": { borderColor: AI_BORDER, transform: "translateY(-1px)" },
              })}
            >
              <StatusChip label={severityLabel(finding.severity)} tone={SEVERITY_TONE[finding.severity]} />
              <span>{findingTitle(finding.code)}</span>
              <Box component="span" sx={{ fontWeight: 800, fontVariantNumeric: "tabular-nums" }}>{fmtQuantity(finding.count)}</Box>
              <ChevronRightRounded sx={{ fontSize: 16, color: "text.secondary" }} aria-hidden />
            </ButtonBase>
          ))}
        </Box>
      )}
    </Paper>
  );
}

/** Una cifra de la fila de KPIs: etiqueta, número grande (cuenta desde 0) y una línea de contexto. */
function StatTile({ label, sub, icon, tone, value, loading, to, progress, live }: {
  label: string; sub: string; icon: ReactNode; tone: Tone; value: string | null; loading: boolean;
  to?: string; progress?: number; live?: boolean;
}) {
  const theme = useTheme();
  const main = toneMain(theme, tone);
  const body = (
    <>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1, width: "100%" }}>
        <IconBox tone={tone} size={32}>{icon}</IconBox>
        <Typography sx={{ flex: 1, minWidth: 0, fontSize: T.body, fontWeight: 700, color: "text.secondary", lineHeight: 1.25 }}>
          {label}
        </Typography>
        {live && (
          <Box component="span" aria-hidden sx={{
            width: 8, height: 8, borderRadius: "50%", bgcolor: "success.main", flexShrink: 0,
            boxShadow: `0 0 0 0 ${alpha(theme.palette.success.main, 0.5)}`,
            animation: "tmsPulse 1.8s ease-out infinite",
            "@keyframes tmsPulse": {
              "0%": { boxShadow: `0 0 0 0 ${alpha(theme.palette.success.main, 0.45)}` },
              "100%": { boxShadow: `0 0 0 8px ${alpha(theme.palette.success.main, 0)}` },
            },
            "@media (prefers-reduced-motion: reduce)": { animation: "none" },
          }} />
        )}
      </Box>
      <Box sx={{
        mt: 1.5, fontFamily: FONT_DISPLAY, fontWeight: 800, fontSize: { xs: 26, md: 30 }, letterSpacing: "-0.035em", lineHeight: 1,
        fontVariantNumeric: "tabular-nums", color: tone === "error" ? "error.main" : "text.primary", minHeight: 30,
      }}>
        {loading ? <Skeleton width={72} height={34} /> : value === null ? <Box component="span" sx={{ color: "text.disabled" }}>—</Box> : <CountUp value={value} />}
      </Box>
      {typeof progress === "number" && !loading && (
        <Box aria-hidden sx={{ mt: 1.25, height: 5, borderRadius: 999, bgcolor: alpha(main, 0.14), overflow: "hidden", width: "100%" }}>
          <Box sx={{ width: `${Math.max(0, Math.min(100, progress))}%`, height: "100%", borderRadius: 999, bgcolor: main }} />
        </Box>
      )}
      <Typography sx={{ mt: 1, fontSize: T.label + 1, color: "text.secondary", lineHeight: 1.35 }} noWrap>{sub}</Typography>
    </>
  );
  const sx = {
    p: 2, borderRadius: `${R.lg}px`, border: "1px solid", borderColor: "divider", bgcolor: "background.paper",
    display: "flex", flexDirection: "column", alignItems: "flex-start", textAlign: "left", minWidth: 0,
    transition: `border-color ${MOTION.fast}ms ease, box-shadow ${MOTION.base}ms ease, transform ${MOTION.base}ms ${MOTION.ease}`,
  } as const;
  if (!to) return <Box sx={sx}>{body}</Box>;
  return (
    <ButtonBase
      component={RouterLink} to={to} aria-label={`${label}: ${value ?? "—"}`}
      sx={{
        ...sx,
        "&:hover": { borderColor: alpha(main, 0.55), boxShadow: `0 10px 24px -18px ${alpha(main, 0.9)}`, transform: "translateY(-1px)" },
        "@media (prefers-reduced-motion: reduce)": { "&:hover": { transform: "none" } },
      }}
    >
      {body}
    </ButtonBase>
  );
}

/** La flota en ruta en pequeño: el mapa y cuántos hay en cada estado. Si falla, lo dice y sigue. */
function LiveFleetCard({ companyId }: { companyId: string }) {
  const query = useQuery({
    queryKey: liveFleetKey(companyId),
    queryFn: ({ signal }) => fetchLiveFleet(companyId, signal),
    enabled: companyId !== "",
    retry: false,
    refetchInterval: (q) => (q.state.data?.refreshSeconds ?? 25) * 1000,
  });
  const vehicles = useMemo(() => query.data?.vehicles ?? [], [query.data]);
  const mapVehicles = useMemo(() => toMapVehicles(vehicles), [vehicles]);
  const counts = useMemo(() => countByState(vehicles), [vehicles]);

  return (
    <Card sx={{ p: 0, gap: 0, overflow: "hidden" }} ariaLabel={t("Flota en ruta")}>
      <Box sx={{ p: { xs: 2, md: 2.5 }, pb: 1.5 }}>
        <CardHeader
          icon={<IconBox tone="info"><SatelliteAltRounded /></IconBox>}
          title={t("Flota en ruta")}
          subtitle={query.data ? t("Actualizado a las {{time}}", { time: fmtTime(query.data.generatedAt) }) : t("Posiciones en vivo")}
          action={<GoLink to="/live-map">{t("Abrir mapa en vivo")}</GoLink>}
        />
      </Box>
      <Box sx={{ position: "relative", minHeight: 300, flex: 1, borderTop: "1px solid", borderColor: "divider" }}>
        {query.isPending ? (
          <Skeleton variant="rectangular" height={300} sx={{ borderRadius: 0 }} />
        ) : query.isError ? (
          <Box sx={{ p: 3 }}><Alert severity="info" variant="outlined">{t("El mapa en vivo no está disponible ahora mismo.")}</Alert></Box>
        ) : (
          <>
            <Suspense fallback={<Skeleton variant="rectangular" height={320} sx={{ borderRadius: 0 }} />}>
              <LiveFleetMap vehicles={mapVehicles} compact height={320} />
            </Suspense>
            {/* Leyenda flotante: el conteo por estado sobre el propio mapa. */}
            <Box sx={(th) => ({
              position: "absolute", left: 12, bottom: 12, zIndex: 500, display: "flex", gap: 1.25, flexWrap: "wrap",
              px: 1.25, py: 0.75, borderRadius: `${R.md}px`, border: "1px solid", borderColor: "divider",
              bgcolor: alpha(th.palette.background.paper, 0.92), backdropFilter: "blur(6px)", maxWidth: "calc(100% - 24px)",
            })}>
              <Typography sx={{ fontSize: T.label + 1, fontWeight: 800 }}>
                {t("{{n}} en ruta", { n: fmtQuantity(vehicles.length) })}
              </Typography>
              {LIVE_STATE_ORDER.filter((state) => counts[state] > 0).map((state) => (
                <Box key={state} sx={{ display: "flex", alignItems: "center", gap: 0.5 }}>
                  <Box aria-hidden sx={{ width: 8, height: 8, borderRadius: "50%", bgcolor: LIVE_STATE_COLOR[state] }} />
                  <Typography sx={{ fontSize: T.label + 1, color: "text.secondary" }}>
                    {t(LIVE_STATE_LABEL[state])} <Box component="b" sx={{ color: "text.primary" }}>{counts[state]}</Box>
                  </Typography>
                </Box>
              ))}
            </Box>
          </>
        )}
      </Box>
    </Card>
  );
}

/**
 * «Atención ahora»: con IA, los hallazgos del copiloto por gravedad (riesgos de retraso,
 * diferencias de factura, documentos por vencer…), cada uno con su atajo; sin IA, las cifras del
 * resumen de la torre que piden acción. Cada fila es una cifra distinta y no se suman entre sí.
 */
function AttentionCard(props: {
  loading: boolean; error: boolean; summary?: ControlTowerSummaryView; findings?: BriefingFindingView[];
}) {
  const s = props.summary;
  const findings = (props.findings ?? [])
    .filter((finding) => finding.count > 0)
    .sort((a, b) => SEVERITY_RANK[a.severity] - SEVERITY_RANK[b.severity])
    .slice(0, 6);

  const fallback: Array<{ icon: ReactNode; label: string; help: string; value?: number; tone: Tone }> = [
    { icon: <HourglassBottomRounded />, label: t("Vencidos sin salir"), help: t("Debían haber salido"), value: s?.tripsOverdue, tone: "error" },
    { icon: <ReportProblemRounded />, label: t("Incidencias abiertas"), help: t("En envíos de hoy"), value: s?.openExceptions, tone: "error" },
    { icon: <BlockRounded />, label: t("No pueden salir"), help: t("Bloqueados ahora mismo"), value: s?.blockedShipments, tone: "warning" },
    { icon: <PendingActionsRounded />, label: t("Salieron tarde"), help: t("Salida después de lo planificado"), value: s?.tripsDepartedLate, tone: "warning" },
    {
      icon: <ScheduleRounded />, label: t("Paradas fuera de ventana"),
      help: t("De {{n}} paradas pendientes", { n: fmtQuantity(s?.outstandingStops ?? 0) }), value: s?.stopsPastWindow, tone: "warning",
    },
  ];

  const rowSx = {
    display: "flex", alignItems: "center", gap: 1.5, px: 1.25, py: 1,
    borderRadius: `${R.md}px`, border: 1, borderColor: "divider",
    color: "text.primary", textDecoration: "none",
    transition: `border-color ${MOTION.fast}ms, background-color ${MOTION.fast}ms`,
    "&:hover": { borderColor: "text.disabled", bgcolor: "action.hover" },
  } as const;

  return (
    <Card sx={{ gap: 1.25 }} ariaLabel={t("Atención ahora")}>
      <CardHeader
        icon={<IconBox tone="error"><PriorityHighRounded /></IconBox>}
        title={t("Atención ahora")}
        subtitle={findings.length > 0 ? t("Priorizado por el copiloto IA") : t("Lo que pide acción hoy")}
        action={<GoLink to="/control-tower">{t("Torre")}</GoLink>}
      />
      {props.error ? (
        <Alert severity="warning">{t("No se pudo cargar el resumen del día.")}</Alert>
      ) : props.loading ? (
        Array.from({ length: 4 }).map((_, i) => <Skeleton key={i} variant="rounded" height={52} />)
      ) : findings.length > 0 ? (
        <Box component="ul" sx={{ listStyle: "none", m: 0, p: 0, display: "grid", gap: 1, gridTemplateColumns: "minmax(0, 1fr)" }}>
          {findings.map((finding) => {
            const tone = SEVERITY_TONE[finding.severity];
            const iconTone: Tone = tone === "overdue" ? "error" : tone === "inProgress" ? "warning" : tone === "open" ? "info" : "neutral";
            const first = finding.items[0];
            return (
              <Box component="li" key={finding.code}>
                <Box component={RouterLink} to={finding.link ?? "/control-tower"} sx={rowSx}>
                  <IconBox size={30} tone={iconTone}><PriorityHighRounded /></IconBox>
                  <Box sx={{ flex: 1, minWidth: 0 }}>
                    <Typography noWrap sx={{ fontSize: T.bodyStrong, fontWeight: 700 }}>{findingTitle(finding.code)}</Typography>
                    <Typography noWrap sx={{ fontSize: T.label + 0.5, color: "text.secondary" }}>
                      {first ? itemLabel(finding.code, first) : findingAction(finding)}
                    </Typography>
                  </Box>
                  <Typography sx={{
                    fontFamily: FONT_DISPLAY, fontSize: 20, fontWeight: 800, fontVariantNumeric: "tabular-nums",
                    color: iconTone === "error" ? "error.main" : iconTone === "warning" ? "warning.main" : "text.primary",
                  }}>
                    <CountUp value={fmtQuantity(finding.count)} />
                  </Typography>
                  <ChevronRightRounded sx={{ fontSize: 18, color: "text.secondary" }} aria-hidden />
                </Box>
              </Box>
            );
          })}
        </Box>
      ) : (
        <Box component="ul" sx={{ listStyle: "none", m: 0, p: 0, display: "grid", gap: 1, gridTemplateColumns: "minmax(0, 1fr)" }}>
          {fallback.map((row) => {
            const active = (row.value ?? 0) > 0;
            return (
              <Box component="li" key={row.label}>
                <Box component={RouterLink} to="/control-tower" sx={rowSx}>
                  <IconBox size={30} tone={active ? row.tone : "neutral"}>{row.icon}</IconBox>
                  <Box sx={{ flex: 1, minWidth: 0 }}>
                    <Typography sx={{ fontSize: T.bodyStrong, fontWeight: 700 }}>{row.label}</Typography>
                    <Typography sx={{ fontSize: T.label + 0.5, color: "text.secondary" }}>{row.help}</Typography>
                  </Box>
                  <Typography sx={{
                    fontFamily: FONT_DISPLAY, fontSize: 20, fontWeight: 800, fontVariantNumeric: "tabular-nums",
                    color: active ? `${row.tone}.main` : "text.secondary",
                  }}>
                    <CountUp value={fmtQuantity(row.value ?? 0)} />
                  </Typography>
                  <ChevronRightRounded sx={{ fontSize: 18, color: "text.secondary" }} aria-hidden />
                </Box>
              </Box>
            );
          })}
        </Box>
      )}
    </Card>
  );
}

/** Barra segmentada: cada tramo mide lo que su cifra pesa en el total. */
function SegmentBar({ parts, height = 12 }: { parts: Array<{ value: number; color: string; label: string }>; height?: number }) {
  const total = parts.reduce((sum, part) => sum + part.value, 0);
  return (
    <Box
      role="img"
      aria-label={parts.map((part) => `${part.label}: ${fmtQuantity(part.value)}`).join(", ")}
      sx={{ display: "flex", gap: "3px", height, borderRadius: "4px", overflow: "hidden", bgcolor: "action.hover" }}
    >
      {total > 0 && parts.filter((part) => part.value > 0).map((part) => (
        <Box key={part.label} sx={{ flexGrow: part.value, flexBasis: 0, bgcolor: part.color, borderRadius: "4px" }} />
      ))}
    </Box>
  );
}

function OrderFlowCard(props: {
  notReady?: number; ready?: number; planned?: number; loading: boolean;
  canSchedule: boolean; canPlan: boolean; canSeeTrips: boolean;
}) {
  const theme = useTheme();
  const stages: Array<{
    icon: ReactNode; label: string; help: string; value?: number; tone: Tone; color: string;
    link?: { to: string; label: string }; highlight?: boolean;
  }> = [
    {
      icon: <HourglassBottomRounded />, label: t("Pedidos sin liberar"), help: t("Todavía no se pueden planificar"),
      value: props.notReady, tone: "neutral", color: alpha(theme.palette.text.secondary, 0.55),
      link: props.canSchedule ? { to: "/scheduling", label: t("Revisar en Programación") } : undefined,
    },
    {
      icon: <InboxRounded />, label: t("Pedidos por planificar"), help: t("Listos para entrar en un viaje"),
      value: props.ready, tone: "warning", color: theme.palette.warning.main,
      link: props.canPlan ? { to: "/planning", label: t("Abrir Planificación") } : undefined,
      highlight: (props.ready ?? 0) > 0,
    },
    {
      icon: <CheckCircleRounded />, label: t("Pedidos planificados"), help: t("Ya asignados a un viaje"),
      value: props.planned, tone: "success", color: theme.palette.success.main,
      link: props.canSeeTrips ? { to: "/trips", label: t("Ver viajes") } : undefined,
    },
  ];

  return (
    <Card ariaLabel={t("Flujo de pedidos")}>
      <CardHeader
        title={t("Flujo de pedidos")}
        subtitle={t("Dónde está cada pedido antes de salir a ruta.")}
        action={<GoLink to="/orders">{t("Ver pedidos")}</GoLink>}
      />
      {props.loading
        ? <Skeleton variant="rounded" height={12} />
        : <SegmentBar parts={stages.map((stage) => ({ value: stage.value ?? 0, color: stage.color, label: stage.label }))} />}
      <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "1fr", sm: "repeat(3, minmax(0,1fr))" } }}>
        {stages.map((stage) => (
          <Box key={stage.label} sx={{
            p: 1.75, borderRadius: `${R.md}px`, display: "flex", flexDirection: "column", gap: 1,
            border: "1px solid", borderColor: stage.highlight ? alpha(theme.palette.warning.main, 0.35) : "transparent",
            bgcolor: stage.highlight ? alpha(theme.palette.warning.main, theme.palette.mode === "dark" ? 0.12 : 0.07) : "background.default",
          }}>
            <Box sx={{ display: "flex", alignItems: "center", gap: 1, color: toneMain(theme, stage.tone), "& svg": { fontSize: 17 } }}>
              {stage.icon}
              <Typography sx={{ fontSize: T.body - 0.5, fontWeight: 700, color: "text.secondary" }}>
                {stage.label}
              </Typography>
            </Box>
            <BigValue value={stage.value} loading={props.loading} />
            <Typography sx={{ fontSize: T.label + 1, color: "text.secondary" }}>{stage.help}</Typography>
            {stage.link && <GoLink to={stage.link.to}>{stage.link.label}</GoLink>}
          </Box>
        ))}
      </Box>
    </Card>
  );
}

function TodayCard(props: {
  loading: boolean; error: boolean; generatedAt?: string;
  inTransit?: number; scheduled?: number; completed?: number;
}) {
  const theme = useTheme();
  const inTransit = props.inTransit ?? 0;
  const scheduled = props.scheduled ?? 0;
  const completed = props.completed ?? 0;
  const total = inTransit + scheduled + completed;

  const parts = [
    { label: t("Completados"), value: completed, color: theme.palette.success.main },
    { label: t("En tránsito"), value: inTransit, color: theme.palette.warning.main },
    { label: t("Programados"), value: scheduled, color: alpha(theme.palette.info.main, 0.4) },
  ];

  return (
    <Card ariaLabel={t("Hoy en la operación")}>
      <CardHeader
        title={t("Hoy en la operación")}
        subtitle={props.generatedAt ? t("Al {{time}}", { time: fmtDateTime(props.generatedAt) }) : undefined}
        action={<GoLink to="/control-tower">{t("Torre de control")}</GoLink>}
      />
      {props.error ? (
        <Alert severity="warning">{t("No se pudo cargar el resumen del día.")}</Alert>
      ) : (
        <>
          <Box>
            <Box sx={{ display: "flex", justifyContent: "space-between", mb: 1, gap: 1 }}>
              <Typography sx={{ fontSize: T.bodyStrong, fontWeight: 700 }}>
                {props.loading
                  ? <Skeleton width={180} />
                  : t("{{done}} de {{total}} envíos completados", { done: fmtQuantity(completed), total: fmtQuantity(total) })}
              </Typography>
              {!props.loading && total > 0 && (
                <Typography sx={{ fontSize: T.bodyStrong, fontWeight: 800, color: "success.main" }}>
                  {fmtPercent((completed / total) * 100)}
                </Typography>
              )}
            </Box>
            {props.loading ? <Skeleton variant="rounded" height={10} /> : <SegmentBar parts={parts} height={10} />}
          </Box>
          <Box sx={{ display: "grid", gridTemplateColumns: "repeat(3, minmax(0,1fr))", gap: 1.25 }}>
            {[
              { icon: <DirectionsRunRounded />, label: t("En tránsito"), value: props.inTransit, tone: "warning" as Tone },
              { icon: <ScheduleRounded />, label: t("Programados"), value: props.scheduled, tone: "info" as Tone },
              { icon: <DoneAllRounded />, label: t("Completados"), value: props.completed, tone: "success" as Tone },
            ].map((metric) => (
              <Box key={metric.label} sx={{
                px: 1.5, py: 1.25, borderRadius: `${R.md}px`, bgcolor: "background.default",
                display: "flex", flexDirection: "column", minWidth: 0,
              }}>
                <Box sx={{ display: "flex", alignItems: "center", gap: 0.75, color: toneMain(theme, metric.tone), "& svg": { fontSize: 16 } }}>
                  {metric.icon}
                  <Typography noWrap sx={{ fontSize: T.body - 0.5, fontWeight: 700, color: "text.secondary" }}>{metric.label}</Typography>
                </Box>
                <Box sx={{ mt: 0.5 }}><BigValue size={24} value={metric.value} loading={props.loading} /></Box>
              </Box>
            ))}
          </Box>
        </>
      )}
    </Card>
  );
}
