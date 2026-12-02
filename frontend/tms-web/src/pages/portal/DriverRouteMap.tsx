import { useEffect, useRef, useState } from "react";
import { Alert, Box, useTheme } from "@mui/material";
import {
  DARK_TILE_FILTER, DEFAULT_CENTER, L, needsDarkTileFilter, stopIcon, tileLayer, vehicleIcon, ZOOM_COUNTRY,
} from "../../shared/maps/leafletMap";
import { decodePolyline, type PortalRoute, type RouteStop } from "../../shared/api/driverRouteApi";
import { t } from "../../lib/i18n";
import { stopTone, type StopTone } from "./driverRoute";

/**
 * El mapa del conductor (ADR-045): el origen como «0», cada parada con su número y el color de cómo va,
 * la posición del camión, y la línea del recorrido.
 *
 * La línea es por calles solo cuando el servidor la trae (`geometry`, un proveedor como OSRM) y el orden
 * que se ve es el guardado. Si no, o mientras el conductor prueba otro orden, son líneas rectas
 * discontinuas - y el texto de abajo lo dice: no siguen las calles. Para manejar están Google Maps y Waze.
 */
export function DriverRouteMap({ route, stops, draft, height = 300 }: {
  route: PortalRoute;
  /** Las paradas en el orden que se muestra (el guardado o el que se está probando). */
  stops: RouteStop[];
  /** Hay un orden sin guardar: la línea por calles ya no corresponde. */
  draft: boolean;
  height?: number;
}) {
  const theme = useTheme();
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<L.Map | null>(null);
  const layersRef = useRef<L.Layer[]>([]);
  const [failed, setFailed] = useState(false);

  const ink = theme.palette.text.primary;
  const vehicleColor = theme.palette.info.main;
  const lineColor = theme.palette.primary.main;

  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;
    let map: L.Map;
    try {
      map = L.map(container, { center: DEFAULT_CENTER, zoom: ZOOM_COUNTRY, scrollWheelZoom: false });
      tileLayer().addTo(map);
      mapRef.current = map;
    } catch {
      // Como en TripStopMap: la única forma de volver a pintar cuando Leaflet no arranca sobre un nodo
      // que solo existe después del render.
      setFailed(true);
      return;
    }
    const observer = typeof ResizeObserver === "undefined" ? null : new ResizeObserver(() => map.invalidateSize());
    observer?.observe(container);
    return () => {
      observer?.disconnect();
      map.remove();
      mapRef.current = null;
      layersRef.current = [];
    };
  }, []);

  const road = !draft && route.geometry ? route.geometry : null;

  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;
    layersRef.current.forEach((layer) => layer.remove());
    layersRef.current = [];
    const add = (layer: L.Layer) => { layer.addTo(map); layersRef.current.push(layer); };
    const tones: Record<StopTone, string> = {
      pending: theme.palette.text.primary,
      here: theme.palette.info.main,
      done: theme.palette.success.main,
      failed: theme.palette.error.main,
      skipped: theme.palette.warning.main,
    };

    const path: L.LatLngTuple[] = [];
    const origin = route.origin;
    if (origin && origin.latitude != null && origin.longitude != null) {
      path.push([origin.latitude, origin.longitude]);
      add(L.marker([origin.latitude, origin.longitude], {
        icon: stopIcon("0", true, ink), title: origin.name ?? t("Origen"), zIndexOffset: 500, keyboard: false,
      }));
    }
    stops.forEach((stop, index) => {
      if (stop.latitude == null || stop.longitude == null) return;
      path.push([stop.latitude, stop.longitude]);
      const tone = stopTone(stop.status);
      add(L.marker([stop.latitude, stop.longitude], {
        icon: stopIcon(String(index + 1), tone !== "pending", tones[tone]),
        title: `${index + 1}. ${stop.locationName ?? stop.locationCode ?? t("Parada")}`,
        zIndexOffset: 100 + index,
      }));
    });

    if (road) {
      const line = decodePolyline(road.polyline, road.encoding === "polyline5" ? 5 : 6);
      if (line.length >= 2) add(L.polyline(line, { color: lineColor, weight: 4, opacity: 0.85 }));
    } else if (path.length >= 2) {
      add(L.polyline(path, { color: lineColor, weight: 3, opacity: 0.8, dashArray: "6 8" }));
    }

    const everything = [...path];
    if (route.position) {
      const here: L.LatLngTuple = [route.position.latitude, route.position.longitude];
      everything.push(here);
      add(L.marker(here, {
        icon: vehicleIcon(vehicleColor), title: t("Tu camión"), zIndexOffset: 900, keyboard: false,
      }));
    }
    if (everything.length === 0) return;
    const bounds = L.latLngBounds(everything);
    if (everything.length === 1) map.setView(bounds.getCenter(), 14);
    else map.fitBounds(bounds, { padding: [28, 28] });
  }, [route, stops, road, ink, vehicleColor, lineColor, theme]);

  if (failed) {
    return <Alert severity="warning" role="status">{t("El mapa no se pudo cargar en este teléfono.")}</Alert>;
  }
  return (
    <Box>
      <Box
        ref={containerRef}
        role="application"
        aria-label={t("Mapa de la ruta")}
        sx={{
          height, borderRadius: 2, overflow: "hidden", border: "1px solid", borderColor: "divider",
          ...(theme.palette.mode === "dark" && needsDarkTileFilter()
            ? { "& .leaflet-tile-pane": { filter: DARK_TILE_FILTER } } : {}),
        }}
      />
      <Box component="p" sx={{ m: 0, mt: 0.75, fontSize: 13, color: "text.secondary" }}>
        {road
          ? t("Recorrido por calles. Para manejar, abre Google Maps o Waze en cada parada.")
          : t("Líneas rectas: no siguen las calles. Para manejar, abre Google Maps o Waze en cada parada.")}
      </Box>
    </Box>
  );
}
