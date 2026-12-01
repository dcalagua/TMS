import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { DrivinComparisonView, DrivinRouteView } from "../../shared/api/drivinComparisonApi";
import { excelRows, headline, rulerNote } from "./drivinComparison";

/**
 * «Comparador Drivin vs EBIM»: subir la exportación, comparar y ver el titular, los indicadores, la
 * tabla por ruta y la nota de la regla de medición. La red es el módulo del API simulado; los mapas
 * se sustituyen por un marcador (Leaflet no dibuja en jsdom).
 */

vi.mock("../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "QAS-VALLE-NORTE", name: "Grupo Valle Norte" },
    hasCapability: () => true,
    hasPermission: () => true,
  }),
}));

const compareWithDrivin = vi.fn();
vi.mock("../../shared/api/drivinComparisonApi", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../shared/api/drivinComparisonApi")>()),
  compareWithDrivin: (...args: unknown[]) => compareWithDrivin(...args),
}));

vi.mock("../../shared/maps/MultiRouteMap", () => ({
  MultiRouteMap: ({ ariaLabel, routes }: { ariaLabel: string; routes: unknown[] }) =>
    <div role="img" aria-label={ariaLabel}>{routes.length}</div>,
}));

import { DrivinComparatorPage } from "./DrivinComparatorPage";

function route(id: string, km: number, over: Partial<DrivinRouteView> = {}): DrivinRouteView {
  return {
    routeId: id, vehicle: `PL-${id}`, stops: 11, km, minutes: 300, lateStops: 0, loadKg: 1100,
    utilisationPercent: 31.4, reportedKm: null, cost: km * 3.5, stopNames: ["A", "B"],
    path: [[-12.027, -77.119], [-12.0, -77.05], [-12.01, -77.04]], ...over,
  };
}

const VIEW: DrivinComparisonView = {
  fileName: "drivin-export-rutas.xlsx", rowsRead: 80,
  mapping: [{ field: "ROUTE", column: "Ruta" }, { field: "VEHICLE", column: "Vehículo" }],
  headers: ["Ruta", "Vehículo", "Secuencia"], warnings: ["2 parada(s) sin coordenadas quedaron fuera de ambos planes por igual."],
  excludedStops: [{ rowNumber: 5, routeId: "R01", customer: "Bodega X", address: "Av. 1" },
    { rowNumber: 9, routeId: "R02", customer: "Bodega Y", address: null }],
  geocodedStops: 0, depotLatitude: -12.027, depotLongitude: -77.119, depotSource: "FILE", distanceMode: "ESTIMATED",
  capacitySource: "FILE", engine: "OPTIMIZED_VRP_V1", optimisationMillis: 6900, costPerKm: 3.5, co2KgPerKm: 0.85,
  drivin: {
    vehiclesUsed: 7, stops: 78, unplannedStops: 0, km: 388.1, hours: 35.5, minutes: 2130, lateStops: 1,
    utilisationPercent: 30.8, cost: 1358.35, co2Kg: 330, reportedKm: 401.2,
    routes: [route("R01", 70.2, { reportedKm: 72 }), route("R02", 50.1)],
  },
  ebim: {
    vehiclesUsed: 5, stops: 78, unplannedStops: 0, km: 261.6, hours: 32.9, minutes: 1974, lateStops: 0,
    utilisationPercent: 43.1, cost: 915.6, co2Kg: 222, reportedKm: null,
    routes: [route("EBIM-1", 60.3), route("EBIM-2", 40.4)],
  },
  savings: { kmPercent: 32.6, km: 126.5, hoursPercent: 7.3, hours: 2.6, vehicles: 2, lateStops: 1, cost: 442.75,
    costPercent: 32.6, co2Kg: 108 },
};

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter><DrivinComparatorPage /></MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("Comparador Drivin vs EBIM", () => {
  beforeEach(() => {
    compareWithDrivin.mockReset();
  });

  it("sube la exportación, compara y muestra el titular, los mapas, la tabla y la regla de medición", async () => {
    compareWithDrivin.mockResolvedValue(VIEW);
    renderPage();

    const compare = screen.getByRole("button", { name: "Comparar con EBIM" });
    expect(compare).toBeDisabled();

    const file = new File(["Ruta,Vehículo\nR01,ABC-101\n"], "drivin-export-rutas.csv", { type: "text/csv" });
    fireEvent.change(screen.getByTestId("drivin-file"), { target: { files: [file] } });
    expect(screen.getByText("drivin-export-rutas.csv")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Comparar con EBIM" }));

    expect(await screen.findByTestId("drivin-headline")).toHaveTextContent("EBIM recorre 33 % menos km con 2 camiones menos");
    expect(compareWithDrivin).toHaveBeenCalledWith("company-1", file, expect.objectContaining({ costPerKm: 3.5 }));
    expect(screen.getByRole("img", { name: "Mapa de las rutas de Drivin" })).toHaveTextContent("2");
    expect(screen.getByRole("img", { name: "Mapa de las rutas de EBIM" })).toBeInTheDocument();
    expect(screen.getByRole("table", { name: "Detalle por ruta" })).toHaveTextContent("EBIM-2");
    expect(screen.getByTestId("drivin-ruler")).toHaveTextContent("Misma regla de medición para ambos planes: distancias estimadas en línea recta.");
    expect(screen.getByText("2 sin coordenadas (fuera de ambos planes)")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Exportar a Excel" })).toBeInTheDocument();
  });

  it("un error del servidor se muestra y no deja resultados a medias", async () => {
    compareWithDrivin.mockRejectedValue(Object.assign(new Error("boom"), { name: "ApiError", status: 400, problem: null }));
    renderPage();
    fireEvent.change(screen.getByTestId("drivin-file"), { target: { files: [new File(["x"], "x.csv")] } });
    fireEvent.click(screen.getByRole("button", { name: "Comparar con EBIM" }));
    await waitFor(() => expect(screen.getByRole("alert")).toBeInTheDocument());
    expect(screen.queryByTestId("drivin-headline")).not.toBeInTheDocument();
  });
});

describe("la lógica del comparador", () => {
  it("el titular cambia con lo que se ahorra", () => {
    expect(headline(VIEW)).toBe("EBIM recorre 33 % menos km con 2 camiones menos");
    expect(headline({ ...VIEW, savings: { ...VIEW.savings, vehicles: 1 } })).toBe("EBIM recorre 33 % menos km con 1 camión menos");
    expect(headline({ ...VIEW, savings: { ...VIEW.savings, vehicles: 0 } })).toBe("EBIM recorre 33 % menos km con la misma flota");
    expect(headline({ ...VIEW, savings: { ...VIEW.savings, kmPercent: 0, vehicles: 0 } }))
      .toBe("EBIM y Drivin quedan parejos en kilómetros: revise el detalle por ruta");
  });

  it("la nota de la regla dice si las distancias son por carretera o estimadas", () => {
    expect(rulerNote({ ...VIEW, distanceMode: "ROAD" })).toContain("por carretera");
    expect(rulerNote(VIEW)).toContain("en línea recta");
  });

  it("el Excel lleva una fila por ruta, el total de cada plan y el ahorro", () => {
    const rows = excelRows(VIEW);
    expect(rows[0][0]).toBe("Plan");
    expect(rows.filter((row) => row[1] === "TOTAL")).toHaveLength(2);
    expect(rows.find((row) => row[0] === "Ahorro EBIM (%)")?.[4]).toBe(32.6);
  });
});
