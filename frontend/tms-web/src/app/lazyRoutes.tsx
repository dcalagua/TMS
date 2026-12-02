import { lazyPage } from "../shared/errors/chunkLoad";

/**
 * Cada pantalla que se descarga cuando se abre por primera vez, en lugar de al arrancar.
 *
 * Partido por área funcional y no por componente: `PlanningRunsPage` y `PlanningBoardPage`
 * llegan juntas porque abrir una casi siempre significa abrir la otra un segundo después, y un
 * trozo por componente cambia una descarga grande por cincuenta viajes de ida y vuelta.
 *
 * Viven en su propio módulo y no junto a la tabla de rutas por una razón mecánica: un fichero
 * que exporta componentes y no-componentes pierde Fast Refresh, y `App.tsx` exporta la app.
 * Aquí las exportaciones son componentes y nada más, así que el servidor de desarrollo puede
 * reemplazar una pantalla en caliente sin recargar la aplicación.
 *
 * `lazyPage` es `React.lazy` con un reintento (un corte de red de un segundo no rompe la pantalla)
 * y con `preload()`, que el menú lateral llama al pasar el ratón por una entrada
 * (`routePrefetch.ts`): cuando se hace clic, el código ya está descargado.
 *
 * `AppLayout` tiene el único límite de `<Suspense>` que estas necesitan, de modo que el armazón
 * se queda en pantalla mientras se descarga una. Cuatro pantallas están deliberadamente fuera
 * —el login, el dashboard, el 404 y la de "en construcción"— porque son lo primero que ve
 * cualquiera o miden cuatro líneas, y un spinner sería la respuesta equivocada.
 */

export const ControlTowerPage = lazyPage(() =>
  import("../pages/control-tower/ControlTowerPage").then((m) => ({ default: m.ControlTowerPage })));
export const ReportsPage = lazyPage(() =>
  import("../pages/reporting/ReportsPage").then((m) => ({ default: m.ReportsPage })));
export const DriverScorecardPage = lazyPage(() =>
  import("../pages/reporting/DriverScorecardPage").then((m) => ({ default: m.DriverScorecardPage })));
export const ExecutionFeedbackPage = lazyPage(() =>
  import("../pages/reporting/ExecutionFeedbackPage").then((m) => ({ default: m.ExecutionFeedbackPage })));
export const CashOnDeliveryPage = lazyPage(() =>
  import("../pages/settlement/CashOnDeliveryPage").then((m) => ({ default: m.CashOnDeliveryPage })));
// V98 (ADR-046): deudas que se cobran en una parada sin entrega.
export const CollectionTasksPage = lazyPage(() =>
  import("../pages/settlement/CollectionTasksPage").then((m) => ({ default: m.CollectionTasksPage })));
export const TrackingProofOfDeliveryPage = lazyPage(() =>
  import("../pages/public/TrackingProofOfDeliveryPage").then((m) => ({ default: m.TrackingProofOfDeliveryPage })));
export const CarrierScorecardPage = lazyPage(() =>
  import("../pages/reporting/CarrierScorecardPage").then((m) => ({ default: m.CarrierScorecardPage })));
// ADR-035, adenda «AI hub»: el Centro de IA y el Valor generado.
export const AiHubPage = lazyPage(() =>
  import("../pages/ai/AiHubPage").then((m) => ({ default: m.AiHubPage })));
export const ValuePage = lazyPage(() =>
  import("../pages/ai/ValuePage").then((m) => ({ default: m.ValuePage })));

export const LocationsPage = lazyPage(() =>
  import("../pages/masters/LocationsPage").then((m) => ({ default: m.LocationsPage })));
export const OriginsPage = lazyPage(() =>
  import("../pages/masters/OriginsPage").then((m) => ({ default: m.OriginsPage })));
export const DestinationsPage = lazyPage(() =>
  import("../pages/masters/DestinationsPage").then((m) => ({ default: m.DestinationsPage })));
export const OrderTypesPage = lazyPage(() =>
  import("../pages/masters/OrderTypesPage").then((m) => ({ default: m.OrderTypesPage })));
export const ZonesPage = lazyPage(() =>
  import("../pages/masters/ZonesPage").then((m) => ({ default: m.ZonesPage })));
export const FrequenciesPage = lazyPage(() =>
  import("../pages/masters/FrequenciesPage").then((m) => ({ default: m.FrequenciesPage })));
export const RoutesPage = lazyPage(() =>
  import("../pages/masters/RoutesPage").then((m) => ({ default: m.RoutesPage })));
