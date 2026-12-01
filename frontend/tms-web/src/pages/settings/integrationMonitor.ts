import type { GpsConnection } from "../../shared/api/gpsProvidersApi";
import type { IntegrationClientView, IntegrationHealthView, WebhookSubscriptionView } from "../../shared/api/integrationsApi";
import type { OrderConnectorView } from "../../shared/api/orderConnectorsApi";
import { t } from "../../lib/i18n";

/**
 * El monitor de integraciones: una respuesta a «¿está todo funcionando?» por cada cosa conectada,
 * con las cifras que el backend ya publica. Reglas puras, sin pantalla, para poder probarlas.
 *
 * - `error`: algo dejó de llegar o de salir y no se arregla solo; hay que actuar.
 * - `warn`: funciona, pero hay algo que mirar (rechazos del socio, una cola que envejece...).
 * - `ok`: sin novedad.
 * - `off`: apagado o sin configurar; no es un fallo.
 */
export type MonitorLevel = "error" | "warn" | "ok" | "off";

export interface MonitorItem {
  key: string;
  level: MonitorLevel;
  name: string;
  /** Qué pasa, en palabras del usuario. */
  message: string;
  /** Qué hacer, solo si hay algo que hacer. */
  action?: string;
}

const RANK: Record<MonitorLevel, number> = { error: 3, warn: 2, ok: 1, off: 0 };

export function worstLevel(levels: MonitorLevel[]): MonitorLevel {
  return levels.reduce<MonitorLevel>((worst, level) => (RANK[level] > RANK[worst] ? level : worst), "off");
}

/** «hace 5 min», «hace 3 h», «hace 2 días». */
export function ago(iso: string | null | undefined, now: Date = new Date()): string {
  if (!iso) return t("nunca");
  const minutes = Math.max(0, Math.round((now.getTime() - new Date(iso).getTime()) / 60_000));
  if (minutes < 1) return t("hace un momento");
  if (minutes < 60) return t("hace {{n}} min", { n: minutes });
  const hours = Math.round(minutes / 60);
  if (hours < 48) return t("hace {{n}} h", { n: hours });
  return t("hace {{n}} días", { n: Math.round(hours / 24) });
}

function minutesSince(iso: string | null | undefined, now: Date): number | null {
  return iso ? (now.getTime() - new Date(iso).getTime()) / 60_000 : null;
}

/** Lo que entra por la API: las credenciales y cómo les fue a sus envíos. */
export function apiInboundItem(
  health: IntegrationHealthView | null, clients: IntegrationClientView[] | null, now: Date = new Date(),
): MonitorItem {
  const active = (clients ?? []).filter((client) => client.active && !client.revokedAt);
  const name = t("Pedidos y datos por API (ERP, WMS, otros sistemas)");
  if (clients !== null && active.length === 0) {
    return { key: "api", level: "off", name, message: t("No hay credenciales activas: ningún sistema envía datos por API.") };
  }
  const lastUse = active.map((client) => client.lastUsedAt).filter(Boolean).sort().at(-1) ?? null;
  const used = lastUse ? t("Último envío recibido {{when}}.", { when: ago(lastUse, now) }) : t("Aún no se recibió ningún envío.");
  if (!health) return { key: "api", level: "ok", name, message: t("{{n}} credenciales activas.", { n: active.length }) + " " + used };
  const received = health.requestsSucceeded + health.requestsPartial + health.requestsRejected + health.requestsFailed;
  const since = ago(health.requestsSince, now);
  if (health.requestsFailed > 0) {
    return {
      key: "api", level: "error", name,
      message: t("{{n}} envíos no se pudieron procesar ({{since}}).", { n: health.requestsFailed, since }),
      action: t("Es un problema de TMS, no del sistema que envía: avisa a soporte."),
    };
  }
  if (health.requestsRejected > 0 || health.requestsPartial > 0) {
    return {
      key: "api", level: "warn", name,
      message: t("{{n}} envíos rechazados o incompletos por datos inválidos ({{since}}).", {
        n: health.requestsRejected + health.requestsPartial, since,
      }),
      action: t("Revisa el motivo en «Entrada por API» y corrígelo con quien los envió."),
    };
  }
  return {
    key: "api", level: "ok", name,
    message: received > 0
      ? t("{{n}} envíos recibidos sin errores ({{since}}).", { n: received, since }) + " " + used
      : t("{{n}} credenciales activas.", { n: active.length }) + " " + used,
  };
}

const CONNECTOR_NAME: Record<string, string> = {
  SHOPIFY: "Shopify", WOOCOMMERCE: "WooCommerce", JUMPSELLER: "Jumpseller", TIENDANUBE: "Tiendanube",
  ODOO: "Odoo", SAP_B1: "SAP Business One",
};

/** Tiendas y ERP conectados (ADR-038). `failedEvents`: pedidos que llegaron y no se pudieron crear. */
export function connectorItem(connector: OrderConnectorView, failedEvents: number, now: Date = new Date()): MonitorItem {
  const name = `${connector.name} · ${CONNECTOR_NAME[connector.type] ?? connector.type}`;
  const key = `connector-${connector.id}`;
  if (!connector.enabled) return { key, level: "off", name, message: t("Apagado: no recibe pedidos.") };
  if (connector.lastPollError) {
    return {
      key, level: "error", name,
      message: t("No se pudo leer el sistema {{when}}: {{error}}", { when: ago(connector.lastPolledAt, now), error: connector.lastPollError }),
      action: t("Revisa la URL y las credenciales del conector y pulsa «Probar conexión»."),
    };
  }
  if (failedEvents > 0) {
    return {
      key, level: "warn", name,
      message: t("{{n}} pedidos llegaron pero no se pudieron crear.", { n: failedEvents }),
      action: t("Ábrelos en «Tiendas y ERP» y pulsa «Reintentar» tras corregir el dato."),
    };
  }
  return {
    key, level: "ok", name,
    message: connector.lastEventAt
      ? t("Funcionando. Último pedido recibido {{when}}.", { when: ago(connector.lastEventAt, now) })
      : t("Funcionando. Aún no llegó ningún pedido."),
  };
}

