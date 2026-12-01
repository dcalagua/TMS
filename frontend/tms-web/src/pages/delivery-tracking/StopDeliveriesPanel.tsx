import { useState } from "react";
import { Link } from "react-router-dom";
import { Box, Button, Collapse, Divider, Typography } from "@mui/material";
import {
  ExpandLessRounded, ExpandMoreRounded, PlayCircleRounded, PrintRounded,
} from "@mui/icons-material";
import {
  downloadDeliveryEvidence, type OrderDeliveryView, type TripAssignmentView, type TripStopView,
} from "../../shared/api/planningApi";
import { StatusChip } from "../../shared/ui/components";
import { EvidenceGallery, type EvidenceItem } from "../../shared/ui/EvidenceGallery";
import { DELIVERY_RESULT_TONE, STOP_EXECUTION_TONE } from "../../shared/ui/statusTones";
import { VideoPlayerDialog } from "../../shared/ui/VideoPlayerDialog";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDateTime, fmtQuantity, fmtTime } from "../../lib/locale";

interface StopDeliveriesPanelProps {
  companyId: string;
  tripId: string;
  stop: TripStopView;
  /** Los pedidos que van a este destino. */
  assignments: TripAssignmentView[];
  /** Las entregas registradas en ESTA parada. */
  deliveries: OrderDeliveryView[];
}

/**
 * Una parada del seguimiento de reparto con lo que pasó en la puerta: cada pedido con su resultado,
 * quién recibió, cuándo y desde dónde se registró, las cantidades, lo rechazado, y las fotos, la
 * firma y el video a la vista. Es lo que la oficina pregunta cuando llama el cliente («¿lo
 * entregaron?, ¿quién firmó?»), así que se responde aquí y no obliga a ir al espacio de trabajo.
 *
 * Solo lee. Las evidencias llegan por la API con el token (ADR-006), como en la constancia.
 */
export function StopDeliveriesPanel({ companyId, tripId, stop, assignments, deliveries }: StopDeliveriesPanelProps) {
  const [expanded, setExpanded] = useState(deliveries.length > 0);
  const [watching, setWatching] = useState<{ deliveryId: string; evidenceId: string; name: string } | null>(null);

  // Un pedido con entrega en esta parada se muestra por su entrega; uno asignado sin ella, como pendiente.
  const recordedOrders = new Set(deliveries.map((delivery) => delivery.orderId));
  const pending = assignments.filter((assignment) => !recordedOrders.has(assignment.orderId));

  return (
    <Box>
      <Box
        role="button" tabIndex={0} aria-expanded={expanded}
        onClick={() => setExpanded((open) => !open)}
        onKeyDown={(event) => {
          if (event.key === "Enter" || event.key === " ") { event.preventDefault(); setExpanded((open) => !open); }
        }}
        sx={{
          display: "flex", alignItems: "center", gap: 1, px: 1.25, py: 0.75, flexWrap: "wrap", cursor: "pointer",
          "&:hover": { bgcolor: "action.hover" },
        }}
      >
        <Typography variant="body2" sx={{ fontWeight: 800, width: 22 }}>{stop.sequence}</Typography>
        <Box sx={{ flex: 1, minWidth: 160 }}>
          <Typography variant="body2" sx={{ fontWeight: 700, lineHeight: 1.3 }}>
            {stop.destinationName ?? stop.destinationCode ?? stop.destinationId}
          </Typography>
          <Typography variant="caption" color="text.secondary">
            {stop.actualArrivalAt ? `${t("Llegada")} ${fmtTime(stop.actualArrivalAt)}`
              : stop.etaArrivalAt ? `${t("ETA")} ${fmtTime(stop.etaArrivalAt)}${stop.etaSource === "FALLBACK" ? ` (${t("estimada")})` : ""}`
                : t("Sin estimación")}
            {stop.etaMissesWindow && !stop.actualArrivalAt && ` · ${t("fuera de ventana")}`}
            {` · ${t("{{done}} de {{total}} pedidos registrados", { done: deliveries.length, total: deliveries.length + pending.length })}`}
          </Typography>
        </Box>
        <StatusChip label={enumLabel("stopExecutionStatus", stop.executionStatus)} tone={STOP_EXECUTION_TONE[stop.executionStatus]} />
        {expanded ? <ExpandLessRounded fontSize="small" color="action" /> : <ExpandMoreRounded fontSize="small" color="action" />}
      </Box>

      <Collapse in={expanded} unmountOnExit>
        <Box sx={{ px: 1.25, pb: 1.25, display: "grid", gap: 1 }}>
          {stop.executionNotes && (
            <Typography variant="body2" sx={{ fontStyle: "italic" }} color="text.secondary">
              {t("Nota de la parada")}: {stop.executionNotes}
            </Typography>
          )}

          {deliveries.length > 0 && (
            <Box>
              <Button
                component={Link} to={`/trips/${tripId}/stops/${stop.id}/pod`} target="_blank" rel="noopener"
                size="small" variant="outlined" startIcon={<PrintRounded />}
              >
                {t("Constancia de entrega")}
              </Button>
            </Box>
          )}

          {deliveries.map((delivery) => (
            <DeliveryCard
              key={delivery.id} companyId={companyId} tripId={tripId} delivery={delivery}
              onWatch={(evidenceId, name) => setWatching({ deliveryId: delivery.id, evidenceId, name })}
            />
          ))}

          {pending.map((assignment) => (
            <Box key={assignment.assignmentId} sx={{
              display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap",
              border: "1px dashed", borderColor: "divider", borderRadius: 1.5, px: 1.25, py: 0.75,
            }}>
              <Typography variant="body2" sx={{ fontWeight: 700 }}>{t("Pedido")} {assignment.orderNumber}</Typography>
              <StatusChip label={t("Sin registrar")} tone="neutral" />
              <Typography variant="caption" color="text.secondary">
                {t("El transportista todavía no registró la entrega de este pedido.")}
              </Typography>
            </Box>
          ))}

          {deliveries.length === 0 && pending.length === 0 && (
            <Typography variant="body2" color="text.secondary">{t("Esta parada no tiene pedidos asignados.")}</Typography>
          )}
        </Box>
      </Collapse>

      {watching && (
        <VideoPlayerDialog
          title={t("Video de la entrega")} fallbackName={watching.name} onClose={() => setWatching(null)}
          load={() => downloadDeliveryEvidence(companyId, tripId, watching.deliveryId, watching.evidenceId)}
        />
      )}
    </Box>
  );
}

