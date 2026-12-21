import { useMutation, useQuery } from "@tanstack/react-query";
import { useEffect, useMemo, useState } from "react";
import {
  Alert, Box, Button, Chip, LinearProgress, Paper, Table, TableBody, TableCell, TableContainer,
  TableHead, TableRow, Typography,
} from "@mui/material";
import { AutoFixHighRounded, CompareArrowsRounded } from "@mui/icons-material";
import {
  applyAutoPlan, previewAutoPlan, PLANNING_ENGINES, PLANNING_ENGINES_BY_PREFERENCE, PLANNING_ENGINE_LABEL, DEFAULT_PLANNING_ENGINE,
  type AutoPlanView, type PlanningEngineName, type ProposalPricing, type UnplannedOrderView,
} from "../../shared/api/planningApi";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { FormDrawer, OptionCard, dataTableSx } from "../../shared/ui/components";
import { DetailSection, KeyFacts } from "../../shared/ui/components/DetailLayout";
import { notifyError, notifySuccess } from "../../lib/ui";
import { t } from "../../lib/i18n";
import { fmtQuantity, formatMoney } from "../../lib/locale";
import { EngineComparisonTable } from "./EngineComparisonTable";
import { MultiRouteMap } from "../../shared/maps/MultiRouteMap";
import { proposalRoutes } from "./autoPlanMap";

interface AutoPlanDrawerProps {
  companyId: string;
  runId: string;
  /** La versión del plan, enviada con la escritura para que un tablero viejo no pueda planificar
   * un plan que ya se confirmó. */
  runVersion: number;
  canApply: boolean;
  onClose: () => void;
  onApplied: () => void;
}

/**
 * El paso de revisión de la planificación automática.
 *
 * Previsualizar siempre, primero. El motor es determinista y la previsualización llama al mismo
 * código que la escritura, así que lo que enseña este drawer es lo que produce aplicar — y un
 * planificador al que están a punto de crearle nueve viajes debería ver los nueve antes. No hay
 * camino de "hazlo y ya", y ese es el punto: la planificación automática propone, decide una
 * persona.
 *
 * La lista de no asignados tiene el mismo peso que la propuesta. "7 viajes creados" al lado de
 * una cola descartada en silencio es como un planificador se entera a las seis de la tarde de que
 * cuarenta pedidos no salieron.
 */
