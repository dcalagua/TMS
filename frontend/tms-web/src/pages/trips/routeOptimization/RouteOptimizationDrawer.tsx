import { useMutation, useQuery } from "@tanstack/react-query";
import { Alert, Box, Button } from "@mui/material";
import { AutoAwesomeRounded, CheckRounded } from "@mui/icons-material";
import {
  applySequence, proposeSequence, type SequenceOptimizationView,
} from "../../../shared/api/routeOptimizationApi";
import type { TripDetailView } from "../../../shared/api/planningApi";
import type { ApiError } from "../../../shared/api/httpClient";
import { describeApiError } from "../../../shared/api/problemMessages";
import { FormDrawer } from "../../../shared/ui/components";
import { confirmDialog, notifyError, notifySuccess } from "../../../lib/ui";
import { fmtKm, fmtNumber } from "../../../lib/locale";
import { t } from "../../../lib/i18n";
import { SequenceComparison } from "./SequenceComparison";

export interface RouteOptimizationDrawerProps {
  companyId: string;
  tripId: string;
  /** `planning.trip:manage`: sin ella se ve la propuesta y no se aplica. */
  canApply: boolean;
  onClose: () => void;
  /** El viaje tal como quedó, para escribirlo en la caché sin otra petición. */
  onApplied: (detail: TripDetailView) => void;
}

/**
 * «Optimizar secuencia» de un viaje (ADR-031): el mejor orden de paradas que encontró el optimizador,
 * al lado del actual, con kilómetros, horas, ventanas incumplidas y el ahorro.
 *
 * Propone, no aplica. Pedir la propuesta no escribe nada; «Aplicar» pasa por `confirmDialog` y manda
 * la versión del viaje con la que se calculó, así que un viaje que otro planificador cambió mientras
 * tanto se rechaza en vez de reordenarse sobre una foto vieja. Si no hay nada mejor, se dice y el
 * botón no se ofrece: un optimizador que a veces empeora no puede convencer a nadie de hacerlo.
 */
export function RouteOptimizationDrawer({ companyId, tripId, canApply, onClose, onApplied }: RouteOptimizationDrawerProps) {
  const proposal = useQuery({
    queryKey: ["trip-sequence-proposal", companyId, tripId],
    queryFn: ({ signal }) => proposeSequence(companyId, tripId, signal),
    // Una propuesta es una foto: volver a pedirla mientras se lee cambiaría lo que se decide.
    staleTime: Infinity,
    gcTime: 0,
    refetchOnWindowFocus: false,
  });

  const apply = useMutation({
    mutationFn: (view: SequenceOptimizationView) => applySequence(companyId, tripId, {
      destinationIds: view.proposed.destinationIds, version: view.tripVersion, source: "OPTIMIZED",
    }),
    onSuccess: (detail, view) => {
      notifySuccess(t("Secuencia optimizada aplicada"),
        t("{{shipment}}: {{before}} → {{after}} ({{pct}} % menos).", {
          shipment: view.shipmentNumber, before: fmtKm(view.current.distanceKm), after: fmtKm(view.proposed.distanceKm),
          pct: fmtNumber(view.savingsPercent, { maximumFractionDigits: 1 }),
        }));
      onApplied(detail);
      onClose();
    },
    onError: (error) => notifyError(t("No se pudo aplicar la secuencia"), describeApiError(error as ApiError)),
  });

  const view = proposal.data;

  async function confirmAndApply() {
    if (!view) return;
    const confirmed = await confirmDialog({
      title: t("¿Aplicar la secuencia optimizada?"),
      text: t("El envío {{shipment}} pasará de {{before}} a {{after}} y se recalcularán sus ETA. Puedes volver a reordenarlo a mano después.", {
        shipment: view.shipmentNumber, before: fmtKm(view.current.distanceKm), after: fmtKm(view.proposed.distanceKm),
      }),
      confirmLabel: t("Aplicar"),
    });
    if (confirmed) apply.mutate(view);
  }

  return (
    <FormDrawer
      open
      loading={proposal.isPending}
      icon={<AutoAwesomeRounded />}
      title={t("Optimizar secuencia")}
      subtitle={view ? t("Envío {{shipment}} · propuesta del optimizador, nada se cambia hasta aplicar.", { shipment: view.shipmentNumber }) : undefined}
      size="lg"
      onClose={onClose}
      footer={
        <>
          <Button color="inherit" sx={{ color: "text.secondary" }} onClick={onClose}>{t("Cerrar")}</Button>
          <Button
            variant="contained" startIcon={<CheckRounded />}
            disabled={!canApply || !view || !view.applicable || !view.improved || apply.isPending}
            onClick={() => void confirmAndApply()}
          >
            {apply.isPending ? t("Aplicando...") : t("Aplicar")}
          </Button>
        </>
      }
    >
      {proposal.isError && <Alert severity="error">{describeApiError(proposal.error as ApiError)}</Alert>}
      {view && (
        <Box sx={{ display: "grid", gap: 2 }}>
          {!view.applicable && view.notApplicableReason && (
            <Alert severity="info">{t("Este envío ya no admite cambios de secuencia: solo se muestra la comparación.")}</Alert>
          )}
          {view.applicable && !view.improved && (
            <Alert severity="success">{t("La secuencia actual ya es la mejor que encontró el optimizador.")}</Alert>
          )}
          {view.improved && (
            <Alert severity="success" icon={<AutoAwesomeRounded />}>
              {t("El optimizador ahorra {{km}} ({{pct}} %) respetando ventanas horarias y tiempos de servicio.", {
                km: fmtKm(view.savingsKm), pct: fmtNumber(view.savingsPercent, { maximumFractionDigits: 1 }),
              })}
            </Alert>
          )}
          <SequenceComparison view={view} afterLabel={view.improved ? t("Secuencia propuesta") : t("Secuencia actual")} />
        </Box>
      )}
    </FormDrawer>
  );
}
