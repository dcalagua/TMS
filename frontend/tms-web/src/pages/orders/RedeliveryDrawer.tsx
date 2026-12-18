import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Alert, Box, Button, Typography } from "@mui/material";
import { CallSplitRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import type { OrderDetailView } from "../../shared/api/ordersApi";
import { fetchOrigins } from "../../shared/api/originsApi";
import { describeApiError, describePlanningError } from "../../shared/api/problemMessages";
import {
  createRedeliveryOrder, fetchRedeliveryPreview,
  type RedeliveryPreview, type RedeliveryPreviewLine, type RedeliveryRequest,
} from "../../shared/api/rescheduleApi";
import {
  ContextCard, DataTable, FormDrawer, LoadingState, LookupField, StatusChip,
  type DataTableColumn, type LookupOption,
} from "../../shared/ui/components";
import { DetailSection, KeyFacts } from "../../shared/ui/components/DetailLayout";
import { notifySuccess, notifyWithAction } from "../../lib/ui";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { formatMoney, fmtQuantity } from "../../lib/locale";
import { tomorrowIso, validateRescheduleFields, type RescheduleFieldValues } from "./orderAttempts";
import { RescheduleFields } from "./RescheduleFields";

const LOOKUP_PAGE_SIZE = 20;

/**
 * «Reeditar»: un pedido NUEVO `<raíz>-R<n>`, enlazado al que volvió corto, con solo lo que quedó
 * pendiente. Primero se lee la vista previa (qué número tendrá y qué líneas lleva); si el backend
 * dice que no se puede (una entrega parcial sin cantidades por producto), se dice por qué y no se
 * deja enviar.
 */
export function RedeliveryDrawer({ companyId, orderId, orderNumber, onClose, onCreated, onOpenOrder }: {
  companyId: string;
  orderId: string;
  orderNumber: string;
  onClose: () => void;
  /** Tras crear la reedición, con el pedido nuevo. */
  onCreated: (child: OrderDetailView) => void;
  /** Si se da, el aviso de éxito ofrece abrir el pedido nuevo. */
  onOpenOrder?: (orderId: string) => void;
}) {
  const previewQuery = useQuery({
    queryKey: ["redelivery-preview", companyId, orderId],
    queryFn: ({ signal }) => fetchRedeliveryPreview(companyId, orderId, signal),
    retry: false,
    gcTime: 0,
  });

  return previewQuery.data ? (
    <RedeliveryForm companyId={companyId} preview={previewQuery.data} onClose={onClose}
      onCreated={onCreated} onOpenOrder={onOpenOrder} />
  ) : (
    <FormDrawer open size="md" icon={<CallSplitRounded />} title={t("Reeditar pedido")} subtitle={orderNumber} onClose={onClose}>
      {previewQuery.isError
        ? <Alert severity="error">{describeApiError(previewQuery.error as ApiError)}</Alert>
        : <LoadingState label={t("Cargando vista previa...")} />}
    </FormDrawer>
  );
}

function RedeliveryForm({ companyId, preview, onClose, onCreated, onOpenOrder }: {
  companyId: string;
  preview: RedeliveryPreview;
  onClose: () => void;
  onCreated: (child: OrderDetailView) => void;
  onOpenOrder?: (orderId: string) => void;
}) {
  const [values, setValues] = useState<RescheduleFieldValues>({ serviceDate: tomorrowIso(), reasonCode: "", note: "" });
  const [origin, setOrigin] = useState<LookupOption | null>({
    id: preview.originId, code: preview.originCode ?? preview.originId, name: preview.originName ?? preview.originCode ?? preview.originId,
  });
  const [touched, setTouched] = useState(false);
  const [saving, setSaving] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);

  const errors = validateRescheduleFields(values);
  const originMissing = origin === null;

  async function searchOrigins(term: string, signal: AbortSignal): Promise<LookupOption[]> {
    const page = await fetchOrigins({
      companyId, size: LOOKUP_PAGE_SIZE, active: true, sort: "code,asc",
      search: term === "" ? undefined : term, signal,
    });
    return page.content.map(({ id, code, name }) => ({ id, code, name }));
  }

  async function submit() {
    setTouched(true);
    setFailure(null);
    if (!preview.allowed || Object.keys(errors).length > 0 || originMissing) return;
    const request: RedeliveryRequest = {
      serviceDate: values.serviceDate,
      reasonCode: values.reasonCode as RedeliveryRequest["reasonCode"],
      note: values.note,
      // Solo viaja si cambió: sin él, el backend usa el origen del pedido.
      originId: origin && origin.id !== preview.originId ? origin.id : undefined,
    };
    setSaving(true);
    try {
      const child = await createRedeliveryOrder(companyId, preview.orderId, request);
      if (onOpenOrder) {
        notifyWithAction(t("Reedición creada"), { label: t("Abrir pedido"), onClick: () => onOpenOrder(child.id) },
          "success", child.orderNumber);
      } else {
        notifySuccess(t("Reedición creada"), child.orderNumber);
      }
      onCreated(child);
      onClose();
    } catch (error) {
      setFailure(describePlanningError(error as ApiError));
    } finally {
      setSaving(false);
    }
  }

  const columns: DataTableColumn<RedeliveryPreviewLine>[] = [
    {
      key: "material",
      header: t("Material"),
      render: (line) => (
        <Box sx={{ minWidth: 0 }}>
          <Typography variant="body2" noWrap sx={{ fontWeight: 600 }}>{line.materialCode}</Typography>
          <Typography variant="caption" color="text.secondary" noWrap>{line.materialDescription}</Typography>
        </Box>
      ),
    },
    { key: "ordered", header: t("Pedido"), numeric: true, render: (line) => `${fmtQuantity(line.ordered)} ${line.uom}` },
    { key: "delivered", header: t("Entregado"), numeric: true, render: (line) => fmtQuantity(line.delivered) },
    {
      key: "pending", header: t("Pendiente"), numeric: true,
      render: (line) => <Box component="span" sx={{ fontWeight: 700 }}>{fmtQuantity(line.pending)}</Box>,
    },
  ];

  const cod = preview.cashOnDelivery;

  return (
    <FormDrawer
      open
      size="md"
      icon={<CallSplitRounded />}
      title={t("Reeditar pedido")}
      subtitle={t("Un pedido nuevo con solo lo pendiente, enlazado a {{number}}.", { number: preview.orderNumber })}
      onClose={onClose}
      dirty={values.reasonCode !== "" || values.note.trim() !== ""}
      closeOnBackdrop={!saving}
      footer={
        <>
          <Button onClick={onClose} color="inherit" sx={{ color: "text.secondary" }} disabled={saving}>{t("Cancelar")}</Button>
          <Button variant="contained" startIcon={<CallSplitRounded />} onClick={() => void submit()}
            disabled={saving || !preview.allowed}>
            {saving ? t("Guardando...") : t("Crear reedición")}
          </Button>
        </>
      }
    >
      <Box component="form" noValidate onSubmit={(event) => { event.preventDefault(); void submit(); }}
        sx={{ display: "grid", gap: 2.5 }}>
        {failure && <Alert severity="error">{failure}</Alert>}
        {!preview.allowed && (
          <Alert severity="warning">{preview.refusal ?? t("Este pedido no se puede reeditar.")}</Alert>
        )}

        <ContextCard
          title={preview.orderNumber}
          status={<StatusChip label={enumLabel("orderStatus", preview.status)} tone="overdue" />}
          detail={t("El pedido original se conserva con su registro de entrega.")}
        />

        <KeyFacts columns={cod ? 3 : 2} items={[
          { label: t("Nuevo pedido"), value: preview.nextOrderNumber },
          { label: t("Intento"), value: preview.attempt },
          ...(cod ? [{ label: t("Saldo por cobrar"), value: formatMoney(cod.balance, cod.currency) }] : []),
        ]} />

        <DetailSection title={t("Lo pendiente")}>
          {preview.linesSource === "NONE" || preview.lines.length === 0 ? (
            <Typography variant="body2" color="text.secondary">
              {t("El pedido no tiene líneas: la reedición lleva sus cifras declaradas.")}
            </Typography>
          ) : (
            <>
              {preview.linesSource === "FULL_ORDER" && (
                <Typography variant="caption" color="text.secondary" sx={{ display: "block", mb: 1 }}>
                  {t("No se entregó nada: la reedición lleva el pedido completo.")}
                </Typography>
              )}
              <DataTable columns={columns} rows={preview.lines} rowKey={(line) => line.lineId} emptyTitle={t("Sin líneas")} />
            </>
          )}
        </DetailSection>

        <LookupField
          label={t("Origen")}
          required
          value={origin?.id ?? ""}
          selected={origin}
          onChange={setOrigin}
          search={searchOrigins}
          queryKey={["origin-lookup", companyId]}
          placeholder={t("Código, nombre o referencia externa")}
          helperText={t("Por defecto, el del pedido original. Cámbialo si la reedición sale de otro almacén.")}
          error={touched && originMissing ? t("Este campo es obligatorio") : undefined}
          disabled={saving || !preview.allowed}
        />

        <RescheduleFields values={values} onChange={setValues} errors={touched ? errors : {}}
          disabled={saving || !preview.allowed} />
      </Box>
    </FormDrawer>
  );
}
