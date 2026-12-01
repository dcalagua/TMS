import type {
  ColumnMapping, ImportTransform, MappingConfidence, MappingIssue, MappingSource, PreviewRow, RowIssue, RowStatus,
  SmartImportTarget, TargetField,
} from "../../../shared/api/smartImportApi";
import { t } from "../../../lib/i18n";

/**
 * Lo puro de «Importación inteligente»: etiquetas en español, qué transformación cabe en qué campo,
 * cómo se dice cada problema, y cómo se arman los lotes. Sin React, para poder probarlo solo.
 */

export interface TargetOption {
  value: SmartImportTarget;
  label: string;
  description: string;
  /** El permiso de gestión del maestro: el mismo que crear uno a mano. */
  permission: string;
  /** Cómo se llama una fila, para «Importar 12 clientes». */
  one: string;
  many: string;
}

export const TARGETS: TargetOption[] = [
  { value: "CUSTOMERS", label: "Clientes (puntos de entrega)", one: "cliente", many: "clientes",
    description: "Locales de sus clientes: se crean como ubicaciones de tipo Cliente con uso Destino.",
    permission: "masterdata.location:manage" },
  { value: "LOCATIONS", label: "Ubicaciones", one: "ubicación", many: "ubicaciones",
    description: "Almacenes, CDs, plantas, tiendas: cualquier lugar, con su tipo y su uso.",
    permission: "masterdata.location:manage" },
  { value: "VEHICLES", label: "Vehículos", one: "vehículo", many: "vehículos",
    description: "Flota con patente/placa, tipo de vehículo y capacidad en kg y m³.",
    permission: "fleet.vehicle:manage" },
  { value: "DRIVERS", label: "Conductores", one: "conductor", many: "conductores",
    description: "Nombre, documento, teléfono y licencia de cada conductor.",
    permission: "fleet.driver:manage" },
  { value: "ORDERS", label: "Pedidos", one: "fila de pedido", many: "filas de pedido",
    description: "Pedidos con origen, destino, fecha, ventana y líneas, por la importación de pedidos.",
    permission: "orders.order:manage" },
];

export function targetOption(target: SmartImportTarget): TargetOption {
  return TARGETS.find((option) => option.value === target) ?? TARGETS[0];
}

/** El nombre de cada campo de TMS, tal como lo lee una persona. */
export const FIELD_LABELS: Record<string, string> = {
  code: "Código",
  name: "Nombre",
  type: "Tipo de ubicación",
  roles: "Uso (origen / destino)",
  address: "Dirección",
  addressReference: "Referencia",
  district: "Distrito / comuna",
  province: "Provincia / ciudad",
  department: "Departamento / región",
  country: "País",
  latitude: "Latitud",
  longitude: "Longitud",
  zoneCode: "Código de zona",
  serviceTimeMinutes: "Tiempo de servicio (min)",
  windowStart: "Ventana desde",
  windowEnd: "Ventana hasta",
  contactName: "Contacto",
  contactPhone: "Teléfono de contacto",
  contactEmail: "Correo de contacto",
  deliveryInstructions: "Indicaciones de entrega",
  externalReference: "Referencia externa",
  licensePlate: "Patente / placa",
  vehicleTypeCode: "Código de tipo de vehículo",
  carrierCode: "Código de transportista",
  maxWeightOverrideKg: "Capacidad (kg)",
  maxVolumeOverrideM3: "Capacidad (m³)",
  maxPalletsOverride: "Capacidad (pallets)",
  availabilityStatus: "Disponibilidad",
  firstName: "Nombres",
  lastName: "Apellidos",
  documentType: "Tipo de documento",
  documentNumber: "Número de documento",
  phone: "Teléfono",
  licenseNumber: "Número de licencia",
  licenseCategory: "Categoría de licencia",
  licenseExpiresOn: "Vencimiento de licencia",
  originCode: "Código de origen",
  destinationCode: "Código de destino",
  customerName: "Cliente",
  customerReference: "Referencia del cliente (OC)",
  serviceDate: "Fecha de servicio",
  priority: "Prioridad",
  declaredWeightKg: "Peso declarado (kg)",
  declaredVolumeM3: "Volumen declarado (m³)",
  declaredPallets: "Pallets declarados",
  materialCode: "Código de material",
  materialDescription: "Descripción del material",
  quantity: "Cantidad",
  uom: "Unidad de medida",
  unitWeightKg: "Peso unitario (kg)",
  unitVolumeM3: "Volumen unitario (m³)",
  palletQuantity: "Pallets de la línea",
};

