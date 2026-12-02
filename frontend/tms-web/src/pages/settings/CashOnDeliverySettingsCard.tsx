import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Alert, Box, FormControlLabel, Switch, Typography } from "@mui/material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  fetchCashOnDeliverySettings, saveCashOnDeliverySettings, type CashOnDeliverySettings,
} from "../../shared/api/collectionTasksApi";
import { AppCard, LoadingState } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { notifyError, notifySuccess } from "../../lib/ui";

const SWITCHES: { key: keyof CashOnDeliverySettings; label: string; help: string }[] = [
  {
    key: "collectOnFailedDelivery",
    label: "Permitir cobrar cuando la entrega falló",
    help: "El cliente paga aunque la mercadería no se quedó (la rechazó o no se pudo entregar). Con «Reeditar», lo cobrado reduce el saldo que pasa al pedido -R.",
  },
  {
    key: "collectWithoutDelivery",
    label: "Permitir tareas de cobro sin entrega",
    help: "Cobrar en una parada una deuda anterior —una factura, una boleta— sin entregar nada. Se gestionan en Finanzas › Tareas de cobro.",
  },
];

/**
 * «Cobranza contra entrega» (V98, ADR-046): dos interruptores de la empresa. Se guarda aparte del
 * formulario de la empresa, con `iam.company:manage`; leerlo pide `iam.company:read`. TMS registra lo
 * cobrado; no mueve dinero (D-01).
 */
export function CashOnDeliverySettingsCard({ companyId, canManage }: { companyId: string; canManage: boolean }) {
  const queryClient = useQueryClient();
  const queryKey = ["cash-on-delivery-settings", companyId];
  const [saving, setSaving] = useState(false);
  const query = useQuery({
    queryKey,
    queryFn: ({ signal }) => fetchCashOnDeliverySettings(companyId, signal),
    enabled: companyId !== "",
    retry: false,
  });

  async function change(key: keyof CashOnDeliverySettings, value: boolean) {
    if (!query.data) return;
    setSaving(true);
    try {
      const saved = await saveCashOnDeliverySettings(companyId, { ...query.data, [key]: value });
      queryClient.setQueryData(queryKey, saved);
      notifySuccess(t("Configuración guardada"));
    } catch (failure) {
      notifyError(describeApiError(failure as ApiError));
    } finally {
      setSaving(false);
    }
  }

  return (
    <AppCard title={t("Cobranza contra entrega")}>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>
        {t("Qué puede cobrar el conductor en la puerta además del pedido entregado. TMS registra lo cobrado; no mueve dinero.")}
      </Typography>
      {query.isPending ? <LoadingState minHeight={60} /> : query.isError ? (
        <Alert severity="warning">{describeApiError(query.error as ApiError)}</Alert>
      ) : (
        <Box sx={{ display: "grid", gap: 1.5 }}>
          {SWITCHES.map(({ key, label, help }) => (
            <Box key={key}>
              <FormControlLabel
                label={t(label)}
                control={(
                  <Switch checked={query.data[key]} disabled={!canManage || saving}
                    onChange={(event) => void change(key, event.target.checked)} />
                )}
                sx={{ "& .MuiFormControlLabel-label": { fontWeight: 600 } }}
              />
              <Typography variant="caption" color="text.secondary" sx={{ display: "block", ml: 6 }}>{t(help)}</Typography>
            </Box>
          ))}
        </Box>
      )}
    </AppCard>
  );
}
