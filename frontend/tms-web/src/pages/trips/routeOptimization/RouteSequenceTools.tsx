import { useState } from "react";
import { Box, Button } from "@mui/material";
import { AutoAwesomeRounded, EditRoadRounded } from "@mui/icons-material";
import type { TripDetailView, TripStatus, TripStopView } from "../../../shared/api/planningApi";
import { t } from "../../../lib/i18n";
import { RouteOptimizationDrawer } from "./RouteOptimizationDrawer";
import { ManualRouteEditorDrawer } from "./ManualRouteEditorDrawer";

/** Antes de que el vehículo salga: lo mismo que decide el backend (`RESEQUENCEABLE`). */
const RESEQUENCEABLE: TripStatus[] = ["DRAFT", "CONFIRMED", "READY_FOR_DISPATCH"];

export interface RouteSequenceToolsProps {
  companyId: string;
  tripId: string;
  status: TripStatus;
  stops: TripStopView[];
  /** `planning.trip:manage`. Sin ella se puede mirar la propuesta, no aplicarla. */
  canManage: boolean;
  onChanged: (detail: TripDetailView) => void;
  size?: "small" | "medium";
}

/**
 * Los dos botones de secuencia de un viaje (ADR-031) y sus drawers: «Optimizar secuencia» y
 * «Editar ruta». Se ponen igual en el espacio de trabajo del viaje y en el tablero de planificación,
 * así que viven juntos aquí y cada pantalla solo dice qué hacer con el viaje que vuelve.
 *
 * Desaparecen cuando el vehículo ya salió o el viaje tiene menos de dos paradas: no hay nada que
 * ordenar, y ofrecerlo para rechazarlo después sería ruido.
 */
export function RouteSequenceTools({ companyId, tripId, status, stops, canManage, onChanged, size = "small" }: RouteSequenceToolsProps) {
  const [open, setOpen] = useState<"optimize" | "edit" | null>(null);
  if (!RESEQUENCEABLE.includes(status) || stops.length < 2) return null;

  return (
    <>
      <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap" }}>
        <Button size={size} variant="contained" startIcon={<AutoAwesomeRounded />} onClick={() => setOpen("optimize")}>
          {t("Optimizar secuencia")}
        </Button>
        {canManage && (
          <Button size={size} variant="outlined" startIcon={<EditRoadRounded />} onClick={() => setOpen("edit")}>
            {t("Editar ruta")}
          </Button>
        )}
      </Box>
      {open === "optimize" && (
        <RouteOptimizationDrawer companyId={companyId} tripId={tripId} canApply={canManage}
          onClose={() => setOpen(null)} onApplied={onChanged} />
      )}
      {open === "edit" && (
        <ManualRouteEditorDrawer companyId={companyId} tripId={tripId} stops={stops} canSave={canManage}
          onClose={() => setOpen(null)} onSaved={onChanged} />
      )}
    </>
  );
}
