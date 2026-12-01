import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { AskView } from "../api/intelligenceApi";
import { parseMarkdown } from "./AiMarkdown";

/**
 * «Pregúntale al TMS» (ADR-035, adenda): el botón sale solo con AI_COPILOT_VIEW; la respuesta de la
 * IA va marcada, con sus enlaces "Ver datos" y las herramientas consultadas; la conversación vive en
 * el componente y viaja entera con cada pregunta.
 */

let capabilities: string[] = [];
const confirmMock = vi.fn(async () => true);

vi.mock("../company/CompanyContext", () => ({
  useCompany: () => ({
    selected: { id: "company-1" },
    hasCapability: (c: string) => capabilities.includes(c),
  }),
}));

vi.mock("../../lib/ui", () => ({
  confirmDialog: (...args: unknown[]) => confirmMock(...(args as [])),
}));

import { AskTmsButton } from "./AskTmsPanel";
import { askTmsAvailable, openAskTms } from "./askTmsBus";

const ANSWERED: AskView = {
  answer: "**2 viajes atrasados** hoy:\n\n- SH-001: salió 45 min tarde\n- SH-002: parada 3 fuera de ventana",
  toolsUsed: [{ name: "trips_status", params: { date: "2026-12-01" }, rowCount: 2, error: null }],
  links: [{ label: "Torre de control", path: "/control-tower?date=2026-12-01" }],
  aiStatus: "GENERATED",
  aiModel: "claude-opus-5-5",
  generatedAt: "2026-12-01T15:00:00Z",
};

let fetchMock: ReturnType<typeof vi.fn>;

function respondWith(...bodies: Array<{ body: unknown; status?: number }>) {
  let call = 0;
  fetchMock = vi.fn(async () => {
    const next = bodies[Math.min(call++, bodies.length - 1)];
    return new Response(JSON.stringify(next.body), {
      status: next.status ?? 200, headers: { "content-type": "application/json" },
    });
  });
  vi.stubGlobal("fetch", fetchMock);
}

function sentBody(index: number): { question: string; history: Array<{ role: string; content: string }> } {
  const init = fetchMock.mock.calls[index][1] as RequestInit;
  return JSON.parse(String(init.body));
}

beforeEach(() => {
  capabilities = ["AI_COPILOT_VIEW"];
  confirmMock.mockClear();
  respondWith({ body: ANSWERED });
});
afterEach(() => vi.unstubAllGlobals());

function renderButton() {
  return render(<MemoryRouter><AskTmsButton /></MemoryRouter>);
}

function openPanel() {
  renderButton();
  fireEvent.click(screen.getByRole("button", { name: "Pregúntale al TMS" }));
}

