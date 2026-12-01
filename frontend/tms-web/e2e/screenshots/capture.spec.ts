import { mkdirSync } from "node:fs";
import { join } from "node:path";
import { test, type Page } from "@playwright/test";
import { installDemoBackend } from "./demoApi";

/**
 * Capturas del deck comercial (diseño v2), contra el bundle de `vite preview` y un backend falso.
 *
 * No es una prueba: no afirma nada y por eso no corre con `npm run e2e` salvo que se pida.
 *
 *     SCREENSHOTS=1 npx playwright test e2e/screenshots --workers=1
 *     SCREENSHOTS=1 SCREENSHOTS_DIR=before npx playwright test e2e/screenshots --workers=1
 *
 * Deja los PNG en `docs/frontend/screenshots/v2/<SCREENSHOTS_DIR|after>/`. Los datos son ficticios
 * (`demoApi.ts`); las teselas del mapa salen de OpenStreetMap si hay red.
 */

const ENABLED = process.env.SCREENSHOTS === "1";
const OUT = join(process.cwd(), "..", "..", "docs", "frontend", "screenshots", "v2", process.env.SCREENSHOTS_DIR ?? "after");

test.describe("capturas v2", () => {
  test.skip(!ENABLED, "SCREENSHOTS=1 para generar las capturas del deck");
  test.describe.configure({ mode: "serial" });

  test.beforeAll(() => { mkdirSync(OUT, { recursive: true }); });

  async function settle(page: Page, ms = 1200) {
    await page.waitForLoadState("networkidle").catch(() => undefined);
    await page.waitForTimeout(ms);
  }

  async function shot(page: Page, name: string, colorScheme: "light" | "dark" = "light") {
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    await page.evaluate((mode) => { try { localStorage.setItem("ebim-color-mode", mode); } catch { /* noop */ } }, colorScheme);
    await page.screenshot({ path: join(OUT, `${name}.png`), fullPage: false });
  }

  for (const scheme of ["light", "dark"] as const) {
    test(`login (${scheme})`, async ({ page }) => {
      await page.setViewportSize({ width: 1440, height: 900 });
      await page.addInitScript((mode) => { try { localStorage.setItem("ebim-color-mode", mode); } catch { /* noop */ } }, scheme);
      await installDemoBackend(page, { signedIn: false });
      await page.goto("/login");
      await settle(page);
      await shot(page, `01-login-${scheme}`, scheme);
    });
  }

  const OFFICE: Array<[string, string]> = [
    ["/", "02-inicio"],
    ["/control-tower", "03-torre-de-control"],
    ["/live-map", "04-mapa-en-vivo"],
    ["/orders", "05-pedidos"],
    ["/planning", "06-planificacion"],
    ["/planning/r0000000-0000-4000-8000-000000000001", "06b-tablero-de-planificacion"],
    ["/settlement", "07-liquidacion"],
    ["/reporting", "08-reportes"],
    ["/ai", "13-centro-de-ia"],
    ["/value", "14-valor-generado"],
  ];

  for (const scheme of ["light", "dark"] as const) {
    for (const [path, name] of OFFICE) {
      if (scheme === "dark" && !["02-inicio", "03-torre-de-control", "04-mapa-en-vivo"].includes(name)) continue;
      test(`${name} (${scheme})`, async ({ page }) => {
        await page.setViewportSize({ width: 1440, height: 900 });
        await page.addInitScript((mode) => { try { localStorage.setItem("ebim-color-mode", mode); } catch { /* noop */ } }, scheme);
        await installDemoBackend(page);
        await page.goto(path);
        await settle(page, 2500);
        await shot(page, `${name}-${scheme}`, scheme);
      });
    }
  }

  test("paleta de comandos", async ({ page }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    await page.addInitScript(() => { try { localStorage.setItem("ebim-color-mode", "light"); } catch { /* noop */ } });
    await installDemoBackend(page);
    await page.goto("/");
    await settle(page, 1500);
    await page.keyboard.press("Control+k");
    await page.waitForTimeout(400);
    await page.keyboard.type("PED-4821");
    await settle(page, 900);
    await shot(page, "09-paleta-de-comandos");
  });

  test("pregúntale al TMS", async ({ page }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    await page.addInitScript(() => { try { localStorage.setItem("ebim-color-mode", "light"); } catch { /* noop */ } });
    await installDemoBackend(page);
    await page.goto("/");
    await settle(page, 1500);
    await page.getByRole("button", { name: /pregúntale al tms/i }).first().click();
    await page.waitForTimeout(600);
    await shot(page, "10-preguntale-al-tms");
  });

  test("portal del transportista en el teléfono", async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await page.addInitScript(() => { try { localStorage.setItem("ebim-color-mode", "light"); } catch { /* noop */ } });
    await installDemoBackend(page, { carrier: true });
    await page.goto("/portal");
    await settle(page, 1500);
    await shot(page, "11-portal-telefono");
    await page.goto("/portal/trips/t0000000-0000-4000-8000-000000000000");
    await settle(page, 1500);
    await page.getByText("Tienda Surco").first().scrollIntoViewIfNeeded().catch(() => undefined);
    await shot(page, "11b-portal-parada-telefono");
  });

  test("inicio en el teléfono", async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await page.addInitScript(() => { try { localStorage.setItem("ebim-color-mode", "light"); } catch { /* noop */ } });
    await installDemoBackend(page);
    await page.goto("/");
    await settle(page, 2000);
    await shot(page, "12-inicio-telefono");
  });
});
