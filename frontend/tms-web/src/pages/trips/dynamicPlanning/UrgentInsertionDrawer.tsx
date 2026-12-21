import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import {
  Alert, Box, Button, Checkbox, Chip, FormControlLabel, Paper, Typography,
} from "@mui/material";
import { BoltRounded, CheckRounded, LocalShippingRounded } from "@mui/icons-material";
import {
  applyInsertion, fetchInsertionOptions, type InsertionBlockedReason, type InsertionNotEligibleReason,
  type InsertionOption,
} from "../../../shared/api/dynamicPlanningApi";
import type { TripDetailView } from "../../../shared/api/planningApi";
import type { SequencePlan } from "../../../shared/api/routeOptimizationApi";
import type { ApiError } from "../../../shared/api/httpClient";
import { describeApiError } from "../../../shared/api/problemMessages";
import { FormDrawer } from "../../../shared/ui/components";
import { RouteComparisonMap, type RoutePoint } from "../../../shared/maps/RouteComparisonMap";
import { confirmDialog, notifyError, notifySuccess } from "../../../lib/ui";
import { fmtKm, fmtMinutes, fmtNumber, fmtTime } from "../../../lib/locale";
import { t } from "../../../lib/i18n";
import { labelOf } from "../routeOptimization/sequenceUtils";
import { startLabel } from "./EnRouteOptimizationDrawer";

export interface UrgentInsertionDrawerProps {
  companyId: string;
  orderId: string;
  orderNumber: string;
  /** `planning.trip:manage`: sin ella se ven las opciones y no se inserta. */
  canApply: boolean;
  onClose: () => void;
  onApplied: (detail: TripDetailView) => void;
}

const NOT_ELIGIBLE: Record<InsertionNotEligibleReason, string> = {
  NOT_RELEASED: "El pedido no está liberado para planificar: libéralo primero.",
  NOT_TODAY: "El pedido no es para hoy: «Insertar como urgente» trabaja con los viajes del día.",
  ALREADY_PLANNED: "El pedido ya está asignado a un viaje.",
};

const BLOCKED: Record<InsertionBlockedReason, string> = {
  CAPACITY: "No cabe",
  UNIT_TOO_TALL: "Bulto más alto que el vehículo",
  TRUCK_LOADED: "Ya cargado: listo para salir",
  GOODS_NOT_ON_BOARD: "En ruta sin la mercancía",
  DESTINATION_ALREADY_SERVED: "Ya pasó por ese destino",
  RUN_CLOSED: "Plan cerrado",
  TRIP_CLOSED: "Viaje cerrado",
};

const STATUS: Record<string, string> = {
  DRAFT: "Borrador", CONFIRMED: "Confirmado", READY_FOR_DISPATCH: "Listo para salir", IN_TRANSIT: "En ruta",
};

/**
 * «Insertar como urgente» (ADR-037): los viajes de hoy que todavía pueden llevar un pedido, del más
 * barato al más caro - kilómetros y minutos que agrega, nueva hora de llegada, ventanas en riesgo,
 * capacidad y a qué distancia está el camión ahora.
 *
 * Un camión en ruta salió sin la mercancía de este pedido: solo se ofrece si quien inserta confirma
 * que ya va a bordo, y esa confirmación se exige con una casilla antes de poder aplicar. Aplicar pasa
 * por `confirmDialog` y manda la versión del viaje con la que se calculó la opción.
 */
