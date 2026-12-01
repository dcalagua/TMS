import { useQuery } from "@tanstack/react-query";
import { Alert, Box, Typography } from "@mui/material";
import { ReportProblemRounded } from "@mui/icons-material";
import type { IncidentRow } from "../../shared/api/claimsApi";
import { fetchTrip } from "../../shared/api/planningApi";
import { FormDrawer, KeyFacts, StatusChip } from "../../shared/ui/components";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { ageLabel } from "./claimUi";
import { IncidentPlaybook } from "./IncidentPlaybook";

/**
 * Una incidencia del Centro de incidencias, abierta ahí mismo: el operador no pierde la lista que
 * estaba trabajando. Trae el viaje para mostrar quién lo lleva y para habilitar las acciones que
 * dependen de él (mapa, chat, reoptimizar); el espacio completo del viaje queda a un enlace.
 */
export function IncidentDrawer({
  companyId, row, canResolve, canClaim, canChat, canReoptimize, canApplyReoptimization, busy, onResolve, onClose, onChanged,
}: {
  companyId: string;
  row: IncidentRow | null;
  canResolve: boolean;
  canClaim: boolean;
  canChat: boolean;
  canReoptimize: boolean;
  canApplyReoptimization: boolean;
  busy: boolean;
  onResolve: (row: IncidentRow) => void;
  onClose: () => void;
  onChanged: () => void;
}) {
  const tripQuery = useQuery({
    queryKey: ["trip", companyId, row?.tripId],
    queryFn: ({ signal }) => fetchTrip(companyId, row?.tripId ?? "", signal),
    enabled: row !== null && companyId !== "",
  });
  const detail = tripQuery.data;
  const exception = detail?.exceptions.find((item) => item.id === row?.id) ?? null;
  const trip = detail?.trip ?? null;
  const typeLabel = row ? enumLabel("tripExceptionType", row.type) : "";

  return (
    <FormDrawer
      open={row !== null}
      onClose={onClose}
      title={typeLabel || t("Incidencia")}
      subtitle={row?.shipmentNumber ? `${t("Envío")} ${row.shipmentNumber}` : undefined}
      icon={<ReportProblemRounded />}
      titleAdornment={row && (
        <StatusChip label={enumLabel("tripExceptionStatus", row.status)} tone={row.open ? "overdue" : "done"} />
      )}
      size="md"
    >
      {row && (
        <Box sx={{ display: "grid", gap: 2 }}>
          <KeyFacts columns={2} items={[
            { label: t("Desde"), value: fmtDateTime(row.occurredAt) },
            { label: t("Antigüedad"), value: ageLabel(row.ageDays) },
            { label: t("Transportista"), value: trip?.carrierName ?? row.carrierName ?? t("Flota propia") },
            { label: t("Placa"), value: trip?.vehicleLicensePlate ?? "—" },
            { label: t("Conductor"), value: trip?.driverName ?? "—" },
            {
              label: t("Parada"),
              value: exception?.stopSequence != null
                ? `${exception.stopSequence}. ${exception.stopDestinationName ?? ""}`
                : t("Todo el viaje"),
            },
            { label: t("Estado del viaje"), value: trip ? enumLabel("tripStatus", trip.status) : "—" },
            ...(row.claims.length > 0 ? [{ label: t("Reclamos"), value: row.claims.join(", ") }] : []),
          ]} />

          {(exception?.notes ?? row.summary) && (
            <Box>
              <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 700 }}>{t("Lo que reportaron")}</Typography>
              <Typography variant="body2" sx={{ mt: 0.25 }}>{exception?.notes ?? row.summary}</Typography>
            </Box>
          )}
          {exception?.resolutionNotes && (
            <Alert severity="success" sx={{ borderRadius: 2 }}>{exception.resolutionNotes}</Alert>
          )}
          {tripQuery.isError && (
            <Alert severity="warning" sx={{ borderRadius: 2 }}>
              {t("No se pudo cargar el viaje: algunas acciones no están disponibles.")}
            </Alert>
          )}

          <IncidentPlaybook
            companyId={companyId}
            exceptionId={row.id}
            exceptionType={row.type}
            open={row.open}
            trip={detail ?? null}
            canResolve={canResolve}
            canClaim={canClaim}
            canChat={canChat}
            canReoptimize={canReoptimize}
            canApplyReoptimization={canApplyReoptimization}
            busy={busy}
            onResolve={() => onResolve(row)}
            onChanged={() => { void tripQuery.refetch(); onChanged(); }}
            showTripLink
          />
        </Box>
      )}
    </FormDrawer>
  );
}
