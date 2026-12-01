import type { ControlTowerAdvisoryView } from "../../shared/api/controlTowerApi";
import { ENUM_LABELS } from "../../lib/enums";
import { t } from "../../lib/i18n";

/**
 * Qué dice y adónde lleva cada aviso de la torre. Fuera del componente para probarlo sin montar
 * el panel, y porque el catálogo crece en el servidor más rápido que esta pantalla.
 */

/** La etiqueta de un tipo conocido, o una genérica para uno que esta versión no conoce: el panel
 * sigue enseñando el `detail` del servidor, que es lo que de verdad explica el aviso. */
export function advisoryLabel(type: string): string {
  const known = (ENUM_LABELS.advisoryType as Record<string, string>)[type];
  return known === undefined ? t("Aviso de la operación") : t(known);
}

/**
 * La explicación del aviso en castellano. El `detail` del servidor está redactado en inglés para los
 * registros; la pantalla dice lo mismo en el idioma de quien la usa. Un tipo que esta versión no
 * conoce sigue mostrando el `detail` tal cual.
 */
export function advisoryExplanation(advisory: Pick<ControlTowerAdvisoryView, "type" | "detail">): string {
  const detail = advisory.detail ?? "";
  switch (advisory.type) {
    case "STOP_ETA_MISSES_WINDOW": {
      const where = /^The estimated arrival at (.+?) falls outside/.exec(detail)?.[1];
      return where && where !== "a stop"
        ? t("La llegada estimada a {{where}} queda fuera de su ventana horaria. Nadie va tarde todavía: es una estimación y aún hay tiempo para actuar.", { where })
        : t("La llegada estimada a una parada queda fuera de su ventana horaria. Nadie va tarde todavía: es una estimación y aún hay tiempo para actuar.");
    }
    case "ORDER_HOLD_ON_COMMITTED_TRIP": {
      const order = /^Order (\S+) is on hold/.exec(detail)?.[1];
      return t("El pedido {{order}} quedó retenido después de planificarse. La retención no lo saca del envío: libere la retención o cancele y vuelva a planificar el envío.", { order: order ?? "" });
    }
    default:
      return detail;
  }
}

export function isKnownAdvisory(type: string): boolean {
  return type in ENUM_LABELS.advisoryType;
}

/**
 * Adónde se va a actuar. Una discrepancia de liquidación se resuelve en Liquidaciones; el resto,
 * en el envío. Un despacho de almacén sin envío asociado no tiene envío al que ir, así que la
 * fila no es un enlace (la integración que lo mandó se revisa en Integraciones).
 */
export function advisoryLink(advisory: Pick<ControlTowerAdvisoryView, "type" | "tripId" | "sourceId">): string | null {
  if (advisory.type === "SETTLEMENT_DISCREPANCY_OPEN" && advisory.sourceId) {
    return `/settlement?discrepancy=${advisory.sourceId}`;
  }
  return advisory.tripId ? `/trips/${advisory.tripId}` : null;
}

/** Una clave estable aunque falte `sourceId` (AWAITING_WAREHOUSE_DISPATCH) o `tripId`. */
export function advisoryKey(advisory: ControlTowerAdvisoryView, index: number): string {
  return `${advisory.type}-${advisory.sourceId ?? advisory.tripId ?? advisory.shipmentNumber ?? index}`;
}
