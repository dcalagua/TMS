/*!
 * eTMS - widget de seguimiento (V86, ADR-029 addendum 2).
 *
 *   <script src="https://<tms>/widget.js" data-key="wk_..." data-color="#1565C0" async></script>
 *
 * Pinta, justo donde está la etiqueta (o dentro de data-target="#id"), un iframe a <tms>/w/<clave>, y lo
 * hace crecer con la altura que la página le avisa por postMessage. Sin dependencias, sin cookies, sin
 * leer nada de la página que lo contiene: el iframe hace todo lo demás.
 */
(function () {
  "use strict";
  var script = document.currentScript;
  if (!script || !script.src) return;

  var key = script.getAttribute("data-key") || "";
  if (!/^wk_[A-Za-z0-9]{24}$/.test(key)) {
    if (window.console) window.console.warn("eTMS widget: data-key no es una clave de widget válida.");
    return;
  }
  var color = script.getAttribute("data-color") || "";
  var initialHeight = parseInt(script.getAttribute("data-height") || "430", 10);
  var origin = new URL(script.src, document.baseURI).origin;

  var src = origin + "/w/" + encodeURIComponent(key);
  if (/^#[0-9A-Fa-f]{6}$/.test(color)) src += "?c=" + encodeURIComponent(color);

  var frame = document.createElement("iframe");
  frame.src = src;
  frame.title = script.getAttribute("data-title") || "Seguimiento de pedido";
  // El widget lee de aquí el origen de esta página cuando el navegador no expone ancestorOrigins.
  frame.setAttribute("referrerpolicy", "origin");
  frame.setAttribute("loading", "lazy");
  frame.setAttribute("sandbox", "allow-scripts allow-same-origin allow-forms");
  frame.style.cssText = "display:block;width:100%;max-width:520px;border:0;color-scheme:normal;height:"
    + (isFinite(initialHeight) ? Math.min(Math.max(initialHeight, 200), 2000) : 430) + "px";

  var targetSelector = script.getAttribute("data-target");
  var target = targetSelector ? document.querySelector(targetSelector) : null;
  if (target) {
    target.appendChild(frame);
  } else if (script.parentNode) {
    script.parentNode.insertBefore(frame, script.nextSibling);
  } else {
    document.body.appendChild(frame);
  }

  window.addEventListener("message", function (event) {
    if (event.origin !== origin || event.source !== frame.contentWindow) return;
    var data = event.data;
    if (!data || data.type !== "etms-widget-height" || typeof data.height !== "number") return;
    frame.style.height = Math.min(Math.max(Math.ceil(data.height), 200), 2000) + "px";
  });
})();
