import { useCallback, useEffect, useRef, useState } from "react";

/** A partir de cuántas filas una lista se pinta por ventanas. Por debajo, se pinta entera. */
export const VIRTUALIZE_THRESHOLD = 200;

export interface WindowedRows {
  /** El contenedor con scroll (la tabla, la lista). */
  containerRef: (node: HTMLElement | null) => void;
  /** Se pone en la primera fila pintada, para medir su alto real. */
  measureRef: ((node: HTMLElement | null) => void) | undefined;
  /** Las filas a pintar: `rows.slice(start, end)`. */
  start: number;
  end: number;
  /** Alto de los huecos que ocupan el lugar de las filas no pintadas. */
  padTop: number;
  padBottom: number;
  enabled: boolean;
}

/**
 * Virtualización ligera, sin dependencias: solo se pintan las filas visibles (más un margen) y
 * dos huecos ocupan el lugar del resto, de modo que la barra de scroll mide lo que mediría la lista
 * entera. Para listas que de verdad pueden pasar de {@link VIRTUALIZE_THRESHOLD} filas: la de
 * vehículos del mapa en vivo (100-300 camiones) o una tabla sin paginar.
 *
 * Supone filas de alto parecido (lo son en una tabla densa) y mide la primera para afinar. Lo que
 * se pierde, y por eso solo se activa por encima del umbral: la búsqueda del navegador (Ctrl+F) no
 * encuentra las filas no pintadas, y el tabulador no las alcanza hasta que se desplaza la lista.
 */
export function useWindowedRows(count: number, options: { estimate?: number; overscan?: number; gap?: number } = {}): WindowedRows {
  const { estimate = 40, overscan = 12, gap = 0 } = options;
  const enabled = count > VIRTUALIZE_THRESHOLD;
  const [container, setContainer] = useState<HTMLElement | null>(null);
  const [scrollTop, setScrollTop] = useState(0);
  const [viewport, setViewport] = useState(800);
  const [rowHeight, setRowHeight] = useState(estimate + gap);
  const frame = useRef(0);

  useEffect(() => {
    if (!enabled || !container) return;
    const onScroll = () => {
      cancelAnimationFrame(frame.current);
      frame.current = requestAnimationFrame(() => setScrollTop(container.scrollTop));
    };
    const onResize = () => setViewport(container.clientHeight || 800);
    onResize();
    container.addEventListener("scroll", onScroll, { passive: true });
    const observer = typeof ResizeObserver === "undefined" ? null : new ResizeObserver(onResize);
    observer?.observe(container);
    return () => {
      cancelAnimationFrame(frame.current);
      container.removeEventListener("scroll", onScroll);
      observer?.disconnect();
    };
  }, [enabled, container]);

  const measureRef = useCallback((node: HTMLElement | null) => {
    if (!node || node.offsetHeight <= 0) return;
    const measured = node.offsetHeight + gap;
    setRowHeight((current) => (Math.abs(current - measured) > 1 ? measured : current));
  }, [gap]);

  if (!enabled) {
    return { containerRef: setContainer, measureRef: undefined, start: 0, end: count, padTop: 0, padBottom: 0, enabled };
  }
  const start = Math.max(0, Math.floor(scrollTop / rowHeight) - overscan);
  const end = Math.min(count, Math.ceil((scrollTop + viewport) / rowHeight) + overscan);
  return {
    containerRef: setContainer,
    measureRef,
    start,
    end,
    padTop: start * rowHeight,
    padBottom: Math.max(0, (count - end) * rowHeight),
    enabled,
  };
}
