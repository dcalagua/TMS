import { keepPreviousData, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Box, Button, Chip, MenuItem, TextField, Tooltip, Typography } from "@mui/material";
import {
  AddRounded, EditRounded, AutorenewRounded, BlockRounded, CheckCircleRounded, MenuBookRounded, ReplayRounded, SendRounded,
} from "@mui/icons-material";
import { IntegrationIntro } from "./IntegrationIntro";
import { DELIVERY_HINT, webhookEventLabel } from "./integrationLabels";
import type { ApiError } from "../../shared/api/httpClient";
import {
  fetchIntegrationHealth, fetchWebhookDeliveries, fetchWebhookSubscriptions, retryWebhookDelivery,
  rotateWebhookSecret,
  setWebhookSubscriptionActive,
  type WebhookDeliveryStatus, type WebhookDeliveryView,
  type WebhookSubscriptionSecretView, type WebhookSubscriptionView,
} from "../../shared/api/integrationsApi";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  ActionMenu, DataTable, Pagination, SectionHeader, StatusChip, type DataTableColumn,
} from "../../shared/ui/components";
import { confirmDialog, notifyError, notifySuccess } from "../../lib/ui";
import type { StatusTone } from "../../theme";
import { t } from "../../lib/i18n";
import { fmtDateTime, fmtQuantity } from "../../lib/locale";
import { SubscriptionDocsDrawer } from "./IntegrationDocsDrawer";
import { SecretRevealDrawer } from "./SecretRevealDrawer";
import { WebhookDeliveryDrawer } from "./WebhookDeliveryDrawer";
import { WebhookSubscriptionDrawer } from "./WebhookSubscriptionDrawer";

const PAGE_SIZE = 20;

const DELIVERY_TONE: Record<WebhookDeliveryStatus, StatusTone> = {
  PENDING: "inProgress",
  PROCESSED: "done",
  FAILED: "overdue",
};

/** El estado de un envío en palabras: el código queda en la API, no en la pantalla. */
const DELIVERY_LABEL: Record<WebhookDeliveryStatus, string> = {
  PENDING: "Pendiente",
  PROCESSED: "Entregado",
  FAILED: "Fallido",
};

interface OutboundPanelProps {
  companyId: string;
  canManage: boolean;
}

/**
 * La mitad de salida del hub: a dónde se empujan los eventos de esta empresa, y el registro de
 * lo que se entregó.
 *
 * La racha de fallos consecutivos es lo primero que se mira: no es un contador de por vida, se
 * pone a cero en cuanto algo se entrega, así que un número alto significa "esto está roto ahora",
 * no "esto falló alguna vez".
 */