export function AutoPlanDrawer({
  companyId, runId, runVersion, canApply, onClose, onApplied,
}: AutoPlanDrawerProps) {
  // El motor elegido forma parte de la clave: previsualizar con el otro es otra propuesta, no un
  // refresco de la misma, y es exactamente así como se comparan los dos sobre el mismo día.
  const [engine, setEngine] = useState<PlanningEngineName>(DEFAULT_PLANNING_ENGINE);

  const preview = useQuery({
    queryKey: ["auto-plan-preview", companyId, runId, engine],
    queryFn: ({ signal }) => previewAutoPlan(companyId, runId, engine, signal),
    // Una propuesta es una foto de la cola: volver a pedirla mientras el planificador la lee
    // cambiaría justo aquello sobre lo que está decidiendo.
    staleTime: Infinity,
    refetchOnWindowFocus: false,
  });

  const apply = useMutation({
    mutationFn: () => applyAutoPlan(companyId, runId, { version: runVersion, engine }),
    onSuccess: (result) => {
      notifySuccess(
        t("Propuesta aplicada"),
        result.created.length === 1
          ? t("Se creó {{count}} viaje en borrador.", { count: result.created.length })
          : t("Se crearon {{count}} viajes en borrador.", { count: result.created.length }),
      );
      onApplied();
      onClose();
    },
    onError: (error) => notifyError(t("No se pudo aplicar la propuesta"), describeApiError(error as ApiError)),
  });

  const plan = preview.data;
  // La comparación vuelve a ejecutar los tres motores. En un día chico sale sola; en uno grande
  // (cientos de pedidos) costaría otro par de minutos de servidor, así que se pide con un botón.
  const [compareRequested, setCompareRequested] = useState(false);
  const compareNow = compareRequested || (plan !== undefined && plan.ordersConsidered <= AUTO_COMPARE_MAX_ORDERS);

  return (
    <FormDrawer
      open
      icon={<AutoFixHighRounded />}
      title={t("Planificación automática")}
      subtitle={t("Propuesta de viajes en borrador. Revisa antes de aplicar; nada se confirma automáticamente.")}
      size="lg"
      onClose={onClose}
      footer={
        <>
          <Button color="inherit" sx={{ color: "text.secondary" }} onClick={onClose}>{t("Cancelar")}</Button>
          <Button
            variant="contained" startIcon={<AutoFixHighRounded />}
            disabled={!canApply || !plan || plan.proposed.length === 0 || apply.isPending}
            onClick={() => apply.mutate()}
          >
            {apply.isPending ? t("Aplicando...") : t("Aplicar propuesta")}
          </Button>
        </>
      }
    >
      <Box sx={{ display: "grid", gap: 2.5 }}>
        {/* Elegir el motor recarga la previsualización. Comparar los dos sobre el mismo día es el
            punto: el que se aplica es el que está seleccionado, así que la propuesta que el
            planificador está mirando es la que se va a escribir. */}
        <DetailSection title={t("Motor de planificación")}>
          <Box role="radiogroup" aria-label={t("Motor de planificación")}
            sx={{ display: "grid", gap: 1, gridTemplateColumns: { xs: "1fr", sm: "repeat(3, minmax(0, 1fr))" } }}>
            {PLANNING_ENGINES_BY_PREFERENCE.map((name) => (
              <OptionCard
                key={name}
                selected={engine === name}
                onSelect={() => setEngine(name)}
                title={name === DEFAULT_PLANNING_ENGINE
                  ? t("{{engine}} · recomendado", { engine: t(PLANNING_ENGINE_LABEL[name]) })
                  : t(PLANNING_ENGINE_LABEL[name])}
                description={t(ENGINE_COPY[name])}
              />
            ))}
          </Box>
        </DetailSection>

        {/* ADR-034: los tres motores sobre el mismo día, medidos con la misma regla. Es lo que
            responde «¿cuánto ahorra el optimizador hoy?» antes de elegir. */}
        {preview.isPending && <PlanningProgress engine={engine} />}
        {preview.isError && (
          <Alert severity="error">{describeApiError(preview.error as ApiError)}</Alert>
        )}

        {plan && (
          <DetailSection title={t("Comparación de motores")}>
            {compareNow ? (
              <EngineComparisonTable companyId={companyId} runId={runId} engines={PLANNING_ENGINES} selected={engine} />
            ) : (
              <Box sx={{ display: "flex", alignItems: "center", gap: 1.5, flexWrap: "wrap" }}>
                <Button variant="outlined" startIcon={<CompareArrowsRounded />} onClick={() => setCompareRequested(true)}>
                  {t("Comparar los tres motores")}
                </Button>
                <Typography variant="caption" color="text.secondary" sx={{ flex: 1, minWidth: 220 }}>
                  {t("Con {{n}} pedidos, comparar vuelve a planificar el día con cada motor y puede tardar unos minutos.", { n: fmtQuantity(plan.ordersConsidered) })}
                </Typography>
              </Box>
            )}
          </DetailSection>
        )}
        {plan && <AutoPlanBody plan={plan} />}
      </Box>
    </FormDrawer>
  );
}

/** Hasta cuántos pedidos la comparación de motores se ejecuta sola al abrir la propuesta. */
const AUTO_COMPARE_MAX_ORDERS = 150;

/**
 * Mientras el motor trabaja: qué está pasando y cuánto lleva. Un día de cientos de pedidos puede
 * tardar un minuto o más en el servidor; un panel en blanco ese tiempo parece colgado.
 */
function PlanningProgress({ engine }: { engine: PlanningEngineName }) {
  const [seconds, setSeconds] = useState(0);
  useEffect(() => {
    const started = Date.now();
    const timer = window.setInterval(() => setSeconds(Math.floor((Date.now() - started) / 1000)), 1000);
    return () => window.clearInterval(timer);
  }, [engine]);
  return (
    <Box role="status" sx={{ display: "grid", gap: 1 }}>
      <LinearProgress aria-label={t("Planificando")} />
      <Typography variant="body2" sx={{ fontWeight: 700 }}>
        {t("Planificando con «{{engine}}»... {{s}} s", { engine: t(PLANNING_ENGINE_LABEL[engine]), s: seconds })}
      </Typography>
      <Typography variant="caption" color="text.secondary">
        {t("Asigna los pedidos a las unidades y ordena las paradas. Con cientos de pedidos puede tardar uno o dos minutos; no cierres el panel.")}
      </Typography>
    </Box>
  );
}

