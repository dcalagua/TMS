import { describe, expect, it } from "vitest";
import type { GpsConnection } from "../../shared/api/gpsProvidersApi";
import type { IntegrationClientView, IntegrationHealthView, WebhookSubscriptionView } from "../../shared/api/integrationsApi";
import type { OrderConnectorView } from "../../shared/api/orderConnectorsApi";
import { apiInboundItem, connectorItem, gpsItem, outboundItem, worstLevel } from "./integrationMonitor";

const NOW = new Date("2026-12-01T19:00:00Z");
const health = (over: Partial<IntegrationHealthView> = {}): IntegrationHealthView => ({
  deliveriesPending: 0, oldestPendingAt: null, deliveriesFailed: 0, deliveriesProcessed: 10,
  inactiveSubscriptionsWithBacklog: 0, requestsSince: "2026-11-30T19:00:00Z",
  requestsSucceeded: 40, requestsPartial: 0, requestsRejected: 0, requestsFailed: 0, ...over,
});
const client = { active: true, revokedAt: null, lastUsedAt: "2026-12-01T18:50:00Z" } as IntegrationClientView;
const sub = (over: Partial<WebhookSubscriptionView> = {}) =>
  ({ name: "EWM", active: true, suspendedReason: null, lastSuccessAt: "2026-12-01T18:55:00Z", ...over }) as WebhookSubscriptionView;

describe("integration monitor", () => {
  it("API: ok, partner rejections are a warning, TMS failures an error, no credentials is off", () => {
    expect(apiInboundItem(health(), [client], NOW).level).toBe("ok");
    expect(apiInboundItem(health({ requestsRejected: 2 }), [client], NOW).level).toBe("warn");
    expect(apiInboundItem(health({ requestsFailed: 1 }), [client], NOW).level).toBe("error");
    expect(apiInboundItem(health(), [], NOW).level).toBe("off");
  });

  it("connectors: off when disabled, error on a poll error, warn with failed orders", () => {
    const base = { id: "c1", name: "Tienda", type: "SHOPIFY", enabled: true, lastPollError: null, lastEventAt: null } as unknown as OrderConnectorView;
    expect(connectorItem({ ...base, enabled: false }, 0, NOW).level).toBe("off");
    expect(connectorItem({ ...base, lastPollError: "401" }, 0, NOW).level).toBe("error");
    expect(connectorItem(base, 3, NOW).level).toBe("warn");
    expect(connectorItem(base, 0, NOW).level).toBe("ok");
  });

  it("outbound: a suspended endpoint or exhausted deliveries are errors; an old queue is a warning", () => {
    expect(outboundItem(health(), [sub()], NOW).level).toBe("ok");
    expect(outboundItem(health(), [sub({ suspendedReason: "fallos" })], NOW).level).toBe("error");
    expect(outboundItem(health({ deliveriesFailed: 2 }), [sub()], NOW).level).toBe("error");
    expect(outboundItem(health({ deliveriesPending: 5, oldestPendingAt: "2026-12-01T18:00:00Z" }), [sub()], NOW).level).toBe("warn");
    expect(outboundItem(health(), [], NOW).level).toBe("off");
  });

  it("gps: auth failures are errors, unmapped devices and silence are warnings", () => {
    const base = {
      id: "g1", displayName: "Wialon", enabled: true, circuitOpenUntil: null, lastPollStatus: "OK", consecutiveFailures: 0,
      lastPollError: null, mappedDevices: 4, lastReceivedAt: "2026-12-01T18:58:00Z",
    } as GpsConnection;
    expect(gpsItem(base, NOW).level).toBe("ok");
    expect(gpsItem({ ...base, lastPollStatus: "AUTH_FAILED" }, NOW).level).toBe("error");
    expect(gpsItem({ ...base, mappedDevices: 0 }, NOW).level).toBe("warn");
    expect(gpsItem({ ...base, lastReceivedAt: "2026-12-01T12:00:00Z" }, NOW).level).toBe("warn");
  });

  it("the page is as bad as its worst line", () => {
    expect(worstLevel(["ok", "off", "warn"])).toBe("warn");
    expect(worstLevel(["ok", "error"])).toBe("error");
    expect(worstLevel(["off"])).toBe("off");
  });
});