export function fieldLabel(key: string | null | undefined, target?: SmartImportTarget): string {
  if (!key) return t("Fila");
  if (key === "externalReference" && target === "ORDERS") return t("Número de pedido");
  return t(FIELD_LABELS[key] ?? key);
}

export const TRANSFORM_LABELS: Record<ImportTransform, string> = {
  NONE: "Tal cual",
  UPPERCASE: "A mayúsculas",
  TITLE_CASE: "Nombre propio",
  DISTRICT: "Normalizar distrito",
  RANGE_START: "Inicio de la ventana («08:00-12:00»)",
  RANGE_END: "Fin de la ventana («08:00-12:00»)",
  SPLIT_FIRST_NAME: "Nombres (de nombre completo)",
  SPLIT_LAST_NAME: "Apellidos (de nombre completo)",
  LATLNG_LAT: "Latitud de «lat, lng»",
  LATLNG_LNG: "Longitud de «lat, lng»",
  DIGITS: "Solo dígitos",
  TONNES_TO_KG: "Toneladas → kg",
  GRAMS_TO_KG: "Gramos → kg",
  LITRES_TO_M3: "Litros → m³",
  CM3_TO_M3: "cm³ → m³",
  HOURS_TO_MINUTES: "Horas → minutos",
  SECONDS_TO_MINUTES: "Segundos → minutos",
};

const TEXTUAL = new Set(["TEXT", "CODE", "ENUM", "ENUM_LIST", "EMAIL", "PHONE"]);
const NUMERIC = new Set(["DECIMAL", "INTEGER"]);
const UNIT_OF: Partial<Record<ImportTransform, string>> = {
  TONNES_TO_KG: "KG", GRAMS_TO_KG: "KG", LITRES_TO_M3: "M3", CM3_TO_M3: "M3",
  HOURS_TO_MINUTES: "MIN", SECONDS_TO_MINUTES: "MIN",
};

/** Las transformaciones que caben en un campo — la misma regla que `ImportTransform.appliesTo`. */
export function transformsFor(field: TargetField): ImportTransform[] {
  return (Object.keys(TRANSFORM_LABELS) as ImportTransform[]).filter((transform) => {
    switch (transform) {
      case "NONE": return true;
      case "UPPERCASE": case "TITLE_CASE": return TEXTUAL.has(field.kind);
      case "DISTRICT": return field.kind === "TEXT";
      case "RANGE_START": case "RANGE_END": return field.kind === "TIME";
      case "SPLIT_FIRST_NAME": case "SPLIT_LAST_NAME": return field.kind === "TEXT";
      case "LATLNG_LAT": return field.kind === "LATITUDE";
      case "LATLNG_LNG": return field.kind === "LONGITUDE";
      case "DIGITS": return field.kind === "PHONE" || field.kind === "CODE" || field.kind === "TEXT";
      default: return NUMERIC.has(field.kind) && UNIT_OF[transform] === field.unit;
    }
  });
}

export const CONFIDENCE_LABEL: Record<MappingConfidence, string> = { HIGH: "Alta", MEDIUM: "Media", LOW: "Baja" };
export const CONFIDENCE_COLOR: Record<MappingConfidence, "success" | "warning" | "error"> = {
  HIGH: "success", MEDIUM: "warning", LOW: "error",
};
export const SOURCE_LABEL: Record<MappingSource, string> = { AI: "IA", PRESET: "Preset", MANUAL: "Manual" };

export const STATUS_LABEL: Record<RowStatus, string> = {
  VALID: "Válida", WARNING: "Advertencia", ERROR: "Error", DUPLICATE: "Ya existe",
};
export const STATUS_COLOR: Record<RowStatus, "success" | "warning" | "error" | "default"> = {
  VALID: "success", WARNING: "warning", ERROR: "error", DUPLICATE: "default",
};

