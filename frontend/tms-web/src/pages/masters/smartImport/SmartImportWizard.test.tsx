import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { PreviewRow, SmartImportAnalysis } from "../../../shared/api/smartImportApi";

/**
 * «Importación inteligente»: subir, revisar el mapeo de la IA (o del preset), previsualizar con
 * filtros y correcciones, e importar por lotes solo tras confirmar.
 */

const confirmDialog = vi.fn(async () => true);
vi.mock("../../../lib/ui", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../../lib/ui")>()),
  confirmDialog: (...args: unknown[]) => confirmDialog(...(args as [])),
  notifySuccess: vi.fn(),
  notifyError: vi.fn(),
}));

const permissions = { copilot: true };
vi.mock("../../../shared/company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "VN", name: "Grupo Valle Norte" },
    hasCapability: () => true,
    hasPermission: (permission: string) => permission !== "intelligence.copilot:read" || permissions.copilot,
  }),
}));

vi.mock("../GeocodeMissingDrawer", () => ({
  GeocodeMissingDrawer: () => <div data-testid="geocode-drawer" />,
}));

import { SmartImportWizard } from "./SmartImportWizard";

function row(rowNumber: number, partial: Partial<PreviewRow> = {}): PreviewRow {
  return {
    rowNumber, status: "VALID",
    values: { code: `VN-${rowNumber}`, name: `Cliente ${rowNumber}`, type: "CUSTOMER", roles: "DESTINATION", address: "Av. Siempre Viva 1" },
    issues: [], duplicate: null, geocode: { plan: "WILL_GEOCODE", query: "Av. Siempre Viva 1, Comas, Perú" },
    ...partial,
  };
}

function analysis(rows: PreviewRow[]): SmartImportAnalysis {
  return {
    target: "CUSTOMERS", preset: "DRIVIN", fileName: "drivin-export-clientes.csv", fileHash: "a".repeat(64),
    rowCount: rows.length, headers: ["Código cliente", "Nombre", "Dirección", "Razón social"],
    columns: [
      { column: "Código cliente", shape: "CODE", filled: rows.length, distinct: rows.length, samples: ["XX-999"] },
      { column: "Nombre", shape: "TEXT", filled: rows.length, distinct: rows.length, samples: ["Xxxxxxx 9"] },
      { column: "Dirección", shape: "TEXT", filled: rows.length, distinct: 1, samples: ["Av. Xxxxxxx Xxxx 9"] },
      { column: "Razón social", shape: "TEXT", filled: 0, distinct: 0, samples: [] },
    ],
    examples: { "Código cliente": ["VN-2"], Nombre: ["Cliente 2"], Dirección: ["Av. Siempre Viva 1"], "Razón social": [] },
    fields: [
      { key: "code", kind: "CODE", required: true, maxLength: 32, unit: null, allowedValues: [], generated: true, hint: "" },
      { key: "name", kind: "TEXT", required: true, maxLength: 200, unit: null, allowedValues: [], generated: false, hint: "" },
      { key: "type", kind: "ENUM", required: true, maxLength: 0, unit: null, allowedValues: ["CUSTOMER", "STORE"], generated: false, hint: "" },
      { key: "roles", kind: "ENUM_LIST", required: true, maxLength: 0, unit: null, allowedValues: ["ORIGIN", "DESTINATION"], generated: false, hint: "" },
      { key: "address", kind: "TEXT", required: false, maxLength: 500, unit: null, allowedValues: [], generated: false, hint: "" },
    ],
    mapping: [
      { field: "code", column: "Código cliente", transform: "NONE", constant: null, confidence: "HIGH", source: "AI", reason: "Es el código" },
      { field: "name", column: "Nombre", transform: "NONE", constant: null, confidence: "MEDIUM", source: "AI", reason: "Nombre" },
      { field: "type", column: null, transform: "NONE", constant: "CUSTOMER", confidence: "HIGH", source: "PRESET", reason: null },
      { field: "roles", column: null, transform: "NONE", constant: "DESTINATION", confidence: "HIGH", source: "PRESET", reason: null },
      { field: "address", column: "Dirección", transform: "NONE", constant: null, confidence: "HIGH", source: "PRESET", reason: null },
    ],
    mappingIssues: [], unusedColumns: ["Razón social"], mappingBlocking: false, mappingSource: "AI",
    aiStatus: "GENERATED", aiModel: "scripted", aiNotes: ["Revise la columna Dirección."],
    summary: { total: rows.length, valid: rows.length, warnings: 0, errors: 0, duplicates: 0 },
    geocoding: { provider: "NOMINATIM", available: true, withCoordinates: 0, toGeocode: rows.length, withoutAddress: 0 },
    duplicateCheckComplete: true, rows,
  };
}

