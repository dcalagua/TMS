import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import { Link, useParams } from "react-router-dom";
import {
  Alert, Box, Button, Chip, IconButton, Paper, Tab, Tabs, Tooltip, Typography,
  useMediaQuery, useTheme,
} from "@mui/material";
import {
  ArrowBackRounded, FlagRounded, PlayArrowRounded, DoneAllRounded, CancelRounded,
  PlaceRounded, BuildRounded, CheckRounded, SkipNextRounded, ReportProblemRounded,
  InventoryRounded, AttachFileRounded, DownloadRounded, BadgeRounded, EditRounded,
  HourglassTopRounded, LocalShippingOutlined, MapOutlined, PlaceOutlined, ReportProblemOutlined,
  HistoryRounded, Inventory2Outlined, PrintRounded, ShareRounded, GavelRounded, PlayCircleRounded,
  EventRepeatRounded,
} from "@mui/icons-material";
import type { ApiError, DownloadedFile } from "../../shared/api/httpClient";
import { VideoPlayerDialog } from "../../shared/ui/VideoPlayerDialog";
import {
  arriveAtStop, cancelTrip, completeStop, completeTrip, dispatchTrip, failStop,
  fetchTripEvents, markTripReady, recordDelivery, reportTripException, resolveTripException,
  skipStop, startStopService, uploadDeliveryEvidence, downloadDeliveryEvidence,
  downloadIncidentEvidence, fetchIncidentEvidence,
  type DeliveryEvidenceView, type OrderDeliveryView, type TripDetailView, type TripExceptionView,
  type TripStopView,
} from "../../shared/api/planningApi";
import { tripQueryKeys, useTripDetail, useTripTracking, useTripWarehouse } from "./tripQueries";
import { RescheduleDrawer, type RescheduleTarget } from "../orders/RescheduleDrawer";
import { TRIP_STATUSES_ALLOWING_RESCHEDULE, isCommittedTrip } from "../orders/orderAttempts";
import {
  DISPATCH_OVERRIDE_PERMISSION, OVERRIDE_REASON_MAX_LENGTH, describeDispatchError, dispatchActionFor,
  isExternalConfirmationRequired, normalizeOverrideReason,
} from "../../shared/api/dispatchOverride";
import { describeApiError, describePlanningError } from "../../shared/api/problemMessages";
import { useCompany } from "../../shared/company/CompanyContext";
import {
  TripStopMap, type TripStopMapOrigin, type TripStopMapStop, type TripStopMapVehicle,
} from "../../shared/maps/TripStopMap";
import {
  DateTimeInput, DetailGrid, DetailItem, ErrorState, LoadingState, PageHeader, StatusChip,
} from "../../shared/ui/components";
import { DELIVERY_RESULT_TONE, STOP_EXECUTION_TONE, TRIP_STATUS_TONE } from "../../shared/ui/statusTones";
import { TripDriverDrawer } from "../planning/TripDriverDrawer";
import { confirmDialog, notifyError, notifySuccess, promptDialog } from "../../lib/ui";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDate, fmtDateTime, fmtMinutes, fmtQuantity, fmtTime } from "../../lib/locale";
import { DeliveryDrawer, type DeliveryValues } from "./DeliveryDrawer";
import { DeliveryEvidenceDrawer, type DeliveryEvidenceValues } from "./DeliveryEvidenceDrawer";
import { TripCostCard } from "./TripCostCard";
import { TripProblemDrawer, type TripProblemMode, type TripProblemValues } from "./TripProblemDrawer";
import { TripTenderCard } from "./TripTenderCard";
import { TripTimeline } from "./TripTimeline";
import { FAR_FROM_STOP_KM, arrivalDistanceByStop, arrivalDistanceHint, fmtDistance } from "./arrivalDistance";
import { TripTrackingCard } from "./TripTrackingCard";
import { TripExecutionReviewCard } from "./TripExecutionReviewCard";
import { TripWarehouseCard } from "./TripWarehouseCard";
import { TripDocumentsCard } from "./TripDocumentsCard";
import { TripRouteCard } from "./TripRouteCard";
import { RouteSequenceTools } from "./routeOptimization/RouteSequenceTools";
import { TripEmissionCard } from "./TripEmissionCard";
import { findingText } from "../fleet/fleetDocumentText";
import { TenderWaterfallCard } from "./TenderWaterfallCard";
import { WorkspaceCard } from "./WorkspaceCard";
import { ShareTrackingDrawer } from "./ShareTrackingDrawer";
import { TripChatButton } from "./TripChatDrawer";
import { IncidentPlaybook } from "../claims/IncidentPlaybook";
import { TripLoadCheckCard } from "./TripLoadCheckCard";
import { DriverStopOrderCard } from "./DriverStopOrderCard";
import { useCanShareTracking } from "../orders/trackingLinks";
import { DelayRiskBadge } from "../../shared/ui/DelayRiskBadge";
import { canReadDelayRisk, useDelayRisk } from "../../shared/ui/useDelayRisk";
import { R, STATUS, neutralSoft, type StatusTone } from "../../theme";

function formatServiceWindow(start: string | null, end: string | null): string | null {
  if (!start && !end) return null;
  return `${start?.slice(0, 5) ?? "--:--"} - ${end?.slice(0, 5) ?? "--:--"}`;
}

/** El valor de un `<input type="datetime-local">` como instante ISO, o `null` si está vacío. */
function toInstant(localValue: string): string | null {
  if (localValue.trim() === "") return null;
  const date = new Date(localValue);
  return Number.isNaN(date.getTime()) ? null : date.toISOString();
}

/** El círculo numerado de una parada, en el color de su estado: relleno sólido cuando ya pasó
 * algo, y el gris suave de reposo mientras está sin iniciar. */
function stopBadgeColors(mode: "light" | "dark", tone: StatusTone): { bg: string; fg: string } {
  if (tone === "neutral") {
    const token = STATUS[mode].cancelled;
    return { bg: token.soft, fg: token.softText };
  }
  const token = STATUS[mode][tone];
  return { bg: token.bg, fg: token.text };
}

/** Los botones pequeños delineados de la pantalla llevan el filete del tema, no el del color. */
const QUIET_OUTLINE = { borderColor: "divider" } as const;

/** Las tres acciones de parada que no piden motivo. */
const STOP_ACTIONS = {
  ARRIVED: { send: arriveAtStop, toast: "Llegada registrada", label: "Registrar llegada", icon: <PlaceRounded /> },
  IN_SERVICE: { send: startStopService, toast: "Servicio iniciado", label: "Iniciar servicio", icon: <BuildRounded /> },
  COMPLETED: { send: completeStop, toast: "Parada completada", label: "Completar parada", icon: <CheckRounded /> },
} as const;

/**
 * El espacio de trabajo de un envío: dónde está, qué le va pasando y las acciones que lo mueven.
 *
 * Una ruta propia y no un drawer sobre la lista: un despachador se queda dentro de un viaje
 * durante minutos, y `/trips/{id}` es lo que se pega en un chat cuando alguien pregunta dónde
 * está un camión.
 *
 * Tres consultas y no una. El viaje es lo que se acciona; la línea de tiempo crece todo el día y
 * se lee más de lo que se toca; y el rastreo está detrás de otro permiso, puede consultar a un
 * proveedor externo y es la única lectura de esta pantalla que puede fallar legítimamente
 * mientras el resto funciona.
 */
/** V71: los resultados de una entrega que dejan algo que reclamarle al transportista. */
const SHORTFALL_RESULTS = new Set(["PARTIAL", "REJECTED", "FAILED"]);