// Solo lectura: el almacén (EWM) es el dueño de los perfiles y TMS los recibe por integración.
export const MaterialProfilesPage = lazyPage(() =>
  import("../pages/masters/MaterialProfilesPage").then((m) => ({ default: m.MaterialProfilesPage })));
// «Importación inteligente»: los maestros desde Drivin u otro sistema (ADR-035, adenda).
export const SmartImportPage = lazyPage(() =>
  import("../pages/masters/SmartImportPage").then((m) => ({ default: m.SmartImportPage })));

export const CarriersPage = lazyPage(() =>
  import("../pages/fleet/CarriersPage").then((m) => ({ default: m.CarriersPage })));
export const VehicleTypesPage = lazyPage(() =>
  import("../pages/fleet/VehicleTypesPage").then((m) => ({ default: m.VehicleTypesPage })));
export const VehiclesPage = lazyPage(() =>
  import("../pages/fleet/VehiclesPage").then((m) => ({ default: m.VehiclesPage })));
export const DriversPage = lazyPage(() =>
  import("../pages/fleet/DriversPage").then((m) => ({ default: m.DriversPage })));
export const FleetDocumentsPage = lazyPage(() =>
  import("../pages/fleet/FleetDocumentsPage").then((m) => ({ default: m.FleetDocumentsPage })));

export const OrdersPage = lazyPage(() =>
  import("../pages/orders/OrdersPage").then((m) => ({ default: m.OrdersPage })));
export const SchedulingReleasePage = lazyPage(() =>
  import("../pages/scheduling/SchedulingReleasePage").then((m) => ({ default: m.SchedulingReleasePage })));

export const PlanningRunsPage = lazyPage(() =>
  import("../pages/planning/PlanningRunsPage").then((m) => ({ default: m.PlanningRunsPage })));
export const PlanningBoardPage = lazyPage(() =>
  import("../pages/planning/PlanningBoardPage").then((m) => ({ default: m.PlanningBoardPage })));
export const FleetSimulatorPage = lazyPage(() =>
  import("../pages/planning/FleetSimulatorPage").then((m) => ({ default: m.FleetSimulatorPage })));
export const DrivinComparatorPage = lazyPage(() =>
  import("../pages/planning/DrivinComparatorPage").then((m) => ({ default: m.DrivinComparatorPage })));

export const RateCardsPage = lazyPage(() =>
  import("../pages/rates/RateCardsPage").then((m) => ({ default: m.RateCardsPage })));

export const TripsPage = lazyPage(() =>
  import("../pages/trips/TripsPage").then((m) => ({ default: m.TripsPage })));

export const AppointmentsPage = lazyPage(() =>
  import("../pages/appointments/AppointmentsPage").then((m) => ({ default: m.AppointmentsPage })));
export const SettlementPage = lazyPage(() =>
  import("../pages/settlement/SettlementPage").then((m) => ({ default: m.SettlementPage })));
export const TolerancePoliciesPage = lazyPage(() =>
  import("../pages/settlement/TolerancePoliciesPage").then((m) => ({ default: m.TolerancePoliciesPage })));
export const AccrualsPage = lazyPage(() =>
  import("../pages/settlement/AccrualsPage").then((m) => ({ default: m.AccrualsPage })));
export const PayablesPage = lazyPage(() =>
  import("../pages/settlement/PayablesPage").then((m) => ({ default: m.PayablesPage })));
export const CostToServePage = lazyPage(() =>
  import("../pages/settlement/CostToServePage").then((m) => ({ default: m.CostToServePage })));
export const ClaimsPage = lazyPage(() =>
  import("../pages/claims/ClaimsPage").then((m) => ({ default: m.ClaimsPage })));
export const IncidentsPage = lazyPage(() =>
  import("../pages/claims/IncidentsPage").then((m) => ({ default: m.IncidentsPage })));
export const WorkAssignmentsPage = lazyPage(() =>
  import("../pages/fleet/WorkAssignmentsPage").then((m) => ({ default: m.WorkAssignmentsPage })));
export const OwnFleetCostProfilesPage = lazyPage(() =>
  import("../pages/costing/OwnFleetCostProfilesPage")
    .then((m) => ({ default: m.OwnFleetCostProfilesPage })));
export const TripWorkspacePage = lazyPage(() =>
  import("../pages/trips/TripWorkspacePage").then((m) => ({ default: m.TripWorkspacePage })));
export const TripRouteSheetPage = lazyPage(() =>
  import("../pages/trips/TripRouteSheetPage").then((m) => ({ default: m.TripRouteSheetPage })));
