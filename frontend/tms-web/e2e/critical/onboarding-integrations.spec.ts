import { expect, test } from "./support/fixtures";

/**
 * Bringing a customer over from Drivin: the smart import wizard with the Drivin customer export (AI off, so
 * the «Exportación de Drivin» preset maps the columns) up to the preview - nothing is imported. And the
 * integrations a prospect asks about: GPS providers («Sitrack» from the seed) and order connectors (Shopify).
 */
test.use({ role: "admin" });

const DRIVIN_CUSTOMERS = "../../docs/demo/valle-norte-samples/drivin-export-clientes.csv";

test("smart import: the Drivin customer export is mapped by the preset and previewed, nothing imported", async ({ page }) => {
  await page.goto("/masters/smart-import");
  await expect(page.getByRole("heading", { name: "Importación inteligente" })).toBeVisible();

  await page.getByRole("button", { name: "Importar clientes" }).click();
  await expect(page.getByRole("radio", { name: /Clientes \(puntos de entrega\)/ })).toHaveAttribute("aria-checked", "true");
  await page.getByRole("button", { name: "Exportación de Drivin" }).click();
  await expect(page.getByRole("button", { name: "Exportación de Drivin" })).toHaveAttribute("aria-pressed", "true");
  await page.getByTestId("smart-import-file").setInputFiles(DRIVIN_CUSTOMERS);
  await expect(page.getByText("drivin-export-clientes.csv")).toBeVisible();
  await page.getByRole("button", { name: "Analizar archivo" }).click();

  // Step 2: the mapping, proposed by the preset (the generative AI is off in this stack).
  const mapping = page.getByRole("table", { name: "Mapeo de columnas" });
  await expect(mapping).toBeVisible({ timeout: 30_000 });
  await expect(page.getByText("Preset «Exportación de Drivin»").first()).toBeVisible();
  await expect(page.getByRole("alert").filter({ hasText: "el mapeo lo propuso el preset" })).toBeVisible();
  await expect(mapping.getByRole("combobox", { name: "Columna para Nombre", exact: true })).toHaveText("Nombre");
  await expect(mapping.getByRole("combobox", { name: "Columna para Código", exact: true })).toHaveText("Código cliente");
  await expect(page.getByText(/Faltan campos obligatorios/)).toHaveCount(0);

  // Step 3: the preview validates every row against the masters; importing is a separate, confirmed step.
  await page.getByRole("button", { name: "Ver vista previa" }).click();
  await expect(page.getByRole("table", { name: "Vista previa de filas" })).toBeVisible({ timeout: 30_000 });
  const all = page.getByRole("button", { name: /^Todas \(\d+\)$/ });
  await expect(all).toBeVisible();
  const rows = Number((await all.innerText()).replace(/\D/g, ""));
  expect(rows).toBeGreaterThan(0);
  await expect(page.getByRole("button", { name: /^Importar \d+ / })).toBeVisible();
});

test("integrations: the GPS providers list the seeded connection and the order connectors render", async ({ page }) => {
  await page.goto("/settings/gps-providers");
  await expect(page.getByRole("heading", { name: "Proveedores GPS" })).toBeVisible();
  await expect(page.getByText("Sitrack").first()).toBeVisible();
  await expect(page.getByText("Sin acceso a los proveedores GPS")).toHaveCount(0);

  await page.goto("/settings/integrations");
  await expect(page.getByRole("heading", { name: "Integraciones" })).toBeVisible();
  await page.getByRole("tab", { name: "Conectores de pedidos" }).click();
  await expect(page.getByRole("tab", { name: "Conectores de pedidos" })).toHaveAttribute("aria-selected", "true");
  // The seed creates a Shopify connector, switched off (it has no secret).
  await expect(page.getByText(/Shopify/).first()).toBeVisible();
  await expect(page.getByText("No disponible para tu cuenta.")).toHaveCount(0);
});
