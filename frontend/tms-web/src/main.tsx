import React from "react";
import ReactDOM from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import App from "./App";
import { ColorModeProvider } from "./lib/colorMode";
import { registerServiceWorker } from "./lib/serviceWorker";
import { DatePickersProvider } from "./shared/ui/components/DateInputs";
import { installErrorReporting } from "./shared/errors/reporting";
import "./index.css";

// Antes del primer render: un error de arranque también tiene que quedar en el registro.
installErrorReporting();

ReactDOM.createRoot(document.getElementById("root")!).render(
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
