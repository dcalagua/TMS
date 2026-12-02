import { Suspense, useState, type ReactNode } from "react";
import { Navigate, Route, Routes } from "react-router-dom";
import { QueryClientProvider } from "@tanstack/react-query";
import { createQueryClient } from "./app/queryClient";
import { UiHost } from "./lib/ui";
import { LoadingState } from "./shared/ui/components/states";
import { AuthProvider } from "./shared/auth/AuthContext";
import { ProtectedRoute } from "./shared/auth/ProtectedRoute";
import { CompanyProvider } from "./shared/company/CompanyContext";
import { OfficeOnly } from "./shared/company/OfficeOnly";
import { RequireCompany } from "./shared/company/RequireCompany";
import { AppLayout } from "./shared/ui/AppLayout";
import { DiagnosticsDrawer } from "./shared/errors/DiagnosticsDrawer";
import { RouteErrorBoundary } from "./shared/errors/RouteErrorBoundary";
import { AccountPage } from "./pages/AccountPage";
import { DashboardPage } from "./pages/DashboardPage";
import { LoginPage } from "./pages/LoginPage";
import { NotFoundPage } from "./pages/NotFoundPage";
import { ResetPasswordPage } from "./pages/ResetPasswordPage";
import { PortalLayout } from "./pages/portal/PortalLayout";
import {
  AuditPage, CarriersPage, CompanySettingsPage, ControlTowerPage, DestinationsPage, DriversPage,
  FrequenciesPage, IntegrationsPage, LocationsPage, MaterialProfilesPage, OrdersPage, SmartImportPage, OriginsPage, PlanningBoardPage, FleetSimulatorPage, DrivinComparatorPage,
  AppointmentsPage,
  SettlementPage, TolerancePoliciesPage, AccrualsPage, PayablesPage, CostToServePage,
  ClaimsPage, IncidentsPage,
  OwnFleetCostProfilesPage,
  FleetDocumentsPage,
  WorkAssignmentsPage,
  PlanningRunsPage, RateCardsPage, ReportsPage, RoutesPage, SchedulingReleasePage, TripRouteSheetPage, StopPodPrintPage, LocationProposalsPage, TripWorkspacePage, TripsPage, CarrierScorecardPage,
  UsersPage, VehicleTypesPage, VehiclesPage, ZonesPage, OrderTypesPage,
  DeliveryTrackingPage, ShipmentTrackingPage, LiveMapPage,
  DocumentDeliveriesPage, PortalTripPage, PortalTripsPage, PortalInvoicePage, PortalInvoicesPage, PortalCashSummaryPage,
  TrackingPublicPage, TrackingProofOfDeliveryPage, DriverScorecardPage, ExecutionFeedbackPage, CashOnDeliveryPage, CollectionTasksPage,
  CustomerNotificationsPage, GpsProvidersPage,
  TrackingWidgetPage,
  TrackingWidgetSettingsPage,
  AiHubPage, ValuePage,
} from "./app/lazyRoutes";

/**
 * La aplicación y su tabla de rutas.
 *
 * Los proveedores se anidan de dentro afuera por dependencia: el contexto de empresa lee el
 * estado de autenticación y lanza queries, así que va dentro de los dos. El tema queda por
 * fuera de todo, en `main.tsx`, porque tiene que aplicarse igual a la pantalla de login y a un
 * error boundary que a una sesión abierta.
 *
 * `UiHost` se monta una sola vez y por encima de las rutas: los toasts y las confirmaciones son
 * del producto, no de la pantalla que los pidió, y tienen que sobrevivir a una navegación.
 */
/**
 * Suspense + límite de error para las rutas que viven fuera de un armazón (las páginas públicas y
 * las imprimibles): sin menú que conservar, pero tampoco una pantalla en blanco si algo falla.
 */
function StandaloneBoundary({ children, loading = false, publicPage = false }: {
  children: ReactNode; loading?: boolean; publicPage?: boolean;
}) {
  return (
    <RouteErrorBoundary homePath={publicPage ? null : "/"}>
      <Suspense fallback={loading ? <LoadingState minHeight="50vh" /> : null}>{children}</Suspense>
    </RouteErrorBoundary>
  );
}

