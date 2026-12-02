import { t } from "../../lib/i18n";

/**
 * Las palabras de negocio de las integraciones. El código técnico (alcance, tipo de evento, código
 * HTTP) sigue en la API y en la documentación; en pantalla lo lee alguien de operaciones, no un
 * programador, así que primero va qué significa y el código solo como dato de soporte.
 */

/** Los eventos que TMS avisa hacia afuera (webhooks), en palabras. */
export const WEBHOOK_EVENT_LABEL: Record<string, string> = {
  SHIPMENT_CONFIRMED: "Envío confirmado",
  SHIPMENT_READY: "Envío listo para despacho",
  SHIPMENT_DISPATCHED: "Envío despachado",
  SHIPMENT_COMPLETED: "Envío completado",
  SHIPMENT_CANCELLED: "Envío cancelado",
  SHIPMENT_CHANGED: "Envío modificado",
  DELIVERY_RESULT_RECORDED: "Resultado de entrega registrado",
  TENDER_SENT: "Oferta de carga enviada",
  TENDER_ACCEPTED: "Oferta de carga aceptada",
  TENDER_REJECTED: "Oferta de carga rechazada",
  TENDER_EXPIRED: "Oferta de carga vencida",
  TENDER_CANCELLED: "Oferta de carga anulada",
  ORDER_CANCELLED: "Pedido cancelado",
  ORDER_REDELIVERY_CREATED: "Reedición de pedido creada",
  INVOICE_APPROVED: "Factura de transportista aprobada",
  PAYABLE_EXPORTED: "Cuenta por pagar exportada",
  PAYABLE_PAID: "Cuenta por pagar pagada",
};

export function webhookEventLabel(eventType: string): string {
  const label = WEBHOOK_EVENT_LABEL[eventType];
  return label ? t(label) : eventType;
}

const SCOPE_RESOURCE: Record<string, string> = {
  order: "Pedidos",
  location: "Ubicaciones",
  material: "Perfiles de material",
  document: "Documentos logísticos",
  dispatch: "Despachos del almacén",
  "warehouse-milestone": "Hitos del almacén",
  "warehouse-order-event": "Eventos de pedido del almacén",
  tracking: "Posiciones GPS",
  shipment: "Envíos",
  tender: "Ofertas de carga",
  "payable-payment": "Pagos",
  "collection-task": "Tareas de cobro",
};

const SCOPE_ACTION: Record<string, string> = {
  write: "enviar",
  read: "consultar",
  respond: "responder",
};

/** «integration.order:write» → «Pedidos: enviar». Lo que no se reconoce se muestra tal cual. */
export function scopeLabel(scope: string): string {
  const [resource, action] = scope.replace(/^integration\./, "").split(":");
  const what = SCOPE_RESOURCE[resource ?? ""];
  const how = SCOPE_ACTION[action ?? ""];
  return what && how ? `${t(what)}: ${t(how)}` : scope.replace(/^integration\./, "");
}

/** Qué hacer con cada resultado de lo que entró por la API. */
export const REQUEST_HINT: Record<string, string> = {
  SUCCEEDED: "Todo se procesó bien.",
  PARTIAL: "Una parte se procesó y otra no: revisa el detalle del error y corrige solo lo que faltó.",
  REJECTED: "Los datos enviados no son válidos: revisar con quien los envió (ERP, WMS, tienda).",
  FAILED: "TMS no pudo procesarla: es un problema nuestro, avisa a soporte de EBIM.",
};

/** Qué hacer con cada estado de un aviso que TMS envía (webhook). */
export const DELIVERY_HINT: Record<string, string> = {
  PENDING: "TMS lo sigue intentando solo; no hace falta hacer nada todavía.",
  PROCESSED: "El otro sistema lo recibió.",
  FAILED: "Se agotaron los reintentos: revisa que el otro sistema esté encendido y usa «Reintentar».",
};
