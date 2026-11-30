// ── Proveedores GPS (V85, adenda de ADR-007) ──
// «Configuración › Proveedores GPS»: conexiones Geotab, Wialon y webhook genérico, su prueba y el
// mapeo dispositivo → vehículo. Fundido en `i18n.ts`; la clave es el texto en español. Solo claves
// nuevas: las comunes (Guardar, Editar, Estado…) ya están traducidas en otros diccionarios.
export const EN_GPS_PROVIDERS: Record<string, string> = {
  // Página
  "Proveedores GPS": "GPS providers",
  "Conecta el GPS de tu flota (Geotab, Wialon u otro por webhook) para ver los vehículos en el mapa en vivo.":
    "Connect your fleet's GPS (Geotab, Wialon or any other by webhook) to see the vehicles on the live map.",
  "Agregar proveedor": "Add provider",
  "Sin acceso a los proveedores GPS": "No access to GPS providers",
  "Pide a un administrador el permiso de integraciones.": "Ask an administrator for the integrations permission.",
  "Puedes ver los proveedores GPS, pero no cambiarlos.": "You can see the GPS providers but not change them.",
  "Cargando los proveedores GPS...": "Loading GPS providers...",
  "Ningún proveedor GPS conectado": "No GPS provider connected",
  "Conecta Geotab o Wialon con sus credenciales, o crea un webhook para que cualquier otro GPS envíe las posiciones.":
    "Connect Geotab or Wialon with their credentials, or create a webhook so any other GPS sends the positions.",
  "Proveedores GPS de la empresa": "The company's GPS providers",
  "Fuente en el mapa": "Source on the map",
  "Última actividad": "Last activity",
  "Cada {{interval}}": "Every {{interval}}",
  "Envío del proveedor (webhook)": "Pushed by the provider (webhook)",
  "{{count}} posiciones": "{{count}} positions",
  "Probar conexión": "Test connection",
  "Dispositivos": "Devices",
  "Eliminar «{{name}}»": "Delete “{{name}}”",
  "Proveedor GPS guardado": "GPS provider saved",
  "Proveedor GPS conectado": "GPS provider connected",
  "Proveedor GPS eliminado": "GPS provider deleted",
  "No se pudo rotar el secreto": "The secret could not be rotated",
  "No se pudo eliminar": "Could not delete",
  "¿Rotar el secreto de «{{name}}»?": "Rotate the secret of “{{name}}”?",
  "El secreto actual deja de valer al instante: el proveedor debe configurar el nuevo o sus envíos serán rechazados.":
    "The current secret stops working at once: the provider must configure the new one or its pushes will be refused.",
  "¿Eliminar «{{name}}»?": "Delete “{{name}}”?",
  "Se borran la conexión, su credencial y el mapeo de dispositivos. Las posiciones ya recibidas se conservan.":
    "The connection, its credential and the device mapping are deleted. Positions already received are kept.",
  "Webhook de «{{name}}»": "Webhook of “{{name}}”",
  "Entrega al proveedor GPS la URL y el secreto de firma. TMS guarda el secreto cifrado y no puede volver a mostrarlo.":
    "Give the GPS provider the URL and the signing secret. TMS keeps the secret encrypted and cannot show it again.",

  // Proveedores y estados
  "Geotab": "Geotab",
  "Wialon": "Wialon",
  "Webhook genérico": "Generic webhook",
  "MyGeotab: TMS consulta la flota con un usuario de servicio de la base de datos.":
    "MyGeotab: TMS queries the fleet with a service user of the database.",
  "Wialon (Gurtam) o tu proveedor local que lo usa por debajo: TMS consulta con un token de API.":
    "Wialon (Gurtam) or your local provider running it underneath: TMS queries with an API token.",
  "Para Sitrack, Wisetrack, Tracktec u otro GPS: el proveedor envía las posiciones firmadas a una URL de TMS.":
    "For Sitrack, Wisetrack, Tracktec or any other GPS: the provider sends signed positions to a TMS URL.",
  "Desactivada": "Disabled",
  "Recibiendo": "Receiving",
  "Esperando el primer envío": "Waiting for the first push",
  "Consulta apagada en este servidor": "Polling off on this server",
  "En pausa por fallos": "Paused after failures",
  "Conectada": "Connected",
  "Credenciales rechazadas": "Credentials refused",
  "Límite del proveedor": "Provider rate limit",
  "Con errores": "Failing",
  "Organización suspendida": "Organization suspended",
  "Pendiente de la primera consulta": "Waiting for the first poll",

  // Alta y edición
  "Nuevo proveedor GPS": "New GPS provider",
  "Conectar": "Connect",
  "Cómo la verá el equipo, p. ej. «Geotab flota Lima».": "How the team will see it, e.g. “Geotab Lima fleet”.",
  "Servidor de Geotab": "Geotab server",
  "Servidor de Wialon": "Wialon server",
  "Déjalo vacío para usar el servidor por defecto.": "Leave it empty to use the default server.",
  "Consultar cada": "Poll every",
  "Cada consulta gasta cupo de la API del proveedor. El mínimo es 30 segundos.":
    "Every poll spends the provider's API quota. The minimum is 30 seconds.",
  "Guardadas el {{when}}. TMS no las vuelve a mostrar.": "Saved on {{when}}. TMS never shows them again.",
  "Guardada — déjalo vacío para conservarla": "Saved — leave it empty to keep it",
  "Base de datos": "Database",
  "Usuario de Geotab": "Geotab user",
  "Token de API": "API token",
  "Nombre del GPS en el mapa": "GPS name on the map",
  "Minúsculas, sin espacios: sitrack, wisetrack, tracktec… El mapa en vivo lo muestra como fuente.":
    "Lowercase, no spaces: sitrack, wisetrack, tracktec… The live map shows it as the source.",
  "URL": "URL",
  "Secreto de firma ••••{{hint}}. Solo se mostró al crearlo.": "Signing secret ••••{{hint}}. It was shown only when created.",
  "Ocultar el mapeo de campos": "Hide the field mapping",
  "Mapeo de campos del proveedor": "Provider field mapping",
  "Rutas con puntos dentro del JSON del proveedor (p. ej. gps.lat). Vacío = el formato normalizado de TMS.":
    "Dotted paths inside the provider's JSON (e.g. gps.lat). Empty = TMS's normalised format.",
  "Lista de posiciones": "List of positions",
  "Id del dispositivo": "Device id",
  "Formato de la hora": "Time format",
  "ISO 8601 (2026-11-30T10:15:00-05:00)": "ISO 8601 (2026-11-30T10:15:00-05:00)",
  "Segundos Unix": "Unix seconds",
  "Milisegundos Unix": "Unix milliseconds",
  "Unidad de velocidad": "Speed unit",
  "km/h": "km/h",
  "m/s": "m/s",
  "nudos": "knots",
  "mph": "mph",
  "Solo se guardan posiciones de vehículos con un viaje en ruta. Una posición informa: nunca cierra una parada ni cambia un viaje.":
    "Only positions of vehicles on a trip on the road are stored. A position informs: it never closes a stop or changes a trip.",

  // Dispositivos
  "Dispositivos · {{name}}": "Devices · {{name}}",
  "{{mapped}} de {{total}} con vehículo": "{{mapped}} of {{total}} with a vehicle",
  "Probando...": "Testing...",
  "Auto-asignar por placa o nombre": "Auto-assign by plate or name",
  "{{count}} dispositivos asignados": "{{count}} devices assigned",
  "No hay sugerencias nuevas": "No new suggestions",
  "Conexión correcta: el proveedor informó {{count}} dispositivos.": "Connection OK: the provider reported {{count}} devices.",
  "El proveedor rechazó las credenciales.": "The provider refused the credentials.",
  "El proveedor pidió esperar (límite de su API).": "The provider asked to wait (its API limit).",
  "No se pudo hablar con el proveedor.": "The provider could not be reached.",
  "No se pudo probar la conexión": "The connection could not be tested",
  "Dispositivos guardados": "Devices saved",
  "No se pudieron guardar los dispositivos": "The devices could not be saved",
  "Un vehículo solo puede ir en un dispositivo de esta conexión.": "A vehicle can be on only one device of this connection.",
  "Cargando los dispositivos...": "Loading devices...",
  "Todavía no hay dispositivos. Usa «Probar conexión» para traerlos del proveedor.":
    "No devices yet. Use “Test connection” to bring them from the provider.",
  "Todavía no llegó ningún envío. Los dispositivos aparecen aquí con el primero.":
    "No push has arrived yet. Devices appear here with the first one.",
  "Dispositivos y vehículos": "Devices and vehicles",
  "Dispositivo": "Device",
  "Vehículo de {{device}}": "Vehicle of {{device}}",
  "Sugerido: {{vehicle}}": "Suggested: {{vehicle}}",
};
