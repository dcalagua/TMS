import type {
  ConnectorEventStatus, OrderConnectorType, OrderConnectorView,
} from "../../shared/api/orderConnectorsApi";
import type { StatusTone } from "../../theme";

/**
 * Lo que la pantalla de «Conectores de pedidos» sabe sin preguntar al backend (ADR-038): el nombre de
 * cada plataforma, los estados por defecto, los pasos para configurarla y cómo se arma la URL del
 * webhook. Sin React, para poder probarlo solo.
 */

export const PLATFORM_LABEL: Record<OrderConnectorType, string> = {
  SHOPIFY: "Shopify",
  WOOCOMMERCE: "WooCommerce",
  JUMPSELLER: "Jumpseller",
  TIENDANUBE: "Tiendanube",
  ODOO: "Odoo",
  SAP_B1: "SAP Business One",
};

/** Los mismos valores con los que el backend crea un conector nuevo de cada tipo. */
export const DEFAULT_STATUSES: Record<OrderConnectorType, { accept: string; cancel: string }> = {
  SHOPIFY: { accept: "paid,partially_paid,authorized", cancel: "" },
  WOOCOMMERCE: { accept: "processing", cancel: "cancelled,refunded,failed" },
  JUMPSELLER: { accept: "paid", cancel: "canceled" },
  TIENDANUBE: { accept: "paid,authorized", cancel: "" },
  ODOO: { accept: "assigned,confirmed", cancel: "cancel" },
  SAP_B1: { accept: "open", cancel: "cancelled" },
};

/** Qué campo de la plataforma se compara con los estados. */
export const STATUS_FIELD: Record<OrderConnectorType, string> = {
  SHOPIFY: "financial_status",
  WOOCOMMERCE: "status",
  JUMPSELLER: "status (paid, pending_payment, canceled…)",
  TIENDANUBE: "payment_status",
  ODOO: "state (stock.picking)",
  SAP_B1: "estado del documento (open, closed, cancelled)",
};

/** Una huella SHA-256 como la copia una persona («AB:CD:…» o con espacios) -> 64 hex en minúsculas, o null si no lo es. */
export function normaliseFingerprint(value: string): string | null {
  const hex = value.replace(/[\s:]/g, "").toLowerCase();
  if (hex === "") return "";
  return /^[0-9a-f]{64}$/.test(hex) ? hex : null;
}

export const EVENT_TONE: Record<ConnectorEventStatus, StatusTone> = {
  RECEIVED: "open",
  CREATED: "done",
  UPDATED: "done",
  UNCHANGED: "neutral",
  HELD: "inProgress",
  SKIPPED: "neutral",
  FAILED: "overdue",
};

export const EVENT_LABEL: Record<ConnectorEventStatus, string> = {
  RECEIVED: "Recibido",
  CREATED: "Pedido creado",
  UPDATED: "Pedido actualizado",
  UNCHANGED: "Sin cambios",
  HELD: "Retenido",
  SKIPPED: "Omitido",
  FAILED: "Fallido",
};

/**
 * Los pasos que sigue quien configura la plataforma, en español y en orden. `{{url}}` es la URL del
 * webhook de este conector; `{{clave}}`, dónde va la clave.
 */
