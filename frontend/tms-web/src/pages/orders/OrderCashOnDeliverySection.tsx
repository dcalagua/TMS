import { useState, type KeyboardEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, Box, Button, Checkbox, Chip, FormControlLabel, FormGroup, TextField, Typography } from "@mui/material";
import { EditRounded, PaymentsRounded } from "@mui/icons-material";
import {
  CASH_PAYMENT_METHODS, fetchOrderCashOnDelivery, parseMoney, removeOrderCashOnDelivery, saveOrderCashOnDelivery,
  type CashPaymentMethod, type OrderCashOnDelivery,
} from "../../shared/api/cashOnDeliveryApi";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { LoadingState, SectionHeader } from "../../shared/ui/components";
import { toDecimalInput } from "../../lib/decimal";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDateTime, formatMoney } from "../../lib/locale";
import { confirmDialog, notifyError, notifySuccess } from "../../lib/ui";

interface Props {
  companyId: string;
  orderId: string;
  /** `orders.order:manage` y un pedido no anulado. */
  canEdit: boolean;
}

/**
 * «Cobro contra entrega» de un pedido (V93, ADR-041): cuánto debe cobrar el conductor en la puerta, en
 * qué moneda y con qué medios. Lo fija la oficina aquí o llega del ERP con el pedido. Es un registro:
 * TMS no emite ni cobra nada.
 */
export function OrderCashOnDeliverySection({ companyId, orderId, canEdit }: Props) {
  const queryClient = useQueryClient();
  const queryKey = ["order-cash-on-delivery", companyId, orderId];
  const [editing, setEditing] = useState(false);
  const termsQuery = useQuery({
    queryKey,
    queryFn: ({ signal }) => fetchOrderCashOnDelivery(companyId, orderId, signal),
    enabled: companyId !== "" && orderId !== "",
    retry: false,
  });

  const remove = useMutation({
    mutationFn: () => removeOrderCashOnDelivery(companyId, orderId),
    onSuccess: () => {
      queryClient.setQueryData(queryKey, null);
      notifySuccess(t("Cobro contra entrega retirado"));
    },
    onError: (error) => notifyError(t("No se pudo retirar"), describeApiError(error as ApiError)),
  });

  async function askRemove() {
    const ok = await confirmDialog({
      title: t("¿Quitar el cobro contra entrega?"),
      text: t("El conductor ya no verá nada que cobrar en este pedido."),
      confirmLabel: t("Quitar"), dangerous: true,
    });
    if (ok) remove.mutate();
  }

  const terms = termsQuery.data ?? null;
  return (
    <Box>
      <SectionHeader
        title={t("Cobro contra entrega")}
        actions={canEdit && !editing ? (
          <Button size="small" startIcon={<EditRounded />} onClick={() => setEditing(true)}>
            {terms ? t("Editar") : t("Agregar cobro")}
          </Button>
        ) : undefined}
      />
      {termsQuery.isPending ? (
        <LoadingState minHeight={60} />
      ) : termsQuery.isError ? (
        <Alert severity="warning">{describeApiError(termsQuery.error as ApiError)}</Alert>
      ) : editing ? (
        <TermsForm
          companyId={companyId} orderId={orderId} terms={terms}
          onCancel={() => setEditing(false)}
          onSaved={(saved) => { queryClient.setQueryData(queryKey, saved); setEditing(false); }}
          onRemove={terms ? () => void askRemove() : undefined}
        />
      ) : terms ? (
        <Box sx={{ display: "grid", gap: 0.75 }}>
          <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap" }}>
            <PaymentsRounded aria-hidden color="success" sx={{ fontSize: 20 }} />
            <Typography sx={{ fontWeight: 800, fontSize: 18, fontVariantNumeric: "tabular-nums" }}>
              {formatMoney(terms.amount, terms.currency)}
            </Typography>
            {terms.acceptedMethods.map((method) => (
              <Chip key={method} size="small" variant="outlined" label={enumLabel("cashPaymentMethod", method)} />
            ))}
          </Box>
          <Typography variant="caption" color="text.secondary">
            {[terms.source === "INTEGRATION" ? t("Enviado por el ERP") : t("Registrado en TMS"),
              t("Actualizado {{when}}", { when: fmtDateTime(terms.updatedAt) }), terms.notes].filter(Boolean).join(" · ")}
          </Typography>
        </Box>
      ) : (
        <Typography variant="body2" color="text.secondary">{t("Este pedido no tiene nada que cobrar en la entrega.")}</Typography>
      )}
    </Box>
  );
}

