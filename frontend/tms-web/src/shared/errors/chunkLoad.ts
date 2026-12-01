import { lazy, type ComponentType, type LazyExoticComponent } from "react";

/**
 * El código de una pantalla no se pudo descargar.
 *
 * Casi siempre es un despliegue: la pestaña abierta antes de publicar pide `OrdersPage-<hash>.js`,
 * y ese fichero ya no existe. Reintentar la misma URL no lo arregla; recargar la página sí, porque
 * trae el `index.html` nuevo con los nombres nuevos. Por eso el límite de la ruta lo distingue y
 * ofrece «Recargar» en vez de «Reintentar».
 */
const CHUNK_LOAD_PATTERNS = [
  /Failed to fetch dynamically imported module/i,
  /error loading dynamically imported module/i,
  /Importing a module script failed/i,
  /Loading chunk [\w-]+ failed/i,
  /Unable to preload CSS/i,
  /Outdated Optimize Dep/i,
];

export function isChunkLoadError(error: unknown): boolean {
  if (!(error instanceof Error)) return false;
  return error.name === "ChunkLoadError" || CHUNK_LOAD_PATTERNS.some((pattern) => pattern.test(error.message));
}

/** Un `import()` con un reintento, por si el fallo fue un corte de red de un segundo. */
export function retryImport<T>(loader: () => Promise<T>, delayMs = 600): Promise<T> {
  return loader().catch((first: unknown) =>
    new Promise<T>((resolve, reject) => {
      setTimeout(() => {
        loader().then(resolve, () => reject(first));
      }, delayMs);
    }));
}

/** Una pantalla perezosa que además se puede pedir por adelantado (al pasar el ratón por el menú). */
// La misma restricción que `React.lazy`: cualquier componente, sean cuales sean sus props.
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export type PreloadableComponent<T extends ComponentType<any>> = LazyExoticComponent<T> & { preload: () => Promise<unknown> };

/**
 * `React.lazy` con un reintento y con `preload()`.
 *
 * `preload` y el primer render comparten la misma promesa: si el menú ya la pidió al pasar el
 * ratón, abrir la pantalla no la vuelve a descargar. Una promesa fallida se olvida, de modo que
 * un segundo intento (Reintentar en el límite) vuelve a la red.
 */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function lazyPage<T extends ComponentType<any>>(loader: () => Promise<{ default: T }>): PreloadableComponent<T> {
  let pending: Promise<{ default: T }> | null = null;
  const load = () => {
    pending ??= retryImport(loader).catch((failure: unknown) => {
      pending = null;
      throw failure;
    });
    return pending;
  };
  const component = lazy(load) as PreloadableComponent<T>;
  component.preload = () => load().catch(() => undefined);
  return component;
}
