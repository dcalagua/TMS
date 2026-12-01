import { Box, Chip, Tooltip, Typography } from "@mui/material";
import { InsightsRounded } from "@mui/icons-material";
import type { DelayRiskFactor, RiskBand, RiskProvenance } from "../api/delayRiskApi";
import { t } from "../../lib/i18n";
import { RISK_BAND_COLOR, bandLabel, factorText, provenanceText, riskPercent } from "./delayRisk";

export interface DelayRiskBadgeProps {
  probability: number | null;
  band: RiskBand | null;
  provenance?: RiskProvenance | null;
  sampleSize?: number | null;
  factors?: DelayRiskFactor[];
  expectedDelayMinutes?: number | null;
  size?: "small" | "medium";
}

/**
 * La insignia de riesgo de retraso (ADR-036): «72 %» en el color de su banda, con los motivos y de
 * dónde sale la cifra en el tooltip. Sin probabilidad (parada atendida, sin ventana) no pinta nada:
 * el riesgo que no se calculó no se inventa.
 */
export function DelayRiskBadge({
  probability, band, provenance = null, sampleSize = null, factors = [], expectedDelayMinutes = null, size = "small",
}: DelayRiskBadgeProps) {
  if (probability == null || band == null) return null;
  const pct = riskPercent(probability);
  const tooltip = (
    <Box sx={{ display: "grid", gap: 0.5, maxWidth: 320 }}>
      <Typography variant="caption" sx={{ fontWeight: 800 }}>
        {t("Riesgo de retraso {{pct}} %", { pct })} · {bandLabel(band)}
      </Typography>
      {factors.map((factor) => (
        <Typography key={`${factor.code}-${factor.value ?? ""}`} variant="caption" component="div">
          • {factorText(factor)}
        </Typography>
      ))}
      {expectedDelayMinutes != null && expectedDelayMinutes > 0 && (
        <Typography variant="caption" component="div">{t("Retraso esperado: {{m}} min", { m: expectedDelayMinutes })}</Typography>
      )}
      <Typography variant="caption" component="div" sx={{ opacity: 0.8 }}>{provenanceText(provenance, sampleSize)}</Typography>
      <Typography variant="caption" component="div" sx={{ opacity: 0.8 }}>
        {t("Una predicción informa: no cambia el viaje ni avisa al cliente.")}
      </Typography>
    </Box>
  );
  return (
    <Tooltip title={tooltip} arrow>
      <Chip
        size={size}
        color={RISK_BAND_COLOR[band]}
        variant={band === "LOW" ? "outlined" : "filled"}
        icon={<InsightsRounded />}
        label={`${pct} %`}
        aria-label={`${t("Riesgo de retraso {{pct}} %", { pct })} · ${bandLabel(band)}`}
        data-band={band}
        sx={{ fontWeight: 800, fontVariantNumeric: "tabular-nums" }}
      />
    </Tooltip>
  );
}
