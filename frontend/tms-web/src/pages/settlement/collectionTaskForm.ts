import { parseMoney } from "../../shared/api/cashOnDeliveryApi";
import {
  TASK_PAYMENT_METHODS, type CollectionDocumentType, type CollectionTask, type CollectionTaskRequest,
  type CollectionTaskStatus, type TaskPaymentMethod,
} from "../../shared/api/collectionTasksApi";
import type { LookupOption } from "../../shared/ui/components";
import type { StatusTone } from "../../theme";
import { t } from "../../lib/i18n";
import { fmtMoney } from "../../lib/locale";

/**
 * El formulario de una tarea de cobro (V98, ADR-046): sus valores tal como se escriben y las reglas
 * que se comprueban antes de enviar. El servidor manda; esto solo evita un 400 evitable.
 */
export interface CollectionTaskFormValues {
  destination: LookupOption | null;
  customerName: string;
  documentType: CollectionDocumentType;
  documentNumber: string;
  currency: string;
  amount: string;
  acceptedMethods: TaskPaymentMethod[];
  dueDate: string;
  collectFrom: string;
  notes: string;
}

export type CollectionTaskFormErrors = Partial<Record<
  "destination" | "customerName" | "documentNumber" | "currency" | "amount" | "acceptedMethods" | "dueDate", string>>;

export const TASK_STATUS_TONE: Record<CollectionTaskStatus, StatusTone> = {
  OPEN: "open",
  PARTIAL: "inProgress",
  COLLECTED: "done",
  CANCELLED: "cancelled",
};

export function initialTaskForm(task: CollectionTask | null): CollectionTaskFormValues {
  if (!task) {
    return {
      destination: null, customerName: "", documentType: "INVOICE", documentNumber: "", currency: "PEN", amount: "",
      acceptedMethods: [...TASK_PAYMENT_METHODS], dueDate: "", collectFrom: "", notes: "",
    };
  }
  return {
    destination: { id: task.destinationId, code: task.destinationCode ?? "", name: task.destinationName ?? "" },
    customerName: task.customerName,
    documentType: task.documentType,
    documentNumber: task.documentNumber,
    currency: task.currency,
    amount: task.amount.toFixed(2),
    acceptedMethods: task.acceptedMethods,
    dueDate: task.dueDate ?? "",
    collectFrom: task.collectFrom ?? "",
    notes: task.notes ?? "",
  };
}

export function validateTaskForm(values: CollectionTaskFormValues): CollectionTaskFormErrors {
  const errors: CollectionTaskFormErrors = {};
  if (!values.destination) errors.destination = t("Elige el destino donde se cobra.");
  if (values.customerName.trim() === "") errors.customerName = t("Este campo es obligatorio");
  if (values.documentNumber.trim() === "") errors.documentNumber = t("Este campo es obligatorio");
  if (!/^[A-Za-z]{3}$/.test(values.currency.trim())) errors.currency = t("Código de 3 letras (PEN, USD).");
  if (parseMoney(values.amount) === null) errors.amount = t("Escribe un importe mayor que cero, con dos decimales como mucho.");
  if (values.acceptedMethods.length === 0) errors.acceptedMethods = t("Elige al menos un medio de pago.");
  if (values.dueDate !== "" && values.collectFrom !== "" && values.dueDate < values.collectFrom) {
    errors.dueDate = t("El vencimiento no puede ser anterior a «Cobrar desde».");
  }
  return errors;
}

/** El cuerpo de `POST|PUT /collection-tasks`. Lo vacío no viaja como texto vacío. */
export function toTaskRequest(values: CollectionTaskFormValues): CollectionTaskRequest {
  return {
    destinationId: values.destination?.id ?? "",
    customerName: values.customerName.trim(),
    documentType: values.documentType,
    documentNumber: values.documentNumber.trim(),
    currency: values.currency.trim().toUpperCase(),
    amount: parseMoney(values.amount) ?? 0,
    acceptedMethods: values.acceptedMethods,
    dueDate: values.dueDate || null,
    collectFrom: values.collectFrom || null,
    notes: values.notes.trim() || null,
  };
}

/** Con signo explícito, como en «Cobranza en ruta»: una corrección negativa resta. */
export function signedMoney(value: number, currency: string): string {
  if (value === 0) return fmtMoney(0, currency);
  return `${value > 0 ? "+" : "−"}${fmtMoney(Math.abs(value), currency)}`;
}
