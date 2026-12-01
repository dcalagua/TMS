import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { DataTable, type DataTableColumn } from "./index";

/**
 * E3: una tabla sin paginar con miles de filas no puede montar miles de filas. Por encima de 200
 * se pinta por ventanas; por debajo, entera, como siempre. Y un refresco fallido con datos ya
 * cargados deja la lista a la vista con un aviso, en vez de cambiarla por un error.
 */

interface Row { id: string; name: string }
const columns: DataTableColumn<Row>[] = [{ key: "name", header: "Nombre", render: (row) => row.name }];
const make = (n: number): Row[] => Array.from({ length: n }, (_, i) => ({ id: String(i), name: `Fila ${i}` }));

describe("DataTable", () => {
  it("pinta entera una lista de hasta 200 filas", () => {
    render(<DataTable columns={columns} rows={make(200)} rowKey={(row) => row.id} caption="t" />);
    expect(screen.getByText("Fila 199")).toBeInTheDocument();
  });

  it("con más de 200 filas pinta solo una ventana, y la barra de scroll sigue midiendo la lista entera", () => {
    const { container } = render(<DataTable columns={columns} rows={make(5000)} rowKey={(row) => row.id} caption="t" />);
    const bodyRows = container.querySelectorAll("tbody tr:not([aria-hidden])");
    expect(bodyRows.length).toBeGreaterThan(0);
    expect(bodyRows.length).toBeLessThan(100);
    expect(screen.getByText("Fila 0")).toBeInTheDocument();
    expect(screen.queryByText("Fila 4999")).toBeNull();
    const spacer = container.querySelector("tbody tr[aria-hidden]") as HTMLElement;
    expect(parseInt(spacer.style.height, 10)).toBeGreaterThan(100_000);
  });

  it("un refresco fallido con filas cargadas las conserva, con el aviso y Reintentar", () => {
    render(<DataTable columns={columns} rows={make(3)} rowKey={(row) => row.id} caption="t"
      error="Ocurrió un error de nuestro lado." onRetry={() => undefined} />);
    expect(screen.getByText("Fila 2")).toBeInTheDocument();
    expect(screen.getByText(/Mostrando los últimos datos cargados/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Reintentar" })).toBeInTheDocument();
  });

  it("sin filas, el error ocupa el panel", () => {
    render(<DataTable columns={columns} rows={[]} rowKey={(row) => row.id} caption="t" error="Sin conexión." onRetry={() => undefined} />);
    expect(screen.getByText("Algo salió mal")).toBeInTheDocument();
    expect(screen.queryByRole("table")).toBeNull();
  });
});
