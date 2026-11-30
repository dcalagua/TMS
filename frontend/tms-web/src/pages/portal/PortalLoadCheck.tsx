import { useMemo, useRef, useState } from "react";
import {
  Alert, Box, Button, Checkbox, CircularProgress, FormControlLabel, IconButton, MenuItem, Paper, TextField,
  Typography,
} from "@mui/material";
import {
  AddRounded, CheckCircleRounded, CloseRounded, CloudOffRounded, CloudUploadRounded, DeleteOutlineRounded,
  FactCheckRounded, ImageRounded, WarningAmberRounded,
} from "@mui/icons-material";
import {
  LOAD_DISCREPANCY_KINDS, fetchPortalLoadCheck,
  type LoadCheckDiscrepancyInput, type LoadDiscrepancyKind, type TripLoadCheck,
} from "../../shared/api/driverAppApi";
import type { PortalOrderLine } from "../../shared/api/portalApi";
import { StatusChip } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtQuantity, fmtTime } from "../../lib/locale";
import { R } from "../../theme";
import { usePortalOffline } from "./offline/offlineContext";
import { haptic } from "./offline/network";
import type { ShownStop } from "./offline/overlay";
import { isDriverEntry } from "./offline/types";
import { usePortalQuery } from "./offline/usePortalQuery";
import { portalLoadCheckKey, useDriverAction } from "./driverAppOutbox";
import { ExecutionRejectedError, type ExecutionOutcome } from "./portalExecution";
import { PhotoPickerButton, PortalSheet } from "./PortalSheet";
import { TOUCH_TARGET } from "./portalUi";

export const DISCREPANCY_LABEL: Record<LoadDiscrepancyKind, string> = {
  MISSING: "Falta",
  EXTRA: "Sobra",
  DAMAGED: "Dañado",
};

/** Dónde está la confirmación de carga de un viaje, contando lo que espera en la cola del teléfono. */
export interface LoadCheckState {
  mode: TripLoadCheck["mode"];
  /** Confirmada en el servidor, o esperando en la cola: en ambos casos las paradas pueden empezar. */
  done: boolean;
  pendingSync: boolean;
  /** REQUIRED y aún sin confirmar: las paradas esperan. */
  blocksStops: boolean;
  view: TripLoadCheck | null;
}

export function usePortalLoadCheck(companyId: string, tripId: string, enabled = true): LoadCheckState {
  const { entries } = usePortalOffline();
  const query = usePortalQuery({
    queryKey: portalLoadCheckKey(companyId, tripId),
    companyId,
    snapshotKey: `loadcheck:${tripId}`,
    fetcher: (signal) => fetchPortalLoadCheck(companyId, tripId, signal),
    enabled: enabled && companyId !== "" && tripId !== "",
  });
  const view = query.data?.data ?? null;
  const queued = entries.some((entry) => isDriverEntry(entry) && entry.tripId === tripId
    && entry.action.type === "LOAD_CHECK" && entry.state !== "FAILED");
  const mode = view?.mode ?? "OPTIONAL";
  const done = view?.check != null || queued;
  return { mode, done, pendingSync: queued && view?.check == null, blocksStops: mode === "REQUIRED" && !done, view };
}

/**
 * La tarjeta de la carga en el viaje (V82): pide confirmarla antes de la primera parada —obligatorio
 * u opcional según la empresa— o resume lo que se confirmó. No se enseña si la empresa no la usa.
 */