export const DeliveryTrackingPage = lazyPage(() =>
  import("../pages/delivery-tracking/DeliveryTrackingPage").then((m) => ({ default: m.DeliveryTrackingPage })));
// ADR-019 §2: los envíos que el almacén despachó, con su mapa. Junto al seguimiento de reparto, sin tocarlo.
export const ShipmentTrackingPage = lazyPage(() =>
  import("../pages/shipment-tracking/ShipmentTrackingPage").then((m) => ({ default: m.ShipmentTrackingPage })));
// ADR-033: la flota en ruta en vivo, sobre el mapa.
export const LiveMapPage = lazyPage(() =>
  import("../pages/live-map/LiveMapPage").then((m) => ({ default: m.LiveMapPage })));

// ADR-018: el monitor de oficina y las dos pantallas del portal de transportistas. El portal es
// su propio trozo: un transportista nunca descarga una pantalla de oficina, ni al revés.
export const DocumentDeliveriesPage = lazyPage(() =>
  import("../pages/document-deliveries/DocumentDeliveriesPage").then((m) => ({ default: m.DocumentDeliveriesPage })));
export const PortalTripsPage = lazyPage(() =>
  import("../pages/portal/PortalTripsPage").then((m) => ({ default: m.PortalTripsPage })));
export const PortalTripPage = lazyPage(() =>
  import("../pages/portal/PortalTripPage").then((m) => ({ default: m.PortalTripPage })));
// Fase 65: «Mis facturas» del transportista, en el mismo trozo del portal.
export const PortalInvoicesPage = lazyPage(() =>
  import("../pages/portal/PortalInvoicesPage").then((m) => ({ default: m.PortalInvoicesPage })));
export const PortalInvoicePage = lazyPage(() =>
  import("../pages/portal/PortalInvoicePage").then((m) => ({ default: m.PortalInvoicePage })));
// V98: «Mi caja» del conductor, en el mismo trozo del portal.
export const PortalCashSummaryPage = lazyPage(() =>
  import("../pages/portal/PortalCashSummaryPage").then((m) => ({ default: m.PortalCashSummaryPage })));

export const CompanySettingsPage = lazyPage(() =>
  import("../pages/settings/CompanySettingsPage").then((m) => ({ default: m.CompanySettingsPage })));
export const UsersPage = lazyPage(() =>
  import("../pages/settings/UsersPage").then((m) => ({ default: m.UsersPage })));
export const IntegrationsPage = lazyPage(() =>
  import("../pages/settings/IntegrationsPage").then((m) => ({ default: m.IntegrationsPage })));
// ADR-032: «Avisos al cliente» — políticas por evento e historial de lo enviado.
export const CustomerNotificationsPage = lazyPage(() =>
  import("../pages/settings/CustomerNotificationsPage").then((m) => ({ default: m.CustomerNotificationsPage })));
// V85 (adenda de ADR-007): «Proveedores GPS» — Geotab, Wialon y el webhook genérico.
export const GpsProvidersPage = lazyPage(() =>
  import("../pages/settings/GpsProvidersPage").then((m) => ({ default: m.GpsProvidersPage })));
export const AuditPage = lazyPage(() =>
  import("../pages/security/AuditPage").then((m) => ({ default: m.AuditPage })));

// V82: la constancia de entrega imprimible de una parada y la revisión de ubicaciones propuestas
// por los conductores.
export const StopPodPrintPage = lazyPage(() =>
  import("../pages/trips/StopPodPrintPage").then((m) => ({ default: m.StopPodPrintPage })));
export const LocationProposalsPage = lazyPage(() =>
  import("../pages/masters/LocationProposalsPage").then((m) => ({ default: m.LocationProposalsPage })));

// ADR-029: la página pública del enlace de seguimiento. Fuera de todo armazón y sin sesión; lleva su
// propio <Suspense> en App.tsx porque no vive bajo AppLayout.
export const TrackingPublicPage = lazyPage(() =>
  import("../pages/public/TrackingPublicPage").then((m) => ({ default: m.TrackingPublicPage })));
// V86, addendum 2 de ADR-029: el widget de seguimiento dentro del iframe de la web del cliente.
export const TrackingWidgetPage = lazyPage(() =>
  import("../pages/public/TrackingWidgetPage").then((m) => ({ default: m.TrackingWidgetPage })));
export const TrackingWidgetSettingsPage = lazyPage(() =>
  import("../pages/settings/TrackingWidgetSettingsPage").then((m) => ({ default: m.TrackingWidgetSettingsPage })));
