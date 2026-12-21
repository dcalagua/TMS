import { apiDownload, apiUpload, type DownloadedFile } from "./httpClient";
import type { Schemas } from "./schemas";

/**
 * Cliente genérico de todos los endpoints de importación masiva de maestros (Ubicaciones,
 * Transportistas, Tipos de vehículo, Vehículos — la importación de pedidos, en `ordersApi.ts`,
 * es anterior a esto y conserva su propia forma `OrderImportReport`, que estas replican).
 *
 * Todo endpoint de importación comparte la misma forma de tres llamadas: `GET {base}/template`,
 * `POST {base}/preview` (no escribe nada) y `POST {base}` (aplica). `basePath` es lo único que
 * cambia entre entidades, p. ej. `/masterdata/locations/import` o `/fleet/carriers/import`.
 */

/** El enum `ImportFormat` del backend, tal como lo publica su contrato. */
export type ImportFormat = Schemas["ImportReportLocationImportPreview"]["format"];

/** `ImportOutcome` del backend: qué decidió la importación sobre una fila. */
export type ImportOutcome = Schemas["LocationImportPreview"]["outcome"];

/** `ImportIssue` del backend, generado desde su contrato: un motivo por el que una fila no se puede aceptar. */
export type ImportIssue = Schemas["ImportIssue"];

/**
 * El `ImportReport<T>` del backend. El contrato publica una copia por entidad con el mismo sobre; aquí se toma
 * una y se deja `items` genérico (p. ej. `LocationImportPreview[]`). Una sola forma para la previsualización y
 * para el resultado aplicado, de modo que la tabla que aprueba un operador y la confirmación que recibe sean el
 * mismo render — `applied` es lo único que cambia.
 *
 * Un fichero con problemas vuelve como HTTP 200 con `applied: false` y sin haber escrito nada,
 * así que hay que ramificar por `applied` y no por que la petición haya ido bien.
 */
export type ImportReport<T> = Omit<Schemas["ImportReportLocationImportPreview"], "items"> & { items: T[] };

export function downloadImportTemplate(
  basePath: string,
  companyId: string,
  format: ImportFormat,
  signal?: AbortSignal,
): Promise<DownloadedFile> {
  return apiDownload(`${basePath}/template`, { companyId, query: { format }, signal });
}

function importForm(file: File): FormData {
  const form = new FormData();
  form.append("file", file);
  return form;
}

/** Valida el fichero e informa de qué haría aplicarlo. No escribe nada. */
export function previewImport<T>(
  basePath: string,
  companyId: string,
  file: File,
  signal?: AbortSignal,
): Promise<ImportReport<T>> {
  return apiUpload<ImportReport<T>>(`${basePath}/preview`, { companyId, formData: importForm(file), signal });
}

/** Aplica el fichero en una transacción, o no escribe absolutamente nada si alguna fila tiene problemas. */
export function applyImport<T>(basePath: string, companyId: string, file: File): Promise<ImportReport<T>> {
  return apiUpload<ImportReport<T>>(basePath, { companyId, formData: importForm(file) });
}
