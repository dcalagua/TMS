import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import {
  Alert, Box, Button, Checkbox, FormControlLabel, FormGroup, FormHelperText, MenuItem, Table, TableBody, TableCell,
  TableHead, TableRow, TextField, Typography,
} from "@mui/material";
import { CheckRounded, RequestQuoteRounded } from "@mui/icons-material";
import { fetchDestinations } from "../../shared/api/destinationsApi";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  COLLECTION_DOCUMENT_TYPES, TASK_PAYMENT_METHODS, createCollectionTask, fetchCollectionTask, isTaskOpen,
  updateCollectionTask, type CollectionDocumentType, type CollectionTask, type TaskPaymentMethod,
} from "../../shared/api/collectionTasksApi";
import {
  DateInput, FormDrawer, FormSection, LookupField, StatusChip, dataTableSx, type LookupOption,
} from "../../shared/ui/components";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDate, fmtDateTime, formatMoney } from "../../lib/locale";
import {
  TASK_STATUS_TONE, initialTaskForm, toTaskRequest, validateTaskForm, type CollectionTaskFormErrors,
  type CollectionTaskFormValues,
} from "./collectionTaskForm";

const FORM_ID = "collection-task-form";
const LOOKUP_PAGE_SIZE = 20;

interface Props {
  companyId: string;
  /** `null` para crear; la tarea de la lista para editarla o verla. */
  task: CollectionTask | null;
  canRecord: boolean;
  onClose: () => void;
  onSaved: (task: CollectionTask) => void;
}

/**
 * Crear, editar o ver una tarea de cobro (V98, ADR-046). Al crearla, el servidor la asigna sola al viaje
 * pendiente con una parada en ese destino, si lo hay. Una tarea anulada o ya cobrada se ve, no se edita.
 * Debajo, los cobros que ya tiene, viaje por viaje.
 */
