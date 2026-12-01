import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { TripDetailView } from "../../shared/api/planningApi";
import { IncidentPlaybook, claimIsPrimary, playbookFor } from "./IncidentPlaybook";
import workspaceSource from "../trips/TripWorkspacePage.tsx?raw";

/**
 * Qué hacer con una incidencia según su tipo. Lo que se protege: una demora por tráfico no ofrece
 * reclamo (un reclamo es por mercadería faltante o dañada) y sí reoptimizar, chat y resolver; una
 * diferencia de carga trae el reclamo como acción principal; y el espacio del viaje usa este mismo
 * componente, para que un tipo diga lo mismo en los dos lugares.
 */

function trip(status: string, pending: number): Pick<TripDetailView, "trip" | "stops"> {
  return {
    trip: { id: "trip-1", shipmentNumber: "SH-1", status, carrierId: "car-1" } as unknown as TripDetailView["trip"],
    stops: Array.from({ length: pending }, (_, i) => ({ id: `s${i}`, executionStatus: "PENDING" })) as unknown as TripDetailView["stops"],
  };
}

beforeEach(() => {
  vi.stubGlobal("fetch", vi.fn(async () => new Response(JSON.stringify({ messages: [], unreadCount: 0 }), {
    status: 200, headers: { "content-type": "application/json" },
  })));
});
afterEach(() => vi.unstubAllGlobals());

function renderPlaybook(type: string, open = true, status = "IN_TRANSIT") {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <IncidentPlaybook
          companyId="company-1" exceptionId="exc-1" exceptionType={type} open={open} trip={trip(status, 3)}
          canResolve canClaim canChat canReoptimize canApplyReoptimization onResolve={() => undefined}
        />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("el playbook de una incidencia", () => {
  it("demora por tráfico: pasos, reoptimizar, mapa, chat y resolver; sin reclamo", () => {
    renderPlaybook("TRAFFIC_DELAY");
    expect(screen.getByRole("region", { name: "¿Qué hacer?" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /reoptimizar en ruta/i })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /ver en el mapa/i })).toHaveAttribute("href", "/live-map?trip=trip-1");
    expect(screen.getByRole("button", { name: /chat con conductor/i })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /^resolver$/i })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /abrir reclamo/i })).not.toBeInTheDocument();
  });

  it("diferencia de carga: el reclamo es la acción principal y no se ofrece reoptimizar", () => {
    renderPlaybook("LOAD_DISCREPANCY");
    expect(screen.getByRole("link", { name: /abrir reclamo/i })).toHaveAttribute("href", "/settlement/claims?fromException=exc-1");
    expect(screen.queryByRole("button", { name: /reoptimizar en ruta/i })).not.toBeInTheDocument();
  });

  it("avería: el reclamo queda como secundario, solo si hubo daño", () => {
    renderPlaybook("VEHICLE_BREAKDOWN");
    expect(screen.getByText(/si hubo daño o faltante/i)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /abrir reclamo/i })).toBeInTheDocument();
  });

  it("dirección no encontrada: lleva a las ubicaciones propuestas", () => {
    renderPlaybook("ADDRESS_NOT_FOUND");
    expect(screen.getByRole("link", { name: /ubicaciones propuestas/i })).toHaveAttribute("href", "/masters/location-proposals");
    expect(screen.queryByRole("link", { name: /abrir reclamo/i })).not.toBeInTheDocument();
  });

  it("una incidencia resuelta no muestra pasos ni resolver", () => {
    renderPlaybook("TRAFFIC_DELAY", false);
    expect(screen.queryByRole("region", { name: "¿Qué hacer?" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^resolver$/i })).not.toBeInTheDocument();
  });

  it("cada tipo tiene pasos, y el reclamo es principal solo donde corresponde", () => {
    for (const type of ["TRAFFIC_DELAY", "VEHICLE_BREAKDOWN", "LOAD_DISCREPANCY", "DELIVERY_REJECTED",
      "DELIVERY_FAILED", "CUSTOMER_CLOSED", "ADDRESS_NOT_FOUND", "OTHER"]) {
      expect(playbookFor(type).steps.length).toBeGreaterThanOrEqual(2);
    }
    expect(claimIsPrimary("LOAD_DISCREPANCY")).toBe(true);
    expect(claimIsPrimary("DELIVERY_REJECTED")).toBe(true);
    expect(claimIsPrimary("TRAFFIC_DELAY")).toBe(false);
    expect(claimIsPrimary("UNKNOWN_TYPE")).toBe(false);
  });

  it("el espacio del viaje usa el mismo playbook y ya no ofrece el reclamo suelto en cada incidencia", () => {
    expect(workspaceSource).toContain("<IncidentPlaybook");
    expect(workspaceSource).not.toContain("fromException=${exception.id}");
  });
});
