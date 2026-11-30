import { describe, expect, it } from "vitest";
import { createMemoryStore } from "./offline/memoryStore";
import { createOutboxEngine, orderingKey } from "./offline/outboxEngine";
import type { OutboxDraft } from "./offline/outboxEngine";
import { ApiError } from "../../shared/api/httpClient";
import {
  HEARTBEAT_MS, MIN_INTERVAL_MS, distanceMeters, shouldRecord, toPositionInput, type Fix,
} from "./positionSampling";

const BASE: Fix = { at: 1_000_000, latitude: -12.05, longitude: -77.04, accuracyM: 10 };
/** ~222 m al sur. */
const MOVED = { latitude: -12.052, longitude: -77.04 };

describe("positionSampling", () => {
  it("guarda la primera lectura, y nunca dos en menos de un minuto", () => {
    expect(shouldRecord(null, BASE)).toBe(true);
    expect(shouldRecord(BASE, { ...BASE, ...MOVED, at: BASE.at + MIN_INTERVAL_MS - 1 })).toBe(false);
  });

  it("pasado el minuto, guarda si se movió 150 m; parado, una cada cinco minutos", () => {
    expect(distanceMeters(BASE, MOVED)).toBeGreaterThan(150);
    expect(shouldRecord(BASE, { ...BASE, ...MOVED, at: BASE.at + MIN_INTERVAL_MS })).toBe(true);
    expect(shouldRecord(BASE, { ...BASE, at: BASE.at + 2 * MIN_INTERVAL_MS })).toBe(false);
    expect(shouldRecord(BASE, { ...BASE, at: BASE.at + HEARTBEAT_MS })).toBe(true);
  });

  it("ignora una lectura imprecisa (más de 500 m de margen)", () => {
    expect(shouldRecord(null, { ...BASE, accuracyM: 900 })).toBe(false);
  });

  it("convierte velocidad a km/h, rumbo a [0, 360) y redondea a 6 decimales", () => {
    const input = toPositionInput({ latitude: -12.1234567, longitude: -77.7654321, accuracy: 8.4, speed: 10, heading: 359.999 }, 0);
    expect(input).toEqual({
      recordedAt: "1970-01-01T00:00:00.000Z", latitude: -12.123457, longitude: -77.765432, accuracyM: 8,
      speedKph: 36, headingDegrees: 0,
    });
    expect(toPositionInput({ latitude: 1, longitude: 2, accuracy: null, speed: null, heading: Number.NaN }, 0))
      .toMatchObject({ speedKph: null, headingDegrees: null, accuracyM: null });
  });
});

describe("la cola con ubicaciones (ADR-033)", () => {
  const draft = (id: string): OutboxDraft => ({
    kind: "POSITION", companyId: "c-1", tripId: "t-1", shipmentNumber: "SH-1", idempotencyKey: id,
    recordedAt: "2026-12-01T15:00:00Z", latitude: -12, longitude: -77, accuracyM: 5, speedKph: null, headingDegrees: null,
  });

  it("las ubicaciones van en su propia fila de orden", () => {
    expect(orderingKey({ ...draft("k"), id: "1", userId: "u", createdAt: "", attempts: 0, lastError: null,
      state: "PENDING", nextAttemptAt: null } as never)).toBe("pos|c-1|t-1");
  });

  it("se envían con su Idempotency-Key y, si el servidor las rechaza, se descartan solas", async () => {
    const store = createMemoryStore();
    const sent: string[] = [];
    let reject = false;
    const engine = createOutboxEngine({
      store, userId: "u", isOnline: () => true,
      send: async (entry) => {
        sent.push(entry.idempotencyKey);
        if (reject) throw new ApiError(409, null, "corr-1", "Trip is COMPLETED");
        return { recorded: 1, skipped: 0, refused: 0 };
      },
    });
    await engine.enqueue(draft("k-1"));
    expect((await engine.sync()).sent).toBe(1);
    expect(sent).toEqual(["k-1"]);

    reject = true;
    await engine.enqueue(draft("k-2"));
    const result = await engine.sync();
    expect(result.failed).toBe(1);
    expect(await engine.list()).toEqual([]);
  });
});
