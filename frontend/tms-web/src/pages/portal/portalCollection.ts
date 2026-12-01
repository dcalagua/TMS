import { METHODS_WITH_REFERENCE, cents, parseMoney, type CashPaymentMethod } from "../../shared/api/cashOnDeliveryApi";
import type { DeliveryResult } from "../../shared/api/planningApi";
import type { PortalCashOnDelivery } from "../../shared/api/portalApi";
import { photoProblem } from "../../lib/images";
import { t } from "../../lib/i18n";

/**
 * El cobro contra entrega en la puerta (V93, ADR-041): las reglas del servidor
 * (`CodCollectionService`), comprobadas antes de encolar nada. TMS registra lo que el conductor
 * cobró; no mueve dinero.
 */

/** Solo se cobra lo que el cliente recibió. */
export const takesCollection = (result: DeliveryResult | null) => result === "DELIVERED" || result === "PARTIAL";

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
  return cod.remaining > 0 ? cod.remaining.toFixed(2) : "";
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
