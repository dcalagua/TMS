import { apiRequest } from "./httpClient";
import type { Schemas } from "./schemas";

/**
 * «Proveedores GPS» (V85, adenda de ADR-007): las cuentas de telemetría de la empresa — Geotab, Wialon o
 * un webhook genérico para cualquier otro GPS — y qué dispositivo va en qué vehículo. Las credenciales
 * solo viajan hacia el servidor: ninguna respuesta las trae de vuelta.
 */

/** El enum `GpsProvider` del backend. */
export type GpsProvider = Schemas["GpsConnectionView"]["provider"];
/** El enum `GpsPollStatus` del backend: cómo terminó la última lectura. */
export type GpsPollStatus = NonNullable<Schemas["GpsConnectionView"]["lastPollStatus"]>;

/** El `GpsConnectionView` del backend, generado desde su contrato. */
export type GpsConnection = Schemas["GpsConnectionView"];

/**
 * El `GpsConnectionRequest` del backend, generado desde su contrato. `provider` llega como texto y lo valida él;
 * aquí se acota a los proveedores que publica.
 *
 * - `credentials`: Solo de ida. Geotab: database, userName, password. Wialon: token. Vacío = conservar lo guardado.
 */
export type GpsConnectionRequest = Omit<Schemas["GpsConnectionRequest"], "provider"> & {
  provider?: GpsProvider | null;
};

/** `webhookSecret`: solo para el webhook genérico, solo al crearlo o rotarlo. Nunca vuelve a mostrarse. */
export type GpsConnectionSecret = Schemas["GpsConnectionSecretView"];

export type GpsDevice = Schemas["GpsDevicesViewDevice"];

export type GpsVehicleOption = Schemas["GpsDevicesViewVehicleOption"];

/** El `GpsDevicesView` del backend. Con `ok` false, `errorKind` y `error` dicen por qué no se pudo preguntar. */
export type GpsDevices = Schemas["GpsDevicesView"];

const BASE = "/gps-connections";

export function fetchGpsConnections(companyId: string, signal?: AbortSignal): Promise<GpsConnection[]> {
  return apiRequest<GpsConnection[]>(BASE, { companyId, signal });
}

export function createGpsConnection(companyId: string, body: GpsConnectionRequest): Promise<GpsConnectionSecret> {
  return apiRequest<GpsConnectionSecret>(BASE, { method: "POST", companyId, body });
}

export function updateGpsConnection(companyId: string, id: string, body: GpsConnectionRequest): Promise<GpsConnection> {
  return apiRequest<GpsConnection>(`${BASE}/${encodeURIComponent(id)}`, { method: "PUT", companyId, body });
}

export function deleteGpsConnection(companyId: string, id: string): Promise<void> {
  return apiRequest<void>(`${BASE}/${encodeURIComponent(id)}`, { method: "DELETE", companyId });
}

export function rotateGpsWebhookSecret(companyId: string, id: string): Promise<GpsConnectionSecret> {
  return apiRequest<GpsConnectionSecret>(`${BASE}/${encodeURIComponent(id)}/rotate-secret`, { method: "POST", companyId });
}

/** «Probar conexión»: pregunta al proveedor por los dispositivos de la cuenta. No guarda nada. */
export function testGpsConnection(companyId: string, id: string): Promise<GpsDevices> {
  return apiRequest<GpsDevices>(`${BASE}/${encodeURIComponent(id)}/test`, { method: "POST", companyId });
}

export function fetchGpsDevices(companyId: string, id: string, signal?: AbortSignal): Promise<GpsDevices> {
  return apiRequest<GpsDevices>(`${BASE}/${encodeURIComponent(id)}/devices`, { companyId, signal });
}

export function saveGpsDevices(
  companyId: string, id: string,
  devices: { externalDeviceId: string; externalDeviceName: string | null; vehicleId: string | null }[],
): Promise<GpsDevices> {
  return apiRequest<GpsDevices>(`${BASE}/${encodeURIComponent(id)}/devices`, {
    method: "PUT", companyId, body: { devices } satisfies Schemas["GpsDeviceMappingRequest"],
  });
}
