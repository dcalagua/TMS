import { expect, signIn, test } from "./support/fixtures";

/**
 * Scene 0 of the demo: the office signs in and lands on «Inicio» - KPIs, the shift briefing (its rule-based
 * findings: AI is off in this stack), and the command palette.
 */
test.describe("office: login, home, command palette", () => {
  test("the control tower signs in through Supabase Auth and lands on Inicio with its KPIs", async ({ page }) => {
    await signIn(page, "tower");

    const kpis = page.getByRole("region", { name: "Indicadores clave" });
    await expect(kpis).toBeVisible();
    // Each KPI is a link «<label>: <value>»; the seeded day has trucks on the road and orders to plan.
    await expect(kpis.getByRole("link", { name: /^Viajes en ruta: [1-9]/ })).toBeVisible();
    await expect(kpis.getByRole("link", { name: /^Pedidos por planificar: [1-9]/ })).toBeVisible();
    await expect(kpis.getByRole("link", { name: /^Incidencias abiertas: [1-9]/ })).toBeVisible();
    await expect(kpis.getByRole("link", { name: /^Puntualidad: / })).toBeVisible();
  });

  test.describe("signed in", () => {
    test.use({ role: "tower" });

    test("the shift briefing shows the rule-based findings without the AI provider", async ({ page }) => {
      await page.goto("/");
      const briefing = page.getByRole("region", { name: "Resumen del turno por IA" });
      await expect(briefing).toBeVisible();
      await expect(briefing).toHaveAttribute("aria-busy", "false");
      await expect(briefing.getByText("No se pudo cargar el resumen del turno.")).toHaveCount(0);
      // The rules decide (late trip, open incidents...): at least one finding, each a link to its source.
      await expect(briefing.getByRole("link").first()).toBeVisible();
    });

    test("the command palette finds a screen and navigates to it", async ({ page }) => {
      await page.goto("/");
      await expect(page.getByRole("region", { name: "Indicadores clave" })).toBeVisible();
      await page.keyboard.press("ControlOrMeta+k");
      const input = page.getByRole("combobox", { name: "Buscar o ejecutar un comando" })
        .or(page.getByRole("textbox", { name: "Buscar o ejecutar un comando" }));
      await expect(input).toBeVisible();
      await input.fill("Mapa en vivo");
      await expect(page.getByRole("option", { name: /Mapa en vivo/ }).first()).toBeVisible();
      await page.keyboard.press("Enter");
      await expect(page).toHaveURL(/\/live-map$/);
    });
  });
});