/** Por qué la IA no propuso el mapeo, según `aiStatus`. `null` cuando sí lo propuso. */
export function aiStatusMessage(status: string): string | null {
  switch (status) {
    case "GENERATED": return null;
    case "NOT_REQUESTED": return t("Mapeo sin IA: se usó el preset y lo que usted eligió.");
    case "NOT_PERMITTED": return t("Su usuario no tiene la asistencia IA; el mapeo lo propuso el preset.");
    case "INSTALLATION_DISABLED":
    case "NOT_CONFIGURED": return t("La asistencia IA no está activada en esta instalación; el mapeo lo propuso el preset.");
    case "COMPANY_DISABLED": return t("La asistencia IA está desactivada para esta empresa; el mapeo lo propuso el preset.");
    case "BUDGET_EXHAUSTED": return t("Se agotó el cupo diario de IA; el mapeo lo propuso el preset.");
    case "REFUSED": return t("El modelo no quiso proponer el mapeo; se usó el preset.");
    default: return t("La IA no respondió a tiempo o con un formato válido; se usó el preset.");
  }
}

/** Un problema de fila en español, con el nombre del campo. */
export function issueMessage(issue: RowIssue, target?: SmartImportTarget): string {
  const field = fieldLabel(issue.field, target);
  const detail = issue.message ?? "";
  switch (issue.code) {
    case "REQUIRED": return t("{{field}}: falta el dato.", { field });
    case "TOO_LONG": return t("{{field}}: el texto es demasiado largo.", { field });
    case "INVALID_NUMBER": return t("{{field}}: no es un número ({{detail}}).", { field, detail });
    case "NEGATIVE": return t("{{field}}: no puede ser negativo.", { field });
    case "ROUNDED": return t("{{field}}: se redondeó ({{detail}}).", { field, detail });
    case "AMBIGUOUS_NUMBER": return t("{{field}}: separador ambiguo, se leyó {{detail}}. Verifique.", { field, detail });
    case "INVALID_COORDINATES": return t("{{field}}: coordenada ilegible ({{detail}}).", { field, detail });
    case "OUT_OF_RANGE": return t("{{field}}: fuera de rango ({{detail}}).", { field, detail });
    case "ZERO_COORDINATE": return t("{{field}}: la coordenada es 0, probablemente vacía.", { field });
    case "COORDINATES_INCOMPLETE": return t("Latitud y longitud van juntas.");
    case "INVALID_TIME": return t("{{field}}: hora ilegible ({{detail}}).", { field, detail });
    case "INVALID_RANGE": return t("{{field}}: ventana ilegible ({{detail}}); se espera «08:00-12:00».", { field, detail });
    case "INVALID_DATE": return t("{{field}}: fecha ilegible ({{detail}}); se espera día/mes/año.", { field, detail });
    case "INVALID_PHONE": return t("{{field}}: teléfono con caracteres no válidos.", { field });
    case "INVALID_EMAIL": return t("{{field}}: no es un correo válido.", { field });
    case "INVALID_VALUE": return t("{{field}}: valor no reconocido ({{detail}}).", { field, detail });
    case "WINDOW_ORDER": return t("La ventana termina antes de empezar ({{detail}}).", { detail });
    case "WINDOW_INCOMPLETE": return t("La ventana tiene inicio o fin, no ambos.");
    case "UNKNOWN_REFERENCE": return t("{{field}}: «{{detail}}» no existe en sus maestros.", { field, detail });
    case "DUPLICATE_IN_FILE": return t("{{field}}: repetido en el archivo ({{detail}}).", { field, detail: rowRef(detail) });
    case "EXISTS": return t("Ya existe en TMS como {{detail}}: se omitirá.", { detail });
    case "POSSIBLE_DUPLICATE": return t("Mismo nombre y dirección que {{detail}}: ¿es el mismo lugar?", { detail });
    case "POSSIBLE_DUPLICATE_IN_FILE": return t("Mismo nombre y dirección que otra fila ({{detail}}).", { detail: rowRef(detail) });
    case "AUTO_CODE": return t("Sin código en el archivo: se usará {{detail}}.", { detail });
    case "LICENSE_EXPIRED": return t("La licencia ya venció ({{detail}}).", { detail });
    case "ORDER_HAS_ERRORS": return t("Otra línea del pedido {{detail}} tiene errores.", { detail });
    case "MASTER_RULE": return t("{{field}}: {{detail}}", { field, detail });
    case "NOT_SAVED": return t("No se pudo guardar ({{detail}}).", { detail });
    default: return detail ? `${field}: ${detail}` : field;
  }
}

