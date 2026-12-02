import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, Box, Button, Chip, Stack, Typography } from "@mui/material";
import { FactCheckOutlined, MapOutlined, RefreshRounded } from "@mui/icons-material";
import {
  fetchTripExecutionReview, recomputeTripExecutionReview,
  type ExecutionFinding, type TripExecutionReview,
} from "../../shared/api/executionReviewApi";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { LoadingState, StatusChip } from "../../shared/ui/components";
import { ExecutionReviewMap, type ReviewMapFinding, type ReviewMapPoint, type ReviewMapStop } from "../../shared/maps/ExecutionReviewMap";
import { notifyError, notifySuccess } from "../../lib/ui";
import { t, tp } from "../../lib/i18n";
import { fmtDateTime, fmtKm, fmtMinutes, fmtPercent } from "../../lib/locale";
import {
  GPS_QUALITY_LABEL, GPS_QUALITY_TONE, findingLabel, findingSentence, findingWhen, severityLabel, severityTone,
} from "../reporting/executionReviewText";
import { WorkspaceCard } from "./WorkspaceCard";

export interface TripExecutionReviewCardProps {
  companyId: string;
  tripId: string;
  /** Con `planning.trip:execute` se puede recalcular y guardar la revisión. */
  canRecompute: boolean;
  origin: { latitude: number | null; longitude: number | null; label: string } | null;
  stops: { id: string; sequence: number; latitude: number | null; longitude: number | null; label: string }[];
  /** El rastro del GPS que la pantalla ya leyó, del más antiguo al más nuevo. */
  track: ReviewMapPoint[];
}

export const executionReviewKey = (companyId: string, tripId: string) => ["execution-review", companyId, tripId] as const;

/**
 * «Retroalimentación» del viaje (fase 1): lo que el GPS y los horarios dicen de cómo se ejecutó -
 * detenciones, tránsito lento, esperas, salida tardía, paradas fuera de orden, llegadas sin marcar y
 * ubicaciones a verificar - en una línea de tiempo y, si se pide, sobre el mapa. Informa; no cambia
 * nada del viaje (ADR-007).
 */
export function TripExecutionReviewCard({ companyId, tripId, canRecompute, origin, stops, track }: TripExecutionReviewCardProps) {
  const queryClient = useQueryClient();
  const [showMap, setShowMap] = useState(false);
  const query = useQuery({
    queryKey: executionReviewKey(companyId, tripId),
    queryFn: ({ signal }) => fetchTripExecutionReview(companyId, tripId, signal),
    enabled: companyId !== "",
    retry: false,
  });

  const recompute = useMutation({
    mutationFn: () => recomputeTripExecutionReview(companyId, tripId),
    onSuccess: (review) => {
      queryClient.setQueryData(executionReviewKey(companyId, tripId), review);
      notifySuccess(t("Retroalimentación recalculada"));
    },
    onError: (error) => notifyError(t("No se pudo recalcular"), describeApiError(error as ApiError)),
  });

  const review = query.data;

  return (
    <WorkspaceCard
      icon={<FactCheckOutlined />}
      title={t("Retroalimentación")}
      actions={canRecompute ? (
        <Button size="small" startIcon={<RefreshRounded />} disabled={recompute.isPending || query.isPending}
          onClick={() => recompute.mutate()}>
          {t("Recalcular")}
        </Button>
      ) : undefined}
    >
      {query.isPending ? (
        <LoadingState minHeight={100} label={t("Revisando el viaje...")} />
      ) : query.isError || !review ? (
        <Typography variant="body2" color="text.secondary">
          {query.isError
            ? describeApiError(query.error as ApiError)
            : t("No se pudo obtener la retroalimentación del viaje.")}
        </Typography>
      ) : (
        <ReviewBody review={review} showMap={showMap} onToggleMap={() => setShowMap((v) => !v)}
          origin={origin} stops={stops} track={track} />
      )}
    </WorkspaceCard>
  );
}

