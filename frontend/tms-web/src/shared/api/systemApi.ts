import { apiRequest } from "./httpClient";
import type { Schemas } from "./schemas";

/** El `SystemInfoResponse` del backend, generado desde su contrato. `commit`: null cuando la build no lo grabó. */
export type SystemInfo = Schemas["SystemInfoResponse"];

/** Endpoint público de identificación del backend — la comprobación de alcance de la API. */
export function fetchSystemInfo(signal?: AbortSignal): Promise<SystemInfo> {
  return apiRequest<SystemInfo>("/system/info", { signal });
}
