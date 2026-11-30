import { apiRequest } from "./httpClient";

/**
 * «Proveedores GPS» (V85, adenda de ADR-007): las cuentas de telemetría de la empresa — Geotab, Wialon o
 * un webhook genérico para cualquier otro GPS — y qué dispositivo va en qué vehículo. Las credenciales
 * solo viajan hacia el servidor: ninguna respuesta las trae de vuelta.
 */

export type GpsProvider = "GEOTAB" | "WIALON" | "GENERIC_WEBHOOK";
export type GpsPollStatus = "OK" | "FAILED" | "AUTH_FAILED" | "RATE_LIMITED" | "SKIPPED_SUSPENDED" | "CIRCUIT_OPEN";

export interface GpsConnection {
  id: string;
  provider: GpsProvider;
  displayName: string;
  enabled: boolean;
  sourceSlug: string;
  endpointUrl: string | null;
  accountLabel: string | null;
  credentialConfigured: boolean;
  credentialHint: string | null;
  credentialUpdatedAt: string | null;
  fieldMapping: Record<string, string> | null;
  pollIntervalSeconds: number;
  polled: boolean;
  pollingEnabled: boolean;
  webhookPath: string | null;
  lastPollAt: string | null;
  lastPollStatus: GpsPollStatus | null;
  lastPollError: string | null;
  lastPollPositions: number | null;
  consecutiveFailures: number;
  circuitOpenUntil: string | null;
  nextPollAt: string | null;
  lastReceivedAt: string | null;
  mappedDevices: number;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface GpsConnectionRequest {
  provider?: GpsProvider;
  displayName: string;
  enabled?: boolean;
  sourceSlug?: string | null;
  endpointUrl?: string | null;
  accountLabel?: string | null;
  pollIntervalSeconds?: number;
  fieldMapping?: Record<string, string> | null;
  /** Solo de ida. Geotab: database, userName, password. Wialon: token. Vacío = conservar lo guardado. */
  credentials?: Record<string, string>;
}

export interface GpsConnectionSecret {
  connection: GpsConnection;
  /** Solo para el webhook genérico, solo al crearlo o rotarlo. Nunca vuelve a mostrarse. */
  webhookSecret: string | null;
  notice: string | null;
}

export interface GpsDevice {
  externalDeviceId: string;
  name: string | null;
  licensePlate: string | null;
  vehicleId: string | null;
  suggestedVehicleId: string | null;
  seenByProvider: boolean;
}

export interface GpsVehicleOption {
  id: string;
  code: string;
  licensePlate: string;
}

export interface GpsDevices {
  ok: boolean;
  errorKind: "AUTH" | "RATE_LIMITED" | "UNAVAILABLE" | null;
  error: string | null;
  devices: GpsDevice[];
  vehicles: GpsVehicleOption[];
}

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
    method: "PUT", companyId, body: { devices },
  });
}
