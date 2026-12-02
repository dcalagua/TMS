import * as pages from "./lazyRoutes";

/**
 * Qué pantalla descarga cada entrada del menú, para pedirla por adelantado al pasar el ratón (o el
 * foco del teclado) por ella. Entre el hover y el clic suelen pasar 200-400 ms, que es lo que tarda
 * en llegar un trozo: la pantalla se abre sin el «Cargando…» del Suspense.
 *
 * Solo las rutas del menú. Una ruta que no está aquí simplemente no se pide antes; no hay error.
 */
const ROUTE_PAGES: Record<string, { preload: () => Promise<unknown> }> = {
  "/control-tower": pages.ControlTowerPage,
  "/live-map": pages.LiveMapPage,
  "/reporting": pages.ReportsPage,
  "/reporting/carriers": pages.CarrierScorecardPage,
  "/ai": pages.AiHubPage,
  "/value": pages.ValuePage,
  "/masters/locations": pages.LocationsPage,
  "/masters/location-proposals": pages.LocationProposalsPage,
  "/masters/origins": pages.OriginsPage,
  "/masters/destinations": pages.DestinationsPage,
  "/masters/zones": pages.ZonesPage,
  "/masters/order-types": pages.OrderTypesPage,
  "/masters/frequencies": pages.FrequenciesPage,
  "/masters/routes": pages.RoutesPage,
  "/masters/material-profiles": pages.MaterialProfilesPage,
  "/masters/smart-import": pages.SmartImportPage,
  "/fleet/carriers": pages.CarriersPage,
  "/fleet/vehicle-types": pages.VehicleTypesPage,
  "/fleet/vehicles": pages.VehiclesPage,
  "/fleet/drivers": pages.DriversPage,
  "/fleet/documents": pages.FleetDocumentsPage,
  "/orders": pages.OrdersPage,
  "/scheduling": pages.SchedulingReleasePage,
  "/planning": pages.PlanningRunsPage,
  "/planning/fleet-simulator": pages.FleetSimulatorPage,
  "/planning/drivin-comparator": pages.DrivinComparatorPage,
  "/rates/rate-cards": pages.RateCardsPage,
  "/costing/own-fleet": pages.OwnFleetCostProfilesPage,
  "/trips": pages.TripsPage,
  "/delivery-tracking": pages.DeliveryTrackingPage,
  "/shipment-tracking": pages.ShipmentTrackingPage,
  "/document-deliveries": pages.DocumentDeliveriesPage,
  "/appointments": pages.AppointmentsPage,
  "/settlement": pages.SettlementPage,
  "/settlement/tolerances": pages.TolerancePoliciesPage,
  "/settlement/accruals": pages.AccrualsPage,
  "/settlement/payables": pages.PayablesPage,
  "/settlement/cost-to-serve": pages.CostToServePage,
  "/settlement/claims": pages.ClaimsPage,
  "/settlement/cash-on-delivery": pages.CashOnDeliveryPage,
  "/settlement/cash-on-delivery/tasks": pages.CollectionTasksPage,
  "/reporting/driver-scorecard": pages.DriverScorecardPage,
  "/reporting/execution-feedback": pages.ExecutionFeedbackPage,
  "/incidents": pages.IncidentsPage,
  "/work-assignments": pages.WorkAssignmentsPage,
  "/settings/company": pages.CompanySettingsPage,
  "/settings/users": pages.UsersPage,
  "/settings/integrations": pages.IntegrationsPage,
  "/settings/customer-notifications": pages.CustomerNotificationsPage,
  "/settings/gps-providers": pages.GpsProvidersPage,
  "/settings/tracking-widget": pages.TrackingWidgetSettingsPage,
  "/security/audit": pages.AuditPage,
};

/** Las rutas que se saben adelantar (para las pruebas). */
export const PREFETCHABLE_ROUTES: readonly string[] = Object.keys(ROUTE_PAGES);

/**
 * Pide el código de la pantalla de `path`, si se conoce. Sin efecto si ya se descargó, si la ruta
 * no se conoce, o si quien usa la app pidió ahorrar datos (`navigator.connection.saveData`).
 */
export function prefetchRoute(path: string): void {
  const page = ROUTE_PAGES[path];
  if (!page) return;
  const connection = (navigator as Navigator & { connection?: { saveData?: boolean } }).connection;
  if (connection?.saveData) return;
  void page.preload();
}