function rowRef(detail: string): string {
  return detail.startsWith("row ") ? t("fila {{n}}", { n: detail.slice(4) }) : detail;
}

/** Un problema del mapeo en español. */
export function mappingIssueMessage(issue: MappingIssue, target?: SmartImportTarget): string {
  const field = issue.field ? issue.field.split(",").map((key) => fieldLabel(key, target)).join(", ") : "";
  const column = issue.column ?? "";
  switch (issue.code) {
    case "REQUIRED_FIELD_UNMAPPED": return t("«{{field}}» es obligatorio: elija una columna o un valor fijo.", { field });
    case "UNKNOWN_FIELD": return t("Se ignoró un campo que no existe en TMS.");
    case "UNKNOWN_COLUMN": return t("La columna «{{column}}» no está en el archivo.", { column });
    case "DUPLICATE_FIELD": return t("«{{field}}» estaba asignado dos veces; se dejó el primero.", { field });
    case "TRANSFORM_NOT_ALLOWED": return t("La transformación elegida no sirve para «{{field}}».", { field });
    case "INVALID_CONSTANT": return t("El valor fijo de «{{field}}» no es válido.", { field });
    case "PAIR_INCOMPLETE": return t("«{{field}}» falta: va junto con su pareja.", { field });
    case "COLUMN_REUSED": return t("La columna «{{column}}» alimenta varios campos: {{field}}.", { column, field });
    case "AUTO_CODE": return t("El archivo no trae código: TMS generará uno por fila (estable para este archivo).");
    case "CODE_FROM_PLATE": return t("Sin código: se usará la patente como código del vehículo.");
    case "CODE_FROM_DOCUMENT": return t("Sin código: se usará el número de documento como código del conductor.");
    case "ONE_ORDER_PER_ROW": return t("Sin número de pedido: cada fila será un pedido.");
    case "AI_LINE_DROPPED": return t("Se descartó una propuesta de la IA para «{{field}}» que no era válida.", { field });
    default: return issue.message;
  }
}

/** Lo que se marca por defecto para importar: lo válido y lo que solo tiene advertencias. */
export function selectableByDefault(row: PreviewRow): boolean {
  return row.status === "VALID" || row.status === "WARNING";
}

export function canSelect(row: PreviewRow): boolean {
  return row.status !== "ERROR" && row.status !== "DUPLICATE";
}

/** Los campos que la tabla de vista previa muestra como columnas, según el maestro. */
export function previewColumns(target: SmartImportTarget): string[] {
  switch (target) {
    case "VEHICLES": return ["code", "licensePlate", "vehicleTypeCode", "maxWeightOverrideKg", "maxVolumeOverrideM3"];
    case "DRIVERS": return ["code", "firstName", "lastName", "documentNumber", "licenseNumber"];
    case "ORDERS": return ["externalReference", "destinationCode", "serviceDate", "materialCode", "quantity"];
    default: return ["code", "name", "address", "district", "windowStart"];
  }
}

export function chunk<T>(items: T[], size: number): T[][] {
  const batches: T[][] = [];
  for (let index = 0; index < items.length; index += size) batches.push(items.slice(index, index + size));
  return batches;
}

/** Cambia una línea del mapeo; una edición de la persona pasa a ser «Manual». */
export function updateMapping(
  mapping: ColumnMapping[], field: string, change: Partial<ColumnMapping>,
): ColumnMapping[] {
  const existing = mapping.find((line) => line.field === field);
  const base: ColumnMapping = existing ?? {
    field, column: null, transform: "NONE", constant: null, confidence: null, source: "MANUAL", reason: null,
  };
  const next: ColumnMapping = { ...base, ...change, source: "MANUAL", confidence: null, reason: null };
  if (change.column !== undefined && change.transform === undefined && next.transform !== "NONE"
      && existing?.column !== change.column) {
    next.transform = "NONE";
  }
  const others = mapping.filter((line) => line.field !== field);
  return next.column === null && (next.constant === null || next.constant === "") ? others : [...others, next];
}

/** El mapeo en el orden de los campos, para comparar si la persona lo cambió. */
export function mappingKey(mapping: ColumnMapping[]): string {
  return [...mapping].sort((a, b) => a.field.localeCompare(b.field))
    .map((line) => `${line.field}|${line.column ?? ""}|${line.transform}|${line.constant ?? ""}`).join("\n");
}
