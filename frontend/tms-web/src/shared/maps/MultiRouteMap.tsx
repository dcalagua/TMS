import { useEffect, useRef, useState } from "react";
import { Alert, Box, useTheme } from "@mui/material";
import { DARK_TILE_FILTER, DEFAULT_CENTER, L, needsDarkTileFilter, stopIcon, tileLayer, ZOOM_COUNTRY } from "./leafletMap";
import { t } from "../../lib/i18n";
import { WidgetBoundary } from "../errors/WidgetBoundary";
import { escapeHtml, groupByPosition, namesList, sequenceLabel } from "./colocated";
import type { ComponentProps } from "react";

/** Una ruta: el depósito primero y luego sus paradas en secuencia, como [lat, lon]. */
export interface MapRoute {
  id: string;
  label: string;
  color: string;
  path: [number, number][];
  /** Nombre de cada parada, en el mismo orden que `path` sin el depósito. */
  stopNames?: string[];
}

export interface MultiRouteMapProps {
  routes: MapRoute[];
  depot: { latitude: number; longitude: number; label: string } | null;
  height?: number;
  ariaLabel: string;
}

/**
 * Varias rutas a la vez sobre Leaflet, un color por vehículo (comparador Drivin vs EBIM). Las
 * líneas son rectas entre paradas, como en `RouteComparisonMap`: dicen en qué orden se visita, no
 * por qué calles; la distancia de verdad es la cifra del panel, medida con el puerto de rutas.
 */
function MultiRouteMapView({ routes, depot, height = 380, ariaLabel }: MultiRouteMapProps) {
  const theme = useTheme();
  const ink = theme.palette.text.primary;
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

    routes.forEach((route) => {
      const points = route.path.filter((p) => p.length === 2) as L.LatLngTuple[];
      if (points.length >= 2) add(L.polyline(points, { color: route.color, weight: 3, opacity: 0.85 }));
      // Varias paradas en el mismo punto (los puestos de un mercado) son UN marcador con su número
      // de paradas, no quince círculos apilados que parecen uno.
      const stops = points.slice(1).map((point, index) => ({ point, index, name: route.stopNames?.[index] ?? "" }));
      groupByPosition(stops, (stop) => [stop.point[0], stop.point[1]]).forEach(({ position, items }) => {
        if (items.length === 1) {
          const [stop] = items;
          add(L.circleMarker(position, { radius: 5, color: "#ffffff", weight: 1.5, fillColor: route.color, fillOpacity: 1 })
            .bindTooltip(escapeHtml(`${route.label} · ${stop.index + 1}. ${stop.name}`)));
          return;
        }
        const label = sequenceLabel(items.map((stop) => stop.index + 1));
        add(L.marker(position, { icon: stopIcon(String(items.length), true, route.color), keyboard: false, zIndexOffset: 300 })
          .bindTooltip(`<b>${escapeHtml(route.label)} · ${t("{{n}} paradas en este punto", { n: items.length })} (${label})</b><br>`
            + namesList(items.map((stop) => `${stop.index + 1}. ${stop.name}`))));
      });
      everything.push(...points);
    });
    if (depot) {
      add(L.marker([depot.latitude, depot.longitude], {
        icon: stopIcon("D", true, ink), title: depot.label, zIndexOffset: 500, keyboard: false,
      }));
      everything.push([depot.latitude, depot.longitude]);
    }
    if (everything.length > 1) map.fitBounds(L.latLngBounds(everything), { padding: [20, 20] });
  }, [routes, depot, ink]);

  if (failed) {
    return <Alert severity="info" role="status">{t("El mapa no está disponible. Las cifras de la comparación siguen siendo válidas.")}</Alert>;
  }
  return (
    <Box
      ref={containerRef}
      role="application"
      aria-label={ariaLabel}
      sx={{
        height, borderRadius: "10px", border: "1px solid", borderColor: "divider", overflow: "hidden",
        "& .leaflet-pane": { zIndex: 0 },
        "& .leaflet-top, & .leaflet-bottom": { zIndex: 1 },
        ...(theme.palette.mode === "dark" && needsDarkTileFilter() ? { "& .leaflet-tile": { filter: DARK_TILE_FILTER } } : {}),
      }}
    />
  );
}

/** Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. */
export function MultiRouteMap(props: ComponentProps<typeof MultiRouteMapView>) {
  return <WidgetBoundary label="el mapa"><MultiRouteMapView {...props} /></WidgetBoundary>;
}
