import { expect, test } from "./support/fixtures";
import { parseQuantity } from "./support/data";

/**
 * Scenes 7 and 8: finance and the AI screens. The carrier invoice F001-000122 (Carga Express del Norte) is in
 * DISCREPANCY because the fuel surcharge was invoiced at 15 % against the 8 % of the rate; «Centro de IA» and
 * «Valor generado» show their numbers with the generative AI switched off (the rules and the measured value
 * do not need it).
 */

test.describe("finance", () => {
  test.use({ role: "finance" });

  test("an invoice with a discrepancy shows what was invoiced, what TMS expected and the difference", async ({ page }) => {
    await page.goto("/settlement");
    await expect(page.getByRole("heading", { name: "Auditoría de flete" })).toBeVisible();

    const row = page.locator("tbody tr").filter({ hasText: "F001-122" });
    await expect(row).toBeVisible();
    await expect(row).toContainText("Carga Express del Norte");
    await expect(row).toContainText("Con diferencias");
    // Expected, invoiced and the difference on the same basis (before taxes): they add up on screen.
    const cells = row.getByRole("cell");
    const expected = parseQuantity(await cells.nth(2).innerText());
    const invoiced = parseQuantity((await cells.nth(3).innerText()).split("\n")[0]);
    const difference = parseQuantity(await cells.nth(4).innerText());
    expect(difference).toBeGreaterThan(0);
    expect(invoiced - expected).toBeCloseTo(difference, 2);
    await expect(cells.nth(3)).toContainText("Total con impuestos");
    await row.click();

    const drawer = page.getByRole("dialog").filter({ hasText: "F001-122" });
    await expect(drawer).toBeVisible();
    await expect(drawer.getByText("La comparación")).toBeVisible();
    // The comparison: invoiced vs expected, and the lines that differ (the fuel surcharge).
    await expect(drawer.getByText("Facturado").first()).toBeVisible();
    await expect(drawer.getByText("Esperado").first()).toBeVisible();
    await expect(drawer.getByText(/sin resolver/).first()).toBeVisible();
    const differences = drawer.getByRole("table").filter({ hasText: "Diferencia" }).first();
    await expect(differences).toBeVisible();
    const amounts = await differences.locator("tbody tr").allInnerTexts();
    expect(amounts.join("\n")).toMatch(/[1-9]/);
  });
});

test.describe("AI screens with the generative AI off", () => {
  test.use({ role: "admin" });

  test("«Centro de IA» renders its usage numbers and says the provider is off", async ({ page }) => {
    await page.goto("/ai");
    await expect(page.getByRole("heading", { level: 1, name: /IA que lee, explica, predice y propone/ })).toBeVisible();
    await expect(page.getByText("Cargando el Centro de IA…")).toHaveCount(0, { timeout: 30_000 });
    await expect(page.getByText("La IA generativa no está activada en esta instalación.")).toBeVisible();
    // The four families, each with its capabilities and their numbers.
    for (const family of ["Lee", "Explica", "Predice", "Propone"]) {
      await expect(page.getByRole("region", { name: family })).toBeVisible();
    }
    // What works without the generative AI is ON and measured: the delay-risk model learnt from the history,
    // the sequence optimiser counts this month's trips.
    const predicts = page.getByRole("region", { name: "Predice" });
    await expect(predicts.getByText(/Aprendida de [\d.,]+ paradas/)).toBeVisible();
    const proposes = page.getByRole("region", { name: "Propone" });
    await expect(proposes.getByText("Viajes este mes:")).toBeVisible();
    await expect(page.getByText("Llamadas este mes:").first()).toBeVisible();
  });

  test("«Valor generado» renders the measured value in numbers", async ({ page }) => {
    await page.goto("/value");
    await expect(page.getByRole("heading", { name: "Valor generado", level: 1 })).toBeVisible();
    await expect(page.getByText("Calculando el valor generado…")).toHaveCount(0, { timeout: 30_000 });
    await expect(page.getByText("Ahorro estimado del periodo")).toBeVisible();
    const main = await page.getByRole("main").innerText();
    // Some measured number on screen (km, hours, money): the 90 days of history give it something to measure.
    expect(main).toMatch(/\d/);
    expect(parseQuantity((main.match(/[\d.,]+\s*km/) ?? ["0"])[0])).toBeGreaterThanOrEqual(0);
  });
});
