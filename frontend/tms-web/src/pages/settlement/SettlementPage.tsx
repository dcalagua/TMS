import { keepPreviousData, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { Box, Button, Typography } from "@mui/material";
import { AddRounded, FactCheckRounded, ReceiptLongRounded, TuneRounded } from "@mui/icons-material";
import { CAPABILITY } from "../../shared/api/meApi";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  INVOICE_STATUSES, comparableInvoiced, fetchInvoices,
  type CarrierInvoiceSummaryView, type InvoiceStatus,
} from "../../shared/api/settlementApi";
import {
  DataTable, FilterBar, PageHeader, Pagination, StatusChip, type DataTableColumn,
} from "../../shared/ui/components";
import { INVOICE_STATUS_TONE, MATCH_STATUS_TONE } from "../../shared/ui/statusTones";
import { ICON_TINTS } from "../../shared/ui/navConfig";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDate, formatMoney } from "../../lib/locale";
import { useCompany } from "../../shared/company/CompanyContext";
import { InvoiceFormDrawer } from "./InvoiceFormDrawer";
import { InvoiceWorkspaceDrawer } from "./InvoiceWorkspaceDrawer";

const PAGE_SIZE = 25;

interface AppliedFilters {
  status: InvoiceStatus | "";
}

const DEFAULT_FILTERS: AppliedFilters = { status: "" };

/**
 * Auditoría de flete (migración V46).
 *
 * <h2>La regla de esta pantalla</h2>
 * **El razonamiento no se esconde detrás de un estado.** Una lista que dijera sólo "CON DIFERENCIAS"
 * obligaría a reconstruir la comparación a mano, que es justo el trabajo que este módulo existe
 * para quitar. Por eso cada fila lleva lo esperado, lo facturado y la diferencia — y no sólo el
 * veredicto.
 *
 * <h2>Null no es cero</h2>
 * `expectedAmount` en null significa que **no había nada con qué comparar**. Se pinta un guion.
 * Pintar 0,00 reportaría cada envío sin tarificar como un sobrecoste del importe entero, y mandaría
 * a alguien a discutir con un transportista que no hizo nada mal.
 */