function TermsForm({ companyId, orderId, terms, onCancel, onSaved, onRemove }: {
  companyId: string; orderId: string; terms: OrderCashOnDelivery | null;
  onCancel: () => void; onSaved: (saved: OrderCashOnDelivery) => void; onRemove?: () => void;
}) {
  const [currency, setCurrency] = useState(terms?.currency ?? "PEN");
  const [amount, setAmount] = useState(terms ? toDecimalInput(terms.amount) : "");
  const [methods, setMethods] = useState<CashPaymentMethod[]>(terms?.acceptedMethods ?? ["CASH", "YAPE_PLIN"]);
  const [notes, setNotes] = useState(terms?.notes ?? "");
  const [error, setError] = useState<string | null>(null);

  const save = useMutation({
    mutationFn: (request: Parameters<typeof saveOrderCashOnDelivery>[2]) => saveOrderCashOnDelivery(companyId, orderId, request),
    onSuccess: (saved) => { notifySuccess(t("Cobro contra entrega guardado")); onSaved(saved); },
    onError: (failure) => setError(describeApiError(failure as ApiError)),
  });

  function submit() {
    setError(null);
    const code = currency.trim().toUpperCase();
    if (!/^[A-Z]{3}$/.test(code)) { setError(t("La moneda es un código de tres letras, como PEN o USD.")); return; }
    const value = parseMoney(amount);
    if (value === null) { setError(t("Escribe un importe mayor que cero, con dos decimales como mucho.")); return; }
    if (methods.length === 0) { setError(t("Marca al menos un medio de pago.")); return; }
    save.mutate({ currency: code, amount: value, acceptedMethods: methods, notes: notes.trim() || null });
  }

  /** Dentro del formulario del pedido: Enter no debe guardar el pedido entero. */
  const stopEnter = (event: KeyboardEvent) => { if (event.key === "Enter") event.preventDefault(); };

  return (
    <Box sx={{ display: "grid", gap: 1.5, border: "1px solid", borderColor: "divider", borderRadius: 2, p: 1.5 }} onKeyDown={stopEnter}>
      {error && <Alert severity="error">{error}</Alert>}
      <Box sx={{ display: "grid", gap: 1, gridTemplateColumns: "96px 1fr" }}>
        <TextField size="small" label={t("Moneda")} value={currency} onChange={(e) => setCurrency(e.target.value)}
          slotProps={{ htmlInput: { maxLength: 3 } }} />
        <TextField size="small" label={t("Importe a cobrar")} value={amount} onChange={(e) => setAmount(e.target.value)}
          slotProps={{ htmlInput: { inputMode: "decimal" } }} />
      </Box>
      <Box role="group" aria-label={t("Medios de pago aceptados")}>
        <Typography variant="body2" sx={{ fontWeight: 700 }}>{t("Medios de pago aceptados")}</Typography>
        <FormGroup row>
          {CASH_PAYMENT_METHODS.map((method) => (
            <FormControlLabel
              key={method}
              control={<Checkbox size="small" checked={methods.includes(method)}
                onChange={(e) => setMethods((current) => e.target.checked
                  ? CASH_PAYMENT_METHODS.filter((candidate) => current.includes(candidate) || candidate === method)
                  : current.filter((candidate) => candidate !== method))} />}
              label={enumLabel("cashPaymentMethod", method)}
            />
          ))}
        </FormGroup>
      </Box>
      <TextField size="small" label={t("Observación (opcional)")} value={notes} onChange={(e) => setNotes(e.target.value)}
        slotProps={{ htmlInput: { maxLength: 500 } }} />
      <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap" }}>
        <Button variant="contained" onClick={submit} disabled={save.isPending}>{t("Guardar cobro")}</Button>
        <Button onClick={onCancel} disabled={save.isPending}>{t("Cancelar")}</Button>
        <Box sx={{ flex: 1 }} />
        {onRemove && <Button color="error" onClick={onRemove} disabled={save.isPending}>{t("Quitar cobro")}</Button>}
      </Box>
    </Box>
  );
}
