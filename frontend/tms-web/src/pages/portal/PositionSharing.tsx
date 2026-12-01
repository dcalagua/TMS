import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import {
  Alert, Box, Button, Chip, FormControlLabel, ListItemIcon, Menu, MenuItem, Paper, Stack, Switch, Typography,
} from "@mui/material";
import {
  GpsOffRounded, LocationOffRounded, MyLocationRounded, PauseRounded, PlayArrowRounded, StopCircleRounded,
} from "@mui/icons-material";
import { t } from "../../lib/i18n";
import { formatAge, secondsSince } from "../live-map/liveMap";
import { usePortalOffline } from "./offline/offlineContext";
import { isPositionEntry } from "./offline/types";
import { MAX_QUEUED_POSITIONS, shouldRecord, toPositionInput, type Fix } from "./positionSampling";

/**
 * «Compartiendo ubicación» (ADR-033): mientras el transportista tiene un viaje en ruta y la app
 * abierta, el teléfono manda su posición a la oficina - por la misma cola sin señal que los
 * reportes y con su `Idempotency-Key`, así que lo medido en un túnel llega después, una sola vez.
 *
 * Reglas de privacidad, en la pantalla y no solo en el ADR:
 * - se activa por viaje y a la vista: la primera vez con «Activar»; después, al abrir un viaje en
 *   ruta, se reanuda sola porque la persona ya lo aceptó (se puede apagar del todo);
 * - siempre hay un indicador visible en la barra, con «Pausar» y «Dejar de compartir»;
 * - solo con el viaje en ruta: al dejar de estarlo, se apaga;
 * - una posición no marca «Llegué»: informa a la oficina y nada más (ADR-007).
 */

export interface SharedTrip {
  tripId: string;
  companyId: string;
  shipmentNumber: string;
}

type SharingStatus = "waiting" | "sharing" | "denied" | "unavailable";

interface PositionSharingValue {
  active: SharedTrip | null;
  paused: boolean;
  status: SharingStatus;
  lastRecordedAt: number | null;
  /** El viaje abierto está en ruta: si la persona ya aceptó compartir, empieza solo. */
  offer(trip: SharedTrip): void;
  /** «Activar»: la persona acepta compartir en este viaje (y recuerda que aceptó). */
  start(trip: SharedTrip): void;
  /** El viaje dejó de estar en ruta: se deja de compartir. */
  release(tripId: string): void;
  pause(): void;
  resume(): void;
  /** «Dejar de compartir»: se apaga y no vuelve a empezar solo. */
  stop(): void;
  /**
   * «Mantener la pantalla encendida» (Screen Wake Lock): el navegador deja de leer el GPS cuando la
   * pantalla se apaga, así que mientras se comparte se pide que no se apague. Sin soporte, `null`.
   */
  keepAwake: boolean | null;
  setKeepAwake(on: boolean): void;
  /** La app pasó a segundo plano mientras compartía: al volver se avisa que hubo una pausa. */
  backgroundPause: boolean;
  dismissBackgroundPause(): void;
}

/** El `navigator.wakeLock` del navegador, o el falso de las pruebas. */
export interface WakeLockApi {
  request(type: "screen"): Promise<{ release(): Promise<void> }>;
}

const PositionSharingContext = createContext<PositionSharingValue | null>(null);

/** Nulo fuera del portal (y en las pruebas que no montan el proveedor): nada que compartir. */
export function usePositionSharing(): PositionSharingValue | null {
  return useContext(PositionSharingContext);
}

const consentKey = (userId: string) => `tms.portal.shareLocation.${userId}`;

function readConsent(userId: string | null): boolean {
  if (!userId) return false;
  try { return localStorage.getItem(consentKey(userId)) === "on"; } catch { return false; }
}

function writeConsent(userId: string | null, on: boolean) {
  if (!userId) return;
  try {
    if (on) localStorage.setItem(consentKey(userId), "on");
    else localStorage.removeItem(consentKey(userId));
  } catch { /* sin almacenamiento: se pregunta cada vez */ }
}

