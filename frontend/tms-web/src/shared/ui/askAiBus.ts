/**
 * El gancho mínimo para abrir «Pregúntale al TMS» desde cualquier pantalla con una pregunta ya
 * escrita: un evento de ventana y nada más. Quien pregunta no importa el panel ni su estado, y el
 * panel (en la barra superior) no sabe qué pantallas lo usan.
 *
 * La pregunta se deja en el cuadro de texto, sin enviarla: preguntar gasta tokens del cupo de la
 * empresa, y lo decide la persona con «Enviar».
 */
export const ASK_AI_EVENT = "tms:ask-ai";

export interface AskAiDetail {
  question: string;
}

/** Abre el panel con `question` escrita. Sin panel montado (sin permiso de IA) no hace nada. */
export function askAi(question: string): void {
  if (typeof window === "undefined") return;
  window.dispatchEvent(new CustomEvent<AskAiDetail>(ASK_AI_EVENT, { detail: { question } }));
}

/** Escucha las peticiones de `askAi`; devuelve la función que deja de escuchar. */
export function onAskAi(handler: (question: string) => void): () => void {
  if (typeof window === "undefined") return () => {};
  const listener = (event: Event) => {
    const question = (event as CustomEvent<AskAiDetail>).detail?.question;
    if (typeof question === "string" && question.trim() !== "") handler(question);
  };
  window.addEventListener(ASK_AI_EVENT, listener);
  return () => window.removeEventListener(ASK_AI_EVENT, listener);
}
