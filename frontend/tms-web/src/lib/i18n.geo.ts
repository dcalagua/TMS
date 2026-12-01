// ── Geocodificación y distancia por carretera (V79, adenda de ADR-010) ──
// Ubicar una dirección en el mapa, geocodificar en lote las ubicaciones sin coordenadas, el origen
// y la precisión de un punto, y si una distancia se midió por carretera o se estimó en línea recta.
// Su propio mapa, fundido en `i18n.ts`. La clave sigue siendo el texto en español.
export const EN_GEO: Record<string, string> = {
  // Formulario de ubicación
  "Ubicar en el mapa": "Locate on the map",
  "Buscando la dirección...": "Looking up the address...",
  "Escribe al menos la dirección o el distrito para poder ubicarla.":
    "Enter at least the address or the district to locate it.",
  "La geocodificación no está configurada. Marca el punto en el mapa o escribe las coordenadas.":
    "Geocoding is not configured. Place the point on the map or type the coordinates.",
  "El servicio de geocodificación no respondió. Marca el punto en el mapa o inténtalo más tarde.":
    "The geocoding service did not respond. Place the point on the map or try again later.",
  "No se encontró «{{query}}». Revisa la dirección o marca el punto en el mapa.":
    "«{{query}}» was not found. Check the address or place the point on the map.",
  "Elige el punto correcto. Se usará para medir rutas y distancias.":
    "Choose the right point. It will be used to measure routes and distances.",
  "Candidatos para la dirección": "Candidates for the address",
  "Confianza {{value}} %": "Confidence {{value}} %",
  "Elegido": "Chosen",
  "No se pudo consultar la dirección. Inténtalo de nuevo.": "The address could not be looked up. Try again.",
  // Origen y precisión del punto
  "Geocodificada": "Geocoded",
  "Capturada en campo": "Captured on site",
  "Sin coordenadas": "No coordinates",
  "Origen no registrado": "Origin not recorded",
  "Dirección exacta": "Exact address",
  "Calle": "Street",
  "Distrito o localidad": "District or locality",
  "Región": "Region",
  "Las coordenadas se escribieron o se marcaron a mano.": "The coordinates were typed or placed by hand.",
  "Las coordenadas se obtuvieron de la dirección ({{precision}}).":
    "The coordinates were obtained from the address ({{precision}}).",
  "Las coordenadas se tomaron en el lugar.": "The coordinates were taken on site.",
  "Esta ubicación no tiene coordenadas: no se puede medir ni planificar por distancia.":
    "This location has no coordinates: it cannot be measured or planned by distance.",
  "Ubicación anterior al registro del origen de las coordenadas.":
    "Location older than the recording of where coordinates come from.",
  // Geocodificación en lote
  "Geocodificar ubicaciones sin coordenadas": "Geocode locations without coordinates",
  "Geocodificar sin coordenadas": "Geocode missing coordinates",
  "¿Geocodificar las ubicaciones sin coordenadas?": "Geocode the locations without coordinates?",
  "Se buscarán hasta {{count}} ubicaciones activas sin coordenadas por su dirección. Solo se guardan las coincidencias claras a nivel de calle o mejor; el resto queda para revisar a mano.":
    "Up to {{count}} active locations without coordinates will be looked up by address. Only clear matches at street level or better are saved; the rest are left to review by hand.",
  "Geocodificar": "Geocode",
  "Geocodificando...": "Geocoding...",
  "Resultado de la geocodificación": "Geocoding result",
  "Ubicadas": "Located",
  "Para revisar": "To review",
  "Sin resultado": "No result",
  "Revisadas": "Examined",
  "Quedan {{count}} ubicaciones sin coordenadas.": "{{count}} locations without coordinates remain.",
  "No quedan ubicaciones sin coordenadas por revisar.": "No locations without coordinates remain to examine.",
  "Continuar con las siguientes": "Continue with the next ones",
  "Abrir para ubicar": "Open to locate",
  "Ubicada": "Located",
  "Servicio de geocodificación no disponible": "Geocoding service unavailable",
  "Dirección no encontrada": "Address not found",
  "Sin dirección para buscar": "No address to look up",
  "Solo se encontró el distrito o la ciudad": "Only the district or city was found",
  "Varias ubicaciones posibles": "Several possible locations",
  "La geocodificación no está configurada en este entorno. Pide a un administrador que active un proveedor (TMS_GEOCODING_PROVIDER).":
    "Geocoding is not configured in this environment. Ask an administrator to enable a provider (TMS_GEOCODING_PROVIDER).",
  "No se pudo geocodificar. Inténtalo de nuevo.": "Geocoding failed. Try again.",
  "Proveedor: {{provider}}": "Provider: {{provider}}",
  // Distancias de un viaje
  "Distancia por carretera": "Road distance",
  "Estimación en línea recta": "Straight-line estimate",
  "Distancias medidas sobre la red de carreteras ({{provider}}).":
    "Distances measured on the road network ({{provider}}).",
  "Sin proveedor de rutas disponible: las distancias se estiman en línea recta a partir de las coordenadas (×1,3).":
    "No routing provider available: distances are straight-line estimates from the coordinates (×1.3).",
  "línea recta": "straight line",
};
