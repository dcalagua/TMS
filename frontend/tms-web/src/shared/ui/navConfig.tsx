import type { ReactNode } from "react";
import {
  SpeedRounded, BroadcastOnPersonalRounded, BarChartRounded,
  AssignmentTurnedInRounded, ViewKanbanRounded, MapRounded,
  PlaceRounded, EditLocationAltRounded, TripOriginRounded, PinDropRounded, CropFreeRounded, CalendarViewWeekRounded, AltRouteRounded,
  BusinessRounded, AccountTreeRounded, LocalShippingRounded, BadgeRounded,
  PaidRounded,
  ApartmentRounded, GroupsRounded, PowerRounded, HistoryRounded, ForumRounded, GpsFixedRounded, WidgetsRounded,
  EventAvailableRounded,
  ReceiptLongRounded,
  EventNoteRounded,
  TravelExploreRounded,
  EventRepeatRounded,
  FactCheckRounded,
  RouteRounded,
  Inventory2Rounded,
  AutoAwesomeRounded,
  TuneRounded,
  AccountBalanceWalletRounded,
  PaymentsRounded,
  InsightsRounded,
  LeaderboardRounded,
  GavelRounded,
  ReportProblemRounded,
  VerifiedUserRounded,
  SatelliteAltRounded,
  AutoAwesomeRounded,
  ScienceRounded,
} from "@mui/icons-material";

/** Una hoja del menú: una pantalla concreta. */
export interface NavLeaf {
  to: string;
  /** Etiqueta en español. El menú nunca lleva texto suelto: pasa por `t()` al pintarse, para
   * que un cambio de idioma no deje media navegación en el idioma anterior. */
  label: string;
  icon: ReactNode;
  /**
   * Capability del backend (`shared/security/Capability` en tms-api) que gobierna la
   * visibilidad. `undefined` = siempre visible. Esconder es solo UX: el backend vuelve a
   * comprobarlo en cada llamada.
   */
  capability?: string;
  /**
   * Permiso fino (`modulo.recurso:accion`) que además tiene que tener la empresa activa. Para la
   * hoja cuyo permiso no está implicado por la capability de su grupo: MASTER_DATA_VIEW se
   * concede con cualquier lectura de maestros, y eso no basta para abrir los perfiles de material.
   * Igual que la capability, esconder es solo UX.
   */
  permission?: string;
}

/** ¿Se ofrece esta hoja? Antes de que `/me` responda no se sabe nada y no se ofrece nada que
 * dependa de un permiso. Compartido por el menú, el buscador y las migas para que no diverjan. */
export function leafAllowed(
  leaf: NavLeaf,
  access: { ready: boolean; hasCapability: (c: string) => boolean; hasPermission: (p: string) => boolean },
): boolean {
  if (leaf.capability !== undefined && !(access.ready && access.hasCapability(leaf.capability))) return false;
  if (leaf.permission !== undefined && !(access.ready && access.hasPermission(leaf.permission))) return false;
  return true;
}

export interface NavSection {
  title: string;
  /** Capability del grupo entero. Una hoja puede además llevar la suya, más estricta. */
  capability?: string;
  items: NavLeaf[];
}

/**
 * Color de acento por ítem del menú → baldosa de icono (estilo iOS: icono sobre pastilla de
 * color redondeada). Paleta pensada para contrastar con el sidebar oscuro del tema, evitando
 * los tonos que se mimetizan con él.
 *
 * Los módulos conservan su color entre pantallas, así que el color acaba siendo parte de cómo
 * el usuario los encuentra.
 */