export function UrgentInsertionDrawer({ companyId, orderId, orderNumber, canApply, onClose, onApplied }: UrgentInsertionDrawerProps) {
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [goodsOnBoard, setGoodsOnBoard] = useState(false);

  const options = useQuery({
    queryKey: ["urgent-insertion-options", companyId, orderId],
    queryFn: ({ signal }) => fetchInsertionOptions(companyId, orderId, signal),
    staleTime: Infinity,
    gcTime: 0,
    refetchOnWindowFocus: false,
  });
  const view = options.data;
  const selected: InsertionOption | undefined = view?.options.find((option) => option.tripId === selectedId)
    ?? view?.options.find((option) => option.feasible);

  const apply = useMutation({
    mutationFn: (option: InsertionOption) => applyInsertion(companyId, orderId, {
      tripId: option.tripId, version: option.tripVersion, position: option.position,
      goodsOnBoard: option.requiresGoodsOnBoard && goodsOnBoard,
    }),
    onSuccess: (detail, option) => {
      notifySuccess(t("Pedido urgente insertado"),
        option.onRoad
          ? t("{{order}} va en {{shipment}} como parada {{position}}. El conductor ya tiene el aviso en el chat.", {
            order: orderNumber, shipment: option.shipmentNumber, position: option.position,
          })
          : t("{{order}} va en {{shipment}} como parada {{position}}.", {
            order: orderNumber, shipment: option.shipmentNumber, position: option.position,
          }));
      onApplied(detail);
      onClose();
    },
    onError: (error) => notifyError(t("No se pudo insertar el pedido"), describeApiError(error as ApiError)),
  });

  const canInsert = canApply && !!selected && selected.feasible && (!selected.requiresGoodsOnBoard || goodsOnBoard)
    && !apply.isPending;

  async function confirmAndApply() {
    if (!selected) return;
    const confirmed = await confirmDialog({
      title: t("¿Insertar {{order}} en {{shipment}}?", { order: orderNumber, shipment: selected.shipmentNumber }),
      text: selected.onRoad
        ? t("El camión {{plate}} está en ruta: el pedido pasa a ejecución, la parada {{position}} se agrega a sus pendientes y el conductor recibe el aviso en el chat. Confirmas que la mercancía ya va a bordo.", {
          plate: selected.vehiclePlate ?? selected.shipmentNumber, position: selected.position,
        })
        : t("Se agrega como parada {{position}} ({{km}} más). Si el viaje ya está confirmado, se avisa al almacén del cambio.", {
          position: selected.position, km: selected.addedKm == null ? "-" : fmtKm(selected.addedKm),
        }),
      confirmLabel: t("Insertar"),
    });
    if (confirmed) apply.mutate(selected);
  }

  return (
    <FormDrawer
      open
      loading={options.isPending}
      icon={<BoltRounded />}
      title={t("Insertar como urgente")}
      subtitle={view ? [
        t("Pedido {{order}}", { order: view.orderNumber }),
        view.customerName,
        view.destination?.name,
        view.windowEnd ? t("ventana {{from}}–{{to}}", { from: view.windowStart?.slice(0, 5) ?? "--:--", to: view.windowEnd.slice(0, 5) }) : null,
      ].filter(Boolean).join(" · ") : undefined}
      size="lg"
      onClose={onClose}
      footer={
        <>
          <Button color="inherit" sx={{ color: "text.secondary" }} onClick={onClose}>{t("Cerrar")}</Button>
          <Button variant="contained" startIcon={<CheckRounded />} disabled={!canInsert}
            onClick={() => void confirmAndApply()}>
            {apply.isPending ? t("Insertando...")
              : selected ? t("Insertar en {{shipment}}", { shipment: selected.shipmentNumber }) : t("Insertar")}
          </Button>
        </>
      }
    >
      {options.isError && <Alert severity="error">{describeApiError(options.error as ApiError)}</Alert>}
      {view && !view.eligible && view.notEligibleReason && (
        <Alert severity="warning">{t(NOT_ELIGIBLE[view.notEligibleReason])}</Alert>
      )}
      {view && view.eligible && view.options.length === 0 && (
        <Alert severity="info">{t("No hay viajes de hoy desde el origen de este pedido. Crea uno en Planificación.")}</Alert>
      )}
      {view && view.eligible && view.options.length > 0 && (
        <Box sx={{ display: "grid", gap: 1.5 }}>
          <Typography variant="caption" color="text.secondary">
            {t("{{measured}} de {{considered}} viajes de hoy medidos (los más cercanos al destino). Ordenados por ventanas en riesgo, kilómetros y minutos que agrega.", {
              measured: view.tripsMeasured, considered: view.tripsConsidered,
            })}
          </Typography>
          <Box component="ol" aria-label={t("Opciones de inserción")} sx={{ listStyle: "none", m: 0, p: 0, display: "grid", gap: 1 }}>
            {view.options.map((option) => (
              <OptionRow key={option.tripId} option={option} selected={selected?.tripId === option.tripId}
                onSelect={() => { setSelectedId(option.tripId); setGoodsOnBoard(false); }} />
            ))}
          </Box>
          {selected && (
            <Box sx={{ display: "grid", gap: 1 }}>
              <Typography variant="overline" color="text.secondary" sx={{ fontWeight: 800 }}>
                {t("{{shipment}}: recorrido actual y con el pedido", { shipment: selected.shipmentNumber })}
              </Typography>
              <Typography variant="caption" color="text.secondary">{t("Desde")}: {startLabel(selected.truck)}</Typography>
              <RouteComparisonMap
                origin={selected.truck.latitude != null ? {
                  id: "truck", label: selected.onRoad ? t("Camión ahora") : (selected.truck.label ?? t("Origen")),
                  latitude: selected.truck.latitude, longitude: selected.truck.longitude,
                } : null}
                before={pointsOf(selected.before)}
                after={pointsOf(selected.after)}
                height={260}
              />
              {selected.requiresGoodsOnBoard && (
                <Alert severity="warning" icon={<LocalShippingRounded />}>
                  <Typography variant="body2" sx={{ mb: 0.5 }}>
                    {t("Este camión ya salió del almacén: solo puede llevar el pedido si la mercancía ya va a bordo (stock extra o carga pasada de otro camión).")}
                  </Typography>
                  <FormControlLabel
                    control={<Checkbox checked={goodsOnBoard} onChange={(event) => setGoodsOnBoard(event.target.checked)} />}
                    label={t("La mercancía de este pedido ya va en el camión")}
                  />
                </Alert>
              )}
            </Box>
          )}
        </Box>
      )}
    </FormDrawer>
  );
}