describe("Pregúntale al TMS", () => {
  it("sin AI_COPILOT_VIEW no hay botón ni petición", () => {
    capabilities = ["TRANSPORT_MONITOR_VIEW"];
    const { container } = renderButton();
    expect(container).toBeEmptyDOMElement();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("una pregunta sugerida: respuesta marcada como IA, Ver datos y herramientas consultadas", async () => {
    openPanel();
    fireEvent.click(screen.getByText("¿Qué viajes están atrasados hoy y por qué?"));

    const answer = await screen.findByTestId("ask-answer");
    expect(within(answer).getByText("2 viajes atrasados").tagName).toBe("STRONG");
    expect(within(answer).getByText(/SH-002: parada 3/)).toBeInTheDocument();
    expect(within(answer).getByText("Generado por IA · verifique los datos")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Torre de control/ }))
      .toHaveAttribute("href", "/control-tower?date=2026-12-01");

    const url = String(fetchMock.mock.calls[0][0]);
    expect(url).toContain("/intelligence/ask");
    expect((fetchMock.mock.calls[0][1] as RequestInit).method).toBe("POST");
    expect(sentBody(0)).toEqual({ question: "¿Qué viajes están atrasados hoy y por qué?", history: [] });

    const toggle = screen.getByRole("button", { name: "Herramientas consultadas (1)" });
    expect(screen.queryByText("Viajes del día y atrasos")).not.toBeInTheDocument();
    fireEvent.click(toggle);
    expect(screen.getByText("Viajes del día y atrasos")).toBeInTheDocument();
    expect(screen.getByText(/date=2026-12-01/)).toBeInTheDocument();
    expect(screen.getByText(/2 filas/)).toBeInTheDocument();
  });

  it("la siguiente pregunta lleva el historial de la conversación", async () => {
    respondWith({ body: ANSWERED }, { body: { ...ANSWERED, answer: "Transportes Sur." } });
    openPanel();
    const input = screen.getByPlaceholderText("Escriba su pregunta…");

    fireEvent.change(input, { target: { value: "¿Qué viajes están atrasados?" } });
    fireEvent.keyDown(input, { key: "Enter" });
    await screen.findAllByTestId("ask-answer");

    fireEvent.change(input, { target: { value: "¿De qué transportista?" } });
    fireEvent.click(screen.getByRole("button", { name: "Enviar pregunta" }));
    await screen.findByText("Transportes Sur.");

    expect(sentBody(1)).toEqual({
      question: "¿De qué transportista?",
      history: [
        { role: "user", content: "¿Qué viajes están atrasados?" },
        { role: "assistant", content: ANSWERED.answer },
      ],
    });
  });

  it("IA apagada para la empresa: dice por qué y no pinta texto de IA", async () => {
    respondWith({ body: { ...ANSWERED, answer: null, toolsUsed: [], links: [], aiStatus: "COMPANY_DISABLED", aiModel: null } });
    openPanel();
    fireEvent.click(screen.getByText("¿Qué facturas tienen diferencias abiertas?"));

    expect(await screen.findByText(/desactivada para esta empresa/)).toBeInTheDocument();
    expect(screen.queryByText("Generado por IA · verifique los datos")).not.toBeInTheDocument();
  });

  it("cupo agotado (429): el aviso del cupo diario", async () => {
    respondWith({ body: { type: "about:blank", title: "Too Many Requests", status: 429, code: "rate-limited" }, status: 429 });
    openPanel();
    fireEvent.click(screen.getByText("¿Qué facturas tienen diferencias abiertas?"));

    expect(await screen.findByText(/cupo diario de IA/)).toBeInTheDocument();
  });

  it("nueva conversación: confirma con confirmDialog y vacía el panel", async () => {
    openPanel();
    fireEvent.click(screen.getByText("¿Qué viajes están atrasados hoy y por qué?"));
    await screen.findByTestId("ask-answer");

    fireEvent.click(screen.getByRole("button", { name: "Nueva conversación" }));

    await waitFor(() => expect(screen.queryByTestId("ask-answer")).not.toBeInTheDocument());
    expect(confirmMock).toHaveBeenCalledTimes(1);
    expect(screen.getByText("Pruebe con una de estas preguntas:")).toBeInTheDocument();
  });

  it("diseño v2: la paleta de comandos abre el panel con la pregunta ya enviada", async () => {
    renderButton();
    act(() => openAskTms("¿Qué viajes están atrasados?"));

    await screen.findByTestId("ask-answer");
    expect(sentBody(0)).toEqual({ question: "¿Qué viajes están atrasados?", history: [] });
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("sin AI_COPILOT_VIEW la paleta no tiene panel al que mandar la pregunta", () => {
    capabilities = [];
    renderButton();
    expect(askTmsAvailable()).toBe(false);
  });
});

describe("el Markdown de la IA", () => {
  it("párrafos, listas y tablas; nunca HTML", () => {
    const blocks = parseMarkdown("Hola **mundo**\n\n| Transportista | % |\n|---|---|\n| Sur | 60 |\n\n1. uno\n2. dos\n\n<script>x</script>");
    expect(blocks.map((block) => block.kind)).toEqual(["paragraph", "table", "list", "paragraph"]);
    expect(blocks[1]).toEqual({ kind: "table", header: ["Transportista", "%"], rows: [["Sur", "60"]] });
    expect(blocks[2]).toEqual({ kind: "list", ordered: true, items: ["uno", "dos"] });
    // El "HTML" queda como texto plano: React lo escapa al pintarlo.
    expect(blocks[3]).toEqual({ kind: "paragraph", text: "<script>x</script>" });
  });
});