export function PositionSharingProvider({ children, geolocation, wakeLock }: {
  children: ReactNode;
  /** Pruebas: un `navigator.geolocation` falso. */
  geolocation?: Geolocation | null;
  /** Pruebas: un `navigator.wakeLock` falso (`null`: el navegador no lo tiene). */
  wakeLock?: WakeLockApi | null;
}) {
  const { userId, enqueue, store, sync, online } = usePortalOffline();
  const [active, setActive] = useState<SharedTrip | null>(null);
  const [paused, setPaused] = useState(false);
  const [status, setStatus] = useState<SharingStatus>("waiting");
  const [lastRecordedAt, setLastRecordedAt] = useState<number | null>(null);
  const lastFix = useRef<Fix | null>(null);
  const declined = useRef<Set<string>>(new Set());
  const onlineRef = useRef(online);
  onlineRef.current = online;
  const geo = geolocation === undefined
    ? (typeof navigator !== "undefined" && navigator.geolocation ? navigator.geolocation : null)
    : geolocation;
  const lockApi: WakeLockApi | null = wakeLock === undefined
    ? (typeof navigator !== "undefined" && "wakeLock" in navigator
      ? (navigator as unknown as { wakeLock: WakeLockApi }).wakeLock : null)
    : wakeLock;
  const [keepAwakeOn, setKeepAwakeOn] = useState(true);
  const [backgroundPause, setBackgroundPause] = useState(false);

  const begin = useCallback((trip: SharedTrip) => {
    setActive((current) => (current?.tripId === trip.tripId ? current : trip));
    setPaused(false);
    lastFix.current = null;
  }, []);

  const offer = useCallback((trip: SharedTrip) => {
    if (declined.current.has(trip.tripId) || !readConsent(userId)) return;
    begin(trip);
  }, [userId, begin]);

  const start = useCallback((trip: SharedTrip) => {
    declined.current.delete(trip.tripId);
    writeConsent(userId, true);
    begin(trip);
  }, [userId, begin]);

  const release = useCallback((tripId: string) => {
    setActive((current) => (current?.tripId === tripId ? null : current));
  }, []);

  const stop = useCallback(() => {
    setActive((current) => {
      if (current) declined.current.add(current.tripId);
      return null;
    });
    writeConsent(userId, false);
  }, [userId]);

  const record = useCallback(async (trip: SharedTrip, position: GeolocationPosition) => {
    const fix: Fix = {
      at: position.timestamp || Date.now(),
      latitude: position.coords.latitude,
      longitude: position.coords.longitude,
      accuracyM: position.coords.accuracy ?? null,
    };
    if (!shouldRecord(lastFix.current, fix)) return;
    lastFix.current = fix;
    const input = toPositionInput(position.coords, fix.at);
    try {
      await enqueue({
        kind: "POSITION",
        companyId: trip.companyId,
        tripId: trip.tripId,
        shipmentNumber: trip.shipmentNumber,
        idempotencyKey: crypto.randomUUID(),
        recordedAt: input.recordedAt,
        latitude: input.latitude,
        longitude: input.longitude,
        accuracyM: input.accuracyM,
        speedKph: input.speedKph,
        headingDegrees: input.headingDegrees,
      });
      setLastRecordedAt(fix.at);
      if (userId) {
        // Sin señal durante horas: la cola guarda las más recientes, no crece sin fin.
        const queued = (await store.listOutbox(userId)).filter(isPositionEntry)
          .sort((a, b) => a.createdAt.localeCompare(b.createdAt));
        for (const old of queued.slice(0, Math.max(0, queued.length - MAX_QUEUED_POSITIONS))) {
          await store.deleteOutbox(old.id);
        }
      }
      if (onlineRef.current) void sync();
    } catch {
      /* sin almacén: se pierde esta ubicación; la siguiente lo intenta otra vez */
    }
  }, [enqueue, store, sync, userId]);

  useEffect(() => {
    if (!active || paused) return;
    if (!geo) { setStatus("unavailable"); return; }
    setStatus("waiting");
    const trip = active;
    let watchId: number | null = null;
    try {
      watchId = geo.watchPosition(
        (position) => { setStatus("sharing"); void record(trip, position); },
        (error) => {
          if (error.code === 1) setStatus("denied");
        },
        { enableHighAccuracy: true, maximumAge: 30_000, timeout: 60_000 },
      );
    } catch {
      setStatus("unavailable");
    }
    return () => { if (watchId !== null) geo.clearWatch(watchId); };
  }, [active, paused, geo, record]);

  // Pantalla encendida mientras se comparte: se pide al empezar, se vuelve a pedir al volver a primer
  // plano (el navegador la suelta al ocultarse la página) y se suelta al pausar o dejar de compartir.
  const sharingNow = active !== null && !paused;
  useEffect(() => {
    if (!sharingNow || !keepAwakeOn || !lockApi) return;
    let lock: { release(): Promise<void> } | null = null;
    let cancelled = false;
    const acquire = () => {
      if (typeof document !== "undefined" && document.visibilityState === "hidden") return;
      lockApi.request("screen").then((granted) => {
        if (cancelled) { void granted.release().catch(() => undefined); return; }
        lock = granted;
      }).catch(() => { /* batería baja o pestaña oculta: se reintenta al volver */ });
    };
    const onVisibility = () => { if (document.visibilityState === "visible") acquire(); };
    acquire();
    document.addEventListener("visibilitychange", onVisibility);
    return () => {
      cancelled = true;
      document.removeEventListener("visibilitychange", onVisibility);
      if (lock) void lock.release().catch(() => undefined);
      lock = null;
    };
  }, [sharingNow, keepAwakeOn, lockApi]);

  // En segundo plano el navegador deja de dar posiciones: al volver se dice, sin culpar a nadie.
  useEffect(() => {
    if (!sharingNow || typeof document === "undefined") return;
    let hidden = false;
    const onVisibility = () => {
      if (document.visibilityState === "hidden") hidden = true;
      else if (hidden) { hidden = false; setBackgroundPause(true); }
    };
    document.addEventListener("visibilitychange", onVisibility);
    return () => document.removeEventListener("visibilitychange", onVisibility);
  }, [sharingNow]);

  const value = useMemo<PositionSharingValue>(() => ({
    active, paused, status, lastRecordedAt, offer, start, release, stop,
    pause: () => setPaused(true),
    resume: () => setPaused(false),
    keepAwake: lockApi ? keepAwakeOn : null,
    setKeepAwake: setKeepAwakeOn,
    backgroundPause,
    dismissBackgroundPause: () => setBackgroundPause(false),
  }), [active, paused, status, lastRecordedAt, offer, start, release, stop, lockApi, keepAwakeOn, backgroundPause]);

  return <PositionSharingContext.Provider value={value}>{children}</PositionSharingContext.Provider>;
}

