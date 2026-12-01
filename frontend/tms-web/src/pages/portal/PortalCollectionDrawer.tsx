import { useRef, useState } from "react";
import { Alert, Box, Button, CircularProgress, Drawer, IconButton, Typography, useMediaQuery, useTheme } from "@mui/material";
import { CloseRounded, CloudOffRounded, SaveRounded } from "@mui/icons-material";
import { parseMoney } from "../../shared/api/cashOnDeliveryApi";
import type { PortalCashOnDelivery } from "../../shared/api/portalApi";
import { t } from "../../lib/i18n";
import { R } from "../../theme";
import { usePortalOffline } from "./offline/offlineContext";
import { haptic } from "./offline/network";
import type { ShownOrder } from "./offline/overlay";
import { PortalCollectionFields, type CollectionFieldState } from "./PortalCollectionFields";
import { initialAmount, initialMethod, takesReference, validateCollection, type CollectionErrors } from "./portalCollection";
import { ExecutionRejectedError, usePortalExecution, type ExecutionOutcome } from "./portalExecution";
import { READABLE_INPUTS, SAFE_AREA, TOUCH_TARGET } from "./portalUi";

const FORM_ID = "portal-collection-record";

interface Props {
  companyId: string;
  tripId: string;
  shipmentNumber: string | null;
  stopId: string;
  stopLabel: string;
  order: ShownOrder & { cashOnDelivery: PortalCashOnDelivery };
  evidenceEnabled: boolean;
  onClose: () => void;
  onSaved?: (outcome: ExecutionOutcome) => void;
}

/**
 * «Registrar cobro» (V93, ADR-041): un pago de un pedido ya entregado en esta parada —la segunda parte
 * de un pago partido, o el dinero que llegó después de la mercadería—. Va por la misma cola sin señal
 * que las paradas, con su `Idempotency-Key` fijada al abrir el panel: un reenvío no cobra dos veces.
 */
export function PortalCollectionDrawer({
  companyId, tripId, shipmentNumber, stopId, stopLabel, order, evidenceEnabled, onClose, onSaved,
}: Props) {
  const offline = usePortalOffline();
  const run = usePortalExecution(companyId, tripId, shipmentNumber);
  const theme = useTheme();
  const wide = useMediaQuery(theme.breakpoints.up("sm"));
  const [idempotencyKey] = useState(() => crypto.randomUUID());
  const happenedAt = useRef<string | null>(null);
  const cod = order.cashOnDelivery;
  const [value, setValue] = useState<CollectionFieldState>(() => ({
    method: initialMethod(cod), amount: initialAmount(cod), reference: "", voucher: [],
  }));
  const [errors, setErrors] = useState<CollectionErrors>({});
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  async function submit() {
    if (submitting) return;
    const found = validateCollection({ ...value, voucher: value.voucher[0]?.file ?? null }, cod);
    setErrors(found);
    setSubmitError(null);
    if (Object.keys(found).length > 0 || value.method === null) { haptic([80, 50, 80]); return; }
    happenedAt.current ??= new Date().toISOString();
    setSubmitting(true);
    try {
      const outcome = await run(
        {
          type: "COLLECT", stopId, orderId: order.orderId,
          input: {
            method: value.method,
            amount: parseMoney(value.amount) ?? 0,
            currency: cod.currency,
            reference: takesReference(value.method) ? value.reference.trim() || null : null,
            collectedAt: happenedAt.current,
            voucher: evidenceEnabled && value.method !== "CREDIT" ? value.voucher[0]?.file ?? null : null,
          },
        },
        `${t("Cobro")} · ${order.orderNumber}`,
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
          role: "dialog", "aria-labelledby": "collection-title",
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
          <Typography id="collection-title" component="h2" sx={{ fontWeight: 800, fontSize: 19 }}>
            {t("Registrar cobro del pedido {{order}}", { order: order.orderNumber })}
          </Typography>
          <Typography color="text.secondary" sx={{ fontSize: 15 }}>
            {[stopLabel, order.customerName].filter(Boolean).join(" · ")}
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
