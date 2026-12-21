import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { TripStatus } from './planningApi'
import type { Schemas } from './schemas'

//
// The control tower (`docs/domain/CONTROL_TOWER_V1.md`): one operating day of transport, read-only.
//
// Its own client rather than another section of `planningApi`, for the reason `trackingApi` gives:
// it is another permission. Both endpoints are behind `monitoring.transport:read`, which a role can
// hold without holding `planning.trip:read` - a supervisor entitled to watch the day and to change
// none of it. A screen importing both from one file would make that easy to forget.
//

/** The backend's `DepartureTimeliness` enum - the server's verdict on one departure, generated from its contract.
 *
 * Never derived in the browser from `plannedDepartureAt` and `actualDepartureAt`. Two screens
 * deriving "late" would eventually disagree about what it means, and the rule (with the reasoning
 * for having no grace period) lives in `DepartureDelay` on the backend. */
export type DepartureTimeliness = ControlTowerTripView['departureTimeliness']

export const DEPARTURE_TIMELINESS: DepartureTimeliness[] = [
  'NOT_APPLICABLE',
  'NOT_SCHEDULED',
  'SCHEDULED',
  'OVERDUE',
  'ON_TIME',
  'LATE',
]

/** The two verdicts a dispatcher acts on. Mirrors `DepartureTimeliness.isDelayed()`; kept as a
 * list rather than a helper so the badge tone and the "needs attention" test read the same set. */
export const DELAYED_TIMELINESS: DepartureTimeliness[] = ['LATE', 'OVERDUE']

/**
 * The backend's `ControlTowerSummaryView` record - the KPI strip, counted server-side.
 *
 * Scoped by company and day only. The origin/carrier/status filters narrow the table below and
 * deliberately not these numbers: the strip is the day's whole picture, so filtering to one carrier
 * can never make another carrier's open exception vanish from the count.
 *
 * - `tripsScheduled`: confirmed or loaded and waiting - committed, and still here.
 * - `tripsDepartedLate`: left after the plan said they would, by any margin - there is no grace period in V1.
 * - `tripsOverdue`: were due to leave and have not. The only counter that changes on its own as the clock moves,
 *   which is why the response also carries `generatedAt`.
 * - `outstandingStops`: stops on trips that are out and still unresolved - the work left in the field.
 *   `stopsPastWindow`: of those, the ones whose service window has already closed. A subset, never a separate
 *   population.
 * - `ordersUnplanned`: `null`, and not `0`, when the caller does not hold `orders.order:read` - zero would be a claim
 *   about a backlog the response was not allowed to look at.
 * - `blockedShipments` (JOB 12): cuántos envíos de hoy **no pueden salir** en su estado actual. El total detrás de
 *   `ControlTowerView.blockers`, que viene recortado como todos los paneles. Cero se muestra como cero: "no hay nada
 *   atascado" es un dato que un despachador quiere leer, no deducir de una lista vacía.
 * - `openAdvisories` (JOB 23): cuántos avisos lleva el día. **Se cuenta aparte de `blockedShipments` y jamás se suma
 *   con él.** Responden preguntas distintas — "¿hay algo atascado?" y "¿hay algo que convenga saber?" — y un total
 *   único haría que tres diferencias de céntimos se leyeran como tres camiones que no pueden salir.
 */
export type ControlTowerSummaryView = Schemas['ControlTowerSummaryView']

/**
 * El `ControlTowerBlockerView` del backend (JOB 12): un envío que hoy no sale si nadie hace algo.
 *
 * Es el único panel que informa de lo que está **a punto** de pasar en vez de lo que ya pasó. Cada
 * motivo es un rechazo que ya existe en el servicio, en el agregado y en la base de datos - aquí no
 * se inventa ninguna regla, sólo se dice antes de que el camión llegue a la puerta.
 *
 * `reason`: `AWAITING_CARRIER_VEHICLE` es un envío aceptado por un transportista que no es dueño del vehículo
 * asignado (V42), y lo resuelve un planificador asignando un vehículo de ese transportista; `VEHICLE_UNAVAILABLE` y
 * `DRIVER_UNAVAILABLE`, que el recurso no puede trabajar a la hora de salida planificada (V42). `detail` es el
 * detalle concreto, para leer: nunca se hace un switch sobre él.
 */
export type ControlTowerBlockerView = Schemas['ControlTowerBlockerView']

/** The backend's `ControlTowerWorkloadView` record. `percentUsed` is the *worst* of the three capacity dimensions,
 * decided server-side - the one that says whether the truck is full. `null` means "we do not know how full this is";
 * rendering it as 0% would read as an empty truck. */
export type ControlTowerWorkloadView = Schemas['ControlTowerWorkloadView']

/** The backend's `ControlTowerExceptionView` record - trip-level on purpose, see the
 * backend record: the panel says which shipment to open, and the workspace resolves the stop.
 * `reportedAt` is when the problem happened - operator-supplied, not when it was typed. */
export type ControlTowerExceptionView = Schemas['ControlTowerExceptionView']

/**
 * The backend's `ControlTowerStopView` record.
 *
 * - `windowEndsAt`: the window end resolved to a real instant in the company's zone - the stop itself stores a local
 *   time with no date, and the backend owns which day and zone that belongs to.
 * - `minutesPastWindow`: how far past the window the stop is, or `null` when it is still inside one or has none.
 */
