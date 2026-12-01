import { describe, expect, it } from "vitest";
import { ALL_NAV_LEAVES, NAV_SECTIONS, leafOf, sectionOf, visibleSections } from "./navConfig";

/**
 * Arquitectura de información v2: reagrupar el menú por trabajo no puede ofrecer ni esconder una
 * pantalla a nadie. Estas pruebas fijan la puerta de cada hoja que cambió de grupo.
 */

function access(capabilities: string[], permissions: string[] = []) {
  return {
    ready: true,
    hasCapability: (c: string) => capabilities.includes(c),
    hasPermission: (p: string) => permissions.includes(p),
  };
}

function visiblePaths(capabilities: string[], permissions: string[] = []): string[] {
  return visibleSections(access(capabilities, permissions)).flatMap((section) => section.items.map((item) => item.to));
}

describe("menú por trabajos", () => {
  it("los siete grupos, en el orden del día", () => {
    expect(NAV_SECTIONS.map((section) => section.title)).toEqual([
      "Operación", "Planificación", "Ejecución", "Finanzas", "Inteligencia", "Maestros", "Configuración",
    ]);
  });

  it("ninguna ruta se repite ni se pierde", () => {
    const paths = ALL_NAV_LEAVES.map((leaf) => leaf.to);
    expect(new Set(paths).size).toBe(paths.length);
    for (const path of ["/", "/control-tower", "/live-map", "/orders", "/planning", "/trips", "/settlement",
      "/rates/rate-cards", "/costing/own-fleet", "/fleet/vehicles", "/masters/locations", "/settings/company", "/security/audit"]) {
      expect(paths).toContain(path);
    }
  });

  it("las hojas que cambiaron de grupo conservan su capability", () => {
    // Tarifarios (antes «Comercial») sigue detrás de RATES_VIEW.
    expect(visiblePaths(["SETTLEMENT_VIEW"])).not.toContain("/rates/rate-cards");
    expect(visiblePaths(["RATES_VIEW"])).toContain("/rates/rate-cards");
    // Costo de flota propia (antes «Costos») sigue detrás de OWN_FLEET_COSTING_VIEW.
    expect(visiblePaths(["RATES_VIEW"])).not.toContain("/costing/own-fleet");
    // Flota (ahora en Maestros) sigue detrás de FLEET_VIEW, no de MASTER_DATA_VIEW.
    expect(visiblePaths(["MASTER_DATA_VIEW"])).not.toContain("/fleet/vehicles");
    expect(visiblePaths(["FLEET_VIEW"])).toContain("/fleet/vehicles");
    expect(visiblePaths(["FLEET_VIEW"])).not.toContain("/masters/locations");
    // Perfiles de material: capability del grupo y su permiso propio.
    expect(visiblePaths(["MASTER_DATA_VIEW"])).not.toContain("/masters/material-profiles");
    expect(visiblePaths(["MASTER_DATA_VIEW"], ["masterdata.material_profile:read"])).toContain("/masters/material-profiles");
    // Configuración sigue detrás de IAM_VIEW además de la capability de cada hoja.
    expect(visiblePaths(["INTEGRATION_VIEW"])).not.toContain("/settings/integrations");
    expect(visiblePaths(["IAM_VIEW", "INTEGRATION_VIEW"])).toContain("/settings/integrations");
    // Centro de incidencias: reclamos y viajes, como su endpoint.
    expect(visiblePaths(["CLAIMS_VIEW"])).not.toContain("/incidents");
    expect(visiblePaths(["CLAIMS_VIEW"], ["planning.trip:read"])).toContain("/incidents");
  });

  it("V93 (ADR-041): «Cobranza en ruta» en Finanzas y el scorecard de conductores en Inteligencia, tras su capability", () => {
    expect(visiblePaths(["SETTLEMENT_VIEW"])).not.toContain("/settlement/cash-on-delivery");
    expect(visiblePaths(["CASH_ON_DELIVERY_VIEW"])).toContain("/settlement/cash-on-delivery");
    expect(sectionOf("/settlement/cash-on-delivery")).toBe("Finanzas");
    expect(visiblePaths(["CARRIER_SCORECARD_VIEW"])).not.toContain("/reporting/driver-scorecard");
    expect(visiblePaths(["DRIVER_SCORECARD_VIEW"])).toContain("/reporting/driver-scorecard");
    expect(sectionOf("/reporting/driver-scorecard")).toBe("Inteligencia");
  });

  it("antes de /me no se ofrece nada que dependa de un permiso", () => {
    const notReady = { ...access(["FLEET_VIEW"]), ready: false };
    expect(visibleSections(notReady)).toEqual([]);
  });

  it("migas: la sección por trabajo y la hoja por prefijo", () => {
    expect(sectionOf("/settlement")).toBe("Finanzas");
    expect(sectionOf("/fleet/drivers")).toBe("Maestros");
    expect(sectionOf("/ai")).toBe("Inteligencia");
    expect(sectionOf("/masters/smart-import")).toBe("Maestros");
    expect(visiblePaths(["MASTER_DATA_VIEW"])).not.toContain("/masters/smart-import");
    expect(visiblePaths(["MASTER_DATA_VIEW"], ["masterdata.location:manage"])).toContain("/masters/smart-import");
    expect(sectionOf("/value")).toBe("Inteligencia");
    expect(visiblePaths(["TRANSPORT_MONITOR_VIEW"])).not.toContain("/ai");
    expect(visiblePaths(["AI_COPILOT_VIEW"])).toEqual(expect.arrayContaining(["/ai", "/value"]));
    expect(leafOf("/trips/abc")?.to).toBe("/trips");
    expect(leafOf("/settlement/tolerances")?.to).toBe("/settlement/tolerances");
  });
});
