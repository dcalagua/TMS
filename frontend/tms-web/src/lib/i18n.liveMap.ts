// ── Mapa en vivo (ADR-033) y ubicación compartida desde el portal ──
// La pantalla de oficina «Mapa en vivo», su tarjeta en la torre de control y el indicador
// «Compartiendo ubicación» del portal del transportista. Fundido en `i18n.ts`; la clave es el
// texto en español.
export const EN_LIVE_MAP: Record<string, string> = {
  // Pantalla
  "Mapa en vivo": "Live map",
  "Dónde está cada vehículo en ruta y cómo va contra la ventana de su próxima parada. Se actualiza solo; una posición informa y nunca cierra una parada.":
    "Where every vehicle on the road is and how it stands against its next stop's window. Refreshes by itself; a position informs and never closes a stop.",
  "Actualizado hace {{age}}": "Updated {{age}} ago",
  "Actualizando...": "Updating...",
  "Pausar": "Pause",
  "Reanudar": "Resume",
  "Actualización en pausa": "Updates paused",
  "Vehículos en ruta": "Vehicles on the road",
  "Placa, envío, conductor o transportista": "Plate, shipment, driver or carrier",
  "Todos los transportistas": "All carriers",
  "Todos los estados": "All states",
  "Ningún vehículo en ruta": "No vehicles on the road",
  "Cuando un viaje sale (despachado), aparece aquí con su última posición.":
    "When a trip leaves (dispatched), it appears here with its last position.",
  "Ningún vehículo coincide con los filtros.": "No vehicle matches the filters.",
  "{{count}} sin posición: no aparecen en el mapa.": "{{count}} without a position: not on the map.",
  "Mapa de la flota en ruta": "Map of the fleet on the road",
  // Estados
  "A tiempo": "On time",
  "En riesgo": "At risk",
  "Atrasado": "Late",
  "Sin señal": "No signal",
  "Sin ETA": "No ETA",
  // Fuente
  "Celular del conductor": "Driver's phone",
  "Simulación (demo)": "Simulation (demo)",
  "GPS {{provider}}": "GPS {{provider}}",
  // Panel del vehículo
  "Próxima parada": "Next stop",
  "Llegada estimada": "Estimated arrival",
  "En la parada desde": "At the stop since",
  "estimada desde la última posición": "estimated from the last position",
  "según el plan": "per the plan",
  "{{minutes}} min tarde": "{{minutes}} min late",
  "Ventana {{from}}–{{to}}": "Window {{from}}–{{to}}",
  "Paradas": "Stops",
  "{{done}} de {{total}} paradas": "{{done}} of {{total}} stops",
  "{{count}} incidencia abierta": "{{count}} open incident",
  "{{count}} incidencias abiertas": "{{count}} open incidents",
  "Última posición": "Last position",
  "hace {{age}}": "{{age}} ago",
  "Sin posición todavía": "No position yet",
  "Ver viaje y línea de tiempo": "Open trip and timeline",
  "Compartir seguimiento": "Share tracking",
  "Ruta planificada": "Planned route",
  "Recorrido reportado": "Reported track",
  "Volver a la lista": "Back to the list",
  "Sin paradas pendientes": "No pending stops",
  "Origen": "Origin",
  // Torre de control
  "Flota en ruta": "Fleet on the road",
  "Abrir mapa en vivo": "Open live map",
  // Portal: ubicación compartida
  "Compartiendo ubicación": "Sharing location",
  "Ubicación en pausa": "Location paused",
  "Compartir mi ubicación": "Share my location",
  "Mientras el viaje está en ruta y la app está abierta, la oficina ve dónde vas en su mapa. Puedes pausarlo cuando quieras; nunca se comparte fuera de un viaje en ruta.":
    "While the trip is on the road and the app is open, the office sees where you are on its map. You can pause it any time; it is never shared outside a trip on the road.",
  "Activar": "Turn on",
  "Pausar ubicación": "Pause location",
  "Reanudar ubicación": "Resume location",
  "Dejar de compartir": "Stop sharing",
  "El teléfono no permite usar la ubicación. Actívala en los ajustes del navegador para compartirla.":
    "The phone does not allow location access. Turn it on in the browser settings to share it.",
  "Este teléfono no tiene GPS disponible.": "This phone has no GPS available.",
  "Última ubicación enviada hace {{age}}": "Last location sent {{age}} ago",
  "Esperando la primera ubicación...": "Waiting for the first location...",
}
