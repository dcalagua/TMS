// i18n ligero de la suite EBIM (ES por defecto, EN disponible).
// La CLAVE es el texto en español: t("Órdenes de transporte") -> inglés cuando lang=en.
// setLang recarga para aplicar el cambio en toda la app.
//
// El diccionario inglés (`i18n.en.ts`, ~4.700 entradas) NO se importa aquí: se descarga con
// `loadLanguage()` solo si el idioma elegido es inglés. `main.tsx` lo espera antes de evaluar la
// aplicación (`bootstrap.tsx`), de modo que incluso un `t()` a nivel de módulo ya lo encuentra.
// Quien usa la app en español —casi todos— se ahorra descargarlo y evaluarlo en el arranque.

export type Lang = "es" | "en";

let _lang: Lang = "es";
try {
  const saved = localStorage.getItem("lang");
  if (saved === "es" || saved === "en") _lang = saved;
} catch { /* noop */ }

let dictionary: Record<string, string> | null = null;

export function getLang(): Lang { return _lang; }

/** Cambia el idioma y recarga: el diccionario se lee en el render, no reactivamente. */
export function setLang(l: Lang) {
  _lang = l;
  try { localStorage.setItem("lang", l); } catch { /* noop */ }
  if (typeof location !== "undefined") location.reload();
}

/**
 * Descarga el diccionario del idioma elegido, si hace falta. En español no hace nada. Si la
 * descarga falla (sin red en el arranque), la app sigue en español en vez de no arrancar.
 */
export function loadLanguage(): Promise<void> {
  if (_lang !== "en" || dictionary) return Promise.resolve();
  return import("./i18n.en")
    .then((module) => { dictionary = module.EN; })
    .catch(() => undefined);
}

/** Instala un diccionario ya cargado. Para las pruebas, que lo registran en el arranque. */
export function registerDictionary(entries: Record<string, string>): void {
  dictionary = entries;
}

/**
 * Traduce un literal español. Con `params`, sustituye los marcadores `{{nombre}}` que venían
 * de i18next, de modo que las cadenas heredadas siguen funcionando sin la librería.
 */
export function t(s: string, params?: Record<string, string | number>): string {
  const out = _lang === "en" ? (dictionary?.[s] ?? s) : s;
  if (!params) return out;
  return out.replace(/\{\{(\w+)\}\}/g, (m, k: string) => (k in params ? String(params[k]) : m));
}

/** Plural simple: elige singular o plural según `n` y sustituye `{{count}}`. */
export function tp(n: number, one: string, other: string): string {
  return t(n === 1 ? one : other, { count: n });
}
