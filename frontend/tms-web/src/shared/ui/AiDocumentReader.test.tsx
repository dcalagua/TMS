import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { CrossCheck, DocumentExtractionView } from "../api/intelligenceApi";
import { invoicePrefill } from "../../pages/settlement/invoiceAiPrefill";

/**
 * IA-2 (ADR-035, adenda): «Leer con IA». El panel enseña lo leído con su confianza y los cruces que
 * decidió el servidor; «Usar estos datos» solo llena el formulario de quien llama.
 */

let capabilities: string[] = ["AI_COPILOT_VIEW"];
vi.mock("../company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1", code: "DEMO", name: "Demo" },
    hasCapability: (c: string) => capabilities.includes(c),
    hasPermission: () => true,
  }),
}));

import { AiDocumentReader, ExtractionPanel } from "./AiDocumentReader";
import { cargoRemark, crossCheckMessage, sortCrossChecks } from "./aiDocuments";

const PLATE_MISMATCH: CrossCheck = {
  code: "PLATE_VS_TRIP", status: "MISMATCH", field: "vehiclePlate", documentValue: "ABC-123", tmsValue: "XYZ-789",
  referenceId: "trip-1", problem: true,
};

const GUIDE: DocumentExtractionView = {
  documentType: "REMISSION_GUIDE", aiStatus: "GENERATED", aiModel: "claude-opus-5-5", aiCached: false,
  fields: {
    documentNumber: { value: "T001-00000123", confidence: 0.96 },
    vehiclePlate: { value: "ABC-123", confidence: 0.93 },
    carrierName: { value: "Andinos", confidence: 0.4 },
  },
  lines: [],
  warnings: [{ code: "LOW_CONFIDENCE", field: "carrierName" }],
  crossChecks: [
    { code: "DOCUMENT_NUMBER_FORMAT", status: "MATCH", field: "documentNumber", documentValue: "T001-00000123",
      tmsValue: "T001-00000123", referenceId: null, problem: false },
    PLATE_MISMATCH,
  ],
  notes: ["La placa está parcialmente tapada."],
  suggestedCarrierId: null, suggestedCarrierName: null, generatedAt: "2026-11-30T15:00:00Z",
};

const INVOICE: DocumentExtractionView = {
  ...GUIDE, documentType: "INVOICE", notes: [], warnings: [{ code: "UNREADABLE_VALUE", field: "taxAmount" }],
  fields: {
    issuerTaxId: { value: "20123456786", confidence: 0.98 },
    documentNumber: { value: "F001-00012345", confidence: 0.97 },
    issueDate: { value: "2026-11-28", confidence: 0.9 },
    currency: { value: "PEN", confidence: 0.99 },
    subtotalAmount: { value: "1000.00", confidence: 0.95 },
    taxAmount: { value: "ilegible", confidence: 0.3 },
    totalAmount: { value: "1180.00", confidence: 0.95 },
    documentKind: { value: "INVOICE", confidence: 0.9 },
  },
  lines: [{ description: "Flete Lima - Ica", shipmentReference: "SH-00000142", tripId: "trip-142",
    shipmentNumber: "SH-00000142", quantity: 1, unitAmount: 1000, lineAmount: 1000 }],
  crossChecks: [],
  suggestedCarrierId: "carrier-1", suggestedCarrierName: "Transportes Andinos SAC",
};

function stubFetch(routes: Record<string, unknown>) {
  const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
    const path = new URL(String(input)).pathname;
    const match = Object.keys(routes).find((suffix) => path.endsWith(suffix));
    return new Response(JSON.stringify(match ? routes[match] : {}), {
      status: match ? 200 : 404, headers: { "content-type": "application/json" },
    });
  });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

const SETTINGS_ON = {
  availability: "ENABLED", installationEnabled: true, companyEnabled: true, model: "claude-opus-5-5",
  dailyTokenBudget: 200000, tokensUsedToday: 0,
};

function renderReader(onApply?: (view: DocumentExtractionView) => void) {
  return render(
    <QueryClientProvider client={new QueryClient()}>
      <AiDocumentReader companyId="company-1" documentType="REMISSION_GUIDE" context={{ tripId: "trip-1" }}
        onApply={onApply} />
    </QueryClientProvider>,
  );
}

beforeEach(() => { capabilities = ["AI_COPILOT_VIEW"]; });
afterEach(() => vi.unstubAllGlobals());

