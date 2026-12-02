import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import {
  Alert, Box, Button, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Typography,
} from "@mui/material";
import { LocalShippingRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  assignCollectionTask, fetchCollectionTaskCandidates, type CollectionTask,
} from "../../shared/api/collectionTasksApi";
import { FormDrawer, LoadingState, dataTableSx } from "../../shared/ui/components";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDate } from "../../lib/locale";

interface Props {
  companyId: string;
  task: CollectionTask;
  onClose: () => void;
  onAssigned: (task: CollectionTask) => void;
}

/**
 * «Asignar al viaje» (V98): los viajes pendientes con una parada en el destino de la tarea, para que la
 * oficina elija en cuál la cobra el conductor. El servidor ofrece los candidatos y valida la elección.
 */
export function CollectionTaskAssignDrawer({ companyId, task, onClose, onAssigned }: Props) {
  const [error, setError] = useState<string | null>(null);
  const [busyTrip, setBusyTrip] = useState<string | null>(null);
  const candidatesQuery = useQuery({
    queryKey: ["collection-task-candidates", companyId, task.id],
    queryFn: ({ signal }) => fetchCollectionTaskCandidates(companyId, task.id, signal),
  });

  async function assign(tripId: string) {
    setError(null);
    setBusyTrip(tripId);
    try {
      onAssigned(await assignCollectionTask(companyId, task.id, tripId, task.version));
    } catch (failure) {
      setError(describeApiError(failure as ApiError));
    } finally {
      setBusyTrip(null);
    }
  }

  const candidates = candidatesQuery.data ?? [];
  return (
    <FormDrawer
      open onClose={onClose} size="md" icon={<LocalShippingRounded />}
      title={t("Asignar al viaje")}
      subtitle={`${enumLabel("collectionDocumentType", task.documentType)} ${task.documentNumber} · ${task.destinationName ?? task.customerName}`}
      footer={<Button onClick={onClose}>{t("Cerrar")}</Button>}
    >
      <Box sx={{ display: "grid", gap: 2 }}>
        <Typography variant="body2" color="text.secondary">
          {t("Los viajes que aún no salen y pasan por el destino de la tarea. El conductor la verá en esa parada.")}
        </Typography>
        {error && <Alert severity="error">{error}</Alert>}
        {candidatesQuery.isPending ? <LoadingState minHeight={80} /> : candidatesQuery.isError ? (
          <Alert severity="error">{describeApiError(candidatesQuery.error as ApiError)}</Alert>
        ) : candidates.length === 0 ? (
          <Alert severity="info">{t("Ningún viaje pendiente pasa por este destino.")}</Alert>
        ) : (
          <TableContainer>
            <Table size="small" sx={dataTableSx} aria-label={t("Viajes candidatos")}>
              <TableHead>
                <TableRow>
                  <TableCell>{t("Viaje")}</TableCell>
                  <TableCell>{t("Fecha")}</TableCell>
                  <TableCell>{t("Parada")}</TableCell>
                  <TableCell>{t("Conductor")}</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {candidates.map((candidate) => {
                  const current = candidate.tripId === task.tripId;
                  return (
                    <TableRow key={`${candidate.tripId}|${candidate.stopId}`} selected={current}>
                      <TableCell sx={{ fontWeight: 600 }}>
                        {candidate.shipmentNumber}
                        <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                          {[candidate.tripNumber, enumLabel("tripStatus", candidate.status)].filter(Boolean).join(" · ")}
                        </Typography>
                      </TableCell>
                      <TableCell>{fmtDate(candidate.planningDate)}</TableCell>
                      <TableCell>{candidate.stopSequence ?? "—"}</TableCell>
                      <TableCell>
                        {candidate.driverName ?? "—"}
                        <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                          {candidate.carrierName ?? t("Flota propia")}
                        </Typography>
                      </TableCell>
                      <TableCell align="right">
                        {current ? (
                          <Typography variant="caption" color="text.secondary">{t("Asignada aquí")}</Typography>
                        ) : (
                          <Button size="small" variant="outlined" disabled={busyTrip !== null}
                            aria-label={t("Asignar al viaje {{trip}}", { trip: candidate.shipmentNumber })}
                            onClick={() => void assign(candidate.tripId)}>
                            {t("Asignar")}
                          </Button>
                        )}
                      </TableCell>
                    </TableRow>
                  );
                })}
              </TableBody>
            </Table>
          </TableContainer>
        )}
      </Box>
    </FormDrawer>
  );
}