/** El indicador de la barra del portal: visible siempre que se comparte, con pausa y apagado. */
export function PositionSharingChip() {
  const sharing = usePositionSharing();
  const [anchor, setAnchor] = useState<HTMLElement | null>(null);
  if (!sharing?.active) return null;
  const on = !sharing.paused && sharing.status !== "denied" && sharing.status !== "unavailable";
  return (
    <>
      <Chip
        size="small"
        onClick={(event) => setAnchor(event.currentTarget)}
        icon={on ? <MyLocationRounded /> : <LocationOffRounded />}
        label={on ? t("Compartiendo ubicación") : t("Ubicación en pausa")}
        color={on ? "success" : "default"}
        sx={{ fontWeight: 800, maxWidth: { xs: 44, sm: "none" }, "& .MuiChip-label": { display: { xs: "none", sm: "block" } } }}
        aria-label={on ? t("Compartiendo ubicación") : t("Ubicación en pausa")}
      />
      <Menu anchorEl={anchor} open={anchor !== null} onClose={() => setAnchor(null)}
        slotProps={{ list: { sx: { "& .MuiMenuItem-root": { minHeight: 52, fontSize: 16 } } } }}>
        {sharing.paused ? (
          <MenuItem onClick={() => { setAnchor(null); sharing.resume(); }}>
            <ListItemIcon><PlayArrowRounded /></ListItemIcon>{t("Reanudar ubicación")}
          </MenuItem>
        ) : (
          <MenuItem onClick={() => { setAnchor(null); sharing.pause(); }}>
            <ListItemIcon><PauseRounded /></ListItemIcon>{t("Pausar ubicación")}
          </MenuItem>
        )}
        <MenuItem onClick={() => { setAnchor(null); sharing.stop(); }}>
          <ListItemIcon><StopCircleRounded /></ListItemIcon>{t("Dejar de compartir")}
        </MenuItem>
      </Menu>
    </>
  );
}

/**
 * La tarjeta del viaje en ruta: ofrece compartir la primera vez y, compartiendo, dice cuándo salió
 * la última ubicación. Fuera de ruta no se pinta y suelta lo que estuviera compartiendo.
 */