export function TripWorkspacePage() {
  const theme = useTheme();
  const isNarrow = useMediaQuery(theme.breakpoints.down("lg"));
  const { tripId } = useParams<{ tripId: string }>();
  const { selected, hasPermission } = useCompany();
  const companyId = selected?.id ?? "";
  const canExecute = hasPermission("planning.trip:execute");
  const canCancel = canExecute || hasPermission("planning.trip:manage");
  /** El rastreo es otra autoridad, así que la tarjeta simplemente no está para un rol sin él: ni
   * gris, ni pedida y escondida. El endpoint aplica la misma regla; esto solo evita un 403 en
   * cada visita para roles que nunca van a tenerlo. */
  const canMonitor = hasPermission("monitoring.transport:read");
  /** Lo que cuesta un envío también es su propia autoridad, y por una razón más afilada que la del
   * rastreo: es información comercial, y una instalación puede querer que un despachador saque el
   * día sin ver cuánto vale. */
  const canReadCost = hasPermission("rates.trip_cost:read");
  const canManageCost = hasPermission("rates.trip_cost:manage");
  /** Ofertar es una tercera autoridad, y comercialmente sensible por lo mismo que el costeo: una
   * oferta lleva precio. Separada de `planning.trip:manage`, porque colocar una carga con un
   * transportista y armar el plan son trabajos distintos. */
  const canReadTenders = hasPermission("planning.tender:read");
  const canManageTenders = hasPermission("planning.tender:manage");
  /** ADR-013 §4: despachar por encima de la confirmación del almacén es su propia autoridad. */
  const canOverrideDispatch = hasPermission(DISPATCH_OVERRIDE_PERMISSION);
  /** Los documentos de un envío son los de sus pedidos (ADR-015): el endpoint pide además
   * `orders.order:read`, así que sin él la tarjeta no se pide. */
  const canReadOrders = hasPermission("orders.order:read");
  /** V71: un faltante o una incidencia se reclaman al transportista desde aquí, ya prellenado. */
  const canClaim = hasPermission("settlement.claim:manage");
  // V73: la huella de carbono del viaje.
  const canReadEmissions = hasPermission("settlement.emission:read");
  const queryClient = useQueryClient();

  const queryKey = tripQueryKeys.detail(companyId, tripId);
  const tripQuery = useTripDetail(companyId, tripId);

  const eventsQueryKey = ["trip-events", companyId, tripId];
  const eventsQuery = useQuery({
    queryKey: eventsQueryKey,
    queryFn: ({ signal }) => fetchTripEvents(companyId, tripId as string, signal),
    enabled: companyId !== "" && tripId !== undefined,
  });

  // Un despliegue sin feed no debería gastar tres viajes por visita en volver a descubrirlo: el
  // hook no reintenta.
  const trackingQuery = useTripTracking(companyId, tripId, canMonitor);

  /** Cómo salió el envío y qué dijo el almacén (ADR-013). También trae el modo de despacho de la
   * empresa, que es lo que decide si "Despachar" es un despacho normal o un override. Un fallo
   * aquí no rompe la pantalla: sin modo conocido se despacha normal y el servidor decide. */
  const warehouseQueryKey = tripQueryKeys.warehouse(companyId, tripId);
  const warehouseQuery = useTripWarehouse(companyId, tripId);

  /** La hora real que aporta el operador, vacía por defecto: vacío significa "ahora". */
  const [occurredAt, setOccurredAt] = useState("");
  const [selectedStopId, setSelectedStopId] = useState<string | null>(null);
  const [showDriverDrawer, setShowDriverDrawer] = useState(false);
  const [mobileTab, setMobileTab] = useState<"map" | "stops">("stops");
  /** Cuál de los drawers de "algo fue mal" está abierto. Un estado y no tres booleanos: los tres
   * flujos comparten formulario, y una forma que no puede representar dos a la vez es una forma
   * que no puede abrir dos a la vez. */
  const [problem, setProblem] = useState<{ mode: TripProblemMode; stopId?: string; stopLabel?: string } | null>(null);
  /** La entrega que se está registrando o corrigiendo. Lleva las etiquetas que el drawer imprime
   * para que no necesite una segunda consulta, y el registro existente cuando es una corrección. */
  const [delivery, setDelivery] = useState<{
    stopId: string; stopLabel: string; orderId: string; orderNumber: string; existing?: OrderDeliveryView;
    earliestDeliveredAt?: string | null;
  } | null>(null);
  const [evidenceFor, setEvidenceFor] = useState<{
    deliveryId: string; orderNumber: string; stopLabel: string; result: OrderDeliveryView["result"];
  } | null>(null);
  /** V88: el video de una entrega o de una incidencia que se está viendo. */
  const [video, setVideo] = useState<{
    title: string; fallbackName: string; load: (signal: AbortSignal) => Promise<DownloadedFile>;
  } | null>(null);
  /** ADR-029: el pedido de una parada cuyo enlace de seguimiento se está compartiendo. */
  const [shareFor, setShareFor] = useState<{ orderId: string; orderNumber: string; stopLabel: string } | null>(null);
  const canShareTracking = useCanShareTracking();
  /** Otra fecha para un pedido del viaje, mientras el viaje no haya salido (sale de él). */
  const [rescheduleFor, setRescheduleFor] = useState<RescheduleTarget | null>(null);
  const canRescheduleOrders = hasPermission("orders.order:manage");
  const [busy, setBusy] = useState(false);

  const detail: TripDetailView | undefined = tripQuery.data;

  const mapOrigin = useMemo<TripStopMapOrigin | null>(() => {
    if (!detail || !detail.trip.originId) return null;
    return {
      latitude: detail.trip.originLatitude,
      longitude: detail.trip.originLongitude,
      label: detail.trip.originName ?? detail.trip.originCode ?? t("Origen"),
    };
  }, [detail]);

  const mapStops = useMemo<TripStopMapStop[]>(
    () => (detail?.stops ?? []).map((stop) => ({
      id: stop.destinationId,
      sequence: stop.sequence,
      latitude: stop.latitude,
      longitude: stop.longitude,
      label: stop.destinationName ?? stop.destinationCode ?? "",
    })),
    [detail],
  );

  /**
   * El marcador del vehículo, dibujado solo mientras el envío está de verdad fuera. Una posición
   * guardada esta mañana sobre un viaje que ya volvió es un hecho cierto y un pin engañoso, así
   * que el mapa la enseña mientras significa "aquí está" y la tarjeta la sigue reportando con su
   * antigüedad en cualquier caso.
   */
  const mapVehicle = useMemo<TripStopMapVehicle | null>(() => {
    const tracking = trackingQuery.data;
    if (!tracking?.trackable || !tracking.lastPosition) return null;
    return {
      latitude: tracking.lastPosition.latitude,
      longitude: tracking.lastPosition.longitude,
      label: tracking.vehicleLicensePlate ?? tracking.vehicleCode ?? tracking.shipmentNumber,
    };
  }, [trackingQuery.data]);

  /** ADR-036: el riesgo de retraso predicho de cada parada pendiente. Solo para un viaje que todavía
   * va a salir o está en ruta, y solo si la persona puede leer el copiloto y el monitoreo. Informa:
   * no cambia el viaje ni avisa al cliente. */
  const riskEligible = !!detail && ["CONFIRMED", "READY_FOR_DISPATCH", "IN_TRANSIT"].includes(detail.trip.status)
    && canReadDelayRisk(hasPermission);
  // Solo este viaje (E2): el resto del día no se dibuja aquí.
  const delayRisk = useDelayRisk(companyId, detail?.trip.planningDate ?? null, riskEligible, undefined,
    { tripId: detail?.trip.id });
  const stopRisks = useMemo(() => {
    const tripRisk = detail ? delayRisk.byTrip.get(detail.trip.id) : undefined;
    return new Map((tripRisk?.stops ?? []).map((stop) => [stop.stopId, stop] as const));
  }, [delayRisk.byTrip, detail]);

  function refresh() {
    void queryClient.invalidateQueries({ queryKey });
    // Toda escritura de este módulo añade a la línea de tiempo, así que nunca se refresca sola.
    void queryClient.invalidateQueries({ queryKey: eventsQueryKey });
    // El rastreo se refresca también, no porque una escritura produzca posiciones —nada en eTMS
    // lo hace— sino porque despachar y completar cambian si el envío está en la carretera, y la
    // tarjeta dice algo distinto en cada caso.
    void queryClient.invalidateQueries({ queryKey: tripQueryKeys.tracking(companyId, tripId) });
    // Despachar cambia la fuente de salida y la verificación que enseña la tarjeta del almacén.
    void queryClient.invalidateQueries({ queryKey: warehouseQueryKey });
    // La lista de detrás enseña el mismo estado: dejarla obsoleta significa que quien vuelva
    // atrás vea como "listo" un viaje que acaba de despachar.
    void queryClient.invalidateQueries({ queryKey: ["trips", companyId] });
  }

  /**
   * Cada transición sigue los mismos cinco pasos, así que comparten función: confirmar, mandar la
   * versión desde la que se pintó la pantalla, avisar, refrescar y traducir un rechazo al
   * vocabulario de planificación. `busy` es lo que impide que un doble clic produzca una segunda
   * petición: el backend contestaría el reintento de forma idempotente, pero un spinner es mejor
   * respuesta que una carrera.
   */
  async function run(action: (version: number, at: string | null) => Promise<unknown>, successMessage: string) {
    if (!detail || busy) return;
    setBusy(true);
    try {
      await action(detail.trip.version, toInstant(occurredAt));
      setOccurredAt("");
      notifySuccess(successMessage, detail.trip.shipmentNumber);
      refresh();
    } catch (error) {
      notifyError(t("No se pudo completar la acción"), describePlanningError(error as ApiError));
    } finally {
      setBusy(false);
    }
  }

  async function markReady() {
    if (!detail) return;
    const confirmed = await confirmDialog({
      title: t("¿Marcar el envío como listo?"),
      text: t("{{number}} queda listo para despacho.", { number: detail.trip.shipmentNumber }),
      confirmLabel: t("Marcar listo"),
    });
    if (!confirmed) return;
    await run((version, at) => markTripReady(companyId, detail.trip.id, { version, occurredAt: at }), t("Envío listo"));
  }

  const dispatchAction = dispatchActionFor(warehouseQuery.data?.dispatchConfirmationMode, canOverrideDispatch);

  /**
   * El despacho normal. Si la empresa exige la confirmación del almacén y la pantalla no lo sabía
   * (la tarjeta del almacén no cargó, o el modo cambió mientras tanto), el servidor responde 409
   * con `dispatch-requires-external-confirmation` y aquí se ofrece el override, solo a quien
   * tiene el permiso.
   */
  async function dispatch() {
    if (!detail || busy) return;
    if (dispatchAction === "OVERRIDE") {
      await dispatchWithOverride();
      return;
    }
    const confirmed = await confirmDialog({
      title: t("¿Despachar el envío?"),
      text: t("{{number}} sale a ruta.", { number: detail.trip.shipmentNumber }),
      confirmLabel: t("Despachar"),
    });
    if (!confirmed) return;

    setBusy(true);
    let offerOverride = false;
    try {
      await dispatchTrip(companyId, detail.trip.id, { version: detail.trip.version, occurredAt: toInstant(occurredAt) });
      setOccurredAt("");
      notifySuccess(t("Envío despachado"), detail.trip.shipmentNumber);
      refresh();
    } catch (error) {
      if (isExternalConfirmationRequired(error)) {
        // El modo de la empresa no era el que enseñaba la pantalla: se refresca la tarjeta.
        void queryClient.invalidateQueries({ queryKey: warehouseQueryKey });
        offerOverride = canOverrideDispatch;
      }
      if (!offerOverride) {
        notifyError(t("No se pudo despachar"), describeDispatchError(error as ApiError, false));
      }
    } finally {
      setBusy(false);
    }
    if (offerOverride) await dispatchWithOverride();
  }

  /**
   * ADR-013 §4: despachar a mano en una empresa `EXTERNAL_REQUIRED`. El motivo se pide dentro de
   * la confirmación —es la confirmación— y queda como `OPERATOR_OVERRIDE` en el envío. Un 403
   * aquí significa que falta `planning.trip:dispatch-override`, y el mensaje lo nombra.
   */
  async function dispatchWithOverride() {
    if (!detail) return;
    const reason = normalizeOverrideReason(await promptDialog({
      title: t("¿Despachar sin la confirmación del almacén?"),
      text: t("En esta empresa la salida de {{number}} la confirma el almacén (WMS). Si despachas ahora queda registrado como override, con tu usuario y este motivo.", { number: detail.trip.shipmentNumber }),
      inputLabel: t("Motivo del override"),
      required: true,
      maxLength: OVERRIDE_REASON_MAX_LENGTH,
      confirmLabel: t("Despachar con override"),
      dangerous: true,
    }));
    if (reason === null) return;

    setBusy(true);
    try {
      await dispatchTrip(companyId, detail.trip.id, {
        version: detail.trip.version, occurredAt: toInstant(occurredAt), overrideReason: reason,
      });
      setOccurredAt("");
      notifySuccess(t("Envío despachado con override"), detail.trip.shipmentNumber);
      refresh();
    } catch (error) {
      notifyError(t("No se pudo despachar"), describeDispatchError(error as ApiError, true));
    } finally {
      setBusy(false);
    }
  }

  async function complete() {
    if (!detail) return;
    const confirmed = await confirmDialog({
      title: t("¿Completar el envío?"),
      text: t("{{number}} se cierra. No se puede deshacer.", { number: detail.trip.shipmentNumber }),
      confirmLabel: t("Completar"),
      // Terminal e irreversible: el mismo trato que cualquier acción destructiva de la app.
      dangerous: true,
    });
    if (!confirmed) return;
    await run((version, at) => completeTrip(companyId, detail.trip.id, { version, occurredAt: at }), t("Envío completado"));
  }

  /**
   * La cancelación pide el motivo *dentro* de la confirmación y no después. El backend lo exige
   * para un viaje que alguna vez estuvo confirmado —que es todo viaje alcanzable desde esta
   * pantalla— así que un diálogo que confirmara primero y preguntara después sería un viaje de
   * ida y vuelta a un 400.
   */
  async function cancel() {
    if (!detail || busy) return;
    const reason = await promptDialog({
      title: t("¿Cancelar el envío?"),
      text: t("{{number}} quedará cancelado. Di por qué.", { number: detail.trip.shipmentNumber }),
      inputLabel: t("Motivo"),
      required: true,
      maxLength: 500,
      confirmLabel: t("Cancelar envío"),
      dangerous: true,
    });
    if (reason === null) return;

    setBusy(true);
    try {
      await cancelTrip(companyId, detail.trip.id, { version: detail.trip.version, reason });
      notifySuccess(t("Envío cancelado"), detail.trip.shipmentNumber);
      refresh();
    } catch (error) {
      notifyError(t("No se pudo completar la acción"), describePlanningError(error as ApiError));
    } finally {
      setBusy(false);
    }
  }

  /**
   * Las tres acciones de parada que no piden motivo. Comparten la forma de `run` pero no su
   * firma: una acción de parada no manda `version` —el backend las serializa con el bloqueo de
   * fila del viaje— y lleva la misma hora aportada por el operador que las acciones de viaje, de
   * modo que registrar una llegada de las 11:04 desde un escritorio a las 11:40 funciona igual
   * que para una salida.
   */
  async function runStopAction(stop: TripStopView, outcome: keyof typeof STOP_ACTIONS) {
    if (!detail || busy) return;
    const action = STOP_ACTIONS[outcome];
    setBusy(true);
    try {
      await action.send(companyId, detail.trip.id, stop.id, { occurredAt: toInstant(occurredAt), notes: null });
      setOccurredAt("");
      notifySuccess(t(action.toast), stop.destinationName ?? stop.destinationCode ?? "");
      refresh();
    } catch (error) {
      notifyError(t("No se pudo completar la acción"), describePlanningError(error as ApiError));
    } finally {
      setBusy(false);
    }
  }

  /**
   * Saltar una parada, marcarla fallida y reportar una incidencia del viaje acaban aquí: el
   * drawer recoge un motivo tipado y una frase, y a cuál de los tres endpoints van es lo que
   * recuerda `problem.mode`. El drawer se queda abierto ante un rechazo, con el mensaje dentro,
   * para que un despachador que eligió un motivo que el servidor rechazó no pierda lo que escribió.
   */
  async function submitProblem(values: TripProblemValues) {
    if (!detail || problem === null) return;
    const { mode, stopId } = problem;
    try {
      if (mode === "report") {
        await reportTripException(companyId, detail.trip.id, {
          tripStopId: values.tripStopId,
          exceptionType: values.exceptionType,
          occurredAt: toInstant(occurredAt),
          notes: values.notes,
        });
      } else {
        const call = mode === "skip" ? skipStop : failStop;
        await call(companyId, detail.trip.id, stopId as string, {
          occurredAt: toInstant(occurredAt),
          exceptionType: values.exceptionType,
          notes: values.notes,
        });
      }
    } catch (error) {
      // Se relanza como Error plano para que el drawer pinte la frase del servidor en su propia
      // alerta, y no como un toast detrás de un modal que nadie puede leer.
      throw new Error(describePlanningError(error as ApiError));
    }
    setProblem(null);
    setOccurredAt("");
    notifySuccess(t("Registrado"), detail.trip.shipmentNumber);
    refresh();
  }

  async function submitDelivery(values: DeliveryValues) {
    if (!detail || delivery === null) return;
    try {
      await recordDelivery(companyId, detail.trip.id, delivery.stopId, delivery.orderId, {
        result: values.result,
        deliveredAt: values.deliveredAt === null ? null : toInstant(values.deliveredAt),
        receiverName: values.receiverName,
        receiverDocument: values.receiverDocument,
        notes: values.notes,
        // V45: null cuando el operador no registró cantidades. Se manda tal cual - convertirlo a
        // ceros aquí sería inventar un faltante.
        quantities: values.quantities,
      });
    } catch (error) {
      throw new Error(describePlanningError(error as ApiError));
    }
    setDelivery(null);
    notifySuccess(t("Entrega registrada"), delivery.orderNumber);
    refresh();
  }

  async function submitEvidence(values: DeliveryEvidenceValues) {
    if (!detail || evidenceFor === null) return;
    try {
      await uploadDeliveryEvidence(companyId, detail.trip.id, evidenceFor.deliveryId, {
        evidenceType: values.evidenceType,
        capturedAt: values.capturedAt === null ? null : toInstant(values.capturedAt),
        file: values.file,
      });
    } catch (error) {
      throw new Error(describePlanningError(error as ApiError));
    }
    setEvidenceFor(null);
    notifySuccess(t("Prueba adjuntada"), evidenceFor.orderNumber);
    refresh();
  }

  /**
   * Trae un artefacto y se lo pasa al navegador para guardarlo.
   *
   * Por la API y no por un enlace, porque estos bytes no tienen dirección a la que llegar: la
   * petición lleva el bearer token y la cabecera de empresa como todas las demás, y la URL del
   * blob se revoca en cuanto el clic sintético tomó su propia referencia.
   */
  async function downloadEvidence(deliveryId: string, evidence: DeliveryEvidenceView) {
    if (!detail) return;
    try {
      const downloaded = await downloadDeliveryEvidence(companyId, detail.trip.id, deliveryId, evidence.id);
      const url = URL.createObjectURL(downloaded.blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = downloaded.fileName ?? evidence.originalFilename ?? `evidencia-${evidence.id}`;
      link.click();
      URL.revokeObjectURL(url);
    } catch (error) {
      notifyError(t("No se pudo completar la acción"), describePlanningError(error as ApiError));
    }
  }

  /** Cerrar una incidencia. La nota la exige la API y se pide dentro de la confirmación por la
   * misma razón que el motivo de cancelación. */
  async function resolveProblem(exception: TripExceptionView) {
    if (!detail || busy) return;
    const notes = await promptDialog({
      title: t("¿Resolver la incidencia?"),
      text: enumLabel("tripExceptionType", exception.exceptionType),
      inputLabel: t("Cómo se resolvió"),
      required: true,
      maxLength: 1000,
      confirmLabel: t("Resolver"),
    });
    if (notes === null) return;

    setBusy(true);
    try {
      await resolveTripException(companyId, detail.trip.id, exception.id, { notes });
      notifySuccess(t("Incidencia resuelta"));
      refresh();
    } catch (error) {
      notifyError(t("No se pudo completar la acción"), describePlanningError(error as ApiError));
    } finally {
      setBusy(false);
    }
  }

  if (tripQuery.isPending) return <LoadingState label={t("Cargando el envío...")} />;
  if (tripQuery.isError || !detail) {
    return (
      <ErrorState
        message={describeApiError(tripQuery.error as ApiError)}
        onRetry={() => void tripQuery.refetch()}
      />
    );
  }

  const { trip, stops, assignments, deliveries, exceptions } = detail;
  const can = (status: string) => trip.allowedTransitions.includes(status as never);
  const openExceptions = exceptions.filter((exception) => exception.status === "OPEN");

  /** Las entregas de una parada, indexadas por pedido: la respuesta viene plana a propósito
   * porque una pantalla la agrupa por parada y otra por pedido, y las dos claves están ahí. */
  const deliveriesByStop = (stopId: string) => deliveries.filter((entry) => entry.tripStopId === stopId);
  // V75: a qué distancia del destino se pulsó «Llegué», de la misma historia que se pinta abajo.
  const arrivalDistances = arrivalDistanceByStop(eventsQuery.data ?? []);
  const orderNumbers = new Map(assignments.map((assignment) => [assignment.orderId, assignment.orderNumber]));

  return (
    <>
      <Button
        component={Link} to="/trips" size="small"
        startIcon={<ArrowBackRounded sx={{ fontSize: "16px !important" }} />}
        sx={{ mb: 1.5, ml: -1, fontWeight: 700 }}
      >
        {t("Volver a viajes")}
      </Button>

      <PageHeader
        title={trip.shipmentNumber}
        subtitle={`${trip.originName ?? trip.originCode ?? ""} · ${fmtDate(trip.planningDate)}`}
        meta={
          <>
            <StatusChip label={enumLabel("tripStatus", trip.status)} tone={TRIP_STATUS_TONE[trip.status]} variant="solid" />
            {openExceptions.length > 0 && (
              <StatusChip tone="overdue" label={t("{{count}} incidencias", { count: openExceptions.length })} />
            )}
          </>
        }
        onRefresh={refresh}
        refreshing={tripQuery.isFetching}
        actions={
          <Box sx={{ display: "flex", flexWrap: "wrap", gap: 1, alignItems: "center" }}>
            {canExecute && (
              <>
                {/* La hora la aporta el operador y vale para la siguiente acción que pulse:
                    vacía significa "ahora", que es lo que hace un despachador en vivo. */}
                <DateTimeInput
                  size="small" label={t("Hora real")}
                  value={occurredAt} onChange={(v) => setOccurredAt(v)}
                  sx={{ width: 215 }}
                />
                {/* Los botones se pintan desde `allowedTransitions`, que decide el servidor. Un
                    switch sobre `status` sería una segunda copia del ciclo de vida. */}
                {can("READY_FOR_DISPATCH") && (
                  <Button variant="outlined" startIcon={<FlagRounded />} disabled={busy} onClick={() => void markReady()}>
                    {t("Marcar listo")}
                  </Button>
                )}
                {can("IN_TRANSIT") && dispatchAction === "DIRECT" && (
                  <Button variant="contained" startIcon={<PlayArrowRounded />} disabled={busy} onClick={() => void dispatch()}>
                    {t("Despachar")}
                  </Button>
                )}
                {/* EXTERNAL_REQUIRED: la salida la confirma el almacén. El override solo se ofrece
                    a quien tiene el permiso; el resto ve que el envío espera al WMS. */}
                {can("IN_TRANSIT") && dispatchAction === "OVERRIDE" && (
                  <Tooltip title={t("La salida la confirma el almacén (WMS). Despachar ahora exige un motivo.")}>
                    <span>
                      <Button variant="contained" color="warning" startIcon={<PlayArrowRounded />} disabled={busy} onClick={() => void dispatch()}>
                        {t("Despachar con override")}
                      </Button>
                    </span>
                  </Tooltip>
                )}
                {can("IN_TRANSIT") && dispatchAction === "WAIT_FOR_WAREHOUSE" && (
                  <Chip
                    icon={<HourglassTopRounded />}
                    color="info" variant="outlined"
                    label={t("Esperando confirmación del almacén")}
                  />
                )}
                {can("COMPLETED") && (
                  <Button variant="contained" color="success" startIcon={<DoneAllRounded />} disabled={busy} onClick={() => void complete()}>
                    {t("Completar")}
                  </Button>
                )}
                <Button
                  variant="outlined" color="warning" startIcon={<ReportProblemOutlined />}
                  onClick={() => setProblem({ mode: "report" })}
                >
                  {t("Reportar")}
                </Button>
              </>
            )}
            {/* V82: el chat con el transportista del viaje, con lo que aún no se leyó. */}
            <TripChatButton companyId={companyId} tripId={trip.id} shipmentNumber={trip.shipmentNumber} canWrite={canExecute} />
            {/* La hoja de ruta se abre en otra pestaña: imprimirla no saca a nadie del viaje. */}
            <Button
              component={Link} to={`/trips/${trip.id}/print`} target="_blank" rel="noopener"
              variant="outlined" color="inherit" sx={QUIET_OUTLINE} startIcon={<PrintRounded />}
            >
              {t("Imprimir hoja de ruta")}
            </Button>
            {canCancel && can("CANCELLED") && (
              <Button variant="outlined" color="error" startIcon={<CancelRounded />} disabled={busy} onClick={() => void cancel()}>
                {t("Cancelar")}
              </Button>
            )}
          </Box>
        }
      />

      <Box sx={{
        display: "grid", gap: 2, alignItems: "start",
        gridTemplateColumns: { xs: "1fr", lg: "minmax(0, 7fr) minmax(0, 5fr)" },
      }}>
        {/* Columna izquierda: el envío, sus paradas y lo que le fue pasando — lo que se acciona. */}
        <Box sx={{ display: "grid", gap: 2, minWidth: 0 }}>
          <WorkspaceCard
            icon={<LocalShippingOutlined />}
            title={t("Envío")}
            actions={canExecute && trip.status !== "COMPLETED" && trip.status !== "CANCELLED" && (
              <Button
                size="small" variant="outlined" color="inherit" sx={QUIET_OUTLINE}
                startIcon={<BadgeRounded />} onClick={() => setShowDriverDrawer(true)}
              >
                {t("Conductor")}
              </Button>
            )}
          >
            <DetailGrid columns={3}>
              <DetailItem label={t("Plan")} value={trip.planNumber} />
              <DetailItem label={t("Vehículo")} value={trip.vehicleCode ? `${trip.vehicleCode} · ${trip.vehicleLicensePlate}` : null} />
              <DetailItem label={t("Transportista")} value={trip.carrierName ?? t("Flota propia")} />
              <DetailItem
                label={t("Conductor")}
                value={trip.driverName ? (
                  <Box sx={{ display: "flex", alignItems: "center", gap: 0.75, flexWrap: "wrap" }}>
                    {trip.driverName}
                    {trip.driverLicenseStatus && trip.driverLicenseStatus !== "VALID" && (
                      <StatusChip
                        tone={trip.driverLicenseStatus === "EXPIRED" ? "overdue" : "inProgress"}
                        label={enumLabel("driverLicenseStatus", trip.driverLicenseStatus)}
                      />
                    )}
                  </Box>
                ) : null}
              />
              <DetailItem label={t("Teléfono")} value={trip.driverPhone} />
              <DetailItem label={t("Ruta")} value={trip.routeName ?? trip.routeCode} />
              <DetailItem label={t("Salida planificada")} value={trip.plannedDepartureAt ? fmtDateTime(trip.plannedDepartureAt) : null} />
              <DetailItem label={t("Salida real")} value={trip.actualDepartureAt ? fmtDateTime(trip.actualDepartureAt) : null} />
              <DetailItem label={t("Cierre")} value={trip.actualCompletionAt ? fmtDateTime(trip.actualCompletionAt) : null} />
            </DetailGrid>
            {trip.cancelReason && (
              <Alert severity="error" sx={{ mt: 2 }}>{trip.cancelReason}</Alert>
            )}
            {/* V72: los papeles del vehículo y del conductor en la fecha del viaje. Uno que bloquea
                ya impidió asignarlos; si aparece aquí es que venció después, y el despacho lo frena. */}
            {(detail.compliance ?? []).length > 0 && (
              <Box sx={{ mt: 2, display: "grid", gap: 0.75 }} aria-label={t("Documentos de flota")}>
                {(detail.compliance ?? []).map((finding) => (
                  <Alert key={`${finding.subjectId}-${finding.documentType}`}
                    severity={finding.blocking ? "error" : "warning"} variant="outlined" sx={{ py: 0 }}>
                    {findingText(finding)}
                    {finding.blocking ? ` · ${t("Bloquea el despacho")}` : ""}
                  </Alert>
                ))}
              </Box>
            )}
          </WorkspaceCard>

          {isNarrow && (
            <Tabs
              value={mobileTab}
              onChange={(_e, value: "map" | "stops") => setMobileTab(value)}
              variant="fullWidth"
              sx={{ borderBottom: "1px solid", borderColor: "divider" }}
            >
              <Tab value="stops" label={t("Paradas")} />
              <Tab value="map" label={t("Mapa")} />
            </Tabs>
          )}

          {(!isNarrow || mobileTab === "map") && (
            <WorkspaceCard icon={<MapOutlined />} title={t("Recorrido")}>
              <Box sx={{ borderRadius: `${R.md}px`, overflow: "hidden" }}>
                <TripStopMap
                  origin={mapOrigin}
                  stops={mapStops}
                  vehicle={mapVehicle}
                  selectedStopId={selectedStopId}
                  onSelectStop={setSelectedStopId}
                  height={300}
                />
              </Box>
            </WorkspaceCard>
          )}

          {(!isNarrow || mobileTab === "stops") && (
            <WorkspaceCard icon={<PlaceOutlined />} title={t("Paradas")} maxHeight={350}>
              {stops.length === 0 ? (
                <Alert severity="info">{t("Este viaje todavía no tiene paradas.")}</Alert>
              ) : (
                <Box sx={{ display: "grid", gap: 1.5 }}>
                  {stops.map((stop) => {
                    const window = formatServiceWindow(stop.serviceWindowStart, stop.serviceWindowEnd);
                    const stopLabel = stop.destinationName ?? stop.destinationCode ?? stop.destinationId;
                    const stopDeliveries = deliveriesByStop(stop.id);
                    const selected = stop.destinationId === selectedStopId;
                    const allows = (outcome: string) => stop.allowedExecutionTransitions.includes(outcome as never);
                    const stopAssignments = assignments.filter((a) => a.destinationId === stop.destinationId);
                    const badge = stopBadgeColors(theme.palette.mode, STOP_EXECUTION_TONE[stop.executionStatus]);

                    return (
                      <Paper
                        key={stop.id}
                        variant="outlined"
                        onClick={() => setSelectedStopId(stop.destinationId)}
                        sx={{
                          p: 1.5, cursor: "pointer", borderRadius: `${R.md}px`,
                          // El borde seleccionado suma medio píxel: se compensa en el padding para
                          // que la tarjeta no salte al pulsarla.
                          border: selected ? "1.5px solid" : "1px solid",
                          borderColor: selected ? "primary.main" : "divider",
                          ...(selected ? { p: "11.5px" } : {}),
                          bgcolor: "background.paper",
                        }}
                      >
                        <Box sx={{ display: "flex", alignItems: "flex-start", gap: 1.25, flexWrap: "wrap" }}>
                          <Box aria-hidden sx={{
                            width: 26, height: 26, borderRadius: "50%", flexShrink: 0, display: "grid", placeItems: "center",
                            bgcolor: badge.bg, color: badge.fg, fontWeight: 800, fontSize: 12.5,
                            fontVariantNumeric: "tabular-nums",
                          }}>
                            {stop.sequence}
                          </Box>
                          <Box sx={{ flex: 1, minWidth: 160 }}>
                            <Typography variant="body2" sx={{ fontWeight: 700, lineHeight: 1.3 }}>{stopLabel}</Typography>
                            <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                              {[stop.address, window].filter(Boolean).join(" · ") || stop.destinationCode}
                            </Typography>
                            {/* V75: lo mismo que lee el transportista en el portal al llegar. */}
                            {(stop.contactName || stop.contactPhone) && (
                              <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                                {t("Recibe")}: {[stop.contactName, stop.contactPhone].filter(Boolean).join(" · ")}
                              </Typography>
                            )}
                            {stop.deliveryInstructions && (
                              <Typography variant="caption" color="text.secondary" sx={{ display: "block", fontStyle: "italic" }}>
                                {stop.deliveryInstructions}
                              </Typography>
                            )}
                          </Box>
                          {stopRisks.get(stop.id)?.probability != null && (() => {
                            const risk = stopRisks.get(stop.id)!;
                            return (
                              <DelayRiskBadge probability={risk.probability} band={risk.band}
                                provenance={risk.provenance} sampleSize={risk.sampleSize} factors={risk.factors}
                                expectedDelayMinutes={risk.expectedDelayMinutes} />
                            );
                          })()}
                          <StatusChip
                            label={enumLabel("stopExecutionStatus", stop.executionStatus)}
                            tone={STOP_EXECUTION_TONE[stop.executionStatus]}
                          />
                        </Box>

                        {(stop.actualArrivalAt || stop.actualDepartureAt || stop.dwellMinutes !== null) && (
                          <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 0.75, fontVariantNumeric: "tabular-nums" }}>
                            {stop.actualArrivalAt && `${t("Llegada")} ${fmtTime(stop.actualArrivalAt)}`}
                            {stop.actualDepartureAt && ` · ${t("Salida")} ${fmtTime(stop.actualDepartureAt)}`}
                            {stop.dwellMinutes !== null && ` · ${t("Permanencia")} ${fmtMinutes(stop.dwellMinutes)}`}
                          </Typography>
                        )}
                        {arrivalDistances.has(stop.id) && (
                          <Tooltip title={arrivalDistanceHint()}>
                            <Typography
                              variant="caption"
                              sx={{
                                display: "block", width: "fit-content", fontWeight: 600, fontVariantNumeric: "tabular-nums",
                                color: (arrivalDistances.get(stop.id) ?? 0) > FAR_FROM_STOP_KM ? "warning.main" : "text.secondary",
                              }}
                            >
                              {t("Llegó a {{distance}} del destino", { distance: fmtDistance(arrivalDistances.get(stop.id) ?? 0) })}
                            </Typography>
                          </Tooltip>
                        )}

                        {stop.executionNotes && (
                          <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
                            {stop.executionNotes}
                          </Typography>
                        )}

                        {/* V82: la constancia de entrega imprimible, cuando ya hay algo registrado. */}
                        {stopDeliveries.length > 0 && (
                          <Button
                            component={Link} to={`/trips/${trip.id}/stops/${stop.id}/pod`} target="_blank" rel="noopener"
                            size="small" startIcon={<PrintRounded />} onClick={(event) => event.stopPropagation()}
                            sx={{ mt: 0.5, textTransform: "none" }}
                          >
                            {t("Constancia de entrega")}
                          </Button>
                        )}

                        {/* Los pedidos de esta parada y qué se entregó de cada uno. Un pedido sin
                            entrega registrada simplemente no tiene entrada: aquí no se inventa
                            un estado "pendiente" que el backend no tiene. */}
                        {stopAssignments.length > 0 && (
                          <Box sx={{ mt: 1.25, display: "grid", gap: 0.75 }}>
                            {stopAssignments.map((assignment) => {
                              const recorded = stopDeliveries.find((entry) => entry.orderId === assignment.orderId);
                              return (
                                <Box
                                  key={assignment.assignmentId}
                                  sx={(th) => ({
                                    display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap",
                                    minHeight: 36, px: 1.25, py: 0.25, borderRadius: `${R.sm}px`,
                                    bgcolor: neutralSoft(th.palette.mode === "dark"),
                                  })}
                                >
                                  <Inventory2Outlined aria-hidden sx={{ fontSize: 15, color: "text.secondary" }} />
                                  <Typography variant="body2" sx={{ fontWeight: 700, minWidth: 90, fontVariantNumeric: "tabular-nums" }}>
                                    {assignment.orderNumber}
                                  </Typography>
                                  {recorded ? (
                                    <>
                                      <StatusChip
                                        label={enumLabel("deliveryResult", recorded.result)}
                                        tone={DELIVERY_RESULT_TONE[recorded.result]}
                                      />
                                      {recorded.receiverName && (
                                        <Typography variant="caption" color="text.secondary">{recorded.receiverName}</Typography>
                                      )}
                                      {/* V75: qué productos rechazó el cliente, en la unidad de cada uno. */}
                                      {recorded.lines && recorded.lines.some((line) => line.quantityRefused > 0) && (
                                        <Typography variant="caption" color="error.main" sx={{ fontWeight: 600, fontVariantNumeric: "tabular-nums" }}>
                                          {t("Rechazó")}: {recorded.lines
                                            .filter((line) => line.quantityRefused > 0)
                                            .map((line) => `${fmtQuantity(line.quantityRefused)} ${line.uom} ${line.materialCode ?? ""}`.trim())
                                            .join(" · ")}
                                        </Typography>
                                      )}
                                      {/* Quién lo registró (V70): la oficina o el transportista desde el portal. */}
                                      <Typography variant="caption" color={recorded.source === "CARRIER_PORTAL" ? "info.main" : "text.secondary"}
                                        sx={{ fontWeight: recorded.source === "CARRIER_PORTAL" ? 700 : 400 }}>
                                        {[enumLabel("transportEventSource", recorded.source), recorded.recordedByName].filter(Boolean).join(" · ")}
                                      </Typography>
                                      {recorded.evidence.map((evidence) => evidence.evidenceType === "VIDEO" ? (
                                        <Tooltip key={evidence.id} title={t("Ver video")}>
                                          <IconButton
                                            size="small" color="primary"
                                            onClick={(e) => {
                                              e.stopPropagation();
                                              setVideo({
                                                title: `${t("Video de la entrega")} · ${assignment.orderNumber}`,
                                                fallbackName: evidence.originalFilename ?? `video-${evidence.id}`,
                                                load: () => downloadDeliveryEvidence(companyId, trip.id, recorded.id, evidence.id),
                                              });
                                            }}
                                            aria-label={t("Ver video")}
                                          >
                                            <PlayCircleRounded fontSize="small" />
                                          </IconButton>
                                        </Tooltip>
                                      ) : (
                                        <Tooltip key={evidence.id} title={evidence.originalFilename ?? enumLabel("evidenceType", evidence.evidenceType)}>
                                          <IconButton
                                            size="small"
                                            onClick={(e) => { e.stopPropagation(); void downloadEvidence(recorded.id, evidence); }}
                                            aria-label={t("Descargar la prueba")}
                                          >
                                            <DownloadRounded fontSize="small" />
                                          </IconButton>
                                        </Tooltip>
                                      ))}
                                    </>
                                  ) : (
                                    <Typography variant="caption" color="text.disabled">{t("Sin registrar")}</Typography>
                                  )}
                                  <Box sx={{ flex: 1 }} />
                                  {canRescheduleOrders && TRIP_STATUSES_ALLOWING_RESCHEDULE.includes(trip.status) && (
                                    <Tooltip title={t("Reprogramar")}>
                                      <IconButton
                                        size="small"
                                        aria-label={t("Reprogramar {{number}}", { number: assignment.orderNumber })}
                                        onClick={(e) => {
                                          e.stopPropagation();
                                          setRescheduleFor({
                                            id: assignment.orderId,
                                            orderNumber: assignment.orderNumber,
                                            committedShipment: isCommittedTrip(trip.status) ? trip.shipmentNumber : null,
                                          });
                                        }}
                                      >
                                        <EventRepeatRounded fontSize="small" />
                                      </IconButton>
                                    </Tooltip>
                                  )}
                                  {canShareTracking && (
                                    <Tooltip title={t("Compartir seguimiento")}>
                                      <IconButton
                                        size="small"
                                        aria-label={`${t("Compartir seguimiento")} ${assignment.orderNumber}`}
                                        onClick={(e) => {
                                          e.stopPropagation();
                                          setShareFor({ orderId: assignment.orderId, orderNumber: assignment.orderNumber, stopLabel });
                                        }}
                                      >
                                        <ShareRounded fontSize="small" />
                                      </IconButton>
                                    </Tooltip>
                                  )}
                                  {canExecute && (
                                    <>
                                      <Tooltip title={recorded ? t("Corregir la entrega") : t("Registrar la entrega")}>
                                        <IconButton
                                          size="small"
                                          onClick={(e) => {
                                            e.stopPropagation();
                                            setDelivery({
                                              stopId: stop.id, stopLabel,
                                              orderId: assignment.orderId, orderNumber: assignment.orderNumber,
                                              existing: recorded,
                                              // El mismo suelo que aplica el backend: la llegada a
                                              // esta parada, y si aún no se registró, la salida del
                                              // envío. Si no hay ninguna de las dos, no hay suelo.
                                              earliestDeliveredAt: stop.actualArrivalAt ?? trip?.actualDepartureAt ?? null,
                                            });
                                          }}
                                        >
                                          {recorded ? <EditRounded fontSize="small" /> : <InventoryRounded fontSize="small" />}
                                        </IconButton>
                                      </Tooltip>
                                      {recorded && canClaim && trip.carrierId !== null
                                        && SHORTFALL_RESULTS.has(recorded.result) && (
                                        <Tooltip title={t("Abrir reclamo")}>
                                          <IconButton
                                            size="small" component={Link}
                                            to={`/settlement/claims?fromDelivery=${recorded.id}`}
                                            aria-label={t("Abrir reclamo")}
                                            onClick={(e: React.MouseEvent) => e.stopPropagation()}
                                          >
                                            <GavelRounded fontSize="small" />
                                          </IconButton>
                                        </Tooltip>
                                      )}
                                      {recorded && (
                                        <Tooltip title={t("Adjuntar prueba de entrega")}>
                                          <IconButton
                                            size="small"
                                            onClick={(e) => {
                                              e.stopPropagation();
                                              setEvidenceFor({
                                                deliveryId: recorded.id, orderNumber: assignment.orderNumber,
                                                stopLabel, result: recorded.result,
                                              });
                                            }}
                                          >
                                            <AttachFileRounded fontSize="small" />
                                          </IconButton>
                                        </Tooltip>
                                      )}
                                    </>
                                  )}
                                </Box>
                              );
                            })}
                          </Box>
                        )}
                        {/* Las acciones de parada se pintan desde `allowedExecutionTransitions`,
                            que está vacía mientras el vehículo no ha salido: una parada no se
                            puede trabajar antes de que su camión se vaya. */}
                        {canExecute && stop.allowedExecutionTransitions.length > 0 && (
                          <Box sx={{ display: "flex", gap: 0.75, flexWrap: "wrap", mt: 1.25 }}>
                            {(["ARRIVED", "IN_SERVICE", "COMPLETED"] as const).map((outcome) =>
                              allows(outcome) ? (
                                <Button
                                  key={outcome} size="small" variant="outlined" color="inherit" sx={QUIET_OUTLINE}
                                  startIcon={STOP_ACTIONS[outcome].icon}
                                  disabled={busy}
                                  onClick={(e) => { e.stopPropagation(); void runStopAction(stop, outcome); }}
                                >
                                  {t(STOP_ACTIONS[outcome].label)}
                                </Button>
                              ) : null,
                            )}
                            {allows("SKIPPED") && (
                              <Button
                                size="small" variant="outlined" color="warning" startIcon={<SkipNextRounded />}
                                onClick={(e) => { e.stopPropagation(); setProblem({ mode: "skip", stopId: stop.id, stopLabel }); }}
                              >
                                {t("Saltar")}
                              </Button>
                            )}
                            {allows("FAILED") && (
                              <Button
                                size="small" variant="outlined" color="error" startIcon={<ReportProblemRounded />}
                                onClick={(e) => { e.stopPropagation(); setProblem({ mode: "fail", stopId: stop.id, stopLabel }); }}
                              >
                                {t("Fallida")}
                              </Button>
                            )}
                          </Box>
                        )}

                      </Paper>
                    );
                  })}
                </Box>
              )}
            </WorkspaceCard>
          )}

          {exceptions.length > 0 && (
            <WorkspaceCard icon={<ReportProblemOutlined />} title={t("Incidencias")}>
              <Box sx={{ display: "grid", gap: 1 }}>
                {exceptions.map((exception) => (
                  <Paper key={exception.id} variant="outlined" sx={{ p: 1.5, borderRadius: `${R.md}px` }}>
                    <Box sx={{ display: "flex", alignItems: "center", gap: 1, mb: 0.5, flexWrap: "wrap" }}>
                      <Typography variant="body2" sx={{ fontWeight: 700 }}>
                        {enumLabel("tripExceptionType", exception.exceptionType)}
                      </Typography>
                      <StatusChip
                        label={enumLabel("tripExceptionStatus", exception.status)}
                        tone={exception.status === "OPEN" ? "overdue" : "done"}
                      />
                      <Box sx={{ flex: 1 }} />
                      {(exception.videoCount ?? 0) > 0 && (
                        <Button
                          size="small" variant="outlined" color="inherit" sx={QUIET_OUTLINE}
                          startIcon={<PlayCircleRounded />}
                          aria-label={`${t("Ver video")} · ${enumLabel("tripExceptionType", exception.exceptionType)}`}
                          onClick={() => setVideo({
                            title: `${t("Video de la incidencia")} · ${enumLabel("tripExceptionType", exception.exceptionType)}`,
                            fallbackName: `incidencia-${exception.id}`,
                            // El más reciente: el transportista graba uno por reporte.
                            load: async (signal) => {
                              const videos = await fetchIncidentEvidence(companyId, trip.id, exception.id, signal);
                              const latest = videos.filter((item) => item.evidenceType === "VIDEO").at(-1);
                              if (!latest) throw new Error("no video");
                              return downloadIncidentEvidence(companyId, trip.id, exception.id, latest.id, signal);
                            },
                          })}
                        >
                          {(exception.videoCount ?? 0) > 1
                            ? t("{{n}} video(s) adjunto(s)", { n: exception.videoCount ?? 0 })
                            : t("Ver video")}
                        </Button>
                      )}
                    </Box>
                    <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                      {exception.stopSequence !== null && `${exception.stopSequence}. ${exception.stopDestinationName ?? ""} · `}
                      {fmtDateTime(exception.reportedAt)}
                    </Typography>
                    {exception.notes && (
                      <Typography variant="body2" sx={{ mt: 0.5 }}>{exception.notes}</Typography>
                    )}
                    {exception.resolutionNotes && (
                      <Typography variant="body2" color="success.main" sx={{ mt: 0.5 }}>
                        {exception.resolutionNotes}
                      </Typography>
                    )}
                    <Box sx={{ mt: 1.25 }}>
                      <IncidentPlaybook
                        companyId={companyId}
                        exceptionId={exception.id}
                        exceptionType={exception.exceptionType}
                        open={exception.status === "OPEN"}
                        trip={detail}
                        canResolve={canExecute}
                        canClaim={canClaim}
                        canChat={canExecute}
                        canReoptimize={hasPermission("planning.trip:read")}
                        canApplyReoptimization={hasPermission("planning.trip:manage")}
                        busy={busy}
                        onResolve={() => void resolveProblem(exception)}
                        onChanged={refresh}
                      />
                    </Box>
                  </Paper>
                ))}
              </Box>
            </WorkspaceCard>
          )}

          <WorkspaceCard icon={<HistoryRounded />} title={t("Historia del viaje")}>
            <TripTimeline events={eventsQuery.data ?? []} loading={eventsQuery.isPending} />
          </WorkspaceCard>
        </Box>

        {/* Columna derecha: lo que se lee — recorrido, rastreo, almacén, documentos, dinero y ofertas. */}
        <Box sx={{ display: "grid", gap: 2, minWidth: 0 }}>
          {/* Primero el recorrido: es la pregunta que se hace antes de salir, no después. */}
          <TripRouteCard
            routing={detail.routing}
            tools={
              <RouteSequenceTools
                companyId={companyId} tripId={trip.id} status={trip.status} stops={detail.stops}
                canManage={hasPermission("planning.trip:manage")}
                onChanged={(next) => { queryClient.setQueryData(queryKey, next); refresh(); }}
              />
            }
          />

          {/* V82: lo que el conductor confirmó de la carga antes de la primera parada. */}
          <TripLoadCheckCard companyId={companyId} tripId={trip.id} />

          {/* ADR-045: el orden que eligió o propuso el conductor, con «Aprobar» / «Rechazar». */}
          <DriverStopOrderCard companyId={companyId} tripId={trip.id} tripVersion={trip.version}
            canManage={hasPermission("planning.trip:manage")} onChanged={refresh} />

          {canReadEmissions && <TripEmissionCard companyId={companyId} tripId={trip.id} version={trip.version} />}

          {canMonitor && (
            <TripTrackingCard
              tracking={trackingQuery.data}
              loading={trackingQuery.isPending}
              failed={trackingQuery.isError}
            />
          )}

          {/* Fase 1 de la retroalimentación: cómo se ejecutó, una vez que el viaje salió. */}
          {canMonitor && (trip.status === "IN_TRANSIT" || trip.status === "COMPLETED") && (
            <TripExecutionReviewCard
              companyId={companyId}
              tripId={trip.id}
              canRecompute={canExecute}
              origin={mapOrigin}
              stops={mapStops}
              track={trackingQuery.data?.track ?? []}
            />
          )}

          {/* Cómo salió y qué dijo el almacén (ADR-013). Lo lee `planning.trip:read`, el mismo
              permiso que abre esta pantalla, así que no lleva guarda propia. */}
          <TripWarehouseCard
            companyId={companyId}
            trip={trip}
            warehouse={warehouseQuery.data}
            loading={warehouseQuery.isPending}
            failed={warehouseQuery.isError}
            orderNumbers={orderNumbers}
          />

          {canReadOrders && <TripDocumentsCard companyId={companyId} tripId={trip.id} orderNumbers={orderNumbers} />}

          {canReadCost && <TripCostCard companyId={companyId} tripId={trip.id} canManage={canManageCost} />}

          {/* La cascada antes de las ofertas sueltas: es la que explica por qué existen. */}
          {canReadTenders && (
            <TenderWaterfallCard
              companyId={companyId}
              tripId={trip.id}
              canManage={canManageTenders}
            />
          )}

          {canReadTenders && (
            <TripTenderCard
              companyId={companyId}
              tripId={trip.id}
              carrierName={trip.carrierName}
              offerable={trip.carrierId !== null && trip.status !== "COMPLETED" && trip.status !== "CANCELLED"}
              canManage={canManageTenders}
            />
          )}

        </Box>
      </Box>

      {problem && (
        <TripProblemDrawer
          mode={problem.mode}
          shipmentNumber={trip.shipmentNumber}
          stops={stops}
          stopLabel={problem.stopLabel}
          onClose={() => setProblem(null)}
          onSubmit={submitProblem}
        />
      )}

      {delivery && (
        <DeliveryDrawer
          stopLabel={delivery.stopLabel}
          orderNumber={delivery.orderNumber}
          existing={delivery.existing}
          earliestDeliveredAt={delivery.earliestDeliveredAt}
          onClose={() => setDelivery(null)}
          onSubmit={submitDelivery}
        />
      )}

      {video && (
        <VideoPlayerDialog title={video.title} load={video.load} fallbackName={video.fallbackName}
          onClose={() => setVideo(null)} />
      )}

      {evidenceFor && (
        <DeliveryEvidenceDrawer
          orderNumber={evidenceFor.orderNumber}
          stopLabel={evidenceFor.stopLabel}
          status={<StatusChip label={enumLabel("deliveryResult", evidenceFor.result)} tone={DELIVERY_RESULT_TONE[evidenceFor.result]} />}
          onClose={() => setEvidenceFor(null)}
          onSubmit={submitEvidence}
        />
      )}

      {shareFor && (
        <ShareTrackingDrawer
          companyId={companyId}
          orderId={shareFor.orderId}
          orderNumber={shareFor.orderNumber}
          stopLabel={shareFor.stopLabel}
          onClose={() => setShareFor(null)}
        />
      )}

      {showDriverDrawer && (
        <TripDriverDrawer
          companyId={companyId}
          trip={trip}
          onClose={() => setShowDriverDrawer(false)}
          onSaved={() => { setShowDriverDrawer(false); refresh(); }}
        />
      )}

      {rescheduleFor && (
        <RescheduleDrawer
          companyId={companyId}
          orders={[rescheduleFor]}
          onClose={() => setRescheduleFor(null)}
          onRescheduled={refresh}
        />
      )}

    </>
  );
}