export function PortalLoadCheckCard({ state, canExecute, onOpen }: {
  state: LoadCheckState;
  canExecute: boolean;
  onOpen: () => void;
}) {
  if (state.mode === "OFF" && !state.view?.check) return null;
  const check = state.view?.check ?? null;
  if (check || state.pendingSync) {
    const discrepancies = check?.discrepancies.length ?? 0;
    return (
      <Paper variant="outlined" sx={{
        p: 1.5, borderRadius: `${R.lg}px`, display: "flex", gap: 1, alignItems: "center", flexWrap: "wrap",
        borderLeft: "5px solid", borderLeftColor: discrepancies > 0 ? "warning.main" : "success.main",
      }}>
        {discrepancies > 0 ? <WarningAmberRounded color="warning" /> : <CheckCircleRounded color="success" />}
        <Box sx={{ flex: 1, minWidth: 0 }}>
          <Typography sx={{ fontWeight: 800, fontSize: 16 }}>
            {discrepancies > 0
              ? t("Carga confirmada con {{n}} diferencias", { n: discrepancies })
              : t("Carga confirmada")}
          </Typography>
          {check && (
            <Typography color="text.secondary" sx={{ fontSize: 14 }}>
              {t("A las {{time}}", { time: fmtTime(check.checkedAt) })}
              {discrepancies > 0 && ` · ${t("La oficina ya tiene la incidencia.")}`}
            </Typography>
          )}
        </Box>
        {state.pendingSync && <StatusChip tone="inProgress" icon={<CloudUploadRounded />} label={t("Pendiente de sincronizar")} />}
      </Paper>
    );
  }
  return (
    <Paper variant="outlined" sx={{
      p: 1.5, borderRadius: `${R.lg}px`, display: "grid", gap: 1,
      borderLeft: "5px solid", borderLeftColor: state.mode === "REQUIRED" ? "warning.main" : "primary.main",
    }}>
      <Typography sx={{ fontWeight: 800, fontSize: 16, display: "flex", gap: 1, alignItems: "center" }}>
        <FactCheckRounded color="primary" /> {t("Confirmar la carga")}
      </Typography>
      <Typography color="text.secondary" sx={{ fontSize: 15 }}>
        {state.mode === "REQUIRED"
          ? t("Antes de la primera parada, revisa que llevas lo que dice el viaje. Es obligatorio en esta empresa.")
          : t("Antes de salir, revisa que llevas lo que dice el viaje y avisa de lo que falte o venga dañado.")}
      </Typography>
      {canExecute && (
        <Button variant="contained" onClick={onOpen} startIcon={<FactCheckRounded />}
          sx={{ minHeight: TOUCH_TARGET, fontSize: 17, fontWeight: 800, textTransform: "none" }}>
          {t("Revisar la carga")}
        </Button>
      )}
    </Paper>
  );
}

interface DiscrepancyDraft {
  key: string;
  orderId: string;
  orderLineId: string;
  kind: LoadDiscrepancyKind;
  quantity: string;
  reason: string;
}

interface ChecklistOrder {
  orderId: string;
  orderNumber: string;
  customerName: string | null;
  stopLabel: string;
  pallets: number | null;
  weightKg: number | null;
  lines: PortalOrderLine[];
  documentCount: number;
}

/** Los pedidos del viaje, parada por parada, con sus productos: lo que el conductor revisa. */
export function checklistOf(stops: ShownStop[]): ChecklistOrder[] {
  return stops.filter((stop) => stop.stopId !== null).flatMap((stop) => stop.orders.map((order) => ({
    orderId: order.orderId,
    orderNumber: order.orderNumber,
    customerName: order.customerName,
    stopLabel: stop.sequence !== null ? t("Parada {{n}}", { n: stop.sequence }) : t("Parada"),
    pallets: order.assignedPallets,
    weightKg: order.assignedWeightKg,
    lines: order.lines ?? [],
    documentCount: stop.documents.filter((doc) => doc.orderNumbers.includes(order.orderNumber)).length,
  })));
}

/** Las reglas del formulario, las del servidor, antes de enviar nada. */
export function validateLoadCheck(orders: ChecklistOrder[], confirmed: Set<string>,
  drafts: DiscrepancyDraft[]): string | null {
  const flagged = new Set(drafts.map((draft) => draft.orderId));
  if (orders.some((order) => !confirmed.has(order.orderId) && !flagged.has(order.orderId))) {
    return t("Marca cada pedido como revisado o anota su diferencia.");
  }
  for (const draft of drafts) {
    if (draft.reason.trim() === "") return t("Cuenta qué pasa con cada diferencia.");
    const quantity = draft.quantity.trim().replace(",", ".");
    if (quantity !== "" && !(Number(quantity) > 0)) return t("Las cantidades deben ser mayores que cero.");
  }
  return null;
}

/**
 * La hoja de la confirmación de carga (V82): cada pedido del viaje con sus cantidades para marcarlo
 * revisado, o anotar lo que falta, sobra o viene dañado con su motivo; una foto opcional del camión
 * cargado. Un control, no un despacho: no mueve el viaje. Con diferencias, la oficina recibe una
 * incidencia. Funciona sin señal.
 */