export function PositionSharingCard({ trip, onTheRoad, gpsReporting }: {
  trip: SharedTrip;
  onTheRoad: boolean;
  /** El GPS del camión está mandando posición (ADR-033). Sin dato, `undefined`: no se insiste. */
  gpsReporting?: boolean;
}) {
  const sharing = usePositionSharing();
  const [now, setNow] = useState(() => Date.now());
  const offer = sharing?.offer;
  const release = sharing?.release;

  useEffect(() => {
    if (!offer || !release) return;
    if (onTheRoad) offer(trip);
    else release(trip.tripId);
    // Por viaje y estado, no por la identidad del objeto `trip`.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [offer, release, onTheRoad, trip.tripId, trip.companyId]);

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 15_000);
    return () => window.clearInterval(timer);
  }, []);

  if (!sharing || !onTheRoad) return null;
  const mine = sharing.active?.tripId === trip.tripId;

  if (!mine) {
    const urgent = gpsReporting === false;
    return (
      <Paper variant="outlined" sx={{
        p: 1.5, borderRadius: "12px", display: "grid", gap: 1,
        ...(urgent ? { borderColor: "warning.main", borderWidth: 2 } : {}),
      }}>
        <Stack direction="row" spacing={1} sx={{ alignItems: "center" }}>
          {urgent ? <GpsOffRounded color="warning" /> : <MyLocationRounded color="primary" />}
          <Typography sx={{ fontWeight: 800, fontSize: 16 }}>{t("Compartir mi ubicación")}</Typography>
        </Stack>
        {urgent && (
          <Typography sx={{ fontSize: 15, fontWeight: 700 }}>
            {t("La torre no recibe el GPS de este camión: comparte tu ubicación para que te vea.")}
          </Typography>
        )}
        <Typography color="text.secondary" sx={{ fontSize: 14 }}>
          {t("Mientras el viaje está en ruta y la app está abierta, la oficina ve dónde vas en su mapa. Puedes pausarlo cuando quieras; nunca se comparte fuera de un viaje en ruta.")}
        </Typography>
        <Box>
          <Button variant="contained" color={urgent ? "warning" : "primary"} startIcon={<MyLocationRounded />}
            onClick={() => sharing.start(trip)} sx={{ minHeight: 48, fontSize: 16 }}>
            {t("Compartir ubicación")}
          </Button>
        </Box>
      </Paper>
    );
  }

  if (sharing.status === "denied" || sharing.status === "unavailable") {
    return (
      <Alert severity="warning" icon={<LocationOffRounded />}>
        {sharing.status === "denied"
          ? t("El teléfono no permite usar la ubicación. Actívala en los ajustes del navegador para compartirla.")
          : t("Este teléfono no tiene GPS disponible.")}
      </Alert>
    );
  }

  return (
    <Box sx={{ display: "grid", gap: 1 }}>
      {sharing.backgroundPause && !sharing.paused && (
        <Alert severity="info" onClose={sharing.dismissBackgroundPause}>
          {t("La ubicación se pausó mientras la app estaba en segundo plano. Ya se reanudó.")}
        </Alert>
      )}
      <Alert severity={sharing.paused ? "info" : "success"} icon={sharing.paused ? <LocationOffRounded /> : <MyLocationRounded />}
        action={(
          <Button color="inherit" size="small" onClick={() => (sharing.paused ? sharing.resume() : sharing.pause())}>
            {sharing.paused ? t("Reanudar") : t("Pausar")}
          </Button>
        )}>
        {sharing.paused ? t("Ubicación en pausa")
          : sharing.lastRecordedAt
            ? t("Última ubicación enviada hace {{age}}", { age: formatAge(secondsSince(sharing.lastRecordedAt, now)) })
            : t("Esperando la primera ubicación...")}
      </Alert>
      {!sharing.paused && (
        <Box sx={{ px: 0.5 }}>
          {sharing.keepAwake !== null && (
            <FormControlLabel
              control={<Switch checked={sharing.keepAwake} onChange={(e) => sharing.setKeepAwake(e.target.checked)} />}
              label={t("Mantener la pantalla encendida")}
              sx={{ "& .MuiFormControlLabel-label": { fontSize: 15, fontWeight: 700 } }}
            />
          )}
          <Typography color="text.secondary" sx={{ fontSize: 13 }}>
            {t("La web comparte mientras está abierta en pantalla. Para compartir con el teléfono bloqueado, usa la app Android del conductor.")}
          </Typography>
        </Box>
      )}
    </Box>
  );
}

/**
 * «Comparte tu ubicación» en la lista de viajes (ADR-033): un toque y empieza, sin entrar al viaje. Solo
 * para un viaje en ruta que aún no se comparte; insiste cuando el GPS del camión no está reportando.
 */
export function ShareLocationBanner({ trip, gpsReporting }: { trip: SharedTrip; gpsReporting?: boolean }) {
  const sharing = usePositionSharing();
  if (!sharing || sharing.active?.tripId === trip.tripId) return null;
  const urgent = gpsReporting === false;
  return (
    <Alert
      severity={urgent ? "warning" : "info"}
      icon={urgent ? <GpsOffRounded /> : <MyLocationRounded />}
      action={(
        <Button color="inherit" variant="outlined" onClick={() => sharing.start(trip)} sx={{ minHeight: 44, fontWeight: 800 }}>
          {t("Compartir")}
        </Button>
      )}
      sx={{ alignItems: "center" }}
    >
      <Typography sx={{ fontWeight: 800, fontSize: 15 }}>
        {t("Comparte tu ubicación · {{shipment}}", { shipment: trip.shipmentNumber })}
      </Typography>
      <Typography sx={{ fontSize: 14 }}>
        {urgent
          ? t("Este camión no está enviando GPS: comparte tu ubicación para que la torre te vea.")
          : t("Así la torre ve dónde vas y avisa a tus clientes la hora de llegada.")}
      </Typography>
    </Alert>
  );
}
