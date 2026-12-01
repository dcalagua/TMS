import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useMemo } from "react";
import {
  delayRiskKeys, fetchDelayRiskTrips, type DelayRiskTrip, type DelayRiskTrips, type DelayRiskTripsOptions,
} from "../api/delayRiskApi";

/** El endpoint pide las dos: el copiloto añade juicio a hechos que la persona ya puede ver. */
export const DELAY_RISK_PERMISSIONS = ["intelligence.copilot:read", "monitoring.transport:read"] as const;

export function canReadDelayRisk(hasPermission: (code: string) => boolean): boolean {
  return DELAY_RISK_PERMISSIONS.every((code) => hasPermission(code));
}

/**
 * El riesgo de retraso del día (ADR-036) por viaje. `date` nulo = hoy, que incluye todo lo que está
 * en ruta. Un fallo no rompe la pantalla que lo usa: simplemente no hay insignias. `options` pide
 * solo lo que la pantalla dibuja (un viaje, o sin paradas): con 300 viajes la respuesta completa
 * pesa ~5 MB.
 */
export function useDelayRisk(companyId: string, date: string | null, enabled: boolean, refetchMs?: number | false,
  options?: DelayRiskTripsOptions): {
  data: DelayRiskTrips | undefined;
  byTrip: Map<string, DelayRiskTrip>;
} {
  const tripId = options?.tripId;
  const stops = options?.stops;
  const query = useQuery({
    queryKey: delayRiskKeys.trips(companyId, date, { tripId, stops }),
    queryFn: ({ signal }) => fetchDelayRiskTrips(companyId, date, signal, { tripId, stops }),
    enabled: enabled && companyId !== "",
    placeholderData: keepPreviousData,
    refetchInterval: refetchMs ?? false,
    retry: false,
    staleTime: 30_000,
  });
  const byTrip = useMemo(
    () => new Map((query.data?.trips ?? []).map((trip) => [trip.tripId, trip] as const)),
    [query.data],
  );
  return { data: query.data, byTrip };
}
