import { useQueryClient } from "@tanstack/react-query";
import { useCallback } from "react";
import {
  proposePortalLocation, sendPortalMessage, submitPortalLoadCheck,
  type LoadCheckInput, type LocationProposalInput, type MessageInput,
} from "../../shared/api/driverAppApi";
import { t } from "../../lib/i18n";
import { usePortalOffline } from "./offline/offlineContext";
import { classifySendError } from "./offline/network";
import { describeReportError } from "./portalReport";
import { ExecutionRejectedError, type ExecutionOutcome } from "./portalExecution";

/**
 * Las acciones del conductor de V82 —un mensaje del chat, la confirmación de carga, una ubicación
 * propuesta— con el mismo patrón sin señal que las paradas (ADR-019 §1): se envían si hay red y
 * nada del viaje espera en la cola; si no, a la cola con su `Idempotency-Key`, y un reenvío de algo
 * que sí llegó no registra nada dos veces.
 */
export type DriverAppAction =
  | { type: "MESSAGE"; input: MessageInput }
  | { type: "LOAD_CHECK"; input: LoadCheckInput }
  | { type: "LOCATION_PROPOSAL"; stopId: string; input: LocationProposalInput };

export const portalMessagesKey = (companyId: string, tripId: string) => ["portal-trip-messages", companyId, tripId];
export const portalLoadCheckKey = (companyId: string, tripId: string) => ["portal-trip-load-check", companyId, tripId];
export const portalProposalsKey = (companyId: string, tripId: string) => ["portal-trip-proposals", companyId, tripId];

export function driverQueryKeys(companyId: string, tripId: string): string[][] {
  return [portalMessagesKey(companyId, tripId), portalLoadCheckKey(companyId, tripId), portalProposalsKey(companyId, tripId)];
}

/** El envío de una acción guardada; la cola lo usa al reenviar. */
export function sendDriverAction(companyId: string, tripId: string, action: DriverAppAction,
  idempotencyKey: string): Promise<unknown> {
  switch (action.type) {
    case "MESSAGE":
      return sendPortalMessage(companyId, tripId, action.input, idempotencyKey);
    case "LOAD_CHECK":
      return submitPortalLoadCheck(companyId, tripId, action.input, idempotencyKey);
    case "LOCATION_PROPOSAL":
      return proposePortalLocation(companyId, tripId, action.stopId, action.input, idempotencyKey);
  }
}

/**
 * Enviar una acción del conductor, o dejarla en la cola. Devuelve «sent» o «queued»; un rechazo
 * por reglas (400/404/409) llega como `ExecutionRejectedError` con la frase del servidor.
 */
export function useDriverAction(companyId: string, tripId: string, shipmentNumber: string | null) {
  const queryClient = useQueryClient();
  const offline = usePortalOffline();

  return useCallback(async (action: DriverAppAction, title: string, idempotencyKey: string,
    reportedAt: string): Promise<ExecutionOutcome> => {
    const queue = async (): Promise<ExecutionOutcome> => {
      try {
        await offline.enqueue({
          kind: "DRIVER", companyId, tripId, idempotencyKey, action, title, reportedAt, shipmentNumber,
        });
      } catch {
        throw new ExecutionRejectedError(t("No se pudo guardar en el teléfono. Libera espacio o vuelve a intentarlo con señal."));
      }
      void offline.sync();
      return "queued";
    };

    if (!offline.online || offline.hasQueuedExecution(tripId)) return queue();
    try {
      await sendDriverAction(companyId, tripId, action, idempotencyKey);
      for (const key of driverQueryKeys(companyId, tripId)) void queryClient.invalidateQueries({ queryKey: key });
      return "sent";
    } catch (error) {
      const failure = classifySendError(error);
      if (failure === "network" || failure === "server") return queue();
      throw new ExecutionRejectedError(describeReportError(error));
    }
  }, [companyId, tripId, shipmentNumber, offline, queryClient]);
}
