import { useEffect, useMemo, useRef, useState, type KeyboardEvent, type ReactNode } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { Box, ButtonBase, CircularProgress, Dialog, InputBase, Typography } from "@mui/material";
import { alpha } from "@mui/material/styles";
import {
  AutoAwesomeRounded, KeyboardReturnRounded, LocalShippingRounded, PlaceRounded, ReceiptRounded, SearchRounded,
  BoltRounded, SatelliteAltRounded, ViewKanbanRounded, BroadcastOnPersonalRounded, UploadFileRounded,
  CompareArrowsRounded,
} from "@mui/icons-material";
import { fetchOrders } from "../api/ordersApi";
import { fetchTrips } from "../api/planningApi";
import { fetchLocations } from "../api/locationsApi";
import { useCompany } from "../company/CompanyContext";
import { t } from "../../lib/i18n";
import { FONT_DISPLAY, R, T } from "../../theme";
import { AI_ACCENT, AI_GRADIENT, AI_SOFT } from "./AiInsightCard";
import { askAi } from "./askAiBus";
import { CAPABILITY } from "../api/meApi";
import { sectionOfLeaf, visibleSections, OVERVIEW_NAV, leafAllowed, type NavLeaf } from "./navConfig";

/** Oculto a la vista y presente para el lector de pantalla. */
const visuallyHidden = {
  border: 0, clip: "rect(0 0 0 0)", height: "1px", margin: "-1px", overflow: "hidden",
  padding: 0, position: "absolute", whiteSpace: "nowrap", width: "1px",
} as const;

/**
 * La paleta de comandos (Ctrl/⌘+K), diseño v2.
 *
 * Una sola caja que sirve para todo lo que hoy obliga a recorrer el menú:
 * - **Ir a** cualquier pantalla que la cuenta pueda abrir (el mismo filtro que el menú: `visibleSections`).
 * - **Buscar registros** por número: pedidos (`orderNumber`), viajes (`shipmentNumber`) y
 *   ubicaciones (`search`). Son las listas de siempre con `size=5`; cada una solo si la cuenta
 *   tiene su capability, y el backend vuelve a comprobarlo.
 * - **Acciones rápidas**: crear pedidos con IA, optimizar el plan, mapa en vivo.
 * - **Preguntar a la IA**: abre «Pregúntale al TMS» con lo escrito en el cuadro (`askAi`), sin enviarlo:
 *   preguntar gasta cupo de la empresa y lo decide la persona.
 *
 * Accesible como un combobox: el foco se queda en la caja, las flechas mueven la opción activa
 * (`aria-activedescendant`) e Intro la ejecuta. No cambia nada por sí sola: toda acción navega a la
 * pantalla dueña de la operación, que es la que decide.
 */

type Group = "ai" | "actions" | "orders" | "trips" | "locations" | "screens";

interface PaletteItem {
  id: string;
  group: Group;
  label: string;
  hint?: string;
  icon: ReactNode;
  run: () => void;
}

const GROUP_LABEL: Record<Group, string> = {
  ai: "Inteligencia artificial",
  actions: "Acciones rápidas",
  orders: "Pedidos",
  trips: "Viajes",
  locations: "Ubicaciones",
  screens: "Ir a",
};

/** Sin tildes ni mayúsculas: «planificacion» encuentra «Planificación». */
function fold(text: string): string {
  return text.normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase().trim();
}

/** Puntuación simple: empieza por > contiene una palabra > contiene en sinónimos. 0 = no casa. */
function score(query: string, label: string, keywords: string[] = []): number {
  const q = fold(query);
  if (!q) return 1;
  const l = fold(label);
  if (l.startsWith(q)) return 4;
  if (l.split(/\s+/).some((word) => word.startsWith(q))) return 3;
  if (l.includes(q)) return 2;
  if (keywords.some((keyword) => fold(keyword).includes(q))) return 1;
  return 0;
}

/** Una pregunta en lenguaje natural, no un número: entonces la IA va primero. */
function looksLikeQuestion(query: string): boolean {
  const q = query.trim();
  return q.endsWith("?") || q.startsWith("¿") || q.split(/\s+/).length >= 3;
}

function useDebounced(value: string, ms: number): string {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const id = window.setTimeout(() => setDebounced(value), ms);
    return () => window.clearTimeout(id);
  }, [value, ms]);
  return debounced;
}

