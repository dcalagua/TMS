import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Alert, Box, FormControlLabel, Switch, Typography } from "@mui/material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { fetchAiSettings, updateAiSettings, type AiAvailability } from "../../shared/api/intelligenceApi";
import { AiInsightCard } from "../../shared/ui/AiInsightCard";
import { KeyFacts, LoadingState } from "../../shared/ui/components";
import { confirmDialog, notifyError, notifySuccess } from "../../lib/ui";
import { t } from "../../lib/i18n";
import { fmtNumber } from "../../lib/locale";

const AVAILABILITY_COPY: Record<AiAvailability, string> = {
  ENABLED: "Activa para esta empresa.",
  COMPANY_DISABLED: "Desactivada para esta empresa.",
  INSTALLATION_DISABLED: "La IA está apagada en este servidor. Puede dejarla preparada para esta empresa: se usará cuando se active.",
  NOT_CONFIGURED: "La instalación tiene la IA activada pero falta la clave del proveedor.",
  FEATURE_DISABLED: "El operador desactivó esta función de IA para toda la instalación.",
};

/**
 * La IA de la empresa (V77, ADR-035): el interruptor y el consumo del día. Fuera del formulario de
 * la empresa y con su propio permiso (`AI_SETTINGS_MANAGE`): activar la IA envía hechos de la
 * empresa a un proveedor externo y gasta dinero, que no es la misma decisión que cambiarle el nombre.
 */
export function AiSettingsCard({ companyId, canManage }: { companyId: string; canManage: boolean }) {
  const queryClient = useQueryClient();
  const [saving, setSaving] = useState(false);
  const query = useQuery({
    queryKey: ["intelligence", "settings", companyId],
    queryFn: ({ signal }) => fetchAiSettings(companyId, signal),
    enabled: companyId !== "",
    retry: false,
  });

  async function toggle(next: boolean) {
    if (next) {
      const ok = await confirmDialog({
        title: t("¿Activar la asistencia IA?"),
        text: t("Los hallazgos de la operación (sin nombres, teléfonos ni direcciones) se enviarán al proveedor de IA para redactar resúmenes y explicaciones. La IA solo recomienda: ninguna acción se ejecuta sin una persona."),
        confirmLabel: t("Activar"),
      });
      if (!ok) return;
    }
    setSaving(true);
    try {
      const saved = await updateAiSettings(companyId, next);
      queryClient.setQueryData(["intelligence", "settings", companyId], saved);
      void queryClient.invalidateQueries({ queryKey: ["intelligence", "briefing"] });
      notifySuccess(next ? t("Asistencia IA activada") : t("Asistencia IA desactivada"));
    } catch (error) {
      notifyError(t("No se pudo guardar"), describeApiError(error as ApiError));
    } finally {
      setSaving(false);
    }
  }

  const settings = query.data;
  return (
    <AiInsightCard title={t("Asistencia IA")}>
      <Typography variant="body2" color="text.secondary">
        {t("Copiloto de la torre de control y explicación de diferencias de factura. Las reglas deciden los hallazgos; la IA solo los redacta y recomienda, y una persona confirma cualquier acción.")}
      </Typography>
      {query.isPending ? (
        <LoadingState minHeight={60} />
      ) : query.isError ? (
        <Alert severity="warning">{describeApiError(query.error as ApiError)}</Alert>
      ) : settings && (
        <>
          <Box>
            <FormControlLabel
              control={(
                <Switch
                  checked={settings.companyEnabled}
                  disabled={!canManage || saving}
                  onChange={(event) => void toggle(event.target.checked)}
                />
              )}
              label={t("Usar asistencia IA en esta empresa")}
            />
            <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
              {t(AVAILABILITY_COPY[settings.availability] ?? settings.availability)}
            </Typography>
          </Box>
          <KeyFacts columns={3} items={[
            { label: t("Modelo"), value: settings.model ?? "-" },
            { label: t("Tokens usados hoy"), value: fmtNumber(settings.tokensUsedToday) },
            {
              label: t("Cupo diario"),
              value: settings.dailyTokenBudget > 0 ? fmtNumber(settings.dailyTokenBudget) : t("Sin límite"),
            },
          ]} />
        </>
      )}
    </AiInsightCard>
  );
}
