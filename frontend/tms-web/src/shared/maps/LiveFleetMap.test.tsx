import { render } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { LiveFleetMap, type LiveMapVehicle } from "./LiveFleetMap";

/**
 * E3: el mapa en vivo se refresca cada 25 s con cientos de camiones. Un refresco no puede rehacer
 * todos los marcadores: el que no cambió conserva su nodo, el que se movió solo cambia de sitio,
 * y el que salió de ruta desaparece.
 */

const truck = (id: string, latitude: number, color = "#2e7d32"): LiveMapVehicle => ({
  id, latitude, longitude: -77.03, color, heading: 90, title: `Camión ${id}`, label: id.toUpperCase(),
});

function markers(container: HTMLElement): Element[] {
  return Array.from(container.querySelectorAll(".tms-map-truck"));
}

describe("LiveFleetMap: reconciliación de marcadores", () => {
  it("conserva el nodo de cada camión entre refrescos y solo cambia lo que cambió", () => {
    const { container, rerender } = render(<LiveFleetMap vehicles={[truck("a", -12.05), truck("b", -12.10)]} />);
    const [first, second] = markers(container);
    expect(markers(container)).toHaveLength(2);

    // Refresco: «a» igual, «b» se movió. Ninguno se recrea.
    rerender(<LiveFleetMap vehicles={[truck("a", -12.05), truck("b", -12.11)]} />);
    const after = markers(container);
    expect(after).toHaveLength(2);
    expect(after).toContain(first);
    expect(after).toContain(second);
  });

  it("rehace el icono solo cuando cambia lo que dibuja, y quita el camión que salió de ruta", () => {
    const { container, rerender } = render(<LiveFleetMap vehicles={[truck("a", -12.05), truck("b", -12.10)]} />);
    const before = markers(container)[0].innerHTML;

    rerender(<LiveFleetMap vehicles={[truck("a", -12.05, "#c62828")]} />);
    const after = markers(container);
    expect(after).toHaveLength(1);
    // Leaflet reutiliza el <div> del DivIcon; lo que cambia es el dibujo de dentro.
    expect(after[0].innerHTML).not.toBe(before);
    expect(after[0].innerHTML).toContain("#c62828");
  });
});
