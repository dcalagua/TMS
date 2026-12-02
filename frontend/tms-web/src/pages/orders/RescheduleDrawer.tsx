import { useState } from "react";
import { Alert, Box, Button, Typography } from "@mui/material";
import { EventRepeatRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import type { OrderDetailView, OrderStatus } from "../../shared/api/ordersApi";
import { describePlanningError } from "../../shared/api/problemMessages";
import {
  BULK_RESCHEDULE_MAX, bulkRescheduleOrders, rescheduleOrder,
  type BulkRescheduleResult, type RescheduleRequest,
} from "../../shared/api/rescheduleApi";
import { ContextCard, FormDrawer, StatusChip } from "../../shared/ui/components";
import { confirmDialog, notifySuccess } from "../../lib/ui";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDate } from "../../lib/locale";
import {
  tomorrowIso, validateRescheduleFields, type RescheduleFieldErrors, type RescheduleFieldValues,
} from "./orderAttempts";
import { RescheduleFields } from "./RescheduleFields";
import { RescheduleResultDrawer } from "./RescheduleResultDrawer";

/** Un pedido a reprogramar, con lo que sepa quien abre el panel. */
export interface RescheduleTarget {
  id: string;
  orderNumber: string;
  serviceDate?: string | null;
  status?: OrderStatus | null;
  /**
   * El envío ya confirmado (o listo para despacho) en que va el pedido. Sacarlo de ahí avisa al
   * almacén, así que se pregunta antes. Quien no lo sabe (la ficha del pedido) lo deja vacío y,
   * si el pedido está planificado, se avisa sin nombrar el envío.
   */
  committedShipment?: string | null;
}

/**
 * «Reprogramar»: otra fecha de servicio para uno o varios pedidos, con un motivo. Si un pedido va
 * en un viaje que aún no salió, el backend lo saca del viaje en la misma transacción. Con varios
 * pedidos usa el endpoint en bloque y, si algo no se pudo, enseña el resultado fila por fila.
 */
export function RescheduleDrawer({ companyId, orders, onClose, onRescheduled }: {
  companyId: string;
  orders: RescheduleTarget[];
  onClose: () => void;
  /** Tras cualquier cambio guardado (también uno parcial en bloque), para refrescar las listas. */
  onRescheduled: (updated?: OrderDetailView) => void;
}) {
  const single = orders.length === 1 ? orders[0] : null;
  const [values, setValues] = useState<RescheduleFieldValues>({ serviceDate: tomorrowIso(), reasonCode: "", note: "" });
  const [touched, setTouched] = useState(false);
  const [saving, setSaving] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const [result, setResult] = useState<BulkRescheduleResult | null>(null);

  if (result) return <RescheduleResultDrawer result={result} onClose={onClose} />;

  const errors: RescheduleFieldErrors = validateRescheduleFields(values, single?.serviceDate);
  const shownErrors = touched ? errors : {};
  const tooMany = orders.length > BULK_RESCHEDULE_MAX;
  const onTrip = orders.filter((order) => order.committedShipment || order.status === "PLANNED");

  async function confirmLeavingTrips(): Promise<boolean> {
    if (onTrip.length === 0) return true;
    if (single) {
      return confirmDialog({
        title: t("¿Sacar el pedido de su viaje?"),
        text: single.committedShipment
          ? t("El pedido saldrá del viaje {{shipment}} ya confirmado y se avisará al almacén.", { shipment: single.committedShipment })
          : t("El pedido está planificado y saldrá de su viaje. Si el viaje ya estaba confirmado, se avisará al almacén."),
        confirmLabel: t("Reprogramar"),
      });
    }
    return confirmDialog({
      title: t("¿Sacar los pedidos de sus viajes?"),
      text: t("{{count}} de los pedidos van en un viaje y saldrán de él. Si el viaje ya estaba confirmado, se avisará al almacén.", { count: onTrip.length }),
      confirmLabel: t("Reprogramar"),
    });
  }

  async function submit() {
    setTouched(true);
    setFailure(null);
    if (Object.keys(errors).length > 0 || tooMany || orders.length === 0) return;
    if (!(await confirmLeavingTrips())) return;

    const request: RescheduleRequest = {
      serviceDate: values.serviceDate,
      reasonCode: values.reasonCode as RescheduleRequest["reasonCode"],
      note: values.note,
    };
    setSaving(true);
    try {
      if (single) {
        const updated = await rescheduleOrder(companyId, single.id, request);
        notifySuccess(t("Pedido reprogramado"), t("{{number}} para el {{date}}", {
          number: updated.orderNumber ?? single.orderNumber, date: fmtDate(values.serviceDate),
        }));
        onRescheduled(updated);
        onClose();
        return;
      }
      const outcome = await bulkRescheduleOrders(companyId, orders.map((order) => order.id), request);
      onRescheduled();
      if (outcome.refused === 0) {
        notifySuccess(t("{{count}} pedidos reprogramados", { count: outcome.rescheduled }));
        onClose();
      } else {
        setResult(outcome);
      }
    } catch (error) {
      // Los rechazos (ya salió a ruta, la misma fecha) traen en `detail` la frase para el operador.
      setFailure(describePlanningError(error as ApiError));
    } finally {
      setSaving(false);
    }
  }

  return (
    <FormDrawer
      open
      size="sm"
      icon={<EventRepeatRounded />}
      title={single ? t("Reprogramar pedido") : t("Reprogramar {{count}} pedidos", { count: orders.length })}
      subtitle={t("Otra fecha de servicio, con su motivo. Si el pedido va en un viaje que aún no salió, sale de él.")}
      onClose={onClose}
      dirty={values.reasonCode !== "" || values.note.trim() !== ""}
      closeOnBackdrop={!saving}
      footer={
        <>
          <Button onClick={onClose} color="inherit" sx={{ color: "text.secondary" }} disabled={saving}>{t("Cancelar")}</Button>
          <Button variant="contained" startIcon={<EventRepeatRounded />} onClick={() => void submit()}
            disabled={saving || tooMany || orders.length === 0}>
            {saving ? t("Guardando...") : t("Reprogramar")}
          </Button>
        </>
      }
    >
      <Box component="form" noValidate onSubmit={(event) => { event.preventDefault(); void submit(); }}
        sx={{ display: "grid", gap: 2 }}>
        {failure && <Alert severity="error">{failure}</Alert>}
        {tooMany && (
          <Alert severity="warning">
            {t("Como mucho {{max}} pedidos por reprogramación. Reduce la selección.", { max: BULK_RESCHEDULE_MAX })}
          </Alert>
        )}
        {single ? (
          <ContextCard
            title={single.orderNumber}
            status={single.status ? <StatusChip label={enumLabel("orderStatus", single.status)} tone="neutral" /> : undefined}
            detail={[
              single.serviceDate ? t("Fecha actual {{date}}", { date: fmtDate(single.serviceDate) }) : null,
              single.committedShipment ? t("En el viaje {{shipment}}", { shipment: single.committedShipment }) : null,
            ].filter(Boolean).join(" · ") || undefined}
          />
        ) : (
          <ContextCard
            title={t("{{count}} pedidos", { count: orders.length })}
            detail={<Typography component="span" sx={{ fontSize: "inherit" }}>
              {orders.slice(0, 6).map((order) => order.orderNumber).join(", ")}
              {orders.length > 6 ? ` ${t("y {{count}} más", { count: orders.length - 6 })}` : ""}
            </Typography>}
          />
        )}
        <RescheduleFields values={values} onChange={setValues} errors={shownErrors} disabled={saving} />
      </Box>
    </FormDrawer>
  );
}
