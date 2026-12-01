import { onApiResponseError, type ApiError } from "../api/httpClient";
import { getConnectivity, subscribeConnectivity } from "../api/connectivity";
import { installGlobalErrorCapture, reportClientError } from "./clientErrorLog";

/**
 * Qué respuestas del backend se anotan en el registro de diagnóstico.
 *
 * Los 5xx siempre: son fallos nuestros y el código de correlación es justo lo que soporte necesita.
 * Un 409 también, porque una pantalla que choca a menudo con otra edición es un dato. Los demás 4xx
 * (permiso, validación, no encontrado) son respuestas correctas que la pantalla ya explicó.
 */
export function shouldRecordApiError(error: ApiError): boolean {
  return error.status >= 500 || error.status === 409;
}

let installed = false;

/**
 * Engancha el registro de errores del navegador a todo lo que puede fallar fuera de un límite de
 * React: errores sin capturar, respuestas 5xx del backend y la pérdida de contacto con el servidor.
 * Se llama una vez desde `main.tsx`.
 */
export function installErrorReporting(): void {
  if (installed) return;
  installed = true;
  installGlobalErrorCapture();
  onApiResponseError((error) => {
    if (shouldRecordApiError(error)) reportClientError(error, { kind: "api" });
  });
  let wasUnreachable = getConnectivity().serverUnreachable;
  subscribeConnectivity(() => {
    const { serverUnreachable, online } = getConnectivity();
    // Una anotación por corte, no una por cada petición que falló durante el corte.
    if (serverUnreachable && !wasUnreachable) {
      reportClientError(new Error(online ? "Servidor sin respuesta" : "Sin conexión"), { kind: "network" });
    }
    wasUnreachable = serverUnreachable;
  });
}
