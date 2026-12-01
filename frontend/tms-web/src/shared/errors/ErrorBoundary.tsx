import { Component, type ErrorInfo, type ReactNode } from "react";
import { reportClientError, type ClientErrorKind } from "./clientErrorLog";
import { isChunkLoadError } from "./chunkLoad";

export interface ErrorBoundaryFallbackProps {
  error: unknown;
  /** Vuelve a montar los hijos. */
  reset: () => void;
}

interface ErrorBoundaryProps {
  children: ReactNode;
  fallback: (props: ErrorBoundaryFallbackProps) => ReactNode;
  /** Qué contiene el límite, para el registro de diagnóstico: "Torre de control", "Mapa en vivo"… */
  scope: string;
  kind?: Extract<ClientErrorKind, "render" | "widget">;
  /** Cuando cambia alguno, el límite se reinicia solo (p. ej. la ruta: navegar sale del error). */
  resetKeys?: readonly unknown[];
  onReset?: () => void;
}

interface ErrorBoundaryState {
  error: unknown;
  hasError: boolean;
}

function changed(a: readonly unknown[] = [], b: readonly unknown[] = []): boolean {
  return a.length !== b.length || a.some((value, index) => !Object.is(value, b[index]));
}

/**
 * El límite de error de React, con un registro y un reinicio.
 *
 * React exige una clase para esto. Lo demás (el texto, los botones) vive en el `fallback`, que es
 * un componente de función normal: `RouteErrorBoundary` para una pantalla entera y
 * `WidgetBoundary` para un bloque.
 */
export class ErrorBoundary extends Component<ErrorBoundaryProps, ErrorBoundaryState> {
  state: ErrorBoundaryState = { error: null, hasError: false };

  static getDerivedStateFromError(error: unknown): ErrorBoundaryState {
    return { error, hasError: true };
  }

  componentDidCatch(error: unknown, info: ErrorInfo): void {
    reportClientError(error, {
      kind: isChunkLoadError(error) ? "chunk-load" : (this.props.kind ?? "render"),
      scope: this.props.scope,
      componentStack: info.componentStack ?? null,
    });
  }

  componentDidUpdate(previous: ErrorBoundaryProps): void {
    if (this.state.hasError && changed(previous.resetKeys, this.props.resetKeys)) {
      this.reset();
    }
  }

  reset = (): void => {
    this.props.onReset?.();
    this.setState({ error: null, hasError: false });
  };

  render(): ReactNode {
    if (this.state.hasError) {
      return this.props.fallback({ error: this.state.error, reset: this.reset });
    }
    return this.props.children;
  }
}