function DeliveryCard({ companyId, tripId, delivery, onWatch }: {
  companyId: string;
  tripId: string;
  delivery: OrderDeliveryView;
  onWatch: (evidenceId: string, name: string) => void;
}) {
  const pictures: EvidenceItem[] = delivery.evidence
    .filter((evidence) => evidence.evidenceType !== "VIDEO")
    .map((evidence) => ({
      id: evidence.id,
      evidenceType: evidence.evidenceType as EvidenceItem["evidenceType"],
      contentType: evidence.contentType,
      uploadedAt: evidence.uploadedAt,
      fileName: evidence.originalFilename,
    }));
  const videos = delivery.evidence.filter((evidence) => evidence.evidenceType === "VIDEO");
  const refusedLines = (delivery.lines ?? []).filter((line) => line.quantityRefused > 0);
  const quantities = delivery.quantities;

  return (
    <Box sx={{ border: "1px solid", borderColor: "divider", borderRadius: 1.5, px: 1.25, py: 1, display: "grid", gap: 0.75 }}>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap" }}>
        <Typography variant="body2" sx={{ fontWeight: 800 }}>{t("Pedido")} {delivery.orderNumber ?? ""}</Typography>
        <StatusChip label={enumLabel("deliveryResult", delivery.result)} tone={DELIVERY_RESULT_TONE[delivery.result]} />
        <Box sx={{ flex: 1 }} />
        <Typography variant="caption" color="text.secondary">
          {[delivery.deliveredAt ? `${t("Entregado")} ${fmtDateTime(delivery.deliveredAt)}` : null,
            `${t("Registrado")} ${fmtDateTime(delivery.recordedAt)}`,
            delivery.source === "CARRIER_PORTAL" ? t("desde el portal del transportista") : t("por la oficina"),
            delivery.recordedByName].filter(Boolean).join(" · ")}
        </Typography>
      </Box>

      <Typography variant="body2">
        <Box component="span" sx={{ color: "text.secondary" }}>{t("Recibió")}: </Box>
        {delivery.receiverName ?? "—"}
        {delivery.receiverDocument ? ` · ${t("Doc.")} ${delivery.receiverDocument}` : ""}
      </Typography>

      {quantities && (
        <Typography variant="body2">
          <Box component="span" sx={{ color: "text.secondary" }}>{t("Entregado")}: </Box>
          {fmtQuantity(quantities.deliveredWeightKg)} kg
          {quantities.refusedWeightKg > 0 && (
            <Box component="span" sx={{ color: "error.main", fontWeight: 700 }}>
              {` · ${t("Rechazado")}: ${fmtQuantity(quantities.refusedWeightKg)} kg`}
            </Box>
          )}
        </Typography>
      )}

      {refusedLines.map((line) => (
        <Typography key={line.orderLineId} variant="body2" sx={{ color: "error.main" }}>
          {t("Rechazó")} {fmtQuantity(line.quantityRefused)} {line.uom} {line.materialCode ?? ""}{line.notes ? ` · ${line.notes}` : ""}
        </Typography>
      ))}

      {delivery.notes && (
        <Typography variant="body2" sx={{ fontStyle: "italic" }}>
          <Box component="span" sx={{ color: "text.secondary", fontStyle: "normal" }}>{t("Motivo o nota")}: </Box>
          {delivery.notes}
        </Typography>
      )}

      {(pictures.length > 0 || videos.length > 0) && <Divider />}

      {pictures.length > 0 && (
        <EvidenceGallery
          items={pictures}
          queryKey={["delivery-evidence", companyId, tripId, delivery.id]}
          load={(evidenceId) => downloadDeliveryEvidence(companyId, tripId, delivery.id, evidenceId)}
        />
      )}

      {videos.map((video) => (
        <Box key={video.id}>
          <Button size="small" startIcon={<PlayCircleRounded />}
            onClick={() => onWatch(video.id, video.originalFilename ?? `video-${video.id}`)}>
            {t("Ver video")}
          </Button>
        </Box>
      ))}

      {pictures.length === 0 && videos.length === 0 && (
        <Typography variant="caption" color="text.secondary">{t("Sin fotos, firma ni video en esta entrega.")}</Typography>
      )}
    </Box>
  );
}
