import type { PortalStop } from "../../shared/api/portalApi";

/**
 * El buscador del conductor: encontrar la parada por el cliente, el pedido o la guía, escribiendo o
 * escaneando la etiqueta. Todo se resuelve en el teléfono con el viaje que ya tiene (también sin
 * señal): ninguna búsqueda va al servidor.
 */

/** Minúsculas y sin tildes: «Bodega San Martín» se encuentra escribiendo «san martin». */
export function foldText(value: string): string {
  return value.normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase();
}

/**
 * La identidad de un código, tolerante a cómo viene impreso: sin espacios, en mayúsculas y con los
 * ceros a la izquierda de cada tramo numérico quitados. «T001-00004587», «t001 4587» y «T001-4587»
 * son la misma guía; «VN-00000343» y «VN343»... no: sin separador no se sabe dónde empieza el número,
 * por eso la forma compacta (sin separadores) se compara aparte.
 */
export function codeKeys(value: string): string[] {
  const upper = value.trim().toUpperCase();
  const segments = upper.split(/[^A-Z0-9]+/).filter(Boolean);
  if (segments.length === 0) return [];
  const loose = segments.map((segment) => (/^\d+$/.test(segment) ? String(Number(segment)) : segment)).join("-");
  const compact = segments.join("");
  return loose === compact ? [compact] : [loose, compact];
}

export function sameCode(a: string, b: string): boolean {
  const left = codeKeys(a);
  if (left.length === 0) return false;
  const right = new Set(codeKeys(b));
  return left.some((key) => right.has(key));
}

/** Lo que se puede buscar de una parada, ya plegado. */
export function stopSearchText(stop: PortalStop): string {
  const parts: (string | null | undefined)[] = [stop.destinationName, stop.contactName, stop.address];
  for (const order of stop.orders ?? []) parts.push(order.orderNumber, order.customerName);
  for (const doc of stop.documents) {
    parts.push(doc.documentNumber, doc.customerName, doc.fiscal?.authorizationNumber, ...doc.orderNumbers);
  }
  return foldText(parts.filter(Boolean).join(" · "));
}

/** Las paradas que contienen todas las palabras buscadas, o un código que coincide. */
export function filterStops<S extends PortalStop>(stops: S[], query: string): S[] {
  const trimmed = query.trim();
  if (trimmed === "") return stops;
  const byCode = stops.filter((stop) => findInStop(stop, trimmed) !== null);
  if (byCode.length > 0) return byCode;
  const words = foldText(trimmed).split(/\s+/).filter(Boolean);
  return stops.filter((stop) => {
    const text = stopSearchText(stop);
    return words.every((word) => text.includes(word));
  });
}

export interface CodeMatch {
  kind: "order" | "document";
  /** El código tal como lo tiene TMS, para decirle al conductor qué encontró. */
  code: string;
}

function findInStop(stop: PortalStop, code: string): CodeMatch | null {
  for (const order of stop.orders ?? []) {
    if (sameCode(code, order.orderNumber)) return { kind: "order", code: order.orderNumber };
  }
  for (const doc of stop.documents) {
    if (sameCode(code, doc.documentNumber)) return { kind: "document", code: doc.documentNumber };
    if (doc.fiscal?.authorizationNumber && sameCode(code, doc.fiscal.authorizationNumber)) {
      return { kind: "document", code: doc.documentNumber };
    }
    const order = doc.orderNumbers.find((number) => sameCode(code, number));
    if (order) return { kind: "order", code: order };
  }
  return null;
}

/**
 * Los candidatos que trae un código leído. Una etiqueta puede traer más que el código: un QR con una
 * URL, «PEDIDO: VN-00000343», o pedido y guía juntos. Se prueba el texto entero y después cada trozo
 * con forma de código.
 */
export function scannedCandidates(raw: string): string[] {
  const text = raw.trim();
  if (text === "") return [];
  const pieces = text.toUpperCase().match(/[A-Z0-9]+(?:[-/][A-Z0-9]+)*/g) ?? [];
  const unique = new Set([text, ...pieces.filter((piece) => /\d/.test(piece) && piece.length >= 4)]);
  return [...unique];
}

export interface StopHit<S extends PortalStop> {
  stop: S;
  match: CodeMatch;
  /** El candidato que coincidió: es lo que se pone en el buscador. */
  query: string;
}

/** La parada de un código escaneado o escrito, o null si el viaje no lo lleva. */
export function findStopByCode<S extends PortalStop>(stops: S[], raw: string): StopHit<S> | null {
  for (const candidate of scannedCandidates(raw)) {
    for (const stop of stops) {
      const match = findInStop(stop, candidate);
      if (match) return { stop, match, query: match.code };
    }
  }
  return null;
}

/** Un viaje por lo que dice su tarjeta: número de envío, placa, conductor u origen. */
export function tripMatches(
  trip: { shipmentNumber: string; vehicleLicensePlate: string | null; driverName: string | null; originName: string | null },
  query: string,
): boolean {
  const trimmed = query.trim();
  if (trimmed === "") return true;
  if (scannedCandidates(trimmed).some((candidate) => sameCode(candidate, trip.shipmentNumber))) return true;
  const text = foldText([trip.shipmentNumber, trip.vehicleLicensePlate, trip.driverName, trip.originName].filter(Boolean).join(" · "));
  return foldText(trimmed).split(/\s+/).filter(Boolean).every((word) => text.includes(word));
}
