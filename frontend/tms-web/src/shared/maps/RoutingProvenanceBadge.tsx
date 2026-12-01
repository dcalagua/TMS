import { Chip, Tooltip } from "@mui/material";
import { AddRoadRounded, StraightenRounded } from "@mui/icons-material";
import { t } from "../../lib/i18n";

/**
 * «Distancia por carretera» o «Estimación en línea recta» (ADR-010 y su adenda).
 *
 * La procedencia que el backend ya lleva en cada cifra (`RoutingSource`: PROVIDER o FALLBACK, que
 * aquí llega como `estimated`) dicha en palabras. Una sola pieza para el recorrido del viaje, la
 * planificación y cualquier pantalla que enseñe kilómetros: lo que no puede pasar es que una
 * estimación se vea igual que una medición en una pantalla y distinta en otra.
 *
 * `estimated` basta con que un tramo lo sea: un total que suma una línea recta es una estimación.
 */
export function RoutingProvenanceBadge({ estimated, provider }: { estimated: boolean; provider?: string | null }) {
  if (estimated) {
    return (
      <Tooltip title={t("Sin proveedor de rutas disponible: las distancias se estiman en línea recta a partir de las coordenadas (×1,3).")}>
        <Chip
          size="small" color="warning" variant="outlined" icon={<StraightenRounded />}
          label={t("Estimación en línea recta")} sx={{ fontWeight: 700 }}
        />
      </Tooltip>
    );
  }
  return (
    <Tooltip title={t("Distancias medidas sobre la red de carreteras ({{provider}}).", { provider: provider ?? "-" })}>
      <Chip
        size="small" color="success" variant="outlined" icon={<AddRoadRounded />}
        label={t("Distancia por carretera")} sx={{ fontWeight: 700 }}
      />
    </Tooltip>
  );
}