/** Lo que hace cada motor, dicho en la tarjeta con la que se elige. */
const ENGINE_COPY = {
  HEURISTIC_V1: "Agrupa por corredor y llena la unidad más grande disponible. No mira distancias ni jornada.",
  PLANNING_V2: "Además ordena las paradas por cercanía y descarta viajes que no caben en la jornada.",
  // ADR-034: asignación y secuencia a la vez (VRPTW) con ventanas horarias, capacidad y jornada.
  OPTIMIZED_VRP_V1: "Optimiza a la vez qué unidad lleva cada pedido y en qué orden, con ventanas horarias, capacidad y jornada. Menos kilómetros.",
} as const satisfies Record<PlanningEngineName, string>;

/**
 * Cada motivo redactado como lo que el planificador puede hacer al respecto, no como lo que
 * concluyó el motor. Un mapa literal y no un switch: así, añadir un motivo al backend sin
 * traducirlo es un error de compilación en lugar de un nombre de enum crudo en la pantalla.
 */
const REASON_COPY = {
  EXCEEDS_LARGEST_VEHICLE: "Excede la capacidad de cualquier unidad disponible. Divide el pedido o incorpora una unidad mayor.",
  // V62: dividir no ayuda ni reapilar tampoco — una sola unidad no entra de alto en ningún camión.
  ITEM_TALLER_THAN_VEHICLE: "Una unidad es más alta que cualquier vehículo disponible. Hace falta un vehículo más alto: repartir el pedido no lo resuelve.",
  NO_VEHICLE_AVAILABLE: "No quedó capacidad disponible en la flota de esta fecha.",
  NO_FLEET: "No hay unidades disponibles para esta fecha.",
  TAKEN_WHILE_PLANNING: "Otro planificador asignó este pedido mientras se escribía el plan. Recarga el tablero.",
  NOT_SERVICEABLE_ON_DATE: "El destino no se atiende en esta fecha según su calendario de servicio.",
  // PLANNING_V2 los produce. El primero se resuelve con una salida más temprana, una jornada más
  // larga o paradas más cercanas — nunca con otro camión, que es justo lo que "sin capacidad"
  // haría buscar.
  EXCEEDS_SHIFT: "El viaje no cabe en la jornada. Adelanta la salida, amplía la jornada o reparte las paradas.",
  FULLY_ALLOCATED: "Ya está entero en viajes: no queda nada por planificar.",
} as const satisfies Record<UnplannedOrderView["reason"], string>;

