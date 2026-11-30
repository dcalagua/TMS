import { useQuery } from "@tanstack/react-query";
import { Box, Chip, Typography } from "@mui/material";
import { HubRounded } from "@mui/icons-material";
import { fetchOrderSource } from "../../shared/api/orderConnectorsApi";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { PLATFORM_LABEL } from "../settings/orderConnectors";

interface Props {
  companyId: string;
  orderId: string;
}

/**
 * De qué tienda u Odoo llegó el pedido (ADR-038): el conector y el número que la plataforma le da. Nada
 * si lo creó una persona o la API; nada tampoco si la cuenta no puede leerlo - es contexto, no un dato
 * del que dependa trabajar el pedido.
 */
export function OrderSourceConnector({ companyId, orderId }: Props) {
  const sourceQuery = useQuery({
    queryKey: ["order-source", companyId, orderId],
    queryFn: ({ signal }) => fetchOrderSource(companyId, orderId, signal),
    enabled: companyId !== "" && orderId !== "",
    retry: false,
  });
  const source = sourceQuery.data?.[0];
  if (!source) return null;

  return (
    <Box
      data-testid="order-source-connector"
      sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap", px: 1.5, py: 1, border: "1px solid",
        borderColor: "divider", borderRadius: 1 }}
    >
      <HubRounded fontSize="small" color="action" />
      <Typography variant="body2" sx={{ fontWeight: 600 }}>{t("Llegó por conector")}</Typography>
      <Chip size="small" label={`${PLATFORM_LABEL[source.connectorType]} · ${source.connectorName}`} />
      <Typography variant="body2">
        {t("Pedido {{number}} en la plataforma", { number: source.externalNumber ?? source.externalId })}
      </Typography>
      <Typography variant="caption" color="text.secondary" sx={{ fontFamily: "monospace" }}>
        id {source.externalId}
      </Typography>
      <Typography variant="caption" color="text.secondary">
        {t("Último evento {{when}}", { when: fmtDateTime(source.lastReceivedAt) })}
      </Typography>
    </Box>
  );
}
