import { QueryClient, QueryClientContext, useQuery } from "@tanstack/react-query";
import { useContext } from "react";
import { CAPABILITY } from "../api/meApi";
import { fetchAiSettings, type AiAvailability } from "../api/intelligenceApi";
import { useCompany } from "../company/CompanyContext";
import { availabilityReason } from "./aiDocuments";

export interface AiAssistState {
  companyId: string;
  /** La persona tiene `AI_COPILOT_VIEW`: el botón de IA se enseña (activo o con su motivo). */
  visible: boolean;
  /** La instalación y la empresa tienen la IA encendida. */
  enabled: boolean;
  availability: AiAvailability | undefined;
  /** Por qué está deshabilitado, para el tooltip. `null` cuando se puede usar. */
  reason: string | null;
}

/**
 * ¿Puede esta persona usar ahora una función de IA (ADR-035)? Lee `/intelligence/settings`, que ya
 * dice la disponibilidad de la instalación y de la empresa; el servidor vuelve a comprobarlo todo.
 */
/** Sin QueryClientProvider (un componente probado suelto) la consulta, deshabilitada, usa este. */
const DETACHED_CLIENT = new QueryClient();

export function useAiAssist(): AiAssistState {
  const queryClient = useContext(QueryClientContext) ?? DETACHED_CLIENT;
  // Fuera de un CompanyProvider (un componente probado suelto) no hay IA que ofrecer. `useCompany`
  // lee el contexto siempre, en el mismo orden, y solo después lanza: el try no altera los hooks.
  let company: Pick<ReturnType<typeof useCompany>, "selected" | "hasCapability"> | null;
  try {
    // Not conditional in practice: the call always runs, and useCompany's only hook (useContext) runs
    // before it can throw, so the hook order is the same on every render. The try only turns "no
    // provider" into null. (oxlint cannot see that and fails CI on it.)
    // eslint-disable-next-line react-hooks/rules-of-hooks
    company = useCompany();
  } catch {
    company = null;
  }
  const companyId = company?.selected?.id ?? "";
  const visible = company !== null && typeof company.hasCapability === "function"
    && company.hasCapability(CAPABILITY.AI_COPILOT_VIEW);
  const settings = useQuery({
    queryKey: ["intelligence", "settings", companyId],
    queryFn: ({ signal }) => fetchAiSettings(companyId, signal),
    enabled: visible && companyId !== "",
    staleTime: 5 * 60_000,
    retry: false,
  }, queryClient);
  const availability = settings.data?.availability;
  return {
    companyId,
    visible,
    enabled: availability === "ENABLED",
    availability,
    reason: settings.isError ? availabilityReason("INSTALLATION_DISABLED") : availabilityReason(availability),
  };
}