export function OutboundPanel({ companyId, canManage }: OutboundPanelProps) {
  const queryClient = useQueryClient();
  const [subsPage, setSubsPage] = useState(0);
  const [deliveriesPage, setDeliveriesPage] = useState(0);
  const [subFilter, setSubFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState<WebhookDeliveryStatus | "">("");
  const [editing, setEditing] = useState<WebhookSubscriptionView | null>(null);
  const [creating, setCreating] = useState(false);
  const [secret, setSecret] = useState<WebhookSubscriptionSecretView | null>(null);
  const [openDeliveryId, setOpenDeliveryId] = useState<string | null>(null);
  const [docsFor, setDocsFor] = useState<WebhookSubscriptionView | null>(null);

  // JOB 13: una respuesta antes que una búsqueda. Los dos listados de abajo son a dónde se va
  // *después* de que esto diga dónde mirar.
  const healthQuery = useQuery({
    queryKey: ["integration-health", companyId],
    queryFn: ({ signal }) => fetchIntegrationHealth(companyId, signal),
  });

  const subsQuery = useQuery({
    queryKey: ["webhook-subscriptions", companyId, subsPage],
    queryFn: ({ signal }) => fetchWebhookSubscriptions(companyId, { page: subsPage, size: PAGE_SIZE }, signal),
    placeholderData: keepPreviousData,
  });

  const deliveriesQuery = useQuery({
    queryKey: ["webhook-deliveries", companyId, deliveriesPage, subFilter, statusFilter],
    queryFn: ({ signal }) =>
      fetchWebhookDeliveries(
        companyId,
        {
          page: deliveriesPage,
          size: PAGE_SIZE,
          subscriptionId: subFilter || undefined,
          status: statusFilter || undefined,
        },
        signal,
      ),
    placeholderData: keepPreviousData,
  });

  function refresh() {
    void queryClient.invalidateQueries({ queryKey: ["webhook-subscriptions", companyId] });
    void queryClient.invalidateQueries({ queryKey: ["webhook-deliveries", companyId] });
  }

  async function toggleActive(subscription: WebhookSubscriptionView) {
    const confirmed = await confirmDialog({
      title: subscription.active
        ? t("¿Desactivar {{name}}?", { name: subscription.name })
        : t("¿Activar {{name}}?", { name: subscription.name }),
      text: subscription.active
        ? t("Se dejan de empujar eventos a este destino. Los pendientes no se reintentan.")
        : t("Vuelve a recibir eventos desde ahora. No se reenvían los de mientras estuvo apagada."),
      confirmLabel: subscription.active ? t("Desactivar") : t("Activar"),
      dangerous: subscription.active,
    });
    if (!confirmed) return;

    try {
      await setWebhookSubscriptionActive(companyId, subscription.id, !subscription.active);
      notifySuccess(subscription.active ? t("Suscripción desactivada") : t("Suscripción activada"), subscription.name);
      refresh();
    } catch (error) {
      notifyError(t("No se pudo completar la acción"), describeApiError(error as ApiError));
    }
  }

  async function rotate(subscription: WebhookSubscriptionView) {
    const confirmed = await confirmDialog({
      title: t("¿Rotar el secreto de firma?"),
      text: t("Las entregas se firmarán con el nuevo desde ya. El receptor deja de validar hasta que lo cambie."),
      confirmLabel: t("Rotar"),
      dangerous: true,
    });
    if (!confirmed) return;

    try {
      setSecret(await rotateWebhookSecret(companyId, subscription.id));
      refresh();
    } catch (error) {
      notifyError(t("No se pudo completar la acción"), describeApiError(error as ApiError));
    }
  }

  async function retry(delivery: WebhookDeliveryView) {
    try {
      await retryWebhookDelivery(companyId, delivery.id);
      notifySuccess(t("Reintento encolado"));
      refresh();
    } catch (error) {
      notifyError(t("No se pudo completar la acción"), describeApiError(error as ApiError));
    }
  }

  const subColumns: DataTableColumn<WebhookSubscriptionView>[] = [
    {
      key: "name",
      header: t("Destino"),
      render: (sub) => (
        <Box sx={{ minWidth: 0 }}>
          <Typography variant="body2" sx={{ fontWeight: 700, lineHeight: 1.3 }}>{sub.name}</Typography>
          <Typography variant="caption" color="text.secondary" sx={{ wordBreak: "break-all" }}>
            {sub.targetUrl}
          </Typography>
        </Box>
      ),
    },
    {
      key: "events",
      header: t("Qué se le avisa"),
      render: (sub) => (
        <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.5, maxWidth: 320 }}>
          {sub.eventTypes.map((eventType) => (
            <Tooltip key={eventType} title={t("Código del evento: {{code}}", { code: eventType })}>
              <Chip size="small" variant="outlined" label={webhookEventLabel(eventType)} sx={{ fontSize: 11, height: 22 }} />
            </Tooltip>
          ))}
        </Box>
      ),
    },
    {
      key: "health",
      header: t("Funcionamiento"),
      // La racha, no el histórico: se pone a cero en cuanto algo se entrega.
      render: (sub) => (
        <Box>
          {sub.consecutiveFailures > 0 ? (
            <Typography variant="body2" sx={{ fontWeight: 800, color: "error.main" }}>
              {t("{{count}} avisos seguidos sin llegar", { count: sub.consecutiveFailures })}
            </Typography>
          ) : (
            <Typography variant="body2" color="success.main" sx={{ fontWeight: 700 }}>{t("Funciona bien")}</Typography>
          )}
          <Typography variant="caption" color="text.secondary">
            {sub.lastSuccessAt ? `${t("Último aviso recibido")}: ${fmtDateTime(sub.lastSuccessAt)}` : t("Todavía no recibió ningún aviso")}
          </Typography>
        </Box>
      ),
    },
    {
      key: "secret",
      header: t("Clave de firma"),
      // Los últimos cuatro caracteres: bastante para reconocerlo, no para firmar con él.
      render: (sub) => (
        <Typography variant="body2" sx={{ fontFamily: "monospace" }}>···{sub.secretHint}</Typography>
      ),
    },
    {
      key: "status",
      header: t("Estado"),
      render: (sub) => (
        <Box sx={{ display: "flex", gap: 0.5, flexWrap: "wrap" }}>
          <StatusChip label={sub.active ? t("Activa") : t("Inactiva")} tone={sub.active ? "done" : "cancelled"} />
          {/* Solo cuando fue eTMS quien la apagó tras fallar repetidamente. */}
          {sub.suspendedReason && (
            <Tooltip title={t("TMS la pausó porque el otro sistema no respondía: {{reason}}. Revisa el destino y vuelve a activarla.", { reason: sub.suspendedReason })}>
              <span><StatusChip label={t("Pausada por fallos")} tone="overdue" /></span>
            </Tooltip>
          )}
        </Box>
      ),
    },
  ];

  // «Documentación» solo lee: está para quien ve las suscripciones aunque no pueda gestionarlas.
  subColumns.push({
    key: "actions",
    header: t("Acciones"),
    actions: true,
    render: (sub) => (
      <ActionMenu
        items={[
          ...(canManage ? [{ key: "edit", label: t("Editar"), icon: <EditRounded />, onSelect: () => setEditing(sub) }] : []),
          { key: "docs", label: t("Documentación"), icon: <MenuBookRounded />, onSelect: () => setDocsFor(sub) },
          ...(canManage
            ? [
              { key: "rotate", label: t("Rotar secreto"), icon: <AutorenewRounded />, onSelect: () => void rotate(sub) },
              {
                key: "active",
                label: sub.active ? t("Desactivar") : t("Activar"),
                icon: sub.active ? <BlockRounded /> : <CheckCircleRounded />,
                dangerous: sub.active,
                divider: true,
                onSelect: () => void toggleActive(sub),
              },
            ]
            : []),
        ]}
      />
    ),
  });

  const deliveryColumns: DataTableColumn<WebhookDeliveryView>[] = [
    {
      key: "event", header: t("Aviso"), render: (row) => (
        <Box>
          <Typography variant="body2" sx={{ fontWeight: 600 }}>{webhookEventLabel(row.eventType)}</Typography>
          <Typography variant="caption" color="text.secondary" sx={{ fontFamily: "monospace" }}>{row.eventType}</Typography>
        </Box>
      ),
    },
    { key: "subscription", header: t("Destino"), render: (row) => row.subscriptionName },
    {
      key: "status",
      header: t("Estado"),
      render: (row) => (
        <Box sx={{ display: "flex", alignItems: "center", gap: 0.75 }}>
          <Tooltip title={DELIVERY_HINT[row.status] ? t(DELIVERY_HINT[row.status]) : ""}>
            <span><StatusChip label={t(DELIVERY_LABEL[row.status] ?? row.status)} tone={DELIVERY_TONE[row.status]} /></span>
          </Tooltip>
          {row.lastStatusCode !== null && (
            <Tooltip title={t("Código técnico de respuesta (HTTP), para soporte")}>
              <Typography variant="caption" color="text.secondary">{row.lastStatusCode}</Typography>
            </Tooltip>
          )}
        </Box>
      ),
    },
    { key: "attempts", header: t("Intentos"), numeric: true, render: (row) => fmtQuantity(row.attemptCount) },
    { key: "occurred", header: t("Cuándo pasó"), render: (row) => fmtDateTime(row.occurredAt) },
    {
      key: "next",
      header: t("Próximo intento"),
      // Solo significa algo mientras está pendiente: en las demás es ruido.
      render: (row) => row.status === "PENDING" ? fmtDateTime(row.nextAttemptAt) : "-",
    },
    { key: "error", header: t("Detalle del error"), render: (row) => row.lastError ?? "-" },
  ];

  if (canManage) {
    deliveryColumns.push({
      key: "actions",
      header: t("Acciones"),
      actions: true,
      render: (row) => (
        <ActionMenu
          items={[
            { key: "open", label: t("Ver detalle"), icon: <EditRounded />, onSelect: () => setOpenDeliveryId(row.id) },
            {
              key: "retry", label: t("Reintentar"), icon: <ReplayRounded />,
              disabled: row.status === "PROCESSED",
              onSelect: () => void retry(row),
            },
          ]}
        />
      ),
    });
  }

  const health = healthQuery.data;

  return (
    <>
      <IntegrationIntro
        icon={<SendRounded />}
        title={t("Salida: TMS avisa a tus otros sistemas cuando algo pasa")}
        when={t("Úsalo cuando tu ERP, WMS o portal de clientes necesite enterarse al instante de que un envío se despachó, se entregó o se canceló, o de que se aprobó una factura, sin consultar a TMS a cada rato.")}
      >
        {t("Cada destino es una dirección web del otro sistema (webhook) y elige de qué eventos quiere enterarse. TMS reintenta solo si el otro lado no responde; abajo ves cada aviso y si llegó.")}
      </IntegrationIntro>
      {health && (
        <>
          <SectionHeader title={t("Resumen de avisos y datos recibidos")} level={2} />
          <Box sx={{ display: "flex", flexWrap: "wrap", gap: 1, mb: 4 }}>
            {/* Pendientes no es un problema por sí solo; la EDAD sí. Mil que avanzan es sano, tres
                que esperan desde el martes no, y un contador solo no distingue una cosa de otra. */}
            <Chip
              size="small"
              variant="outlined"
              color={health.oldestPendingAt ? "warning" : "default"}
              label={health.oldestPendingAt
                ? t("{{n}} avisos en espera · el más antiguo del {{when}}", {
                    n: health.deliveriesPending, when: fmtDateTime(health.oldestPendingAt),
                  })
                : t("{{n}} avisos en espera", { n: health.deliveriesPending })}
            />
            <Chip
              size="small"
              variant="outlined"
              color={health.deliveriesFailed > 0 ? "error" : "default"}
              label={t("{{n}} avisos no llegaron (sin más reintentos)", { n: health.deliveriesFailed })}
            />
            {/* El fallo que parece silencio. Sólo se muestra cuando existe: un cero aquí sería ruido
                permanente en una pantalla que ya tiene bastante. */}
            {health.inactiveSubscriptionsWithBacklog > 0 && (
              <Chip
                size="small"
                color="warning"
                label={t("{{n}} destinos apagados con avisos acumulándose", {
                  n: health.inactiveSubscriptionsWithBacklog,
                })}
              />
            )}
            <Chip
              size="small"
              variant="outlined"
              color={health.requestsFailed > 0 ? "error" : "default"}
              label={t("Recibido en 24 h: {{ok}} bien · {{rejected}} rechazados · {{failed}} con error de TMS", {
                ok: health.requestsSucceeded,
                rejected: health.requestsRejected,
                failed: health.requestsFailed,
              })}
            />
          </Box>
        </>
      )}

      <SectionHeader
        title={t("Destinos de los avisos (suscripciones)")}
        level={2}
        actions={canManage && (
          <Button size="small" variant="contained" startIcon={<AddRounded />} onClick={() => setCreating(true)}>
            {t("Nuevo destino")}
          </Button>
        )}
      />
      <Box sx={{ mb: 4 }}>
        <DataTable
          columns={subColumns}
          rows={subsQuery.data?.content ?? []}
          total={subsQuery.data?.totalElements}
          rowKey={(sub) => sub.id}
          isLoading={subsQuery.isPending}
          error={subsQuery.isError ? describeApiError(subsQuery.error as ApiError) : null}
          onRetry={() => void subsQuery.refetch()}
          emptyTitle={t("Sin destinos")}
          emptyMessage={t("Agrega un destino para que tu ERP u otro sistema reciba avisos automáticos de TMS.")}
          footer={subsQuery.data ? <Pagination page={subsQuery.data} onPageChange={setSubsPage} /> : undefined}
        />
      </Box>

      <SectionHeader
        title={t("Avisos enviados")}
        level={2}
        actions={
          <Box sx={{ display: "flex", gap: 1 }}>
            <TextField
              select size="small" label={t("Destino")} value={subFilter}
              onChange={(e) => { setSubFilter(e.target.value); setDeliveriesPage(0); }}
              sx={{ minWidth: 200 }}
            >
              <MenuItem value="">{t("Todas")}</MenuItem>
              {(subsQuery.data?.content ?? []).map((sub) => (
                <MenuItem key={sub.id} value={sub.id}>{sub.name}</MenuItem>
              ))}
            </TextField>
            <TextField
              select size="small" label={t("Estado")} value={statusFilter}
              onChange={(e) => { setStatusFilter(e.target.value as WebhookDeliveryStatus | ""); setDeliveriesPage(0); }}
              sx={{ minWidth: 160 }}
            >
              <MenuItem value="">{t("Todos")}</MenuItem>
              <MenuItem value="PENDING">{t("Pendiente")}</MenuItem>
              <MenuItem value="PROCESSED">{t("Entregado")}</MenuItem>
              <MenuItem value="FAILED">{t("Fallido")}</MenuItem>
            </TextField>
          </Box>
        }
      />
      <DataTable
        columns={deliveryColumns}
        rows={deliveriesQuery.data?.content ?? []}
        total={deliveriesQuery.data?.totalElements}
        rowKey={(row) => row.id}
        isLoading={deliveriesQuery.isPending}
        error={deliveriesQuery.isError ? describeApiError(deliveriesQuery.error as ApiError) : null}
        onRetry={() => void deliveriesQuery.refetch()}
        emptyTitle={t("Todavía no se envió ningún aviso")}
        emptyMessage={t("Cuando ocurra un evento al que un destino esté suscrito, el aviso aparecerá aquí con su resultado.")}
        onRowClick={(row) => setOpenDeliveryId(row.id)}
        footer={deliveriesQuery.data ? <Pagination page={deliveriesQuery.data} onPageChange={setDeliveriesPage} /> : undefined}
      />

      {(creating || editing) && (
        <WebhookSubscriptionDrawer
          companyId={companyId}
          subscription={editing}
          onClose={() => { setCreating(false); setEditing(null); }}
          onCreated={(created) => {
            setCreating(false);
            setSecret(created);
            refresh();
          }}
          onUpdated={() => {
            setEditing(null);
            notifySuccess(t("Cambios guardados"));
            refresh();
          }}
        />
      )}

      {secret && (
        <SecretRevealDrawer
          title={t("Secreto de {{name}}", { name: secret.subscription.name })}
          notice={secret.notice}
          fields={[
            { label: t("Clave de firma (secreto)"), value: secret.secret, primary: true },
            { label: t("Cabecera de firma (header)"), value: secret.signatureHeader },
            { label: t("Formato firmado (payload)"), value: secret.signedPayloadFormat },
          ]}
          onClose={() => setSecret(null)}
        />
      )}

      {openDeliveryId && (
        <WebhookDeliveryDrawer
          companyId={companyId}
          deliveryId={openDeliveryId}
          onClose={() => setOpenDeliveryId(null)}
        />
      )}

      {docsFor && <SubscriptionDocsDrawer subscription={docsFor} onClose={() => setDocsFor(null)} />}
    </>
  );
}