function AutoPlanBody({ plan }: { plan: AutoPlanView }) {
  const plannedOrders = plan.proposed.reduce((total, trip) => total + trip.orderNumbers.length, 0);
  const routes = useMemo(() => proposalRoutes(plan), [plan]);
  // Un clic en un viaje de la tabla lo deja solo en el mapa; otro clic vuelve a mostrarlos todos.
  const [focused, setFocused] = useState<string | null>(null);
  const focusedRoute = routes.find((route) => route.id === focused) ?? null;
  const shownRoutes = useMemo(() => (focusedRoute ? [focusedRoute] : routes), [focusedRoute, routes]);
  const routeIdOf = (index: number) => `${plan.proposed[index].vehicleId}-${index}`;
  const unlocated = plan.proposed.reduce(
    (total, trip) => total + (trip.stops ?? []).filter((stop) => stop.latitude == null || stop.longitude == null).length, 0);

  return (
    <>
      <DetailSection title={t("Resumen")}>
        <KeyFacts columns={4} items={[
          { label: t("Pedidos evaluados"), value: fmtQuantity(plan.ordersConsidered) },
          { label: t("Unidades disponibles"), value: fmtQuantity(plan.vehiclesOffered) },
          { label: t("Viajes propuestos"), value: fmtQuantity(plan.proposed.length) },
          { label: t("Pedidos asignados"), value: fmtQuantity(plannedOrders) },
        ]} />
        <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 0.75 }}>
          {t("Generado con el motor «{{engine}}». La misma entrada produce siempre la misma propuesta.", { engine: t(PLANNING_ENGINE_LABEL[plan.engine as PlanningEngineName] ?? plan.engine) })}
        </Typography>
      </DetailSection>

      {plan.kpis.trips > 0 && (
        <DetailSection title={t("Indicadores de la propuesta")}>
          <Box sx={{ display: "grid", gap: 1.5 }}>
            <KeyFacts columns={4} items={[
              { label: t("Unidades usadas"), value: fmtQuantity(plan.kpis.vehicles) },
              { label: t("Kilómetros"), value: fmtQuantity(Math.round(plan.kpis.totalDistanceKm)) },
              { label: t("Minutos"), value: fmtQuantity(plan.kpis.totalDurationMinutes) },
              { label: t("Pedidos con retraso"), value: fmtQuantity(plan.kpis.lateOrders) },
            ]} />
            <Box sx={{ display: "flex", flexWrap: "wrap", gap: 1 }}>
              {plan.kpis.weightUtilizationPercent !== null && (
                <Chip size="small" variant="outlined"
                  label={t("Peso {{p}}%", { p: plan.kpis.weightUtilizationPercent })} />
              )}
              {plan.kpis.volumeUtilizationPercent !== null && (
                <Chip size="small" variant="outlined"
                  label={t("Volumen {{p}}%", { p: plan.kpis.volumeUtilizationPercent })} />
              )}
              {plan.kpis.palletUtilizationPercent !== null && (
                <Chip size="small" variant="outlined"
                  label={t("Pallets {{p}}%", { p: plan.kpis.palletUtilizationPercent })} />
              )}
              {/* V62: piso y alto, sólo cuando algún vehículo declara esas medidas (null = no se sabe). */}
              {plan.kpis.floorUtilizationPercent != null && (
                <Chip size="small" variant="outlined"
                  label={t("Piso {{p}}%", { p: plan.kpis.floorUtilizationPercent })} />
              )}
              {plan.kpis.heightUtilizationPercent != null && (
                <Chip size="small" variant="outlined"
                  label={t("Alto {{p}}%", { p: plan.kpis.heightUtilizationPercent })} />
              )}
              {plan.kpis.distanceEstimated && (
                <Chip size="small" color="warning" variant="outlined" label={t("Distancias estimadas")} />
              )}
            </Box>
            {/* JOB 11: el coste ya se calcula, y cuando NO se puede se dice por qué en vez de
                mostrar un cero o una suma parcial que alguien compararía entre motores. */}
            {plan.kpis.pricing.totalCost !== null ? (
              <>
                <KeyFacts columns={2} items={[
                  {
                    label: t("Coste estimado"),
                    value: (
                      <Typography component="span" sx={{ fontWeight: 800, fontSize: "1.25rem" }}>
                        {formatMoney(plan.kpis.pricing.totalCost, plan.kpis.pricing.currency)}
                      </Typography>
                    ),
                    sub: t("Sobre los acuerdos vigentes de cada transportista, con las mismas reglas que la factura."),
                    span: true,
                  },
                ]} />
                {plan.kpis.pricing.incompleteTrips > 0 && (
                  <Alert severity="warning" variant="outlined">
                    {t("Este coste puede quedarse corto: en {{n}} de {{total}} viajes la tarifa cobra algo que no se pudo calcular porque falta un dato. Revisa que las paradas tengan coordenadas, los pedidos su peso, volumen y pallets, y las unidades sus medidas.", {
                      n: plan.kpis.pricing.incompleteTrips, total: plan.kpis.pricing.totalTrips,
                    })}
                  </Alert>
                )}
              </>
            ) : plan.kpis.pricing.reason !== null && (
              <Alert severity="info" variant="outlined">
                {unpricedMessage(plan.kpis.pricing, plan.kpis.pricing.reason)}
              </Alert>
            )}
          </Box>
        </DetailSection>
      )}

      {routes.length > 0 && (
        <DetailSection title={t("Mapa de la propuesta")}>
          <MultiRouteMap
            routes={shownRoutes}
            depot={plan.origin ? { latitude: plan.origin.latitude, longitude: plan.origin.longitude, label: plan.origin.name ?? t("Origen") } : null}
            height={420}
            ariaLabel={t("Mapa de los viajes propuestos")}
          />
          <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 0.75 }}>
            {focusedRoute
              ? t("Mostrando solo {{vehicle}}. Pulsa de nuevo su fila para ver todos los viajes.", { vehicle: focusedRoute.label })
              : t("Un color por unidad, en el orden de visita. Pulsa un viaje de la tabla para verlo solo.")}
            {" "}{t("Las líneas unen las paradas en orden; no siguen las calles.")}
            {unlocated > 0 && ` ${t("{{n}} parada(s) sin coordenadas no aparecen en el mapa.", { n: unlocated })}`}
          </Typography>
        </DetailSection>
      )}

      <DetailSection title={t("Viajes propuestos")}>
        {plan.proposed.length === 0 ? (
          <Alert severity="info">
            {t("No hay nada que planificar con los pedidos y unidades de esta fecha.")}
          </Alert>
        ) : (
          <TableContainer component={Paper} variant="outlined">
            <Table size="small" sx={dataTableSx}>
              <TableHead>
                <TableRow>
                  <TableCell>{t("Unidad")}</TableCell>
                  <TableCell className="numeric-col">{t("Paradas")}</TableCell>
                  <TableCell>{t("Pedidos")}</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {plan.proposed.map((trip, index) => {
                  const route = routes.find((candidate) => candidate.id === routeIdOf(index));
                  const selected = focused !== null && focused === route?.id;
                  return (
                  <TableRow
                    key={`${trip.vehicleId}-${index}`}
                    hover={!!route}
                    selected={selected}
                    onClick={route ? () => setFocused(selected ? null : route.id) : undefined}
                    sx={{ cursor: route ? "pointer" : undefined }}
                  >
                    <TableCell sx={{ fontWeight: 700 }}>
                      <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
                        {route && <Box aria-hidden sx={{ width: 10, height: 10, borderRadius: "50%", bgcolor: route.color, flexShrink: 0 }} />}
                        {trip.vehicleCode ?? trip.vehicleId}
                      </Box>
                    </TableCell>
                    <TableCell className="numeric-col">{fmtQuantity(trip.stopCount)}</TableCell>
                    <TableCell>
                      <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.5 }}>
                        {trip.orderNumbers.map((number) => (
                          <Chip key={number} size="small" variant="outlined" label={number} />
                        ))}
                      </Box>
                    </TableCell>
                  </TableRow>
                  );
                })}
              </TableBody>
            </Table>
          </TableContainer>
        )}
      </DetailSection>

      <DetailSection title={t("Pedidos sin asignar")}>
        {plan.unplanned.length === 0 ? (
          <Alert severity="success">{t("Todos los pedidos evaluados quedaron asignados.")}</Alert>
        ) : (
          <>
            <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>
              {t("Estos pedidos siguen disponibles en el pool. Decide qué hacer con cada uno.")}
            </Typography>
            <TableContainer component={Paper} variant="outlined">
              <Table size="small" sx={dataTableSx}>
                <TableHead>
                  <TableRow>
                    <TableCell>{t("Pedido")}</TableCell>
                    <TableCell>{t("Motivo")}</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {plan.unplanned.map((order) => (
                    <TableRow key={order.orderId}>
                      <TableCell sx={{ fontWeight: 700 }}>{order.orderNumber ?? order.orderId}</TableCell>
                      <TableCell>{t(REASON_COPY[order.reason])}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          </>
        )}
      </DetailSection>
    </>
  );
}

/**
 * Por qué la propuesta no tiene coste total, dicho de modo que se sepa qué arreglar. Sin `default` a propósito: un
 * motivo nuevo del backend no compila hasta tener su frase, en vez de heredar la de otro.
 */
function unpricedMessage(pricing: ProposalPricing, reason: NonNullable<ProposalPricing["reason"]>): string {
  switch (reason) {
    case "NO_TRIPS":
      return t("Sin coste: la propuesta no colocó ningún viaje.");
    case "NO_AGREEMENT_FOR_SOME_TRIP":
      return t("Sin coste total: solo {{priced}} de {{total}} viajes se pueden costear, y falta la tarifa de algún transportista. Un total parcial haría parecer más barato al peor plan.", {
        priced: pricing.pricedTrips, total: pricing.totalTrips,
      });
    case "MIXED_CURRENCIES":
      return t("Sin coste total: los acuerdos no están todos en la misma moneda, y este producto no inventa un tipo de cambio.");
    // Sin perfil vigente, o con perfil y sin la cantidad que cobra (km o minutos de un tramo no medido).
    case "OWN_FLEET_NOT_COSTABLE":
      return t("Sin coste total: un viaje con flota propia no se puede costear. Revisa en «Costo de flota propia» que la unidad o su tipo tenga un perfil vigente en la fecha del plan; si lo tiene, falta la distancia o el tiempo de algún tramo.");
  }
}
