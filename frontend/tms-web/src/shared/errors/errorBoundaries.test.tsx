import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter, Route, Routes, useNavigate } from "react-router-dom";
import { useState } from "react";
import { axe } from "../../a11y/axe";
import { ApiError } from "../api/httpClient";
import { RouteErrorBoundary } from "./RouteErrorBoundary";
import { WidgetBoundary } from "./WidgetBoundary";
import { DiagnosticsDrawer } from "./DiagnosticsDrawer";
import { diagnosticsReport } from "./diagnostics";
import { isChunkLoadError, lazyPage, retryImport } from "./chunkLoad";
import {
  MAX_ENTRIES, clearClientErrors, getClientErrors, installGlobalErrorCapture, reportClientError, resetClientErrorLog, sanitizeRoute,
} from "./clientErrorLog";

/**
 * E3: un fallo en una pantalla o en un bloque nunca deja la página en blanco delante del cliente.
 */

function Boom({ error }: { error: unknown }): never {
  throw error;
}

function shell(ui: React.ReactNode, path = "/orders") {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>{ui}</MemoryRouter>
    </QueryClientProvider>,
  );
}

let consoleError: ReturnType<typeof vi.spyOn>;
beforeEach(() => {
  resetClientErrorLog();
  // React escribe en consola cada error que captura un límite; aquí son esperados.
  consoleError = vi.spyOn(console, "error").mockImplementation(() => undefined);
});
afterEach(() => consoleError.mockRestore());

describe("límite de pantalla", () => {
  it("muestra el aviso en español, con Reintentar, Volver al inicio y el código de referencia del backend", async () => {
    const failure = new ApiError(500, { code: "internal-error", correlationId: "corr-123" }, "corr-123", "x");
    const { container } = shell(<RouteErrorBoundary><Boom error={failure} /></RouteErrorBoundary>);

    expect(screen.getByRole("heading", { name: "Algo salió mal en esta pantalla" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Reintentar" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Volver al inicio" })).toBeInTheDocument();
    expect(screen.getByText("corr-123")).toBeInTheDocument();
    expect(await axe(container)).toHaveNoViolations();
  });

  it("queda en el registro de diagnóstico, con su ruta y su código", () => {
    shell(<RouteErrorBoundary><Boom error={new Error("kaput")} /></RouteErrorBoundary>);
    const [entry] = getClientErrors();
    expect(entry.kind).toBe("render");
    expect(entry.message).toBe("kaput");
    expect(entry.componentStack).toBeTruthy();
  });

  it("Reintentar vuelve a montar la pantalla", () => {
    let fail = true;
    function Flaky() {
      if (fail) throw new Error("una vez");
      return <p>Pantalla bien</p>;
    }
    shell(<RouteErrorBoundary><Flaky /></RouteErrorBoundary>);
    fail = false;
    fireEvent.click(screen.getByRole("button", { name: "Reintentar" }));
    expect(screen.getByText("Pantalla bien")).toBeInTheDocument();
  });

  it("se reinicia solo al navegar a otra ruta", () => {
    function Nav() {
      const navigate = useNavigate();
      return <button onClick={() => navigate("/trips")}>ir</button>;
    }
    shell(
      <>
        <Nav />
        <RouteErrorBoundary>
          <Routes>
            <Route path="/orders" element={<Boom error={new Error("pedidos rotos")} />} />
            <Route path="/trips" element={<p>Viajes</p>} />
          </Routes>
        </RouteErrorBoundary>
      </>,
    );
    expect(screen.getByText("Algo salió mal en esta pantalla")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "ir" }));
    expect(screen.getByText("Viajes")).toBeInTheDocument();
  });

  it("un fallo al descargar el código de la pantalla pide recargar, no reintentar", () => {
    shell(<RouteErrorBoundary><Boom error={new TypeError("Failed to fetch dynamically imported module: /assets/OrdersPage-abc.js")} /></RouteErrorBoundary>);
    expect(screen.getByText("Hay una versión nueva de eTMS")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Recargar página" })).toBeInTheDocument();
    expect(getClientErrors()[0].kind).toBe("chunk-load");
  });

  it("en una página pública no ofrece «Volver al inicio» (quien la abre no tiene cuenta)", () => {
    shell(<RouteErrorBoundary homePath={null}><Boom error={new Error("x")} /></RouteErrorBoundary>, "/t/secret-token");
    expect(screen.queryByRole("button", { name: "Volver al inicio" })).toBeNull();
    // La ruta del router (el límite la usa como ámbito) sale enmascarada.
    expect(getClientErrors()[0].scope).toBe("/t/…");
  });
});

