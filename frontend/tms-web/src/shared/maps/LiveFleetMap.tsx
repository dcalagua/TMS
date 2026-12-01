import { memo, useEffect, useRef, useState } from "react";
import { Alert, Box, useTheme } from "@mui/material";
import { DARK_TILE_FILTER, DEFAULT_CENTER, L, needsDarkTileFilter, stopIcon, tileLayer, ZOOM_COUNTRY } from "./leafletMap";
import { t } from "../../lib/i18n";
import { WidgetBoundary } from "../errors/WidgetBoundary";
import type { ComponentProps } from "react";

/** Un vehículo en el mapa en vivo: dónde está, de qué color, y hacia dónde va si se sabe. */
export interface LiveMapVehicle {
  id: string;
  latitude: number;
  longitude: number;
  color: string;
  /** Rumbo en grados, si el GPS lo dio: gira la flecha del marcador. */
  heading: number | null;
  /** Texto al pasar el ratón: placa y estado. */
  title: string;
  /** Texto corto sobre el marcador: la placa. */
  label: string;
}

/** La ruta del vehículo seleccionado: lo planificado (paradas) y lo reportado (rastro). */
export interface LiveMapRoute {
  origin: { latitude: number; longitude: number; name: string } | null;
  stops: { id: string; sequence: number; latitude: number; longitude: number; done: boolean; title: string }[];
  track: { latitude: number; longitude: number }[];
}

export interface LiveFleetMapProps {
  vehicles: LiveMapVehicle[];
  selectedId?: string | null;
  onSelect?: (id: string) => void;
  route?: LiveMapRoute | null;
  height?: number | string;
  /** Mapa pequeño (la tarjeta de la torre de control): sin etiquetas y sin zoom con la rueda. */
  compact?: boolean;
}

const escapeHtml = (value: string) => value.replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c] ?? c));

/**
 * El marcador del camión: un disco del color de su estado con una flecha de rumbo y, en el mapa
 * grande, la placa debajo. Forma propia (no la de una parada) para que posición y parada no se
 * confundan sin depender del color (ver `vehicleIcon`).
 */
export function truckIcon(color: string, heading: number | null, label: string | null, selected: boolean): L.DivIcon {
  const size = selected ? 38 : 30;
  const arrow = heading == null ? "" :
    `<g transform="rotate(${Math.round(heading)} 19 19)"><path d="M19 1 L24 9 L14 9 Z" fill="${color}" stroke="#fff" stroke-width="1"/></g>`;
  const tag = label
    ? `<div style="position:absolute;top:${size}px;left:50%;transform:translateX(-50%);white-space:nowrap;` +
      `font:700 11px Helvetica,Arial,sans-serif;background:#fff;color:#111;border:1px solid ${color};` +
      `border-radius:6px;padding:0 4px;line-height:16px;box-shadow:0 1px 2px rgba(0,0,0,.25)">${escapeHtml(label)}</div>`
    : "";
  return L.divIcon({
    className: "tms-map-truck",
    html:
      `<div style="position:relative;width:${size}px;height:${size}px">` +
      `<svg width="${size}" height="${size}" viewBox="0 0 38 38" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">` +
      arrow +
      `<circle cx="19" cy="20" r="${selected ? 12 : 11}" fill="${color}" stroke="#ffffff" stroke-width="3"/>` +
      `<path d="M12.5 16.5h9v7h-9z M21.5 18.5h3l2 2.5v2.5h-5z" fill="#ffffff"/>` +
      `<circle cx="15" cy="24.5" r="1.6" fill="${color}" stroke="#fff"/><circle cx="23.5" cy="24.5" r="1.6" fill="${color}" stroke="#fff"/>` +
      `</svg>${tag}</div>`,
    iconSize: [size, size],
    iconAnchor: [size / 2, size / 2],
  });
}

/**
 * La flota en ruta sobre Leaflet (ADR-033). Observación, nunca control: el mapa no ofrece ninguna
 * acción sobre el viaje y una posición no mueve nada (ADR-007).
 *
 * Se encuadra cuando cambia el conjunto de vehículos o la selección, no en cada refresco: quien
 * acercó el mapa no pierde su zoom cada 25 segundos. Sin agrupación de marcadores: no hay una
 * biblioteca de clustering en el proyecto y, a la escala objetivo (100-300 vehículos), el mapa es
 * legible; una agrupación escondería justo el camión rojo.
 */