export function CommandPalette({ open, onClose }: { open: boolean; onClose: () => void }) {
  const navigate = useNavigate();
  const { selected, status, hasCapability, hasPermission } = useCompany();
  const companyId = selected?.id ?? "";
  const ready = status === "ready" && companyId !== "";
  const [query, setQuery] = useState("");
  const [active, setActive] = useState(0);
  const listRef = useRef<HTMLDivElement | null>(null);
  const debounced = useDebounced(query.trim(), 220);
  const searching = debounced.length >= 2 && !looksLikeQuestion(debounced);

  useEffect(() => { if (open) { setQuery(""); setActive(0); } }, [open]);

  const go = (to: string) => { onClose(); navigate(to); };

  const canOrders = ready && hasCapability("ORDERS_VIEW");
  const canTrips = ready && hasCapability("TRIPS_VIEW");
  const canLocations = ready && hasCapability("MASTER_DATA_VIEW");

  const orders = useQuery({
    queryKey: ["palette", "orders", companyId, debounced],
    queryFn: ({ signal }) => fetchOrders({ companyId, size: 5, orderNumber: debounced, signal }),
    enabled: open && searching && canOrders,
    staleTime: 15_000,
  });
  const trips = useQuery({
    queryKey: ["palette", "trips", companyId, debounced],
    queryFn: ({ signal }) => fetchTrips({ companyId, size: 5, shipmentNumber: debounced, signal }),
    enabled: open && searching && canTrips,
    staleTime: 15_000,
  });
  const locations = useQuery({
    queryKey: ["palette", "locations", companyId, debounced],
    queryFn: ({ signal }) => fetchLocations({ companyId, size: 5, search: debounced, signal }),
    enabled: open && searching && canLocations,
    staleTime: 15_000,
  });
  const loadingRecords = searching && (orders.isFetching || trips.isFetching || locations.isFetching);

  const items = useMemo<PaletteItem[]>(() => {
    const access = { ready, hasCapability, hasPermission };
    const q = query.trim();
    const out: PaletteItem[] = [];

    // Acciones rápidas: cada una solo si la pantalla que la ejecuta se ofrece a la cuenta.
    const actions: Array<{ id: string; label: string; hint: string; icon: ReactNode; to: string; allowed: boolean; keywords: string[] }> = [
      {
        id: "action-ai-orders", label: t("Crear pedidos con IA"), hint: t("Pegue un correo o un WhatsApp"),
        icon: <AutoAwesomeRounded />, to: "/orders?intake=ai",
        allowed: ready && hasCapability("ORDERS_VIEW") && hasPermission("orders.order:manage") && hasPermission("intelligence.copilot:read"),
        keywords: ["nuevo pedido", "correo", "whatsapp", "ia"],
      },
      {
        id: "action-smart-import", label: t("Importación inteligente"), hint: t("Traer clientes, flota o conductores desde otro sistema"),
        icon: <UploadFileRounded />, to: "/masters/smart-import",
        allowed: ready && hasCapability("MASTER_DATA_VIEW") && hasPermission("masterdata.location:manage"),
        keywords: ["importar", "excel", "migrar", "drivin", "maestros", "clientes"],
      },
      {
        id: "action-optimize", label: t("Optimizar plan"), hint: t("Planificación y secuencia de paradas"),
        icon: <ViewKanbanRounded />, to: "/planning", allowed: ready && hasCapability("PLANNING_VIEW"),
        keywords: ["ruteo", "optimizar", "secuencia", "plan"],
      },
      {
        id: "action-drivin-compare", label: t("Comparar con Drivin"), hint: t("Suba sus rutas de Drivin y vea cuánto ahorra EBIM"),
        icon: <CompareArrowsRounded />, to: "/planning/drivin-comparator",
        allowed: ready && hasCapability("PLANNING_VIEW") && hasPermission("orders.order:read"),
        keywords: ["drivin", "comparar", "competencia", "ahorro", "km"],
      },
      {
        id: "action-live-map", label: t("Mapa en vivo"), hint: t("La flota en ruta ahora"),
        icon: <SatelliteAltRounded />, to: "/live-map", allowed: ready && hasCapability("TRANSPORT_MONITOR_VIEW"),
        keywords: ["gps", "flota", "camiones"],
      },
      {
        id: "action-tower", label: t("Abrir torre de control"), hint: t("El turno de hoy y sus alertas"),
        icon: <BroadcastOnPersonalRounded />, to: "/control-tower", allowed: ready && hasCapability("TRANSPORT_MONITOR_VIEW"),
        keywords: ["alertas", "copiloto"],
      },
    ];
    const matchedActions = actions
      .filter((action) => action.allowed && score(q, action.label, action.keywords) > 0)
      .map<PaletteItem>((action) => ({
        id: action.id, group: "actions", label: action.label, hint: action.hint, icon: action.icon, run: () => go(action.to),
      }));

    // Registros: solo con algo escrito y cuando no es una pregunta.
    const records: PaletteItem[] = [];
    if (searching) {
      for (const order of orders.data?.content ?? []) {
        records.push({
          id: `order-${order.id}`, group: "orders", label: order.orderNumber,
          hint: [t("Pedido"), order.customerName, order.destinationName].filter(Boolean).join(" · "),
          icon: <ReceiptRounded />, run: () => go(`/orders?order=${encodeURIComponent(order.id)}`),
        });
      }
      for (const trip of trips.data?.content ?? []) {
        records.push({
          id: `trip-${trip.id}`, group: "trips", label: trip.shipmentNumber,
          hint: [t("Viaje"), trip.vehicleLicensePlate, trip.carrierName].filter(Boolean).join(" · "),
          icon: <LocalShippingRounded />, run: () => go(`/trips/${encodeURIComponent(trip.id)}`),
        });
      }
      for (const location of locations.data?.content ?? []) {
        records.push({
          id: `location-${location.id}`, group: "locations", label: location.name,
          hint: [t("Ubicación"), location.code].filter(Boolean).join(" · "),
          icon: <PlaceRounded />, run: () => go(`/masters/locations?search=${encodeURIComponent(location.code ?? location.name)}`),
        });
      }
    }

    // Pantallas: las mismas que el menú, con el mismo filtro.
    const leaves: Array<{ leaf: NavLeaf; section?: string }> = [
      ...OVERVIEW_NAV.filter((leaf) => leafAllowed(leaf, access)).map((leaf) => ({ leaf })),
      ...visibleSections(access).flatMap((section) => section.items.map((leaf) => ({ leaf, section: section.title }))),
    ];
    const screens = leaves
      .map(({ leaf, section }) => ({ leaf, section, s: score(q, t(leaf.label), [...(leaf.keywords ?? []), leaf.label, section ?? ""]) }))
      .filter((entry) => entry.s > 0)
      .sort((a, b) => b.s - a.s)
      .slice(0, q ? 8 : 6)
      .map<PaletteItem>(({ leaf, section }) => ({
        id: `screen-${leaf.to}`, group: "screens", label: t(leaf.label),
        hint: section ? t(section) : (sectionOfLeaf(leaf)?.title ? t(sectionOfLeaf(leaf)!.title) : undefined),
        icon: leaf.icon, run: () => go(leaf.to),
      }));

    const ai: PaletteItem[] = q.length >= 2 && ready && hasCapability(CAPABILITY.AI_COPILOT_VIEW)
      ? [{
        id: "ai-ask", group: "ai", label: t("Preguntar a la IA: «{{q}}»", { q }), hint: t("Abre «Pregúntale al TMS» con la pregunta escrita"),
        icon: <AutoAwesomeRounded />, run: () => { onClose(); askAi(q); },
      }]
      : [];

    // Three words look like a question, but «Mapa en vivo» or «Torre de control» typed in full is the name
    // of a screen: when an action or a screen starts with what was typed, Enter opens it, not the AI.
    const namesAScreen = [...matchedActions, ...screens].some((item) => fold(item.label).startsWith(fold(q)));
    if (q && looksLikeQuestion(q) && !namesAScreen) out.push(...ai, ...records, ...matchedActions, ...screens);
    else out.push(...records, ...matchedActions, ...screens, ...ai);
    return out;
    // `go` y `onClose` son estables en la práctica; lo que cambia la lista es la consulta y los datos.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [query, ready, hasCapability, hasPermission, searching, orders.data, trips.data, locations.data]);

  useEffect(() => { setActive(0); }, [query]);
  useEffect(() => {
    listRef.current?.querySelector<HTMLElement>(`[data-index="${active}"]`)?.scrollIntoView?.({ block: "nearest" });
  }, [active]);

  const onKeyDown = (event: KeyboardEvent) => {
    if (event.key === "ArrowDown") { event.preventDefault(); setActive((i) => Math.min(items.length - 1, i + 1)); }
    else if (event.key === "ArrowUp") { event.preventDefault(); setActive((i) => Math.max(0, i - 1)); }
    else if (event.key === "Home") { event.preventDefault(); setActive(0); }
    else if (event.key === "End") { event.preventDefault(); setActive(Math.max(0, items.length - 1)); }
    else if (event.key === "Enter") { event.preventDefault(); items[active]?.run(); }
  };

  // Agrupa conservando el orden decidido arriba.
  const grouped: Array<{ group: Group; entries: Array<{ item: PaletteItem; index: number }> }> = [];
  items.forEach((item, index) => {
    const last = grouped[grouped.length - 1];
    if (last && last.group === item.group) last.entries.push({ item, index });
    else grouped.push({ group: item.group, entries: [{ item, index }] });
  });

  const activeId = items[active] ? `palette-option-${items[active].id}` : undefined;

  return (
    <Dialog
      open={open} onClose={onClose} fullWidth maxWidth={false}
      aria-labelledby="command-palette-title"
      slotProps={{
        paper: {
          sx: {
            width: "min(640px, calc(100vw - 24px))", m: 0, mt: { xs: 1.5, sm: "12vh" }, alignSelf: "flex-start",
            overflow: "hidden", borderRadius: `${R.xl}px`,
          },
        },
        backdrop: { sx: { backdropFilter: "blur(3px)", bgcolor: (th) => alpha(th.palette.mode === "dark" ? "#000" : "#0B1B18", 0.38) } },
      }}
    >
      <Box component="h2" id="command-palette-title" sx={visuallyHidden}>{t("Paleta de comandos")}</Box>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1.25, px: 2, py: 1.5, borderBottom: "1px solid", borderColor: "divider" }}>
        <SearchRounded sx={{ color: "text.secondary" }} aria-hidden />
        <InputBase
          autoFocus fullWidth value={query} onChange={(event) => setQuery(event.target.value)} onKeyDown={onKeyDown}
          placeholder={t("Busque una pantalla, un pedido, un viaje… o pregunte a la IA")}
          inputProps={{
            role: "combobox", "aria-expanded": true, "aria-controls": "palette-listbox", "aria-autocomplete": "list",
            "aria-activedescendant": activeId, "aria-label": t("Buscar o ejecutar un comando"),
          }}
          sx={{ fontSize: 16, fontWeight: 500, "& input::placeholder": { color: "text.secondary", opacity: 1 } }}
        />
        {loadingRecords && <CircularProgress size={16} aria-label={t("Buscando…")} />}
        <Kbd>Esc</Kbd>
      </Box>

      <Box
        ref={listRef} id="palette-listbox" role="listbox" aria-label={t("Resultados")}
        sx={{ maxHeight: "min(440px, 60vh)", overflowY: "auto", py: 1 }}
      >
        {items.length === 0 && (
          <Typography sx={{ px: 2.5, py: 3, color: "text.secondary", fontSize: T.bodyStrong, textAlign: "center" }}>
            {searching && loadingRecords ? t("Buscando…") : t("Sin resultados. Pruebe con un número de pedido o de envío.")}
          </Typography>
        )}
        {grouped.map(({ group, entries }) => (
          <Box key={`${group}-${entries[0].index}`} role="group" aria-label={t(GROUP_LABEL[group])} sx={{ mb: 0.5 }}>
            <Typography aria-hidden sx={{
              px: 2.5, pt: 1, pb: 0.5, fontSize: T.micro, fontWeight: 800, letterSpacing: ".12em",
              textTransform: "uppercase", color: "text.secondary",
            }}>
              {t(GROUP_LABEL[group])}
            </Typography>
            {entries.map(({ item, index }) => {
              const isActive = index === active;
              const isAi = item.group === "ai";
              return (
                <ButtonBase
                  key={item.id} id={`palette-option-${item.id}`} role="option" aria-selected={isActive}
                  data-index={index} tabIndex={-1}
                  onMouseMove={() => { if (!isActive) setActive(index); }}
                  onClick={() => item.run()}
                  sx={(th) => ({
                    width: "calc(100% - 16px)", mx: 1, px: 1.5, py: 1, gap: 1.5, borderRadius: `${R.md}px`,
                    justifyContent: "flex-start", textAlign: "left",
                    bgcolor: isActive ? (isAi ? AI_SOFT : alpha(th.palette.primary.main, th.palette.mode === "dark" ? 0.16 : 0.08)) : "transparent",
                  })}
                >
                  <Box aria-hidden sx={(th) => ({
                    width: 32, height: 32, flexShrink: 0, borderRadius: "9px", display: "grid", placeItems: "center",
                    "& svg": { fontSize: 18 },
                    ...(isAi
                      ? { background: AI_GRADIENT, color: "#fff" }
                      : { bgcolor: th.palette.mode === "dark" ? "rgba(255,255,255,.06)" : "rgba(15,27,28,.05)", color: isActive ? "primary.main" : "text.secondary" }),
                  })}>
                    {item.icon}
                  </Box>
                  <Box sx={{ flex: 1, minWidth: 0 }}>
                    <Typography noWrap sx={{ fontSize: T.bodyStrong + 0.5, fontWeight: 700, color: isAi ? AI_ACCENT : "text.primary" }}>
                      {item.label}
                    </Typography>
                    {item.hint && (
                      <Typography noWrap sx={{ fontSize: T.label + 1, color: "text.secondary" }}>{item.hint}</Typography>
                    )}
                  </Box>
                  {isActive && <KeyboardReturnRounded aria-hidden sx={{ fontSize: 16, color: "text.secondary" }} />}
                </ButtonBase>
              );
            })}
          </Box>
        ))}
      </Box>

      <Box sx={{
        display: "flex", alignItems: "center", gap: 2, px: 2, py: 1, borderTop: "1px solid", borderColor: "divider",
        color: "text.secondary", fontSize: T.label + 0.5, flexWrap: "wrap",
      }}>
        <Box sx={{ display: "flex", alignItems: "center", gap: 0.75 }}><Kbd>↑</Kbd><Kbd>↓</Kbd>{t("navegar")}</Box>
        <Box sx={{ display: "flex", alignItems: "center", gap: 0.75 }}><Kbd>↵</Kbd>{t("abrir")}</Box>
        <Box sx={{ flex: 1 }} />
        <Box sx={{ display: "flex", alignItems: "center", gap: 0.5, fontFamily: FONT_DISPLAY, fontWeight: 700 }}>
          <BoltRounded sx={{ fontSize: 15 }} aria-hidden />eTMS
        </Box>
      </Box>
    </Dialog>
  );
}

