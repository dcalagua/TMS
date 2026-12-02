// ── ADR-044: el conductor como usuario y el viaje que inicia el conductor ──
// Su propio mapa, como los demás módulos recientes; `i18n.en.ts` solo lo funde. La clave es el español.
export const EN_DRIVER_IDENTITY: Record<string, string> = {
  // Portal: secciones y viajes próximos
  "Próximos": "Upcoming",
  "En ruta": "On the road",
  "Finalizados": "Finished",
  "Secciones de mis viajes": "My trips sections",
  "Sin viajes próximos": "No upcoming trips",
  "Ningún viaje en ruta": "No trips on the road",
  "Sin viajes finalizados": "No finished trips",
  "Aquí aparecen los viajes que la oficina ya confirmó y aún no salen.":
    "Trips the office has confirmed and that have not left yet show up here.",
  "Cuando un viaje sale, pasa a esta pestaña.": "When a trip leaves, it moves to this tab.",
  "Los viajes cerrados de estos días aparecen aquí.": "The trips closed in these days show up here.",
  "Aún no tienes viajes": "You have no trips yet",
  "Los viajes aparecen aquí cuando la oficina los confirma a tu transportista. Si esperas uno, tira hacia abajo para recargar o pregunta en la oficina.":
    "Trips show up here when the office confirms them to your carrier. If you are expecting one, pull down to reload or ask the office.",
  "Sale {{when}}": "Leaves {{when}}",
  "Aún no despacha": "Not dispatched yet",
  "Salida planificada {{when}}": "Planned departure {{when}}",
  // «Iniciar viaje»
  "Iniciar viaje": "Start trip",
  "Próximo viaje": "Upcoming trip",
  "Salida planificada {{when}}. Aún no despacha.": "Planned departure {{when}}. Not dispatched yet.",
  "Este viaje aún no despacha. Puedes revisar las paradas, los documentos y la carga.":
    "This trip has not been dispatched yet. You can review its stops, documents and load.",
  "Por qué no se puede iniciar": "Why it cannot be started",
  "Confirma la carga antes de iniciar": "Confirm the load before starting",
  "La empresa exige la confirmación del almacén/ERP para despachar":
    "The company requires the warehouse/ERP confirmation to dispatch",
  "El inicio de viaje por el conductor está deshabilitado": "Starting trips by the driver is disabled",
  "El viaje no tiene vehículo asignado": "The trip has no vehicle assigned",
  "El viaje no tiene conductor asignado": "The trip has no driver assigned",
  "En ruta (pendiente de sincronizar)": "On the road (pending sync)",
  "¿Iniciar el viaje {{n}}?": "Start trip {{n}}?",
  "La oficina verá el viaje en ruta y se avisará a los clientes. Si quieres, anota el kilometraje del camión.":
    "The office will see the trip on the road and customers will be notified. Optionally, write down the truck's odometer.",
  "Kilometraje al salir (opcional)": "Odometer at departure (optional)",
  "Ej.: 125430": "E.g. 125430",
  "El kilometraje no es válido": "The odometer reading is not valid",
  "Escribe solo números, sin letras ni negativos.": "Use numbers only, with no letters or negatives.",
  "Inicio del viaje": "Trip start",
  "Viaje iniciado": "Trip started",
  "Conductor: {{name}}": "Driver: {{name}}",
  "En esta empresa el conductor no puede iniciar el viaje: lo despacha la oficina.":
    "In this company the driver cannot start the trip: the office dispatches it.",
  // Configuración
  "Permitir que el conductor inicie el viaje": "Allow the driver to start the trip",
  "Con el despacho manual o híbrido, el conductor toca «Iniciar viaje» en el portal o la app y el viaje queda en ruta, como si lo despachara la oficina. Si la empresa exige la confirmación del almacén, no aplica.":
    "With manual or hybrid dispatch, the driver taps «Start trip» in the portal or the app and the trip goes on the road, as if the office had dispatched it. It does not apply when the company requires the warehouse's confirmation.",
  // Usuarios y conductores
  "Conductor del transportista": "Carrier driver",
  "Conductor de un transportista, ligado a un conductor de la flota: ve solo los viajes que tiene asignados, los inicia, registra paradas, entregas y documentos. No ve facturas.":
    "A carrier's driver, linked to one fleet driver: sees only the trips assigned to them, starts them, records stops, deliveries and documents. Sees no invoices.",
  "Conductor de la flota": "Fleet driver",
  "Elige un conductor": "Choose a driver",
  "Elige el conductor de la flota": "Choose the fleet driver",
  "Un conductor del transportista se liga a un conductor de la flota.": "A carrier driver is linked to a fleet driver.",
  "No se pudo cargar la lista de conductores.": "The driver list could not be loaded.",
  "Verá solo los viajes asignados a este conductor.": "They will see only the trips assigned to this driver.",
  "ya ligado a {{email}}": "already linked to {{email}}",
  "sin nombre": "no name",
  "Solo se ofrecen roles de transportista: un usuario de transportista no puede tener roles de oficina. Un operador ve todos los viajes del transportista; un conductor, solo los suyos.":
    "Only carrier roles are offered: a carrier user cannot hold office roles. An operator sees all of the carrier's trips; a driver, only their own.",
  "Solo para usuarios de un transportista: entran al portal y ven únicamente los viajes de ese transportista (un conductor, solo los suyos).":
    "Only for a carrier's users: they sign in to the portal and see only that carrier's trips (a driver, only their own).",
  "Usuario de la app": "App user",
  "Sin usuario": "No user",
  "{{email}} · acceso revocado": "{{email}} · access revoked",
  " · acceso revocado": " · access revoked",
  "Usuario de la app: {{name}} ({{email}}){{state}}. Ve solo los viajes asignados a este conductor.":
    "App user: {{name}} ({{email}}){{state}}. Sees only the trips assigned to this driver.",
  "Sin usuario de la app. Para que entre al portal, invítalo en Configuración › Usuarios con el rol «Conductor del transportista».":
    "No app user. To let them into the portal, invite them in Settings › Users with the «Carrier driver» role.",
  "Conductor (app)": "Driver (app)",
};
