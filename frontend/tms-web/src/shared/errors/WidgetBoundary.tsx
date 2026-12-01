import type { ReactNode } from "react";
import { Box, Button, Typography } from "@mui/material";
import { RefreshRounded, WidgetsRounded } from "@mui/icons-material";
import { t } from "../../lib/i18n";
import { R } from "../../theme";
import { ErrorBoundary } from "./ErrorBoundary";
import { CorrelationReference } from "./RouteErrorBoundary";
import { correlationIdOf } from "./clientErrorLog";

interface WidgetBoundaryProps {
  children: ReactNode;
  /** Qué es el bloque, en minúscula y con artículo: «el mapa», «el gráfico», «el panel de IA». */
  label?: string;
  /** Para que el hueco no colapse y la pantalla no salte (el alto del mapa, p. ej.). */
  minHeight?: number | string;
  /** Cambiarlo reinicia el bloque (p. ej. el id del viaje que pinta). */
  resetKeys?: readonly unknown[];
}

/**
 * El límite de un bloque arriesgado: mapas, gráficos, paneles de IA. Un fallo dentro se queda en
 * su recuadro, con «Reintentar», y el resto de la pantalla sigue en pie.
 */
export function WidgetBoundary({ children, label, minHeight, resetKeys }: WidgetBoundaryProps) {
  return (
    <ErrorBoundary
      scope={label ?? "widget"}
      kind="widget"
      resetKeys={resetKeys}
      fallback={({ error, reset }) => (
        <Box role="status" sx={{
          minHeight, display: "grid", placeItems: "center", textAlign: "center", gap: 0.75, p: 2,
          border: "1px dashed", borderColor: "divider", borderRadius: `${R.md}px`, color: "text.secondary",
        }}>
          <Box>
            <WidgetsRounded aria-hidden sx={{ fontSize: 24, color: "text.disabled" }} />
            <Typography variant="body2" sx={{ fontWeight: 600, color: "text.primary" }}>
              {label ? t("No se pudo mostrar {{what}}.", { what: t(label) }) : t("No se pudo mostrar este bloque.")}
            </Typography>
            <Typography variant="caption" sx={{ display: "block" }}>
              {t("El resto de la pantalla sigue funcionando.")}
            </Typography>
            <CorrelationReference id={correlationIdOf(error)} />
            <Button size="small" startIcon={<RefreshRounded />} onClick={reset} sx={{ mt: 0.5 }}>
              {t("Reintentar")}
            </Button>
          </Box>
        </Box>
      )}
    >
      {children}
    </ErrorBoundary>
  );
}
