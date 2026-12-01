import { describe, expect, it } from "vitest";
import { ApiError } from "./httpClient";
import { describeApiError, errorTitle, isAiBudgetExhausted, isRetryable } from "./problemMessages";
import { createQueryClient, queryRetryDelay, shouldRetryQuery } from "../../app/queryClient";

/**
 * E3: lo que la persona lee cuando algo falla por red, por concurrencia o por presupuesto, y qué
 * fallos se reintentan solos. Se ramifica por status, `code` e `instance`, nunca por `detail`.
 */

function problem(status: number, code: string | null, instance?: string, retryAfter: number | null = null): ApiError {
  return new ApiError(status, code === null ? null : { status, code, instance, detail: "English prose" }, "corr-1", `x ${status}`, retryAfter);
}

describe("mensajes de red y concurrencia", () => {
  it("un 409 dice que alguien cambió esto y que hay que recargar", () => {
    expect(describeApiError(problem(409, "conflict"))).toMatch(/Alguien cambió esto/);
    expect(describeApiError(problem(409, null))).toMatch(/Alguien cambió esto/);
    expect(errorTitle(problem(409, "conflict"))).toBe("Alguien cambió esto");
  });

  it("un fallo de red (TypeError de fetch) se explica como conexión, no como error genérico", () => {
    const message = describeApiError(new TypeError("Failed to fetch"));
    expect(message).toMatch(/No se pudo contactar con el servidor/);
    expect(errorTitle(new TypeError("Failed to fetch"))).toBe("Sin conexión con el servidor");
  });

  it("un 503 sin documento (el proxy delante del backend) no se presenta como fallo nuestro genérico", () => {
    expect(describeApiError(problem(503, null))).toMatch(/no está disponible/);
  });

  it("un 429 de IA es el presupuesto diario y no se reintenta", () => {
    const budget = problem(429, "rate-limited", "/api/v1/intelligence/ask");
    expect(isAiBudgetExhausted(budget)).toBe(true);
    expect(describeApiError(budget)).toMatch(/presupuesto diario de IA/);
    expect(isRetryable(budget)).toBe(false);
  });

  it("un 429 fuera de IA es el límite de intentos de siempre", () => {
    const limited = problem(429, "rate-limited", "/api/v1/public/tracking/abc", 30);
    expect(isAiBudgetExhausted(limited)).toBe(false);
    expect(describeApiError(limited)).toMatch(/Demasiados intentos/);
  });

  it("423 explica la suspensión y 403 no ofrece reintentar", () => {
    expect(describeApiError(problem(423, "tenant-suspended"))).toMatch(/suspendida/);
    expect(errorTitle(problem(423, "tenant-suspended"))).toBe("Cuenta suspendida");
    expect(isRetryable(problem(403, "access-denied"))).toBe(false);
    expect(isRetryable(problem(500, "internal-error"))).toBe(true);
    expect(isRetryable(new TypeError("Failed to fetch"))).toBe(true);
  });
});

describe("política de reintentos de las consultas", () => {
  it("no reintenta un 4xx: el backend ya contestó con criterio", () => {
    for (const status of [400, 401, 403, 404, 409, 422, 423, 429]) {
      expect(shouldRetryQuery(0, problem(status, null))).toBe(false);
    }
  });

  it("reintenta 5xx y fallos de red, hasta tres veces", () => {
    expect(shouldRetryQuery(0, problem(500, "internal-error"))).toBe(true);
    expect(shouldRetryQuery(2, new TypeError("Failed to fetch"))).toBe(true);
    expect(shouldRetryQuery(3, new TypeError("Failed to fetch"))).toBe(false);
    expect(shouldRetryQuery(0, problem(408, null))).toBe(true);
  });

  it("espera de forma creciente, con tope, y respeta Retry-After", () => {
    expect(queryRetryDelay(0)).toBeGreaterThanOrEqual(1000);
    expect(queryRetryDelay(1)).toBeGreaterThanOrEqual(2000);
    expect(queryRetryDelay(10)).toBeLessThanOrEqual(15_400);
    expect(queryRetryDelay(0, problem(503, null, undefined, 5))).toBe(5000);
  });

  it("el cliente compartido no reintenta mutaciones ni refresca al enfocar por defecto", () => {
    const client = createQueryClient();
    expect(client.getDefaultOptions().mutations?.retry).toBe(false);
    expect(client.getDefaultOptions().queries?.refetchOnWindowFocus).toBe(false);
    expect(client.getDefaultOptions().queries?.refetchOnReconnect).toBe(true);
  });
});
