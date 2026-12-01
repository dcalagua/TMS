import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { GpsConnection, GpsDevices } from "../../shared/api/gpsProvidersApi";
import { autoAssign, connectionState, duplicateVehicles, webhookUrl } from "./gpsProviders";
import { searchVendors, vendorInitials, vendorOfConnection } from "./gpsVendorCatalogue";

/**
 * «Proveedores GPS» (V85): la lista con el estado de cada conexión, el alta de Geotab con la prueba y el
 * mapeo automático por placa, el secreto del webhook mostrado una sola vez, y que ninguna credencial
 * vuelve del servidor a la pantalla. La red es un `fetch` falso; la empresa, su valor.
 */

let permissions: string[] = [];
vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "DEMO", name: "Demo" },
    hasCapability: () => true,
    hasPermission: (permission: string) => permissions.includes(permission),
  }),
}));

import { GpsProvidersPage } from "./GpsProvidersPage";
import { axe } from "../../a11y/axe";

function connection(overrides: Partial<GpsConnection> = {}): GpsConnection {
  return {
    id: "conn-geotab", provider: "GEOTAB", displayName: "Geotab Lima", enabled: true, sourceSlug: "geotab",
    endpointUrl: "https://my.geotab.com", accountLabel: "acme · api@acme.pe", accessConfigured: true,
    credentialHint: null, accessUpdatedAt: "2026-11-30T15:00:00Z", fieldMapping: null, pollIntervalSeconds: 60,
    polled: true, pollingEnabled: true, webhookPath: null, lastPollAt: "2026-11-30T15:10:00Z", lastPollStatus: "OK",
    lastPollError: null, lastPollPositions: 12, consecutiveFailures: 0, circuitOpenUntil: null, nextPollAt: null,
    lastReceivedAt: null, mappedDevices: 3, version: 1, createdAt: "2026-11-30T15:00:00Z",
    updatedAt: "2026-11-30T15:00:00Z", ...overrides,
  };
}

const WEBHOOK = connection({
  id: "conn-hook", provider: "GENERIC_WEBHOOK", displayName: "Sitrack", sourceSlug: "sitrack", polled: false,
  endpointUrl: null, accountLabel: null, credentialHint: "Ab9z", webhookPath: "/integration/v1/gps/conn-hook/positions",
  lastPollAt: null, lastPollStatus: null, lastPollPositions: null, mappedDevices: 0,
});

const DEVICES: GpsDevices = {
  ok: true, errorKind: null, error: null,
  devices: [
    { externalDeviceId: "b1", name: "Camión ABC-123", licensePlate: "ABC-123", vehicleId: null,
      suggestedVehicleId: "veh-1", seenByProvider: true },
    { externalDeviceId: "b2", name: "Sin placa", licensePlate: null, vehicleId: null, suggestedVehicleId: null,
      seenByProvider: true },
  ],
  vehicles: [
    { id: "veh-1", code: "TR-01", licensePlate: "ABC-123" },
    { id: "veh-2", code: "TR-02", licensePlate: "XYZ-987" },
  ],
};

let fetchMock: ReturnType<typeof vi.fn>;
let listed: GpsConnection[];

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

function bodyOf(call: unknown[]): Record<string, unknown> {
  const init = call[1] as RequestInit | undefined;
  return init?.body ? JSON.parse(String(init.body)) : {};
}

