import { useState, type ReactNode } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, Box, Button, Typography } from "@mui/material";
import { SwapVertRounded } from "@mui/icons-material";
import {
  approveStopSequenceProposal, fetchStopSequenceProposals, rejectStopSequenceProposal, stopSequenceProposalsKey,
  type StopSequenceProposal, type StopSequenceProposalStatus,
} from "../../shared/api/driverRouteApi";
import { describeApiError } from "../../shared/api/problemMessages";
import { StatusChip } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDateTime, fmtKm } from "../../lib/locale";
import { confirmDialog, notifyError, notifySuccess, promptDialog } from "../../lib/ui";
import type { StatusTone } from "../../theme";
import { R } from "../../theme";
import { WorkspaceCard } from "./WorkspaceCard";

const STATUS_LABEL: Record<StopSequenceProposalStatus, string> = {
  PENDING: "Pendiente",
  APPROVED: "Aprobada",
  REJECTED: "Rechazada",
  SUPERSEDED: "Reemplazada",
};

const STATUS_TONE: Record<StopSequenceProposalStatus, StatusTone> = {
  PENDING: "inProgress",
  APPROVED: "done",
  REJECTED: "overdue",
  SUPERSEDED: "neutral",
};

/**
 * El orden de las paradas que eligió o propuso el conductor (ADR-045): «Orden cambiado por el conductor»
 * cuando el orden vigente es suyo, y sus propuestas - en una empresa que pide aprobación - con «Aprobar»
 * (se vuelve a validar y se aplica al momento) y «Rechazar» (con un motivo que el conductor lee en el chat).
 * Sin nada de eso, la tarjeta no aparece.
 */
export function DriverStopOrderCard({ companyId, tripId, tripVersion, canManage, onChanged }: {
  companyId: string;
  tripId: string;
  tripVersion: number;
  /** `planning.trip:manage`. */
  canManage: boolean;
  /** El orden del viaje cambió: la pantalla recarga el viaje. */
  onChanged: () => void;
}) {
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: stopSequenceProposalsKey(companyId, tripId),
    queryFn: ({ signal }) => fetchStopSequenceProposals(companyId, tripId, signal),
    enabled: companyId !== "" && tripId !== "",
    refetchInterval: 60_000,
  });
  const [busy, setBusy] = useState(false);
  const view = query.data;
  if (!view) return null;
  const byDriver = view.sequenceSource === "DRIVER";
  if (!byDriver && view.proposals.length === 0) return null;
  const pending = view.proposals.filter((proposal) => proposal.status === "PENDING");
  const history = view.proposals.filter((proposal) => proposal.status !== "PENDING").slice(0, 3);

  async function approve(proposal: StopSequenceProposal) {
    const confirmed = await confirmDialog({
      title: t("¿Aprobar el orden del conductor?"),
      text: t("Las paradas pendientes quedarán en el orden que propuso {{who}} y se recalculan las llegadas. El conductor lo verá en el chat.",
        { who: proposal.proposedByName ?? t("el conductor") }),
      confirmLabel: t("Aprobar"),
    });
    if (!confirmed) return;
    setBusy(true);
    try {
      const next = await approveStopSequenceProposal(companyId, tripId, proposal.id, tripVersion);
      queryClient.setQueryData(stopSequenceProposalsKey(companyId, tripId), next);
      notifySuccess(t("Orden aprobado"), t("El viaje ya sigue el orden del conductor."));
      onChanged();
    } catch (error) {
      notifyError(t("No se pudo aprobar el orden"), describeApiError(error));
      void query.refetch();
      onChanged();
    } finally {
      setBusy(false);
    }
  }

  async function reject(proposal: StopSequenceProposal) {
    const reason = await promptDialog({
      title: t("Rechazar el orden del conductor"),
      text: t("El conductor leerá el motivo en el chat y seguirá el orden actual."),
      inputLabel: t("Motivo"),
      required: true,
      maxLength: 500,
      confirmLabel: t("Rechazar"),
      dangerous: true,
    });
    if (reason === null) return;
    setBusy(true);
    try {
      const next = await rejectStopSequenceProposal(companyId, tripId, proposal.id, reason);
      queryClient.setQueryData(stopSequenceProposalsKey(companyId, tripId), next);
      notifySuccess(t("Propuesta rechazada"));
    } catch (error) {
      notifyError(t("No se pudo rechazar la propuesta"), describeApiError(error));
      void query.refetch();
    } finally {
      setBusy(false);
    }
  }

  return (
    <WorkspaceCard icon={<SwapVertRounded />} title={t("Orden del conductor")}>
      <Box sx={{ display: "grid", gap: 1.25 }}>
        {byDriver && (
          <Alert severity="info" role="status">
            {t("Orden cambiado por el conductor")}
            {view.sequenceChangedAt && ` · ${fmtDateTime(view.sequenceChangedAt)}`}
            {view.sequenceBaselineKm != null && view.sequenceResultKm != null
              && ` · ${fmtKm(view.sequenceBaselineKm)} → ${fmtKm(view.sequenceResultKm)}`}
          </Alert>
        )}
        {pending.map((proposal) => (
          <ProposalBlock key={proposal.id} proposal={proposal}>
            {!proposal.applicable && (
              <Alert severity="warning">
                {t("Ya no se puede aplicar: el viaje cambió desde la propuesta (una parada se atendió o el viaje ya no está en ruta).")}
              </Alert>
            )}
            {canManage && (
              <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap" }}>
                <Button variant="contained" size="small" disabled={busy || !proposal.applicable}
                  onClick={() => void approve(proposal)}>
                  {t("Aprobar")}
                </Button>
                <Button variant="outlined" color="error" size="small" disabled={busy}
                  onClick={() => void reject(proposal)}>
                  {t("Rechazar")}
                </Button>
              </Box>
            )}
          </ProposalBlock>
        ))}
        {history.length > 0 && (
          <Box sx={{ display: "grid", gap: 0.75 }}>
            <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 700 }}>{t("Propuestas anteriores")}</Typography>
            {history.map((proposal) => (
              <Box key={proposal.id} sx={{ display: "flex", gap: 1, alignItems: "center", flexWrap: "wrap" }}>
                <StatusChip tone={STATUS_TONE[proposal.status]} label={t(STATUS_LABEL[proposal.status])} />
                <Typography variant="body2" color="text.secondary">
                  {fmtDateTime(proposal.createdAt)}
                  {proposal.decidedByName && ` · ${proposal.decidedByName}`}
                  {proposal.decisionReason && ` · ${proposal.decisionReason}`}
                </Typography>
              </Box>
            ))}
          </Box>
        )}
      </Box>
    </WorkspaceCard>
  );
}

