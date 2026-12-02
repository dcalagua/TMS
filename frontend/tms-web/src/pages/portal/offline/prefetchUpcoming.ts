import { useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";
import { fetchPortalLoadCheck } from "../../../shared/api/driverAppApi";
import { fetchPortalTrip, portalTripPhase, type PortalTripSummary } from "../../../shared/api/portalApi";
import { portalLoadCheckKey } from "../driverAppOutbox";
import { portalTripKey } from "../portalReport";
import { usePortalOffline } from "./offlineContext";
import { readNetworkFirst } from "./usePortalQuery";

/** Cuántos viajes próximos se guardan de antemano: los de la mañana, no el mes entero. */
export const PREFETCH_UPCOMING_MAX = 10;

/**
 * ADR-044: un viaje «Próximo» se abre sin señal. El conductor revisa la lista en el patio, con red,
 * y sale; la primera vez que abre el viaje puede estar ya en la carretera. Por eso, con la lista
 * recién leída del servidor, se leen (y se guardan en el teléfono) el detalle y la carga de los
 * próximos, igual que se guardaría al abrirlos.
 */
export function usePrefetchUpcoming(companyId: string, trips: PortalTripSummary[], fresh: boolean): void {
  const queryClient = useQueryClient();
  const { store, userId } = usePortalOffline();
  const ids = fresh && companyId !== ""
    ? trips.filter((trip) => portalTripPhase(trip) === "UPCOMING").slice(0, PREFETCH_UPCOMING_MAX).map((trip) => trip.tripId)
    : [];
  const key = ids.join(",");

  useEffect(() => {
    if (key === "" || !userId) return;
    for (const tripId of key.split(",")) {
      void queryClient.prefetchQuery({
        queryKey: portalTripKey(companyId, tripId),
        queryFn: ({ signal }) => readNetworkFirst({
          store, userId, companyId, snapshotKey: `trip:${tripId}`, signal,
          fetcher: (abort) => fetchPortalTrip(companyId, tripId, abort),
        }),
        staleTime: 60_000,
      });
      void queryClient.prefetchQuery({
        queryKey: portalLoadCheckKey(companyId, tripId),
        queryFn: ({ signal }) => readNetworkFirst({
          store, userId, companyId, snapshotKey: `loadcheck:${tripId}`, signal,
          fetcher: (abort) => fetchPortalLoadCheck(companyId, tripId, abort),
        }),
        staleTime: 60_000,
      });
    }
  }, [key, companyId, store, userId, queryClient]);
}
