import { expect } from 'vitest'
import * as axeMatchers from 'vitest-axe/matchers'

// Los matchers de accesibilidad se registran una vez, aquí, en lugar de importarse en cada
// fichero de pruebas (JOB 26). El import de conveniencia de vitest-axe no se engancha con
// esta versión de Vitest, y un `expect.extend` explícito no depende de ese detalle.
expect.extend(axeMatchers)

// El diccionario inglés se descarga bajo demanda en la app (`loadLanguage`); en las pruebas se
// registra de entrada, porque varias cambian a inglés con `setLang("en")` y traducen al momento.
import { registerDictionary } from '../lib/i18n'
import { EN } from '../lib/i18n.en'
registerDictionary(EN)

/**
 * Arranque común de Vitest, ya declarado por `vite.config.ts` (`test.setupFiles`).
 *
 * Hace dos cosas y ninguna más: añadir los matchers de jest-dom y desmontar lo que un test haya
 * renderizado. `globals: false` en la configuración obliga a importar `describe`/`it`/`expect`
 * en cada fichero, así que aquí no se registra nada implícito salvo el ciclo de limpieza.
 */
import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterEach } from "vitest";

afterEach(() => {
  cleanup();
});

/**
 * `ResizeObserver` es API estándar del navegador y jsdom no la implementa. Cualquier componente
 * que reaccione a su propio tamaño - `LocationPickerMap` reajusta el mapa cuando el drawer
 * termina de abrirse - reventaría al montarse, y eso mediría una carencia del entorno de
 * pruebas, no un defecto del código. El doble no observa nada porque en jsdom nada cambia de
 * tamaño: lo que hace falta es que exista y no lance.
 */
if (!("ResizeObserver" in globalThis)) {
  class ResizeObserverStub {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  }
  Object.defineProperty(globalThis, "ResizeObserver", { value: ResizeObserverStub, writable: true });
}

/**
 * Node 26 trae un `localStorage` propio en `globalThis` que, sin `--localstorage-file`, no es un
 * `Storage` usable (no tiene `clear`, devuelve `undefined`) y tapa el de jsdom. Las pruebas que lo
 * usan (`meOfflineCopy`, el cliente de Supabase) fallaban por el entorno, no por el código. Si el
 * almacenamiento que ve la prueba no es un `Storage` completo, se instala uno en memoria con la
 * misma interfaz; con un Node anterior, jsdom ya lo trae y esto no hace nada.
 */
class MemoryStorage implements Storage {
  private readonly items = new Map<string, string>();
  get length(): number { return this.items.size; }
  clear(): void { this.items.clear(); }
  getItem(key: string): string | null { return this.items.has(key) ? (this.items.get(key) as string) : null; }
  key(index: number): string | null { return Array.from(this.items.keys())[index] ?? null; }
  removeItem(key: string): void { this.items.delete(key); }
  setItem(key: string, value: string): void { this.items.set(key, String(value)); }
}

for (const name of ["localStorage", "sessionStorage"] as const) {
  let current: unknown;
  try {
    current = (globalThis as Record<string, unknown>)[name];
  } catch {
    current = undefined;
  }
  const usable = !!current && typeof (current as Storage).clear === "function"
    && typeof (current as Storage).getItem === "function";
  if (!usable) {
    const storage = new MemoryStorage();
    Object.defineProperty(globalThis, name, { value: storage, configurable: true, writable: true });
    if (typeof window !== "undefined" && window !== globalThis) {
      Object.defineProperty(window, name, { value: storage, configurable: true, writable: true });
    }
  }
}
