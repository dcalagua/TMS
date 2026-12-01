import { ApiError } from "../api/httpClient";

/**
 * El registro de errores del navegador: un buffer circular en memoria, sin proveedor externo.
 *
 * <h2>Por qué no se envía a ningún sitio</h2>
 * El backend no tiene (todavía) un endpoint para logs del cliente, y meter un SaaS de errores
 * mandaría rutas, mensajes y pilas de un producto privado a un tercero. Lo que hay es lo mínimo
 * que permite a soporte diagnosticar un fallo con la persona al teléfono: los últimos
 * {@link MAX_ENTRIES} errores, visibles en el cajón oculto de diagnóstico
 * (`Ctrl+Alt+Shift+D`, o `?diagnostico=1`), con el código de correlación que el backend
 * devolvió cuando lo hubo. En desarrollo, además, se escriben en la consola.
 *
 * <h2>Qué NO se guarda</h2>
 * Ni cuerpos de petición o respuesta, ni la query string (puede llevar filtros con datos de
 * clientes), ni el token de un enlace público (`/t/:token`, `/w/:key` se enmascaran). Si algún día
 * existe el endpoint, esta es la única función que hay que cambiar para enviarlo.
 */

export type ClientErrorKind =
  /** Una pantalla entera falló al pintarse y la contuvo su límite de ruta. */
  | "render"
  /** Un bloque (mapa, gráfico, panel de IA) falló y lo contuvo su propio límite. */
  | "widget"
  /** Error de JavaScript sin capturar (`window.onerror`). */
  | "uncaught"
  /** Promesa rechazada que nadie atendió. */
  | "unhandled-rejection"
  /** El backend respondió 5xx (o un 4xx que merece quedar anotado). */
  | "api"
  /** No se pudo descargar el código de una pantalla: casi siempre, un despliegue nuevo. */
  | "chunk-load"
  /** El servidor dejó de responder (fallo de red, no un status HTTP). */
  | "network"
  /** Una consulta falló por algo que no es HTTP (un error de programación en `select`, p. ej.). */
  | "query";

export interface ClientErrorEntry {
  id: number;
  /** ISO-8601. */
  at: string;
  kind: ClientErrorKind;
  message: string;
  name: string | null;
  /** Ruta de la app en el momento del error, sin query string y con los tokens enmascarados. */
  route: string;
  /** Qué límite lo contuvo o qué parte lo reportó ("Mapa en vivo", "GET /orders"…). */
  scope: string | null;
  status: number | null;
  code: string | null;
  correlationId: string | null;
  stack: string | null;
  componentStack: string | null;
}

export const MAX_ENTRIES = 50;

/** El código que el backend devolvió con el error, si lo hubo. Es lo que soporte busca en los logs. */
export function correlationIdOf(error: unknown): string | null {
  return error instanceof ApiError ? error.correlationId : null;
}
const MAX_STACK = 4_000;

let entries: ClientErrorEntry[] = [];
let sequence = 1;
const listeners = new Set<() => void>();

/** `/t/<token>` y `/w/<clave>` son credenciales de solo lectura: no se guardan. */
export function sanitizeRoute(pathname: string): string {
  return pathname
    .replace(/^\/t\/[^/]+/, "/t/…")
    .replace(/^\/w\/[^/]+/, "/w/…");
}

function currentRoute(): string {
  try {
    return typeof window === "undefined" ? "" : sanitizeRoute(window.location.pathname);
  } catch {
    return "";
  }
}

function truncate(value: string | null | undefined, max = MAX_STACK): string | null {
  if (!value) return null;
  return value.length > max ? `${value.slice(0, max)}…` : value;
}

function messageOf(error: unknown): string {
  if (error instanceof Error) return error.message || error.name;
  if (typeof error === "string") return error;
  try {
    return JSON.stringify(error) ?? String(error);
  } catch {
    return String(error);
  }
}

function shouldLogToConsole(): boolean {
  return import.meta.env.DEV && import.meta.env.MODE !== "test";
}

export interface ReportOptions {
  kind: ClientErrorKind;
  scope?: string | null;
  componentStack?: string | null;
}

/** Anota un error en el buffer (y en la consola en desarrollo). Nunca lanza. */
export function reportClientError(error: unknown, options: ReportOptions): ClientErrorEntry | null {
  try {
    const api = error instanceof ApiError ? error : null;
    const entry: ClientErrorEntry = {
      id: sequence++,
      at: new Date().toISOString(),
      kind: options.kind,
      message: truncate(messageOf(error), 1_000) ?? "",
      name: error instanceof Error ? error.name : null,
      route: currentRoute(),
      scope: options.scope ?? null,
      status: api?.status ?? null,
      code: api?.code ?? null,
      correlationId: api?.correlationId ?? null,
      stack: error instanceof Error ? truncate(error.stack) : null,
      componentStack: truncate(options.componentStack),
    };
    entries = [entry, ...entries].slice(0, MAX_ENTRIES);
    if (shouldLogToConsole()) {
      console.error(`[eTMS:${entry.kind}]${entry.scope ? ` ${entry.scope}` : ""}`, error);
    }
    listeners.forEach((listener) => listener());
    return entry;
  } catch {
    return null;
  }
}

/** Lo registrado, del más reciente al más antiguo. La referencia cambia con cada anotación. */
export function getClientErrors(): readonly ClientErrorEntry[] {
  return entries;
}

export function clearClientErrors(): void {
  entries = [];
  listeners.forEach((listener) => listener());
}

export function subscribeClientErrors(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

let installed = false;

/**
 * Escucha los errores que nadie capturó. Idempotente: `main.tsx` la llama una vez, y llamarla de
 * nuevo (HMR) no duplica los oyentes.
 */
export function installGlobalErrorCapture(target: Window = window): void {
  if (installed) return;
  installed = true;
  target.addEventListener("error", (event: ErrorEvent) => {
    // Un recurso que no cargó (una imagen) también dispara `error`, sin `error` dentro: ruido.
    if (!event.error && !event.message) return;
    reportClientError(event.error ?? event.message, { kind: "uncaught" });
  });
  target.addEventListener("unhandledrejection", (event: PromiseRejectionEvent) => {
    const reason: unknown = event.reason;
    // Una petición cancelada al cambiar de pantalla no es un error.
    if (reason instanceof DOMException && reason.name === "AbortError") return;
    // Un 4xx ya lo explicó la pantalla que lo pidió.
    if (reason instanceof ApiError && reason.status < 500) return;
    reportClientError(reason, { kind: "unhandled-rejection" });
  });
}

/** Costura para tests. */
export function resetClientErrorLog(): void {
  entries = [];
  sequence = 1;
  listeners.clear();
}
