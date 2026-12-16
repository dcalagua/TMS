import { Box, TextField, ToggleButton, ToggleButtonGroup, Typography } from "@mui/material";
import { PaymentsRounded } from "@mui/icons-material";
import type { CashPaymentMethod } from "../../shared/api/cashOnDeliveryApi";
import type { PortalCashOnDelivery } from "../../shared/api/portalApi";
import { PhotoPicker, type PickedPhoto } from "../../shared/ui/PhotoPicker";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { addMoney } from "../../lib/decimal";
import { formatMoney } from "../../lib/locale";
import { R } from "../../theme";
import { takesReference, type CollectionErrors } from "./portalCollection";

export interface CollectionFieldState {
  method: CashPaymentMethod | null;
  amount: string;
  reference: string;
  voucher: PickedPhoto[];
}

interface Props {
  cod: PortalCashOnDelivery;
  value: CollectionFieldState;
  onChange: (next: CollectionFieldState) => void;
  errors: CollectionErrors;
  evidenceEnabled: boolean;
  disabled?: boolean;
}

/**
 * El paso «Cobro» (V93, ADR-041), para el teléfono: lo que falta cobrar en grande, los medios que el
 * pedido acepta como botones de un toque, el importe ya escrito con lo que falta, la referencia donde
 * la hay (transferencia, Yape/Plin, cheque) y la foto del voucher si este sistema guarda fotos.
 */
export function PortalCollectionFields({ cod, value, onChange, errors, evidenceEnabled, disabled = false }: Props) {
  const set = (patch: Partial<CollectionFieldState>) => onChange({ ...value, ...patch });
  return (
    <Box role="group" aria-labelledby="collection-label" sx={{ display: "grid", gap: 1.5 }}>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
        <PaymentsRounded aria-hidden color="success" />
        <Typography component="h3" id="collection-label" sx={{ fontWeight: 800, fontSize: 17, flex: 1 }}>
          {t("Cobro")}
        </Typography>
      </Box>
      <Box sx={{ border: "2px solid", borderColor: "success.main", borderRadius: `${R.md}px`, px: 1.5, py: 1 }}>
        <Typography color="text.secondary" sx={{ fontSize: 14 }}>{t("Por cobrar")}</Typography>
        <Typography sx={{ fontWeight: 800, fontSize: 26, fontVariantNumeric: "tabular-nums" }}>
          {formatMoney(cod.remaining, cod.currency)}
        </Typography>
        {(cod.paid > 0 || cod.onCredit > 0) && (
          <Typography color="text.secondary" sx={{ fontSize: 14, fontVariantNumeric: "tabular-nums" }}>
            {t("Cobrado {{paid}} de {{amount}}", { paid: formatMoney(addMoney(cod.paid, cod.onCredit), cod.currency), amount: formatMoney(cod.amount, cod.currency) })}
          </Typography>
        )}
      </Box>

      <Box>
        <Typography id="collection-method-label" sx={{ fontWeight: 700, fontSize: 15, mb: 0.75 }}>{t("¿Cómo pagó?")}</Typography>
        <ToggleButtonGroup
          exclusive value={value.method} aria-labelledby="collection-method-label"
          onChange={(_e, next: CashPaymentMethod | null) => { if (next !== null) set({ method: next }); }}
          sx={{ display: "flex", flexWrap: "wrap", gap: 1 }}
        >
          {cod.acceptedMethods.map((method) => (
            <ToggleButton
              key={method} value={method} disabled={disabled}
              sx={{
                minHeight: 48, px: 2, fontWeight: 800, fontSize: 16, textTransform: "none",
                border: "2px solid !important", borderColor: (th) => `${th.palette.divider} !important`,
                borderRadius: `${R.md}px !important`, m: "0 !important",
                "&.Mui-selected, &.Mui-selected:hover": {
                  bgcolor: "success.main", color: "success.contrastText",
                  borderColor: (th) => `${th.palette.success.main} !important`,
                },
              }}
            >
              {enumLabel("cashPaymentMethod", method)}
            </ToggleButton>
          ))}
        </ToggleButtonGroup>
        {errors.method && <Typography color="error" sx={{ mt: 0.5, fontWeight: 700, fontSize: 14 }}>{errors.method}</Typography>}
      </Box>

      <TextField
        label={t("Importe cobrado ({{currency}})", { currency: cod.currency })}
        value={value.amount} disabled={disabled}
        onChange={(e) => set({ amount: e.target.value })}
        error={Boolean(errors.amount)}
        helperText={errors.amount ?? (value.method === "CREDIT" ? t("Crédito: queda en la cuenta del cliente, no es dinero.") : undefined)}
        slotProps={{ htmlInput: { inputMode: "decimal", autoComplete: "off" } }}
      />

      {takesReference(value.method) && (
        <TextField
          label={value.method === "CHECK" ? t("N.º de cheque (opcional)") : t("N.º de operación (opcional)")}
          value={value.reference} disabled={disabled}
          onChange={(e) => set({ reference: e.target.value })}
          slotProps={{ htmlInput: { maxLength: 100, autoComplete: "off" } }}
        />
      )}

      {evidenceEnabled && value.method !== null && value.method !== "CREDIT" && (
        <Box>
          <Typography sx={{ fontWeight: 700, fontSize: 15, mb: 0.75 }}>{t("Foto del voucher (opcional)")}</Typography>
          <PhotoPicker
            value={value.voucher} onChange={(next) => set({ voucher: next })} max={1} disabled={disabled}
            error={errors.voucher} label={t("Foto del voucher")}
          />
        </Box>
      )}
    </Box>
  );
}