export type ControlTowerStopView = Schemas['ControlTowerStopView']

/**
 * The backend's `ControlTowerView` record - the overview response.
 *
 * The three lists are capped server-side and their totals live in `summary`, so a panel reads as
 * "the worst twenty of forty-seven" rather than as the whole set.
 *
 * - `generatedAt`: the instant the server judged the clock-dependent facts against - which trips are overdue, which
 *   stops have run past their window. Sent so a tab left open can say its verdict is old instead of looking current.
 * - `blockers`: lo que impedirá salir a un camión hoy, antes de que se lo impida.
 * - `advisories` (JOB 23): lo que conviene saber y **no detiene nada**. Una segunda lista a propósito, no más filas en
 *   `blockers`. Un bloqueador es un estado que hace que `dispatch` se niegue; un aviso es algo que un supervisor
 *   debería saber y sobre lo que puede razonablemente no hacer nada hoy. En cuanto un panel ha dado la voz de alarma
 *   por una diferencia de redondeo, el camión que de verdad no puede salir es una fila entre cuarenta.
 */
export type ControlTowerView = Schemas['ControlTowerView']

/**
 * El enum `ControlTowerAdvisoryView.AdvisoryType` del backend.
 *
 * - `DISPATCH_MISMATCH` (ADR-013, V53): the current warehouse dispatch document disagrees with the plan, or was not
 *   applied.
 * - `AWAITING_WAREHOUSE_DISPATCH` (ADR-013, V53): EXTERNAL_REQUIRED, past the planned departure, and no warehouse
 *   dispatch yet.
 * - `EXTERNAL_DISPATCH_UNMATCHED` (ADR-013, V53): a warehouse dispatch document names a shipment this company does not
 *   have.
 * - `ORDER_HOLD_ON_COMMITTED_TRIP` (ADR-014): a held order sits on a committed shipment.
 */
export type AdvisoryType = Schemas['ControlTowerAdvisoryView']['type']

/** Every type this version knows, so a test can prove each one has a label. */
export const ADVISORY_TYPES: AdvisoryType[] = [
  'SETTLEMENT_DISCREPANCY_OPEN', 'STOP_ETA_MISSES_WINDOW', 'DISPATCH_MISMATCH', 'AWAITING_WAREHOUSE_DISPATCH',
  'EXTERNAL_DISPATCH_UNMATCHED', 'ORDER_HOLD_ON_COMMITTED_TRIP',
]

/**
 * El `ControlTowerAdvisoryView` del backend (JOB 23).
 *
 * **La torre no es dueña de nada de esto.** Una discrepancia de liquidación se resuelve en la
 * pantalla de liquidaciones; esta fila enlaza con ella y no ofrece cerrarla. Dos registros de una
 * misma disputa se separarían la primera vez que alguien resolviera el que no era.
 *
 * - `type`: un string además de los conocidos. El catálogo crece en el servidor y un tipo nuevo tiene que pintarse
 *   igualmente, con una etiqueta genérica, en lugar de romper el panel.
 * - `tripId`: null en `EXTERNAL_DISPATCH_UNMATCHED`, donde el documento nombra un envío que la empresa no tiene.
 * - `sourceId`: el id del registro en su propio módulo, para enlazar allí. Null en `AWAITING_WAREHOUSE_DISPATCH`, que
 *   no tiene más registro que el propio envío.
 * - `amount`: **null cuando los dos lados no se pudieron comparar** — nunca un cero que se leería como "la factura
 *   coincide", que es justo lo contrario (V46).
 */
export type ControlTowerAdvisoryView = Omit<Schemas['ControlTowerAdvisoryView'], 'type'> & {
  type: AdvisoryType | (string & {})
}

/**
 * The backend's `ControlTowerTripView` record - one row of the operational table.
 *
 * Composed of `TripView` rather than repeating it: a control tower row is a trip seen through one
 * lens, and the lens is the five monitoring fields beside it.
 *
 * - `departureDelayMinutes`: how late, in minutes, or `null` when the trip is not late. Always sent so a screen can
 *   tell three minutes from ninety-five instead of painting both red.
 * - `stopsResolved`: completed, skipped or failed. A skipped stop counts as resolved - somebody dealt with it.
 */
export type ControlTowerTripView = Schemas['ControlTowerTripView']

export interface ControlTowerParams {
  companyId: string
  /** Omitted means today *in the company's time zone*, decided by the server - never by the
   * browser, whose idea of today can be a day out. */
  date?: string
  originId?: string
  carrierId?: string
  signal?: AbortSignal
}

export function fetchControlTower(params: ControlTowerParams): Promise<ControlTowerView> {
  const { companyId, signal, ...query } = params
  return apiRequest<ControlTowerView>('/monitoring/control-tower', { companyId, signal, query })
}

export interface ControlTowerBoardParams extends ControlTowerParams {
  page?: number
  size?: number
  sort?: string
  status?: TripStatus
}

export function fetchControlTowerTrips(
  params: ControlTowerBoardParams,
): Promise<PageResponse<ControlTowerTripView>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<ControlTowerTripView>>('/monitoring/control-tower/trips', {
    companyId,
    signal,
    query,
  })
}
