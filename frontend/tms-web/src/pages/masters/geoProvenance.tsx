import { Tooltip } from "@mui/material";
import type { GeoPrecision, GeocodeReason, GeoSource } from "../../shared/api/geocodingApi";
import type { LocationView } from "../../shared/api/locationsApi";
import { StatusChip } from "../../shared/ui/components";
import type { StatusTone } from "../../theme";
import { t } from "../../lib/i18n";

/**
 * Cómo se obtuvieron las coordenadas de una ubicación (migración V79), en palabras de operador.
 *
 * El matiz que importa: un punto geocodificado al nivel del distrito está en algún sitio del
 * distrito, y una ruta optimizada sobre él ordena mal dos paradas de ese distrito. Por eso la
 * precisión va en el propio chip y en ámbar cuando es gruesa, y no escondida en un detalle.
 */

export function precisionLabel(precision: GeoPrecision): string {
  switch (precision) {
    case "ADDRESS": return t("Dirección exacta");
    case "STREET": return t("Calle");
    case "LOCALITY": return t("Distrito o localidad");
    case "REGION": return t("Región");
  }
}

export function sourceLabel(source: GeoSource): string {
  switch (source) {
    case "MANUAL": return t("Manual");
    case "GEOCODED": return t("Geocodificada");
    case "FIELD_CAPTURED": return t("Capturada en campo");
  }
}

export function reasonLabel(reason: GeocodeReason): string {
  switch (reason) {
    case "MATCHED": return t("Ubicada");
    case "PROVIDER_UNAVAILABLE": return t("Servicio de geocodificación no disponible");
    case "NOT_FOUND": return t("Dirección no encontrada");
    case "NO_ADDRESS": return t("Sin dirección para buscar");
    case "LOW_PRECISION": return t("Solo se encontró el distrito o la ciudad");
    case "MULTIPLE_MATCHES": return t("Varias ubicaciones posibles");
  }
}

/** Una precisión con la que se puede secuenciar una ruta: la calle o mejor. */
export function isRoutablePrecision(precision: GeoPrecision | null | undefined): boolean {
  return precision === "ADDRESS" || precision === "STREET";
}

type GeoFields = Pick<LocationView, "latitude" | "longitude" | "geoSource" | "geoPrecision">;

/** Etiqueta, tono y explicación de un punto - lo que pintan la tabla y el formulario. */
export function describeGeo(location: GeoFields): { label: string; tone: StatusTone; help: string } {
  if (location.latitude === null || location.longitude === null) {
    return {
      label: t("Sin coordenadas"),
      tone: "overdue",
      help: t("Esta ubicación no tiene coordenadas: no se puede medir ni planificar por distancia."),
    };
  }
  switch (location.geoSource) {
    case "GEOCODED": {
      const precision = location.geoPrecision ?? "LOCALITY";
      return {
        label: `${t("Geocodificada")} · ${precisionLabel(precision)}`,
        tone: isRoutablePrecision(precision) ? "done" : "inProgress",
        help: t("Las coordenadas se obtuvieron de la dirección ({{precision}}).", {
          precision: precisionLabel(precision).toLowerCase(),
        }),
      };
    }
    case "FIELD_CAPTURED":
      return { label: t("Capturada en campo"), tone: "done", help: t("Las coordenadas se tomaron en el lugar.") };
    case "MANUAL":
      return { label: t("Manual"), tone: "open", help: t("Las coordenadas se escribieron o se marcaron a mano.") };
    default:
      return {
        label: t("Origen no registrado"),
        tone: "neutral",
        help: t("Ubicación anterior al registro del origen de las coordenadas."),
      };
  }
}

export function GeoSourceBadge({ location }: { location: GeoFields }) {
  const { label, tone, help } = describeGeo(location);
  return (
    <Tooltip title={help}>
      <span><StatusChip label={label} tone={tone} /></span>
    </Tooltip>
  );
}
