import type { GpsProvider } from "../../shared/api/gpsProvidersApi";

/**
 * Catálogo de proveedores GPS para el paso «Elija su proveedor» (ADR-007, addendum V85).
 *
 * Es una AYUDA para elegir el tipo de conexión, no una lista de integraciones certificadas: TMS tiene
 * exactamente tres tipos (Geotab y Wialon consultados, y el webhook firmado), y cada proveedor de aquí
 * se mapea a uno de ellos SOLO con lo que se puede afirmar públicamente. Ningún proveedor peruano se
 * marca «Wialon» porque ninguno se pudo confirmar como plataforma Wialon; todos van por el webhook
 * firmado, que es la respuesta por defecto de GPS_PROVIDERS_V1.md. Sin logotipos (son marcas): avatar
 * neutro con iniciales.
 *
 * Fuentes (consultadas el 2026-12-01; presencia en Perú, no integración con TMS):
 * - Hunter Perú: https://gestion.pe/economia/empresas/hunter-peru-invertira-en-centro-de-control-de-seguridad-vehicular-mas-grande-de-la-region-noticia/
 * - Comsatel (app «Comsatel Flotas»; proveedor en listas de GPS autorizados de aseguradoras peruanas):
 *   https://apps.apple.com/us/app/id1467507185 · https://www.bbva.com.pe/content/dam/public-web/peru/documents/personas/seguros/seguro-vehicular/proveedores-gps-autorizados.pdf
 * - Protemax (lista de proveedores GPS autorizados de BBVA Perú): misma fuente que la anterior.
 * - Wisetrack Perú SAC: https://canadaperu.org/en/partner/wisetrack-peru
 * - Zonar (expansión a Perú): https://emprendedores.es/comunicados-de-empresa/zonar-expande-sus-operaciones-a-peru-llevando-su-innovadora-metodologia-de-seguridad-vial/
 * - Smart-GPS (Piura): https://gps-trace.com/en/smart-gps-story
 * - SUTRAN (obligación de transmitir el GPS de vehículos de carga, RD 4972-2017-MTC/15):
 *   https://gestion.pe/economia/mtc-vehiculos-transporte-carga-deben-transmitir-informacion-gps-partir-2018-150375-noticia/
 *   https://www.frotcom.com/es-ES/blog/2017/09/peru-obliga-por-ley-que-todos-los-vehiculos-de-transporte-de-mercancias-y-carga
 */

export type GpsVendorRegion = "PE" | "GLOBAL";

export interface GpsVendor {
  id: string;
  name: string;
  region: GpsVendorRegion;
  /** El tipo de conexión de TMS con el que se conecta: lo único que el formulario necesita. */
  provider: GpsProvider;
  /** Para el webhook: cómo aparece la fuente en el mapa en vivo. */
  sourceSlug?: string;
  /** Una línea sobre el proveedor, sin afirmar nada que no esté en las fuentes. */
  summary: string;
  /** «Qué pedirle a su proveedor»: lo que el cliente tiene que conseguir para conectar. */
  askFor: string[];
}

const WEBHOOK_ASK = [
  "Que envíe las posiciones por HTTPS (POST, JSON) a la URL que TMS le da al conectar, firmadas con el secreto.",
  "Un ejemplo del JSON que envía, para mapear placa o id del equipo, latitud, longitud y hora.",
  "La lista de equipos con su placa, para asignarlos a los vehículos.",
];

export const GPS_VENDORS: GpsVendor[] = [
  { id: "hunter", name: "Hunter Perú", region: "PE", provider: "GENERIC_WEBHOOK", sourceSlug: "hunter",
    summary: "Rastreo y centro de control vehicular con amplia presencia en Perú.", askFor: WEBHOOK_ASK },
  { id: "comsatel", name: "Comsatel", region: "PE", provider: "GENERIC_WEBHOOK", sourceSlug: "comsatel",
    summary: "Localización vehicular y gestión de flotas para empresas en Perú.", askFor: WEBHOOK_ASK },
  { id: "wisetrack", name: "Wisetrack Perú", region: "PE", provider: "GENERIC_WEBHOOK", sourceSlug: "wisetrack",
    summary: "Telemetría e IoT para logística y flotas; minería, transporte y retail.", askFor: WEBHOOK_ASK },
  { id: "protemax", name: "Protemax", region: "PE", provider: "GENERIC_WEBHOOK", sourceSlug: "protemax",
    summary: "Proveedor de GPS vehicular que figura en listas de aseguradoras peruanas.", askFor: WEBHOOK_ASK },
  { id: "zonar", name: "Zonar", region: "PE", provider: "GENERIC_WEBHOOK", sourceSlug: "zonar",
    summary: "Gestión de flotas y seguridad vial, con operaciones en Perú.", askFor: WEBHOOK_ASK },
  { id: "smart-gps", name: "Smart-GPS", region: "PE", provider: "GENERIC_WEBHOOK", sourceSlug: "smartgps",
    summary: "Monitoreo vehicular con sede en Piura y servicio a nivel nacional.", askFor: WEBHOOK_ASK },
  { id: "geotab", name: "Geotab", region: "GLOBAL", provider: "GEOTAB",
    summary: "MyGeotab: TMS consulta la flota con un usuario de servicio.",
    askFor: [
      "El nombre de la base de datos de MyGeotab.",
      "Un usuario de servicio con permiso de lectura de dispositivos y posiciones, y su contraseña.",
      "El servidor, si no es my.geotab.com.",
    ] },
  { id: "wialon", name: "Wialon (Gurtam)", region: "GLOBAL", provider: "WIALON",
    summary: "Wialon o el proveedor local que lo usa por debajo: TMS consulta con un token.",
    askFor: [
      "Un token de API de Wialon con acceso de lectura a las unidades.",
      "El servidor (hosting de Gurtam o el del proveedor local).",
      "Que el nombre de cada unidad incluya la placa, para asignarlas solas.",
    ] },
  { id: "generic", name: "Otro proveedor (webhook genérico)", region: "GLOBAL", provider: "GENERIC_WEBHOOK",
    summary: "Cualquier GPS que pueda enviar las posiciones a una URL.", askFor: WEBHOOK_ASK },
];

/** Busca por nombre, sin tildes ni mayúsculas. */
export function searchVendors(query: string, vendors: GpsVendor[] = GPS_VENDORS): GpsVendor[] {
  const needle = fold(query.trim());
  if (!needle) return vendors;
  return vendors.filter((vendor) => fold(vendor.name).includes(needle) || fold(vendor.summary).includes(needle));
}

/** «Hunter Perú» → «HP»: el avatar neutro, sin logotipos. */
export function vendorInitials(name: string): string {
  return name.replace(/\(.*?\)/g, "").split(/[\s-]+/).filter(Boolean).slice(0, 2)
    .map((word) => word[0]!.toUpperCase()).join("");
}

/** El proveedor del catálogo cuyo nombre encabeza el nombre de la conexión, si lo hay. */
export function vendorOfConnection(displayName: string): GpsVendor | null {
  const name = fold(displayName);
  return GPS_VENDORS.find((vendor) => vendor.id !== "generic" && name.startsWith(fold(vendor.name.replace(/\s*\(.*\)$/, "")))) ?? null;
}

function fold(value: string): string {
  return value.normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase();
}
