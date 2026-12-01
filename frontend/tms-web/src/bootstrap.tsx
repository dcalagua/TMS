import React from "react";
import ReactDOM from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import App from "./App";
import { ColorModeProvider } from "./lib/colorMode";
import { registerServiceWorker } from "./lib/serviceWorker";
import { DatePickersProvider } from "./shared/ui/components/DatePickersProvider";

/**
 * Monta la aplicación. Lo llama `main.tsx` cuando el diccionario del idioma ya está cargado.
 *
 * Separado de `main.tsx` para que TODO el código de la app se evalúe después de `loadLanguage()`:
 * un `t()` a nivel de módulo (una tabla de etiquetas, p. ej.) tiene que encontrar ya el
 * diccionario inglés, y eso solo se garantiza si el módulo se importa después de cargarlo.
 */
export function start(container: HTMLElement): void {
  ReactDOM.createRoot(container).render(
    <React.StrictMode>
      <BrowserRouter>
        <ColorModeProvider>
          <DatePickersProvider>
            <App />
          </DatePickersProvider>
        </ColorModeProvider>
      </BrowserRouter>
    </React.StrictMode>,
  );

  // ADR-019 §1: el armazón offline del portal. No hace nada fuera de un build de producción.
  registerServiceWorker();
}
