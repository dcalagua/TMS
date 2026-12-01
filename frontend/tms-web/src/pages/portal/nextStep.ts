import type { PortalDocument, PortalStop, PortalStopOrder } from "../../shared/api/portalApi";

/**
 * «Siguiente parada»: lo próximo que el conductor tiene que hacer, en orden de ruta.
 *
 * - En ruta, la primera parada sin terminar: si todavía no llegó, se la lleva a la vista (con su
 *   «Llegué»); si ya llegó y un pedido no tiene la entrega registrada, se abre esa entrega.
 * - Sin paradas por atender (o con el viaje fuera de ruta), el siguiente documento por reportar,
 *   que era todo lo que hacía el botón antes.
 */
export type NextStep<S extends PortalStop = PortalStop> =
  | { kind: "stop"; stop: S }
  | { kind: "delivery"; stop: S; order: NonNullable<S["orders"]>[number] }
  | { kind: "document"; document: S["documents"][number] };

const FINISHED = new Set(["COMPLETED", "FAILED", "SKIPPED", "CANCELLED"]);

export function stopFinished(stop: PortalStop): boolean {
  return stop.executionStatus != null && FINISHED.has(stop.executionStatus);
}

export function nextStep<S extends PortalStop>(
  stops: S[],
  options: { onTheRoad: boolean; canReport: boolean; nextDocument: PortalDocument | null },
): NextStep<S> | null {
  if (options.onTheRoad) {
    for (const stop of stops) {
      if (stop.stopId === null || stop.executionStatus == null || stopFinished(stop)) continue;
      if (stop.executionStatus !== "PENDING" && options.canReport) {
        const order = (stop.orders ?? []).find((candidate: PortalStopOrder) => candidate.delivery === null);
        if (order) return { kind: "delivery", stop, order } as NextStep<S>;
      }
      return { kind: "stop", stop };
    }
  }
  return options.nextDocument ? { kind: "document", document: options.nextDocument } as NextStep<S> : null;
}