export const ICON_TINTS: Record<string, string> = {
  "/": "#42A5F5",
  "/control-tower": "#FF5C5C",
  "/live-map": "#00BFA5",
  "/reporting": "#26C6DA",
  "/reporting/carriers": "#26A69A",
  "/ai": "#7E4FB0",
  "/orders": "#29B6F6",
  "/scheduling": "#5C6BC0",
  "/planning": "#B085F5",
  "/planning/fleet-simulator": "#9575CD",
  "/trips": "#66BB6A",
  "/delivery-tracking": "#FF7043",
  "/shipment-tracking": "#EC407A",
  "/document-deliveries": "#26A69A",
  "/appointments": "#FFA726",
  "/settlement": "#8D6E63",
  "/settlement/tolerances": "#A1887F",
  "/settlement/accruals": "#BCAAA4",
  "/settlement/payables": "#C49A6C",
  "/settlement/cost-to-serve": "#A1887F",
  "/settlement/claims": "#E57373",
  "/incidents": "#FF8A65",
  "/work-assignments": "#7E57C2",
  "/masters/locations": "#4FC3F7",
  "/masters/location-proposals": "#4FC3F7",
  "/masters/origins": "#4DB6AC",
  "/masters/destinations": "#7986CB",
  "/masters/zones": "#9CCC65",
  "/masters/frequencies": "#26C6DA",
  "/masters/routes": "#FFB74D",
  "/masters/material-profiles": "#A1887F",
  "/masters/smart-import": "#7E4FB0",
  "/fleet/carriers": "#7986CB",
  "/fleet/vehicle-types": "#B0BEC5",
  "/fleet/vehicles": "#42A5F5",
  "/fleet/drivers": "#CE93D8",
  "/fleet/documents": "#FFB74D",
  "/rates/rate-cards": "#FFCA28",
  "/costing/own-fleet": "#26A69A",
  "/settings/company": "#B0BEC5",
  "/settings/users": "#42A5F5",
  "/settings/integrations": "#26C6DA",
  "/settings/customer-notifications": "#66BB6A",
  "/settings/gps-providers": "#5C6BC0",
  "/settings/tracking-widget": "#29B6F6",
  "/security/audit": "#FF8A65",
  "/account": "#B0BEC5",
};
export const DEFAULT_TINT = "#4FC3F7";

/**
 * Las hojas que van por encima de los grupos, en orden.
 *
 * Ni la torre de control ni los reportes son un módulo. Cada grupo de abajo es dueño de algo
 * —ubicaciones, vehículos, pedidos, viajes— y estos dos no son dueños de nada: son una forma de
 * mirar el día que produjeron esos módulos, que es exactamente lo que es el dashboard, y por
 * eso los tres van juntos arriba en lugar de archivados bajo el módulo que más filas aporte.
 *
 * Comparten capability, además: `monitoring.transport:read` es lo que comprueban los endpoints
 * de ambos, así que cualquier otra cosa escondería una pantalla a alguien con derecho a ella u
 * ofrecería una que no puede abrir.
 */
export const OVERVIEW_NAV: NavLeaf[] = [
  { to: "/", label: "Inicio", icon: <SpeedRounded /> },
  { to: "/control-tower", label: "Torre de control", icon: <BroadcastOnPersonalRounded />, capability: "TRANSPORT_MONITOR_VIEW" },
  // ADR-033: la flota en ruta sobre el mapa, junto a la torre de control y con su mismo permiso.
  { to: "/live-map", label: "Mapa en vivo", icon: <SatelliteAltRounded />, capability: "TRANSPORT_MONITOR_VIEW" },
  { to: "/reporting", label: "Reportes y KPIs", icon: <BarChartRounded />, capability: "TRANSPORT_MONITOR_VIEW" },
  // ADR-035, adenda «AI hub»: todo lo que la IA hace por la empresa y el valor que generó.
  { to: "/ai", label: "Centro de IA", icon: <AutoAwesomeRounded />, capability: "AI_COPILOT_VIEW" },
];

/**
 * Los módulos, agrupados por secciones como en el resto de la suite.
 *
 * El orden dentro de cada grupo es el orden en que se monta la operación, no el alfabético: en
 * Flota, los conductores van los últimos, después de lo que conducen, porque un conductor solo
 * es asignable cuando ya hay un vehículo donde meterlo.
 */
