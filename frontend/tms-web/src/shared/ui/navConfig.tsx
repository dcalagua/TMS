import type { ReactNode } from "react";
import {
  SpeedRounded, BroadcastOnPersonalRounded, BarChartRounded, CompareArrowsRounded,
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
  PointOfSaleRounded,
  RequestQuoteRounded,
  EmojiEventsRounded,
  GavelRounded,
  ReportProblemRounded,
  VerifiedUserRounded,
  SatelliteAltRounded,
  ScienceRounded,
  RadarRounded,
  DateRangeRounded,
  PlayCircleOutlineRounded,
  AccountBalanceRounded,
  AutoGraphRounded,
  StorageRounded,
  SettingsRounded,
  PrecisionManufacturingRounded,
  SavingsRounded,
} from "@mui/icons-material";

/**
 * Las cifras que el menú puede enseñar junto a una entrada (diseño v2). Salen todas del resumen de
 * la torre de control (`ControlTowerSummaryView`), que el armazón ya lee con la misma clave de caché
 * que el inicio y la torre: un contador en el menú no cuesta una consulta más.
 *
 * Nunca se suman entre sí: cada una es una cifra distinta del resumen, con su propia unidad.
 */
export type NavBadgeKey = "tripsOverdue" | "tripsInTransit" | "openExceptions" | "ordersUnplanned";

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
   * hoja cuyo permiso no está implicado por su capability: MASTER_DATA_VIEW se concede con
   * cualquier lectura de maestros, y eso no basta para abrir los perfiles de material.
   * Igual que la capability, esconder es solo UX.
   */
  permission?: string;
  /** Contador del menú (v2). Solo informa: la pantalla es la que tiene el dato. */
  badge?: NavBadgeKey;
  /** Sinónimos para la paleta de comandos: «liquidación» encuentra la auditoría de flete. */
  keywords?: string[];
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
  /** Icono del grupo: el que queda en el riel plegado y en la paleta de comandos. */
  icon?: ReactNode;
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
  "/reporting/driver-scorecard": "#26A69A",
  "/reporting/execution-feedback": "#26A69A",
  "/ai": "#7E4FB0",
  "/value": "#7E4FB0",
  "/orders": "#29B6F6",
  "/scheduling": "#5C6BC0",
  "/planning": "#B085F5",
  "/planning/fleet-simulator": "#9575CD",
  "/planning/drivin-comparator": "#7E57C2",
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
  "/settlement/cash-on-delivery": "#66BB6A",
  "/settlement/cash-on-delivery/tasks": "#66BB6A",
  "/incidents": "#FF8A65",
  "/work-assignments": "#7E57C2",
  "/masters/locations": "#4FC3F7",
  "/masters/location-proposals": "#4FC3F7",
  "/masters/origins": "#4DB6AC",
  "/masters/destinations": "#7986CB",
  "/masters/zones": "#9CCC65",
  "/masters/order-types": "#7E57C2",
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
 * Las hojas que van por encima de los grupos. Solo el inicio: es la portada del día y no
 * pertenece a ningún trabajo concreto.
 */
export const OVERVIEW_NAV: NavLeaf[] = [
  { to: "/", label: "Inicio", icon: <SpeedRounded />, keywords: ["dashboard", "home", "resumen"] },
];

/**
 * Arquitectura de información v2: el menú agrupado por TRABAJO, en el orden en que transcurre un
 * día de transporte — mirar la operación, planificar, ejecutar, cobrar/pagar, entender — y después
 * lo que se mantiene de vez en cuando (maestros) o una sola vez (configuración).
 *
 * El v1 tenía un grupo «Operación» de diecinueve entradas que mezclaba monitorización, planificación,
 * ejecución y finanzas, y cinco grupos de una o dos. Una persona de finanzas tenía que encontrar la
 * auditoría de flete entre el seguimiento de reparto y los días de trabajo.
 *
 * Cada hoja lleva su propia capability (la del grupo v1 del que venía, cuando no tenía una más
 * estricta), así que reagrupar no ofrece ni esconde ninguna pantalla a nadie: el filtro es el mismo
 * hoja a hoja. Configuración conserva la capability de grupo (`IAM_VIEW`) que ya tenía.
 *
 * El orden dentro de cada grupo es el orden en que se monta la operación, no el alfabético: en
 * Maestros, los conductores van detrás de lo que conducen.
 */
