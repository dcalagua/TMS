import type { ReactNode } from "react";
import { Link as RouterLink } from "react-router-dom";
import { useQueries, useQuery } from "@tanstack/react-query";
import { Box, Button, Card, CircularProgress, IconButton, Stack, Tooltip, Typography } from "@mui/material";
import {
  CheckCircleRounded, ErrorRounded, PauseCircleRounded, RefreshRounded, WarningAmberRounded,
} from "@mui/icons-material";
import { fetchGpsConnections } from "../../shared/api/gpsProvidersApi";
import { fetchIntegrationClients, fetchIntegrationHealth, fetchWebhookSubscriptions } from "../../shared/api/integrationsApi";
import { fetchOrderConnectorEvents, fetchOrderConnectors } from "../../shared/api/orderConnectorsApi";
import { t } from "../../lib/i18n";
import { R } from "../../theme";
import {
  apiInboundItem, connectorItem, gpsItem, outboundItem, worstLevel, type MonitorItem, type MonitorLevel,
} from "./integrationMonitor";

export type IntegrationTab = "inbound" | "connectors" | "outbound";

const REFRESH_MS = 60_000;

const LEVEL: Record<MonitorLevel, { color: string; icon: ReactNode; label: () => string }> = {
  error: { color: "error.main", icon: <ErrorRounded />, label: () => t("Requiere atención") },
  warn: { color: "warning.main", icon: <WarningAmberRounded />, label: () => t("Revisar") },
  ok: { color: "success.main", icon: <CheckCircleRounded />, label: () => t("Funcionando") },
  off: { color: "text.disabled", icon: <PauseCircleRounded />, label: () => t("Apagado") },
};

/**
 * «¿Está todo funcionando?»: cada cosa conectada a la empresa con su semáforo, qué pasa y qué hacer.
 * Se actualiza solo cada minuto. Lee lo que el backend ya publica; no escribe nada.
 */
export function IntegrationMonitorPanel({ companyId, canReadInbound, canReadOutbound, onOpenTab }: {
  companyId: string;
  canReadInbound: boolean;
  canReadOutbound: boolean;
  onOpenTab: (tab: IntegrationTab) => void;
}) {
  const common = { enabled: companyId !== "", refetchInterval: REFRESH_MS, staleTime: 30_000 } as const;
  const health = useQuery({
    queryKey: ["integration-monitor", companyId, "health"],
    queryFn: ({ signal }) => fetchIntegrationHealth(companyId, signal),
    ...common, enabled: common.enabled && canReadOutbound,
  });
  const clients = useQuery({
    queryKey: ["integration-monitor", companyId, "clients"],
    queryFn: ({ signal }) => fetchIntegrationClients(companyId, { size: 100 }, signal),
    ...common, enabled: common.enabled && canReadInbound,
  });
  const subscriptions = useQuery({
    queryKey: ["integration-monitor", companyId, "subscriptions"],
    queryFn: ({ signal }) => fetchWebhookSubscriptions(companyId, { size: 100 }, signal),
    ...common, enabled: common.enabled && canReadOutbound,
  });
  const connectors = useQuery({
    queryKey: ["integration-monitor", companyId, "connectors"],
    queryFn: ({ signal }) => fetchOrderConnectors(companyId, signal),
    ...common, enabled: common.enabled && canReadInbound,
  });
  const gps = useQuery({
    queryKey: ["integration-monitor", companyId, "gps"],
    queryFn: ({ signal }) => fetchGpsConnections(companyId, signal),
    ...common, enabled: common.enabled && canReadInbound,
  });
  const enabledConnectors = (connectors.data ?? []).filter((connector) => connector.enabled);
  const failedEvents = useQueries({
    queries: enabledConnectors.map((connector) => ({
      queryKey: ["integration-monitor", companyId, "connector-failed", connector.id],
      queryFn: ({ signal }: { signal?: AbortSignal }) =>
        fetchOrderConnectorEvents(companyId, connector.id, { page: 0, size: 1, status: "FAILED" }, signal),
      ...common,
    })),
  });

  const now = new Date();
  const inbound: MonitorItem[] = [];
  if (canReadInbound) {
    inbound.push(apiInboundItem(health.data ?? null, clients.data?.content ?? null, now));
    (connectors.data ?? []).forEach((connector) => {
      const index = enabledConnectors.findIndex((candidate) => candidate.id === connector.id);
      inbound.push(connectorItem(connector, index >= 0 ? failedEvents[index]?.data?.totalElements ?? 0 : 0, now));
    });
  }
  const outbound: MonitorItem[] = canReadOutbound ? [outboundItem(health.data ?? null, subscriptions.data?.content ?? null, now)] : [];
  const gpsItems: MonitorItem[] = canReadInbound ? (gps.data ?? []).map((connection) => gpsItem(connection, now)) : [];

  const all = [...inbound, ...outbound, ...gpsItems];
  const overall = worstLevel(all.map((item) => item.level));
  const problems = all.filter((item) => item.level === "error").length;
  const warnings = all.filter((item) => item.level === "warn").length;
  const loading = [health, clients, subscriptions, connectors, gps].some((query) => query.isPending && query.fetchStatus === "fetching");
  const fetching = [health, clients, subscriptions, connectors, gps].some((query) => query.isFetching);
  const refetchAll = () => { void health.refetch(); void clients.refetch(); void subscriptions.refetch(); void connectors.refetch(); void gps.refetch(); };

  const headline = overall === "error"
    ? t("{{n}} integración(es) con problemas", { n: problems })
    : overall === "warn"
      ? t("Todo funciona, con {{n}} aviso(s) para revisar", { n: warnings })
      : overall === "ok" ? t("Todo funcionando") : t("No hay integraciones activas");

  return (
    <Stack spacing={2.5}>
      <Card variant="outlined" sx={{
        p: 2.5, borderRadius: `${R.lg}px`, display: "flex", alignItems: "center", gap: 2,
        borderColor: LEVEL[overall].color, borderWidth: 2,
      }}>
        <Box sx={{ color: LEVEL[overall].color, display: "grid", "& svg": { fontSize: 44 } }}>
          {loading ? <CircularProgress size={40} /> : LEVEL[overall].icon}
        </Box>
        <Box sx={{ flex: 1, minWidth: 0 }}>
          <Typography variant="h6" sx={{ fontWeight: 800 }}>{loading ? t("Revisando integraciones...") : headline}</Typography>
          <Typography color="text.secondary" sx={{ fontSize: 14 }}>
            {t("Qué entra a TMS, qué sale y los GPS conectados. Se actualiza solo cada minuto.")}
          </Typography>
        </Box>
        <Tooltip title={t("Actualizar ahora")}>
          <span>
            <IconButton onClick={refetchAll} disabled={fetching} aria-label={t("Actualizar ahora")}>
              {fetching ? <CircularProgress size={20} /> : <RefreshRounded />}
            </IconButton>
          </span>
        </Tooltip>
      </Card>

      {canReadInbound && (
        <MonitorSection
          title={t("Lo que entra a TMS")}
          subtitle={t("Pedidos y datos que envían tu ERP, WMS, tiendas en línea u otros sistemas.")}
          items={inbound}
          actions={(
            <>
              <Button size="small" onClick={() => onOpenTab("inbound")}>{t("Ver credenciales API")}</Button>
              <Button size="small" onClick={() => onOpenTab("connectors")}>{t("Ver tiendas y ERP")}</Button>
            </>
          )}
        />
      )}
      {canReadOutbound && (
        <MonitorSection
          title={t("Lo que sale de TMS")}
          subtitle={t("Avisos automáticos a tus otros sistemas cuando algo cambia: un despacho, una entrega...")}
          items={outbound}
          actions={<Button size="small" onClick={() => onOpenTab("outbound")}>{t("Ver avisos enviados")}</Button>}
        />
      )}
      {canReadInbound && (
        <MonitorSection
          title={t("GPS de los camiones")}
          subtitle={t("Proveedores de GPS que envían la posición de tus vehículos al mapa en vivo.")}
          items={gpsItems}
          empty={t("No hay proveedores de GPS conectados. Los camiones sin GPS comparten su ubicación desde el celular del conductor.")}
          actions={<Button size="small" component={RouterLink} to="/settings/gps-providers">{t("Ver proveedores GPS")}</Button>}
        />
      )}
    </Stack>
  );
}

