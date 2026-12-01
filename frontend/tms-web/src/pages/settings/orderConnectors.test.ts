import { describe, expect, it } from "vitest";
import { isPulled, ORDER_CONNECTOR_TYPES } from "../../shared/api/orderConnectorsApi";
import {
  DEFAULT_STATUSES, EVENT_LABEL, EVENT_TONE, generateSecret, normaliseFingerprint, normaliseStatuses, PLATFORM_LABEL,
  SETUP_STEPS, webhookUrlOf,
} from "./orderConnectors";

describe("orderConnectors", () => {
  it("builds the webhook URL from the API origin unless the backend already gave it", () => {
    expect(webhookUrlOf({ webhookPath: "/integration/v1/connectors/c1/shopify", webhookUrl: null },
      "https://api.tms.example/api/v1")).toBe("https://api.tms.example/integration/v1/connectors/c1/shopify");
    expect(webhookUrlOf({ webhookPath: "/integration/v1/connectors/c1/shopify", webhookUrl: "https://public.example/x" },
      "https://api.tms.example/api/v1")).toBe("https://public.example/x");
    expect(webhookUrlOf({ webhookPath: null, webhookUrl: null }, "https://api.tms.example/api/v1")).toBeNull();
  });

  it("generates a 43-character base64url key from 32 random bytes", () => {
    const fixed = generateSecret((bytes) => { bytes.fill(255); });
    expect(fixed).toHaveLength(43);
    expect(fixed).toMatch(/^[A-Za-z0-9_-]+$/);
    expect(generateSecret()).not.toBe(generateSecret());
  });

  it("normalises a status list the way the backend stores it", () => {
    expect(normaliseStatuses(" Paid, partially_paid ,,AUTHORIZED ")).toBe("paid,partially_paid,authorized");
    expect(normaliseStatuses("")).toBe("");
  });

  it("knows every platform: label, defaults and setup steps", () => {
    for (const type of ORDER_CONNECTOR_TYPES) {
      expect(PLATFORM_LABEL[type]).toBeTruthy();
      expect(DEFAULT_STATUSES[type].accept).not.toBe("");
      expect(SETUP_STEPS[type].length).toBeGreaterThanOrEqual(4);
    }
    // A cancellation status holds; it never sits among the ones that create.
    expect(DEFAULT_STATUSES.WOOCOMMERCE.accept.split(",")).not.toContain("cancelled");
    expect(Object.keys(EVENT_TONE).sort()).toEqual(Object.keys(EVENT_LABEL).sort());
    expect(ORDER_CONNECTOR_TYPES).toEqual(["SHOPIFY", "WOOCOMMERCE", "JUMPSELLER", "TIENDANUBE", "ODOO", "SAP_B1"]);
  });

  it("only Odoo and SAP Business One are pulled", () => {
    expect(ORDER_CONNECTOR_TYPES.filter(isPulled)).toEqual(["ODOO", "SAP_B1"]);
  });

  it("normalises a pinned certificate fingerprint as people copy it", () => {
    expect(normaliseFingerprint(`${"AB:".repeat(31)}AB`)).toBe("ab".repeat(32));
    expect(normaliseFingerprint(` ${"0f".repeat(32)} `)).toBe("0f".repeat(32));
    expect(normaliseFingerprint("")).toBe("");
    expect(normaliseFingerprint("not-a-fingerprint")).toBeNull();
  });
});
