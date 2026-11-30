import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { AiInsightCard } from "./AiInsightCard";

describe("la tarjeta común de la IA", () => {
  it("el texto de la IA siempre lleva el aviso de verificación, el modelo y si vino de caché", () => {
    render(<AiInsightCard title="Copiloto" aiText="Resumen del turno." model="claude-opus-5-5" cached />);
    expect(screen.getByText("Resumen del turno.")).toBeInTheDocument();
    expect(screen.getByText(/Generado por IA · verifique antes de actuar/)).toHaveTextContent("claude-opus-5-5");
    expect(screen.getByText(/Generado por IA · verifique antes de actuar/)).toHaveTextContent("en caché");
  });

  it("sin texto enseña el motivo y el contenido determinista, sin aviso de IA", () => {
    render(
      <AiInsightCard title="Copiloto" statusMessage="La IA está desactivada.">
        <p>Hallazgo por reglas</p>
      </AiInsightCard>,
    );
    expect(screen.getByText("La IA está desactivada.")).toBeInTheDocument();
    expect(screen.getByText("Hallazgo por reglas")).toBeInTheDocument();
    expect(screen.queryByText(/verifique antes de actuar/)).not.toBeInTheDocument();
  });

  it("regenerar llama al callback y se desactiva mientras carga", () => {
    const onRegenerate = vi.fn();
    const { rerender } = render(<AiInsightCard title="Copiloto" onRegenerate={onRegenerate} />);
    fireEvent.click(screen.getByRole("button", { name: "Regenerar" }));
    expect(onRegenerate).toHaveBeenCalledTimes(1);

    rerender(<AiInsightCard title="Copiloto" onRegenerate={onRegenerate} loading />);
    expect(screen.getByRole("button", { name: "Regenerar" })).toBeDisabled();
  });
});
