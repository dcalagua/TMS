interface LocationState {
  from?: { pathname: string; search?: string; hash?: string };
}

/**
 * A dónde volver tras entrar: la ruta completa que se pidió, con sus filtros (`?`) y su ancla. Solo
 * rutas internas: un `from` que no empiece por una sola `/` se ignora.
 */
export function returnPath(state: unknown): string {
  const from = (state as LocationState | null)?.from;
  if (!from || typeof from.pathname !== "string" || !from.pathname.startsWith("/") || from.pathname.startsWith("//")) return "/";
  if (from.pathname === "/login") return "/";
  return `${from.pathname}${from.search ?? ""}${from.hash ?? ""}`;
}
