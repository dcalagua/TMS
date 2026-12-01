import { describe, expect, it, vi } from "vitest";
import { ASK_AI_EVENT, askAi, onAskAi } from "../../shared/ui/askAiBus";
import { formulaOf, insightQuestion, insightText, metricValueText, reasonText, valueReportRows } from "./aiHubText";
import { HUB_FIXTURE, INSIGHTS_FIXTURE, VALUE_FIXTURE } from "./aiHubFixtures";

const metric = (code: string) => VALUE_FIXTURE.metrics.find((entry) => entry.code === code)!;

describe("formulaOf", () => {
  it("prints the km formula with the trips and the before/after figures the server used", () => {
    const formula = formulaOf(metric("KM_SAVED"), VALUE_FIXTURE);
    expect(formula.formula).toContain("3 viajes");
    expect(formula.formula).toContain("250 km");
    expect(formula.formula).toContain("200 km");
    expect(formula.assumptions).toEqual([]);
  });

  it("names the own-fleet profiles as the source of the cost per km, and no assumption", () => {
    const formula = formulaOf(metric("OPTIMIZATION_SAVINGS"), VALUE_FIXTURE);
    expect(formula.formula).toContain("50 km");
    expect(formula.source).toContain("2 perfiles");
    expect(formula.assumptions).toEqual([]);
  });

  it("lists the minutes per trip as an assumption of the planning hours", () => {
    const formula = formulaOf(metric("PLANNING_HOURS_SAVED"), VALUE_FIXTURE);
    expect(formula.formula).toBe("3 viajes optimizados × 10 min ÷ 60.");
    expect(formula.assumptions[0]).toContain("10");
  });

  it("states recovered money in other currencies apart", () => {
    const formula = formulaOf(metric("INVOICE_RECOVERED"), VALUE_FIXTURE);
    expect(formula.formula).toContain("5 facturas");
    expect(formula.formula).toMatch(/otras monedas/);
  });
});

describe("metric values", () => {
  it("formats by unit and shows a dash for an unavailable metric", () => {
    expect(metricValueText(metric("KM_SAVED"), "PEN")).toBe("50 km");
    expect(metricValueText(metric("PLANNING_HOURS_SAVED"), "PEN")).toMatch(/0,5 h|0\.5 h/);
    expect(metricValueText(metric("CUSTOMER_SATISFACTION"), "PEN")).toBe("—");
  });

  it("exports one row per metric with its formula and source, then the trend", () => {
    const rows = valueReportRows(VALUE_FIXTURE);
    const header = rows.findIndex((row) => row[0] === "Cifra");
    expect(header).toBeGreaterThan(0);
    expect(rows[header + 1][0]).toBe("Kilómetros ahorrados");
    expect(rows[header + 1][6]).toContain("3 viajes");
    expect(rows.some((row) => row[0] === "2026-11-02" && row[2] === 40)).toBe(true);
    // the unavailable metric carries the reason, not a zero
    const satisfaction = rows.find((row) => row[0] === "Satisfacción de clientes")!;
    expect(satisfaction[1]).toBeNull();
    expect(String(satisfaction[6])).toMatch(/permiso/);
  });
});

describe("insights", () => {
  it("words each insight from its numbers and composes the question for the assistant", () => {
    const [risk, invoice] = INSIGHTS_FIXTURE.insights;
    expect(insightText(risk)).toBe("Viaje SH-000123: 82 % de probabilidad de llegar tarde a la parada 3.");
    expect(insightQuestion(risk)).toContain("SH-000123");
    expect(insightText(invoice)).toContain("Transportes Sur");
  });

  it("explains why a capability is on", () => {
    const delay = HUB_FIXTURE.capabilities.find((capability) => capability.code === "DELAY_RISK")!;
    expect(reasonText(delay)).toMatch(/812/);
  });
});

describe("askAi", () => {
  it("delivers the question to whoever listens, and ignores a blank one", () => {
    const handler = vi.fn();
    const stop = onAskAi(handler);
    askAi("¿Qué viajes están atrasados?");
    window.dispatchEvent(new CustomEvent(ASK_AI_EVENT, { detail: { question: "  " } }));
    stop();
    askAi("after unsubscribing");
    expect(handler).toHaveBeenCalledTimes(1);
    expect(handler).toHaveBeenCalledWith("¿Qué viajes están atrasados?");
  });
});
