import { api, expect, test } from "./support/fixtures";
import { parseQuantity, tripByPlate, tripStops } from "./support/data";

/**
 * Scene 2: optimisation. The engine comparison of the empty CD Lurín plan, and «Optimizar secuencia» on the
 * zig-zag DRAFT trip (ZZ, Carga Express del Norte VN3-301).
 */
test.use({ role: "planner" });

interface RunRow { id: string; status: string; originCode: string; notes: string | null; tripCount: number }

test("auto-plan: the engine comparison puts OPTIMIZED_VRP_V1 first with fewer km than the heuristic", async ({ page }) => {
  const runs = await api<{ content: RunRow[] }>("planner", "GET", "/planning/runs?size=50&status=DRAFT");
  const run = runs.content.find((candidate) => candidate.originCode === "CD-LURIN" && candidate.tripCount === 0);
  expect(run, "the empty DRAFT plan of CD Lurín for «Planificación automática»").toBeTruthy();

  await page.goto(`/planning/${run!.id}`);
  await page.getByRole("button", { name: "Planificar automáticamente" }).click();
  const drawer = page.getByRole("dialog").filter({ hasText: "Planificación automática" });
  await expect(drawer).toBeVisible();

  const table = drawer.getByRole("table", { name: "Comparación de motores" });
  const vrp = table.getByRole("row").filter({ hasText: "OPTIMIZED_VRP_V1" });
  const heuristic = table.getByRole("row").filter({ hasText: "HEURISTIC_V1" });
  await expect(vrp).toBeVisible({ timeout: 45_000 });
  await expect(vrp.getByText("Menos km")).toBeVisible();

  const vrpKm = parseQuantity(await vrp.getByRole("cell").nth(1).innerText());
  const heuristicKm = parseQuantity(await heuristic.getByRole("cell").nth(1).innerText());
  expect(vrpKm).toBeGreaterThan(0);
  expect(vrpKm).toBeLessThan(heuristicKm);
});

test("«Optimizar secuencia» on the zig-zag trip shortens it, applies and persists", async ({ page }) => {
  const zigzag = await tripByPlate("VN3-301");
  expect(zigzag.status).toBe("DRAFT");
  // The seed leaves it in zig-zag (Ventanilla <-> Callao). A run on a database where it was already
  // optimised puts the zig-zag back first, so the test does not depend on running once.
  const seeded = ["CAL-05", "CAL-02", "CAL-08", "CAL-07", "CAL-12", "CAL-11"];
  const before = await tripStops(zigzag.id);
  if (before.map((stop) => stop.destinationCode).join() !== seeded.join()) {
    const byCode = new Map(before.map((stop) => [stop.destinationCode, stop.destinationId]));
    await api("planner", "PUT", `/planning/trips/${zigzag.id}/stops`, { destinationIds: seeded.map((code) => byCode.get(code)) });
  }

  await page.goto(`/trips/${zigzag.id}`);
  await page.getByRole("button", { name: "Optimizar secuencia" }).click();
  const drawer = page.getByRole("dialog").filter({ hasText: "Optimizar secuencia" });
  await expect(drawer.getByText(/El optimizador ahorra/)).toBeVisible({ timeout: 30_000 });

  await drawer.getByRole("button", { name: "Aplicar", exact: true }).click();
  const confirm = page.getByRole("dialog").filter({ hasText: "¿Aplicar la secuencia optimizada?" });
  await confirm.getByRole("button", { name: "Aplicar", exact: true }).click();
  await expect(drawer).toBeHidden();

  // Persisted: the stored sequence changed, and the optimiser now finds nothing better.
  await expect.poll(async () => (await tripStops(zigzag.id)).map((stop) => stop.destinationCode).join())
    .not.toBe(seeded.join());
  await page.reload();
  await page.getByRole("button", { name: "Optimizar secuencia" }).click();
  await expect(page.getByText("La secuencia actual ya es la mejor que encontró el optimizador.")).toBeVisible({ timeout: 30_000 });
});