/** Una tecla, como se dibuja en las ayudas de teclado. */
export function Kbd({ children }: { children: ReactNode }) {
  return (
    <Box component="kbd" sx={(th) => ({
      display: "inline-flex", alignItems: "center", justifyContent: "center", minWidth: 22, height: 22, px: 0.6,
      borderRadius: "6px", fontFamily: "inherit", fontSize: 11, fontWeight: 700, lineHeight: 1,
      color: "text.secondary", border: "1px solid", borderColor: "divider",
      bgcolor: th.palette.mode === "dark" ? "rgba(255,255,255,.05)" : "#F6F8F8",
      boxShadow: `inset 0 -1px 0 ${th.palette.divider}`,
    })}>
      {children}
    </Box>
  );
}

/** ¿Mac? Solo para dibujar ⌘ en lugar de Ctrl en las ayudas; el atajo acepta los dos. */
export function isMacPlatform(): boolean {
  try {
    return /mac|iphone|ipad/i.test(navigator.platform || navigator.userAgent);
  } catch {
    return false;
  }
}

/**
 * El atajo global: Ctrl+K / ⌘+K en cualquier sitio, y «/» cuando el foco no está escribiendo.
 */
export function useCommandPaletteShortcut(onOpen: () => void): void {
  useEffect(() => {
    const handler = (event: globalThis.KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && !event.altKey && event.key.toLowerCase() === "k") {
        event.preventDefault();
        onOpen();
        return;
      }
      if (event.key === "/" && !event.ctrlKey && !event.metaKey && !event.altKey) {
        const target = event.target as HTMLElement | null;
        const typing = target && (target.isContentEditable || /^(input|textarea|select)$/i.test(target.tagName));
        if (!typing) { event.preventDefault(); onOpen(); }
      }
    };
    window.addEventListener("keydown", handler);
    return () => window.removeEventListener("keydown", handler);
  }, [onOpen]);
}
