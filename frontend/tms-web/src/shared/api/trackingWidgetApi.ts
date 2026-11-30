import { appEnv } from "../config/env";
import { ApiError, apiRequest, type ProblemDetails } from "./httpClient";
import type { PublicTrackingView } from "./trackingLinksApi";

/**
 * El widget de seguimiento para la web del cliente (V86, addendum 2 de ADR-029).
 *
 * Dos superficies, como los enlaces: la de oficina (`/tracking-widget`, con sesión y `X-Company-Id`) y la
 * pública (`/public/tracking/widget/{clave}/lookup`), que se llama **sin** sesión. La clave del widget es
 * pública (va en el HTML de la tienda); lo que protege un pedido son los cuatro dígitos del teléfono.
 */

export interface TrackingWidgetView {
  /** `false`: nunca se guardó, todavía no tiene clave. */
  configured: boolean;
  enabled: boolean;
  widgetKey: string | null;
  allowedOrigins: string[];
  themeColor: string;
  version: number | null;
  updatedAt: string | null;
}

export interface TrackingWidgetRequest {
  enabled: boolean;
  allowedOrigins: string[];
  themeColor: string;
  version: number | null;
}

export function fetchTrackingWidget(companyId: string, signal?: AbortSignal): Promise<TrackingWidgetView> {
  return apiRequest<TrackingWidgetView>("/tracking-widget", { companyId, signal });
}

export function saveTrackingWidget(companyId: string, request: TrackingWidgetRequest): Promise<TrackingWidgetView> {
  return apiRequest<TrackingWidgetView>("/tracking-widget", { method: "PUT", companyId, body: request });
}

export function rotateTrackingWidgetKey(companyId: string): Promise<TrackingWidgetView> {
  return apiRequest<TrackingWidgetView>("/tracking-widget/rotate-key", { method: "POST", companyId });
}

/**
 * El fragmento que el cliente pega en su web: un `<script>` del frontend de TMS que pinta un iframe a
 * `/w/<clave>`. `origin` es el del frontend (donde vive `widget.js`), no el de la API.
 */
export function widgetSnippet(widgetKey: string, themeColor: string, origin: string = window.location.origin): string {
  const base = origin.replace(/\/+$/, "");
  return `<script src="${base}/widget.js" data-key="${widgetKey}" data-color="${themeColor}" async></script>`;
}

/** Lo que el backend acepta como origen (V86): https, o http solo para localhost; sin ruta ni comodines. */
const ORIGIN_SHAPE = /^(https:\/\/[^/\s*:]+(:\d+)?|http:\/\/(localhost|127\.0\.0\.1)(:\d+)?)\/?$/i;

/** Un sitio permitido normalizado como el servidor (minúsculas, sin barra final), o `null` si no lo acepta. */
export function normalizeOrigin(raw: string): string | null {
  const value = raw.trim();
  if (!ORIGIN_SHAPE.test(value)) return null;
  return value.replace(/\/+$/, "").toLowerCase();
}

// ── Lo público ─────────────────────────────────────────────────────────────────────────────────────

export interface WidgetLookupRequest {
  orderNumber: string;
  /** Los cuatro últimos dígitos del teléfono de quien recibe. */
  verification: string;
  /** El origen de la página que contiene el widget, si está dentro de un iframe. */
  embedOrigin?: string | null;
}

export interface WidgetLookupResult {
  trackingToken: string;
  trackingPath: string;
  tracking: PublicTrackingView;
}

/**
 * Busca un pedido desde el widget. `fetch` directo, sin sesión, sin cookies y sin Referer, como la lectura
 * de un enlace. Toda negativa del servidor es el mismo 404; un 429 pide esperar.
 */
export async function lookupFromWidget(widgetKey: string, request: WidgetLookupRequest): Promise<WidgetLookupResult> {
  const response = await fetch(
    `${appEnv.apiBaseUrl}/public/tracking/widget/${encodeURIComponent(widgetKey)}/lookup`, {
      method: "POST",
      headers: { Accept: "application/json, application/problem+json", "Content-Type": "application/json" },
      body: JSON.stringify(request),
      credentials: "omit",
      referrerPolicy: "no-referrer",
      cache: "no-store",
    });
  const contentType = response.headers.get("content-type") ?? "";
  const payload: unknown = contentType.includes("json") ? await response.json().catch(() => null) : null;
  if (!response.ok) {
    throw new ApiError(response.status, (payload as ProblemDetails | null) ?? null, "", `HTTP ${response.status}`);
  }
  return payload as WidgetLookupResult;
}

/**
 * El origen de la página que enmarca el widget, si lo hay. `location.ancestorOrigins` (Chromium, WebKit) no
 * lo puede falsear la página que enmarca; en Firefox se cae al Referer, que `widget.js` pide con
 * `referrerpolicy="origin"`. Fuera de un iframe: `null`; enmarcado sin poder saber por quién: `"null"`.
 */
export function embeddingOrigin(win: Window = window): string | null {
  if (win.self === win.top) return null;
  const ancestors = (win.location as Location & { ancestorOrigins?: DOMStringList }).ancestorOrigins;
  if (ancestors && ancestors.length > 0) return ancestors.item(0);
  try {
    // Enmarcado pero sin forma de saber por quién: "null", que el servidor no acepta como origen permitido.
    return win.document.referrer ? new URL(win.document.referrer).origin : "null";
  } catch {
    return "null";
  }
}
