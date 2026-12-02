import { useEffect, useRef, useState, type ComponentProps } from "react";
import { Alert, Box, useTheme } from "@mui/material";
import {
  DARK_TILE_FILTER, DEFAULT_CENTER, L, needsDarkTileFilter, pinIcon, stopIcon, tileLayer, ZOOM_ADDRESS, ZOOM_COUNTRY,
} from "./leafletMap";
import { t } from "../../lib/i18n";
import { WidgetBoundary } from "../errors/WidgetBoundary";

export interface ReviewMapPoint {
  latitude: number;
  longitude: number;
}

export interface ReviewMapStop extends ReviewMapPoint {
  id: string;
  sequence: number;
  label: string;
}

export interface ReviewMapFinding extends ReviewMapPoint {
  id: string;
  /** El texto del marcador: el tipo de hallazgo y su hora. */
  label: string;
  warning: boolean;
}

export interface ExecutionReviewMapProps {
  origin?: (ReviewMapPoint & { label: string }) | null;
  /** Las paradas planificadas, en su orden: trazo continuo entre ellas. */
  stops: ReviewMapStop[];
  /** Por dónde pasó el camión según el GPS, del más antiguo al más nuevo: trazo discontinuo. */
  track: ReviewMapPoint[];
  findings: ReviewMapFinding[];
  height?: number;
}

/**
 * Lo planificado contra lo que pasó, en un mapa: las paradas numeradas y unidas en su orden (trazo
 * continuo, lo decidido), el rastro del GPS (trazo discontinuo, lo observado) y un pin por cada
 * hallazgo con lugar. Sin proveedor de rutas, la línea entre paradas es recta - es el orden, no el
 * camino. Solo informa: este mapa no ofrece ninguna acción (ADR-007).
 */
function ExecutionReviewMapView({ origin, stops, track, findings, height = 320 }: ExecutionReviewMapProps) {
  const theme = useTheme();
  const planColor = theme.palette.primary.main;
  const trackColor = theme.palette.info.main;
  const warningColor = theme.palette.error.main;
  const infoColor = theme.palette.warning.main;

  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<L.Map | null>(null);
  const layersRef = useRef<L.Layer[]>([]);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;
    let map: L.Map;
    try {
      map = L.map(container, { center: DEFAULT_CENTER, zoom: ZOOM_COUNTRY, scrollWheelZoom: false, zoomControl: true });
      tileLayer().addTo(map);
      mapRef.current = map;
    } catch {
      setFailed(true);
      return;
    }
    const observer = new ResizeObserver(() => map.invalidateSize());
    observer.observe(container);
    return () => {
      observer.disconnect();
      map.remove();
      mapRef.current = null;
      layersRef.current = [];
    };
  }, []);

  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;
    layersRef.current.forEach((layer) => layer.remove());
    layersRef.current = [];
    const add = (layer: L.Layer) => { layer.addTo(map); layersRef.current.push(layer); };

    const everything: L.LatLngTuple[] = [];
    const planned: L.LatLngTuple[] = [];
    if (origin) {
      const here: L.LatLngTuple = [origin.latitude, origin.longitude];
      planned.push(here);
      everything.push(here);
      add(L.marker(here, { icon: stopIcon("A", true, planColor), title: origin.label, keyboard: false }));
    }
    [...stops].sort((a, b) => a.sequence - b.sequence).forEach((stop) => {
      const here: L.LatLngTuple = [stop.latitude, stop.longitude];
      planned.push(here);
      everything.push(here);
      add(L.marker(here, { icon: stopIcon(String(stop.sequence), false, planColor), title: stop.label, keyboard: false }));
    });
    if (planned.length >= 2) {
      add(L.polyline(planned, { color: planColor, weight: 2, opacity: 0.5 }));
    }

    const trail: L.LatLngTuple[] = track.map((point) => [point.latitude, point.longitude]);
    if (trail.length >= 2) {
      add(L.polyline(trail, { color: trackColor, weight: 3, opacity: 0.8, dashArray: "6 6", lineCap: "round" }));
    }
    everything.push(...trail);

    findings.forEach((finding) => {
      const here: L.LatLngTuple = [finding.latitude, finding.longitude];
      everything.push(here);
      add(L.marker(here, {
        icon: pinIcon(finding.warning ? warningColor : infoColor), title: finding.label, keyboard: false,
      }));
    });

    if (everything.length === 1) {
      map.setView(everything[0], ZOOM_ADDRESS);
    } else if (everything.length > 1) {
      map.fitBounds(L.latLngBounds(everything), { padding: [28, 28] });
    }
  }, [origin, stops, track, findings, planColor, trackColor, warningColor, infoColor]);

  if (failed) {
    return <Alert severity="info" role="status">{t("El mapa no está disponible en este momento.")}</Alert>;
  }

  return (
    <Box
      ref={containerRef}
      role="application"
      aria-label={t("Mapa de la retroalimentación del viaje")}
      sx={{
        height,
        borderRadius: "10px",
        border: "1px solid",
        borderColor: "divider",
        overflow: "hidden",
        "& .leaflet-pane": { zIndex: 0 },
        "& .leaflet-top, & .leaflet-bottom": { zIndex: 1 },
        ...(theme.palette.mode === "dark" && needsDarkTileFilter()
          ? { "& .leaflet-tile": { filter: DARK_TILE_FILTER } }
          : {}),
      }}
    />
  );
}

/** Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. */
export function ExecutionReviewMap(props: ComponentProps<typeof ExecutionReviewMapView>) {
  return <WidgetBoundary label="el mapa"><ExecutionReviewMapView {...props} /></WidgetBoundary>;
}
