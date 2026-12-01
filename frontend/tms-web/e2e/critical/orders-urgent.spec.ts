import { expect, orderByCustomerCode, test } from "./support/fixtures";

/**
 * Scene 4 (bis): «Insertar como urgente». The urgent order of the day (Market La Fortuna, Callao, CAL-10)
 * leaves from CD Callao, so today's trips from there are its candidates. Read-only: nothing is inserted.
 */
test.use({ role: "tower" });

test("«Insertar como urgente» lists today's trips that could take the urgent order", async ({ page }) => {
  const urgent = await orderByCustomerCode("CAL-10");
  expect(urgent.status).toBe("READY_FOR_PLANNING");

  await page.goto(`/orders?orderNumber=${encodeURIComponent(urgent.orderNumber)}`);
  // Clickable rows are exposed as buttons: the <tr> is found by its text.
  const row = page.locator("tbody tr").filter({ hasText: urgent.orderNumber });
  await expect(row).toBeVisible();
  await row.getByRole("button", { name: "Abrir menú de acciones" }).click();
  await page.getByRole("menuitem", { name: "Insertar como urgente" }).click();

  const drawer = page.getByRole("dialog").filter({ hasText: "Insertar como urgente" });
  await expect(drawer).toBeVisible();
  await expect(drawer.getByText(`Pedido ${urgent.orderNumber}`)).toBeVisible();
  const options = drawer.getByRole("list", { name: "Opciones de inserción" });
  await expect(options).toBeVisible({ timeout: 30_000 });
  // From CD Callao: T3 (VN3-302), T4 (VN2-201) and the zig-zag draft (VN3-301).
  await expect(options.getByRole("listitem")).not.toHaveCount(0);
  await expect(options.getByRole("listitem").filter({ hasText: /VN2-201|VN3-301|VN3-302/ }).first()).toBeVisible();
  await expect(options.getByRole("listitem").first()).toContainText(/Más km/);

  // Choosing one shows its before/after route; inserting stays a separate, confirmed step.
  await options.getByRole("listitem").first().click();
  await expect(drawer.getByText(/recorrido actual y con el pedido/)).toBeVisible();
  await expect(drawer.getByRole("button", { name: /^Insertar en / })).toBeVisible();
});
