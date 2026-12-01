import { describe, expect, it } from "vitest";

/**
 * E3: lo que NO puede entrar en el arranque de la app.
 *
 * El empaquetador reparte los trozos siguiendo los `import`, no los nombres que de verdad se
 * usan: un `import { StatusChip } from "components"` en el inicio arrastra el barril entero, y con
 * él los selectores de fecha (~400 kB). Esta prueba recorre los imports estáticos desde
 * `bootstrap.tsx` (los `import()` son la frontera, y los `import type` no cuentan) y falla si se
 * cuela algo pesado que solo usan pantallas perezosas.
 */

// Todo el código fuente como texto, con claves relativas a `src/` ("bootstrap.tsx", "lib/i18n.ts"…).
const RAW = import.meta.glob(["../**/*.ts", "../**/*.tsx", "!../**/*.test.*"], { query: "?raw", import: "default", eager: true }) as Record<string, string>;
const SOURCES = new Map(Object.entries(RAW).map(([key, source]) => [key.replace(/^\.\.\//, ""), source]));
const IMPORT = /^\s*(?:import|export)\s+(type\s+)?(?:[^'"]*?from\s+)?["']([^"']+)["']/gm;

function normalize(path: string): string {
  const out: string[] = [];
  for (const part of path.split("/")) {
    if (part === "" || part === ".") continue;
    if (part === "..") out.pop();
    else out.push(part);
  }
  return out.join("/");
}

function resolve(from: string, spec: string): string | null {
  if (!spec.startsWith(".")) return null;
  const base = normalize(`${from.split("/").slice(0, -1).join("/")}/${spec}`);
  for (const candidate of [`${base}.tsx`, `${base}.ts`, `${base}/index.ts`, `${base}/index.tsx`]) {
    if (SOURCES.has(candidate)) return candidate;
  }
  return null;
}

/** Módulos propios alcanzables desde `bootstrap.tsx`, y los paquetes que importan. */
function eagerGraph(): { modules: Set<string>; packages: Set<string> } {
  const modules = new Set<string>();
  const packages = new Set<string>();
  const stack = ["bootstrap.tsx"];
  while (stack.length > 0) {
    const file = stack.pop() as string;
    if (modules.has(file)) continue;
    modules.add(file);
    for (const match of (SOURCES.get(file) ?? "").matchAll(IMPORT)) {
      if (match[1]) continue;
      const spec = match[2];
      const resolved = resolve(file, spec);
      if (resolved) stack.push(resolved);
      else if (!spec.startsWith(".")) packages.add(spec);
    }
  }
  return { modules, packages };
}

describe("frontera del arranque", () => {
  const { modules, packages } = eagerGraph();
  const own = [...modules];

  it("no arrastra los selectores de fecha, el diccionario inglés ni los barriles", () => {
    expect(own).not.toContain("shared/ui/components/DateInputs.tsx");
    expect(own).not.toContain("shared/ui/components/index.ts");
    expect(own).not.toContain("lib/i18n.en.ts");
    expect(own).not.toContain("pages/ai/index.ts");
  });

  it("no importa gráficos ni mapas de forma estática", () => {
    const heavy = [...packages].filter((name) => /^(recharts|leaflet)(\/|$)/.test(name) || name === "@mui/x-date-pickers");
    expect(heavy).toEqual([]);
  });

  it("sí monta el proveedor de fechas (ligero) y los límites de error", () => {
    expect(own).toContain("shared/ui/components/DatePickersProvider.tsx");
    expect(own).toContain("shared/errors/RouteErrorBoundary.tsx");
  });
});
