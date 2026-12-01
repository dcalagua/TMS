import type { ClientErrorEntry } from "./clientErrorLog";

/** El atajo: Ctrl+Alt+Shift+D. Poco probable de pulsar sin querer y libre en Windows y macOS. */
export function isDiagnosticsShortcut(event: KeyboardEvent): boolean {
  return event.ctrlKey && event.altKey && event.shiftKey && event.code === "KeyD";
}

/** El informe que se pega en un ticket: lo registrado y el contexto mínimo, sin datos de negocio. */
export function diagnosticsReport(entries: readonly ClientErrorEntry[], online: boolean): string {
  return JSON.stringify({
    generatedAt: new Date().toISOString(),
    userAgent: typeof navigator === "undefined" ? null : navigator.userAgent,
    online,
    entries,
  }, null, 2);
}
