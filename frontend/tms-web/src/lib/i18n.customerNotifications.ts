// ── Avisos al cliente (ADR-032, V80) y encuesta de entrega ──
// La configuración de los mensajes automáticos, su historial, la sección del pedido, el resumen de
// satisfacción en Reportes y la encuesta de la página pública. Su propio mapa, fundido en `i18n.ts`.
// La clave sigue siendo el texto en español.
export const EN_CUSTOMER_NOTIFICATIONS: Record<string, string> = {
  // Pantalla de configuración
  "Avisos al cliente": "Customer notifications",
  "Sin acceso a los avisos al cliente": "No access to customer notifications",
  "Pide a un administrador el permiso para ver los avisos al cliente.":
    "Ask an administrator for permission to see customer notifications.",
  "Mensajes automáticos por WhatsApp o SMS cuando el pedido sale, se acerca, llega y se entrega.":
    "Automatic WhatsApp or SMS messages when the order leaves, gets close, arrives and is delivered.",
  "Avisos": "Notifications",
  "Avisos enviados": "Sent notifications",
  "Aviso guardado": "Notification saved",
  "No se pudo guardar el aviso": "The notification could not be saved",
  "Cargando los avisos...": "Loading notifications...",
  "Activar «{{event}}»": "Enable «{{event}}»",
  "Canal": "Channel",
  "Texto sugerido": "Suggested text",
  "Guardado {{when}}": "Saved {{when}}",
  "El proveedor no está configurado: los avisos quedarán fallidos.":
    "The provider is not configured: notifications will fail.",
  "Envío en pausa en este servidor": "Sending paused on this server",
  "Puedes ver los avisos, pero no cambiarlos.": "You can see the notifications but not change them.",
  "Avisos al cliente por evento": "Customer notifications by event",
  "Un aviso apagado no se envía. Los mensajes nunca muestran precios, la placa completa ni el teléfono del conductor.":
    "A disabled notification is not sent. Messages never show prices, the full plate or the driver's phone.",
  // Editor
  "Aviso al cliente": "Customer notification",
  "Activo: se envía automáticamente": "On: sent automatically",
  "Apagado: no se envía": "Off: not sent",
  "Marcadores: pulsa uno para insertarlo donde está el cursor.": "Placeholders: click one to insert it at the cursor.",
  "Marcadores": "Placeholders",
  "Texto del aviso": "Message text",
  "Marcadores que no existen: {{keys}}. Corrígelos o el aviso no se puede guardar.":
    "Unknown placeholders: {{keys}}. Fix them or the notification cannot be saved.",
  "El texto usa {{enlace}} pero el aviso no incluye enlace de seguimiento: quedará vacío.":
    "The text uses {{enlace}} but the notification includes no tracking link: it will be empty.",
  "Restaurar texto sugerido": "Restore suggested text",
  "Incluir enlace de seguimiento (se crea uno por aviso y caduca solo)":
    "Include a tracking link (one is created per notification and expires on its own)",
  "Umbral para volver a avisar (minutos)": "Threshold to notify again (minutes)",
  "Solo se avisa si la hora estimada se mueve al menos esto. Entre 5 y 720.":
    "Only notifies when the estimated time moves at least this much. Between 5 and 720.",
  "Plantilla aprobada de WhatsApp (opcional)": "Approved WhatsApp template (optional)",
  "El nombre de la plantilla en WhatsApp Business. Sus variables {{1}}, {{2}}… son los marcadores del texto, en el orden en que aparecen.":
    "The template name in WhatsApp Business. Its variables {{1}}, {{2}}… are the text's placeholders, in order of appearance.",
  "Vista previa": "Preview",
  "Con datos de ejemplo. El cliente recibe los de su pedido; la placa nunca va completa.":
    "With sample data. The customer gets their order's; the plate is never shown in full.",
  "Vista previa del mensaje": "Message preview",
  "(sin texto)": "(no text)",
  // Historial
  "Aviso en cola de nuevo": "Notification queued again",
  "Se enviará en unos segundos.": "It will be sent in a few seconds.",
  "No se pudo reintentar el aviso": "The notification could not be retried",
  "¿Reintentar este aviso?": "Retry this notification?",
  "Se volverá a enviar a {{recipient}}.": "It will be sent again to {{recipient}}.",
  "Últimos 7 días": "Last 7 days",
  "Enviados": "Sent",
  "Fallidos": "Failed",
  "Omitidos": "Skipped",
  "Solo un pedido": "One order only",
  "Sin avisos": "No notifications",
  "Cuando un aviso activo se dispare, aparecerá aquí con su estado.":
    "When an enabled notification fires, it shows up here with its status.",
  // Eventos y enums
  "Tu pedido salió": "Your order is on its way",
  "Nueva hora estimada": "New estimated time",
  "El conductor está cerca": "The driver is nearby",
  "El conductor llegó": "The driver has arrived",
  "Pedido entregado": "Order delivered",
  "Entrega parcial": "Partial delivery",
  "Entrega no realizada": "Delivery not completed",
  "Cuando el viaje se despacha. Lleva la hora estimada y el enlace de seguimiento.":
    "When the trip is dispatched. Carries the estimated time and the tracking link.",
  "Cuando se recalcula la hora estimada y se mueve más que el umbral.":
    "When the estimated time is recalculated and moves more than the threshold.",
  "Cuando el conductor termina la parada anterior: el cliente es la siguiente entrega.":
    "When the driver finishes the previous stop: the customer is the next delivery.",
  "Cuando el conductor marca «Llegué» en el destino.": "When the driver taps «I've arrived» at the destination.",
  "Cuando se registra la entrega completa. Invita a la encuesta.":
    "When the full delivery is recorded. Invites to the survey.",
  "Cuando se registra una entrega parcial. Invita a la encuesta.":
    "When a partial delivery is recorded. Invites to the survey.",
  "Cuando la entrega se rechaza o no se pudo hacer.": "When the delivery is rejected or could not be made.",
  "Teléfono del pedido; si falta, el del destino": "Order phone; if missing, the destination's",
  "Contacto del destino": "Destination contact",
  "Teléfono del pedido": "Order phone",
  "En cola": "Queued",
  "Enviado": "Sent",
  "Fallido": "Failed",
  "Omitido": "Skipped",
  "Sin teléfono de destinatario": "No recipient phone",
  "Teléfono no válido": "Invalid phone",
  "El cliente no quiere avisos": "The customer opted out",
  "El proveedor no admite este canal": "The provider does not support this channel",
  "Modo demostración: los mensajes se registran sin enviarse": "Demo mode: messages are recorded, not sent",
  "WhatsApp Business (Meta)": "WhatsApp Business (Meta)",
  "Twilio (SMS y WhatsApp)": "Twilio (SMS and WhatsApp)",
  "Nombre de quien recibe": "Recipient's name",
  "Número de pedido": "Order number",
  "Referencia del cliente": "Customer reference",
  "Tu empresa": "Your company",
  "Hora estimada": "Estimated time",
  "Placa (parcial)": "Plate (partial)",
  "Enlace de seguimiento": "Tracking link",
  // Pedido
  "Contacto de avisos guardado": "Notification contact saved",
  "No se pudo guardar el contacto": "The contact could not be saved",
  "Ver en el historial": "See in history",
  "Teléfono para avisos": "Phone for notifications",
  "Si lo dejas vacío se usa el del destino: {{name}} {{phone}}": "If left empty, the destination's is used: {{name}} {{phone}}",
  "El destino no tiene teléfono de contacto.": "The destination has no contact phone.",
  "El cliente no quiere recibir avisos de este pedido": "The customer does not want notifications for this order",
  "Todavía no se envió ningún aviso de este pedido.": "No notification has been sent for this order yet.",
  // Reportes
  "Satisfacción de entrega": "Delivery satisfaction",
  "Todavía no hay encuestas en este periodo. El cliente la responde desde el enlace de seguimiento cuando recibe su pedido.":
    "No surveys in this period yet. Customers answer it from the tracking link once they receive their order.",
  "Calificación promedio": "Average rating",
  "{{value}} de 5 estrellas": "{{value}} out of 5 stars",
  "{{n}} respuestas": "{{n}} responses",
  "Puntaje de recomendación": "Recommendation score",
  "{{p}} promotores · {{n}} neutros · {{d}} detractores": "{{p}} promoters · {{n}} passives · {{d}} detractors",
  "Distribución": "Distribution",
  "Distribución de calificaciones": "Rating distribution",
  "{{star}} estrellas: {{n}}": "{{star}} stars: {{n}}",
  "Comentarios recientes": "Recent comments",
  "Sin comentarios en este periodo.": "No comments in this period.",
  // Página pública: encuesta
  "¿Cómo fue tu entrega?": "How was your delivery?",
  "Califica de 1 a 5 estrellas. Toma unos segundos.": "Rate from 1 to 5 stars. It takes a few seconds.",
  "Comentario (opcional)": "Comment (optional)",
  "Enviando...": "Sending...",
  "Enviar": "Send",
  "¡Gracias por tu opinión!": "Thank you for your feedback!",
  "Nos ayuda a mejorar cada entrega.": "It helps us improve every delivery.",
  "Esta encuesta ya no está disponible.": "This survey is no longer available.",
  "No pudimos enviar tu opinión. Revisa tu conexión y vuelve a intentarlo.":
    "We could not send your feedback. Check your connection and try again.",
};
