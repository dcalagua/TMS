// Cobranza configurable y tareas de cobro (V98, ADR-046): cobrar tras una entrega fallida, deudas que
// se cobran en una parada sin entrega, la rendición complementaria y «Mi caja» del conductor.
// Spanish key -> English.
export const EN_COD_TASKS: Record<string, string> = {
  // Configuración de la empresa
  "Cobranza contra entrega": "Cash on delivery",
  "Qué puede cobrar el conductor en la puerta además del pedido entregado. TMS registra lo cobrado; no mueve dinero.":
    "What the driver may collect at the door besides the delivered order. TMS records what was collected; it moves no money.",
  "Permitir cobrar cuando la entrega falló": "Allow collecting when the delivery failed",
  "El cliente paga aunque la mercadería no se quedó (la rechazó o no se pudo entregar). Con «Reeditar», lo cobrado reduce el saldo que pasa al pedido -R.":
    "The customer pays although the goods did not stay (refused or not delivered). With “Redeliver”, what was collected reduces the balance carried to the -R order.",
  "Permitir tareas de cobro sin entrega": "Allow collection tasks without delivery",
  "Cobrar en una parada una deuda anterior —una factura, una boleta— sin entregar nada. Se gestionan en Finanzas › Tareas de cobro.":
    "Collect an earlier debt (an invoice, a receipt) at a stop without delivering anything. Managed in Finance › Collection tasks.",
  "Las tareas de cobro sin entrega están desactivadas en esta empresa. Actívalas en Configuración › Empresa › Cobranza contra entrega.":
    "Collection tasks without delivery are switched off for this company. Switch them on in Settings › Company › Cash on delivery.",

  // Estados y documentos
  "Cobrada": "Collected",
  "Anulada": "Cancelled",
  "Boleta": "Receipt",
  "Sin contar": "Not counted",
  "Contado, por confirmar": "Counted, to confirm",

  // Tareas de cobro (oficina)
  "Tareas de cobro": "Collection tasks",
  "Tareas": "Tasks",
  "Tarea": "Task",
  "Deudas que el conductor cobra en una parada, sin entrega: una factura anterior, una boleta.":
    "Debts the driver collects at a stop without a delivery: an earlier invoice, a receipt.",
  "Cliente, documento o destino": "Customer, document or destination",
  "Cobrar desde": "Collect from",
  "Nueva tarea": "New task",
  "TMS registra lo que el conductor cobra; no cobra ni mueve dinero. Requiere «Permitir tareas de cobro sin entrega» en la configuración de la empresa.":
    "TMS records what the driver collects; it neither collects nor moves money. Requires “Allow collection tasks without delivery” in the company settings.",
  "TMS registra lo que el conductor cobra; no cobra ni mueve dinero.": "TMS records what the driver collects; it neither collects nor moves money.",
  "Cargando tareas de cobro...": "Loading collection tasks...",
  "Hay más tareas de las que se muestran. Acota la búsqueda o las fechas.":
    "There are more tasks than shown. Narrow the search or the dates.",
  "Sin tareas de cobro para estos filtros.": "No collection tasks for these filters.",
  "Automática": "Automatic",
  "Sin viaje": "No trip",
  "Acciones de {{document}}": "Actions for {{document}}",
  "Anular la tarea de cobro": "Cancel the collection task",
  "{{document}} de {{customer}}. Lo ya cobrado se conserva; el conductor deja de verla.":
    "{{document}} of {{customer}}. What was already collected is kept; the driver stops seeing it.",
  "Tarea anulada": "Task cancelled",
  "No se pudo anular": "Could not cancel",
  "¿Quitar la tarea del viaje?": "Take the task off the trip?",
  "El conductor del viaje {{trip}} deja de verla. La tarea queda pendiente, sin viaje.":
    "The driver of trip {{trip}} stops seeing it. The task stays pending, without a trip.",
  "Quitar del viaje": "Take off the trip",
  "Tarea quitada del viaje": "Task taken off the trip",
  "No se pudo quitar del viaje": "Could not take it off the trip",
  "Cambiar de viaje": "Move to another trip",
  "Asignar al viaje": "Assign to trip",
  "Asignar al viaje {{trip}}": "Assign to trip {{trip}}",
  "Tarea creada y asignada al viaje {{trip}}": "Task created and assigned to trip {{trip}}",
  "Tarea creada. Aún no hay un viaje pendiente que pase por ese destino.":
    "Task created. There is no pending trip through that destination yet.",
  "Tarea actualizada": "Task updated",
  "Tarea asignada al viaje {{trip}}": "Task assigned to trip {{trip}}",
  "Tarea de cobro {{document}}": "Collection task {{document}}",
  "Nueva tarea de cobro": "New collection task",
  "Una deuda que el conductor cobra en una parada, sin entrega.": "A debt the driver collects at a stop, without a delivery.",
  "Crear tarea": "Create task",
  "Guardar cambios": "Save changes",
  "Medio de pago": "Payment method",
  "Anulada {{when}}: {{reason}}": "Cancelled {{when}}: {{reason}}",
  "Llegó por la API de integración ({{source}} · {{reference}}). Un nuevo envío del ERP puede cambiarla.":
    "It came through the integration API ({{source}} · {{reference}}). A new send from the ERP may change it.",
  "Importe por cobrar": "Amount to collect",
  "Vacío: desde hoy. Se asigna a un viaje de esa fecha en adelante.":
    "Empty: from today. It is assigned to a trip from that date on.",
  "Nota para el conductor (opcional)": "Note for the driver (optional)",
  "Cobros registrados": "Recorded collections",
  "Cobrado {{collected}} de {{amount}} · falta {{remaining}}": "Collected {{collected}} of {{amount}} · {{remaining}} left",
  "Asignada al viaje {{trip}} ({{date}})": "Assigned to trip {{trip}} ({{date}})",
  "Nada cobrado todavía.": "Nothing collected yet.",
  "Los viajes que aún no salen y pasan por el destino de la tarea. El conductor la verá en esa parada.":
    "The trips that have not left yet and pass through the task's destination. The driver will see it at that stop.",
  "Ningún viaje pendiente pasa por este destino.": "No pending trip passes through this destination.",
  "Viajes candidatos": "Candidate trips",
  "Asignada aquí": "Assigned here",
  "Elige el destino donde se cobra.": "Choose the destination where it is collected.",
  "Código de 3 letras (PEN, USD).": "3-letter code (PEN, USD).",
  "Elige al menos un medio de pago.": "Choose at least one payment method.",
  "El vencimiento no puede ser anterior a «Cobrar desde».": "The due date cannot be earlier than “Collect from”.",

  // «Cobranza en ruta»
  "{{n}} cobros observados": "{{n}} flagged collections",
  "La entrega ya no figura como entregada; revise este cobro.": "The delivery no longer shows as delivered; review this collection.",
  "Cobro observado": "Flagged collection",
  "Sin contar: {{amount}}": "Not counted: {{amount}}",
  "En este viaje: {{amount}}": "On this trip: {{amount}}",
  "Tareas de cobro del viaje": "Collection tasks of the trip",
  "Ahora en otro viaje": "Now on another trip",
  "En otros viajes: {{amount}}": "On other trips: {{amount}}",
  "Complementaria {{n}}": "Supplementary {{n}}",
  "Primera rendición": "First hand-over",
  "Después de la última liquidación confirmada se cobraron {{amount}} en efectivo o cheques sin contar.":
    "After the last confirmed hand-over, {{amount}} in cash or cheques was collected and not counted.",
  "Rendición complementaria": "Supplementary hand-over",
  "Registrar complementaria": "Record supplementary",
  "Elige el pedido o la tarea.": "Choose the order or the task.",
  "Elige un medio de pago aceptado.": "Choose an accepted payment method.",
  "Pedido o tarea": "Order or task",

  // Portal: cobros de la parada
  "Cobros pendientes": "Pending collections",
  "Falta {{remaining}} de {{amount}}": "{{remaining}} of {{amount}} left",
  "Cobrado {{amount}}": "Collected {{amount}}",
  "Cobrar": "Collect",
  "Marca «Llegué» para registrar los cobros de esta parada.": "Tap “I arrived” to record this stop's collections.",
  "Cobrar {{document}}": "Collect {{document}}",
  "Este documento no acepta ese medio de pago.": "This document does not accept that payment method.",
  "No se puede cobrar más de lo que falta del documento ({{remaining}}).":
    "You cannot collect more than what is left on the document ({{remaining}}).",
  "La entrega falló, pero el cliente puede pagar igual. Lo cobrado reduce el saldo que pase a la reedición.":
    "The delivery failed, but the customer may pay anyway. What is collected reduces the balance carried to the redelivery.",

  // Portal: «Mi caja»
  "Mi caja": "My cash",
  "Todos los conductores · {{date}}": "All drivers · {{date}}",
  "Cargando tu caja...": "Loading your cash...",
  "Nada que cobrar este día": "Nothing to collect on this day",
  "Aquí verás lo que cobraste en tus viajes del día y lo que tienes que rendir.":
    "Here you will see what you collected on the day's trips and what you have to hand in.",
  "TMS registra lo que cobraste y lo que la oficina contó; no mueve dinero. Entrega el efectivo y los cheques en la liquidación de caja.":
    "TMS records what you collected and what the office counted; it moves no money. Hand in the cash and cheques at the cash hand-over.",
  "Cobrado hoy": "Collected today",
  "Por rendir (efectivo y cheques)": "To hand in (cash and cheques)",
  "Ya rendido": "Already handed in",
  "Pendiente de rendir": "Still to hand in",
  "Aún por cobrar": "Still to collect",
  "Viaje {{trip}}": "Trip {{trip}}",
  "Cobrado ({{currency}})": "Collected ({{currency}})",
  "Contado {{handed}} de {{expected}}": "Counted {{handed}} of {{expected}}",
  "Falta rendir": "Left to hand in",
  "Falta {{remaining}}": "{{remaining}} left",
  "Cobrado aquí {{collected}} de {{amount}}": "Collected here {{collected}} of {{amount}}",

  // Integración
  "Enviar tareas de cobro": "Send collection tasks",
  "El ERP envía deudas que el conductor cobra en una parada sin entrega (una factura anterior). TMS registra lo cobrado y no mueve dinero.":
    "The ERP sends debts the driver collects at a stop without a delivery (an earlier invoice). TMS records what was collected and moves no money.",
};