describe("límite de bloque", () => {
  it("un mapa que falla se queda en su recuadro y el resto de la pantalla sigue", async () => {
    const { container } = shell(
      <div>
        <h1>Torre de control</h1>
        <WidgetBoundary label="el mapa"><Boom error={new Error("leaflet")} /></WidgetBoundary>
        <p>Tabla de viajes</p>
      </div>,
    );
    expect(screen.getByText("Torre de control")).toBeInTheDocument();
    expect(screen.getByText("Tabla de viajes")).toBeInTheDocument();
    expect(screen.getByText("No se pudo mostrar el mapa.")).toBeInTheDocument();
    expect(getClientErrors()[0]).toMatchObject({ kind: "widget", scope: "el mapa" });
    expect(await axe(container)).toHaveNoViolations();
  });

  it("Reintentar vuelve a montar el bloque", () => {
    let fail = true;
    function Chart({ title }: { title: string }) {
      if (fail) throw new Error("recharts");
      return <p>{title}</p>;
    }
    shell(<WidgetBoundary label="el gráfico"><Chart title="Entregas" /></WidgetBoundary>);
    expect(screen.getByText("No se pudo mostrar el gráfico.")).toBeInTheDocument();
    fail = false;
    fireEvent.click(screen.getByRole("button", { name: "Reintentar" }));
    expect(screen.getByText("Entregas")).toBeInTheDocument();
  });

  it("se reinicia cuando cambian sus resetKeys", () => {
    function Harness() {
      const [id, setId] = useState("a");
      return (
        <>
          <button onClick={() => setId("b")}>otro</button>
          <WidgetBoundary resetKeys={[id]}>{id === "a" ? <Boom error={new Error("a")} /> : <p>bloque b</p>}</WidgetBoundary>
        </>
      );
    }
    shell(<Harness />);
    expect(screen.getByText("No se pudo mostrar este bloque.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "otro" }));
    expect(screen.getByText("bloque b")).toBeInTheDocument();
  });
});

describe("registro de errores del navegador", () => {
  it("guarda como mucho los últimos MAX_ENTRIES, del más reciente al más antiguo", () => {
    for (let i = 0; i < MAX_ENTRIES + 10; i += 1) reportClientError(new Error(`e${i}`), { kind: "uncaught" });
    const entries = getClientErrors();
    expect(entries).toHaveLength(MAX_ENTRIES);
    expect(entries[0].message).toBe(`e${MAX_ENTRIES + 9}`);
  });

  it("enmascara los tokens de las páginas públicas", () => {
    expect(sanitizeRoute("/t/abcdef0123")).toBe("/t/…");
    expect(sanitizeRoute("/w/key-1")).toBe("/w/…");
    expect(sanitizeRoute("/orders/123")).toBe("/orders/123");
  });

  it("anota las promesas rechazadas sin atender, pero no las cancelaciones ni los 4xx", () => {
    installGlobalErrorCapture(window);
    const reject = (reason: unknown) => {
      const event = new Event("unhandledrejection") as PromiseRejectionEvent;
      Object.defineProperty(event, "reason", { value: reason });
      window.dispatchEvent(event);
    };
    reject(new DOMException("Aborted", "AbortError"));
    reject(new ApiError(404, { code: "resource-not-found" }, "c", "x"));
    expect(getClientErrors()).toHaveLength(0);
    reject(new Error("se perdió"));
    expect(getClientErrors()[0]).toMatchObject({ kind: "unhandled-rejection", message: "se perdió" });
  });

  it("el cajón oculto se abre con Ctrl+Alt+Shift+D y lista lo registrado", () => {
    reportClientError(new ApiError(502, { code: "internal-error", correlationId: "corr-9" }, "corr-9", "bad gateway"), { kind: "api" });
    shell(<DiagnosticsDrawer />);
    expect(screen.queryByText("Diagnóstico")).toBeNull();
    act(() => {
      window.dispatchEvent(new KeyboardEvent("keydown", { ctrlKey: true, altKey: true, shiftKey: true, code: "KeyD", key: "D" }));
    });
    expect(screen.getByText("Diagnóstico")).toBeInTheDocument();
    expect(screen.getByText("corr-9")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Vaciar" }));
    expect(screen.getByText("Sin errores registrados en esta sesión.")).toBeInTheDocument();
    clearClientErrors();
  });

  it("el informe copiado no lleva más que lo registrado y el contexto mínimo", () => {
    reportClientError(new Error("x"), { kind: "uncaught" });
    const report = JSON.parse(diagnosticsReport(getClientErrors(), true)) as Record<string, unknown>;
    expect(Object.keys(report).sort()).toEqual(["entries", "generatedAt", "online", "userAgent"]);
  });
});

describe("código de pantallas perezosas", () => {
  it("reconoce el fallo de descarga de un trozo", () => {
    expect(isChunkLoadError(new TypeError("Failed to fetch dynamically imported module: x"))).toBe(true);
    expect(isChunkLoadError(new Error("Importing a module script failed."))).toBe(true);
    expect(isChunkLoadError(new Error("otra cosa"))).toBe(false);
  });

  it("reintenta una vez una descarga fallida", async () => {
    const loader = vi.fn().mockRejectedValueOnce(new Error("corte")).mockResolvedValueOnce("ok");
    await expect(retryImport(loader, 1)).resolves.toBe("ok");
    expect(loader).toHaveBeenCalledTimes(2);
  });

  it("preload y el primer render comparten la descarga", async () => {
    const loader = vi.fn().mockResolvedValue({ default: () => <p>pantalla</p> });
    const Page = lazyPage(loader);
    await Page.preload();
    await Page.preload();
    expect(loader).toHaveBeenCalledTimes(1);
  });
});
