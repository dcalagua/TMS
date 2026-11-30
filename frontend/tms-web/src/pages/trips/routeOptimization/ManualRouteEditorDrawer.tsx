import { keepPreviousData, useMutation, useQuery } from "@tanstack/react-query";
import { useMemo, useState, type DragEvent } from "react";
import {
  Alert, Box, Button, IconButton, LinearProgress, Paper, Tooltip, Typography,
} from "@mui/material";
import {
  AutoAwesomeRounded, DragIndicatorRounded, EditRoadRounded, KeyboardArrowDownRounded, KeyboardArrowUpRounded,
  RestartAltRounded, SaveRounded,
} from "@mui/icons-material";
import {
  applySequence, previewSequence, proposeSequence,
} from "../../../shared/api/routeOptimizationApi";
import type { TripDetailView, TripStopView } from "../../../shared/api/planningApi";
import type { ApiError } from "../../../shared/api/httpClient";
import { describeApiError } from "../../../shared/api/problemMessages";
import { FormDrawer } from "../../../shared/ui/components";
import { confirmDialog, notifyError, notifySuccess } from "../../../lib/ui";
import { fmtKm } from "../../../lib/locale";
import { t } from "../../../lib/i18n";
import { SequenceComparison } from "./SequenceComparison";
import { moveItem } from "./sequenceUtils";

export interface ManualRouteEditorDrawerProps {
  companyId: string;
  tripId: string;
  /** Las paradas del viaje tal como están; el editor empieza desde su secuencia guardada. */
  stops: TripStopView[];
  canSave: boolean;
  onClose: () => void;
  onSaved: (detail: TripDetailView) => void;
}

/**
 * Editor manual de la ruta (ADR-031): arrastra las paradas —o súbelas y bájalas con los botones,
 * que es lo mismo con teclado— y el panel recalcula al momento kilómetros, horas, ETA y ventanas
 * con el mismo puerto de rutas y el mismo motor de ETA que el viaje. Nada se guarda hasta «Guardar».
 *
 * «Partir de la propuesta» carga el orden del optimizador como punto de partida: el caso real es
 * aceptar casi todo lo que propone y cambiar una parada que el planificador sabe que no conviene.
 */
