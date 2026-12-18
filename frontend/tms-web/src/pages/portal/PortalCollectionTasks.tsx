import { useRef, useState } from "react";
import {
  Alert, Box, Button, CircularProgress, Drawer, IconButton, Paper, Typography, useMediaQuery, useTheme,
} from "@mui/material";
import {
  CloseRounded, CloudOffRounded, CloudUploadRounded, ReceiptLongRounded, RequestQuoteRounded, SaveRounded,
} from "@mui/icons-material";
import { parseMoney } from "../../shared/api/cashOnDeliveryApi";
import type { PortalCollectionTask } from "../../shared/api/portalApi";
import { StatusChip } from "../../shared/ui/components";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDate, formatMoney } from "../../lib/locale";
import { R } from "../../theme";
import { usePortalOffline } from "./offline/offlineContext";
import { haptic } from "./offline/network";
import type { ShownStop } from "./offline/overlay";
import { PortalCollectionFields, type CollectionFieldState } from "./PortalCollectionFields";
import {
  initialAmount, initialMethod, taskAsCashOnDelivery, taskCollectable, takesReference, validateTaskCollection,
  type CollectionErrors,
} from "./portalCollection";
import { ExecutionRejectedError, usePortalExecution, type ExecutionOutcome } from "./portalExecution";
import { READABLE_INPUTS, SAFE_AREA, TOUCH_TARGET } from "./portalUi";

const FORM_ID = "portal-task-collection";

const STATUS_TONE: Record<string, "open" | "inProgress" | "done" | "neutral"> = {
  OPEN: "open",
  PARTIAL: "inProgress",
  COLLECTED: "done",
  CANCELLED: "neutral",
};

interface Props {
  companyId: string;
  tripId: string;
  shipmentNumber: string | null;
  stop: ShownStop;
  stopLabel: string;
  /** `portal.delivery:report` con el viaje en ruta. */
  canCollect: boolean;
  evidenceEnabled: boolean;
  onSaved?: (outcome: ExecutionOutcome) => void;
}

/**
 * «Cobros pendientes» de una parada (V98, ADR-046): deudas que el conductor cobra aquí sin entregar
 * nada —una factura anterior, una boleta—. Se cobran una vez marcada la llegada, por la misma cola sin
 * señal que los cobros de pedido, con su `Idempotency-Key`. TMS registra; no mueve dinero (D-01).
 *
 * Sin tareas en la parada (o con la función apagada en la empresa) no se pinta nada.
 */