export const NAV_SECTIONS: NavSection[] = [
  {
    title: "Operación",
    items: [
      { to: "/orders", label: "Pedidos", icon: <AssignmentTurnedInRounded />, capability: "ORDERS_VIEW" },
      // ADR-014: entre Pedidos y Planificación porque es el paso entre los dos - qué pedidos
      // pueden pasar a planificar, cuáles no y por qué.
      { to: "/scheduling", label: "Programación y Liberación", icon: <EventRepeatRounded />, capability: "ORDERS_VIEW" },
      { to: "/planning", label: "Planificación", icon: <ViewKanbanRounded />, capability: "PLANNING_VIEW" },
      // ADR-040: el día de un plan con otras flotas, lado a lado. Lee lo mismo que el auto-plan.
      { to: "/planning/fleet-simulator", label: "Simulador de flota", icon: <ScienceRounded />,
        capability: "PLANNING_VIEW", permission: "orders.order:read" },
      { to: "/trips", label: "Viajes", icon: <MapRounded />, capability: "TRIPS_VIEW" },
      // Justo detrás de Viajes: es el mismo día mirado mientras ocurre. Lee el tablero de la torre
      // de control, así que comparte su capability y no la de Viajes.
      { to: "/delivery-tracking", label: "Seguimiento de reparto", icon: <TravelExploreRounded />,
        capability: "TRANSPORT_MONITOR_VIEW" },
      // ADR-019 §2: lo que el almacén despachó de verdad, con mapa y documentos. Mismo permiso que el
      // seguimiento de reparto (`monitoring.transport:read`).
      { to: "/shipment-tracking", label: "Seguimiento de despachos", icon: <RouteRounded />,
        capability: "TRANSPORT_MONITOR_VIEW" },
      // ADR-018: lo que pasó con los papeles de esos mismos envíos, y qué cargos faltan por volver.
      { to: "/document-deliveries", label: "Entrega de documentos", icon: <FactCheckRounded />,
        capability: "DOCUMENT_DELIVERY_VIEW" },
      // ITEM 3: el mismo día visto por transportista y sobre un periodo. En Operación y no en
      // Comercial: Comercial va detrás de RATES_VIEW, y quien evalúa transportistas no tiene por qué
      // ver tarifarios. El costo y las facturas aparecen dentro sólo con su propio permiso.
      { to: "/reporting/carriers", label: "Scorecard de transportistas", icon: <LeaderboardRounded />,
        capability: "CARRIER_SCORECARD_VIEW" },
      // V71: lo que salió mal en los envíos, una sola lista - las incidencias abiertas de los viajes y
      // los reclamos de carga - por antigüedad. Junto al seguimiento porque es el mismo día mirado
      // por lo que quedó pendiente. Lee incidencias, así que además del permiso de reclamos pide el de
      // viajes, igual que su endpoint.
      { to: "/incidents", label: "Centro de incidencias", icon: <ReportProblemRounded />,
        capability: "CLAIMS_VIEW", permission: "planning.trip:read" },
      // Después de Viajes: una cita existe por un viaje, y la garita la lee justo antes de que
      // llegue. Su propia entrada y no una pestaña del workspace porque quien la mira - patio,
      // garita, almacén - no planifica envíos.
      { to: "/appointments", label: "Citas de muelle", icon: <EventAvailableRounded />,
        capability: "APPOINTMENTS_VIEW" },
      // Después de las citas y antes de Maestros: la auditoría de flete es lo último que pasa con
      // un envío, y quien la mira es finanzas - no planifica, pero necesita llegar a lo que se
      // planificó. TMS valida y exporta; el ERP paga.
      // V71: justo antes de la auditoría de flete, porque es lo que ésta descuenta: un reclamo
      // aceptado se propone como penalidad al registrar la factura del transportista.
      { to: "/settlement/claims", label: "Reclamos de carga", icon: <GavelRounded />,
        capability: "CLAIMS_VIEW" },
      { to: "/settlement", label: "Auditoría de flete", icon: <ReceiptLongRounded />,
        capability: "SETTLEMENT_VIEW" },
      // Justo detrás de la auditoría: es la regla con la que ésta decide qué diferencia se acepta.
      // Leerla pide lo mismo que leer facturas; cambiarla, `settlement.tolerance:manage`.
      { to: "/settlement/tolerances", label: "Tolerancias", icon: <TuneRounded />,
        capability: "SETTLEMENT_VIEW" },
      // La obligación entre el servicio y la factura (V65, ADR-023): nace del viaje ejecutado y la
      // consume la factura aprobada. Su propio permiso - es contabilidad, no auditoría.
      { to: "/settlement/accruals", label: "Provisiones", icon: <AccountBalanceWalletRounded />,
        capability: "ACCRUAL_VIEW" },
      // Fase 65: lo que sigue a exportar - vencimientos, antigüedad y pagos que informa el ERP. Leer
      // pide lo mismo que leer facturas; registrar y confirmar un pago, sus propios permisos.
      { to: "/settlement/payables", label: "Cuentas por pagar", icon: <PaymentsRounded />,
        capability: "SETTLEMENT_VIEW" },
      // Fase 70 (ADR-026): el costo de los viajes repartido entre sus pedidos, por cliente, destino
      // y ruta. Sin margen - no hay tarifa de venta. Su propio permiso de lectura.
      { to: "/settlement/cost-to-serve", label: "Costo para servir", icon: <InsightsRounded />,
        capability: "COST_TO_SERVE_VIEW" },
      // Junto a Viajes y no en Maestros: mantener la ficha de un camión y planificar su día son
      // trabajos distintos que hacen personas distintas.
      { to: "/work-assignments", label: "Días de trabajo", icon: <EventNoteRounded />,
        capability: "WORK_ASSIGNMENT_VIEW" },
    ],
  },
  {
    title: "Maestros",
    capability: "MASTER_DATA_VIEW",
    items: [
      // Primero, y por encima de Orígenes/Destinos a propósito: la ubicación es el registro
      // canónico y esos dos son proyecciones de compatibilidad. Hay un lugar físico, y "origen"
      // y "destino" son *usos* operativos de él, no registros propios. Las dos entradas siguen
      // en el menú porque así es como sigue pensando el trabajo un planificador, y porque rutas,
      // pedidos y planificación hablan ese vocabulario.
      { to: "/masters/locations", label: "Ubicaciones", icon: <PlaceRounded /> },
      // V82: lo que los conductores corrigieron desde la puerta del cliente, para revisar.
      { to: "/masters/location-proposals", label: "Ubicaciones propuestas", icon: <EditLocationAltRounded />,
        permission: "masterdata.location:read" },
      { to: "/masters/origins", label: "Orígenes", icon: <TripOriginRounded /> },
      { to: "/masters/destinations", label: "Destinos", icon: <PinDropRounded /> },
      { to: "/masters/zones", label: "Zonas", icon: <CropFreeRounded /> },
      { to: "/masters/frequencies", label: "Frecuencias", icon: <CalendarViewWeekRounded /> },
      { to: "/masters/routes", label: "Rutas", icon: <AltRouteRounded /> },
      // El último: lo mantiene el almacén (EWM) y aquí solo se consulta. Lleva su propio permiso
      // porque MASTER_DATA_VIEW se concede con cualquier lectura de maestros.
      { to: "/masters/material-profiles", label: "Perfiles de material", icon: <Inventory2Rounded />,
        permission: "masterdata.material_profile:read" },
      // Para quien viene de Drivin u otro sistema. Con el permiso de gestión de ubicaciones, el
      // maestro por el que se empieza; flota y pedidos piden el suyo dentro del asistente.
      { to: "/masters/smart-import", label: "Importación inteligente", icon: <AutoAwesomeRounded />,
        permission: "masterdata.location:manage" },
    ],
  },
  {
    title: "Flota",
    capability: "FLEET_VIEW",
    items: [
      { to: "/fleet/carriers", label: "Transportistas", icon: <BusinessRounded /> },
      { to: "/fleet/vehicle-types", label: "Tipos de vehículo", icon: <AccountTreeRounded /> },
      { to: "/fleet/vehicles", label: "Vehículos", icon: <LocalShippingRounded /> },
      { to: "/fleet/drivers", label: "Conductores", icon: <BadgeRounded /> },
      // V72: los papeles con vencimiento. Su propio permiso: FLEET_VIEW se concede con cualquier lectura de flota.
      { to: "/fleet/documents", label: "Documentos de flota", icon: <VerifiedUserRounded />,
        permission: "fleet.document:read" },
    ],
  },
  {
    // Último de los módulos y detrás de su propia capability: las tarifas son información
    // comercial, y un rol que hace funcionar el día no gana automáticamente el derecho a ver
    // cuánto vale ese día.
    title: "Comercial",
    capability: "RATES_VIEW",
    items: [
      { to: "/rates/rate-cards", label: "Tarifarios", icon: <PaidRounded /> },
    ],
  },
  {
    /**
     * Costos internos, separados de Comercial a propósito.
     *
     * Un tarifario es lo que un transportista nos cobra; esto es lo que nos cuesta a nosotros
     * operar nuestros propios camiones. Colgarlo del grupo Comercial lo habría escondido tras
     * `RATES_VIEW`, y un planificador con derecho a ver el costo de un camión y sin derecho a ver
     * los tarifarios de los transportistas es justo el reparto que una instalación va a querer.
     */
    title: "Costos",
    capability: "OWN_FLEET_COSTING_VIEW",
    items: [
      { to: "/costing/own-fleet", label: "Costo de flota propia", icon: <PaidRounded /> },
    ],
  },
  {
    /**
     * Configuración, la última y fuera de los grupos de módulo.
     *
     * Mantenerla aparte de Maestros es el punto: un maestro es dato que la operación usa cada
     * día, y esto son decisiones que se toman una vez y se dejan en paz.
     *
     * El grupo va detrás de `IAM_VIEW`, que es cualquiera de los permisos `iam.*:read`. Es
     * deliberadamente laxo: un PLANNER tiene `iam.company:read` y verá la sección con la
     * pantalla de empresa en solo lectura, mientras que la de personas responde 403. Esconder
     * es UX; cada endpoint decide por su cuenta.
     */
    title: "Administración",
    capability: "IAM_VIEW",
    items: [
      { to: "/settings/company", label: "Empresa", icon: <ApartmentRounded /> },
      { to: "/settings/users", label: "Usuarios y accesos", icon: <GroupsRounded /> },
      // Lleva su propia capability, a diferencia de sus dos vecinas: emitir una credencial de
      // máquina no es deliberadamente la misma decisión que invitar a una persona.
      { to: "/settings/integrations", label: "Integraciones", icon: <PowerRounded />, capability: "INTEGRATION_VIEW" },
      // ADR-032: qué mensajes recibe el cliente final. Su propia capability: escribir a clientes es una
      // decisión distinta de administrar personas.
      { to: "/settings/customer-notifications", label: "Avisos al cliente", icon: <ForumRounded />, capability: "CUSTOMER_NOTIFICATIONS_VIEW" },
      // V85: las cuentas GPS de la empresa. Una credencial de proveedor es una credencial de máquina:
      // la misma capability que el hub de integraciones.
      { to: "/settings/gps-providers", label: "Proveedores GPS", icon: <GpsFixedRounded />, capability: "INTEGRATION_VIEW" },
      // V86: el buscador de pedidos para la web del embarcador. La misma decisión que los avisos: qué ve el cliente.
      { to: "/settings/tracking-widget", label: "Widget de seguimiento", icon: <WidgetsRounded />, capability: "CUSTOMER_NOTIFICATIONS_VIEW" },
      // También la suya, y por una razón más afilada que la del hub de integraciones: el
      // rastro de auditoría nombra a colegas. Un PLANNER pasa el filtro IAM_VIEW del grupo,
      // pero `audit.log:read` solo se concede a los dos roles de administración.
      { to: "/security/audit", label: "Auditoría", icon: <HistoryRounded />, capability: "AUDIT_VIEW" },
    ],
  },
];

/** Todas las hojas en una sola lista, para el buscador de menú y el breadcrumb: una pantalla
 * alcanzable tiene que ser buscable y tener migas, y eso se rompe en cuanto cada consumidor
 * itera su propia copia del menú. */
export const ALL_NAV_LEAVES: NavLeaf[] = [
  ...OVERVIEW_NAV,
  ...NAV_SECTIONS.flatMap((section) => section.items),
];

/** La sección a la que pertenece una ruta, para la primera línea del breadcrumb. */
export function sectionOf(pathname: string): string | undefined {
  return NAV_SECTIONS.find((section) => section.items.some((item) => item.to === pathname))?.title;
}

/** La hoja que corresponde a una ruta. Casa el prefijo para que `/trips/{id}` siga estando
 * "en" Viajes y `/planning/{runId}` en Planificación. */
export function leafOf(pathname: string): NavLeaf | undefined {
  const exact = ALL_NAV_LEAVES.find((leaf) => leaf.to === pathname);
  if (exact) return exact;
  return ALL_NAV_LEAVES
    .filter((leaf) => leaf.to !== "/" && pathname.startsWith(`${leaf.to}/`))
    .sort((a, b) => b.to.length - a.to.length)[0];
}
