import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Button, Chip, Typography } from "@mui/material";
import { AddRounded, EditRounded, ReceiptLongRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { useCompany } from "../../shared/company/CompanyContext";
import { fetchOrderTypes, type OrderTypeView } from "../../shared/api/numberingApi";
import { ActionMenu, ActiveBadge, DataTable, PageHeader, type DataTableColumn } from "../../shared/ui/components";
import { notifySaved } from "../../shared/ui/masterActions";
import { ICON_TINTS } from "../../shared/ui/navConfig";
import { t } from "../../lib/i18n";
import { OrderTypeFormDrawer } from "./OrderTypeFormDrawer";

type ModalState = { mode: "create" } | { mode: "edit"; orderType: OrderTypeView } | null;

/**
 * «Maestros › Tipos de pedido» (V94, ADR-042): los tipos de documento que envía el ERP (pedido de
 * venta, traslado, devolución) y el prefijo con que se numera cada uno en el TMS.
 */
export function OrderTypesPage() {
  const { selected, hasPermission } = useCompany();
  const companyId = selected?.id ?? "";
  const canManage = hasPermission("masterdata.location:manage");
  const queryClient = useQueryClient();
  const [modal, setModal] = useState<ModalState>(null);

  const query = useQuery({
    queryKey: ["order-types", companyId],
    queryFn: ({ signal }) => fetchOrderTypes(companyId, signal),
    enabled: Boolean(companyId),
  });
  const refresh = () => void queryClient.invalidateQueries({ queryKey: ["order-types", companyId] });

  const columns: DataTableColumn<OrderTypeView>[] = [
    { key: "code", header: t("Código"), render: (row) => <Typography variant="body2" sx={{ fontWeight: 700 }}>{row.code}</Typography> },
    { key: "name", header: t("Nombre"), render: (row) => row.name },
    {
      key: "prefix", header: t("Prefijo"),
      render: (row) => <Chip size="small" color="primary" variant="outlined" label={row.numberPrefix} sx={{ fontWeight: 700 }} />,
    },
    {
      key: "example", header: t("Ejemplo de número"),
      render: (row) => <Typography variant="body2" className="tnum" color="text.secondary">{`${row.numberPrefix}00001234`}</Typography>,
    },
    { key: "active", header: t("Estado"), render: (row) => <ActiveBadge active={row.active} /> },
  ];
  if (canManage) {
    columns.push({
      key: "actions", header: t("Acciones"), actions: true,
      render: (row) => (
        <ActionMenu items={[{ key: "edit", label: t("Editar"), icon: <EditRounded />, onSelect: () => setModal({ mode: "edit", orderType: row }) }]} />
      ),
    });
  }

  return (
    <>
      <PageHeader
        icon={<ReceiptLongRounded />}
        tint={ICON_TINTS["/masters/order-types"]}
        title={t("Tipos de pedido")}
        subtitle={t("El tipo de documento que envía el ERP decide el prefijo del número de pedido. Sin tipo, se usa el prefijo de la empresa.")}
        onRefresh={refresh}
        refreshing={query.isFetching}
        actions={canManage && (
          <Button variant="contained" startIcon={<AddRounded />} onClick={() => setModal({ mode: "create" })}>
            {t("Nuevo tipo")}
          </Button>
        )}
      />
      <DataTable
        columns={columns}
        rows={query.data ?? []}
        total={query.data?.length}
        rowKey={(row) => row.id}
        isLoading={query.isPending}
        error={query.isError ? describeApiError(query.error as ApiError) : null}
        onRetry={() => void query.refetch()}
        emptyTitle={t("Sin tipos de pedido")}
        emptyMessage={t("Crea los tipos que envía tu ERP, por ejemplo PV (pedido de venta), TR (traslado) o DV (devolución).")}
      />
      {modal && (
        <OrderTypeFormDrawer
          companyId={companyId}
          orderType={modal.mode === "edit" ? modal.orderType : null}
          onClose={() => setModal(null)}
          onSaved={() => {
            const wasEdit = modal.mode === "edit";
            setModal(null);
            notifySaved(wasEdit);
            refresh();
          }}
        />
      )}
    </>
  );
}