function ReviewBody({ review, showMap, onToggleMap, origin, stops, track }: {
  review: TripExecutionReview; showMap: boolean; onToggleMap: () => void;
  origin: TripExecutionReviewCardProps["origin"]; stops: TripExecutionReviewCardProps["stops"]; track: ReviewMapPoint[];
}) {
  const ordered = useMemo(
    () => [...review.findings].sort((a, b) => a.startedAt.localeCompare(b.startedAt)),
    [review.findings],
  );
  const mapStops = useMemo<ReviewMapStop[]>(() => stops
    .filter((stop) => stop.latitude !== null && stop.longitude !== null)
    .map((stop) => ({ id: stop.id, sequence: stop.sequence, label: stop.label, latitude: stop.latitude!, longitude: stop.longitude! })),
  [stops]);
  const mapFindings = useMemo<ReviewMapFinding[]>(() => ordered
    .filter((finding) => finding.latitude !== null && finding.longitude !== null)
    .map((finding, index) => ({
      id: finding.id ?? `f-${index}`,
      label: `${findingLabel(finding.type)} · ${findingWhen(finding)}`,
      warning: finding.severity === "WARNING",
      latitude: finding.latitude!,
      longitude: finding.longitude!,
    })), [ordered]);
  const mapOrigin = origin && origin.latitude !== null && origin.longitude !== null
    ? { latitude: origin.latitude, longitude: origin.longitude, label: origin.label } : null;
  const gps = review.gps;

  return (
    <Stack spacing={1.25}>
      <Stack direction="row" spacing={0.75} sx={{ flexWrap: "wrap", rowGap: 0.75, alignItems: "center" }}>
        <StatusChip label={t(GPS_QUALITY_LABEL[gps.quality] ?? gps.quality)} tone={GPS_QUALITY_TONE[gps.quality] ?? "neutral"} />
        {review.provisional && (
          <Chip size="small" variant="outlined" label={t("Provisional")} />
        )}
        {gps.coveragePct !== null && (
          <Chip size="small" variant="outlined" label={t("Cobertura GPS {{p}}", { p: fmtPercent(gps.coveragePct) })} />
        )}
        {gps.largestGapMinutes !== null && gps.largestGapMinutes > 0 && (
          <Chip size="small" variant="outlined" label={t("Mayor hueco {{d}}", { d: fmtMinutes(gps.largestGapMinutes) })} />
        )}
        {review.plannedKm !== null && review.drivenKm !== null && (
          <Chip size="small" variant="outlined"
            label={t("{{driven}} recorridos de {{planned}} planificados", { driven: fmtKm(review.drivenKm), planned: fmtKm(review.plannedKm) })} />
        )}
      </Stack>
      <Typography variant="caption" color="text.secondary">
        {review.provisional
          ? t("Calculada ahora: se guarda cuando el viaje se cierra.")
          : review.analyzedAt ? t("Revisado el {{when}}", { when: fmtDateTime(review.analyzedAt) }) : ""}
      </Typography>

      {ordered.length === 0 ? (
        <Alert severity="success" variant="outlined">
          {gps.quality === "NONE"
            ? t("Sin hallazgos por horarios. Sin GPS no se pueden revisar detenciones ni tránsito.")
            : t("Sin hallazgos: el viaje se ejecutó como se planificó.")}
        </Alert>
      ) : (
        <>
          <Typography variant="body2" sx={{ fontWeight: 700 }}>
            {tp(ordered.length, "{{count}} hallazgo", "{{count}} hallazgos")}
          </Typography>
          <Box component="ol" aria-label={t("Hallazgos del viaje")} sx={{ listStyle: "none", m: 0, p: 0, display: "grid", gap: 1 }}>
            {ordered.map((finding, index) => <FindingItem key={finding.id ?? index} finding={finding} />)}
          </Box>
        </>
      )}

      <Box>
        <Button size="small" variant="text" startIcon={<MapOutlined />} onClick={onToggleMap}>
          {showMap ? t("Ocultar mapa") : t("Ver en el mapa")}
        </Button>
        {showMap && (
          <Box sx={{ mt: 1 }}>
            <ExecutionReviewMap origin={mapOrigin} stops={mapStops} track={track} findings={mapFindings} height={300} />
            <Typography variant="caption" color="text.secondary" component="p" sx={{ mt: 0.5 }}>
              {t("Línea continua: el orden planificado. Línea discontinua: por dónde pasó según el GPS. Pines: hallazgos.")}
            </Typography>
          </Box>
        )}
      </Box>
    </Stack>
  );
}

function FindingItem({ finding }: { finding: ExecutionFinding }) {
  const sentence = findingSentence(finding);
  return (
    <Box component="li" sx={{
      borderLeft: "3px solid", borderColor: finding.severity === "WARNING" ? "error.main" : "warning.main",
      pl: 1.25, py: 0.25,
    }}>
      <Stack direction="row" spacing={1} sx={{ alignItems: "center", flexWrap: "wrap", rowGap: 0.5 }}>
        <Typography variant="body2" sx={{ fontWeight: 700 }}>{findingLabel(finding.type)}</Typography>
        <StatusChip label={severityLabel(finding.severity)} tone={severityTone(finding.severity)} />
        {finding.stopSequence !== null && (
          <Typography variant="caption" color="text.secondary">
            {t("Parada {{n}}", { n: finding.stopSequence })}{finding.locationName ? ` · ${finding.locationName}` : ""}
          </Typography>
        )}
      </Stack>
      <Typography variant="caption" color="text.secondary" component="div">{findingWhen(finding)}</Typography>
      {sentence && <Typography variant="body2" component="div">{sentence}</Typography>}
    </Box>
  );
}