export default function App() {
  const [queryClient] = useState(createQueryClient);

  return (
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <CompanyProvider>
          <UiHost />
          <DiagnosticsDrawer />
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/reset-password" element={<ResetPasswordPage />} />
            {/* ADR-029: el enlace de seguimiento que el cliente abre desde WhatsApp. Fuera de
                ProtectedRoute y de todo armazón: no hay sesión, no hay menú, y la página no pide
                nada al backend más que su propio token. */}
            <Route path="/t/:token" element={<StandaloneBoundary publicPage><TrackingPublicPage /></StandaloneBoundary>} />
            {/* ADR-041 §3: el enlace «constancia» del mensaje «Entregado» abre el PDF de ese mismo token. */}
            <Route path="/t/:token/constancia" element={<StandaloneBoundary publicPage><TrackingProofOfDeliveryPage /></StandaloneBoundary>} />
            {/* V86: el widget que el embarcador pone en su web (un iframe de widget.js). Igual de público
                que /t/:token; lo que protege un pedido son los 4 dígitos que el cliente escribe. */}
            <Route path="/w/:widgetKey" element={<StandaloneBoundary publicPage><TrackingWidgetPage /></StandaloneBoundary>} />

            <Route element={<ProtectedRoute />}>
              {/* ADR-018: el portal de transportistas, con su propio armazón para el teléfono y
                  sin el menú de oficina. `PortalLayout` es también su puerta: lo abre quien
                  tiene CARRIER_PORTAL en la empresa elegida. */}
              <Route path="portal" element={<PortalLayout />}>
                <Route index element={<PortalTripsPage />} />
                <Route path="trips/:tripId" element={<PortalTripPage />} />
                {/* Fase 65: sus facturas, con `portal.invoice:read`. */}
                <Route path="invoices" element={<PortalInvoicesPage />} />
                <Route path="invoices/:invoiceId" element={<PortalInvoicePage />} />
                {/* V98: «Mi caja», lo cobrado del día y lo que hay que rendir. */}
                <Route path="cash" element={<PortalCashSummaryPage />} />
                <Route path="*" element={<Navigate to="/portal" replace />} />
              </Route>

              {/* La aplicación de oficina. Quien opera la empresa elegida como transportista
                  sale de aquí hacia /portal, sea cual sea la ruta que pidió (incluida `/`). */}
              <Route element={<OfficeOnly />}>
                {/* La hoja de ruta imprimible, fuera del armazón: sin menú ni barra, lo que se ve
                    es lo que sale en el papel. Dentro de RequireCompany como el viaje del que sale,
                    y con su propio Suspense porque el único de la oficina vive en AppLayout. */}
                <Route element={<RequireCompany />}>
                  <Route path="trips/:tripId/print" element={
                    <StandaloneBoundary loading><TripRouteSheetPage /></StandaloneBoundary>
                  } />
                  {/* V82: la constancia de entrega de una parada, imprimible como la hoja de ruta. */}
                  <Route path="trips/:tripId/stops/:stopId/pod" element={
                    <StandaloneBoundary loading><StopPodPrintPage /></StandaloneBoundary>
                  } />
                </Route>
                <Route element={<AppLayout />}>
                  <Route index element={<DashboardPage />} />

                  {/* Fuera de RequireCompany a propósito: un perfil es de la persona, no de la
                      empresa a la que la sesión resulte estar apuntando. */}
                  <Route path="account" element={<AccountPage />} />

                  <Route element={<RequireCompany />}>
                    {/* Dentro de RequireCompany, a diferencia del dashboard: cada número de estas
                        dos pantallas es "de esta empresa", y sin una no hay nada que enseñar. */}
                    <Route path="control-tower" element={<ControlTowerPage />} />
                    {/* ADR-033: el mapa en vivo de la flota. Mismo permiso que la torre de control. */}
                    <Route path="live-map" element={<LiveMapPage />} />
                    <Route path="reporting" element={<ReportsPage />} />
                    {/* ITEM 3: el scorecard. Mismo permiso que los KPIs (`monitoring.transport:read`). */}
                    <Route path="reporting/carriers" element={<CarrierScorecardPage />} />
                    {/* ADR-041 §2: el scorecard de conductores, mismo permiso que los KPIs. */}
                    <Route path="reporting/driver-scorecard" element={<DriverScorecardPage />} />
                    <Route path="reporting/execution-feedback" element={<ExecutionFeedbackPage />} />
                    {/* ADR-035, adenda «AI hub»: el Centro de IA y lo que ahorró. */}
                    <Route path="ai" element={<AiHubPage />} />
                    <Route path="value" element={<ValuePage />} />

                    <Route path="masters/locations" element={<LocationsPage />} />
                    <Route path="masters/location-proposals" element={<LocationProposalsPage />} />
                    <Route path="masters/origins" element={<OriginsPage />} />
                    <Route path="masters/destinations" element={<DestinationsPage />} />
                    <Route path="masters/zones" element={<ZonesPage />} />
                    <Route path="masters/order-types" element={<OrderTypesPage />} />
                    <Route path="masters/frequencies" element={<FrequenciesPage />} />
                    <Route path="masters/routes" element={<RoutesPage />} />
                    {/* Solo lectura y tras `masterdata.material_profile:read`, que la propia
                        pantalla comprueba: la capability del grupo Maestros no lo implica. */}
                    <Route path="masters/material-profiles" element={<MaterialProfilesPage />} />
                    {/* La puerta de entrada de un cliente que migra: cada maestro exige su propio
                        permiso de gestión, que la pantalla y el backend comprueban. */}
                    <Route path="masters/smart-import" element={<SmartImportPage />} />

                    <Route path="fleet/carriers" element={<CarriersPage />} />
                    <Route path="fleet/vehicle-types" element={<VehicleTypesPage />} />
                    <Route path="fleet/vehicles" element={<VehiclesPage />} />
                    <Route path="fleet/drivers" element={<DriversPage />} />
                    <Route path="fleet/documents" element={<FleetDocumentsPage />} />

                    <Route path="orders" element={<OrdersPage />} />
                    <Route path="scheduling" element={<SchedulingReleasePage />} />

                    <Route path="planning" element={<PlanningRunsPage />} />
                    {/* ADR-040. Segmento fijo: gana a `planning/:runId` en el ranking de rutas. */}
                    <Route path="planning/fleet-simulator" element={<FleetSimulatorPage />} />
                    <Route path="planning/drivin-comparator" element={<DrivinComparatorPage />} />
                    <Route path="planning/:runId" element={<PlanningBoardPage />} />

                    <Route path="rates/rate-cards" element={<RateCardsPage />} />
                    {/* Bajo `costing` y no bajo `rates`: una tarifa es un acuerdo comercial con un
                        transportista y esto es un modelo financiero de nuestra propia operación. */}
                    <Route path="costing/own-fleet" element={<OwnFleetCostProfilesPage />} />

                    <Route path="trips" element={<TripsPage />} />
                    <Route path="delivery-tracking" element={<DeliveryTrackingPage />} />
                    <Route path="shipment-tracking" element={<ShipmentTrackingPage />} />
                    <Route path="document-deliveries" element={<DocumentDeliveriesPage />} />
                    <Route path="appointments" element={<AppointmentsPage />} />
                    <Route path="settlement" element={<SettlementPage />} />
                    <Route path="settlement/tolerances" element={<TolerancePoliciesPage />} />
                    <Route path="settlement/accruals" element={<AccrualsPage />} />
                    <Route path="settlement/payables" element={<PayablesPage />} />
                    <Route path="settlement/cost-to-serve" element={<CostToServePage />} />
                    <Route path="settlement/claims" element={<ClaimsPage />} />
                    {/* V93, ADR-041: «Cobranza en ruta». */}
                    <Route path="settlement/cash-on-delivery" element={<CashOnDeliveryPage />} />
                    <Route path="settlement/cash-on-delivery/tasks" element={<CollectionTasksPage />} />
                    <Route path="incidents" element={<IncidentsPage />} />
                    <Route path="work-assignments" element={<WorkAssignmentsPage />} />
                    {/* Una ruta completa y no un drawer sobre la lista: un despachador se queda
                        dentro de un viaje durante minutos, y `/trips/{id}` es lo que se pega en un
                        chat cuando alguien pregunta dónde está un camión. */}
                    <Route path="trips/:tripId" element={<TripWorkspacePage />} />

                    {/* Configuración. Dentro de RequireCompany como cualquier otra pantalla de
                        administración: las dos van de *esta* empresa, y los endpoints que hay
                        detrás rechazan una petición sin X-Company-Id. */}
                    <Route path="settings/company" element={<CompanySettingsPage />} />
                    <Route path="settings/users" element={<UsersPage />} />
                    <Route path="settings/integrations" element={<IntegrationsPage />} />
                    <Route path="settings/customer-notifications" element={<CustomerNotificationsPage />} />
                    <Route path="settings/gps-providers" element={<GpsProvidersPage />} />
                    <Route path="settings/tracking-widget" element={<TrackingWidgetSettingsPage />} />

                    {/* El histórico de auditoría, al lado de la administración de usuarios que en
                        buena parte explica. Solo lectura y tras su propio permiso: quién hizo qué
                        no es algo que todo planificador necesite. */}
                    <Route path="security/audit" element={<AuditPage />} />
                  </Route>

                  <Route path="*" element={<NotFoundPage />} />
                </Route>
              </Route>
            </Route>
          </Routes>
        </CompanyProvider>
      </AuthProvider>
    </QueryClientProvider>
  );
}
