import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { AdministeredUserView, RoleView } from "../../shared/api/administrationApi";
import { roleDescription, roleLabel } from "../../lib/enums";

/**
 * D3 (QAS 2026-10-22): «Usuarios y accesos» mostraba los roles con el nombre de `tms.role`, en
 * inglés («Organization administrator», «Planner»…). Se presentan por su código, en español, y un
 * rol que esta versión no conoce cae al nombre del servidor.
 */

vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "DEMO", name: "Demo" },
    hasCapability: () => true,
    hasPermission: () => true,
  }),
}));

import { UsersPage } from "./UsersPage";

const role = (code: string, name: string): RoleView => ({
  code, name, description: `${name} (server)`, scopeLevel: "COMPANY", assignable: true, permissionCodes: [],
});

const ROLES: RoleView[] = [
  role("ORGANIZATION_ADMIN", "Organization administrator"),
  role("COMPANY_ADMIN", "Company administrator"),
  role("PLANNER", "Planner"),
  role("VIEWER", "Viewer"),
  { ...role("CARRIER_OPERATOR", "Carrier operator"), scopeLevel: "CARRIER" },
  role("CUSTOM_AUDITOR", "Auditor externo"),
];

const USER: AdministeredUserView = {
  membershipId: "m-1", appUserId: "u-1", email: "ana@example.invalid", fullName: "Ana Torres",
  userActive: true, membershipActive: true, organizationWide: false,
  roleCodes: ["COMPANY_ADMIN", "PLANNER", "VIEWER", "CUSTOM_AUDITOR"], createdAt: "2026-10-01T00:00:00Z",
  carrierId: null, carrierName: null, accountLinked: true, driverId: null, driverName: null,
};

function json(body: unknown): Response {
  return new Response(JSON.stringify(body), { status: 200, headers: { "content-type": "application/json" } });
}