/** Los avisos que TMS envía a otros sistemas (webhooks). */
export function outboundItem(
  health: IntegrationHealthView | null, subscriptions: WebhookSubscriptionView[] | null, now: Date = new Date(),
): MonitorItem {
  const name = t("Avisos de TMS a tus otros sistemas (webhooks)");
  const all = subscriptions ?? [];
  if (subscriptions !== null && all.length === 0) {
    return { key: "outbound", level: "off", name, message: t("No hay destinos configurados: TMS no avisa a ningún sistema.") };
  }
  const suspended = all.filter((subscription) => subscription.suspendedReason);
  if (suspended.length > 0) {
    return {
      key: "outbound", level: "error", name,
      message: t("TMS apagó {{n}} destino(s) por fallos seguidos: {{names}}.", {
        n: suspended.length, names: suspended.map((subscription) => subscription.name).join(", "),
      }),
      action: t("Comprueba que el sistema destino esté en línea y vuelve a activarlo en «Avisos a otros sistemas»."),
    };
  }
  if (health && health.deliveriesFailed > 0) {
    return {
      key: "outbound", level: "error", name,
      message: t("{{n}} avisos agotaron sus reintentos y no se enviarán solos.", { n: health.deliveriesFailed }),
      action: t("Ábrelos en «Avisos a otros sistemas» y pulsa «Reintentar» cuando el destino responda."),
    };
  }
  const oldest = minutesSince(health?.oldestPendingAt, now);
  if (health && oldest !== null && oldest > 15) {
    return {
      key: "outbound", level: "warn", name,
      message: t("{{n}} avisos esperando; el más antiguo desde {{when}}.", { n: health.deliveriesPending, when: ago(health.oldestPendingAt, now) }),
      action: t("Si sigue creciendo, el destino no está respondiendo."),
    };
  }
  if (health && health.inactiveSubscriptionsWithBacklog > 0) {
    return {
      key: "outbound", level: "warn", name,
      message: t("{{n}} destino(s) desactivados siguen acumulando avisos.", { n: health.inactiveSubscriptionsWithBacklog }),
      action: t("Actívalos de nuevo o elimínalos si ya no se usan."),
    };
  }
  const lastSuccess = all.map((subscription) => subscription.lastSuccessAt).filter(Boolean).sort().at(-1) ?? null;
  return {
    key: "outbound", level: "ok", name,
    message: t("{{n}} destino(s) activos.", { n: all.filter((subscription) => subscription.active).length })
      + " " + (lastSuccess ? t("Último aviso entregado {{when}}.", { when: ago(lastSuccess, now) }) : t("Aún no se entregó ningún aviso.")),
  };
}

/** Proveedores de GPS (ADR-007). */
export function gpsItem(connection: GpsConnection, now: Date = new Date()): MonitorItem {
  const key = `gps-${connection.id}`;
  const name = connection.displayName;
  if (!connection.enabled) return { key, level: "off", name, message: t("Apagado: no recibe posiciones.") };
  const circuitOpen = connection.circuitOpenUntil !== null && new Date(connection.circuitOpenUntil) > now;
  if (circuitOpen || connection.lastPollStatus === "AUTH_FAILED" || connection.lastPollStatus === "FAILED"
    || connection.lastPollStatus === "CIRCUIT_OPEN") {
    return {
      key, level: "error", name,
      message: connection.lastPollStatus === "AUTH_FAILED"
        ? t("El proveedor rechazó el usuario o la clave.")
        : t("No se pudo consultar al proveedor ({{n}} fallos seguidos).", { n: connection.consecutiveFailures })
          + (connection.lastPollError ? ` ${connection.lastPollError}` : ""),
      action: t("Revisa las credenciales en «Proveedores GPS» y pulsa «Probar»."),
    };
  }
  if (connection.mappedDevices === 0) {
    return {
      key, level: "warn", name, message: t("Conectado, pero ningún equipo GPS está asociado a un vehículo."),
      action: t("Asocia los equipos a las placas en «Proveedores GPS» › «Equipos»."),
    };
  }
  const silent = minutesSince(connection.lastReceivedAt, now);
  if (connection.lastPollStatus === "RATE_LIMITED" || (silent !== null && silent > 120)) {
    return {
      key, level: "warn", name,
      message: t("Sin posiciones nuevas desde {{when}}.", { when: ago(connection.lastReceivedAt, now) }),
      action: t("Normal si no hay camiones en ruta; si los hay, revisa el proveedor."),
    };
  }
  return {
    key, level: "ok", name,
    message: connection.lastReceivedAt
      ? t("{{n}} equipos asociados. Última posición {{when}}.", { n: connection.mappedDevices, when: ago(connection.lastReceivedAt, now) })
      : t("{{n}} equipos asociados. Aún no llegó ninguna posición.", { n: connection.mappedDevices }),
  };
}
