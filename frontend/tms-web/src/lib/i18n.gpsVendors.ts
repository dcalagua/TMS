// ── Catálogo de proveedores GPS (Perú primero) ──
// Paso «Elija su proveedor» de «Configuración › Proveedores GPS». La clave es el texto en español;
// los nombres de los proveedores son marcas y no se traducen.
export const EN_GPS_VENDORS: Record<string, string> = {
  "Elija su proveedor": "Choose your provider",
  "Proveedores GPS del mercado peruano y plataformas globales.": "GPS providers in the Peruvian market and global platforms.",
  "La conexión se configura con los datos que entrega su proveedor; si su proveedor no aparece, use el webhook genérico.":
    "The connection is set up with the details your provider gives you; if your provider is not listed, use the generic webhook.",
  "Buscar proveedor…": "Search provider…",
  "Buscar proveedor": "Search provider",
  "Proveedores en Perú": "Providers in Peru",
  "Plataformas globales": "Global platforms",
  "Ningún proveedor coincide. Use «Otro proveedor (webhook genérico)».": "No provider matches. Use «Other provider (generic webhook)».",
  "En Perú, los vehículos de carga y distribución de mercancías transmiten su GPS a la SUTRAN a través de su proveedor. Esa transmisión la sigue haciendo su proveedor: la conexión con TMS es aparte y no la reemplaza.":
    "In Peru, freight and goods-distribution vehicles transmit their GPS to SUTRAN through their provider. Your provider keeps doing that: the connection to TMS is separate and does not replace it.",
  "Elegir {{name}}": "Choose {{name}}",
  "Webhook firmado (el proveedor envía las posiciones)": "Signed webhook (the provider sends the positions)",
  "Plataforma {{name}} (TMS consulta)": "{{name}} platform (TMS polls)",
  "Qué pedirle a {{name}}": "What to ask {{name}} for",
  "Cambiar": "Change",
  "Perú · {{name}}": "Peru · {{name}}",
  "Otro proveedor (webhook genérico)": "Other provider (generic webhook)",
  "Rastreo y centro de control vehicular con amplia presencia en Perú.": "Vehicle tracking and control centre with a wide presence in Peru.",
  "Localización vehicular y gestión de flotas para empresas en Perú.": "Vehicle location and fleet management for businesses in Peru.",
  "Telemetría e IoT para logística y flotas; minería, transporte y retail.": "Telematics and IoT for logistics and fleets; mining, transport and retail.",
  "Proveedor de GPS vehicular que figura en listas de aseguradoras peruanas.": "Vehicle GPS provider listed by Peruvian insurers.",
  "Gestión de flotas y seguridad vial, con operaciones en Perú.": "Fleet management and road safety, operating in Peru.",
  "Monitoreo vehicular con sede en Piura y servicio a nivel nacional.": "Vehicle monitoring based in Piura, serving the whole country.",
  "MyGeotab: TMS consulta la flota con un usuario de servicio.": "MyGeotab: TMS polls the fleet with a service user.",
  "Wialon o el proveedor local que lo usa por debajo: TMS consulta con un token.": "Wialon, or the local provider running it underneath: TMS polls with a token.",
  "Cualquier GPS que pueda enviar las posiciones a una URL.": "Any GPS that can send its positions to a URL.",
  "Que envíe las posiciones por HTTPS (POST, JSON) a la URL que TMS le da al conectar, firmadas con el secreto.":
    "That it sends the positions over HTTPS (POST, JSON) to the URL TMS gives you when connecting, signed with the secret.",
  "Un ejemplo del JSON que envía, para mapear placa o id del equipo, latitud, longitud y hora.":
    "A sample of the JSON it sends, to map plate or device id, latitude, longitude and time.",
  "La lista de equipos con su placa, para asignarlos a los vehículos.": "The list of devices with their plate, to assign them to vehicles.",
  "El nombre de la base de datos de MyGeotab.": "The MyGeotab database name.",
  "Un usuario de servicio con permiso de lectura de dispositivos y posiciones, y su contraseña.":
    "A service user allowed to read devices and positions, and its password.",
  "El servidor, si no es my.geotab.com.": "The server, if it is not my.geotab.com.",
  "Un token de API de Wialon con acceso de lectura a las unidades.": "A Wialon API token with read access to the units.",
  "El servidor (hosting de Gurtam o el del proveedor local).": "The server (Gurtam hosting or the local provider's).",
  "Que el nombre de cada unidad incluya la placa, para asignarlas solas.": "That each unit's name includes the plate, so they assign themselves.",
};
