import { useState } from "react";
import { useSearchParams } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, Box, Button, Chip, Switch, Tab, Tabs, Tooltip, Typography } from "@mui/material";
import { EditRounded, ForumRounded, VisibilityRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  fetchCustomerNotificationSettings, saveCustomerNotificationPolicy,
  type CustomerNotificationPolicy, type CustomerNotificationPolicyRequest, type CustomerNotificationSettings,
} from "../../shared/api/customerNotificationsApi";
import { CAPABILITY } from "../../shared/api/meApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { DataTable, EmptyState, ErrorState, LoadingState, PageHeader, StatusChip, type DataTableColumn } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { notifyError, notifySuccess } from "../../lib/ui";
import { CustomerNotificationPolicyDrawer } from "./CustomerNotificationPolicyDrawer";
import { CustomerNotificationHistory } from "./CustomerNotificationHistory";
import { WhatsAppChannelPanel } from "./WhatsAppChannelPanel";
import {
  channelLabel, emailProviderLabel, eventLabel, eventTrigger, policyChannels, providerLabel, recipientRuleLabel,
  renderTemplate,
} from "./customerNotifications";

type TabKey = "policies" | "history" | "whatsapp";

/**
 * «Avisos al cliente» (ADR-032): qué mensajes recibe el cliente final, por dónde y con qué texto, y el
 * historial de lo que se envió. Las políticas son de la empresa; el proveedor (WhatsApp, Twilio o el
 * modo demostración que solo registra) lo fija el despliegue y aquí solo se informa.
 */
export function CustomerNotificationsPage() {
  const { selected, hasCapability } = useCompany();
  const companyId = selected?.id ?? "";
  const canView = hasCapability(CAPABILITY.CUSTOMER_NOTIFICATIONS_VIEW) || hasCapability(CAPABILITY.CUSTOMER_NOTIFICATIONS_MANAGE);
  const canManage = hasCapability(CAPABILITY.CUSTOMER_NOTIFICATIONS_MANAGE);
  const [searchParams, setSearchParams] = useSearchParams();
  const requested = searchParams.get("tab");
  const tab: TabKey = requested === "history" || requested === "whatsapp" ? requested : "policies";

  function setTab(next: TabKey) {
    const params = new URLSearchParams(searchParams);
    if (next === "policies") params.delete("tab"); else params.set("tab", next);
    setSearchParams(params, { replace: true });
  }

  if (!canView) {
    return (
      <EmptyState
        title={t("Sin acceso a los avisos al cliente")}
        message={t("Pide a un administrador el permiso para ver los avisos al cliente.")}
      />
    );
  }

  return (
    <>
      <PageHeader
        icon={<ForumRounded />}
        title={t("Avisos al cliente")}
        subtitle={t("Mensajes automáticos por WhatsApp, SMS o correo cuando el pedido sale, se acerca, llega y se entrega.")}
      />
      <Tabs value={tab} onChange={(_, value: TabKey) => setTab(value)} sx={{ mb: 2, borderBottom: 1, borderColor: "divider" }}>
        <Tab value="policies" label={t("Avisos")} />
        <Tab value="history" label={t("Avisos enviados")} />
        <Tab value="whatsapp" label={t("Canal WhatsApp")} />
      </Tabs>
      {tab === "policies" && <PoliciesTab companyId={companyId} canManage={canManage} />}
      {tab === "history" && <CustomerNotificationHistory companyId={companyId} canManage={canManage} />}
      {tab === "whatsapp" && <WhatsAppChannelPanel companyId={companyId} />}
    </>
  );
}

