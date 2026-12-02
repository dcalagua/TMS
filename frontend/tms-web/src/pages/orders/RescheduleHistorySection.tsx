import { useQuery } from "@tanstack/react-query";
import { Alert, Box, Typography } from "@mui/material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { fetchOrderReschedules } from "../../shared/api/rescheduleApi";
import { LoadingState } from "../../shared/ui/components";
import { DetailSection } from "../../shared/ui/components/DetailLayout";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDate, fmtDateTime } from "../../lib/locale";
import { R, T } from "../../theme";

/**
 * Las reprogramaciones de un pedido, de la más reciente a la más antigua: de qué fecha a cuál, por
 * qué, quién y, si iba en un viaje, de cuál salió. Es la respuesta a «¿por qué este pedido no llegó
 * el día que dijimos?».
 */
export function RescheduleHistorySection({ companyId, orderId }: { companyId: string; orderId: string }) {
  const query = useQuery({
    queryKey: ["order-reschedules", companyId, orderId],
    queryFn: ({ signal }) => fetchOrderReschedules(companyId, orderId, signal),
    retry: false,
  });

  return (
    <DetailSection title={t("Reprogramaciones")}>
      {query.isPending ? <LoadingState minHeight={60} /> : query.isError ? (
        <Alert severity="warning">{describeApiError(query.error as ApiError)}</Alert>
      ) : query.data.length === 0 ? (
        <Typography variant="body2" color="text.secondary">{t("Este pedido no se ha reprogramado.")}</Typography>
      ) : (
        <Box component="ol" sx={{ listStyle: "none", m: 0, p: 0, border: "1px solid", borderColor: "divider", borderRadius: `${R.md}px`, overflow: "hidden" }}>
          {query.data.map((entry, index) => (
            <Box component="li" key={entry.id} sx={{
              px: 1.5, py: 1, display: "grid", gap: 0.25,
              borderTop: index === 0 ? 0 : "1px solid", borderColor: "divider",
            }}>
              <Box sx={{ display: "flex", gap: 1, alignItems: "baseline", flexWrap: "wrap" }}>
                <Typography variant="body2" sx={{ fontWeight: 700, fontVariantNumeric: "tabular-nums" }}>
                  {`${fmtDate(entry.fromServiceDate)} → ${fmtDate(entry.toServiceDate)}`}
                </Typography>
                <Typography variant="body2" sx={{ fontWeight: 600 }}>{enumLabel("rescheduleReason", entry.reasonCode)}</Typography>
              </Box>
              {entry.note && <Typography variant="body2" color="text.secondary">{entry.note}</Typography>}
              <Typography sx={{ fontSize: T.micro + 0.5, color: "text.secondary" }}>
                {[
                  fmtDateTime(entry.createdAt),
                  entry.createdBy,
                  entry.releasedShipmentNumber
                    ? t("salió del viaje {{shipment}}", { shipment: entry.releasedShipmentNumber })
                    : null,
                ].filter(Boolean).join(" · ")}
              </Typography>
            </Box>
          ))}
        </Box>
      )}
    </DetailSection>
  );
}