function callsTo(fragment: string, method: string) {
  return fetchMock.mock.calls.filter(([url, init]) =>
    String(url).includes(fragment) && ((init as RequestInit | undefined)?.method ?? "GET") === method);
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={["/settings/gps-providers"]}>
        <GpsProvidersPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  permissions = ["integration.client:read", "integration.client:manage"];
  listed = [connection(), WEBHOOK];
  fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    const path = String(url);
    const method = init?.method ?? "GET";
    if (path.endsWith("/gps-connections") && method === "GET") return json(listed);
    if (path.endsWith("/gps-connections") && method === "POST") {
      const body = JSON.parse(String(init?.body));
      if (body.provider === "GENERIC_WEBHOOK") {
        return json({ connection: { ...WEBHOOK, id: "conn-new-hook", displayName: body.displayName,
          webhookPath: "/integration/v1/gps/conn-new-hook/positions" }, webhookSecret: "tmsg_SECRETO_UNA_VEZ_123", notice: "x" }, 201);
      }
      return json({ connection: connection({ id: "conn-new", displayName: body.displayName, mappedDevices: 0 }),
        webhookSecret: null, notice: null }, 201);
    }
    if (path.includes("/test")) return json(DEVICES);
    if (path.includes("/devices") && method === "PUT") return json(DEVICES);
    if (path.includes("/devices")) return json(DEVICES);
    return json({});
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("GpsProvidersPage", () => {
  it("lists each connection with its state and never shows a credential", async () => {
    renderPage();

    expect(await screen.findByText("Geotab Lima")).toBeInTheDocument();
    expect(screen.getByText("Conectada")).toBeInTheDocument();
    expect(screen.getByText("Sitrack")).toBeInTheDocument();
    expect(screen.getByText("Esperando el primer envío")).toBeInTheDocument();
    expect(screen.getByText(/Cada 1 min/)).toBeInTheDocument();
    expect(document.body.textContent).not.toContain("password");
  });

  it("connects a Geotab account, tests it and maps the suggested vehicle by plate", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Agregar proveedor" }));
    fireEvent.click(screen.getByRole("button", { name: "Elegir Geotab" }));

    fireEvent.change(screen.getByLabelText(/^Nombre\s*\*?$/, { selector: "input" }), { target: { value: "Geotab Norte" } });
    fireEvent.change(screen.getByLabelText("Base de datos"), { target: { value: "acme" } });
    fireEvent.change(screen.getByLabelText("Usuario de Geotab"), { target: { value: "api@acme.pe" } });
    fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "S3creta!" } });
    fireEvent.click(screen.getByRole("button", { name: "Conectar" }));

    await waitFor(() => expect(callsTo("/gps-connections", "POST")).toHaveLength(1));
    const created = bodyOf(callsTo("/gps-connections", "POST")[0]);
    expect(created).toMatchObject({ provider: "GEOTAB", displayName: "Geotab Norte",
      credentials: { database: "acme", userName: "api@acme.pe", password: "S3creta!" } });

    // Lo siguiente tras conectar: probar y ver los dispositivos.
    expect(await screen.findByText(/Conexión correcta: el proveedor informó 2 dispositivos/)).toBeInTheDocument();
    expect(callsTo("/conn-new/test", "POST")).toHaveLength(1);
    expect(screen.getByText("Sugerido: ABC-123 · TR-01")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Auto-asignar por placa o nombre" }));
    fireEvent.click(screen.getByRole("button", { name: "Guardar" }));
    await waitFor(() => expect(callsTo("/conn-new/devices", "PUT")).toHaveLength(1));
    expect(bodyOf(callsTo("/conn-new/devices", "PUT")[0])).toEqual({ devices: [
      { externalDeviceId: "b1", externalDeviceName: "Camión ABC-123", vehicleId: "veh-1" },
      { externalDeviceId: "b2", externalDeviceName: "Sin placa", vehicleId: null },
    ] });
  });

  it("creates a generic webhook and shows its signing secret once, with the URL", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Agregar proveedor" }));
    fireEvent.click(screen.getByRole("button", { name: "Elegir Otro proveedor (webhook genérico)" }));
    expect(screen.getByRole("combobox", { name: "Proveedor" })).toHaveTextContent("Webhook genérico");
    fireEvent.change(screen.getByLabelText(/^Nombre\s*\*?$/, { selector: "input" }), { target: { value: "Wisetrack" } });
    fireEvent.change(screen.getByLabelText("Nombre del GPS en el mapa"), { target: { value: "wisetrack" } });
    fireEvent.click(screen.getByRole("button", { name: "Conectar" }));

    expect(await screen.findByText("tmsg_SECRETO_UNA_VEZ_123")).toBeInTheDocument();
    expect(screen.getByText(/\/integration\/v1\/gps\/conn-new-hook\/positions/)).toBeInTheDocument();
    const created = bodyOf(callsTo("/gps-connections", "POST")[0]);
    expect(created).toMatchObject({ provider: "GENERIC_WEBHOOK", sourceSlug: "wisetrack" });
    expect(created.credentials).toBeUndefined();
  });

  it("is read-only without integration.client:manage", async () => {
    permissions = ["integration.client:read"];
    renderPage();

    expect(await screen.findByText("Geotab Lima")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Agregar proveedor" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Probar conexión/ })).not.toBeInTheDocument();
    expect(screen.getByText("Puedes ver los proveedores GPS, pero no cambiarlos.")).toBeInTheDocument();
  });

  it("says so when there is no access at all", () => {
    permissions = [];
    renderPage();
    expect(screen.getByText("Sin acceso a los proveedores GPS")).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
  });
});