describe("panel de lectura con IA", () => {
  it("enseña los valores con su confianza, marca los dudosos y pone primero el cruce que falla", () => {
    render(<ExtractionPanel loading={false} view={GUIDE} errorMessage={null} />);

    expect(screen.getByText("ABC-123")).toBeInTheDocument();
    expect(screen.getByText("96 %")).toBeInTheDocument();
    expect(screen.getByText("Revisar · 40 %")).toBeInTheDocument();
    const alerts = screen.getAllByRole("alert");
    expect(alerts[0]).toHaveTextContent("La placa del documento (ABC-123) no coincide con la del viaje (XYZ-789).");
    expect(screen.getByText("Verificaciones con TMS · 1 por revisar")).toBeInTheDocument();
    expect(screen.getByText("La placa está parcialmente tapada.")).toBeInTheDocument();
    expect(screen.getByText(/Generado por IA · verifique antes de guardar/)).toBeInTheDocument();
  });

  it("sin IA dice por qué y no inventa valores", () => {
    render(<ExtractionPanel loading={false} errorMessage={null}
      view={{ ...GUIDE, aiStatus: "COMPANY_DISABLED", fields: {}, crossChecks: [], notes: [] }} />);
    expect(screen.getByText(/desactivada para esta empresa/)).toBeInTheDocument();
    expect(screen.queryByText("ABC-123")).not.toBeInTheDocument();
  });
});

describe("botón «Leer con IA»", () => {
  it("no se pinta sin el permiso del copiloto", () => {
    capabilities = [];
    stubFetch({});
    renderReader();
    expect(screen.queryByRole("button", { name: "Leer con IA" })).not.toBeInTheDocument();
  });

  it("con la IA apagada en la empresa se ve deshabilitado", async () => {
    stubFetch({ "/intelligence/settings": { ...SETTINGS_ON, availability: "COMPANY_DISABLED", companyEnabled: false } });
    renderReader();
    const button = await screen.findByRole("button", { name: "Leer con IA" });
    await waitFor(() => expect(button).toBeDisabled());
  });

  it("sube el archivo con su contexto, enseña el panel y «Usar estos datos» entrega la lectura", async () => {
    const fetchMock = stubFetch({ "/intelligence/settings": SETTINGS_ON, "/intelligence/documents/extract": GUIDE });
    const onApply = vi.fn();
    renderReader(onApply);
    // Deshabilitado va envuelto en su tooltip: al habilitarse es otro nodo, así que se vuelve a buscar.
    await waitFor(() => expect(screen.getByRole("button", { name: "Leer con IA" })).toBeEnabled());

    const file = new File(["%PDF-1.7"], "guia.pdf", { type: "application/pdf" });
    fireEvent.change(screen.getByTestId("ai-document-input"), { target: { files: [file] } });

    expect(await screen.findByText("La placa del documento (ABC-123) no coincide con la del viaje (XYZ-789)."))
      .toBeInTheDocument();
    const call = fetchMock.mock.calls.find(([url]) => String(url).includes("/documents/extract")) as unknown as
      [string, RequestInit];
    const body = call[1].body as FormData;
    expect(body.get("documentType")).toBe("REMISSION_GUIDE");
    expect(body.get("tripId")).toBe("trip-1");
    expect(body.get("file")).toBeInstanceOf(File);

    fireEvent.click(screen.getByRole("button", { name: "Usar estos datos" }));
    expect(onApply).toHaveBeenCalledWith(GUIDE);
  });
});

describe("textos y propuestas", () => {
  it("ordena primero lo que hay que mirar", () => {
    const sorted = sortCrossChecks(GUIDE.crossChecks);
    expect(sorted[0].code).toBe("PLATE_VS_TRIP");
    expect(crossCheckMessage({ ...PLATE_MISMATCH, status: "MATCH" })).toBe("La placa ABC-123 es la del viaje.");
  });

  it("la factura leída llena el formulario sin el valor ilegible ni un transportista ajeno", () => {
    const prefill = invoicePrefill(INVOICE, ["carrier-1"]);
    expect(prefill.values).toMatchObject({
      carrierId: "carrier-1", documentNumber: "F001-00012345", issuerTaxId: "20123456786",
      invoiceDate: "2026-11-28", currency: "PEN", subtotalAmount: "1000.00", totalAmount: "1180.00",
      documentKind: "INVOICE",
    });
    expect(prefill.values.taxAmount).toBeUndefined();
    expect(prefill.lines[0]).toMatchObject({ trip: { id: "trip-142", code: "SH-00000142" }, lineAmount: "1000" });
    expect(invoicePrefill(INVOICE, ["other"]).values.carrierId).toBeUndefined();
  });

  it("propone la observación del cargo a partir de lo leído", () => {
    const remark = cargoRemark({
      ...GUIDE, documentType: "SIGNED_CARGO",
      fields: {
        signed: { value: "true", confidence: 0.9 }, stamped: { value: "false", confidence: 0.8 },
        receiverName: { value: "María Quispe", confidence: 0.7 }, receivedDate: { value: "2026-11-29", confidence: 0.9 },
      },
    });
    expect(remark).toBe("Cargo leído con IA: firmado, sin sello, recibió María Quispe, el 2026-11-29");
  });
});
