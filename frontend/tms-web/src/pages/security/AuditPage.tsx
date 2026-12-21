import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Box, Chip, Tooltip, Typography } from "@mui/material";
import {
  HistoryRounded, PersonRounded, MemoryRounded, EventRounded, CategoryRounded, BoltRounded, FingerprintRounded,
} from "@mui/icons-material";
import {
  fetchAuditEvents, type AuditAction, type AuditAggregateType, type AuditEventView,
} from "../../shared/api/auditApi";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { useCompany } from "../../shared/company/CompanyContext";
import {
  DataTable, FilterBar, PageHeader, Pagination, type DataTableColumn,
} from "../../shared/ui/components";
import { ICON_TINTS } from "../../shared/ui/navConfig";
import { enumLabel, enumOptions } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";

const PAGE_SIZE = 25;

/** Todas las opciones de un filtro, por orden alfabético: las acciones pasan de noventa. */
function filterOptions(group: "auditAction" | "auditAggregateType") {
  return enumOptions(group)
    .map(({ value, label }) => ({ id: value, label }))
    .sort((a, b) => a.label.localeCompare(b.label));
}

interface AppliedFilters {
  aggregateType: AuditAggregateType | "";
  action: AuditAction | "";
  aggregateId: string;
  correlationId: string;
  from: string;
  to: string;
}

const DEFAULT_FILTERS: AppliedFilters = {
  aggregateType: "", action: "", aggregateId: "", correlationId: "", from: "", to: "",
};

/**
 * El rastro de auditoría: quién hizo qué, y a qué.
 *
 * Solo lectura, y no por decisión de esta pantalla: las entradas las escribe el backend como
 * efecto colateral de las acciones que describen, y la tabla rechaza UPDATE y DELETE al rol de
 * ejecución. Un cliente capaz de corregir el rastro lo convertiría en evidencia de nada.
 *
 * Detrás de su propio permiso, más estricto que el del resto de Administración: el rastro nombra
 * a colegas, y verlo no es lo mismo que administrar la empresa.
 *
 * El `correlationId` es el filtro que de verdad se usa cuando algo se investiga: es lo que une
 * todo lo que pasó en una misma petición, incluidas las cinco escrituras que provocó una sola
 * importación.
 */
