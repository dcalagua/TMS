import { keepPreviousData, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Box, Button, MenuItem, TextField, Tooltip, Typography } from "@mui/material";
import {
  AddRounded, EditRounded, HubRounded, ListAltRounded, PauseCircleRounded, PlayCircleRounded, ReplayRounded,
  SyncRounded, WifiTetheringRounded,
} from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  CONNECTOR_EVENT_STATUSES, fetchOrderConnectorEvents, fetchOrderConnectors, isPulled, retryOrderConnectorEvent,
  setOrderConnectorEnabled, syncOrderConnector, testOrderConnector,
  type ConnectorEventStatus, type OrderConnectorEventView, type OrderConnectorView,
} from "../../shared/api/orderConnectorsApi";
import {
  ActionMenu, DataTable, FormDrawer, Pagination, SectionHeader, StatusChip, type DataTableColumn,
} from "../../shared/ui/components";
import { confirmDialog, notifyError, notifySuccess } from "../../lib/ui";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { OrderConnectorDrawer } from "./OrderConnectorDrawer";
import { IntegrationIntro } from "./IntegrationIntro";
import { EVENT_LABEL, EVENT_TONE, PLATFORM_LABEL } from "./orderConnectors";

const PAGE_SIZE = 25;

interface Props {
  companyId: string;
  canManage: boolean;
}

/**
 * «Conectores de pedidos» (ADR-038): las tiendas y los Odoo de los que entran pedidos solos, con su
 * estado, su último evento y, por conector, el registro de lo que llegó y qué hizo TMS con ello.
 */
