import { expect, test } from "./support/fixtures";

/**
 * Scene 4: the live map. Five trucks on the road with their states (the demo position simulator moves them),
 * the late one (T3, Carga Express del Norte VN3-302, next stop «Supermercados El Progreso» with its window
 * closed) and «Reoptimizar en ruta» from its panel. Read-only: the proposal is not applied.
 */
test.use({ role: "tower" });

test("the live map lists the trucks on the road with their states, and the late one opens its panel", async ({ page }) => {
  await page.goto("/live-map");
  await expect(page.getByRole("heading", { name: "Mapa en vivo" })).toBeVisible();

  const list = page.getByRole("list", { name: "Vehículos en ruta" });
  // The five trips the warehouse dispatched today (T1..T5).
  for (const plate of ["VN1-101", "VN1-102", "VN2-201", "VN2-202", "VN3-302"]) {
    await expect(list.getByRole("button").filter({ hasText: plate })).toBeVisible();
  }
  // Each row names its state; the state chips count them.
  await expect(list.getByRole("button").filter({ hasText: /A tiempo|En riesgo|Atrasado|Sin señal/ })).toHaveCount(5);

  // T3 is behind: «Atrasado» once the window of its next stop has closed, «En riesgo» while the ETA says it
  // will close first (which one depends on the clock against VN_DEMO_AT). Filtering by its state keeps it.
  const late = list.getByRole("button").filter({ hasText: "VN3-302" });
  await expect(late).toContainText("Carga Express del Norte");
  await expect(late).toContainText(/Atrasado|En riesgo/);
  const state = (await late.innerText()).includes("Atrasado") ? "Atrasado" : "En riesgo";
  await page.getByRole("button", { name: new RegExp(`^${state} · [1-9]`) }).click();
  await expect(page.getByRole("button", { name: new RegExp(`^${state} · `) })).toHaveAttribute("aria-pressed", "true");
  await expect(late).toBeVisible();
  for (const row of await list.getByRole("button").all()) await expect(row).toContainText(state);
  await late.click();

  await expect(page.getByText("Próxima parada").first()).toBeVisible();
  await expect(page.getByText("Supermercados El Progreso").first()).toBeVisible();
  await expect(page.getByRole("alert").filter({ hasText: /incidencias? abiertas?/ })).toBeVisible();
  await expect(page.getByRole("link", { name: "Ver viaje y línea de tiempo" })).toBeVisible();

  // «Reoptimizar en ruta»: a proposal from where the truck is, for the pending stops only.
  await page.getByRole("button", { name: "Reoptimizar en ruta" }).click();
  const drawer = page.getByRole("dialog").filter({ hasText: "Reoptimizar en ruta" });
  await expect(drawer.getByText(/^Desde:/)).toBeVisible({ timeout: 30_000 });
  await expect(drawer.getByText(/Ahorra .* en lo que queda|ya es el mejor que encontró el optimizador/)).toBeVisible();
  await expect(drawer.getByText(/Paradas pendientes/).first()).toBeVisible();
  await expect(drawer.getByText("Hechas o en curso (no se mueven)")).toBeVisible();
  await drawer.getByRole("button", { name: "Cerrar" }).last().click();
  await expect(drawer).toBeHidden();
});
