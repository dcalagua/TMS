import { useState } from "react";
import { Alert, Tab, Tabs } from "@mui/material";
import { PowerRounded, LoginRounded, SendRounded, HubRounded, MonitorHeartRounded } from "@mui/icons-material";
import { useCompany } from "../../shared/company/CompanyContext";
import { PageHeader } from "../../shared/ui/components";
import { ICON_TINTS } from "../../shared/ui/navConfig";
import { t } from "../../lib/i18n";
import { InboundPanel } from "./InboundPanel";
import { OrderConnectorsPanel } from "./OrderConnectorsPanel";
import { OutboundPanel } from "./OutboundPanel";
import { IntegrationMonitorPanel } from "./IntegrationMonitorPanel";

type Half = "monitor" | "inbound" | "connectors" | "outbound";

/**
 * El hub de integraciones, en dos mitades.
 *
 * **Entrada**: las credenciales de máquina con las que se autentican los socios, y la bandeja de
 * lo que mandaron. **Salida**: los destinos a los que se empujan los eventos de esta empresa, y
 * el registro de lo que se entregó.
 *
 * Son una sola pantalla porque son una sola pregunta —"¿qué hay conectado a nosotros y está
 * funcionando?"— y dos recursos del backend, con dos permisos, porque fallan en direcciones
 * opuestas: una credencial es una forma de entrar, una suscripción es una forma de salir.
 *
 * **Conectores de pedidos** (ADR-038) es entrada también, pero escrita por TMS: Shopify, WooCommerce y
 * Odoo sin que nadie programe contra la API. Mismos permisos que las credenciales, porque cada
 * conector actúa como una.
 */
export function IntegrationsPage() {
  const { selected, hasPermission } = useCompany();
  const companyId = selected?.id ?? "";
  const canManageInbound = hasPermission("integration.client:manage");
  const canReadInbound = canManageInbound || hasPermission("integration.client:read");
  const canManageOutbound = hasPermission("integration.webhook:manage");
  const canReadOutbound = canManageOutbound || hasPermission("integration.webhook:read");

  // Se abre en «Estado»: la primera pregunta es si todo funciona, no cómo está configurado.
  const [half, setHalf] = useState<Half>("monitor");

  return (
    <>
      <PageHeader
        icon={<PowerRounded />}
        tint={ICON_TINTS["/settings/integrations"]}
        title={t("Integraciones")}
        subtitle={t("Los sistemas conectados a TMS: lo que entra (pedidos y datos), lo que sale (avisos) y si todo está funcionando.")}
      />

      <Tabs
        value={half}
        onChange={(_e, value: Half) => setHalf(value)}
        variant="scrollable"
        allowScrollButtonsMobile
        sx={{ mb: 3, borderBottom: "1px solid", borderColor: "divider" }}
      >
        <Tab value="monitor" label={t("Estado")} icon={<MonitorHeartRounded />} iconPosition="start" sx={{ minHeight: 48 }} />
        <Tab value="inbound" label={t("Entrada por API")} icon={<LoginRounded />} iconPosition="start" sx={{ minHeight: 48 }} />
        <Tab value="connectors" label={t("Tiendas y ERP")} icon={<HubRounded />} iconPosition="start" sx={{ minHeight: 48 }} />
        <Tab value="outbound" label={t("Avisos a otros sistemas")} icon={<SendRounded />} iconPosition="start" sx={{ minHeight: 48 }} />
      </Tabs>

      {half === "monitor" && (
        <IntegrationMonitorPanel
          companyId={companyId} canReadInbound={canReadInbound} canReadOutbound={canReadOutbound} onOpenTab={setHalf}
        />
      )}

      {half === "inbound" && <InboundPanel companyId={companyId} canManage={canManageInbound} />}

      {half === "connectors" && (
        canReadInbound
          ? <OrderConnectorsPanel companyId={companyId} canManage={canManageInbound} />
          : <Alert severity="info">{t("No disponible para tu cuenta.")}</Alert>
      )}

      {half === "outbound" && (
        canReadOutbound
          ? <OutboundPanel companyId={companyId} canManage={canManageOutbound} />
          : (
            // Las dos mitades tienen permisos distintos a propósito: quien puede emitir una
            // credencial no necesariamente puede configurar a dónde salen los eventos.
            <Alert severity="info">{t("No disponible para tu cuenta.")}</Alert>
          )
      )}
    </>
  );
}
