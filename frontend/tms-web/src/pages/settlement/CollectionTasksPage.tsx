import { keepPreviousData, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import {
  Alert, Box, Button, Chip, MenuItem, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, TextField,
  Typography,
} from "@mui/material";
import {
  AddRounded, BlockRounded, EditRounded, LinkOffRounded, LocalShippingRounded, RequestQuoteRounded, VisibilityRounded,
} from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  COLLECTION_TASK_STATUSES, cancelCollectionTask, fetchCollectionTasks, isTaskOpen, unassignCollectionTask,
  type CollectionTask, type CollectionTaskStatus,
} from "../../shared/api/collectionTasksApi";
import { useCompany } from "../../shared/company/CompanyContext";
import {
  ActionMenu, AppCard, DateRangeFilter, ErrorState, LoadingState, PageHeader, StatusChip, dataTableSx,
  type ActionMenuItem,
} from "../../shared/ui/components";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDate, formatMoney } from "../../lib/locale";
import { confirmDialog, notifyError, notifySuccess, promptDialog } from "../../lib/ui";
import { CollectionTaskAssignDrawer } from "./CollectionTaskAssignDrawer";
import { CollectionTaskDrawer } from "./CollectionTaskDrawer";
import { TASK_STATUS_TONE } from "./collectionTaskForm";

const TASKS_KEY = "collection-tasks";
const SEARCH_DEBOUNCE_MS = 300;

/**
 * «Tareas de cobro» (V98, ADR-046): deudas que el conductor cobra en una parada sin entregar nada —una
 * factura anterior, una boleta—. La oficina las crea (o llegan del ERP), se asignan solas al viaje que
 * pasa por ese destino o las asigna la oficina, y el conductor las cobra desde el portal.
 *
 * Leer con «Cobranza en ruta» (`settlement.invoice:read`); escribir con `settlement.payment:record`.
 * TMS registra lo cobrado; no cobra ni mueve dinero (D-01).
 */