export function PortalLoadCheckDrawer({ companyId, tripId, shipmentNumber, stops, photosEnabled, onClose, onSaved }: {
  companyId: string;
  tripId: string;
  shipmentNumber: string | null;
  stops: ShownStop[];
  photosEnabled: boolean;
  onClose: () => void;
  onSaved: (outcome: ExecutionOutcome) => void;
}) {
  const offline = usePortalOffline();
  const run = useDriverAction(companyId, tripId, shipmentNumber);
  const [idempotencyKey] = useState(() => crypto.randomUUID());
  const checkedAt = useRef<string | null>(null);
  const orders = useMemo(() => checklistOf(stops), [stops]);
  const [confirmed, setConfirmed] = useState<Set<string>>(new Set());
  const [drafts, setDrafts] = useState<DiscrepancyDraft[]>([]);
  const [notes, setNotes] = useState("");
  const [photo, setPhoto] = useState<Blob | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  function toggle(orderId: string, value: boolean) {
    haptic(10);
    setConfirmed((current) => {
      const next = new Set(current);
      if (value) next.add(orderId); else next.delete(orderId);
      return next;
    });
    setError(null);
  }

  function addDraft(orderId: string) {
    setDrafts((current) => [...current, {
      key: crypto.randomUUID(), orderId, orderLineId: "", kind: "MISSING", quantity: "", reason: "",
    }]);
    setConfirmed((current) => { const next = new Set(current); next.delete(orderId); return next; });
  }

  function updateDraft(key: string, patch: Partial<DiscrepancyDraft>) {
    setDrafts((current) => current.map((draft) => draft.key === key ? { ...draft, ...patch } : draft));
    setError(null);
  }

  async function submit() {
    if (submitting) return;
    const problem = validateLoadCheck(orders, confirmed, drafts);
    if (problem) { setError(problem); haptic([80, 50, 80]); return; }
    checkedAt.current ??= new Date().toISOString();
    const discrepancies: LoadCheckDiscrepancyInput[] = drafts.map((draft) => {
      const raw = draft.quantity.trim().replace(",", ".");
      return {
        orderId: draft.orderId, orderLineId: draft.orderLineId || null, kind: draft.kind,
        quantity: raw === "" ? null : Number(raw), reason: draft.reason.trim(),
      };
    });
    setSubmitting(true);
    try {
      const outcome = await run({
        type: "LOAD_CHECK",
        input: { checkedAt: checkedAt.current, notes: notes.trim() || null, discrepancies, photo: photosEnabled ? photo : null },
      }, discrepancies.length > 0
        ? t("Carga con {{n}} diferencias", { n: discrepancies.length })
        : t("Carga confirmada"), idempotencyKey, checkedAt.current);
      haptic([30, 40, 30]);
      onSaved(outcome);
      onClose();
    } catch (failure) {
      haptic([80, 50, 80]);
      setError(failure instanceof ExecutionRejectedError ? failure.message : t("No se pudo guardar."));
    } finally {
      setSubmitting(false);
    }
  }

  const reviewed = orders.filter((order) => confirmed.has(order.orderId)
    || drafts.some((draft) => draft.orderId === order.orderId)).length;

  return (
    <PortalSheet
      labelId="load-check-title" title={t("Confirmar la carga")} busy={submitting} onClose={onClose}
      subtitle={t("{{done}} de {{total}} pedidos revisados", { done: reviewed, total: orders.length })}
      footer={(
        <>
          {error && <Alert severity="error" sx={{ fontSize: 15 }}>{error}</Alert>}
          <Button
            variant="contained" size="large" fullWidth disabled={submitting} onClick={() => void submit()}
            color={drafts.length > 0 ? "warning" : "primary"}
            startIcon={submitting ? <CircularProgress size={22} color="inherit" /> : <FactCheckRounded />}
            sx={{ minHeight: TOUCH_TARGET, fontSize: 18, fontWeight: 800 }}
          >
            {submitting ? t("Guardando...")
              : drafts.length > 0 ? t("Confirmar con {{n}} diferencias", { n: drafts.length }) : t("Confirmar carga completa")}
          </Button>
        </>
      )}
    >
      <Box sx={{ flex: 1, overflowY: "auto", px: 2, py: 2, display: "grid", alignContent: "start", gap: 1.5 }}>
        {!offline.online && (
          <Alert severity="warning" icon={<CloudOffRounded />} sx={{ fontSize: 15 }}>
            {t("Sin conexión. Se guardará en el teléfono y se enviará al recuperar señal.")}
          </Alert>
        )}
        {orders.length === 0 && (
          <Typography color="text.secondary">{t("Este viaje no tiene pedidos que revisar.")}</Typography>
        )}
        {orders.map((order) => {
          const own = drafts.filter((draft) => draft.orderId === order.orderId);
          return (
            <Paper key={order.orderId} variant="outlined" sx={{ p: 1.25, borderRadius: `${R.md}px`, display: "grid", gap: 1 }}>
              <FormControlLabel
                sx={{ m: 0, alignItems: "flex-start" }}
                control={(
                  <Checkbox
                    checked={confirmed.has(order.orderId)} disabled={own.length > 0}
                    onChange={(event) => toggle(order.orderId, event.target.checked)}
                    slotProps={{ input: { "aria-label": t("Pedido {{n}} revisado", { n: order.orderNumber }) } }}
                    sx={{ p: 1 }}
                  />
                )}
                label={(
                  <Box sx={{ pt: 0.75 }}>
                    <Typography sx={{ fontWeight: 800, fontSize: 16 }}>{order.orderNumber}</Typography>
                    <Typography color="text.secondary" sx={{ fontSize: 14 }}>
                      {[order.stopLabel, order.customerName,
                        order.pallets !== null ? t("{{n}} pallets", { n: fmtQuantity(order.pallets) }) : null,
                        order.weightKg !== null ? `${fmtQuantity(order.weightKg)} kg` : null,
                        order.documentCount > 0 ? t("{{n}} documentos", { n: order.documentCount }) : null,
                      ].filter(Boolean).join(" · ")}
                    </Typography>
                  </Box>
                )}
              />
              {order.lines.length > 0 && (
                <Box component="ul" sx={{ m: 0, pl: 6.5, display: "grid", gap: 0.25 }}>
                  {order.lines.map((line) => (
                    <Typography component="li" key={line.orderLineId} sx={{ fontSize: 14, fontVariantNumeric: "tabular-nums" }}>
                      {`${fmtQuantity(line.quantity)} ${line.uom} · ${line.materialCode}`}
                      {line.materialDescription ? ` · ${line.materialDescription}` : ""}
                    </Typography>
                  ))}
                </Box>
              )}
              {own.map((draft) => (
                <DiscrepancyForm
                  key={draft.key} draft={draft} lines={order.lines} disabled={submitting}
                  onChange={(patch) => updateDraft(draft.key, patch)}
                  onRemove={() => setDrafts((current) => current.filter((candidate) => candidate.key !== draft.key))}
                />
              ))}
              <Button
                variant="text" color="warning" startIcon={<AddRounded />} disabled={submitting}
                onClick={() => addDraft(order.orderId)}
                sx={{ justifySelf: "start", minHeight: 44, fontWeight: 700, textTransform: "none" }}
              >
                {t("Anotar diferencia")}
              </Button>
            </Paper>
          );
        })}
        <TextField
          fullWidth multiline minRows={2} label={t("Observación (opcional)")} value={notes}
          onChange={(event) => setNotes(event.target.value)} slotProps={{ htmlInput: { maxLength: 1000 } }}
        />
        {photosEnabled && (
          photo ? (
            <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
              <ImageRounded color="action" />
              <Typography sx={{ flex: 1, fontSize: 15 }}>{t("Foto del camión cargado")}</Typography>
              <IconButton aria-label={t("Quitar foto")} onClick={() => setPhoto(null)}><CloseRounded /></IconButton>
            </Box>
          ) : (
            <PhotoPickerButton label={t("Foto del camión cargado (opcional)")} disabled={submitting}
              onPicked={setPhoto} onProblem={setError} />
          )
        )}
      </Box>
    </PortalSheet>
  );
}