export function OrderConnectorsPanel({ companyId, canManage }: Props) {
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState<OrderConnectorView | null>(null);
  const [creating, setCreating] = useState(false);
  const [eventsOf, setEventsOf] = useState<OrderConnectorView | null>(null);

  const connectorsQuery = useQuery({
    queryKey: ["order-connectors", companyId],
    queryFn: ({ signal }) => fetchOrderConnectors(companyId, signal),
  });

  function refresh() {
    void queryClient.invalidateQueries({ queryKey: ["order-connectors", companyId] });
    void queryClient.invalidateQueries({ queryKey: ["order-connector-events", companyId] });
  }

  async function toggle(connector: OrderConnectorView) {
    if (connector.enabled) {
      const confirmed = await confirmDialog({
        title: t("¿Desactivar {{name}}?", { name: connector.name }),
        text: isPulled(connector.type)
          ? t("TMS deja de leer {{platform}} hasta que lo vuelvas a activar. Lo que cambie mientras tanto se lee después.",
            { platform: PLATFORM_LABEL[connector.type] })
          : t("TMS rechaza los webhooks de la tienda mientras esté desactivado; la tienda los reintenta durante unas horas."),
        confirmLabel: t("Desactivar"),
        dangerous: true,
      });
      if (!confirmed) return;
    }
    try {
      await setOrderConnectorEnabled(companyId, connector, !connector.enabled);
      notifySuccess(connector.enabled ? t("Conector desactivado") : t("Conector activado"), connector.name);
      refresh();
    } catch (error) {
      notifyError(t("No se pudo completar la acción"), describeApiError(error as ApiError));
    }
  }

  async function test(connector: OrderConnectorView) {
    try {
      const result = await testOrderConnector(companyId, connector.id);
      const detail = result.pendingDeliveries == null ? result.message
        : `${result.message} ${t("Entregas pendientes: {{n}}.", { n: result.pendingDeliveries })}`;
      if (result.ok) notifySuccess(t("Conexión correcta"), detail);
      else notifyError(t("La prueba no pasó"), detail);
    } catch (error) {
      notifyError(t("No se pudo probar el conector"), describeApiError(error as ApiError));
    }
  }

  async function sync(connector: OrderConnectorView) {
    try {
      const result = await syncOrderConnector(companyId, connector.id);
      if (result.error) {
        notifyError(t("La sincronización falló"), result.error);
      } else {
        notifySuccess(t("Sincronización terminada"), t(
          "Leídas {{read}}: {{created}} creadas, {{updated}} actualizadas, {{held}} retenidas, {{failed}} fallidas.",
          { read: result.read, created: result.created, updated: result.updated, held: result.held, failed: result.failed },
        ));
      }
      refresh();
    } catch (error) {
      notifyError(t("No se pudo sincronizar"), describeApiError(error as ApiError));
    }
  }

  const columns: DataTableColumn<OrderConnectorView>[] = [
    {
      key: "name",
      header: t("Conector"),
      render: (connector) => (
        <Box sx={{ minWidth: 0 }}>
          <Typography variant="body2" sx={{ fontWeight: 700, lineHeight: 1.3 }}>{connector.name}</Typography>
          <Typography variant="caption" color="text.secondary">
            {PLATFORM_LABEL[connector.type]} · <Box component="span" sx={{ fontFamily: "monospace" }}>{connector.externalSource}</Box>
          </Typography>
        </Box>
      ),
    },
    { key: "origin", header: t("Almacén de salida"), render: (connector) => connector.originCode ?? "-" },
    {
      key: "status",
      header: t("Estado"),
      render: (connector) => (
        <Box sx={{ display: "flex", gap: 0.5, flexWrap: "wrap" }}>
          <StatusChip label={connector.enabled ? t("Activo") : t("Inactivo")} tone={connector.enabled ? "done" : "cancelled"} />
          {!connector.keyConfigured && (
            <Tooltip title={t("Falta la clave de la tienda o del ERP: abre «Configurar» y pégala para que los pedidos empiecen a llegar.")}>
              <span><StatusChip label={t("Falta la clave")} tone="overdue" /></span>
            </Tooltip>
          )}
          {connector.lastPollError && (
            <Tooltip title={t("La última lectura falló: {{error}}", { error: connector.lastPollError })}>
              <span><StatusChip label={t("No se pudo leer")} tone="overdue" /></span>
            </Tooltip>
          )}
        </Box>
      ),
    },
    {
      key: "last",
      header: t("Último pedido recibido"),
      render: (connector) => (
        <Box>
          <Typography variant="body2">{connector.lastEventAt ? fmtDateTime(connector.lastEventAt) : t("Nunca")}</Typography>
          {isPulled(connector.type) && connector.lastPolledAt && (
            <Typography variant="caption" color="text.secondary">
              {t("Última revisión {{when}}", { when: fmtDateTime(connector.lastPolledAt) })}
            </Typography>
          )}
        </Box>
      ),
    },
    {
      key: "actions",
      header: t("Acciones"),
      actions: true,
      render: (connector) => (
        <ActionMenu
          items={[
            { key: "events", label: t("Registro de eventos"), icon: <ListAltRounded />, onSelect: () => setEventsOf(connector) },
            ...(canManage
              ? [
                { key: "edit", label: t("Configurar"), icon: <EditRounded />, onSelect: () => setEditing(connector) },
                { key: "test", label: t("Probar conexión"), icon: <WifiTetheringRounded />, onSelect: () => void test(connector) },
                ...(isPulled(connector.type)
                  ? [{ key: "sync", label: t("Sincronizar ahora"), icon: <SyncRounded />, disabled: !connector.enabled, onSelect: () => void sync(connector) }]
                  : []),
                {
                  key: "toggle",
                  label: connector.enabled ? t("Desactivar") : t("Activar"),
                  icon: connector.enabled ? <PauseCircleRounded /> : <PlayCircleRounded />,
                  dangerous: connector.enabled,
                  divider: true,
                  disabled: !connector.enabled && !connector.keyConfigured,
                  onSelect: () => void toggle(connector),
                },
              ]
              : []),
          ]}
        />
      ),
    },
  ];

  return (
    <>
      <IntegrationIntro
        icon={<HubRounded />}
        title={t("Conectores: tus pedidos de la tienda online o del ERP entran solos")}
        when={t("Úsalo si vendes por Shopify, WooCommerce, Jumpseller o Tiendanube, o si tu ERP es Odoo o SAP Business One. No hace falta programar: eliges la plataforma, pegas su clave y TMS empieza a recibir los pedidos.")}
      >
        {t("Los pedidos entran con las mismas reglas que un pedido cargado a mano. Si el cliente cancela en la tienda o en el ERP, TMS no lo anula: lo retiene para que un planificador decida.")}
      </IntegrationIntro>
      <SectionHeader
        title={t("Conectores de pedidos")}
        level={2}
        actions={canManage && (
          <Button size="small" variant="contained" startIcon={<AddRounded />} onClick={() => setCreating(true)}>
            {t("Nuevo conector")}
          </Button>
        )}
      />
      <DataTable
        columns={columns}
        rows={connectorsQuery.data ?? []}
        rowKey={(connector) => connector.id}
        isLoading={connectorsQuery.isPending}
        error={connectorsQuery.isError ? describeApiError(connectorsQuery.error as ApiError) : null}
        onRetry={() => void connectorsQuery.refetch()}
        emptyTitle={t("Sin conectores")}
        emptyMessage={t("Conecta una tienda (Shopify, WooCommerce, Jumpseller, Tiendanube) o un ERP (Odoo, SAP Business One) para que sus pedidos lleguen solos.")}
      />

      {(creating || editing) && (
        <OrderConnectorDrawer
          key={editing?.id ?? "new"}
          companyId={companyId}
          connector={editing}
          onClose={() => { setCreating(false); setEditing(null); }}
          onSaved={(saved) => {
            setCreating(false);
            // Tras crear, se queda abierto en edición: ahí está la URL del webhook para pegar en la tienda.
            setEditing(editing ? null : saved);
            refresh();
          }}
        />
      )}

      {eventsOf && (
        <OrderConnectorEventsDrawer
          companyId={companyId}
          connector={eventsOf}
          canManage={canManage}
          onClose={() => setEventsOf(null)}
          onChanged={refresh}
        />
      )}
    </>
  );
}