export function ManualRouteEditorDrawer({ companyId, tripId, stops, canSave, onClose, onSaved }: ManualRouteEditorDrawerProps) {
  const saved = useMemo(
    () => stops.slice().sort((a, b) => a.sequence - b.sequence).map((stop) => stop.destinationId),
    [stops],
  );
  const labels = useMemo(() => {
    const byId = new Map<string, string>();
    stops.forEach((stop) => byId.set(stop.destinationId, stop.destinationName ?? stop.destinationCode ?? t("Destino")));
    return byId;
  }, [stops]);

  const [order, setOrder] = useState<string[]>(saved);
  const [dragFrom, setDragFrom] = useState<number | null>(null);
  const dirty = order.join("|") !== saved.join("|");

  const preview = useQuery({
    queryKey: ["trip-sequence-preview", companyId, tripId, order.join("|")],
    queryFn: ({ signal }) => previewSequence(companyId, tripId, order, signal),
    enabled: order.length > 0,
    placeholderData: keepPreviousData,
    staleTime: 30_000,
    refetchOnWindowFocus: false,
  });

  const fromOptimizer = useMutation({
    mutationFn: () => proposeSequence(companyId, tripId),
    onSuccess: (view) => setOrder(view.proposed.destinationIds),
    onError: (error) => notifyError(t("No se pudo optimizar"), describeApiError(error as ApiError)),
  });

  const save = useMutation({
    mutationFn: (version: number) => applySequence(companyId, tripId, { destinationIds: order, version, source: "MANUAL" }),
    onSuccess: (detail) => {
      notifySuccess(t("Ruta guardada"), t("Se guardó el nuevo orden de paradas y se recalcularon las ETA."));
      onSaved(detail);
      onClose();
    },
    onError: (error) => notifyError(t("No se pudo guardar la ruta"), describeApiError(error as ApiError)),
  });

  const view = preview.data;

  async function confirmAndSave() {
    if (!view) return;
    const confirmed = await confirmDialog({
      title: t("¿Guardar el nuevo orden de paradas?"),
      text: t("La ruta pasará de {{before}} a {{after}}.", {
        before: fmtKm(view.current.distanceKm), after: fmtKm(view.proposed.distanceKm),
      }),
      confirmLabel: t("Guardar"),
    });
    if (confirmed) save.mutate(view.tripVersion);
  }

  function onDragStart(index: number) {
    return (event: DragEvent) => {
      setDragFrom(index);
      event.dataTransfer.effectAllowed = "move";
      // Firefox no arrastra sin datos.
      event.dataTransfer.setData("text/plain", String(index));
    };
  }

  function onDrop(index: number) {
    return (event: DragEvent) => {
      event.preventDefault();
      if (dragFrom !== null) setOrder((current) => moveItem(current, dragFrom, index));
      setDragFrom(null);
    };
  }

  return (
    <FormDrawer
      open
      icon={<EditRoadRounded />}
      title={t("Editar ruta")}
      subtitle={t("Arrastra las paradas o usa las flechas. Las cifras se recalculan al momento.")}
      size="lg"
      dirty={dirty}
      onClose={onClose}
      footerStart={
        <Box sx={{ display: "flex", gap: 1 }}>
          <Button size="small" color="inherit" startIcon={<RestartAltRounded />} disabled={!dirty}
            onClick={() => setOrder(saved)}>
            {t("Deshacer cambios")}
          </Button>
          <Button size="small" startIcon={<AutoAwesomeRounded />} disabled={fromOptimizer.isPending}
            onClick={() => fromOptimizer.mutate()}>
            {fromOptimizer.isPending ? t("Optimizando...") : t("Partir de la propuesta")}
          </Button>
        </Box>
      }
      footer={
        <>
          <Button color="inherit" sx={{ color: "text.secondary" }} onClick={onClose}>{t("Cancelar")}</Button>
          <Button variant="contained" startIcon={<SaveRounded />}
            disabled={!canSave || !dirty || !view || !view.applicable || save.isPending || preview.isFetching}
            onClick={() => void confirmAndSave()}>
            {save.isPending ? t("Guardando...") : t("Guardar")}
          </Button>
        </>
      }
    >
      <Box sx={{ display: "grid", gap: 2.5, gridTemplateColumns: { xs: "1fr", md: "minmax(0, 340px) minmax(0, 1fr)" }, alignItems: "start" }}>
        <Paper variant="outlined" sx={{ p: 1 }}>
          <Typography variant="overline" color="text.secondary" sx={{ px: 1, fontWeight: 800 }}>
            {t("Orden de visita")}
          </Typography>
          <Box component="ol" aria-label={t("Orden de visita")} sx={{ listStyle: "none", m: 0, p: 0 }}>
            {order.map((destinationId, index) => {
              const label = labels.get(destinationId) ?? destinationId;
              return (
                <Box
                  component="li" key={destinationId} draggable
                  onDragStart={onDragStart(index)}
                  onDragOver={(event: DragEvent) => event.preventDefault()}
                  onDrop={onDrop(index)}
                  onDragEnd={() => setDragFrom(null)}
                  sx={{
                    display: "flex", alignItems: "center", gap: 1, px: 1, py: 0.5, borderRadius: 1, cursor: "grab",
                    opacity: dragFrom === index ? 0.5 : 1,
                    "&:hover": { bgcolor: "action.hover" },
                  }}
                >
                  <DragIndicatorRounded fontSize="small" sx={{ color: "text.disabled" }} />
                  <Typography sx={{ width: 22, fontWeight: 800, fontVariantNumeric: "tabular-nums" }}>{index + 1}</Typography>
                  <Typography variant="body2" sx={{ flex: 1, minWidth: 0 }} noWrap>{label}</Typography>
                  <Tooltip title={t("Subir")}>
                    <span>
                      <IconButton size="small" aria-label={t("Subir {{stop}}", { stop: label })} disabled={index === 0}
                        onClick={() => setOrder((current) => moveItem(current, index, index - 1))}>
                        <KeyboardArrowUpRounded fontSize="small" />
                      </IconButton>
                    </span>
                  </Tooltip>
                  <Tooltip title={t("Bajar")}>
                    <span>
                      <IconButton size="small" aria-label={t("Bajar {{stop}}", { stop: label })}
                        disabled={index === order.length - 1}
                        onClick={() => setOrder((current) => moveItem(current, index, index + 1))}>
                        <KeyboardArrowDownRounded fontSize="small" />
                      </IconButton>
                    </span>
                  </Tooltip>
                </Box>
              );
            })}
          </Box>
        </Paper>

        <Box sx={{ minWidth: 0 }}>
          {preview.isFetching && <LinearProgress sx={{ mb: 1 }} aria-label={t("Recalculando")} />}
          {preview.isError && <Alert severity="error">{describeApiError(preview.error as ApiError)}</Alert>}
          {view && !view.applicable && (
            <Alert severity="info" sx={{ mb: 2 }}>{t("Este envío ya no admite cambios de secuencia: solo se muestra la comparación.")}</Alert>
          )}
          {view && <SequenceComparison view={view} afterLabel={t("Tu secuencia")} />}
        </Box>
      </Box>
    </FormDrawer>
  );
}
