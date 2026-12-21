import { apiRequest, apiUpload } from "./httpClient";
import type { Schemas } from "./schemas";

/**
 * «Importación inteligente» (ADR-035, adenda del importador): leer una exportación de Drivin (o de
 * cualquier otro sistema), proponer el mapeo de columnas, previsualizar cada fila y confirmar.
 *
 * La IA solo ve los encabezados y hasta cinco ejemplos enmascarados por columna; el backend valida el
 * mapeo contra el esquema del maestro y escribe con los servicios de siempre de cada módulo.
 */

const BASE = "/intelligence/import";

export type SmartImportTarget = SmartImportAnalysis["target"];
export type ImportPreset = SmartImportAnalysis["preset"];
export type FieldKind = TargetField["kind"];
export type ImportTransform = ColumnMapping["transform"];
export type MappingConfidence = NonNullable<ColumnMapping["confidence"]>;
export type MappingSource = ColumnMapping["source"];
export type IssueSeverity = RowIssue["severity"];
export type RowStatus = PreviewRow["status"];

export type TargetField = Schemas["TargetField"];

export type ColumnMapping = Schemas["ColumnMapping"];

export type MappingIssue = Schemas["MappingIssue"];

/** `samples`: lo que la IA puede ver de la columna, ejemplos enmascarados. */
export type ColumnProfile = Schemas["ColumnProfile"];

export type RowIssue = Schemas["RowIssue"];

export type PreviewRow = Schemas["PreviewRow"];

/** `examples`: hasta tres valores por columna, tal cual (datos de la persona que solo se le muestran a ella). */
export type SmartImportAnalysis = Schemas["SmartImportAnalysis"];

export interface CommitRow {
  rowNumber: number;
  values: Record<string, string>;
}

export interface SmartImportCommitRequest {
  target: SmartImportTarget;
  fileHash: string;
  preset: ImportPreset;
  rows: CommitRow[];
}

export type CommitOutcome = CommitRowResult["outcome"];

export type CommitRowResult = Schemas["SmartImportCommitReportRowResult"];

export type SmartImportCommitReport = Schemas["SmartImportCommitReport"];

/** Lo máximo que el backend acepta por lote de confirmación. */
export const COMMIT_BATCH_MAX = 200;

export interface AnalyzeOptions {
  target: SmartImportTarget;
  preset: ImportPreset;
  useAi: boolean;
  /** El mapeo editado por la persona: con él no se vuelve a preguntar a la IA. */
  mapping?: ColumnMapping[];
  signal?: AbortSignal;
}

export function analyzeImport(companyId: string, file: File, options: AnalyzeOptions): Promise<SmartImportAnalysis> {
  const form = new FormData();
  form.append("file", file);
  form.append("target", options.target);
  form.append("preset", options.preset);
  form.append("useAi", String(options.useAi));
  if (options.mapping) {
    form.append("mapping", JSON.stringify(options.mapping.map(({ field, column, transform, constant, confidence, source, reason }) =>
      ({ field, column, transform, constant, confidence, source, reason }))));
  }
  return apiUpload<SmartImportAnalysis>(`${BASE}/analyze`, { companyId, formData: form, signal: options.signal });
}

/** Vuelve a comprobar filas corregidas en la vista previa. No escribe nada. */
export function validateImportRows(companyId: string, request: SmartImportCommitRequest): Promise<PreviewRow[]> {
  return apiRequest<PreviewRow[]>(`${BASE}/validate`, { method: "POST", companyId, body: request });
}

/** Escribe un lote de filas confirmadas con los servicios de cada maestro. */
export function commitImportBatch(companyId: string, request: SmartImportCommitRequest): Promise<SmartImportCommitReport> {
  return apiRequest<SmartImportCommitReport>(`${BASE}/commit`, { method: "POST", companyId, body: request });
}
