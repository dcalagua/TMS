import { getLang, loadLanguage } from "./lib/i18n";
import { installErrorReporting } from "./shared/errors/reporting";
import { reportClientError } from "./shared/errors/clientErrorLog";
import "./index.css";

/**
 * El arranque, en tres pasos y en este orden:
 *
 * 1. El registro de errores, antes que nada: un fallo de arranque también tiene que quedar anotado.
 * 2. El diccionario del idioma (`loadLanguage`): en español no hace nada; en inglés descarga
 *    `i18n.en` (~4.700 entradas) que, si no, viajaría en el primer trozo para todo el mundo.
 * 3. La app (`bootstrap.tsx`). Su trozo y sus dependencias van en `<link rel="modulepreload">`
 *    (ver `vite.config.ts`), así que se descargan en paralelo con este fichero y no después.
 *
 * Si el paso 3 falla (un despliegue a mitad de la descarga, sin red) la persona ve un aviso con
 * «Recargar» en vez de una página en blanco.
 */
installErrorReporting();

const root = document.getElementById("root")!;

function showBootFailure(): void {
  const english = getLang() === "en";
  root.innerHTML = "";
  const box = document.createElement("div");
  box.setAttribute("role", "alert");
  box.style.cssText = "font-family:Inter,system-ui,sans-serif;max-width:460px;margin:15vh auto;padding:24px;text-align:center;color:#0F1B1C";
  const title = document.createElement("h1");
  title.style.cssText = "font-size:20px;margin:0 0 8px";
  title.textContent = english ? "eTMS could not start" : "No se pudo abrir eTMS";
  const text = document.createElement("p");
  text.style.cssText = "font-size:14px;color:#4A5A58;margin:0 0 16px";
  text.textContent = english
    ? "Check your connection and reload the page. If a new version was just published, reloading fixes it."
    : "Revisa tu conexión y recarga la página. Si se acaba de publicar una versión nueva, recargar lo soluciona.";
  const button = document.createElement("button");
  button.type = "button";
  button.textContent = english ? "Reload" : "Recargar";
  button.style.cssText = "font:inherit;font-weight:700;padding:10px 20px;border-radius:10px;border:0;background:#14613F;color:#fff;cursor:pointer";
  button.addEventListener("click", () => window.location.reload());
  box.append(title, text, button);
  root.append(box);
}

loadLanguage()
  .then(() => import("./bootstrap"))
  .then(({ start }) => start(root))
  .catch((failure: unknown) => {
    reportClientError(failure, { kind: "chunk-load", scope: "arranque" });
    showBootFailure();
  });
