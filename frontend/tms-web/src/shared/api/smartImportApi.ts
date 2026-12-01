import { apiRequest, apiUpload } from "./httpClient";

/**
 * «Importación inteligente» (ADR-035, adenda del importador): leer una exportación de Drivin (o de
 * cualquier otro sistema), proponer el mapeo de columnas, previsualizar cada fila y confirmar.
 *
 * La IA solo ve los encabezados y hasta cinco ejemplos enmascarados por columna; el backend valida el
 * mapeo contra el esquema del maestro y escribe con los servicios de siempre de cada módulo.
 */

const BASE = "/intelligence/import";

export type SmartImportTarget = "LOCATIONS" | "CUSTOMERS" | "VEHICLES" | "DRIVERS" | "ORDERS";
export type ImportPreset = "AUTO" | "DRIVIN";
export type FieldKind =
  | "TEXT" | "CODE" | "INTEGER" | "DECIMAL" | "TIME" | "DATE" | "LATITUDE" | "LONGITUDE" | "PHONE" | "EMAIL"
  | "ENUM" | "ENUM_LIST";
export type ImportTransform =
  | "NONE" | "UPPERCASE" | "TITLE_CASE" | "DISTRICT" | "RANGE_START" | "RANGE_END" | "SPLIT_FIRST_NAME"
  | "SPLIT_LAST_NAME" | "LATLNG_LAT" | "LATLNG_LNG" | "DIGITS" | "TONNES_TO_KG" | "GRAMS_TO_KG" | "LITRES_TO_M3"
  | "CM3_TO_M3" | "HOURS_TO_MINUTES" | "SECONDS_TO_MINUTES";
export type MappingConfidence = "HIGH" | "MEDIUM" | "LOW";
export type MappingSource = "AI" | "PRESET" | "MANUAL";
export type IssueSeverity = "ERROR" | "WARNING" | "INFO";
export type RowStatus = "VALID" | "WARNING" | "ERROR" | "DUPLICATE";

export interface TargetField {
  key: string;
  kind: FieldKind;
  required: boolean;
  maxLength: number;
  unit: "KG" | "M3" | "MIN" | null;
  allowedValues: string[];
  generated: boolean;
  hint: string;
}

export interface ColumnMapping {
  field: string;
  column: string | null;
  transform: ImportTransform;
  constant: string | null;
  confidence: MappingConfidence | null;
  source: MappingSource;
  reason: string | null;
}

export interface MappingIssue {
  field: string | null;
  column: string | null;
  severity: IssueSeverity;
  code: string;
  message: string;
}

export interface ColumnProfile {
  column: string;
  shape: string;
  filled: number;
  distinct: number;
  /** Lo que la IA puede ver de la columna: ejemplos enmascarados. */
  samples: string[];
}

export interface RowIssue {
  field: string | null;
  severity: IssueSeverity;
  code: string;
  message: string | null;
}

export interface PreviewRow {
  rowNumber: number;
  status: RowStatus;
  values: Record<string, string>;
  issues: RowIssue[];
  duplicate: { kind: string; existingCode: string | null; existingName: string | null } | null;
  geocode: { plan: "HAS_COORDINATES" | "WILL_GEOCODE" | "NO_ADDRESS" | "GEOCODER_OFF"; query: string | null } | null;
}

export interface SmartImportAnalysis {
  target: SmartImportTarget;
  preset: ImportPreset;
  fileName: string;
  fileHash: string;
  rowCount: number;
  headers: string[];
  columns: ColumnProfile[];
  /** Hasta tres valores por columna, tal cual: datos de la persona que solo se le muestran a ella. */
  examples: Record<string, string[]>;
  fields: TargetField[];
  mapping: ColumnMapping[];
  mappingIssues: MappingIssue[];
  unusedColumns: string[];
  mappingBlocking: boolean;
  mappingSource: MappingSource;
  aiStatus: string;
  aiModel: string | null;
  aiNotes: string[];
  summary: { total: number; valid: number; warnings: number; errors: number; duplicates: number };
  geocoding: {
    provider: string; available: boolean; withCoordinates: number; toGeocode: number; withoutAddress: number;
  } | null;
  duplicateCheckComplete: boolean;
  rows: PreviewRow[];
}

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

export type CommitOutcome = "CREATED" | "SKIPPED_DUPLICATE" | "FAILED";

export interface CommitRowResult {
  rowNumber: number;
  outcome: CommitOutcome;
  code: string | null;
  id: string | null;
  reference: string | null;
  issues: RowIssue[];
}

export interface SmartImportCommitReport {
  target: SmartImportTarget;
  received: number;
  created: number;
  skipped: number;
  failed: number;
  withoutCoordinates: number;
  rows: CommitRowResult[];
}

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