export function PortalCollectionTasks({
  companyId, tripId, shipmentNumber, stop, stopLabel, canCollect, evidenceEnabled, onSaved,
}: Props) {
  const tasks = stop.collectionTasks ?? [];
  const [collecting, setCollecting] = useState<PortalCollectionTask | null>(null);
  if (tasks.length === 0 || !stop.stopId) return null;
  const reached = (stop.executionStatus ?? "PENDING") !== "PENDING";

  return (
    <Box component="section" aria-labelledby={`tasks-${stop.stopId}`} sx={{ display: "grid", gap: 0.75 }}>
      <Typography id={`tasks-${stop.stopId}`} component="h3"
        sx={{ fontWeight: 800, fontSize: 15, display: "flex", alignItems: "center", gap: 0.5 }}>
        <RequestQuoteRounded aria-hidden color="warning" sx={{ fontSize: 20 }} />
        {t("Cobros pendientes")}
      </Typography>
      <Box component="ul" sx={{ listStyle: "none", m: 0, p: 0, display: "grid", gap: 0.75 }}>
        {tasks.map((task) => {
          const queued = task.collections.some((collection) => collection.id.startsWith("pending-"));
          return (
            <Paper component="li" key={task.taskId} variant="outlined" sx={{
              borderRadius: `${R.md}px`, px: 1.5, py: 1, display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap",
              borderLeft: "5px solid", borderLeftColor: task.remaining > 0 ? "warning.main" : "success.main",
            }}>
              <ReceiptLongRounded aria-hidden sx={{ fontSize: 20, color: "text.secondary" }} />
              <Box sx={{ flex: 1, minWidth: 0 }}>
                <Typography sx={{ fontWeight: 800, fontSize: 16 }}>
                  {`${enumLabel("collectionDocumentType", task.documentType)} ${task.documentNumber}`}
                </Typography>
                <Typography color="text.secondary" sx={{ fontSize: 14 }}>
                  {[task.customerName, task.dueDate ? t("Vence {{date}}", { date: fmtDate(task.dueDate) }) : null]
                    .filter(Boolean).join(" · ")}
                </Typography>
                <Box sx={{ display: "flex", gap: 0.75, alignItems: "center", flexWrap: "wrap", mt: 0.25 }}>
                  <StatusChip label={enumLabel("collectionTaskStatus", task.status)} tone={STATUS_TONE[task.status] ?? "neutral"} />
                  {queued && <StatusChip tone="inProgress" icon={<CloudUploadRounded />} label={t("Pendiente de sincronizar")} />}
                  <Typography sx={{ fontSize: 14, fontWeight: 700, fontVariantNumeric: "tabular-nums" }}
                    color={task.remaining > 0 ? "warning.main" : "success.main"}>
                    {task.remaining > 0
                      ? t("Falta {{remaining}} de {{amount}}", {
                        remaining: formatMoney(task.remaining, task.currency), amount: formatMoney(task.amount, task.currency),
                      })
                      : t("Cobrado {{amount}}", { amount: formatMoney(task.collected, task.currency) })}
                  </Typography>
                </Box>
                {task.notes && <Typography color="text.secondary" sx={{ fontSize: 13, mt: 0.25 }}>{task.notes}</Typography>}
              </Box>
              {canCollect && reached && taskCollectable(task) && (
                <Button
                  variant="contained" color="success" onClick={() => setCollecting(task)}
                  aria-label={`${t("Cobrar")} ${task.documentNumber}`}
                  sx={{ minHeight: 48, fontWeight: 800, textTransform: "none", width: { xs: "100%", sm: "auto" } }}
                >
                  {t("Cobrar")}
                </Button>
              )}
            </Paper>
          );
        })}
      </Box>
      {canCollect && !reached && tasks.some(taskCollectable) && (
        <Typography color="text.secondary" sx={{ fontSize: 14 }}>
          {t("Marca «Llegué» para registrar los cobros de esta parada.")}
        </Typography>
      )}
      {collecting && (
        <PortalTaskCollectionDrawer
          key={collecting.taskId}
          companyId={companyId} tripId={tripId} shipmentNumber={shipmentNumber}
          stopId={stop.stopId} stopLabel={stopLabel} task={collecting} evidenceEnabled={evidenceEnabled}
          onClose={() => setCollecting(null)} onSaved={onSaved}
        />
      )}
    </Box>
  );
}

interface DrawerProps {
  companyId: string;
  tripId: string;
  shipmentNumber: string | null;
  stopId: string;
  stopLabel: string;
  task: PortalCollectionTask;
  evidenceEnabled: boolean;
  onClose: () => void;
  onSaved?: (outcome: ExecutionOutcome) => void;
}

/**
 * Cobrar una tarea: el mismo paso «Cobro» que un pedido (medio, importe hasta lo que falta, referencia
 * y foto del voucher), con la `Idempotency-Key` fijada al abrir el panel: un reenvío no cobra dos veces.
 */