function OptionRow({ option, selected, onSelect }: { option: InsertionOption; selected: boolean; onSelect: () => void }) {
  const risk = option.windowsAtRiskAfter - option.windowsAtRiskBefore;
  return (
    <Paper component="li" variant="outlined" onClick={onSelect} aria-selected={selected}
      aria-label={t("Viaje {{shipment}}", { shipment: option.shipmentNumber })}
      sx={{
        p: 1.25, cursor: "pointer", display: "grid", gap: 0.75, opacity: option.feasible ? 1 : 0.6,
        borderColor: selected ? "primary.main" : "divider", borderWidth: selected ? 2 : 1,
      }}>
      <Box sx={{ display: "flex", gap: 1, alignItems: "center", flexWrap: "wrap" }}>
        <Typography sx={{ fontWeight: 800 }}>{option.rank}. {option.shipmentNumber}</Typography>
        {option.vehiclePlate && <Typography variant="body2" color="text.secondary">{option.vehiclePlate}</Typography>}
        <Chip size="small" label={t(STATUS[option.tripStatus] ?? option.tripStatus)}
          color={option.onRoad ? "info" : "default"} variant="outlined" />
        {option.feasible
          ? option.requiresGoodsOnBoard && <Chip size="small" color="warning" variant="outlined" label={t("Solo con mercancía a bordo")} />
          : option.blockedReason && <Chip size="small" color="error" variant="outlined" label={t(BLOCKED[option.blockedReason])} />}
        {option.joinsExistingStop && <Chip size="small" color="success" variant="outlined" label={t("Ya para en ese destino")} />}
      </Box>
      <Box sx={{ display: "flex", gap: 2, flexWrap: "wrap", fontVariantNumeric: "tabular-nums" }}>
        <Metric label={t("Más km")} value={option.addedKm == null ? "-" : `+${fmtKm(option.addedKm)}`} />
        <Metric label={t("Más tiempo")} value={option.addedMinutes == null ? "-" : `+${fmtMinutes(Math.max(0, option.addedMinutes))}`} />
        <Metric label={t("Llega")} value={option.newEtaArrivalAt ? fmtTime(option.newEtaArrivalAt) : t("Sin ETA")}
          tone={option.newStopMissesWindow ? "error.main" : undefined} />
        <Metric label={t("Ventanas en riesgo")} value={risk > 0 ? `${option.windowsAtRiskAfter} (+${risk})` : String(option.windowsAtRiskAfter)}
          tone={risk > 0 ? "error.main" : undefined} />
        <Metric label={t("Capacidad")} value={option.capacityUsedPercentAfter == null ? "-" : `${fmtNumber(option.capacityUsedPercentAfter, { maximumFractionDigits: 0 })} %`} />
        <Metric label={option.onRoad ? t("Camión ahora a") : t("Desde el origen")}
          value={option.truckDistanceKm == null ? "-" : fmtKm(option.truckDistanceKm)} />
      </Box>
      <Typography variant="caption" color="text.secondary">
        {option.insertAfter
          ? t("Parada {{position}}, después de {{after}}", { position: option.position, after: option.insertAfter })
          : t("Parada {{position}}", { position: option.position })}
      </Typography>
    </Paper>
  );
}

function Metric({ label, value, tone }: { label: string; value: string; tone?: string }) {
  return (
    <Box sx={{ minWidth: 72 }}>
      <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>{label}</Typography>
      <Typography variant="body2" sx={{ fontWeight: 700, color: tone }}>{value}</Typography>
    </Box>
  );
}

function pointsOf(plan: SequencePlan): RoutePoint[] {
  return plan.stops.map((stop) => ({
    id: stop.destinationId, label: labelOf(stop), latitude: stop.latitude, longitude: stop.longitude,
  }));
}
