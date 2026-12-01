import type { ReactNode } from "react";

/**
 * ─────────────────────────────────────────────────────────────────────────────────────────────
 *  HUECOS RESERVADOS DEL INICIO (diseño v2)
 * ─────────────────────────────────────────────────────────────────────────────────────────────
 *
 * El «Centro de IA» (`/ai`) y «Valor generado» (`/value`) se construyen en otra rama
 * (`feat/ai-hub-value`) y exportan dos widgets pensados para el inicio:
 *
 *   - `AiValueSummaryCard` — lo que la IA y la optimización ahorraron (km, horas, soles).
 *   - `AiInsightsFeed`     — el hilo de hallazgos de la IA.
 *
 * No existen en esta rama. El inicio ya les tiene sitio: al integrar, basta con cambiar las dos
 * constantes de abajo por el componente (y, si el widget expone los km ahorrados, devolverlos en
 * `useHomeValueKpis`, que alimenta la tarjeta «Km ahorrados» de la fila de KPIs). Mientras valgan
 * `null`, el inicio reparte su rejilla sin dejar un hueco vacío.
 *
 *   import { AiValueSummaryCard, AiInsightsFeed } from "../ai/...";
 *   export const AI_VALUE_SUMMARY_SLOT: ReactNode = <AiValueSummaryCard />;
 *   export const AI_INSIGHTS_FEED_SLOT: ReactNode = <AiInsightsFeed compact />;
 */
export const AI_VALUE_SUMMARY_SLOT: ReactNode = null;
export const AI_INSIGHTS_FEED_SLOT: ReactNode = null;

/**
 * Los KPI de valor que el inicio enseña en su fila. `undefined` = todavía no hay fuente: la tarjeta
 * dice dónde se mide en lugar de inventarse una cifra (en este producto nada se calcula en el
 * navegador, y «km ahorrados» es una suma que solo el backend de «Valor generado» puede dar).
 */
export function useHomeValueKpis(): { kmSaved: number | null | undefined; loading: boolean } {
  return { kmSaved: undefined, loading: false };
}
