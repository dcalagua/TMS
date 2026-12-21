// ── Replanificación del día (ADR-037) ──
// «Reoptimizar en ruta», «Insertar como urgente» y el aviso del portal «La oficina reordenó tus paradas».
// Su propio mapa, fundido en `i18n.ts`. La clave sigue siendo el texto en español.
export const EN_DYNAMIC_PLANNING: Record<string, string> = {
  // Reoptimizar en ruta
  "Reoptimizar en ruta": "Re-optimise en route",
  "En {{place}}, al terminar su servicio ({{time}})": "At {{place}}, once its service ends ({{time}})",
  "la parada": "the stop",
  "Última posición del camión ({{time}})": "Truck's last position ({{time}})",
  "Última parada cerrada: {{place}} (sin posición reciente)": "Last closed stop: {{place}} (no recent position)",
  "Origen: {{place}} (sin posición ni paradas cerradas)": "Origin: {{place}} (no position, no closed stops)",
  "Salida planificada ({{time}})": "Planned departure ({{time}})",
  "Paradas reordenadas en ruta": "Stops reordered en route",
  "{{shipment}}: {{before}} → {{after}} en lo que queda. El conductor ya tiene el aviso en el chat.":
    "{{shipment}}: {{before}} → {{after}} for the rest of the route. The driver has the notice in the chat.",
  "No se pudo reordenar": "The stops could not be reordered",
  "Camión ahora": "Truck now",
  "¿Reordenar las paradas pendientes?": "Reorder the pending stops?",
  "El envío {{shipment}} pasará de {{before}} a {{after}} en lo que le queda. Se recalculan las ETA desde donde está el camión, el conductor recibe el nuevo orden en el chat y se avisa a los clientes cuya hora cambió.":
    "Shipment {{shipment}} will go from {{before}} to {{after}} for the rest of the route. ETAs are recomputed from where the truck is, the driver gets the new order in the chat and customers whose time changed are notified.",
  "Envío {{shipment}} · solo las paradas pendientes, desde donde está el camión.":
    "Shipment {{shipment}} · pending stops only, from where the truck is.",
  "La posición solo dice desde dónde se calcula: nada se cierra ni se mueve solo. Lo decides tú.":
    "The position only says where the calculation starts: nothing closes or moves by itself. You decide.",
  "Quedan menos de dos paradas pendientes o el viaje no está en ruta: solo se muestra la comparación.":
    "Fewer than two stops are pending or the trip is not on the road: only the comparison is shown.",
  "El orden que lleva el conductor ya es el mejor que encontró el optimizador.":
    "The driver's current order is already the best the optimiser found.",
  "Ahorra {{km}} en lo que queda y deja {{windows}} ventana(s) en riesgo (antes {{before}}).":
    "Saves {{km}} on the rest of the route and leaves {{windows}} window(s) at risk (before {{before}}).",
  "Hechas o en curso (no se mueven)": "Done or in progress (they do not move)",
  "Paradas pendientes, nuevo orden": "Pending stops, new order",
  "Paradas pendientes": "Pending stops",
  "Al aplicar, el conductor recibe un mensaje en el chat del viaje y ve «La oficina reordenó tus paradas» en el portal.":
    "On apply, the driver gets a message in the trip chat and sees «The office reordered your stops» in the portal.",
  // Insertar como urgente
  "Insertar como urgente": "Insert as urgent",
  "Pedido urgente insertado": "Urgent order inserted",
  "{{order}} va en {{shipment}} como parada {{position}}. El conductor ya tiene el aviso en el chat.":
    "{{order}} goes on {{shipment}} as stop {{position}}. The driver has the notice in the chat.",
  "{{order}} va en {{shipment}} como parada {{position}}.": "{{order}} goes on {{shipment}} as stop {{position}}.",
  "No se pudo insertar el pedido": "The order could not be inserted",
  "¿Insertar {{order}} en {{shipment}}?": "Insert {{order}} into {{shipment}}?",
  "El camión {{plate}} está en ruta: el pedido pasa a ejecución, la parada {{position}} se agrega a sus pendientes y el conductor recibe el aviso en el chat. Confirmas que la mercancía ya va a bordo.":
    "Truck {{plate}} is on the road: the order goes into execution, stop {{position}} is added to its pending stops and the driver is notified in the chat. You confirm the goods are already on board.",
  "Se agrega como parada {{position}} ({{km}} más). Si el viaje ya está confirmado, se avisa al almacén del cambio.":
    "Added as stop {{position}} ({{km}} more). If the trip is already confirmed, the warehouse is told of the change.",
  "Insertar": "Insert",
  "Pedido {{order}}": "Order {{order}}",
  "Insertando...": "Inserting...",
  "Insertar en {{shipment}}": "Insert into {{shipment}}",
  "No hay viajes de hoy desde el origen de este pedido. Crea uno en Planificación.":
    "There are no trips today from this order's origin. Create one in Planning.",
  "{{measured}} de {{considered}} viajes de hoy medidos (los más cercanos al destino). Ordenados por ventanas en riesgo, kilómetros y minutos que agrega.":
    "{{measured}} of {{considered}} trips today measured (the closest to the destination). Ranked by windows at risk, kilometres and minutes added.",
  "Opciones de inserción": "Insertion options",
  "{{shipment}}: recorrido actual y con el pedido": "{{shipment}}: current route and with the order",
  "Este camión ya salió del almacén: solo puede llevar el pedido si la mercancía ya va a bordo (stock extra o carga pasada de otro camión).":
    "This truck has already left the warehouse: it can only take the order if the goods are already on board (spare stock or a load moved from another truck).",
  "La mercancía de este pedido ya va en el camión": "This order's goods are already on the truck",
  "Viaje {{shipment}}": "Trip {{shipment}}",
  "Solo con mercancía a bordo": "Only with goods on board",
  "Ya para en ese destino": "Already stops there",
  "Más km": "More km",
  "Más tiempo": "More time",
  "Llega": "Arrives",
  "Ventanas en riesgo": "Windows at risk",
  "Camión ahora a": "Truck now at",
  "Desde el origen": "From the origin",
  "Parada {{position}}, después de {{after}}": "Stop {{position}}, after {{after}}",
  "Parada {{position}}": "Stop {{position}}",
  "El pedido no está liberado para planificar: libéralo primero.": "The order is not released for planning: release it first.",
  "El pedido no es para hoy: «Insertar como urgente» trabaja con los viajes del día.":
    "The order is not for today: «Insert as urgent» works with today's trips.",
  "El pedido ya está asignado a un viaje.": "The order is already assigned to a trip.",
  "No cabe": "Does not fit",
  "Bulto más alto que el vehículo": "Unit taller than the vehicle",
  "Ya cargado: listo para salir": "Already loaded: ready to leave",
  "En ruta sin la mercancía": "On the road without the goods",
  "Ya pasó por ese destino": "Already went past that destination",
  "Plan cerrado": "Plan closed",
  // Portal
  "La oficina reordenó tus paradas": "The office reordered your stops",
  "A las {{time}}. Sigue el orden de abajo: ya es el nuevo.": "At {{time}}. Follow the order below: it is the new one.",
  "Entendido": "Got it",
  "Ver mensaje": "See message",
};