const ROWS = [
  row(2),
  row(3, { status: "ERROR", values: { ...row(3).values, name: "" },
    issues: [{ field: "name", severity: "ERROR", code: "REQUIRED", message: null }] }),
  row(4, { status: "DUPLICATE", duplicate: { kind: "CODE", existingCode: "VN-4", existingName: "Ya está" },
    issues: [{ field: "code", severity: "INFO", code: "EXISTS", message: "VN-4" }] }),
];

let fetchMock: ReturnType<typeof vi.fn>;
let analyzeForms: FormData[];
let commits: { rows: { rowNumber: number; values: Record<string, string> }[] }[];
let current: SmartImportAnalysis;

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

beforeEach(() => {
  permissions.copilot = true;
  analyzeForms = [];
  commits = [];
  current = analysis(ROWS);
  confirmDialog.mockClear();
  confirmDialog.mockResolvedValue(true);
  fetchMock = vi.fn(async (input: string, init?: RequestInit) => {
    const url = String(input);
    if (url.includes("/intelligence/import/analyze")) {
      analyzeForms.push(init?.body as FormData);
      return json(current);
    }
    if (url.includes("/intelligence/import/validate")) {
      const body = JSON.parse(init?.body as string);
      return json(body.rows.map((sent: { rowNumber: number; values: Record<string, string> }) =>
        row(sent.rowNumber, { values: sent.values })));
    }
    if (url.includes("/intelligence/import/commit")) {
      const body = JSON.parse(init?.body as string);
      commits.push(body);
      return json({
        target: "CUSTOMERS", received: body.rows.length, created: body.rows.length, skipped: 0, failed: 0,
        withoutCoordinates: body.rows.length,
        rows: body.rows.map((sent: { rowNumber: number }) => ({
          rowNumber: sent.rowNumber, outcome: "CREATED", code: `VN-${sent.rowNumber}`, id: "x", reference: null, issues: [],
        })),
      });
    }
    return json({});
  });
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function renderWizard(onImported = vi.fn()) {
  render(
    <MemoryRouter>
      <SmartImportWizard companyId="company-1" onClose={() => {}} onImported={onImported} />
    </MemoryRouter>,
  );
  return onImported;
}

async function uploadAndAnalyze() {
  const file = new File(["Código cliente,Nombre\nVN-2,Cliente 2\n"], "drivin-export-clientes.csv", { type: "text/csv" });
  await userEvent.upload(screen.getByTestId("smart-import-file"), file);
  await userEvent.click(screen.getByRole("button", { name: "Analizar archivo" }));
  await screen.findByText("Mapeo propuesto por IA");
}

describe("importación inteligente", () => {
  it("analiza con IA y preset Drivin, y muestra el mapeo con su confianza y lo que vio la IA", async () => {
    renderWizard();
    expect(screen.getByRole("radio", { name: /Clientes \(puntos de entrega\)/ })).toHaveAttribute("aria-checked", "true");
    await uploadAndAnalyze();

    const form = analyzeForms[0];
    expect(form.get("target")).toBe("CUSTOMERS");
    expect(form.get("preset")).toBe("DRIVIN");
    expect(form.get("useAi")).toBe("true");
    expect(form.get("mapping")).toBeNull();

    expect(screen.getByText(/Generado por IA · verifique antes de actuar/)).toBeInTheDocument();
    expect(screen.getByText(/Revise la columna Dirección/)).toBeInTheDocument();
    expect(within(screen.getByTestId("mapping-code")).getByText("IA · Alta")).toBeInTheDocument();
    expect(within(screen.getByTestId("mapping-name")).getByText("IA · Media")).toBeInTheDocument();
    expect(screen.getByText("Razón social", { selector: ".MuiChip-label" })).toBeInTheDocument();
    expect(screen.getByText("Lo que puede ver la IA de este archivo")).toBeInTheDocument();
    expect(screen.getByText(/Av\. Xxxxxxx Xxxx 9/)).toBeInTheDocument();
  });

  it("un mapeo editado vuelve a leer el archivo sin IA, con el mapeo de la persona", async () => {
    renderWizard();
    await uploadAndAnalyze();

    await userEvent.click(within(screen.getByTestId("mapping-name")).getByRole("combobox", { name: "Columna para Nombre" }));
    await userEvent.click(await screen.findByRole("option", { name: "Razón social" }));
    expect(within(screen.getByTestId("mapping-name")).getByText("Manual")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Ver vista previa" }));

    await screen.findByRole("table", { name: "Vista previa de filas" });
    expect(analyzeForms).toHaveLength(2);
    expect(analyzeForms[1].get("useAi")).toBe("false");
    const sent = JSON.parse(analyzeForms[1].get("mapping") as string);
    expect(sent.find((line: { field: string }) => line.field === "name")).toMatchObject({ column: "Razón social", source: "MANUAL" });
  });

  it("vista previa: filtra, no deja importar errores ni duplicados, y una fila corregida se revalida", async () => {
    renderWizard();
    await uploadAndAnalyze();
    await userEvent.click(screen.getByRole("button", { name: "Ver vista previa" }));
    await screen.findByRole("table", { name: "Vista previa de filas" });
    expect(analyzeForms).toHaveLength(1);

    expect(screen.getByRole("checkbox", { name: "Importar la fila 2" })).toBeChecked();
    expect(screen.getByRole("checkbox", { name: "Importar la fila 3" })).toBeDisabled();
    expect(screen.getByRole("checkbox", { name: "Importar la fila 4" })).toBeDisabled();
    expect(screen.getByText("Ya existe en TMS como VN-4: se omitirá.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Importar 1 cliente" })).toBeEnabled();

    await userEvent.click(screen.getByRole("button", { name: "Errores (1)" }));
    expect(screen.queryByTestId("preview-row-2")).not.toBeInTheDocument();
    expect(screen.getByText("Nombre: falta el dato.")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Corregir la fila 3" }));
    const nameInput = screen.getAllByLabelText("Nombre").find((element) => element.tagName === "INPUT") as HTMLInputElement;
    await userEvent.type(nameInput, "Panadería El Trigal");
    await userEvent.click(screen.getByRole("button", { name: "Revalidar fila" }));

    await waitFor(() => expect(fetchMock.mock.calls.some(([url]) => String(url).includes("/import/validate"))).toBe(true));
    await userEvent.click(screen.getByRole("button", { name: /Todas/ }));
    await waitFor(() => expect(screen.getByRole("checkbox", { name: "Importar la fila 3" })).toBeChecked());
    expect(screen.getByRole("button", { name: "Importar 2 clientes" })).toBeEnabled();
  });

  it("importa por lotes de 100 tras confirmar, resume y ofrece geocodificar lo creado sin coordenadas", async () => {
    current = analysis(Array.from({ length: 150 }, (_, index) => row(index + 2)));
    const onImported = renderWizard();
    await uploadAndAnalyze();
    await userEvent.click(screen.getByRole("button", { name: "Ver vista previa" }));
    await userEvent.click(await screen.findByRole("button", { name: "Importar 150 clientes" }));

    expect(confirmDialog).toHaveBeenCalledTimes(1);
    await waitFor(() => expect(commits).toHaveLength(2));
    expect(commits[0].rows).toHaveLength(100);
    expect(commits[1].rows).toHaveLength(50);
    expect(commits[0].rows[0]).toEqual({ rowNumber: 2, values: current.rows[0].values });
    expect(await screen.findByTestId("result-Creados")).toHaveTextContent("150");
    expect(onImported).toHaveBeenCalledWith("CUSTOMERS");
    expect(await screen.findByTestId("geocode-drawer")).toBeInTheDocument();
  });

  it("sin confirmar no se importa nada", async () => {
    confirmDialog.mockResolvedValue(false);
    renderWizard();
    await uploadAndAnalyze();
    await userEvent.click(screen.getByRole("button", { name: "Ver vista previa" }));
    await userEvent.click(await screen.findByRole("button", { name: "Importar 1 cliente" }));
    expect(confirmDialog).toHaveBeenCalled();
    expect(commits).toHaveLength(0);
  });

  it("sin la asistencia IA el interruptor está apagado y el preset hace el mapeo", async () => {
    permissions.copilot = false;
    current = { ...analysis(ROWS), mappingSource: "PRESET", aiStatus: "NOT_REQUESTED", aiNotes: [] };
    renderWizard();
    expect(screen.getByRole("switch", { name: "Proponer el mapeo con IA" })).toBeDisabled();
    const file = new File(["a,b\n1,2\n"], "flota.xlsx");
    await userEvent.upload(screen.getByTestId("smart-import-file"), file);
    await userEvent.click(screen.getByRole("button", { name: "Analizar archivo" }));
    expect(await screen.findByText("Preset «Exportación de Drivin»")).toBeInTheDocument();
    expect(analyzeForms[0].get("useAi")).toBe("false");
    expect(screen.getByText(/Mapeo sin IA/)).toBeInTheDocument();
  });
});