function DiscrepancyForm({ draft, lines, disabled, onChange, onRemove }: {
  draft: DiscrepancyDraft;
  lines: PortalOrderLine[];
  disabled: boolean;
  onChange: (patch: Partial<DiscrepancyDraft>) => void;
  onRemove: () => void;
}) {
  return (
    <Box sx={{ display: "grid", gap: 1, p: 1, borderRadius: `${R.md}px`, bgcolor: "action.hover" }}>
      <Box sx={{ display: "grid", gridTemplateColumns: "minmax(0, 1fr) minmax(0, 1fr) auto", gap: 1, alignItems: "center" }}>
        <TextField
          select size="small" label={t("Qué pasa")} value={draft.kind} disabled={disabled}
          onChange={(event) => onChange({ kind: event.target.value as LoadDiscrepancyKind })}
        >
          {LOAD_DISCREPANCY_KINDS.map((kind) => <MenuItem key={kind} value={kind}>{t(DISCREPANCY_LABEL[kind])}</MenuItem>)}
        </TextField>
        <TextField
          size="small" label={t("Cantidad")} value={draft.quantity} disabled={disabled}
          onChange={(event) => onChange({ quantity: event.target.value })}
          slotProps={{ htmlInput: { inputMode: "decimal" } }}
        />
        <IconButton aria-label={t("Quitar diferencia")} onClick={onRemove} disabled={disabled}>
          <DeleteOutlineRounded />
        </IconButton>
      </Box>
      {lines.length > 0 && (
        <TextField
          select size="small" label={t("Producto")} value={draft.orderLineId} disabled={disabled}
          onChange={(event) => onChange({ orderLineId: event.target.value })}
        >
          <MenuItem value="">{t("Todo el pedido")}</MenuItem>
          {lines.map((line) => (
            <MenuItem key={line.orderLineId} value={line.orderLineId}>
              {`${line.materialCode} · ${fmtQuantity(line.quantity)} ${line.uom}`}
            </MenuItem>
          ))}
        </TextField>
      )}
      <TextField
        size="small" label={t("Motivo (obligatorio)")} value={draft.reason} disabled={disabled}
        onChange={(event) => onChange({ reason: event.target.value })}
        slotProps={{ htmlInput: { maxLength: 300 } }}
      />
    </Box>
  );
}