interface EventsProps {
  companyId: string;
  connector: OrderConnectorView;
  canManage: boolean;
  onClose: () => void;
  onChanged: () => void;
}

/** Lo que llegó de un conector y qué hizo TMS con ello; un evento FALLIDO se reintenta desde aquí. */
export function OrderConnectorEventsDrawer({ companyId, connector, canManage, onClose, onChanged }: EventsProps) {
  const [page, setPage] = useState(0);
  const [status, setStatus] = useState<ConnectorEventStatus | "">("");
  const [retrying, setRetrying] = useState<string | null>(null);

  const eventsQuery = useQuery({
    queryKey: ["order-connector-events", companyId, connector.id, page, status],
    queryFn: ({ signal }) => fetchOrderConnectorEvents(companyId, connector.id, { page, size: PAGE_SIZE, status }, signal),
    placeholderData: keepPreviousData,
  });

  async function retry(event: OrderConnectorEventView) {
    setRetrying(event.id);
    try {
      const done = await retryOrderConnectorEvent(companyId, connector.id, event.id);
      if (done.status === "FAILED") notifyError(t("Sigue fallando"), done.detail ?? undefined);
      else notifySuccess(t("Evento reprocesado"), t(EVENT_LABEL[done.status]));
      void eventsQuery.refetch();
      onChanged();
    } catch (error) {
      notifyError(t("No se pudo reintentar"), describeApiError(error as ApiError));
    } finally {
      setRetrying(null);
    }
  }

  const columns: DataTableColumn<OrderConnectorEventView>[] = [
    { key: "received", header: t("Recibido"), render: (event) => fmtDateTime(event.receivedAt) },
    {
      key: "what",
      header: t("Pedido en la plataforma"),
      render: (event) => (
        <Box>
          <Typography variant="body2" sx={{ fontWeight: 600 }}>{event.externalNumber ?? event.externalId}</Typography>
          <Typography variant="caption" color="text.secondary" sx={{ fontFamily: "monospace" }}>{event.topic}</Typography>
        </Box>
      ),
    },
    {
      key: "status",
      header: t("Resultado"),
      render: (event) => <StatusChip label={t(EVENT_LABEL[event.status])} tone={EVENT_TONE[event.status]} />,
    },
    { key: "order", header: t("Pedido TMS"), render: (event) => event.orderNumber ?? "-" },
    {
      key: "detail",
      header: t("Detalle"),
      render: (event) => (
        <Typography variant="caption" sx={{ whiteSpace: "normal" }}>{event.detail ?? "-"}</Typography>
      ),
    },
    {
      key: "actions",
      header: t("Acciones"),
      actions: true,
      render: (event) => canManage && event.retryable ? (
        <Button size="small" startIcon={<ReplayRounded />} disabled={retrying === event.id}
          onClick={() => void retry(event)} aria-label={t("Reintentar evento {{n}}", { n: event.externalNumber ?? event.externalId })}>
          {t("Reintentar")}
        </Button>
      ) : null,
    },
  ];

  return (
    <FormDrawer
      open
      icon={<ListAltRounded />}
      title={t("Registro de eventos")}
      subtitle={`${PLATFORM_LABEL[connector.type]} · ${connector.name}`}
      size="lg"
      onClose={onClose}
      footer={<Button onClick={onClose} color="inherit">{t("Cerrar")}</Button>}
    >
      <Box sx={{ display: "flex", justifyContent: "flex-end", mb: 1.5 }}>
        <TextField select size="small" label={t("Resultado")} value={status} sx={{ minWidth: 200 }}
          onChange={(e) => { setStatus(e.target.value as ConnectorEventStatus | ""); setPage(0); }}>
          <MenuItem value="">{t("Todos")}</MenuItem>
          {CONNECTOR_EVENT_STATUSES.map((value) => (
            <MenuItem key={value} value={value}>{t(EVENT_LABEL[value])}</MenuItem>
          ))}
        </TextField>
      </Box>
      <DataTable
        columns={columns}
        rows={eventsQuery.data?.content ?? []}
        total={eventsQuery.data?.totalElements}
        rowKey={(event) => event.id}
        isLoading={eventsQuery.isPending}
        error={eventsQuery.isError ? describeApiError(eventsQuery.error as ApiError) : null}
        onRetry={() => void eventsQuery.refetch()}
        emptyTitle={t("Sin eventos")}
        emptyMessage={t("Todavía no llegó nada de este conector.")}
        footer={eventsQuery.data ? <Pagination page={eventsQuery.data} onPageChange={setPage} /> : undefined}
      />
    </FormDrawer>
  );
}