export function AuditPage() {
  const { selected } = useCompany();
  const companyId = selected?.id ?? "";

  const [page, setPage] = useState(0);
  // Los filtros se aplican al momento: no hay borrador ni botón de aplicar.
  const [filters, setFiltersState] = useState<AppliedFilters>(DEFAULT_FILTERS);
  const setFilters = (next: AppliedFilters) => { setFiltersState(next); setPage(0); };

  const eventsQuery = useQuery({
    queryKey: ["audit-events", companyId, page, filters],
    queryFn: ({ signal }) =>
      fetchAuditEvents({
        companyId,
        page,
        size: PAGE_SIZE,
        sort: "occurredAt,desc",
        aggregateType: filters.aggregateType || undefined,
        action: filters.action || undefined,
        aggregateId: filters.aggregateId || undefined,
        correlationId: filters.correlationId || undefined,
        // El backend rechaza una ventana que termine antes de empezar; se manda tal cual y se
        // deja que lo diga él, en lugar de duplicar aquí la regla.
        from: filters.from ? new Date(filters.from).toISOString() : undefined,
        to: filters.to ? new Date(filters.to).toISOString() : undefined,
        signal,
      }),
    enabled: companyId !== "",
    placeholderData: keepPreviousData,
  });

  const columns: DataTableColumn<AuditEventView>[] = [
    { key: "when", header: t("Cuándo"), render: (event) => fmtDateTime(event.occurredAt) },
    {
      key: "actor",
      header: t("Quién"),
      // Persona o máquina, nunca las dos: si ninguna está, el actor no se registró, que es algo
      // que las entradas antiguas pueden tener.
      render: (event) => {
        if (event.actorEmail) {
          return (
            <Box sx={{ display: "flex", alignItems: "center", gap: 0.75 }}>
              <PersonRounded sx={{ fontSize: 16, color: "text.disabled" }} />
              <Typography variant="body2">{event.actorEmail}</Typography>
            </Box>
          );
        }
        if (event.actorMachineLabel) {
          return (
            <Box sx={{ display: "flex", alignItems: "center", gap: 0.75 }}>
              <MemoryRounded sx={{ fontSize: 16, color: "text.disabled" }} />
              <Typography variant="body2">{event.actorMachineLabel}</Typography>
              <Chip size="small" variant="outlined" label={t("Máquina")} sx={{ height: 19, fontSize: 10 }} />
            </Box>
          );
        }
        return <Typography variant="body2" color="text.disabled">{t("Sin registrar")}</Typography>;
      },
    },
    { key: "action", header: t("Acción"), render: (event) => enumLabel("auditAction", event.action) },
    {
      key: "aggregate",
      header: t("Sobre qué"),
      render: (event) => (
        <Box sx={{ minWidth: 0 }}>
          <Typography variant="body2" sx={{ fontWeight: 600 }}>
            {enumLabel("auditAggregateType", event.aggregateType)}
          </Typography>
          <Tooltip title={event.aggregateId}>
            <Typography variant="caption" color="text.secondary" noWrap sx={{ display: "block", maxWidth: 180, fontFamily: "monospace" }}>
              {event.aggregateId}
            </Typography>
          </Tooltip>
        </Box>
      ),
    },
    {
      key: "metadata",
      header: t("Detalle"),
      // La anotación llega ya parseada; se pinta como pares clave/valor y no como JSON crudo:
      // quien investiga quiere leerla, no descifrarla.
      render: (event) => {
        const entries = Object.entries(event.metadata).filter(([, value]) => value !== null);
        if (entries.length === 0) return <Typography variant="body2" color="text.disabled">-</Typography>;
        return (
          <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.5, maxWidth: 380 }}>
            {entries.map(([key, value]) => (
              <Chip
                key={key}
                size="small"
                variant="outlined"
                label={`${key}: ${value}`}
                sx={{ fontSize: 10.5, height: 20, maxWidth: 220 }}
              />
            ))}
          </Box>
        );
      },
    },
    {
      key: "correlation",
      header: t("Correlación"),
      render: (event) => event.correlationId === null ? "-" : (
        <Tooltip title={t("Filtrar por esta correlación")}>
          <Chip
            size="small"
            label={event.correlationId.slice(0, 8)}
            onClick={() => {
              setFilters({ ...DEFAULT_FILTERS, correlationId: event.correlationId as string });
            }}
            sx={{ fontFamily: "monospace", fontSize: 10.5 }}
          />
        </Tooltip>
      ),
    },
  ];

  const pageData = eventsQuery.data;

  return (
    <>
      <PageHeader
        icon={<HistoryRounded />}
        tint={ICON_TINTS["/security/audit"]}
        title={t("Auditoría")}
        subtitle={t("Quién hizo qué, y a qué. Solo lectura: el rastro no se corrige.")}
        onRefresh={() => void eventsQuery.refetch()}
        refreshing={eventsQuery.isFetching}
      />

      <FilterBar
        value={filters}
        defaults={DEFAULT_FILTERS}
        onChange={setFilters}
        fields={[
          { type: "search", key: "correlationId", placeholder: t("Correlación") },
          { type: "dateRange", from: "from", to: "to", label: t("Cuándo"), icon: <EventRounded />, mode: "datetime" },
          { type: "select", key: "aggregateType", label: t("Sobre qué"), icon: <CategoryRounded />,
            allLabel: t("Todos"),
            options: filterOptions("auditAggregateType") },
          { type: "select", key: "action", label: t("Acción"), icon: <BoltRounded />,
            allLabel: t("Todas"),
            options: filterOptions("auditAction") },
          { type: "text", key: "aggregateId", label: t("ID del registro"), icon: <FingerprintRounded /> },
        ]}
      />

      <DataTable
        columns={columns}
        rows={pageData?.content ?? []}
        total={pageData?.totalElements}
        rowKey={(event) => event.id}
        isLoading={eventsQuery.isPending}
        error={eventsQuery.isError ? describeApiError(eventsQuery.error as ApiError) : null}
        onRetry={() => void eventsQuery.refetch()}
        emptyTitle={t("Sin eventos")}
        emptyMessage={t("Ningún evento coincide con los filtros seleccionados.")}
        footer={pageData ? <Pagination page={pageData} onPageChange={setPage} /> : undefined}
      />
    </>
  );
}