export function PortalTaskCollectionDrawer({
  companyId, tripId, shipmentNumber, stopId, stopLabel, task, evidenceEnabled, onClose, onSaved,
}: DrawerProps) {
  const offline = usePortalOffline();
  const run = usePortalExecution(companyId, tripId, shipmentNumber);
  const theme = useTheme();
  const wide = useMediaQuery(theme.breakpoints.up("sm"));
  const [idempotencyKey] = useState(() => crypto.randomUUID());
  const happenedAt = useRef<string | null>(null);
  const cod = taskAsCashOnDelivery(task);
  const [value, setValue] = useState<CollectionFieldState>(() => ({
    method: initialMethod(cod), amount: initialAmount(cod), reference: "", voucher: [],
  }));
  const [errors, setErrors] = useState<CollectionErrors>({});
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const documentLabel = `${enumLabel("collectionDocumentType", task.documentType)} ${task.documentNumber}`;

  async function submit() {
    if (submitting) return;
    const found = validateTaskCollection({ ...value, voucher: value.voucher[0]?.file ?? null }, task);
    setErrors(found);
    setSubmitError(null);
    if (Object.keys(found).length > 0 || value.method === null) { haptic([80, 50, 80]); return; }
    happenedAt.current ??= new Date().toISOString();
    setSubmitting(true);
    try {
      const outcome = await run(
        {
          type: "COLLECT_TASK", stopId, taskId: task.taskId,
          input: {
            method: value.method,
            amount: parseMoney(value.amount) ?? 0,
            currency: task.currency,
            reference: takesReference(value.method) ? value.reference.trim() || null : null,
            collectedAt: happenedAt.current,
            voucher: evidenceEnabled ? value.voucher[0]?.file ?? null : null,
          },
        },
        `${t("Cobro")} · ${documentLabel}`,
        idempotencyKey, happenedAt.current,
      );
      haptic([30, 40, 30]);
      onSaved?.(outcome);
      onClose();
    } catch (error) {
      haptic([80, 50, 80]);
      setSubmitError(error instanceof ExecutionRejectedError ? error.message : t("No se pudo guardar."));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <Drawer
      anchor={wide ? "right" : "bottom"} open onClose={() => { if (!submitting) onClose(); }}
      sx={{ zIndex: (th) => th.zIndex.drawer + 2 }}
      slotProps={{
        paper: {
          role: "dialog", "aria-labelledby": "task-collection-title",
          sx: {
            display: "flex", flexDirection: "column", backgroundImage: "none", ...READABLE_INPUTS,
            ...(wide
              ? { width: 480, maxWidth: "100%", height: "100%" }
              : {
                maxHeight: `calc(100dvh - ${SAFE_AREA.top} - 12px)`,
                borderTopLeftRadius: `${R.xl}px`, borderTopRightRadius: `${R.xl}px`,
                pl: SAFE_AREA.left, pr: SAFE_AREA.right,
              }),
          },
        },
      }}
    >
      <Box sx={{ display: "flex", alignItems: "flex-start", gap: 1, px: 2, pt: 1.5, pb: 1.5, borderBottom: "1px solid", borderColor: "divider" }}>
        <Box sx={{ flex: 1, minWidth: 0 }}>
          <Typography id="task-collection-title" component="h2" sx={{ fontWeight: 800, fontSize: 19 }}>
            {t("Cobrar {{document}}", { document: documentLabel })}
          </Typography>
          <Typography color="text.secondary" sx={{ fontSize: 15 }}>
            {[stopLabel, task.customerName].filter(Boolean).join(" · ")}
          </Typography>
        </Box>
        <IconButton onClick={onClose} aria-label={t("Cerrar")} disabled={submitting} sx={{ width: 48, height: 48 }}>
          <CloseRounded />
        </IconButton>
      </Box>
      <Box
        component="form" id={FORM_ID} noValidate
        onSubmit={(event) => { event.preventDefault(); void submit(); }}
        sx={{ flex: 1, overflowY: "auto", px: 2, py: 2, display: "grid", alignContent: "start", gap: 2 }}
      >
        {!offline.online && (
          <Alert severity="warning" icon={<CloudOffRounded />} sx={{ fontSize: 15 }}>
            {t("Sin conexión. El cobro se guardará en el teléfono y se enviará al recuperar señal.")}
          </Alert>
        )}
        <PortalCollectionFields
          cod={cod} value={value} errors={errors} evidenceEnabled={evidenceEnabled} disabled={submitting}
          onChange={(next) => { setValue(next); setErrors({}); }}
        />
        <Typography color="text.secondary" sx={{ fontSize: 13 }}>
          {t("TMS registra lo que cobraste; no mueve dinero. Entrega el efectivo y los cheques en la liquidación de caja.")}
        </Typography>
      </Box>
      <Box sx={{ borderTop: "1px solid", borderColor: "divider", px: 2, pt: 1.5, pb: `calc(${SAFE_AREA.bottom} + 12px)`, display: "grid", gap: 1 }}>
        {submitError && <Alert severity="error" sx={{ fontSize: 15 }}>{submitError}</Alert>}
        <Button
          type="submit" form={FORM_ID} variant="contained" size="large" fullWidth disabled={submitting}
          color={offline.online ? "primary" : "warning"}
          startIcon={submitting ? <CircularProgress size={22} color="inherit" /> : offline.online ? <SaveRounded /> : <CloudOffRounded />}
          sx={{ minHeight: TOUCH_TARGET, fontSize: 18, fontWeight: 800 }}
        >
          {submitting ? t("Guardando...") : offline.online ? t("Guardar cobro") : t("Guardar cobro sin conexión")}
        </Button>
      </Box>
    </Drawer>
  );
}
