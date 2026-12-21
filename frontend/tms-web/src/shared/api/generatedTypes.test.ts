import { describe, expect, it } from "vitest";

/**
 * EBIM F-02 (ADR-049): los tipos de la API se generan desde el contrato, nunca se escriben a mano.
 *
 * Recorre los clientes de `src/shared/api` y falla si un tipo exportado no sale del contrato: un alias de
 * `Schemas[...]` o de `Query<...>`, o un tipo construido sobre otro que ya sale de él (`OrderView['status']`,
 * `Omit<...> & { ... }`, una lista `as const satisfies readonly X[]`). Lo que de verdad es del cliente - un
 * formulario con archivos, las opciones del cliente HTTP, un texto que el contrato no acota - se nombra abajo
 * con su motivo. Un tipo nuevo de la API se declara así:
 *
 *     export type ZoneView = Schemas['ZoneView']
 *
 * Ver docs/frontend/API_TYPES.md.
 */

const RAW = import.meta.glob(["./*.ts", "!./*.test.ts", "!./api.gen.ts"], {
  query: "?raw", import: "default", eager: true,
}) as Record<string, string>;

const MULTIPART = "estado de un formulario multipart con archivos (también en la cola sin conexión); los nombres "
  + "de sus partes los fija su prueba";

/** Lo que no es del contrato, y por qué. */
const CLIENT_ONLY: Record<string, string> = {
  ApiPath: "ayuda de tipos sobre `paths` (schemas.ts)",
  RequestOptions: "las opciones del cliente HTTP",
  DownloadedFile: "un fichero descargado (blob y nombre), no un JSON",
  ConnectivitySnapshot: "el estado de la red del navegador",
  DispatchAction: "la decisión de la pantalla de despacho",
  PortalStopTransition: "un segmento de la ruta (`/stops/{id}/arrive`), no un cuerpo",
  MaterialProfileSortKey: "las claves que admite `sort`; el contrato lo publica como texto",
  PlanningEngineName: "el motor viaja como texto en el contrato (`PlanningActionRequest.engine`)",
  ExecutionSummaryGroupBy: "`groupBy` es texto en el contrato",
  DiscrepancySeverity: "`severity` es texto en el contrato: el catálogo crece",
  ReleaseRefusal: "miembros de extensión del 409; el contrato publica los comunes de `ApiProblem`",
  MessageInput: MULTIPART,
  LoadCheckInput: MULTIPART,
  LoadCheckDiscrepancyInput: "un elemento de `discrepancies`, que viaja como JSON en una parte de texto",
  PortalReportInput: MULTIPART,
  PortalDeliveryInput: MULTIPART,
  PortalCollectionInput: MULTIPART,
  AnalyzeOptions: "opciones de una subida multipart; `mapping` viaja como JSON en una parte de texto",
  DrivinComparisonOptions: "opciones de una subida multipart; `mapping` viaja como JSON en una parte de texto",
};

/** Lo que nombra el código generado directamente. */
const GENERATED = /Schemas\[|Query<|components\[|paths\[/;

interface Declaration {
  file: string;
  name: string;
  kind: "interface" | "type";
  text: string;
}

/** Hasta la primera línea en blanco, o la siguiente declaración, comentario o función a la izquierda. */
function block(source: string, start: number): string {
  const rest = source.slice(start);
  const end = rest.slice(1).search(/\n(?=\n|export |\/\*\*|function |const |\/\/)/);
  return end < 0 ? rest : rest.slice(0, end + 1);
}

function declarations(): Declaration[] {
  const found: Declaration[] = [];
  for (const [path, source] of Object.entries(RAW)) {
    for (const match of source.matchAll(/^export (interface|type) (\w+)/gm)) {
      found.push({
        file: path.replace(/^\.\//, ""),
        name: match[2],
        kind: match[1] as Declaration["kind"],
        text: block(source, match.index),
      });
    }
  }
  return found;
}

function constants(): Map<string, string> {
  const found = new Map<string, string>();
  for (const source of Object.values(RAW)) {
    for (const match of source.matchAll(/^export const (\w+)\b/gm)) found.set(match[1], block(source, match.index));
  }
  return found;
}

/** Los tipos que salen del contrato: los que lo nombran, y los que nombran a uno de ellos, hasta el punto fijo. */
function generatedNames(all: Declaration[]): Set<string> {
  const consts = constants();
  const generated = new Set<string>();
  const mentionsGenerated = (text: string) =>
    GENERATED.test(text) || [...generated].some((name) => new RegExp(`\\b${name}\\b`).test(text));
  let changed = true;
  while (changed) {
    changed = false;
    for (const declaration of all) {
      if (declaration.kind !== "type" || generated.has(declaration.name)) continue;
      const right = declaration.text.slice(declaration.text.indexOf("=") + 1);
      // `(typeof LIST)[number]` es del contrato cuando la lista se comprueba contra él con `satisfies`.
      const checkedList = [...right.matchAll(/typeof (\w+)/g)].some(([, name]) => {
        const list = consts.get(name) ?? "";
        return list.includes("satisfies") && mentionsGenerated(list.slice(list.indexOf("satisfies")));
      });
      if (checkedList || mentionsGenerated(right)) {
        generated.add(declaration.name);
        changed = true;
      }
    }
  }
  return generated;
}

describe("tipos de la API generados desde el contrato (F-02)", () => {
  const all = declarations();
  const generated = generatedNames(all);

  it("encuentra los clientes", () => {
    expect(all.length).toBeGreaterThan(300);
    expect(generated.has("ZoneView")).toBe(true);
  });

  it("ningún tipo de la API se escribe a mano", () => {
    const handWritten = all
      .filter((declaration) => !generated.has(declaration.name) && !(declaration.name in CLIENT_ONLY))
      .map((declaration) => `${declaration.file}: ${declaration.kind} ${declaration.name}`);
    expect(handWritten, "Aliásalo del contrato (`Schemas['X']`, `Query<'/ruta'>`) o, si es del cliente, "
      + "nómbralo en CLIENT_ONLY con su motivo").toEqual([]);
  });

  it("la lista de lo que es del cliente no guarda nombres de más", () => {
    const declared = new Set(all.map((declaration) => declaration.name));
    const stale = Object.keys(CLIENT_ONLY).filter((name) => !declared.has(name) || generated.has(name));
    expect(stale, "Ya no existe o ya sale del contrato: quítalo de CLIENT_ONLY").toEqual([]);
  });
});
