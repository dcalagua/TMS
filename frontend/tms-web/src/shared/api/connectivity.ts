import { useSyncExternalStore } from "react";

/**
 * ¿Hay red y responde el servidor?
 *
 * Dos señales y no una, porque `navigator.onLine` solo sabe si hay una interfaz de red: con wifi
 * de hotel, VPN caída o el backend reiniciándose dice «en línea» y nada carga. La segunda señal la
 * pone `httpClient`: una petición que no obtuvo respuesta alguna (el `TypeError` de `fetch`) marca
 * el servidor como inalcanzable, y la siguiente que obtenga cualquier respuesta lo desmarca.
 *
 * Lo leen el aviso de la oficina (`ConnectivityBanner`) y el cajón de diagnóstico. El portal de
 * transportistas tiene su propio modo sin señal (ADR-019) y no depende de esto.
 */
export interface ConnectivitySnapshot {
  /** `navigator.onLine`. */
  online: boolean;
  /** La última petición no obtuvo respuesta del servidor. */
  serverUnreachable: boolean;
}

const listeners = new Set<() => void>();

function readOnline(): boolean {
  return typeof navigator === "undefined" || navigator.onLine !== false;
}

let snapshot: ConnectivitySnapshot = { online: readOnline(), serverUnreachable: false };

function publish(next: ConnectivitySnapshot): void {
  if (next.online === snapshot.online && next.serverUnreachable === snapshot.serverUnreachable) return;
  snapshot = next;
  listeners.forEach((listener) => listener());
}

let windowListenersInstalled = false;

function installWindowListeners(): void {
  if (windowListenersInstalled || typeof window === "undefined") return;
  windowListenersInstalled = true;
  window.addEventListener("online", () => publish({ online: true, serverUnreachable: snapshot.serverUnreachable }));
  window.addEventListener("offline", () => publish({ online: false, serverUnreachable: snapshot.serverUnreachable }));
}

export function subscribeConnectivity(listener: () => void): () => void {
  installWindowListeners();
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function getConnectivity(): ConnectivitySnapshot {
  return snapshot;
}

/** Una petición salió y no volvió nada: ni un 500, nada. Devuelve true si es un cambio de estado. */
export function noteNetworkFailure(): boolean {
  const changed = !snapshot.serverUnreachable;
  publish({ online: readOnline(), serverUnreachable: true });
  return changed;
}

/** Una petición obtuvo una respuesta del servidor, sea cual sea su status. */
export function noteNetworkSuccess(): void {
  if (!snapshot.serverUnreachable && snapshot.online) return;
  publish({ online: true, serverUnreachable: false });
}

export function useConnectivity(): ConnectivitySnapshot {
  return useSyncExternalStore(subscribeConnectivity, getConnectivity, getConnectivity);
}

/** True para el error que lanza `fetch` cuando no hubo respuesta (sin red, DNS, CORS, servidor caído). */
export function isNetworkError(error: unknown): boolean {
  return error instanceof TypeError && /fetch|network|load failed|timed out/i.test(error.message);
}

/** Costura para tests. */
export function resetConnectivity(): void {
  snapshot = { online: readOnline(), serverUnreachable: false };
  listeners.clear();
}
