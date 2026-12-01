/**
 * Agrupa lo que cae en el mismo punto del mapa: los puestos de un mercado, las tiendas de un centro
 * comercial. Quince marcadores encima unos de otros se ven como uno solo y esconden catorce paradas;
 * uno con «15» dice la verdad. Mismo punto = mismas coordenadas a 5 decimales (~1 m).
 */
export interface PositionGroup<T> {
  position: [number, number];
  items: T[];
}

export function groupByPosition<T>(items: T[], positionOf: (item: T) => [number, number] | null): PositionGroup<T>[] {
  const groups = new Map<string, PositionGroup<T>>();
  for (const item of items) {
    const position = positionOf(item);
    if (!position) continue;
    const key = `${position[0].toFixed(5)},${position[1].toFixed(5)}`;
    const group = groups.get(key);
    if (group) group.items.push(item);
    else groups.set(key, { position, items: [item] });
  }
  return [...groups.values()];
}

/** «3», «3–17» si son seguidas, o «2+» (la primera, y hay más) si el orden las separa. */
export function sequenceLabel(sequences: number[]): string {
  if (sequences.length === 1) return String(sequences[0]);
  const sorted = [...sequences].sort((a, b) => a - b);
  const contiguous = sorted.every((value, index) => index === 0 || value === sorted[index - 1] + 1);
  return contiguous ? `${sorted[0]}–${sorted[sorted.length - 1]}` : `${sorted[0]}+`;
}

/** Texto de datos dentro del HTML de un tooltip de Leaflet: escapado siempre. */
export function escapeHtml(text: string): string {
  return text.replace(/[&<>"']/g, (char) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[char]!);
}

/** Los nombres de un grupo como HTML de tooltip (escapados), sin que crezca sin límite. */
export function namesList(names: string[], max = 6): string {
  const shown = names.slice(0, max).map(escapeHtml);
  if (names.length > max) shown.push(`+ ${names.length - max}`);
  return shown.join("<br>");
}