describe("catálogo de proveedores (Perú primero)", () => {
  it("lists the Peruvian providers first, each with its honest connection kind and no logo", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Agregar proveedor" }));
    expect(screen.getByText("Elija su proveedor")).toBeInTheDocument();
    const peru = screen.getByRole("region", { name: "Proveedores en Perú" });
    for (const name of ["Hunter Perú", "Comsatel", "Wisetrack Perú", "Protemax", "Zonar", "Smart-GPS"]) {
      expect(within(peru).getByText(name)).toBeInTheDocument();
    }
    expect(within(peru).getAllByText("Webhook firmado (el proveedor envía las posiciones)")).toHaveLength(6);
    expect(within(peru).queryByText(/certificad|oficial/i)).toBeNull();
    expect(document.querySelectorAll("img")).toHaveLength(0);
    expect(screen.getByText(/SUTRAN/)).toBeInTheDocument();
    expect(screen.getByRole("region", { name: "Plataformas globales" })).toHaveTextContent("Geotab");
  });

  it("searches without accents and offers the generic webhook when nothing matches", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Agregar proveedor" }));
    fireEvent.change(screen.getByLabelText("Buscar proveedor"), { target: { value: "hunter peru" } });
    expect(screen.getByRole("button", { name: "Elegir Hunter Perú" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Elegir Comsatel" })).toBeNull();
    fireEvent.change(screen.getByLabelText("Buscar proveedor"), { target: { value: "zzz" } });
    expect(screen.getByText(/Ningún proveedor coincide/)).toBeInTheDocument();
  });

  it("choosing a Peruvian provider pre-fills the webhook, its name and source, and says what to ask for", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Agregar proveedor" }));
    fireEvent.click(screen.getByRole("button", { name: "Elegir Comsatel" }));
    expect(screen.getByRole("combobox", { name: "Proveedor" })).toHaveTextContent("Webhook genérico");
    expect(screen.getByLabelText(/^Nombre\s*\*?$/, { selector: "input" })).toHaveValue("Comsatel");
    expect(screen.getByLabelText("Nombre del GPS en el mapa")).toHaveValue("comsatel");
    expect(screen.getByText("Qué pedirle a Comsatel")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Conectar" }));
    await waitFor(() => expect(callsTo("/gps-connections", "POST")).toHaveLength(1));
    expect(bodyOf(callsTo("/gps-connections", "POST")[0]))
      .toMatchObject({ provider: "GENERIC_WEBHOOK", displayName: "Comsatel", sourceSlug: "comsatel" });
  });

  it("the helpers fold accents, build initials and recognise a vendor by the connection name", () => {
    expect(searchVendors("protémax").map((vendor) => vendor.id)).toEqual(["protemax"]);
    expect(vendorInitials("Hunter Perú")).toBe("HP");
    expect(vendorInitials("Wialon (Gurtam)")).toBe("W");
    expect(vendorOfConnection("Hunter Perú · flota Lima")?.id).toBe("hunter");
    expect(vendorOfConnection("Mi GPS")).toBeNull();
  });
});

describe("gpsProviders helpers", () => {
  it("auto-assign takes free suggestions only, and duplicates are caught", () => {
    const { next, assigned } = autoAssign(DEVICES.devices, { b1: null, b2: "veh-1" });
    expect(assigned).toBe(0);
    expect(next.b1).toBeNull();
    expect(autoAssign(DEVICES.devices, {}).next.b1).toBe("veh-1");
    expect(duplicateVehicles({ a: "veh-1", b: "veh-1", c: null })).toEqual(["veh-1"]);
  });

  it("the state reads the circuit, the credential and the switch", () => {
    const now = new Date("2026-11-30T16:00:00Z");
    expect(connectionState(connection({ lastPollStatus: "AUTH_FAILED" }), now).label).toBe("Credenciales rechazadas");
    expect(connectionState(connection({ circuitOpenUntil: "2026-11-30T16:10:00Z" }), now).label).toBe("En pausa por fallos");
    expect(connectionState(connection({ pollingEnabled: false }), now).label).toBe("Consulta apagada en este servidor");
    expect(connectionState(connection({ enabled: false }), now).label).toBe("Desactivada");
  });

  it("builds the webhook URL from the integration base", () => {
    expect(webhookUrl("/integration/v1/gps/abc/positions", "https://api.example.com/integration/v1"))
      .toBe("https://api.example.com/integration/v1/gps/abc/positions");
  });
});

// E3: barrida de accesibilidad de las pantallas nuevas. axe cubre una parte de la WCAG (nombres,
// etiquetas, roles, ARIA); el contraste y el orden de foco se miran en el navegador.
describe("accesibilidad (axe)", () => {
  it("no tiene violaciones detectables con los datos cargados", async () => {
    const { container } = renderPage();
    await screen.findByText("Geotab Lima");
    expect(await axe(container)).toHaveNoViolations();
  });
});