function ProposalBlock({ proposal, children }: { proposal: StopSequenceProposal; children: ReactNode }) {
  return (
    <Box role="group" aria-label={t("Propuesta del conductor")}
      sx={{ display: "grid", gap: 0.75, p: 1.25, borderRadius: `${R.md}px`, border: "1px solid", borderColor: "divider" }}>
      <Box sx={{ display: "flex", gap: 1, alignItems: "center", flexWrap: "wrap" }}>
        <StatusChip tone={STATUS_TONE[proposal.status]} label={t(STATUS_LABEL[proposal.status])} />
        <Typography variant="body2" sx={{ fontWeight: 700 }}>
          {t("{{who}} propone un nuevo orden", { who: proposal.proposedByName ?? t("El conductor") })}
        </Typography>
        <Typography variant="body2" color="text.secondary">{fmtDateTime(proposal.createdAt)}</Typography>
      </Box>
      <Box component="ol" sx={{ m: 0, pl: 3 }}>
        {proposal.stops.map((stop) => (
          <li key={stop.stopId} value={stop.sequence}>
            <Typography variant="body2">{stop.locationName ?? t("Parada")}</Typography>
          </li>
        ))}
      </Box>
      {proposal.distanceKmBefore != null && proposal.distanceKmAfter != null && (
        <Typography variant="body2" color="text.secondary">
          {t("Pendiente: {{before}} → {{after}}", { before: fmtKm(proposal.distanceKmBefore), after: fmtKm(proposal.distanceKmAfter) })}
          {proposal.windowViolationsBefore != null && proposal.windowViolationsAfter != null
            && ` · ${t("ventanas incumplidas {{before}} → {{after}}", {
              before: proposal.windowViolationsBefore, after: proposal.windowViolationsAfter,
            })}`}
        </Typography>
      )}
      {children}
    </Box>
  );
}
