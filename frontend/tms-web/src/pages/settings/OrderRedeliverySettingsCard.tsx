import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, MenuItem, TextField, Typography } from "@mui/material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  REDELIVERY_MODES, fetchOrderRedeliverySettings, saveOrderRedeliverySettings, type RedeliveryMode,
} from "../../shared/api/rescheduleApi";
import { AppCard, LoadingState } from "../../shared/ui/components";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { notifyError, notifySuccess } from "../../lib/ui";

const HELP: Record<RedeliveryMode, string> = {
  REOPEN: "El pedido que volvió corto vuelve a la bolsa planificable con su mismo número. «Reeditar» queda como opción secundaria.",
  REDELIVERY_ORDER: "Se crea un pedido nuevo enlazado (-R1, -R2…) con solo lo pendiente; el original queda cerrado con su registro de entrega. «Reabrir» deja de ofrecerse.",
};

/**
 * Qué hace la empresa con una entrega fallida o parcial: reabrir el mismo pedido o crear una
 * reedición. Se guarda aparte del formulario de la empresa, con `iam.company:manage`.
 */
export function OrderRedeliverySettingsCard({ companyId, canManage }: { companyId: string; canManage: boolean }) {
  const queryClient = useQueryClient();
  const queryKey = ["order-redelivery-settings", companyId];
  const query = useQuery({
    queryKey,
    queryFn: ({ signal }) => fetchOrderRedeliverySettings(companyId, signal),
    enabled: companyId !== "",
    retry: false,
  });

  async function change(mode: RedeliveryMode) {
    try {
      const saved = await saveOrderRedeliverySettings(companyId, mode);
      queryClient.setQueryData(queryKey, saved);
      // Pedidos lee el modo por su lado (`orders.order:read`): que no espere a caducar.
      void queryClient.invalidateQueries({ queryKey: ["redelivery-mode", companyId] });
      notifySuccess(t("Configuración guardada"));
    } catch (failure) {
      notifyError(describeApiError(failure as ApiError));
    }
  }

  return (
    <AppCard title={t("Reedición de entregas fallidas")}>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
        {t("Cuando una entrega falla o llega incompleta, lo pendiente puede volver a planificarse en el mismo pedido o en un pedido de reedición nuevo, más fácil de seguir y de facturar por separado.")}
      </Typography>
      {query.isPending ? <LoadingState minHeight={60} /> : query.isError ? (
        <Alert severity="warning">{describeApiError(query.error as ApiError)}</Alert>
      ) : (
        <>
          <TextField
            select size="small" label={t("Entrega fallida o parcial")} value={query.data.redeliveryMode}
            disabled={!canManage} sx={{ minWidth: 320, maxWidth: "100%" }}
            onChange={(event) => void change(event.target.value as RedeliveryMode)}
          >
            {REDELIVERY_MODES.map((mode) => (
              <MenuItem key={mode} value={mode}>{enumLabel("redeliveryMode", mode)}</MenuItem>
            ))}
          </TextField>
          <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 1 }}>
            {t(HELP[query.data.redeliveryMode] ?? HELP.REOPEN)}
          </Typography>
        </>
      )}
    </AppCard>
  );
}
