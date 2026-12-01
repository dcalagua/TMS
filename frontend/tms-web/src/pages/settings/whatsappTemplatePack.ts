import type { CustomerNotificationEvent } from "../../shared/api/customerNotificationsApi";

/**
 * El paquete de plantillas de WhatsApp de TMS (ADR-032 addendum V86), tal como está en
 * `docs/integrations/whatsapp-templates/*.json` y en `notification.domain.WhatsAppTemplatePack` del
 * backend. Copia de solo lectura para enseñarlo en «Avisos al cliente»: lo que se envía a Meta son los
 * JSON del repositorio (`submit-templates.sh`), no esta constante. `whatsappTemplatePack.test.ts`
 * compara esta copia con los JSON para que no se desvíen.
 */
export interface WhatsAppPackTemplate {
  name: string;
  event: CustomerNotificationEvent;
  category: "UTILITY";
  language: "es";
  /** El cuerpo con las variables posicionales de Meta (`{{1}}`, `{{2}}`...). */
  body: string;
  /** Los valores de ejemplo que acompañan la solicitud a Meta, en el orden de las variables. */
  example: string[];
  footer: string | null;
  /** El texto del botón de URL dinámica (enlace de seguimiento), o `null` si la plantilla no lleva. */
  button: string | null;
}

export const WHATSAPP_TEMPLATE_PACK: readonly WhatsAppPackTemplate[] = [
  {
    name: "tms_pedido_despachado",
    event: "TRIP_DISPATCHED",
    category: "UTILITY",
    language: "es",
    body: "Hola {{1}}, tu pedido {{2}} de {{3}} ya salió y va en camino. Llegada estimada: {{4}}.",
    example: ["María", "TO-000123", "Distribuidora Andina", "hoy entre las 14:00 y las 15:00"],
    footer: "Aviso automático de tu entrega",
    button: "Seguir mi pedido",
  },
  {
    name: "tms_nueva_hora_estimada",
    event: "ETA_UPDATED",
    category: "UTILITY",
    language: "es",
    body: "Hola {{1}}, actualizamos la llegada de tu pedido {{2}}: ahora llega {{3}}.",
    example: ["María", "TO-000123", "hoy entre las 16:00 y las 17:00"],
    footer: "Aviso automático de tu entrega",
    button: "Seguir mi pedido",
  },
  {
    name: "tms_conductor_cerca",
    event: "DRIVER_NEARBY",
    category: "UTILITY",
    language: "es",
    body: "Hola {{1}}, el conductor de {{2}} está cerca: tu pedido {{3}} es la siguiente entrega.",
    example: ["María", "Transportes Rápidos", "TO-000123"],
    footer: "Aviso automático de tu entrega",
    button: "Seguir mi pedido",
  },
  {
    name: "tms_conductor_llego",
    event: "DRIVER_ARRIVED",
    category: "UTILITY",
    language: "es",
    body: "Hola {{1}}, el transportista {{2}} llegó a {{3}} con tu pedido {{4}}.",
    example: ["María", "Transportes Rápidos", "Tienda Miraflores", "TO-000123"],
    footer: "Aviso automático de tu entrega",
    button: null,
  },
  {
    name: "tms_pedido_entregado",
    event: "DELIVERED",
    category: "UTILITY",
    language: "es",
    body: "¡Listo, {{1}}! Tu pedido {{2}} fue entregado. ¿Cómo lo hicimos? Califícanos en 10 segundos con el botón.",
    example: ["María", "TO-000123"],
    footer: "Aviso automático de tu entrega",
    button: "Calificar entrega",
  },
  {
    name: "tms_entrega_parcial",
    event: "PARTIALLY_DELIVERED",
    category: "UTILITY",
    language: "es",
    body: "Hola {{1}}, tu pedido {{2}} se entregó de forma parcial. {{3}} te contactará por lo pendiente.",
    example: ["María", "TO-000123", "Distribuidora Andina"],
    footer: "Aviso automático de tu entrega",
    button: "Ver detalle",
  },
  {
    name: "tms_entrega_fallida",
    event: "DELIVERY_FAILED",
    category: "UTILITY",
    language: "es",
    body: "Hola {{1}}, hoy no pudimos entregar tu pedido {{2}}. {{3}} te contactará para coordinar una nueva visita.",
    example: ["María", "TO-000123", "Distribuidora Andina"],
    footer: "Aviso automático de tu entrega",
    button: "Ver detalle",
  },
];

/** El cuerpo con los valores de ejemplo en lugar de `{{n}}`, como lo leería el cliente. */
export function sampleBody(template: WhatsAppPackTemplate): string {
  return template.body.replace(/\{\{(\d+)\}\}/g, (whole, index: string) => template.example[Number(index) - 1] ?? whole);
}