beforeEach(() => {
  vi.stubGlobal("fetch", vi.fn(async (input: string) => {
    const url = new URL(input);
    if (url.pathname.endsWith("/admin/users/roles")) return json(ROLES);
    if (url.pathname.endsWith("/admin/users")) return json({ content: [USER], page: 0, size: 25, totalElements: 1 });
    return json({ content: [], page: 0, size: 200, totalElements: 0 });
  }));
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("los roles en «Usuarios y accesos»", () => {
  it("la tabla los nombra en español; uno desconocido, con el nombre del servidor", async () => {
    render(
      <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
        <MemoryRouter>
          <UsersPage />
        </MemoryRouter>
      </QueryClientProvider>,
    );

    const row = (await screen.findByText("Ana Torres")).closest("tr") as HTMLElement;
    expect(await within(row).findByText("Administrador de la empresa")).toBeInTheDocument();
    expect(within(row).getByText("Planificador")).toBeInTheDocument();
    expect(within(row).getByText("Consulta")).toBeInTheDocument();
    expect(within(row).getByText("Auditor externo")).toBeInTheDocument();
    expect(screen.queryByText(/administrator|Planner|Viewer/)).not.toBeInTheDocument();
  });

  it("roleLabel y roleDescription cubren los cinco roles del catálogo", () => {
    expect(roleLabel("ORGANIZATION_ADMIN", "Organization administrator")).toBe("Administrador de la organización");
    expect(roleLabel("CARRIER_OPERATOR", "Carrier operator")).toBe("Operador del transportista");
    expect(roleLabel("UNKNOWN_ROLE")).toBe("UNKNOWN_ROLE");
    expect(roleDescription("PLANNER", "Reads master data")).toMatch(/^Lee datos maestros/);
    expect(roleDescription("UNKNOWN_ROLE", "Server text")).toBe("Server text");
  });
});

/** ADR-031: quien no tiene cuenta de acceso se ve así, y se le puede reenviar la invitación. */
describe("la invitación en «Usuarios y accesos»", () => {
  it("marca a quien no tiene cuenta y reenvía su invitación", async () => {
    const pending: AdministeredUserView = { ...USER, membershipId: "m-2", email: "nuevo@example.invalid",
      fullName: "Nuevo Usuario", accountLinked: false };
    const fetchMock = vi.fn(async (input: string, init?: RequestInit) => {
      const url = new URL(input);
      if (url.pathname.endsWith("/resend-invitation") && init?.method === "POST") return new Response(null, { status: 202 });
      if (url.pathname.endsWith("/admin/users/roles")) return json(ROLES);
      if (url.pathname.endsWith("/admin/users")) return json({ content: [pending], page: 0, size: 25, totalElements: 1 });
      return json({ content: [], page: 0, size: 200, totalElements: 0 });
    });
    vi.stubGlobal("fetch", fetchMock);
    const user = (await import("@testing-library/user-event")).default.setup();

    render(
      <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
        <MemoryRouter>
          <UsersPage />
        </MemoryRouter>
      </QueryClientProvider>,
    );

    const row = (await screen.findByText("Nuevo Usuario")).closest("tr") as HTMLElement;
    expect(within(row).getByText("Sin cuenta de acceso")).toBeInTheDocument();

    await user.click(within(row).getByRole("button", { name: "Abrir menú de acciones" }));
    await user.click(await screen.findByRole("menuitem", { name: /Reenviar invitación/ }));

    expect(fetchMock.mock.calls.some(([input, init]) =>
      String(input).endsWith("/admin/users/m-2/resend-invitation") && (init as RequestInit | undefined)?.method === "POST"))
      .toBe(true);
  });
});

/** ADR-044: un usuario conductor se liga a un conductor de la flota de su transportista. */
describe("el conductor del transportista en «Usuarios y accesos»", () => {
  const CARRIER_ROLES: RoleView[] = [
    ...ROLES,
    { ...role("CARRIER_DRIVER", "Carrier driver"), scopeLevel: "DRIVER" },
  ];

  it("operador o conductor, nunca los dos; con conductor se pide el de la flota", async () => {
    const { needsDriver, rolesForMembership, selectCarrierRole } = await import("../../shared/api/administrationApi");
    expect(rolesForMembership(CARRIER_ROLES, true).map((r) => r.code)).toEqual(["CARRIER_OPERATOR", "CARRIER_DRIVER"]);
    expect(rolesForMembership(CARRIER_ROLES, false).map((r) => r.code)).not.toContain("CARRIER_DRIVER");
    expect(selectCarrierRole(CARRIER_ROLES, ["CARRIER_OPERATOR"], "CARRIER_DRIVER")).toEqual(["CARRIER_DRIVER"]);
    expect(needsDriver(CARRIER_ROLES, ["CARRIER_DRIVER"])).toBe(true);
    expect(needsDriver(CARRIER_ROLES, ["CARRIER_OPERATOR"])).toBe(false);
    expect(roleLabel("CARRIER_DRIVER", "Carrier driver")).toBe("Conductor del transportista");
  });

  it("la lista dice a qué conductor está ligado", async () => {
    const driverUser: AdministeredUserView = { ...USER, membershipId: "m-3", fullName: "Juan Chofer",
      roleCodes: ["CARRIER_DRIVER"], carrierId: "c-1", carrierName: "Transportes SA", driverId: "d-1",
      driverName: "Juan Pérez" };
    vi.stubGlobal("fetch", vi.fn(async (input: string) => {
      const url = new URL(input);
      if (url.pathname.endsWith("/admin/users/roles")) return json(CARRIER_ROLES);
      if (url.pathname.endsWith("/admin/users")) return json({ content: [driverUser], page: 0, size: 25, totalElements: 1 });
      return json({ content: [], page: 0, size: 200, totalElements: 0 });
    }));
    render(
      <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
        <MemoryRouter>
          <UsersPage />
        </MemoryRouter>
      </QueryClientProvider>,
    );
    const row = (await screen.findByText("Juan Chofer")).closest("tr") as HTMLElement;
    expect(within(row).getByText("Conductor: Juan Pérez")).toBeInTheDocument();
  });

  it("al invitar con el rol de conductor, envía el transportista y el conductor elegidos", async () => {
    const fetchMock = vi.fn(async (input: string, init?: RequestInit) => {
      const url = new URL(input);
      if (url.pathname.endsWith("/admin/users") && init?.method === "POST") {
        return json({ ...USER, membershipId: "m-9", roleCodes: ["CARRIER_DRIVER"], carrierId: "c-1", driverId: "d-1" });
      }
      if (url.pathname.endsWith("/admin/users/roles")) return json(CARRIER_ROLES);
      if (url.pathname.endsWith("/carriers")) {
        return json({ content: [{ id: "c-1", code: "TRSA", businessName: "Transportes SA" }], page: 0, size: 200, totalElements: 1 });
      }
      if (url.pathname.endsWith("/fleet/drivers")) {
        return json({ content: [
          { id: "d-1", code: "CH-1", fullName: "Juan Pérez", linkedUser: null },
          { id: "d-2", code: "CH-2", fullName: "Rosa Díaz",
            linkedUser: { membershipId: "m-7", appUserId: "u-7", fullName: "Rosa", email: "rosa@example.invalid", active: true } },
        ], page: 0, size: 200, totalElements: 2 });
      }
      return json({ content: [], page: 0, size: 200, totalElements: 0 });
    });
    vi.stubGlobal("fetch", fetchMock);
    const user = (await import("@testing-library/user-event")).default.setup();
    const { UserFormDrawer } = await import("./UserFormDrawer");
    const onSaved = vi.fn();
    render(
      <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
        <UserFormDrawer companyId="company-1" user={null} onClose={() => undefined} onSaved={onSaved} />
      </QueryClientProvider>,
    );

    await user.type(await screen.findByLabelText(/Correo electrónico/), "juan@example.invalid");
    await user.type(screen.getByLabelText(/^Nombre/), "Juan Chofer");
    await user.click(screen.getByRole("combobox", { name: "Transportista" }));
    await user.click(await screen.findByRole("option", { name: "Transportes SA" }));
    await user.click(await screen.findByRole("checkbox", { name: /Conductor del transportista/ }));
    await user.click(await screen.findByRole("combobox", { name: /Conductor de la flota/ }));
    expect(await screen.findByRole("option", { name: /Rosa Díaz .* ya ligado a rosa@example.invalid/ }))
      .toHaveAttribute("aria-disabled", "true");
    await user.click(screen.getByRole("option", { name: /Juan Pérez/ }));
    await user.click(screen.getByRole("button", { name: "Invitar persona" }));

    await vi.waitFor(() => expect(onSaved).toHaveBeenCalled());
    const driversCall = fetchMock.mock.calls.find(([input]) => new URL(String(input)).pathname.endsWith("/fleet/drivers"))!;
    expect(new URL(String(driversCall[0])).searchParams.get("carrierId")).toBe("c-1");
    const [, init] = fetchMock.mock.calls.find(([input, request]) =>
      new URL(String(input)).pathname.endsWith("/admin/users") && (request as RequestInit | undefined)?.method === "POST")!;
    expect(JSON.parse(String((init as RequestInit).body))).toMatchObject({
      email: "juan@example.invalid", roleCodes: ["CARRIER_DRIVER"], carrierId: "c-1", driverId: "d-1",
    });
  });
});