export const NAV_SECTIONS: NavSection[] = [
  {
    // Mirar el día mientras ocurre. Todas leen `monitoring.transport:read`, salvo el centro de
    // incidencias, que además pide reclamos y viajes como su endpoint.
    title: "Operación",
    icon: <RadarRounded />,
    items: [
      { to: "/control-tower", label: "Torre de control", icon: <BroadcastOnPersonalRounded />, capability: "TRANSPORT_MONITOR_VIEW",
        badge: "tripsOverdue", keywords: ["copiloto", "turno", "alertas"] },
      // ADR-033: la flota en ruta sobre el mapa, con el permiso de la torre de control.
      { to: "/live-map", label: "Mapa en vivo", icon: <SatelliteAltRounded />, capability: "TRANSPORT_MONITOR_VIEW",
        badge: "tripsInTransit", keywords: ["gps", "flota", "tracking", "posiciones"] },
      // V71: lo que salió mal en los envíos, una sola lista.
      { to: "/incidents", label: "Centro de incidencias", icon: <ReportProblemRounded />,
        capability: "CLAIMS_VIEW", permission: "planning.trip:read", badge: "openExceptions" },
      { to: "/delivery-tracking", label: "Seguimiento de reparto", icon: <TravelExploreRounded />,
        capability: "TRANSPORT_MONITOR_VIEW" },
      // ADR-019 §2: lo que el almacén despachó de verdad, con mapa y documentos.
      { to: "/shipment-tracking", label: "Seguimiento de despachos", icon: <RouteRounded />,
        capability: "TRANSPORT_MONITOR_VIEW" },
    ],
  },
  {
    // Del pedido al plan. ADR-014: la programación va entre pedidos y planificación porque es el
    // paso entre los dos.
    title: "Planificación",
    icon: <DateRangeRounded />,
    items: [
      { to: "/orders", label: "Pedidos", icon: <AssignmentTurnedInRounded />, capability: "ORDERS_VIEW",
        keywords: ["órdenes", "ordenes", "importar", "ia"] },
      { to: "/scheduling", label: "Programación y Liberación", icon: <EventRepeatRounded />, capability: "ORDERS_VIEW",
        keywords: ["liberar", "retenciones"] },
      { to: "/planning", label: "Planificación", icon: <ViewKanbanRounded />, capability: "PLANNING_VIEW",
        badge: "ordersUnplanned", keywords: ["optimizar", "ruteo", "plan", "secuencia"] },
      // ADR-040: el día de un plan con otras flotas, lado a lado. Lee lo mismo que el auto-plan.
      { to: "/planning/fleet-simulator", label: "Simulador de flota", icon: <ScienceRounded />,
        capability: "PLANNING_VIEW", permission: "orders.order:read",
        keywords: ["camiones", "escenarios", "what-if", "flota"] },
      // La exportación de rutas de Drivin medida y re-planificada con la misma regla. No guarda nada.
      { to: "/planning/drivin-comparator", label: "Comparador Drivin", icon: <CompareArrowsRounded />,
        capability: "PLANNING_VIEW", permission: "orders.order:read",
        keywords: ["drivin", "comparar", "competencia", "ahorro", "kilómetros"] },
      // Mantener la ficha de un camión y planificar su día son trabajos distintos.
      { to: "/work-assignments", label: "Días de trabajo", icon: <EventNoteRounded />,
        capability: "WORK_ASSIGNMENT_VIEW", keywords: ["turnos", "disponibilidad"] },
    ],
  },
  {
    // Lo que pasa con un viaje desde que sale: el viaje, la puerta del almacén y los papeles.
    title: "Ejecución",
    icon: <PlayCircleOutlineRounded />,
    items: [
      { to: "/trips", label: "Viajes", icon: <MapRounded />, capability: "TRIPS_VIEW", keywords: ["envíos", "despachos", "shipments"] },
      { to: "/appointments", label: "Citas de muelle", icon: <EventAvailableRounded />,
        capability: "APPOINTMENTS_VIEW", keywords: ["andén", "garita", "dock"] },
      // ADR-018: lo que pasó con los papeles de esos mismos envíos.
      { to: "/document-deliveries", label: "Entrega de documentos", icon: <FactCheckRounded />,
        capability: "DOCUMENT_DELIVERY_VIEW", keywords: ["guías", "cargos", "pod"] },
    ],
  },
  {
    // Lo último que pasa con un envío. TMS valida y exporta; el ERP paga (D-01).
    title: "Finanzas",
    icon: <AccountBalanceRounded />,
    items: [
      { to: "/settlement", label: "Auditoría de flete", icon: <ReceiptLongRounded />,
        capability: "SETTLEMENT_VIEW", keywords: ["liquidación", "facturas", "settlement"] },
      // V71: justo antes de lo que la auditoría descuenta.
      { to: "/settlement/claims", label: "Reclamos de carga", icon: <GavelRounded />, capability: "CLAIMS_VIEW" },
      { to: "/settlement/tolerances", label: "Tolerancias", icon: <TuneRounded />, capability: "SETTLEMENT_VIEW" },
      // V65, ADR-023: la obligación entre el servicio y la factura.
      { to: "/settlement/accruals", label: "Provisiones", icon: <AccountBalanceWalletRounded />, capability: "ACCRUAL_VIEW" },
      { to: "/settlement/payables", label: "Cuentas por pagar", icon: <PaymentsRounded />, capability: "SETTLEMENT_VIEW" },
      // V93, ADR-041: lo que los conductores cobran en la puerta y lo que rinden. TMS registra, no cobra.
      { to: "/settlement/cash-on-delivery", label: "Cobranza en ruta", icon: <PointOfSaleRounded />,
        capability: "CASH_ON_DELIVERY_VIEW", keywords: ["cobranza", "recaudo", "contra entrega", "liquidación", "caja"] },
      // V98, ADR-046: deudas que el conductor cobra en una parada sin entrega (una factura anterior).
      { to: "/settlement/cash-on-delivery/tasks", label: "Tareas de cobro", icon: <RequestQuoteRounded />,
        capability: "CASH_ON_DELIVERY_VIEW", keywords: ["cobro", "deuda", "factura", "cobranza", "sin entrega"] },
      // ADR-026: el costo de los viajes repartido entre sus pedidos. Sin margen.
      { to: "/settlement/cost-to-serve", label: "Costo para servir", icon: <InsightsRounded />, capability: "COST_TO_SERVE_VIEW" },
      // Antes en «Comercial»: las tarifas siguen detrás de su propia capability.
      { to: "/rates/rate-cards", label: "Tarifarios", icon: <PaidRounded />, capability: "RATES_VIEW", keywords: ["tarifas"] },
      // Antes en «Costos»: lo que nos cuesta operar nuestros camiones, con su propia capability.
      { to: "/costing/own-fleet", label: "Costo de flota propia", icon: <PrecisionManufacturingRounded />, capability: "OWN_FLEET_COSTING_VIEW" },
    ],
  },
  {
    // Entender: lo que el día produjo, medido, y lo que la IA aportó.
    title: "Inteligencia",
    icon: <AutoGraphRounded />,
    items: [
      // ADR-035, adenda «AI hub»: todo lo que la IA hace por la empresa, y el valor que generó.
      { to: "/ai", label: "Centro de IA", icon: <AutoAwesomeRounded />, capability: "AI_COPILOT_VIEW",
        keywords: ["ia", "copiloto", "inteligencia artificial", "hallazgos"] },
      { to: "/value", label: "Valor generado", icon: <SavingsRounded />, capability: "AI_COPILOT_VIEW",
        keywords: ["ahorro", "km ahorrados", "roi", "valor"] },
      { to: "/reporting", label: "Reportes y KPIs", icon: <BarChartRounded />, capability: "TRANSPORT_MONITOR_VIEW",
        keywords: ["indicadores", "otif", "puntualidad"] },
      { to: "/reporting/carriers", label: "Scorecard de transportistas", icon: <LeaderboardRounded />,
        capability: "CARRIER_SCORECARD_VIEW", keywords: ["ranking", "desempeño"] },
      { to: "/reporting/driver-scorecard", label: "Scorecard de conductores", icon: <EmojiEventsRounded />,
        capability: "DRIVER_SCORECARD_VIEW", keywords: ["conductores", "choferes", "ranking", "desempeño"] },
      // Fase 1 de la retroalimentación: cómo se ejecutaron los despachos según el GPS y los horarios.
      { to: "/reporting/execution-feedback", label: "Retroalimentación de viajes", icon: <InsightsRounded />,
        capability: "TRANSPORT_MONITOR_VIEW",
        keywords: ["retroalimentación", "detenciones", "desvíos", "tráfico", "ubicaciones", "esperas"] },
    ],
  },
  {
    // Lo que se mantiene de vez en cuando: lugares y flota. La ubicación va primero porque es el
    // registro canónico; origen y destino son usos de ella.
    title: "Maestros",
    icon: <StorageRounded />,
    items: [
      { to: "/masters/locations", label: "Ubicaciones", icon: <PlaceRounded />, capability: "MASTER_DATA_VIEW",
        keywords: ["clientes", "direcciones", "geocodificar"] },
      // V82: lo que los conductores corrigieron desde la puerta del cliente.
      { to: "/masters/location-proposals", label: "Ubicaciones propuestas", icon: <EditLocationAltRounded />,
        capability: "MASTER_DATA_VIEW", permission: "masterdata.location:read" },
      { to: "/masters/origins", label: "Orígenes", icon: <TripOriginRounded />, capability: "MASTER_DATA_VIEW", keywords: ["almacenes", "cd"] },
      { to: "/masters/destinations", label: "Destinos", icon: <PinDropRounded />, capability: "MASTER_DATA_VIEW" },
      { to: "/masters/zones", label: "Zonas", icon: <CropFreeRounded />, capability: "MASTER_DATA_VIEW" },
      // V94 (ADR-042): el tipo que envía el ERP decide el prefijo del pedido.
      { to: "/masters/order-types", label: "Tipos de pedido", icon: <ReceiptLongRounded />, capability: "MASTER_DATA_VIEW",
        keywords: ["prefijo", "numeración", "pedido de venta", "traslado", "devolución"] },
      { to: "/masters/frequencies", label: "Frecuencias", icon: <CalendarViewWeekRounded />, capability: "MASTER_DATA_VIEW" },
      { to: "/masters/routes", label: "Rutas", icon: <AltRouteRounded />, capability: "MASTER_DATA_VIEW" },
      // Lo mantiene el almacén (EWM) y aquí solo se consulta.
      { to: "/masters/material-profiles", label: "Perfiles de material", icon: <Inventory2Rounded />,
        capability: "MASTER_DATA_VIEW", permission: "masterdata.material_profile:read" },
      // Para quien viene de Drivin u otro sistema. Con el permiso de gestión de ubicaciones, el
      // maestro por el que se empieza; flota y pedidos piden el suyo dentro del asistente.
      { to: "/masters/smart-import", label: "Importación inteligente", icon: <AutoAwesomeRounded />,
        capability: "MASTER_DATA_VIEW", permission: "masterdata.location:manage",
        keywords: ["importar", "excel", "migrar", "drivin", "maestros"] },
      // Antes en «Flota», con FLEET_VIEW hoja a hoja.
      { to: "/fleet/carriers", label: "Transportistas", icon: <BusinessRounded />, capability: "FLEET_VIEW" },
      { to: "/fleet/vehicle-types", label: "Tipos de vehículo", icon: <AccountTreeRounded />, capability: "FLEET_VIEW" },
      { to: "/fleet/vehicles", label: "Vehículos", icon: <LocalShippingRounded />, capability: "FLEET_VIEW", keywords: ["camiones", "placas"] },
      { to: "/fleet/drivers", label: "Conductores", icon: <BadgeRounded />, capability: "FLEET_VIEW", keywords: ["choferes"] },
      // V72: los papeles con vencimiento.
      { to: "/fleet/documents", label: "Documentos de flota", icon: <VerifiedUserRounded />,
        capability: "FLEET_VIEW", permission: "fleet.document:read", keywords: ["soat", "vencimientos"] },
    ],
  },
  {
    /**
     * Configuración, la última: decisiones que se toman una vez y se dejan en paz.
     *
     * El grupo va detrás de `IAM_VIEW`, que es cualquiera de los permisos `iam.*:read`. Es
     * deliberadamente laxo: un PLANNER tiene `iam.company:read` y verá la sección con la
     * pantalla de empresa en solo lectura. Esconder es UX; cada endpoint decide por su cuenta.
     */
    title: "Configuración",
    icon: <SettingsRounded />,
    capability: "IAM_VIEW",
    items: [
      { to: "/settings/company", label: "Empresa", icon: <ApartmentRounded />, keywords: ["ajustes", "ia", "apariencia"] },
      { to: "/settings/users", label: "Usuarios y accesos", icon: <GroupsRounded />, keywords: ["roles", "permisos"] },
      // Emitir una credencial de máquina no es la misma decisión que invitar a una persona.
      { to: "/settings/integrations", label: "Integraciones", icon: <PowerRounded />, capability: "INTEGRATION_VIEW",
        keywords: ["api", "conectores", "shopify", "ewm"] },
      // ADR-032: qué mensajes recibe el cliente final.
      { to: "/settings/customer-notifications", label: "Avisos al cliente", icon: <ForumRounded />, capability: "CUSTOMER_NOTIFICATIONS_VIEW",
        keywords: ["whatsapp", "sms", "correo"] },
      // V85: las cuentas GPS de la empresa.
      { to: "/settings/gps-providers", label: "Proveedores GPS", icon: <GpsFixedRounded />, capability: "INTEGRATION_VIEW" },
      // V86: el buscador de pedidos para la web del embarcador.
      { to: "/settings/tracking-widget", label: "Widget de seguimiento", icon: <WidgetsRounded />, capability: "CUSTOMER_NOTIFICATIONS_VIEW" },
      // El rastro de auditoría nombra a colegas: su propio permiso.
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

/** La sección completa de una hoja (para la paleta de comandos y la capability de grupo). */
export function sectionOfLeaf(leaf: NavLeaf): NavSection | undefined {
  return NAV_SECTIONS.find((section) => section.items.includes(leaf));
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

/**
 * Las hojas que la cuenta puede abrir, con el filtro de grupo y de hoja aplicados. Un solo sitio
 * para el menú, la paleta y las migas: tres copias de esta condición es como la tercera acaba
 * ofreciendo una pantalla que el menú esconde.
 */
export function visibleSections(
  access: { ready: boolean; hasCapability: (c: string) => boolean; hasPermission: (p: string) => boolean },
): NavSection[] {
  return NAV_SECTIONS
    .filter((section) => section.capability === undefined || (access.ready && access.hasCapability(section.capability)))
    .map((section) => ({ ...section, items: section.items.filter((item) => leafAllowed(item, access)) }))
    .filter((section) => section.items.length > 0);
}
