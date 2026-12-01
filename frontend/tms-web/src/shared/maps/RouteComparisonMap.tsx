import { useEffect, useRef, useState } from "react";
import { Alert, Box, Typography, useTheme } from "@mui/material";
import {
  DARK_TILE_FILTER, DEFAULT_CENTER, L, needsDarkTileFilter, stopIcon, tileLayer, ZOOM_COUNTRY,
} from "./leafletMap";
import { t } from "../../lib/i18n";
import { WidgetBoundary } from "../errors/WidgetBoundary";
import type { ComponentProps } from "react";

/** Un punto con nombre; las coordenadas nulas significan "sin geocodificar" y no se dibujan. */
export interface RoutePoint {
  id: string;
  label: string;
  latitude: number | null;
  longitude: number | null;
}

export interface RouteComparisonMapProps {
  origin: RoutePoint | null;
  /** El orden actual, en su secuencia. Se dibuja punteado y gris: es lo que se reemplazaría. */
  before: RoutePoint[];
  /** El orden propuesto. Línea continua del color primario y marcadores numerados con su secuencia. */
  after: RoutePoint[];
  height?: number;
}

/**
 * Dos recorridos del mismo viaje sobre un mapa: el actual y el propuesto (ADR-034).
 *
 * Las líneas son rectas entre paradas, igual que en `TripStopMap`: dicen en qué orden se visita,
 * no por qué calles. La distancia de verdad es la cifra del panel, que viene del puerto de rutas.
 * Los números de los marcadores son los del orden propuesto, que es el que se aplicaría.
 *
 * Sobre Leaflet y sin clave de API, como el resto de mapas del producto.
 */
function RouteComparisonMapView({ origin, before, after, height = 320 }: RouteComparisonMapProps) {
  const theme = useTheme();
  const ink = theme.palette.text.primary;
  const proposedColor = theme.palette.primary.main;
  const currentColor = theme.palette.text.disabled;

  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<L.Map | null>(null);
  const layersRef = useRef<L.Layer[]>([]);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;
    let map: L.Map;
    try {
      map = L.map(container, { center: DEFAULT_CENTER, zoom: ZOOM_COUNTRY, scrollWheelZoom: false });
      tileLayer().addTo(map);
      mapRef.current = map;
    } catch {
      // Igual que TripStopMap: la única forma de volver a pintar cuando Leaflet no arranca.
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

    const located = (point: RoutePoint | null): point is RoutePoint & { latitude: number; longitude: number } =>
      point !== null && point.latitude !== null && point.longitude !== null;
    const path = (points: RoutePoint[]): L.LatLngTuple[] => {
      const all = [origin, ...points].filter(located);
      return all.map((point) => [point.latitude, point.longitude]);
    };

    const beforePath = path(before);
    const afterPath = path(after);
    if (beforePath.length >= 2) {
      add(L.polyline(beforePath, { color: currentColor, weight: 3, opacity: 0.9, dashArray: "6 8" }));
    }
    if (afterPath.length >= 2) {
      add(L.polyline(afterPath, { color: proposedColor, weight: 4, opacity: 0.85 }));
    }

    if (located(origin)) {
      add(L.marker([origin.latitude, origin.longitude], {
        icon: stopIcon("0", true, ink), title: origin.label, zIndexOffset: 500, keyboard: false,
      }));
    }
    after.forEach((point, index) => {
      if (!located(point)) return;
      add(L.marker([point.latitude, point.longitude], {
        icon: stopIcon(String(index + 1), false, proposedColor), title: point.label, zIndexOffset: 100 + index,
      }));
    });

    const everything = [...beforePath, ...afterPath];
    if (everything.length === 0) return;
    if (everything.length === 1) {
      map.setView(everything[0], 14);
    } else {
      map.fitBounds(L.latLngBounds(everything), { padding: [28, 28] });
    }
  }, [origin, before, after, ink, proposedColor, currentColor]);

  if (failed) {
    return (
      <Alert severity="info" role="status">
        {t("El mapa no está disponible. Las cifras de la comparación siguen siendo válidas.")}
      </Alert>
    );
  }

  return (
    <Box>
      <Box
        ref={containerRef}
        role="application"
        aria-label={t("Mapa de recorrido actual y propuesto")}
        sx={{
          height, borderRadius: "10px", border: "1px solid", borderColor: "divider", overflow: "hidden",
          "& .leaflet-pane": { zIndex: 0 },
          "& .leaflet-top, & .leaflet-bottom": { zIndex: 1 },
          ...(theme.palette.mode === "dark" && needsDarkTileFilter()
            ? { "& .leaflet-tile": { filter: DARK_TILE_FILTER } }
            : {}),
        }}
      />
      <Box sx={{ display: "flex", gap: 2, mt: 0.75, flexWrap: "wrap" }}>
        <Legend color={currentColor} dashed label={t("Recorrido actual")} />
        <Legend color={proposedColor} label={t("Recorrido propuesto")} />
      </Box>
    </Box>
  );
}

function Legend({ color, label, dashed = false }: { color: string; label: string; dashed?: boolean }) {
  return (
    <Box sx={{ display: "flex", alignItems: "center", gap: 0.75 }}>
      <Box
        aria-hidden
        sx={{ width: 26, height: 0, borderTop: `3px ${dashed ? "dashed" : "solid"} ${color}` }}
      />
      <Typography variant="caption" color="text.secondary">{label}</Typography>
    </Box>
  );
}

/** Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. */
export function RouteComparisonMap(props: ComponentProps<typeof RouteComparisonMapView>) {
  return <WidgetBoundary label="el mapa"><RouteComparisonMapView {...props} /></WidgetBoundary>;
}
