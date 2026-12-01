import { QueryCache, QueryClient } from "@tanstack/react-query";
import { ApiError } from "../shared/api/httpClient";
import { isNetworkError } from "../shared/api/connectivity";
import { reportClientError } from "../shared/errors/clientErrorLog";

/** Cuántas veces se reintenta una consulta que falló por red o por el servidor. */
export const MAX_QUERY_RETRIES = 3;

/**
 * ¿Merece otro intento?
 *
 * - Un 4xx no: el backend contestó con criterio (sin permiso, no existe, datos inválidos,
 *   cuenta suspendida) y repetir la misma pregunta trae la misma respuesta. Las excepciones son
 *   408 (el servidor se cansó de esperar) y 425; un 429 tampoco se reintenta solo, porque lo que
 *   pide es esperar, y el presupuesto de IA no vuelve hasta mañana.
 * - Un 5xx o un fallo de red sí, hasta {@link MAX_QUERY_RETRIES}, con espera creciente.
 */
export function shouldRetryQuery(failureCount: number, error: unknown): boolean {
  if (error instanceof ApiError && error.status >= 400 && error.status < 500) {
    if (error.status !== 408 && error.status !== 425) return false;
  }
  return failureCount < MAX_QUERY_RETRIES;
}

/** 1 s, 2 s, 4 s… hasta 15 s, con un poco de azar para que cien pestañas no vuelvan a la vez. */
export function queryRetryDelay(attempt: number, error?: unknown): number {
  if (error instanceof ApiError && error.retryAfterSeconds !== null) {
    return Math.min(error.retryAfterSeconds * 1000, 30_000);
  }
  const base = Math.min(1000 * 2 ** attempt, 15_000);
  return base + Math.round(Math.random() * 400);
}

/**
 * Configuración compartida de TanStack Query.
 *
 * - Reintentos: ver {@link shouldRetryQuery}. Las mutaciones no se reintentan nunca solas: una
 *   escritura repetida a ciegas puede duplicar un pedido.
 * - Foco: no se refresca al volver a la pestaña, salvo en las pantallas que lo piden (la torre de
 *   control y el mapa en vivo, que muestran el ahora). Hacerlo en todas convierte cada cambio de
 *   ventana en una ráfaga de peticiones.
 * - Red: al volver la conexión se refresca lo que está en pantalla (`refetchOnReconnect`), y
 *   mientras no hay red las consultas esperan en pausa en vez de gastar sus reintentos.
 * - Un fallo que no es HTTP (un error de programación en `select`, p. ej.) se anota en el
 *   registro de diagnóstico; los HTTP ya los anota `installErrorReporting`.
 */
export function createQueryClient(): QueryClient {
  return new QueryClient({
    queryCache: new QueryCache({
      onError: (error, query) => {
        if (error instanceof ApiError || isNetworkError(error)) return;
        reportClientError(error, { kind: "query", scope: String(query.queryKey[0] ?? "") });
      },
    }),
    defaultOptions: {
      queries: {
        staleTime: 30_000,
        refetchOnWindowFocus: false,
        refetchOnReconnect: true,
        retry: shouldRetryQuery,
        retryDelay: queryRetryDelay,
      },
      mutations: {
        retry: false,
      },
    },
  });
}
