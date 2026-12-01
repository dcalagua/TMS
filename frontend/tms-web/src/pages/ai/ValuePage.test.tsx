import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { VALUE_FIXTURE } from "./aiHubFixtures";

/**
 * Valor generado: el total, una baldosa por cifra con su «¿Cómo se calcula?», la marca de suposición,
 * lo que no se mide, y la exportación a Excel.
 */

let permissions: string[] = [];
vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "DEMO", name: "Demo" },
    hasPermission: (permission: string) => permissions.includes(permission),
    hasCapability: () => true,
  }),
}));

// recharts mide su contenedor, que en jsdom es 0x0: no es lo que estas pruebas afirman.
vi.mock("./ValueTrendChart", () => ({ ValueTrendChart: () => <div data-testid="value-trend" /> }));

const saved = vi.fn();
vi.mock("../../shared/api/httpClient", async (importOriginal) => {
  const original = await importOriginal<typeof import("../../shared/api/httpClient")>();
  return { ...original, saveDownloadedFile: (...args: unknown[]) => saved(...args) };
});

import { ValuePage } from "./ValuePage";
import { axe } from "../../a11y/axe";

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

let fetchMock: ReturnType<typeof vi.fn>;

beforeEach(() => {
  permissions = [];
  saved.mockReset();
  fetchMock = vi.fn(async (input: RequestInfo | URL) => {
    const url = String(input);
    if (url.includes("/intelligence/value")) return json(VALUE_FIXTURE);
    if (url.includes("/intelligence/hub/settings")) return json({ proactiveAlerts: true, assumptions: VALUE_FIXTURE.assumptions });
    return json({}, 404);
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: 0 } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <ValuePage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("ValuePage", () => {
  it("shows the total, a tile per metric and the trend", async () => {
    renderPage();

    expect((await screen.findByTestId("value-total")).textContent).toMatch(/525/);
    expect(within(screen.getByTestId("value-metric-KM_SAVED")).getByText("50 km")).toBeInTheDocument();
    expect(within(screen.getByTestId("value-metric-KM_SAVED")).getByText("Medido")).toBeInTheDocument();
    expect(within(screen.getByTestId("value-metric-PLANNING_HOURS_SAVED")).getByText("Incluye una suposición"))
      .toBeInTheDocument();
    expect(within(screen.getByTestId("value-metric-CUSTOMER_SATISFACTION")).getAllByText(/Sin permiso/).length)
      .toBeGreaterThan(0);
    expect(screen.getByTestId("value-trend")).toBeInTheDocument();
    expect(screen.getByText(/Recuperado en otras monedas/)).toBeInTheDocument();
    expect(screen.getByText(/Lo que no medimos/)).toBeInTheDocument();
  });

  it("explains how a number is computed, with its source", async () => {
    renderPage();
    const tile = await screen.findByTestId("value-metric-KM_SAVED");

    await userEvent.click(within(tile).getByRole("button", { name: "¿Cómo se calcula?" }));

    expect(await screen.findByText(/de 3 viajes cuya secuencia aplicó el optimizador/)).toBeInTheDocument();
    expect(screen.getByText(/kilómetros antes y después de optimizar/)).toBeInTheDocument();
  });

  it("exports the report to Excel", async () => {
    renderPage();
    await screen.findByTestId("value-total");

    await userEvent.click(screen.getByRole("button", { name: "Exportar a Excel" }));

    expect(saved).toHaveBeenCalledTimes(1);
    const [file, name] = saved.mock.calls[0] as [{ blob: Blob }, string];
    expect(name).toBe("tms-valor-generado-2026-09-02-2026-11-30.xlsx");
    expect(file.blob.size).toBeGreaterThan(0);
  });

  it("asks for the range the user picked, and lets only an AI administrator edit the assumptions", async () => {
    renderPage();
    await screen.findByTestId("value-total");
    expect(fetchMock.mock.calls.some(([url]) => /\/intelligence\/value\?from=\d{4}-\d{2}-\d{2}&to=/.test(String(url))))
      .toBe(true);

    await userEvent.click(screen.getByRole("button", { name: "Supuestos" }));

    expect(await screen.findByText("Solo un administrador de IA puede cambiar los supuestos.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Guardar" })).not.toBeInTheDocument();
  });
});

// E3: barrida de accesibilidad de las pantallas nuevas. axe cubre una parte de la WCAG (nombres,
// etiquetas, roles, ARIA); el contraste y el orden de foco se miran en el navegador.
describe("accesibilidad (axe)", () => {
  it("no tiene violaciones detectables con los datos cargados", async () => {
    const { container } = renderPage();
    await screen.findByTestId("value-total");
    expect(await axe(container)).toHaveNoViolations();
  });
});