function MonitorSection({ title, subtitle, items, actions, empty }: {
  title: string; subtitle: string; items: MonitorItem[]; actions: ReactNode; empty?: string;
}) {
  return (
    <Card variant="outlined" sx={{ borderRadius: `${R.lg}px` }}>
      <Box sx={{ px: 2.5, pt: 2, pb: 1.5, display: "flex", alignItems: "flex-start", gap: 2, flexWrap: "wrap" }}>
        <Box sx={{ flex: 1, minWidth: 220 }}>
          <Typography sx={{ fontWeight: 800, fontSize: 16 }}>{title}</Typography>
          <Typography color="text.secondary" sx={{ fontSize: 13.5 }}>{subtitle}</Typography>
        </Box>
        <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap" }}>{actions}</Box>
      </Box>
      <Box component="ul" sx={{ listStyle: "none", m: 0, p: 0 }}>
        {items.length === 0 ? (
          <Box component="li" sx={{ px: 2.5, py: 1.75, borderTop: "1px solid", borderColor: "divider" }}>
            <Typography color="text.secondary" sx={{ fontSize: 14 }}>{empty ?? t("Nada configurado todavía.")}</Typography>
          </Box>
        ) : items.map((item) => (
          <Box component="li" key={item.key} sx={{
            px: 2.5, py: 1.5, borderTop: "1px solid", borderColor: "divider",
            display: "grid", gridTemplateColumns: "28px minmax(0, 1fr) auto", columnGap: 1.5, alignItems: "start",
          }}>
            <Box sx={{ color: LEVEL[item.level].color, pt: "1px", "& svg": { fontSize: 24 } }}>{LEVEL[item.level].icon}</Box>
            <Box sx={{ minWidth: 0 }}>
              <Typography sx={{ fontWeight: 700, fontSize: 14.5 }}>{item.name}</Typography>
              <Typography sx={{ fontSize: 14, overflowWrap: "anywhere" }}>{item.message}</Typography>
              {item.action && (
                <Typography color="text.secondary" sx={{ fontSize: 13, mt: 0.25 }}>{item.action}</Typography>
              )}
            </Box>
            <Typography sx={{ fontSize: 12.5, fontWeight: 700, color: LEVEL[item.level].color, whiteSpace: "nowrap", pt: "2px" }}>
              {LEVEL[item.level].label()}
            </Typography>
          </Box>
        ))}
      </Box>
    </Card>
  );
}
