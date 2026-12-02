import { Box, Tooltip } from "@mui/material";
import { CallSplitRounded, EventRepeatRounded, ReplyRounded } from "@mui/icons-material";
import type { OrderAttempts } from "../../shared/api/ordersApi";
import { StatusChip } from "../../shared/ui/components";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDate } from "../../lib/locale";

/**
 * Las marcas de intento de un pedido: «Reprogramado (n)», «Reeditado → PV-100-R1» y «Reedición de
 * PV-100». Ninguna es un estado: salen de `attempts`, que el backend deriva. Sin `attempts` (un
 * backend anterior) o sin nada que contar no pinta nada.
 *
 * Con `onOpenOrder`, los eslabones de la cadena abren el otro pedido.
 */
export function OrderAttemptChips({ attempts, onOpenOrder }: {
  attempts: OrderAttempts | null | undefined;
  onOpenOrder?: (orderId: string) => void;
}) {
  if (!attempts) return null;
  const { rescheduleCount, lastReschedule, redeliveryOf, redeliveredBy } = attempts;
  if (rescheduleCount <= 0 && !redeliveryOf && !redeliveredBy) return null;

  const open = (orderId: string) => (onOpenOrder ? () => onOpenOrder(orderId) : undefined);

  return (
    <Box sx={{ display: "inline-flex", gap: 0.5, flexWrap: "wrap", alignItems: "center" }}
      onClick={onOpenOrder ? (event) => event.stopPropagation() : undefined}>
      {rescheduleCount > 0 && (
        <Tooltip title={lastReschedule
          ? t("Última: {{from}} → {{to}} · {{reason}}", {
              from: fmtDate(lastReschedule.fromServiceDate),
              to: fmtDate(lastReschedule.toServiceDate),
              reason: enumLabel("rescheduleReason", lastReschedule.reasonCode),
            })
          : ""}>
          <span>
            <StatusChip icon={<EventRepeatRounded />} tone="inProgress"
              label={t("Reprogramado ({{count}})", { count: rescheduleCount })} />
          </span>
        </Tooltip>
      )}
      {redeliveredBy && (
        <StatusChip icon={<CallSplitRounded />} tone="open"
          label={t("Reeditado → {{number}}", { number: redeliveredBy.orderNumber })}
          onClick={open(redeliveredBy.id)} />
      )}
      {redeliveryOf && (
        <StatusChip icon={<ReplyRounded />} tone="neutral"
          label={t("Reedición de {{number}}", { number: redeliveryOf.orderNumber })}
          onClick={open(redeliveryOf.id)} />
      )}
    </Box>
  );
}