export function SettlementPage() {
  const { selected, hasCapability } = useCompany();
  const companyId = selected?.id ?? "";
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  // Esconder es sólo UX: el servidor vuelve a exigir el permiso al registrar.
  const canManage = hasCapability(CAPABILITY.SETTLEMENT_MANAGE);
  const [creating, setCreating] = useState(false);
  const [page, setPage] = useState(0);
  // Los filtros se aplican al momento: no hay borrador ni botón de aplicar.
  const [filters, setFiltersState] = useState<AppliedFilters>(DEFAULT_FILTERS);
  const setFilters = (next: AppliedFilters) => { setFiltersState(next); setPage(0); };
  const [openInvoiceId, setOpenInvoiceId] = useState<string | null>(null);

  const invoicesQuery = useQuery({
    queryKey: ["settlement-invoices", companyId, page, filters.status],
    queryFn: ({ signal }) => fetchInvoices(
      companyId,
      { page, size: PAGE_SIZE, status: filters.status ? [filters.status] : undefined },
      signal,
    ),
    placeholderData: keepPreviousData,
  });

  function refresh() {
    void queryClient.invalidateQueries({ queryKey: ["settlement-invoices", companyId] });
  }

  /** Un importe que puede no existir. El guion es la respuesta honesta; 0,00 sería una afirmación. */
  function amount(value: number | null, currency: string) {
    return value === null ? "—" : formatMoney(value, currency);
  }

  const columns: DataTableColumn<CarrierInvoiceSummaryView>[] = [
    {
      key: "invoiceNumber",
      header: t("Factura"),
      render: (row) => (
        <Box>
          <Typography variant="body2" sx={{ fontWeight: 800, fontVariantNumeric: "tabular-nums" }}>{row.invoiceNumber}</Typography>
          <Typography variant="caption" color="text.secondary" sx={{ fontVariantNumeric: "tabular-nums" }}>{fmtDate(row.invoiceDate)}</Typography>
        </Box>
      ),
    },
    { key: "carrierName", header: t("Transportista"), render: (row) => row.carrierName ?? "—" },
    {
      key: "expectedAmount",
      header: t("Esperado"),
      numeric: true,
      render: (row) => amount(row.expectedAmount, row.currency),
    },
    {
      key: "totalAmount",
      header: t("Facturado"),
      numeric: true,
      // Lo mismo que se comparó (antes de impuestos), para que Esperado, Facturado y Diferencia cuadren a la
      // vista; el total del comprobante con impuestos va debajo.
      render: (row) => {
        const invoiced = comparableInvoiced(row);
        return (
          <Box>
            <Typography variant="body2" component="span" sx={{ fontWeight: 700, fontVariantNumeric: "tabular-nums" }}>
              {formatMoney(invoiced.amount, row.currency)}
            </Typography>
            {invoiced.withTaxes !== null && (
              <Typography variant="caption" color="text.secondary" component="div" sx={{ fontVariantNumeric: "tabular-nums" }}>
                {t("Total con impuestos {{amount}}", { amount: formatMoney(invoiced.withTaxes, row.currency) })}
              </Typography>
            )}
          </Box>
        );
      },
    },
    {
      key: "differenceAmount",
      header: t("Diferencia"),
      numeric: true,
      render: (row) => {
        if (row.differenceAmount === null) return "—";
        const over = row.differenceAmount > 0;
        return (
          <Typography
            variant="body2" component="span"
            sx={{ fontWeight: 700, fontVariantNumeric: "tabular-nums", color: row.differenceAmount === 0 ? "text.secondary" : (over ? "error.main" : "warning.main") }}
          >
            {formatMoney(row.differenceAmount, row.currency, { signed: true })}
          </Typography>
        );
      },
    },
    {
      key: "matchStatus",
      header: t("Comparación"),
      render: (row) => row.matchStatus === null
        ? <Typography variant="caption" color="text.secondary">{t("Sin comparar")}</Typography>
        : <StatusChip label={enumLabel("matchStatus", row.matchStatus)} tone={MATCH_STATUS_TONE[row.matchStatus]} />,
    },
    {
      key: "status",
      header: t("Estado"),
      render: (row) => (
        <StatusChip
          label={enumLabel("invoiceStatus", row.status)}
          tone={INVOICE_STATUS_TONE[row.status]}
          variant="solid"
        />
      ),
    },
  ];

  const pageData = invoicesQuery.data;

  return (
    <>
      <PageHeader
        icon={<ReceiptLongRounded />}
        tint={ICON_TINTS["/settlement"]}
        title={t("Auditoría de flete")}
        subtitle={t("Lo que el transportista factura, lo que TMS esperaba, y quién lo decide. TMS valida y exporta; el ERP paga.")}
        onRefresh={refresh}
        refreshing={invoicesQuery.isFetching}
        actions={
          <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap" }}>
            <Button variant="outlined" startIcon={<TuneRounded />} onClick={() => navigate("/settlement/tolerances")}>
              {t("Tolerancias")}
            </Button>
            {canManage && (
              <Button variant="contained" startIcon={<AddRounded />} onClick={() => setCreating(true)}>
                {t("Registrar factura")}
              </Button>
            )}
          </Box>
        }
      />

      <FilterBar
        value={filters}
        defaults={DEFAULT_FILTERS}
        onChange={setFilters}
        fields={[
          { type: "select", key: "status", label: t("Estado"), icon: <FactCheckRounded />,
            allLabel: t("Todos"),
            options: INVOICE_STATUSES.map((status) => ({ id: status, label: enumLabel("invoiceStatus", status) })) },
        ]}
      />

      <DataTable
        rows={pageData?.content ?? []}
        columns={columns}
        isLoading={invoicesQuery.isLoading}
        error={invoicesQuery.isError ? describeApiError(invoicesQuery.error) : null}
        onRetry={() => void invoicesQuery.refetch()}
        rowKey={(row) => row.id}
        onRowClick={(row) => setOpenInvoiceId(row.id)}
        total={pageData?.totalElements}
        emptyTitle={t("No hay facturas de transportista todavía")}
        emptyMessage={t("Cuando llegue una, aparecerá aquí con lo que TMS esperaba al lado.")}
        footer={pageData ? <Pagination page={pageData} onPageChange={setPage} /> : undefined}
      />

      {creating && (
        <InvoiceFormDrawer
          companyId={companyId}
          onClose={() => setCreating(false)}
          onSaved={(invoice) => {
            // Recién registrada, se abre directamente: lo siguiente que se hace con ella es compararla.
            setCreating(false);
            refresh();
            setOpenInvoiceId(invoice.id);
          }}
        />
      )}

      {openInvoiceId && (
        <InvoiceWorkspaceDrawer
          companyId={companyId}
          invoiceId={openInvoiceId}
          onClose={() => setOpenInvoiceId(null)}
          onChanged={refresh}
          canExplainWithAi={hasCapability(CAPABILITY.AI_COPILOT_VIEW)}
        />
      )}
    </>
  );
}
