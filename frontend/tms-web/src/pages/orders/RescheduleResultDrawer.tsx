import { Box, Button, Typography } from "@mui/material";
import { CheckCircleRounded, EventRepeatRounded, WarningAmberRounded } from "@mui/icons-material";
import type { BulkRescheduleItem, BulkRescheduleResult } from "../../shared/api/rescheduleApi";
import { DataTable, FormDrawer, StatusChip, type DataTableColumn } from "../../shared/ui/components";
import { DetailSection, KeyFacts, VerdictBanner } from "../../shared/ui/components/DetailLayout";
import { t } from "../../lib/i18n";
import { fmtDate } from "../../lib/locale";

/**
 * El resultado de una reprogramación en bloque, pedido por pedido (espejo de
 * `BulkReleaseResultDrawer`). Un 207 deja reprogramado lo que se pudo; cada rechazo trae su frase.
 */
export function RescheduleResultDrawer({ result, onClose }: { result: BulkRescheduleResult; onClose: () => void }) {
  const columns: DataTableColumn<BulkRescheduleItem>[] = [
    {
      key: "order",
      header: t("Pedido"),
      render: (item) => <Typography variant="body2" sx={{ fontWeight: 700 }}>{item.orderNumber ?? item.orderId}</Typography>,
    },
    {
      key: "outcome",
      header: t("Resultado"),
      render: (item) => (
        <StatusChip label={item.rescheduled ? t("Reprogramado") : t("No reprogramado")}
          tone={item.rescheduled ? "done" : "overdue"} />
      ),
    },
    {
      key: "detail",
      header: t("Detalle"),
      render: (item) => {
        if (!item.rescheduled) return <Typography variant="caption">{item.message ?? "-"}</Typography>;
        return (
          <Typography variant="caption">
            {`${fmtDate(item.fromServiceDate)} → ${fmtDate(item.serviceDate)}`}
            {item.releasedFromShipment && ` · ${t("salió del viaje {{shipment}}", { shipment: item.releasedFromShipment })}`}
          </Typography>
        );
      },
    },
  ];

  const allDone = result.rescheduled === result.submitted;

  return (
    <FormDrawer
      open
      size="md"
      icon={<EventRepeatRounded />}
      title={t("Resultado de la reprogramación")}
      subtitle={t("{{done}} de {{submitted}} reprogramados", { done: result.rescheduled, submitted: result.submitted })}
      onClose={onClose}
      footer={<Button variant="contained" onClick={onClose}>{t("Cerrar")}</Button>}
    >
      <Box sx={{ display: "grid", gap: 2.5 }}>
        <VerdictBanner
          tone={allDone ? "success" : result.rescheduled === 0 ? "error" : "warning"}
          icon={allDone ? <CheckCircleRounded /> : <WarningAmberRounded />}
          title={allDone ? t("Todos reprogramados") : t("Reprogramación parcial")}
          message={allDone
            ? t("Todos los pedidos tienen la nueva fecha.")
            : t("Lo reprogramado se queda reprogramado. Los rechazos traen su motivo abajo.")}
        />

        <KeyFacts columns={3} items={[
          { label: t("Enviados"), value: result.submitted },
          { label: t("Reprogramados"), value: result.rescheduled },
          { label: t("No reprogramados"), value: result.refused },
        ]} />

        <DetailSection title={t("Pedido por pedido")}>
          <DataTable
            columns={columns}
            rows={result.results}
            rowKey={(item) => `${item.index}-${item.orderId}`}
            emptyTitle={t("Sin pedidos")}
          />
        </DetailSection>
      </Box>
    </FormDrawer>
  );
}
