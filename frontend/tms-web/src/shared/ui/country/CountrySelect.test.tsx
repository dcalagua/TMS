import { useState } from "react";
import { describe, expect, it, vi } from "vitest";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { CountrySelect } from "./CountrySelect";

function Harness({ initial, onChange }: { initial: string; onChange: (code: string) => void }) {
  const [value, setValue] = useState(initial);
  return (
    <CountrySelect
      label="País por defecto"
      value={value}
      onChange={(code) => { setValue(code); onChange(code); }}
    />
  );
}

describe("CountrySelect", () => {
  it("muestra la bandera y el nombre en español del país guardado", () => {
    render(<Harness initial="PE" onChange={() => {}} />);
    expect(screen.getByRole("combobox", { name: /País por defecto/ })).toHaveValue("Perú");
    expect(screen.getByTestId("flag-PE")).toBeInTheDocument();
  });

  it("ofrece América Latina primero, con bandera y código", async () => {
    const user = userEvent.setup();
    render(<Harness initial="" onChange={() => {}} />);
    await user.click(screen.getByRole("combobox", { name: /País por defecto/ }));
    const options = screen.getAllByRole("option");
    expect(within(options[0]).getByText("Perú")).toBeInTheDocument();
    expect(within(options[0]).getByText("PE")).toBeInTheDocument();
    expect(within(options[1]).getByText("Ecuador")).toBeInTheDocument();
    expect(within(options[0]).getByTestId("flag-PE")).toBeInTheDocument();
  });

  it("busca por nombre o por código y guarda el código ISO", async () => {
    const user = userEvent.setup();
    const onChange = vi.fn();
    render(<Harness initial="PE" onChange={onChange} />);
    const input = screen.getByRole("combobox", { name: /País por defecto/ });
    await user.clear(input);
    await user.type(input, "bolivia");
    await user.click(screen.getByRole("option", { name: /Bolivia/ }));
    expect(onChange).toHaveBeenLastCalledWith("BO");
    expect(screen.getByTestId("flag-BO")).toBeInTheDocument();

    await user.clear(input);
    await user.type(input, "EC");
    expect(screen.getByRole("option", { name: /Ecuador/ })).toBeInTheDocument();
  });

  it("un país sin bandera en el paquete se muestra con un globo, no se rompe", async () => {
    const user = userEvent.setup();
    const onChange = vi.fn();
    render(<Harness initial="" onChange={onChange} />);
    const input = screen.getByRole("combobox", { name: /País por defecto/ });
    await user.type(input, "Noruega");
    await user.click(screen.getByRole("option", { name: /Noruega/ }));
    expect(onChange).toHaveBeenLastCalledWith("NO");
    expect(screen.queryByTestId("flag-NO")).not.toBeInTheDocument();
  });
});
