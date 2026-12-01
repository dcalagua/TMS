import { useEffect, useRef, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import L from "leaflet";
import {
  Alert, Box, Button, Drawer, IconButton, MenuItem, Paper, Table, TableBody, TableCell, TableHead, TableRow, TextField,
  Typography, useTheme,
} from "@mui/material";
import { CheckRounded, CloseRounded, EditLocationAltRounded } from "@mui/icons-material";
import {
  fetchLocationProposals, reviewLocationProposal, type LocationProposal, type LocationProposalStatus,
} from "../../shared/api/driverAppApi";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { useCompany } from "../../shared/company/CompanyContext";
import { EmptyState, ErrorState, LoadingState, PageHeader, StatusChip } from "../../shared/ui/components";
import { pinIcon, tileLayer } from "../../shared/maps/leafletMap";
import { t } from "../../lib/i18n";
import { fmtDateTime, fmtNumber } from "../../lib/locale";
import { notifyError, notifySuccess, promptDialog } from "../../lib/ui";

const STATUS_LABEL: Record<LocationProposalStatus, string> = {
  PENDING: "Pendiente", APPROVED: "Aprobada", REJECTED: "Rechazada",
};
const STATUS_TONE: Record<LocationProposalStatus, "inProgress" | "done" | "neutral"> = {
  PENDING: "inProgress", APPROVED: "done", REJECTED: "neutral",
};

/**
 * «Ubicaciones propuestas por conductores» (V82): lo que los transportistas enviaron con
 * «Corregir ubicación del cliente». Nada cambia hasta que alguien con `masterdata.location:manage`
 * lo aprueba, comparando en el mapa dónde estaba la ubicación y dónde dice el conductor.
 */
export function LocationProposalsPage() {
  const { selected, hasPermission } = useCompany();
  const companyId = selected?.id ?? "";
  const canManage = hasPermission("masterdata.location:manage");
  const [status, setStatus] = useState<LocationProposalStatus | "ALL">("PENDING");
  const [open, setOpen] = useState<LocationProposal | null>(null);

  const query = useQuery({
    queryKey: ["location-proposals", companyId, status],
    queryFn: ({ signal }) => fetchLocationProposals(companyId, status === "ALL" ? null : status, signal),
    enabled: companyId !== "",
  });

  return (
    <Box>
      <PageHeader
        title={t("Ubicaciones propuestas por conductores")}
        subtitle={t("Posiciones enviadas desde el portal en la puerta del cliente. Aprobar corrige la ubicación maestra.")}
        onRefresh={() => void query.refetch()}
        refreshing={query.isFetching}
        actions={(
          <TextField select size="small" label={t("Estado")} value={status} sx={{ minWidth: 160 }}
            onChange={(event) => setStatus(event.target.value as LocationProposalStatus | "ALL")}>
            <MenuItem value="PENDING">{t("Pendientes")}</MenuItem>
            <MenuItem value="APPROVED">{t("Aprobadas")}</MenuItem>
            <MenuItem value="REJECTED">{t("Rechazadas")}</MenuItem>
            <MenuItem value="ALL">{t("Todas")}</MenuItem>
          </TextField>
        )}
      />
      {query.isPending ? <LoadingState /> : query.isError ? (
        <ErrorState message={describeApiError(query.error as ApiError)} onRetry={() => void query.refetch()} />
      ) : query.data.length === 0 ? (
        <EmptyState title={t("Sin propuestas")} message={t("Cuando un conductor corrija la ubicación de un cliente, aparecerá aquí.")} />
      ) : (
        <Paper variant="outlined" sx={{ overflowX: "auto" }}>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>{t("Ubicación")}</TableCell>
                <TableCell>{t("Viaje")}</TableCell>
                <TableCell>{t("Conductor")}</TableCell>
                <TableCell align="right">{t("Distancia")}</TableCell>
                <TableCell align="right">{t("Precisión GPS")}</TableCell>
                <TableCell>{t("Enviada")}</TableCell>
                <TableCell>{t("Estado")}</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {query.data.map((proposal) => (
                <TableRow key={proposal.id} hover sx={{ cursor: "pointer" }} onClick={() => setOpen(proposal)}>
                  <TableCell>
                    <Typography variant="body2" sx={{ fontWeight: 700 }}>{proposal.locationName}</Typography>
                    <Typography variant="caption" color="text.secondary">{proposal.locationCode}</Typography>
                  </TableCell>
                  <TableCell>{proposal.shipmentNumber}{proposal.stopSequence !== null ? ` · ${t("Parada {{n}}", { n: proposal.stopSequence })}` : ""}</TableCell>
                  <TableCell>{proposal.proposedByName ?? "—"}</TableCell>
                  <TableCell align="right">{distanceLabel(proposal.distanceFromCurrentM)}</TableCell>
                  <TableCell align="right">{proposal.accuracyM !== null ? `± ${fmtNumber(proposal.accuracyM)} m` : "—"}</TableCell>
                  <TableCell>{fmtDateTime(proposal.createdAt)}</TableCell>
                  <TableCell><StatusChip tone={STATUS_TONE[proposal.status]} label={t(STATUS_LABEL[proposal.status])} /></TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Paper>
      )}
      {open && (
        <ProposalDrawer companyId={companyId} proposal={open} canManage={canManage} onClose={() => setOpen(null)} />
      )}
    </Box>
  );
}

function distanceLabel(metres: number | null): string {
  if (metres === null) return t("Sin ubicación previa");
  return metres >= 1000 ? `${fmtNumber(metres / 1000, { maximumFractionDigits: 1 })} km` : `${fmtNumber(metres)} m`;
}

function ProposalDrawer({ companyId, proposal, canManage, onClose }: {
  companyId: string;
  proposal: LocationProposal;
  canManage: boolean;
  onClose: () => void;
}) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);

  async function decide(decision: "approve" | "reject") {
    const note = await promptDialog({
      title: decision === "approve" ? t("¿Aplicar la ubicación propuesta?") : t("¿Rechazar la propuesta?"),
      text: decision === "approve"
        ? t("La ubicación {{name}} pasará a las coordenadas del conductor. Las próximas rutas y ETAs la usarán.", { name: proposal.locationName })
        : t("La ubicación se queda como está."),
      inputLabel: t("Nota (opcional)"),
      confirmLabel: decision === "approve" ? t("Aprobar") : t("Rechazar"),
      dangerous: decision === "reject",
      maxLength: 500,
    });
    if (note === null) return;
    setBusy(true);
    try {
      await reviewLocationProposal(companyId, proposal.id, decision, note === "" ? null : note);
      notifySuccess(decision === "approve" ? t("Ubicación corregida") : t("Propuesta rechazada"));
      void queryClient.invalidateQueries({ queryKey: ["location-proposals", companyId] });
      onClose();
    } catch (failure) {
      notifyError(describeApiError(failure as ApiError));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Drawer anchor="right" open onClose={onClose} slotProps={{ paper: { sx: { width: 560, maxWidth: "100%" } } }}>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1, px: 2, py: 1.5, borderBottom: "1px solid", borderColor: "divider" }}>
        <EditLocationAltRounded color="primary" />
        <Box sx={{ flex: 1, minWidth: 0 }}>
          <Typography component="h2" variant="h6" sx={{ fontWeight: 800, lineHeight: 1.2 }}>{proposal.locationName}</Typography>
          <Typography variant="caption" color="text.secondary">{[proposal.locationCode, proposal.locationAddress].filter(Boolean).join(" · ")}</Typography>
        </Box>
        <IconButton aria-label={t("Cerrar")} onClick={onClose}><CloseRounded /></IconButton>
      </Box>
      <Box sx={{ p: 2, display: "grid", gap: 1.5 }}>
        <ComparisonMap proposal={proposal} />
        <Typography variant="body2">
          <b>{t("Actual")}:</b>{" "}
          {proposal.currentLatitude !== null ? `${proposal.currentLatitude}, ${proposal.currentLongitude}` : t("sin coordenadas")}
        </Typography>
        <Typography variant="body2">
          <b>{t("Propuesta")}:</b> {`${proposal.latitude}, ${proposal.longitude}`}
          {proposal.accuracyM !== null && ` (± ${fmtNumber(proposal.accuracyM)} m)`} · {distanceLabel(proposal.distanceFromCurrentM)}
        </Typography>
        <Typography variant="body2" color="text.secondary">
          {[proposal.proposedByName, proposal.shipmentNumber, fmtDateTime(proposal.capturedAt)].filter(Boolean).join(" · ")}
        </Typography>
        {proposal.note && <Alert severity="info">{proposal.note}</Alert>}
        {proposal.accuracyM !== null && proposal.accuracyM > 100 && (
          <Alert severity="warning">{t("La precisión del GPS fue baja: compruébala en el mapa antes de aprobar.")}</Alert>
        )}
        {proposal.status !== "PENDING" ? (
          <Alert severity={proposal.status === "APPROVED" ? "success" : "info"}>
            {t(STATUS_LABEL[proposal.status])} · {[proposal.reviewedByName, proposal.reviewedAt ? fmtDateTime(proposal.reviewedAt) : null, proposal.reviewNote].filter(Boolean).join(" · ")}
          </Alert>
        ) : canManage ? (
          <Box sx={{ display: "flex", gap: 1, justifyContent: "flex-end" }}>
            <Button variant="outlined" color="inherit" disabled={busy} onClick={() => void decide("reject")}>{t("Rechazar")}</Button>
            <Button variant="contained" startIcon={<CheckRounded />} disabled={busy} onClick={() => void decide("approve")}>
              {t("Aprobar y corregir ubicación")}
            </Button>
          </Box>
        ) : (
          <Alert severity="info">{t("Solo quien gestiona ubicaciones puede aprobarla.")}</Alert>
        )}
      </Box>
    </Drawer>
  );
}

/** El mapa de la comparación: la ubicación actual (gris) y la propuesta (color), con su círculo de precisión. */
function ComparisonMap({ proposal }: { proposal: LocationProposal }) {
  const theme = useTheme();
  const node = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!node.current) return;
    const map = L.map(node.current, { zoomControl: true, attributionControl: true });
    tileLayer().addTo(map);
    const proposed = L.latLng(proposal.latitude, proposal.longitude);
    L.marker(proposed, { icon: pinIcon(theme.palette.primary.main), title: t("Propuesta") }).addTo(map);
    if (proposal.accuracyM) L.circle(proposed, { radius: proposal.accuracyM, color: theme.palette.primary.main, weight: 1 }).addTo(map);
    const bounds = L.latLngBounds([proposed]);
    if (proposal.currentLatitude !== null && proposal.currentLongitude !== null) {
      const current = L.latLng(proposal.currentLatitude, proposal.currentLongitude);
      L.marker(current, { icon: pinIcon(theme.palette.grey[600]), title: t("Actual") }).addTo(map);
      L.polyline([current, proposed], { color: theme.palette.grey[600], dashArray: "4 6", weight: 2 }).addTo(map);
      bounds.extend(current);
    }
    map.fitBounds(bounds.pad(0.5), { maxZoom: 17 });
    return () => { map.remove(); };
  }, [proposal, theme]);
  return (
    <Box>
      <Box ref={node} role="img" aria-label={t("Mapa: ubicación actual y propuesta")} sx={{ height: 300, borderRadius: 1, overflow: "hidden" }} />
      <Typography variant="caption" color="text.secondary">
        {t("Gris: ubicación actual · Color: propuesta del conductor")}
      </Typography>
    </Box>
  );
}
