// Reprogramar y reeditar pedidos: «Reprogramar» (otra fecha de servicio con un motivo) y
// «Reeditar» (un pedido nuevo -R<n> con lo pendiente de uno que volvió corto). Spanish key -> English.
export const EN_RESCHEDULE: Record<string, string> = {
  // Acciones y títulos
  "Reprogramar": "Reschedule",
  "Reprogramar pedido": "Reschedule order",
  "Reprogramar {{count}} pedidos": "Reschedule {{count}} orders",
  "Reprogramar {{number}}": "Reschedule {{number}}",
  "Reprogramar seleccionados": "Reschedule selected",
  "Reeditar": "Redeliver",
  "Reeditar pedido": "Create redelivery order",
  "Crear reedición": "Create redelivery",
  "Abrir pedido": "Open order",
  "Otra fecha de servicio, con su motivo. Si el pedido va en un viaje que aún no salió, sale de él.":
    "A new service date, with its reason. If the order is on a trip that has not left yet, it comes off it.",
  "Un pedido nuevo con solo lo pendiente, enlazado a {{number}}.": "A new order with only what is pending, linked to {{number}}.",
  // Motivos
  "Pedido del cliente": "Customer request",
  "Cliente ausente": "Customer absent",
  "Sin stock": "Out of stock",
  "Problema de dirección": "Address issue",
  "Sin capacidad": "No capacity",
  "Bloqueo de crédito": "Credit hold",
  "Clima o vía": "Weather or road",
  "Otro": "Other",
  // Formulario
  "Nueva fecha de servicio": "New service date",
  "Nota": "Note",
  "Nota (opcional)": "Note (optional)",
  "La fecha no puede ser anterior a hoy": "The date cannot be earlier than today",
  "Elige una fecha distinta de la actual": "Choose a date other than the current one",
  "Con el motivo «Otro», explica el motivo en la nota": "With the reason “Other”, explain it in the note",
  "Como mucho {{max}} pedidos por reprogramación. Reduce la selección.":
    "At most {{max}} orders per reschedule. Narrow the selection.",
  "Fecha actual {{date}}": "Current date {{date}}",
  "En el viaje {{shipment}}": "On trip {{shipment}}",
  "{{count}} pedidos": "{{count}} orders",
  "y {{count}} más": "and {{count}} more",
  // Confirmaciones y avisos
  "¿Sacar el pedido de su viaje?": "Take the order off its trip?",
  "¿Sacar los pedidos de sus viajes?": "Take the orders off their trips?",
  "El pedido saldrá del viaje {{shipment}} ya confirmado y se avisará al almacén.":
    "The order will come off the already confirmed trip {{shipment}} and the warehouse will be notified.",
  "El pedido está planificado y saldrá de su viaje. Si el viaje ya estaba confirmado, se avisará al almacén.":
    "The order is planned and will come off its trip. If the trip was already confirmed, the warehouse will be notified.",
  "{{count}} de los pedidos van en un viaje y saldrán de él. Si el viaje ya estaba confirmado, se avisará al almacén.":
    "{{count}} of the orders are on a trip and will come off it. If the trip was already confirmed, the warehouse will be notified.",
  "Pedido reprogramado": "Order rescheduled",
  "{{number}} para el {{date}}": "{{number}} for {{date}}",
  "{{count}} pedidos reprogramados": "{{count}} orders rescheduled",
  // Resultado en bloque
  "Resultado de la reprogramación": "Reschedule result",
  "{{done}} de {{submitted}} reprogramados": "{{done}} of {{submitted}} rescheduled",
  "Todos reprogramados": "All rescheduled",
  "Reprogramación parcial": "Partial reschedule",
  "Todos los pedidos tienen la nueva fecha.": "Every order has the new date.",
  "Lo reprogramado se queda reprogramado. Los rechazos traen su motivo abajo.":
    "What was rescheduled stays rescheduled. Refusals carry their reason below.",
  "Reprogramado": "Rescheduled",
  "No reprogramado": "Not rescheduled",
  "Reprogramados": "Rescheduled",
  "No reprogramados": "Not rescheduled",
  "Detalle": "Detail",
  "Pedido por pedido": "Order by order",
  "Sin líneas": "No lines",
  "salió del viaje {{shipment}}": "came off trip {{shipment}}",
  // Marcas e historial
  "Reprogramado ({{count}})": "Rescheduled ({{count}})",
  "Reeditado → {{number}}": "Redelivered → {{number}}",
  "Reedición de {{number}}": "Redelivery of {{number}}",
  "Última: {{from}} → {{to}} · {{reason}}": "Last: {{from}} → {{to}} · {{reason}}",
  "Reprogramaciones": "Reschedules",
  "Este pedido no se ha reprogramado.": "This order has not been rescheduled.",
  "Solo reprogramados": "Rescheduled only",
  // Reedición
  "Cargando vista previa...": "Loading preview...",
  "Este pedido no se puede reeditar.": "This order cannot be redelivered.",
  "El pedido original se conserva con su registro de entrega.": "The original order is kept with its delivery record.",
  "Nuevo pedido": "New order",
  "Intento": "Attempt",
  "Saldo por cobrar": "Balance to collect",
  "Lo pendiente": "What is pending",
  "El pedido no tiene líneas: la reedición lleva sus cifras declaradas.":
    "The order has no lines: the redelivery carries its declared figures.",
  "No se entregó nada: la reedición lleva el pedido completo.": "Nothing was delivered: the redelivery carries the whole order.",
  "Entregado": "Delivered",
  "Pendiente": "Pending",
  "Por defecto, el del pedido original. Cámbialo si la reedición sale de otro almacén.":
    "By default, the original order's. Change it if the redelivery leaves from another warehouse.",
  "Reedición creada": "Redelivery created",
  "Reedición de pedido creada": "Order redelivery created",
  // Configuración
  "Reedición de entregas fallidas": "Redelivery of failed deliveries",
  "Entrega fallida o parcial": "Failed or partial delivery",
  "Reabrir el mismo pedido (actual)": "Reopen the same order (current)",
  "Crear un pedido de reedición (-R1, -R2…)": "Create a redelivery order (-R1, -R2…)",
  "Cuando una entrega falla o llega incompleta, lo pendiente puede volver a planificarse en el mismo pedido o en un pedido de reedición nuevo, más fácil de seguir y de facturar por separado.":
    "When a delivery fails or arrives incomplete, what is pending can be planned again on the same order or on a new redelivery order, easier to track and to bill separately.",
  "El pedido que volvió corto vuelve a la bolsa planificable con su mismo número. «Reeditar» queda como opción secundaria.":
    "The order that came back short returns to the plannable pool with the same number. “Redeliver” stays as a secondary option.",
  "Se crea un pedido nuevo enlazado (-R1, -R2…) con solo lo pendiente; el original queda cerrado con su registro de entrega. «Reabrir» deja de ofrecerse.":
    "A new linked order (-R1, -R2…) is created with only what is pending; the original stays closed with its delivery record. “Reopen” is no longer offered.",
};
