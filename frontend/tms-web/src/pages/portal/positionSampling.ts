/**
 * Cuándo el portal guarda una ubicación del teléfono para la oficina (ADR-033), sin React.
 *
 * El navegador entrega lecturas de `watchPosition` tan seguido como quiere (a veces cada segundo).
 * Guardar todas gastaría batería, datos y la cola sin señal, y el servidor igual se queda con una
 * por minuto. La regla:
 *
 * - nunca dos en menos de {@link MIN_INTERVAL_MS} (el mismo piso que aplica el servidor);
 * - pasado ese minuto, se guarda si el vehículo se movió al menos {@link MIN_DISTANCE_M};
 * - parado, una cada {@link HEARTBEAT_MS}, para que la oficina no lo vea «sin señal» en un semáforo
 *   largo o descargando;
 * - una lectura con un margen de error mayor que {@link MAX_ACCURACY_M} no es un lugar: se ignora.
 */

export const MIN_INTERVAL_MS = 60_000;
export const MIN_DISTANCE_M = 150;
export const HEARTBEAT_MS = 5 * 60_000;
export const MAX_ACCURACY_M = 500;
/** Lo más que la cola guarda de ubicaciones sin enviar (unas 4 horas a una por minuto). */
export const MAX_QUEUED_POSITIONS = 240;

export interface Fix {
  /** Epoch ms de la lectura. */
  at: number;
  latitude: number;
  longitude: number;
  accuracyM: number | null;
}

/** Metros entre dos puntos (haversine sobre el radio medio terrestre). */
export function distanceMeters(a: { latitude: number; longitude: number }, b: { latitude: number; longitude: number }): number {
  const R = 6_371_008.8;
  const toRad = (deg: number) => (deg * Math.PI) / 180;
  const dLat = toRad(b.latitude - a.latitude);
  const dLon = toRad(b.longitude - a.longitude);
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(toRad(a.latitude)) * Math.cos(toRad(b.latitude)) * Math.sin(dLon / 2) ** 2;
  return 2 * R * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
}

export function shouldRecord(last: Fix | null, fix: Fix): boolean {
  if (fix.accuracyM != null && fix.accuracyM > MAX_ACCURACY_M) return false;
  if (!last) return true;
  const elapsed = fix.at - last.at;
  if (elapsed < MIN_INTERVAL_MS) return false;
  return distanceMeters(last, fix) >= MIN_DISTANCE_M || elapsed >= HEARTBEAT_MS;
}

/** De un `GeolocationPosition` a lo que viaja: 6 decimales, km/h y rumbo en [0, 360). */
export function toPositionInput(coords: {
  latitude: number; longitude: number; accuracy: number | null; speed: number | null; heading: number | null;
}, at: number) {
  const speedKph = coords.speed != null && Number.isFinite(coords.speed) && coords.speed >= 0
    ? Math.min(400, Math.round(coords.speed * 3.6 * 100) / 100) : null;
  const heading = coords.heading != null && Number.isFinite(coords.heading) && coords.heading >= 0
    ? Math.round((coords.heading % 360) * 100) / 100 : null;
  return {
    recordedAt: new Date(at).toISOString(),
    latitude: Number(coords.latitude.toFixed(6)),
    longitude: Number(coords.longitude.toFixed(6)),
    accuracyM: coords.accuracy != null && Number.isFinite(coords.accuracy) ? Math.round(coords.accuracy) : null,
    speedKph,
    headingDegrees: heading != null && heading >= 360 ? 0 : heading,
  };
}