export const SETUP_STEPS: Record<OrderConnectorType, string[]> = {
  SHOPIFY: [
    "En el admin de Shopify entra a Configuración › Notificaciones › Webhooks.",
    "Crea tres webhooks en formato JSON con la URL de abajo: «Creación de pedido», «Actualización de pedido» y «Cancelación de pedido».",
    "Copia la clave que Shopify muestra al pie de esa sección («Tus webhooks se firmarán con…») y pégala aquí como clave del conector. Si los webhooks los crea una app propia, la clave es la «Clave secreta de la API» de esa app.",
    "Guarda y activa el conector, y haz un pedido de prueba: en el registro de eventos debe aparecer «Pedido creado».",
  ],
  WOOCOMMERCE: [
    "En WordPress entra a WooCommerce › Ajustes › Avanzado › Webhooks y pulsa «Añadir webhook».",
    "Estado «Activo», tema «Pedido creado», versión de la API «WP REST API v3» y como URL de entrega la de abajo.",
    "En «Secreto» pega la misma clave que guardas aquí (puedes generarla con el botón). Guarda.",
    "Repite para «Pedido actualizado» y «Pedido eliminado».",
    "WooCommerce envía un ping al guardar: TMS lo acepta. Haz un pedido de prueba y revisa el registro de eventos.",
  ],
  JUMPSELLER: [
    "En el admin de Jumpseller entra a Cuenta › API y copia el «Hooks Token» de la tienda: pégalo aquí como clave del conector.",
    "Entra a Configuración › Notificaciones › Webhooks y crea un webhook por evento con la URL de abajo: «Pedido creado», «Pedido actualizado», «Pedido pagado» y «Pedido cancelado».",
    "Jumpseller firma cada aviso con ese token (cabecera Jumpseller-Hmac-Sha256); si regeneras el token, actualízalo aquí.",
    "Guarda y activa el conector, y haz un pedido de prueba pagado: en el registro de eventos debe aparecer «Pedido creado».",
  ],
  TIENDANUBE: [
    "Instala en la tienda la app de Tiendanube de tu integrador (Portal de socios › Apps): al instalarla entrega el número de tienda (user_id) y un token de acceso con permiso read_orders.",
    "Pega aquí el número de tienda, el token de acceso y, como clave de firma, la «Client secret» de la app.",
    "Registra los webhooks order/created, order/updated y order/cancelled apuntando a la URL de abajo (POST /v1/{tienda}/webhooks con el token). «Probar conexión» confirma que los tres apuntan aquí.",
    "Los avisos solo traen números: TMS lee el pedido completo desde la API de Tiendanube con el token.",
    "Activa el conector y haz un pedido de prueba pagado: en el registro de eventos debe aparecer «Pedido creado».",
  ],
  SAP_B1: [
    "En SAP Business One crea (o elige) un usuario con lectura de Pedidos de cliente (o Entregas) y de Interlocutores comerciales.",
    "Escribe la URL del Service Layer (https://servidor:50000), la base de datos de la compañía (CompanyDB), el usuario y su contraseña.",
    "Si el Service Layer usa un certificado autofirmado, pega aquí su huella SHA-256: TMS confiará solo en ese certificado, sin apagar la verificación TLS.",
    "El Service Layer debe ser alcanzable desde TMS por https. Si está en la red de la empresa, se necesita una VPN y que el equipo de despliegue habilite TMS_CONNECTORS_SAPB1_ALLOW_PRIVATE_NETWORK.",
    "Pulsa «Probar conexión» (debe contar los documentos abiertos), activa el conector y pulsa «Sincronizar ahora». La sincronización programada la activa el equipo de despliegue (tms.connectors.sapb1.polling.enabled).",
  ],
  ODOO: [
    "En Odoo crea (o elige) un usuario con acceso de lectura a Inventario y a Contactos.",
    "En Preferencias del usuario › Seguridad de la cuenta pulsa «Nueva clave API» y pégala aquí como clave del conector.",
    "Escribe la URL de la instancia (https://miempresa.odoo.com), el nombre de la base de datos y el usuario (su correo de acceso).",
    "Pulsa «Probar conexión»: debe decir cuántas entregas salientes hay en los estados elegidos.",
    "Activa el conector y pulsa «Sincronizar ahora». La sincronización programada la activa el equipo de despliegue (tms.connectors.odoo.polling.enabled).",
  ],
};

/**
 * La URL que se pega en la tienda. La da el backend cuando el despliegue conoce su URL pública; si no,
 * se arma con el origen de la API a la que ya habla esta pantalla.
 */
export function webhookUrlOf(connector: Pick<OrderConnectorView, "webhookPath" | "webhookUrl">, apiBaseUrl: string): string | null {
  if (connector.webhookUrl) return connector.webhookUrl;
  if (!connector.webhookPath) return null;
  let origin: string;
  try {
    origin = new URL(apiBaseUrl).origin;
  } catch {
    origin = typeof window !== "undefined" ? window.location.origin : "";
  }
  return `${origin}${connector.webhookPath}`;
}

/** Una clave aleatoria de 32 bytes en base64url, para pegar en WooCommerce y aquí. */
export function generateSecret(
  fill: (bytes: Uint8Array<ArrayBuffer>) => void = (bytes) => { crypto.getRandomValues(bytes); },
): string {
  const bytes = new Uint8Array(32);
  fill(bytes);
  let binary = "";
  bytes.forEach((byte) => { binary += String.fromCharCode(byte); });
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

/** "Paid, partially_paid ,," -> "paid,partially_paid": la misma forma que guarda el backend. */
export function normaliseStatuses(csv: string): string {
  return csv.split(",").map((value) => value.trim().toLowerCase()).filter(Boolean).join(",");
}