export function CollectionTasksPage() {
  const { selected, hasCapability } = useCompany();
  const companyId = selected?.id ?? "";
  const canRecord = hasCapability("CASH_ON_DELIVERY_RECORD");
  const queryClient = useQueryClient();
  const [status, setStatus] = useState<CollectionTaskStatus | "">("");
  const [search, setSearch] = useState("");
  const [q, setQ] = useState("");
  const [range, setRange] = useState({ from: "", to: "" });
  const [editing, setEditing] = useState<CollectionTask | "new" | null>(null);
  const [assigning, setAssigning] = useState<CollectionTask | null>(null);

  useEffect(() => {
    const timer = setTimeout(() => setQ(search.trim()), SEARCH_DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [search]);

  const listQuery = useQuery({
    queryKey: [TASKS_KEY, companyId, status, q, range.from, range.to],
    queryFn: ({ signal }) => fetchCollectionTasks({
      companyId, status: status || undefined, q: q || undefined,
      from: range.from || undefined, to: range.to || undefined, signal,
    }),
    enabled: companyId !== "",
    placeholderData: keepPreviousData,
  });

  function changed(message?: string) {
    if (message) notifySuccess(message);
    void queryClient.invalidateQueries({ queryKey: [TASKS_KEY] });
    void queryClient.invalidateQueries({ queryKey: ["collection-task"] });
  }

  async function cancel(task: CollectionTask) {
    const reason = await promptDialog({
      title: t("Anular la tarea de cobro"),
      text: t("{{document}} de {{customer}}. Lo ya cobrado se conserva; el conductor deja de verla.", {
        document: `${enumLabel("collectionDocumentType", task.documentType)} ${task.documentNumber}`, customer: task.customerName,
      }),
      inputLabel: t("Motivo"), required: true, maxLength: 500, confirmLabel: t("Anular"), dangerous: true,
    });
    if (!reason) return;
    try {
      await cancelCollectionTask(companyId, task.id, reason, task.version);
      changed(t("Tarea anulada"));
    } catch (failure) {
      notifyError(t("No se pudo anular"), describeApiError(failure as ApiError));
    }
  }

  async function unassign(task: CollectionTask) {
    const ok = await confirmDialog({
      title: t("¿Quitar la tarea del viaje?"),
      text: t("El conductor del viaje {{trip}} deja de verla. La tarea queda pendiente, sin viaje.", { trip: task.shipmentNumber ?? "" }),
      confirmLabel: t("Quitar del viaje"),
    });
    if (!ok) return;
    try {
      await unassignCollectionTask(companyId, task.id, task.version);
      changed(t("Tarea quitada del viaje"));
    } catch (failure) {
      notifyError(t("No se pudo quitar del viaje"), describeApiError(failure as ApiError));
    }
  }

  function actionsOf(task: CollectionTask): ActionMenuItem[] {
    const open = isTaskOpen(task);
    const items: ActionMenuItem[] = [{
      key: "open", label: canRecord && open ? t("Editar") : t("Ver detalle"),
      icon: canRecord && open ? <EditRounded fontSize="small" /> : <VisibilityRounded fontSize="small" />,
      onSelect: () => setEditing(task),
    }];
    if (canRecord && open) {
      items.push({
        key: "assign", label: task.tripId ? t("Cambiar de viaje") : t("Asignar al viaje"),
        icon: <LocalShippingRounded fontSize="small" />, onSelect: () => setAssigning(task),
      });
      if (task.tripId) {
        items.push({ key: "unassign", label: t("Quitar del viaje"), icon: <LinkOffRounded fontSize="small" />, onSelect: () => void unassign(task) });
      }
      items.push({
        key: "cancel", label: t("Anular"), icon: <BlockRounded fontSize="small" />, dangerous: true, divider: true,
        onSelect: () => void cancel(task),
      });
    }
    return items;
  }

  const data = listQuery.data;
  return (
    <>
      <PageHeader
        icon={<RequestQuoteRounded />}
        title={t("Tareas de cobro")}
        subtitle={t("Deudas que el conductor cobra en una parada, sin entrega: una factura anterior, una boleta.")}
        search={{ value: search, onChange: setSearch, placeholder: t("Cliente, documento o destino") }}
        filters={(
          <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap", alignItems: "center" }}>
            <TextField select size="small" label={t("Estado")} value={status} sx={{ minWidth: 150 }}
              onChange={(e) => setStatus(e.target.value as CollectionTaskStatus | "")}>
              <MenuItem value="">{t("Todos")}</MenuItem>
              {COLLECTION_TASK_STATUSES.map((value) => (
                <MenuItem key={value} value={value}>{enumLabel("collectionTaskStatus", value)}</MenuItem>
              ))}
            </TextField>
            <DateRangeFilter label={t("Cobrar desde")} from={range.from} to={range.to} defaultFrom="" defaultTo=""
              onChange={(from, to) => setRange({ from, to })} />
          </Box>
        )}
        onRefresh={() => void listQuery.refetch()}
        refreshing={listQuery.isFetching}
        actions={canRecord ? (
          <Button variant="contained" startIcon={<AddRounded />} onClick={() => setEditing("new")}>{t("Nueva tarea")}</Button>
        ) : undefined}
      />

      <Typography variant="caption" color="text.secondary" component="p" sx={{ mt: -2, mb: 2 }}>
        {t("TMS registra lo que el conductor cobra; no cobra ni mueve dinero. Requiere «Permitir tareas de cobro sin entrega» en la configuración de la empresa.")}
      </Typography>

      {listQuery.isPending ? <LoadingState label={t("Cargando tareas de cobro...")} /> : listQuery.isError ? (
        <ErrorState message={describeApiError(listQuery.error as ApiError)} onRetry={() => void listQuery.refetch()} />
      ) : (
        <AppCard title={t("Tareas")} flush>
          {data?.truncated && (
            <Alert severity="info" sx={{ m: 2 }}>{t("Hay más tareas de las que se muestran. Acota la búsqueda o las fechas.")}</Alert>
          )}
          {(data?.items.length ?? 0) === 0 ? (
            <Typography variant="body2" color="text.secondary" sx={{ p: 2 }}>{t("Sin tareas de cobro para estos filtros.")}</Typography>
          ) : (
            <TableContainer tabIndex={0}>
              <Table size="small" sx={dataTableSx} aria-label={t("Tareas de cobro")}>
                <TableHead>
                  <TableRow>
                    <TableCell>{t("Documento")}</TableCell>
                    <TableCell>{t("Cliente")}</TableCell>
                    <TableCell className="numeric-col">{t("Importe")}</TableCell>
                    <TableCell className="numeric-col">{t("Falta")}</TableCell>
                    <TableCell>{t("Estado")}</TableCell>
                    <TableCell>{t("Viaje")}</TableCell>
                    <TableCell>{t("Cobrar desde")}</TableCell>
                    <TableCell />
                  </TableRow>
                </TableHead>
                <TableBody>
                  {data?.items.map((task) => (
                    <TableRow key={task.id} hover sx={{ cursor: "pointer" }} onClick={() => setEditing(task)}>
                      <TableCell sx={{ fontWeight: 600 }}>
                        {`${enumLabel("collectionDocumentType", task.documentType)} ${task.documentNumber}`}
                        {task.source === "INTEGRATION" && (
                          <Chip size="small" variant="outlined" label={task.externalSource ?? t("Integración")} sx={{ ml: 0.75 }} />
                        )}
                      </TableCell>
                      <TableCell>
                        {task.customerName}
                        <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                          {[task.destinationCode, task.destinationName].filter(Boolean).join(" · ")}
                        </Typography>
                      </TableCell>
                      <TableCell className="numeric-col">{formatMoney(task.amount, task.currency)}</TableCell>
                      <TableCell className="numeric-col">{formatMoney(task.remaining, task.currency)}</TableCell>
                      <TableCell>
                        <StatusChip label={enumLabel("collectionTaskStatus", task.status)} tone={TASK_STATUS_TONE[task.status] ?? "neutral"} />
                      </TableCell>
                      <TableCell>
                        {task.shipmentNumber ? (
                          <>
                            {task.shipmentNumber}
                            <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                              {[fmtDate(task.tripPlanningDate),
                                task.assignmentSource === "AUTO" ? t("Automática") : task.assignmentSource === "OFFICE" ? t("Oficina") : null]
                                .filter(Boolean).join(" · ")}
                            </Typography>
                          </>
                        ) : (
                          <Typography variant="body2" color="text.disabled" component="span">{t("Sin viaje")}</Typography>
                        )}
                      </TableCell>
                      <TableCell>
                        {fmtDate(task.collectFrom)}
                        {task.dueDate && (
                          <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                            {t("Vence {{date}}", { date: fmtDate(task.dueDate) })}
                          </Typography>
                        )}
                      </TableCell>
                      <TableCell align="right" onClick={(e) => e.stopPropagation()}>
                        <ActionMenu items={actionsOf(task)}
                          label={t("Acciones de {{document}}", { document: task.documentNumber })} />
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          )}
        </AppCard>
      )}

      {editing !== null && (
        <CollectionTaskDrawer
          key={editing === "new" ? "new" : editing.id}
          companyId={companyId}
          task={editing === "new" ? null : editing}
          canRecord={canRecord}
          onClose={() => setEditing(null)}
          onSaved={(saved) => {
            const isNew = editing === "new";
            setEditing(null);
            changed(isNew
              ? saved.shipmentNumber
                ? t("Tarea creada y asignada al viaje {{trip}}", { trip: saved.shipmentNumber })
                : t("Tarea creada. Aún no hay un viaje pendiente que pase por ese destino.")
              : t("Tarea actualizada"));
          }}
        />
      )}
      {assigning && (
        <CollectionTaskAssignDrawer
          companyId={companyId}
          task={assigning}
          onClose={() => setAssigning(null)}
          onAssigned={(saved) => {
            setAssigning(null);
            changed(t("Tarea asignada al viaje {{trip}}", { trip: saved.shipmentNumber ?? "" }));
          }}
        />
      )}
    </>
  );
}
