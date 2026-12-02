import { useQuery } from "@tanstack/react-query";
import {
  REOPENABLE_ORDER_STATUSES, type OrderAttempts, type OrderStatus, type RescheduleReasonCode,
} from "../../shared/api/ordersApi";
import type { TripStatus } from "../../shared/api/planningApi";
import { RESCHEDULE_NOTE_MAX, fetchRedeliveryMode, type RedeliveryMode } from "../../shared/api/rescheduleApi";
import { t } from "../../lib/i18n";
import { toIsoDate, today } from "../../lib/locale";

/**
 * Las reglas de pantalla de «Reprogramar», «Reeditar» y «Reabrir». Solo deciden si vale la pena
 * dibujar un botón: el backend vuelve a juzgar cada acción y la rechaza con un 409 que se muestra.
 */

/** Estados desde los que un pedido se puede reprogramar (si su viaje aún no salió). */
export const RESCHEDULABLE_ORDER_STATUSES: OrderStatus[] = ["NOT_READY", "READY_FOR_PLANNING", "PLANNED"];

export function canReschedule(status: OrderStatus): boolean {
  return RESCHEDULABLE_ORDER_STATUSES.includes(status);
}

/** Estados de viaje que todavía no salieron: sus pedidos se pueden reprogramar. */
export const TRIP_STATUSES_ALLOWING_RESCHEDULE: TripStatus[] = ["DRAFT", "CONFIRMED", "READY_FOR_DISPATCH"];

/** Un viaje ya comprometido (confirmado o listo): sacarle un pedido avisa al almacén. */
export function isCommittedTrip(status: TripStatus): boolean {
  return status === "CONFIRMED" || status === "READY_FOR_DISPATCH";
}

/**
 * Qué ofrecer a un pedido que volvió corto. Con una reedición viva ya no se ofrece nada: el
 * pendiente viaja en ella. En modo `REDELIVERY_ORDER` «Reeditar» sustituye a «Reabrir»; en `REOPEN`
 * conviven, «Reabrir» primero.
 */
export function shortfallActions(
  status: OrderStatus,
  attempts: Pick<OrderAttempts, "redeliveredBy"> | null | undefined,
  mode: RedeliveryMode | undefined,
): { reopen: boolean; redeliver: boolean } {
  if (!REOPENABLE_ORDER_STATUSES.includes(status) || attempts?.redeliveredBy) {
    return { reopen: false, redeliver: false };
  }
  return { reopen: mode !== "REDELIVERY_ORDER", redeliver: true };
}

/** Mañana, en `YYYY-MM-DD`: la fecha propuesta al reprogramar. */
export function tomorrowIso(now: Date = new Date()): string {
  const next = new Date(now);
  next.setDate(next.getDate() + 1);
  return toIsoDate(next);
}

/** El modo de reedición de la empresa (`orders.order:read`). Sin respuesta, se asume `REOPEN`. */
export function useRedeliveryMode(companyId: string, enabled = true): RedeliveryMode {
  const query = useQuery({
    queryKey: ["redelivery-mode", companyId],
    queryFn: ({ signal }) => fetchRedeliveryMode(companyId, signal),
    enabled: enabled && companyId !== "",
    staleTime: 60_000,
    retry: false,
  });
  return query.data?.redeliveryMode ?? "REOPEN";
}

/** Lo que piden «Reprogramar» y «Reeditar» por igual: la nueva fecha, el motivo y una nota. */
export interface RescheduleFieldValues {
  serviceDate: string;
  reasonCode: RescheduleReasonCode | "";
  note: string;
}

export type RescheduleFieldErrors = Partial<Record<keyof RescheduleFieldValues, string>>;

/**
 * Las mismas reglas que el backend, para no mandarle un rechazo seguro: fecha desde hoy y, si se
 * conoce, distinta de la actual; un motivo; con «Otro», una nota de hasta 500 caracteres.
 */
export function validateRescheduleFields(
  values: RescheduleFieldValues, currentServiceDate?: string | null, todayIso: string = today(),
): RescheduleFieldErrors {
  const errors: RescheduleFieldErrors = {};
  if (!values.serviceDate) errors.serviceDate = t("Este campo es obligatorio");
  else if (values.serviceDate < todayIso) errors.serviceDate = t("La fecha no puede ser anterior a hoy");
  else if (currentServiceDate && values.serviceDate === currentServiceDate) {
    errors.serviceDate = t("Elige una fecha distinta de la actual");
  }
  if (!values.reasonCode) errors.reasonCode = t("Este campo es obligatorio");
  if (values.reasonCode === "OTHER" && values.note.trim() === "") {
    errors.note = t("Con el motivo «Otro», explica el motivo en la nota");
  }
  if (values.note.length > RESCHEDULE_NOTE_MAX) {
    errors.note = t("No puede superar los {{count}} caracteres", { count: RESCHEDULE_NOTE_MAX });
  }
  return errors;
}
