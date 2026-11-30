import { useState } from "react";
import { useSearchParams } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Box, Button, Chip, MenuItem, TextField, Tooltip, Typography } from "@mui/material";
import { ReplayRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  CUSTOMER_NOTIFICATION_EVENTS, CUSTOMER_NOTIFICATION_STATUSES, fetchCustomerNotificationSummary,
  fetchCustomerNotifications, retryCustomerNotification,
  type CustomerNotificationEvent, type CustomerNotificationStatus, type CustomerNotificationView,
} from "../../shared/api/customerNotificationsApi";
import { DataTable, DateInput, Pagination, StatusChip, type DataTableColumn } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDateTime, fmtQuantity } from "../../lib/locale";
import { confirmDialog, notifyError, notifySuccess } from "../../lib/ui";
import { channelLabel, eventLabel, skipReasonLabel, statusLabel, statusTone } from "./customerNotifications";

const PAGE_SIZE = 25;

/**
 * «Avisos enviados» (ADR-032): cada mensaje que el sistema puso en cola, con su estado, a quién (el
 * teléfono enmascarado) y el texto tal como salió. Un aviso fallido se puede reintentar; uno omitido
 * dice por qué, que casi siempre es que el pedido no tiene teléfono.
 */
export function CustomerNotificationHistory({ companyId, canManage }: { companyId: string; canManage: boolean }) {
  const queryClient = useQueryClient();
  const [searchParams, setSearchParams] = useSearchParams();
  const [status, setStatus] = useState<CustomerNotificationStatus | "">((searchParams.get("status") as CustomerNotificationStatus) ?? "");
  const [eventType, setEventType] = useState<CustomerNotificationEvent | "">("");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(PAGE_SIZE);
  const orderId = searchParams.get("orderId") ?? "";

  const listKey = ["customer-notifications", companyId, { status, eventType, from, to, orderId, page, size }];
  const listQuery = useQuery({
    queryKey: listKey,
    queryFn: ({ signal }) => fetchCustomerNotifications(companyId, { status, eventType, from, to, orderId, page, size }, signal),
    enabled: companyId !== "",
  });
  const summaryQuery = useQuery({
    queryKey: ["customer-notifications-summary", companyId],
    queryFn: ({ signal }) => fetchCustomerNotificationSummary(companyId, 7, signal),
    enabled: companyId !== "",
  });

  const retry = useMutation({
    mutationFn: (notification: CustomerNotificationView) => retryCustomerNotification(companyId, notification.id),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ["customer-notifications"] });
      void queryClient.invalidateQueries({ queryKey: ["customer-notifications-summary"] });
      notifySuccess(t("Aviso en cola de nuevo"), t("Se enviará en unos segundos."));
    },
    onError: (error) => notifyError(t("No se pudo reintentar el aviso"), describeApiError(error as ApiError)),
  });

  async function askRetry(notification: CustomerNotificationView) {
    const confirmed = await confirmDialog({
      title: t("¿Reintentar este aviso?"),
      text: t("Se volverá a enviar a {{recipient}}.", { recipient: notification.recipientMasked ?? "-" }),
      confirmLabel: t("Reintentar"),
    });
    if (confirmed) retry.mutate(notification);
  }

  function resetPage<T>(setter: (value: T) => void) {
    return (value: T) => { setter(value); setPage(0); };
  }

  function clearOrder() {
    const params = new URLSearchParams(searchParams);
    params.delete("orderId");
    setSearchParams(params, { replace: true });
    setPage(0);
  }

  const summary = summaryQuery.data;
  const columns: DataTableColumn<CustomerNotificationView>[] = [
    { key: "createdAt", header: t("Fecha"), minWidth: 130, render: (row) => fmtDateTime(row.sentAt ?? row.createdAt) },
    { key: "event", header: t("Evento"), minWidth: 150, render: (row) => eventLabel(row.eventType) },
    {
      key: "order", header: t("Pedido"), minWidth: 130,
      render: (row) => (
        <Box>
          <Typography variant="body2">{row.orderNumber ?? "-"}</Typography>
          {row.shipmentNumber && <Typography variant="caption" color="text.secondary">{row.shipmentNumber}</Typography>}
        </Box>
      ),
    },
    {
      key: "recipient", header: t("Destinatario"), minWidth: 140,
      render: (row) => (
        <Box>
          <Typography variant="body2" sx={{ fontVariantNumeric: "tabular-nums" }}>{row.recipientMasked ?? "-"}</Typography>
          <Typography variant="caption" color="text.secondary">{channelLabel(row.channel)}</Typography>
        </Box>
      ),
    },
    {
      key: "status", header: t("Estado"), minWidth: 140,
      render: (row) => (
        <Box>
          <StatusChip label={statusLabel(row.status)} tone={statusTone(row.status)} />
          {row.skipReason && (
            <Typography variant="caption" color="text.secondary" component="p">{skipReasonLabel(row.skipReason)}</Typography>
          )}
          {row.status !== "SKIPPED" && row.lastError && (
            <Tooltip title={row.lastError}>
              <Typography variant="caption" color="error" component="p" sx={{
                maxWidth: 220, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap",
              }}>
                {row.lastError}
              </Typography>
            </Tooltip>
          )}
        </Box>
      ),
    },
    {
      key: "body", header: t("Mensaje"), minWidth: 260,
      render: (row) => (
        <Tooltip title={<Box sx={{ whiteSpace: "pre-wrap" }}>{row.body}</Box>}>
          <Typography variant="body2" color="text.secondary" sx={{
            display: "-webkit-box", WebkitLineClamp: 2, WebkitBoxOrient: "vertical", overflow: "hidden",
          }}>
            {row.body}
          </Typography>
        </Tooltip>
      ),
    },
    { key: "attempts", header: t("Intentos"), numeric: true, render: (row) => fmtQuantity(row.attempts) },
    {
      key: "actions", header: "", actions: true,
      render: (row) => (canManage && row.status === "FAILED" ? (
        <Button size="small" startIcon={<ReplayRounded />} disabled={retry.isPending} onClick={() => void askRetry(row)}>
          {t("Reintentar")}
        </Button>
      ) : null),
    },
  ];

  const data = listQuery.data;

  return (
    <Box>
      <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap", mb: 2 }} aria-label={t("Últimos 7 días")} role="group">
        <Typography variant="caption" color="text.secondary" sx={{ alignSelf: "center", mr: 0.5 }}>{t("Últimos 7 días")}:</Typography>
        <StatusChip label={`${t("Enviados")}: ${fmtQuantity(summary?.sent ?? 0)}`} tone="done" />
        <StatusChip label={`${t("En cola")}: ${fmtQuantity(summary?.queued ?? 0)}`} tone="inProgress" />
        <StatusChip label={`${t("Fallidos")}: ${fmtQuantity(summary?.failed ?? 0)}`} tone="overdue" />
        <StatusChip label={`${t("Omitidos")}: ${fmtQuantity(summary?.skipped ?? 0)}`} tone="neutral" />
      </Box>

      <Box sx={{ display: "flex", gap: 1.5, flexWrap: "wrap", alignItems: "center", mb: 2 }}>
        <TextField select size="small" label={t("Estado")} value={status} sx={{ minWidth: 150 }}
          onChange={(e) => resetPage(setStatus)(e.target.value as CustomerNotificationStatus | "")}>
          <MenuItem value="">{t("Todos")}</MenuItem>
          {CUSTOMER_NOTIFICATION_STATUSES.map((value) => <MenuItem key={value} value={value}>{statusLabel(value)}</MenuItem>)}
        </TextField>
        <TextField select size="small" label={t("Evento")} value={eventType} sx={{ minWidth: 200 }}
          onChange={(e) => resetPage(setEventType)(e.target.value as CustomerNotificationEvent | "")}>
          <MenuItem value="">{t("Todos")}</MenuItem>
          {CUSTOMER_NOTIFICATION_EVENTS.map((value) => <MenuItem key={value} value={value}>{eventLabel(value)}</MenuItem>)}
        </TextField>
        <DateInput label={t("Desde")} value={from} onChange={resetPage(setFrom)} max={to || undefined} sx={{ width: 170 }} />
        <DateInput label={t("Hasta")} value={to} onChange={resetPage(setTo)} min={from || undefined} sx={{ width: 170 }} />
        {orderId && (
          <Chip label={t("Solo un pedido")} onDelete={clearOrder} size="small" />
        )}
      </Box>

      <DataTable
        columns={columns}
        rows={data?.content ?? []}
        rowKey={(row) => row.id}
        isLoading={listQuery.isPending}
        error={listQuery.isError ? describeApiError(listQuery.error as ApiError) : null}
        onRetry={() => void listQuery.refetch()}
        emptyTitle={t("Sin avisos")}
        emptyMessage={t("Cuando un aviso activo se dispare, aparecerá aquí con su estado.")}
        caption={t("Avisos enviados")}
        total={data?.totalElements}
        footer={data && data.totalElements > 0 ? (
          <Pagination page={data} onPageChange={setPage} onPageSizeChange={(next) => { setSize(next); setPage(0); }} />
        ) : undefined}
      />
    </Box>
  );
}
