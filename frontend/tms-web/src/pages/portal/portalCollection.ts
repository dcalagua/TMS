import { METHODS_WITH_REFERENCE, cents, parseMoney, type CashPaymentMethod } from "../../shared/api/cashOnDeliveryApi";
import type { DeliveryResult } from "../../shared/api/planningApi";
import type { PortalCashOnDelivery, PortalCollectionTask } from "../../shared/api/portalApi";
import { photoProblem } from "../../lib/images";
import { subtractMoney, toDecimalInput } from "../../lib/decimal";
import { t } from "../../lib/i18n";
import { formatMoney } from "../../lib/locale";

/**
 * El cobro contra entrega en la puerta (V93, ADR-041): las reglas del servidor
 * (`CodCollectionService`), comprobadas antes de encolar nada. TMS registra lo que el conductor
 * cobró; no mueve dinero.
 */

/**
 * Solo se cobra lo que el cliente recibió; y, si la empresa lo permite (V98,
 * `collectOnFailedDelivery`), también tras una entrega fallida —el cliente paga aunque la mercadería
 * no se quedó—. Rechazado y no intentado nunca llevan cobro.
 */
export function takesCollection(result: DeliveryResult | null,
  cod?: Pick<PortalCashOnDelivery, "collectOnFailedDelivery"> | null): boolean {
  if (result === "DELIVERED" || result === "PARTIAL") return true;
  return result === "FAILED" && cod?.collectOnFailedDelivery === true;
}

export const takesReference = (method: CashPaymentMethod | null) => method !== null && METHODS_WITH_REFERENCE.includes(method);

export interface CollectionFormValues {
  method: CashPaymentMethod | null;
  amount: string;
  reference: string;
  voucher: Blob | null;
}

export type CollectionErrors = Partial<Record<"method" | "amount" | "voucher", string>>;

/** El importe inicial: lo que falta, con dos decimales y punto. */
export function initialAmount(cod: PortalCashOnDelivery): string {
  return cod.remaining > 0 ? toDecimalInput(cod.remaining) : "";
}

/** El primer método aceptado, para que el caso más común sea un toque. */
export function initialMethod(cod: PortalCashOnDelivery): CashPaymentMethod | null {
  return cod.acceptedMethods[0] ?? null;
}

export function validateCollection(values: CollectionFormValues, cod: PortalCashOnDelivery): CollectionErrors {
  const errors: CollectionErrors = {};
  if (values.method === null) errors.method = t("Elige cómo pagó el cliente.");
  else if (!cod.acceptedMethods.includes(values.method)) errors.method = t("Este pedido no acepta ese medio de pago.");
  const amount = parseMoney(values.amount);
  if (amount === null) {
    errors.amount = t("Escribe un importe mayor que cero, con dos decimales como mucho.");
  } else if (cents(cod.paid + cod.onCredit + amount) > cents(cod.amount)) {
    errors.amount = t("No se puede cobrar más de lo que pide el pedido. El vuelto no es un cobro.");
  }
  if (values.voucher) {
    const problem = photoProblem(values.voucher);
    if (problem === "type") errors.voucher = t("La foto del voucher debe ser JPEG, PNG o WebP.");
    if (problem === "size") errors.voucher = t("La foto del voucher pesa más de 6 MB. Vuelve a tomarla.");
  }
  return errors;
}

// --- V98: tareas de cobro sin entrega -------------------------------------------------------

/** Una tarea se cobra mientras quede saldo y no esté anulada ni cobrada. */
export function taskCollectable(task: Pick<PortalCollectionTask, "status" | "remaining">): boolean {
  return (task.status === "OPEN" || task.status === "PARTIAL") && task.remaining > 0;
}

/**
 * Una tarea vista como el cobro de un pedido, para reutilizar el paso «Cobro» y sus reglas: lo ya
 * cobrado es `amount − remaining`, sin crédito (una deuda anterior no se fía).
 */
export function taskAsCashOnDelivery(task: PortalCollectionTask): PortalCashOnDelivery {
  return {
    currency: task.currency,
    amount: task.amount,
    acceptedMethods: task.acceptedMethods.filter((method) => method !== "CREDIT"),
    paid: Math.max(0, subtractMoney(task.amount, task.remaining)),
    onCredit: 0,
    remaining: task.remaining,
    collections: task.collections,
  };
}

/** Las reglas del cobro de una tarea: las del pedido, con el tope en lo que falta del documento. */
export function validateTaskCollection(values: CollectionFormValues, task: PortalCollectionTask): CollectionErrors {
  const errors = validateCollection(values, taskAsCashOnDelivery(task));
  if (errors.method && values.method !== null) errors.method = t("Este documento no acepta ese medio de pago.");
  const amount = parseMoney(values.amount);
  if (amount !== null && cents(amount) > cents(task.remaining)) {
    errors.amount = t("No se puede cobrar más de lo que falta del documento ({{remaining}}).",
      { remaining: formatMoney(task.remaining, task.currency) });
  }
  return errors;
}