function PoliciesTab({ companyId, canManage }: { companyId: string; canManage: boolean }) {
  const queryClient = useQueryClient();
  const queryKey = ["customer-notification-settings", companyId];
  const [editing, setEditing] = useState<CustomerNotificationPolicy | null>(null);
  const [saveError, setSaveError] = useState<string | null>(null);

  const settingsQuery = useQuery({
    queryKey,
    queryFn: ({ signal }) => fetchCustomerNotificationSettings(companyId, signal),
    enabled: companyId !== "",
  });

  const save = useMutation({
    mutationFn: ({ policy, request }: { policy: CustomerNotificationPolicy; request: CustomerNotificationPolicyRequest }) =>
      saveCustomerNotificationPolicy(companyId, policy.eventType, request),
    onSuccess: (saved) => {
      queryClient.setQueryData<CustomerNotificationSettings>(queryKey, (current) => current && ({
        ...current,
        policies: current.policies.map((policy) => (policy.eventType === saved.eventType ? saved : policy)),
      }));
      void queryClient.invalidateQueries({ queryKey });
      setEditing(null);
      setSaveError(null);
      notifySuccess(t("Aviso guardado"), eventLabel(saved.eventType));
    },
    onError: (error) => {
      const message = describeApiError(error as ApiError);
      if (editing) setSaveError(message);
      else notifyError(t("No se pudo guardar el aviso"), message);
    },
  });

  function toggle(policy: CustomerNotificationPolicy, enabled: boolean) {
    save.mutate({
      policy,
      request: {
        enabled,
        channel: policy.channel,
        channels: policyChannels(policy),
        recipientRule: policy.recipientRule,
        templateBody: policy.templateBody,
        templateKey: policy.templateKey,
        includeTrackingLink: policy.includeTrackingLink,
        etaThresholdMinutes: policy.etaThresholdMinutes,
        version: policy.version,
      },
    });
  }

  if (settingsQuery.isPending) return <LoadingState label={t("Cargando los avisos...")} />;
  if (settingsQuery.isError) {
    return <ErrorState message={describeApiError(settingsQuery.error as ApiError)} onRetry={() => void settingsQuery.refetch()} />;
  }
  const settings = settingsQuery.data;

  const columns: DataTableColumn<CustomerNotificationPolicy>[] = [
    {
      key: "enabled", header: t("Activo"), width: 80,
      render: (policy) => (
        <Switch
          size="small" checked={policy.enabled} disabled={!canManage || save.isPending}
          onClick={(event) => event.stopPropagation()}
          onChange={(event) => toggle(policy, event.target.checked)}
          slotProps={{ input: { "aria-label": t("Activar «{{event}}»", { event: eventLabel(policy.eventType) }) } }}
        />
      ),
    },
    {
      key: "event", header: t("Evento"), minWidth: 220,
      render: (policy) => (
        <Box>
          <Typography variant="body2" sx={{ fontWeight: 600 }}>{eventLabel(policy.eventType)}</Typography>
          <Typography variant="caption" color="text.secondary">{eventTrigger(policy.eventType)}</Typography>
        </Box>
      ),
    },
    {
      key: "channel", header: t("Canales"), minWidth: 140,
      render: (policy) => (
        <Box sx={{ display: "flex", gap: 0.5, flexWrap: "wrap" }}>
          {policyChannels(policy).map((channel) => (
            <Chip key={channel} size="small" variant="outlined" label={channelLabel(channel)} />
          ))}
        </Box>
      ),
    },
    { key: "recipient", header: t("Destinatario"), minWidth: 180, render: (policy) => recipientRuleLabel(policy.recipientRule) },
    {
      key: "template", header: t("Mensaje"), minWidth: 260,
      render: (policy) => (
        <Tooltip title={renderTemplate(policy.templateBody, settings.placeholders)}>
          <Typography variant="body2" color="text.secondary" sx={{
            display: "-webkit-box", WebkitLineClamp: 2, WebkitBoxOrient: "vertical", overflow: "hidden",
          }}>
            {policy.templateBody}
          </Typography>
        </Tooltip>
      ),
    },
    {
      key: "state", header: t("Estado"),
      render: (policy) => (policy.configured
        ? <Typography variant="caption" color="text.secondary">{t("Guardado {{when}}", { when: fmtDateTime(policy.updatedAt) })}</Typography>
        : <Chip size="small" variant="outlined" label={t("Texto sugerido")} />),
    },
    {
      key: "actions", header: "", actions: true,
      render: (policy) => (
        <Button size="small" startIcon={canManage ? <EditRounded /> : <VisibilityRounded />}
          onClick={(event) => { event.stopPropagation(); setSaveError(null); setEditing(policy); }}>
          {canManage ? t("Editar") : t("Ver")}
        </Button>
      ),
    },
  ];

  return (
    <Box>
      <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap", alignItems: "center", mb: 2 }}>
        <StatusChip
          label={providerLabel(settings.provider)}
          tone={settings.provider === "LOG" ? "inProgress" : settings.providerReady ? "done" : "overdue"}
        />
        {settings.provider !== "LOG" && !settings.providerReady && (
          <Typography variant="caption" color="error">{t("El proveedor no está configurado: los avisos quedarán fallidos.")}</Typography>
        )}
        <StatusChip
          label={emailProviderLabel(settings.emailProvider ?? "LOG")}
          tone={(settings.emailProvider ?? "LOG") === "LOG" ? "inProgress" : settings.emailProviderReady ? "done" : "overdue"}
        />
        {settings.emailProvider === "MAILHUB" && !settings.emailProviderReady && (
          <Typography variant="caption" color="error">{t("MailHub no está configurado: los avisos por correo quedarán fallidos.")}</Typography>
        )}
        {!settings.dispatchEnabled && (
          <StatusChip label={t("Envío en pausa en este servidor")} tone="neutral" />
        )}
      </Box>
      {!canManage && (
        <Alert severity="info" sx={{ mb: 2 }}>{t("Puedes ver los avisos, pero no cambiarlos.")}</Alert>
      )}
      <DataTable
        columns={columns}
        rows={settings.policies}
        rowKey={(policy) => policy.eventType}
        onRowClick={(policy) => { setSaveError(null); setEditing(policy); }}
        caption={t("Avisos al cliente por evento")}
      />
      <Typography variant="caption" color="text.secondary" component="p" sx={{ mt: 1.5 }}>
        {t("Un aviso apagado no se envía. Los mensajes nunca muestran precios, la placa completa ni el teléfono del conductor.")}
      </Typography>

      <CustomerNotificationPolicyDrawer
        key={editing ? `${editing.eventType}-${editing.version ?? "new"}` : "closed"}
        open={editing !== null}
        policy={editing}
        placeholders={settings.placeholders}
        readOnly={!canManage}
        saving={save.isPending}
        error={saveError}
        onClose={() => setEditing(null)}
        onSave={(request) => editing && save.mutate({ policy: editing, request })}
      />
    </Box>
  );
}
