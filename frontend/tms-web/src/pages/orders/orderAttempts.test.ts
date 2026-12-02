import { describe, expect, it } from "vitest";
import {
  canReschedule, isCommittedTrip, shortfallActions, tomorrowIso, validateRescheduleFields,
} from "./orderAttempts";
import { defaultFilters, toParams } from "../scheduling/schedulingFilterModel";

const CHILD = { id: "o-2", orderNumber: "PV-100-R1", status: "READY_FOR_PLANNING" as const };

describe("canReschedule", () => {
  it("solo antes de salir: sin liberar, liberado o planificado", () => {
    expect(canReschedule("NOT_READY")).toBe(true);
    expect(canReschedule("READY_FOR_PLANNING")).toBe(true);
    expect(canReschedule("PLANNED")).toBe(true);
    expect(canReschedule("IN_EXECUTION")).toBe(false);
    expect(canReschedule("DELIVERED")).toBe(false);
    expect(canReschedule("DELIVERY_FAILED")).toBe(false);
    expect(canReschedule("CANCELLED")).toBe(false);
  });
});

describe("isCommittedTrip", () => {
  it("avisa al almacén solo si el viaje ya estaba confirmado o listo", () => {
    expect(isCommittedTrip("DRAFT")).toBe(false);
    expect(isCommittedTrip("CONFIRMED")).toBe(true);
    expect(isCommittedTrip("READY_FOR_DISPATCH")).toBe(true);
  });
});

describe("shortfallActions", () => {
  it("en modo REOPEN ofrece Reabrir y, además, Reeditar", () => {
    expect(shortfallActions("DELIVERY_FAILED", null, "REOPEN")).toEqual({ reopen: true, redeliver: true });
    expect(shortfallActions("PARTIALLY_DELIVERED", undefined, undefined)).toEqual({ reopen: true, redeliver: true });
  });

  it("en modo REDELIVERY_ORDER Reeditar sustituye a Reabrir", () => {
    expect(shortfallActions("DELIVERY_FAILED", null, "REDELIVERY_ORDER")).toEqual({ reopen: false, redeliver: true });
  });

  it("con una reedición viva no ofrece nada", () => {
    expect(shortfallActions("DELIVERY_FAILED", { redeliveredBy: CHILD }, "REOPEN")).toEqual({ reopen: false, redeliver: false });
  });

  it("un pedido que no volvió corto no tiene nada que reabrir ni reeditar", () => {
    expect(shortfallActions("DELIVERED", null, "REOPEN")).toEqual({ reopen: false, redeliver: false });
  });
});

describe("tomorrowIso", () => {
  it("es el día siguiente, también a fin de mes", () => {
    expect(tomorrowIso(new Date(2026, 11, 31, 10))).toBe("2027-01-01");
  });
});

describe("validateRescheduleFields", () => {
  const ok = { serviceDate: "2026-12-10", reasonCode: "NO_STOCK" as const, note: "" };

  it("acepta una fecha futura con motivo", () => {
    expect(validateRescheduleFields(ok, "2026-12-05", "2026-12-02")).toEqual({});
  });

  it("rechaza una fecha pasada o la misma que ya tiene", () => {
    expect(validateRescheduleFields({ ...ok, serviceDate: "2026-12-01" }, null, "2026-12-02").serviceDate)
      .toBe("La fecha no puede ser anterior a hoy");
    expect(validateRescheduleFields(ok, "2026-12-10", "2026-12-02").serviceDate)
      .toBe("Elige una fecha distinta de la actual");
  });

  it("pide el motivo y, con «Otro», la nota", () => {
    expect(validateRescheduleFields({ ...ok, reasonCode: "" }, null, "2026-12-02").reasonCode).toBeDefined();
    expect(validateRescheduleFields({ ...ok, reasonCode: "OTHER", note: "  " }, null, "2026-12-02").note).toBeDefined();
    expect(validateRescheduleFields({ ...ok, reasonCode: "OTHER", note: "Feriado" }, null, "2026-12-02")).toEqual({});
  });
});

describe("scheduling filter «Solo reprogramados»", () => {
  it("viaja como rescheduled=true solo cuando está puesto", () => {
    expect(toParams(defaultFilters()).rescheduled).toBeUndefined();
    expect(toParams({ ...defaultFilters(), rescheduled: "true" }).rescheduled).toBe(true);
  });
});
