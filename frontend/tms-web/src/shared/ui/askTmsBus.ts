/**
 * El canal para abrir «Pregúntale al TMS» desde fuera de su botón (paleta de comandos, inicio).
 *
 * Mismo patrón que `toast()` en `lib/ui.tsx`: el botón de la barra superior se registra al montarse
 * y cualquiera puede pedirle que se abra, con o sin una pregunta ya escrita. Sin botón montado (sin
 * AI_COPILOT_VIEW, o fuera del armazón) la llamada no hace nada, que es lo correcto: no hay panel
 * que abrir para quien no puede usarlo.
 */
type AskListener = (question?: string) => void;

let listener: AskListener | null = null;

export function registerAskTms(next: AskListener | null): void {
  listener = next;
}

/** ¿Hay un panel que abrir? La paleta solo ofrece «Preguntar a la IA» cuando lo hay. */
export function askTmsAvailable(): boolean {
  return listener !== null;
}

/** Abre el panel; con `question`, la envía nada más abrirse. */
export function openAskTms(question?: string): void {
  listener?.(question);
}