export function CollectionTaskDrawer({ companyId, task, canRecord, onClose, onSaved }: Props) {
  const isEdit = task !== null;
  const editable = canRecord && (task === null || isTaskOpen(task));
  const [values, setValues] = useState<CollectionTaskFormValues>(() => initialTaskForm(task));
  const [errors, setErrors] = useState<CollectionTaskFormErrors>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [dirty, setDirty] = useState(false);
  const [saving, setSaving] = useState(false);

  const detailQuery = useQuery({
    queryKey: ["collection-task", companyId, task?.id],
    queryFn: ({ signal }) => fetchCollectionTask(companyId, task?.id ?? "", signal),
    enabled: task !== null,
  });
  const current = detailQuery.data ?? task;

  function set(patch: Partial<CollectionTaskFormValues>) {
    setValues((previous) => ({ ...previous, ...patch }));
    setErrors({});
    setDirty(true);
  }

  async function searchDestinations(term: string, signal: AbortSignal): Promise<LookupOption[]> {
    const page = await fetchDestinations({
      companyId, size: LOOKUP_PAGE_SIZE, active: true, sort: "code,asc", search: term === "" ? undefined : term, signal,
    });
    return page.content.map(({ id, code, name }) => ({ id, code, name }));
  }

  async function submit() {
    setFormError(null);
    const found = validateTaskForm(values);
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setSaving(true);
    try {
      const body = toTaskRequest(values);
      const saved = isEdit && current
        ? await updateCollectionTask(companyId, current.id, { ...body, version: current.version })
        : await createCollectionTask(companyId, body);
      onSaved(saved);
    } catch (failure) {
      setFormError(describeApiError(failure as ApiError));
    } finally {
      setSaving(false);
    }
  }

  function toggleMethod(method: TaskPaymentMethod, checked: boolean) {
    set({
      acceptedMethods: checked
        ? TASK_PAYMENT_METHODS.filter((candidate) => candidate === method || values.acceptedMethods.includes(candidate))
        : values.acceptedMethods.filter((candidate) => candidate !== method),
    });
  }

  return (
    <FormDrawer
      open
      onClose={onClose}
      dirty={dirty && editable}
      size="md"
      icon={<RequestQuoteRounded />}
      title={isEdit ? t("Tarea de cobro {{document}}", { document: task.documentNumber }) : t("Nueva tarea de cobro")}
      subtitle={isEdit ? [task.customerName, task.destinationName].filter(Boolean).join(" · ") : t("Una deuda que el conductor cobra en una parada, sin entrega.")}
      titleAdornment={current ? (
        <StatusChip label={enumLabel("collectionTaskStatus", current.status)} tone={TASK_STATUS_TONE[current.status] ?? "neutral"} />
      ) : undefined}
      footer={editable ? (
        <>
          <Button onClick={onClose} disabled={saving}>{t("Cancelar")}</Button>
          <Button type="submit" form={FORM_ID} variant="contained" startIcon={<CheckRounded />} disabled={saving}>
            {isEdit ? t("Guardar cambios") : t("Crear tarea")}
          </Button>
        </>
      ) : <Button onClick={onClose}>{t("Cerrar")}</Button>}
    >
      <Box component="form" id={FORM_ID} noValidate sx={{ display: "grid", gap: 2.5 }}
        onSubmit={(event) => { event.preventDefault(); void submit(); }}>
        {formError && <Alert severity="error">{formError}</Alert>}
        {current?.status === "CANCELLED" && (
          <Alert severity="info">
            {t("Anulada {{when}}: {{reason}}", { when: fmtDateTime(current.cancelledAt), reason: current.cancelReason ?? "—" })}
          </Alert>
        )}
        {current?.source === "INTEGRATION" && (
          <Typography variant="caption" color="text.secondary">
            {t("Llegó por la API de integración ({{source}} · {{reference}}). Un nuevo envío del ERP puede cambiarla.", {
              source: current.externalSource ?? "—", reference: current.externalReference ?? "—",
            })}
          </Typography>
        )}

        <FormSection title={t("Documento")}>
          <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "1fr", sm: "1fr 1fr" } }}>
            <Box sx={{ gridColumn: "1 / -1" }}>
              <LookupField
                label={t("Destino")} required disabled={!editable}
                value={values.destination?.id ?? ""} selected={values.destination}
                onChange={(option) => set({ destination: option })}
                search={searchDestinations} queryKey={["destination-lookup", companyId]}
                placeholder={t("Código, nombre o referencia externa")}
                error={errors.destination}
              />
            </Box>
            <TextField size="small" label={t("Cliente")} required value={values.customerName} disabled={!editable}
              onChange={(e) => set({ customerName: e.target.value })} error={Boolean(errors.customerName)}
              helperText={errors.customerName} slotProps={{ htmlInput: { maxLength: 200 } }} sx={{ gridColumn: "1 / -1" }} />
            <TextField select size="small" label={t("Tipo de documento")} value={values.documentType} disabled={!editable}
              onChange={(e) => set({ documentType: e.target.value as CollectionDocumentType })}>
              {COLLECTION_DOCUMENT_TYPES.map((type) => (
                <MenuItem key={type} value={type}>{enumLabel("collectionDocumentType", type)}</MenuItem>
              ))}
            </TextField>
            <TextField size="small" label={t("Número de documento")} required value={values.documentNumber} disabled={!editable}
              onChange={(e) => set({ documentNumber: e.target.value })} error={Boolean(errors.documentNumber)}
              helperText={errors.documentNumber} slotProps={{ htmlInput: { maxLength: 60 } }} />
            <TextField size="small" label={t("Moneda")} required value={values.currency} disabled={!editable}
              onChange={(e) => set({ currency: e.target.value.toUpperCase() })} error={Boolean(errors.currency)}
              helperText={errors.currency} slotProps={{ htmlInput: { maxLength: 3 } }} />
            <TextField size="small" label={t("Importe por cobrar")} required value={values.amount} disabled={!editable}
              onChange={(e) => set({ amount: e.target.value })} error={Boolean(errors.amount)}
              helperText={errors.amount} slotProps={{ htmlInput: { inputMode: "decimal" } }} />
          </Box>
        </FormSection>

        <FormSection title={t("Cobro")}>
          <Box sx={{ display: "grid", gap: 1.5 }}>
            <Box>
              <Typography variant="body2" sx={{ fontWeight: 600 }}>{t("Medios de pago aceptados")}</Typography>
              <FormGroup row>
                {TASK_PAYMENT_METHODS.map((method) => (
                  <FormControlLabel key={method} label={enumLabel("cashPaymentMethod", method)} disabled={!editable}
                    control={<Checkbox size="small" checked={values.acceptedMethods.includes(method)}
                      onChange={(e) => toggleMethod(method, e.target.checked)} />} />
                ))}
              </FormGroup>
              {errors.acceptedMethods && <FormHelperText error>{errors.acceptedMethods}</FormHelperText>}
            </Box>
            <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "1fr", sm: "1fr 1fr" } }}>
              <DateInput label={t("Cobrar desde")} value={values.collectFrom} disabled={!editable} fullWidth clearable
                onChange={(value) => set({ collectFrom: value })}
                helperText={t("Vacío: desde hoy. Se asigna a un viaje de esa fecha en adelante.")} />
              <DateInput label={t("Vencimiento")} value={values.dueDate} disabled={!editable} fullWidth clearable
                onChange={(value) => set({ dueDate: value })} error={Boolean(errors.dueDate)}
                helperText={errors.dueDate ?? t("Opcional")} />
            </Box>
            <TextField size="small" label={t("Nota para el conductor (opcional)")} value={values.notes} disabled={!editable}
              onChange={(e) => set({ notes: e.target.value })} multiline minRows={2}
              slotProps={{ htmlInput: { maxLength: 500 } }} />
          </Box>
        </FormSection>

        {current && isEdit && (
          <FormSection title={t("Cobros registrados")}>
            <Box sx={{ display: "grid", gap: 1 }}>
              <Typography variant="body2">
                {t("Cobrado {{collected}} de {{amount}} · falta {{remaining}}", {
                  collected: formatMoney(current.collected, current.currency), amount: formatMoney(current.amount, current.currency),
                  remaining: formatMoney(current.remaining, current.currency),
                })}
              </Typography>
              {current.shipmentNumber && (
                <Typography variant="body2" color="text.secondary">
                  {t("Asignada al viaje {{trip}} ({{date}})", {
                    trip: current.shipmentNumber, date: fmtDate(current.tripPlanningDate),
                  })}
                </Typography>
              )}
              {detailQuery.isError ? (
                <Alert severity="warning">{describeApiError(detailQuery.error as ApiError)}</Alert>
              ) : current.collections.length === 0 ? (
                <Typography variant="body2" color="text.secondary">{t("Nada cobrado todavía.")}</Typography>
              ) : (
                <Table size="small" sx={dataTableSx}>
                  <TableHead>
                    <TableRow>
                      <TableCell>{t("Fecha")}</TableCell>
                      <TableCell>{t("Medio de pago")}</TableCell>
                      <TableCell className="numeric-col">{t("Importe")}</TableCell>
                      <TableCell>{t("Viaje")}</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {current.collections.map((collection) => (
                      <TableRow key={collection.id}>
                        <TableCell>{fmtDateTime(collection.collectedAt)}</TableCell>
                        <TableCell>
                          {enumLabel("cashPaymentMethod", collection.method)}
                          {collection.kind === "ADJUSTMENT" && ` · ${t("Corrección")}`}
                          {collection.reference && (
                            <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>{collection.reference}</Typography>
                          )}
                        </TableCell>
                        <TableCell className="numeric-col">{formatMoney(collection.amount, collection.currency, { signed: true })}</TableCell>
                        <TableCell>{collection.shipmentNumber ?? "—"}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              )}
            </Box>
          </FormSection>
        )}
        <Typography variant="caption" color="text.secondary">
          {t("TMS registra lo que el conductor cobra; no cobra ni mueve dinero.")}
        </Typography>
      </Box>
    </FormDrawer>
  );
}