function LiveFleetMapView({ vehicles, selectedId = null, onSelect, route = null, height = 480, compact = false }: LiveFleetMapProps) {
  const theme = useTheme();
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<L.Map | null>(null);
  const vehicleLayerRef = useRef<L.LayerGroup | null>(null);
  const routeLayerRef = useRef<L.LayerGroup | null>(null);
  const fittedRef = useRef<string>("");
  /** Un marcador por vehículo, con lo que dibuja su icono: ver la reconciliación más abajo. */
  const markersRef = useRef(new Map<string, { marker: L.Marker; iconKey: string; title: string }>());
  const onSelectRef = useRef(onSelect);
  const [failed, setFailed] = useState(false);
  onSelectRef.current = onSelect;

  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;
    let map: L.Map;
    try {
      map = L.map(container, {
        center: DEFAULT_CENTER,
        zoom: ZOOM_COUNTRY,
        scrollWheelZoom: !compact,
        zoomControl: !compact,
        attributionControl: true,
      });
      tileLayer().addTo(map);
      routeLayerRef.current = L.layerGroup().addTo(map);
      vehicleLayerRef.current = L.layerGroup().addTo(map);
      mapRef.current = map;
    } catch {
      setFailed(true);
      return;
    }
    const markers = markersRef.current;
    const observer = typeof ResizeObserver === "undefined" ? null : new ResizeObserver(() => map.invalidateSize());
    observer?.observe(container);
    return () => {
      observer?.disconnect();
      map.remove();
      markers.clear();
      mapRef.current = null;
      vehicleLayerRef.current = null;
      routeLayerRef.current = null;
    };
  }, [compact]);

  /**
   * Los marcadores se reconcilian por vehículo en vez de rehacerse: el mapa se refresca cada 25 s
   * con 100-300 camiones, y borrar y volver a crear cada marcador (su DOM, su icono SVG, su
   * oyente) en cada refresco era una ráfaga de trabajo para mover, a lo sumo, unos pocos puntos.
   * Ahora un camión que no se movió ni cambió de estado no se toca; uno que se movió solo cambia
   * de posición; el icono se rehace solo si cambió lo que dibuja (color, rumbo, placa, selección).
   */
  useEffect(() => {
    const map = mapRef.current;
    const layer = vehicleLayerRef.current;
    if (!map || !layer) return;
    const markers = markersRef.current;
    const present = new Set<string>();
    for (const vehicle of vehicles) {
      present.add(vehicle.id);
      const selected = vehicle.id === selectedId;
      const label = compact ? null : vehicle.label;
      const heading = vehicle.heading == null ? null : Math.round(vehicle.heading);
      const iconKey = `${vehicle.color}|${heading ?? ""}|${label ?? ""}|${selected ? 1 : 0}`;
      const opacity = selectedId && !selected ? 0.55 : 1;
      const existing = markers.get(vehicle.id);
      if (!existing) {
        const marker = L.marker([vehicle.latitude, vehicle.longitude], {
          icon: truckIcon(vehicle.color, heading, label, selected),
          title: vehicle.title,
          keyboard: true,
          zIndexOffset: selected ? 1000 : 0,
          opacity,
        });
        marker.on("click", () => onSelectRef.current?.(vehicle.id));
        layer.addLayer(marker);
        markers.set(vehicle.id, { marker, iconKey, title: vehicle.title });
        continue;
      }
      const { marker } = existing;
      const position = marker.getLatLng();
      if (position.lat !== vehicle.latitude || position.lng !== vehicle.longitude) {
        marker.setLatLng([vehicle.latitude, vehicle.longitude]);
      }
      if (existing.iconKey !== iconKey) {
        marker.setIcon(truckIcon(vehicle.color, heading, label, selected));
        existing.iconKey = iconKey;
      }
      if (existing.title !== vehicle.title) {
        marker.getElement()?.setAttribute("title", vehicle.title);
        existing.title = vehicle.title;
      }
      marker.setOpacity(opacity);
      marker.setZIndexOffset(selected ? 1000 : 0);
    }
    for (const [id, { marker }] of markers) {
      if (!present.has(id)) {
        layer.removeLayer(marker);
        markers.delete(id);
      }
    }
  }, [vehicles, selectedId, compact]);

  useEffect(() => {
    const map = mapRef.current;
    const layer = routeLayerRef.current;
    if (!map || !layer) return;
    layer.clearLayers();
    if (!route) return;
    const ink = theme.palette.primary.main;
    const planned: L.LatLngTuple[] = [];
    if (route.origin) planned.push([route.origin.latitude, route.origin.longitude]);
    route.stops.forEach((stop) => planned.push([stop.latitude, stop.longitude]));
    if (planned.length >= 2) {
      layer.addLayer(L.polyline(planned, { color: ink, weight: 4, opacity: 0.55 }));
    }
    if (route.track.length >= 2) {
      layer.addLayer(L.polyline(route.track.map((p) => [p.latitude, p.longitude] as L.LatLngTuple), {
        color: theme.palette.info.main, weight: 3, opacity: 0.85, dashArray: "6 6",
      }));
    }
    if (route.origin) {
      layer.addLayer(L.marker([route.origin.latitude, route.origin.longitude], {
        icon: stopIcon("O", true, "#1a1a1a"), title: route.origin.name, keyboard: false,
      }));
    }
    route.stops.forEach((stop) => {
      layer.addLayer(L.marker([stop.latitude, stop.longitude], {
        icon: stopIcon(String(stop.sequence), stop.done, stop.done ? theme.palette.success.main : ink),
        title: stop.title, keyboard: false,
      }));
    });
  }, [route, theme]);

  // Encuadre: al cambiar el conjunto de vehículos o la selección, nunca en cada refresco.
  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;
    const routePoints: L.LatLngTuple[] = route
      ? [
        ...(route.origin ? [[route.origin.latitude, route.origin.longitude] as L.LatLngTuple] : []),
        ...route.stops.map((s) => [s.latitude, s.longitude] as L.LatLngTuple),
      ]
      : [];
    const selected = selectedId ? vehicles.find((v) => v.id === selectedId) : undefined;
    const key = selectedId ? `sel:${selectedId}:${routePoints.length}` : `all:${vehicles.map((v) => v.id).sort().join("|")}`;
    if (key === fittedRef.current) return;
    const points: L.LatLngTuple[] = selectedId
      ? [...routePoints, ...(selected ? [[selected.latitude, selected.longitude] as L.LatLngTuple] : [])]
      : vehicles.map((v) => [v.latitude, v.longitude] as L.LatLngTuple);
    if (points.length === 0) return;
    fittedRef.current = key;
    if (points.length === 1) {
      map.setView(points[0], 14);
    } else {
      map.fitBounds(L.latLngBounds(points), { padding: [36, 36], maxZoom: 15 });
    }
  }, [vehicles, selectedId, route]);

  if (failed) {
    return <Alert severity="info" role="status">{t("El mapa no está disponible.")}</Alert>;
  }

  return (
    <Box
      ref={containerRef}
      role="application"
      aria-label={t("Mapa de la flota en ruta")}
      sx={{
        height, minHeight: compact ? 200 : 320, borderRadius: "10px", border: "1px solid", borderColor: "divider",
        overflow: "hidden",
        "& .leaflet-pane": { zIndex: 0 },
        "& .leaflet-top, & .leaflet-bottom": { zIndex: 1 },
        "& .tms-map-truck": { background: "transparent", border: 0 },
        ...(theme.palette.mode === "dark" && needsDarkTileFilter()
          ? { "& .leaflet-tile": { filter: DARK_TILE_FILTER } }
          : {}),
      }}
    />
  );
}

/**
 * Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. Y `memo`:
 * la pantalla del mapa en vivo se repinta cada segundo por su reloj, y el mapa no tiene por qué.
 */
export const LiveFleetMap = memo(function LiveFleetMap(props: ComponentProps<typeof LiveFleetMapView>) {
  return <WidgetBoundary label="el mapa"><LiveFleetMapView {...props} /></WidgetBoundary>;
});
