import { test } from "@playwright/test";
import { installDemoBackend } from "./demoApi";

/** Ayuda local para depurar el backend falso: imprime los errores de una pantalla. */
test("debug", async ({ page }) => {
  test.skip(process.env.SCREENSHOTS_DEBUG !== "1");
  page.on("console", (m) => { if (m.type() === "error") console.log("CONSOLE", m.text().slice(0, 400)); });
  page.on("pageerror", (e) => console.log("PAGEERROR", e.message, e.stack?.slice(0, 600)));
  await installDemoBackend(page, { carrier: process.env.DEBUG_CARRIER === "1" });
  await page.goto(process.env.DEBUG_PATH ?? "/control-tower");
  await page.waitForTimeout(3000);
});
