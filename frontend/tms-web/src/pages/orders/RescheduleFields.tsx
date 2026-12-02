import { Box, MenuItem, TextField } from "@mui/material";
import {
  RESCHEDULE_REASON_CODES, type RescheduleReasonCode,
} from "../../shared/api/ordersApi";
import { RESCHEDULE_NOTE_MAX } from "../../shared/api/rescheduleApi";
import type { RescheduleFieldErrors, RescheduleFieldValues } from "./orderAttempts";
import { DateInput } from "../../shared/ui/components";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { today } from "../../lib/locale";

export function RescheduleFields({ values, onChange, errors, dateLabel, disabled }: {
  values: RescheduleFieldValues;
  onChange: (next: RescheduleFieldValues) => void;
  /** Solo los que deben verse ya (tras el primer intento de enviar). */
  errors: RescheduleFieldErrors;
  dateLabel?: string;
  disabled?: boolean;
}) {
  const set = (patch: Partial<RescheduleFieldValues>) => onChange({ ...values, ...patch });
  return (
    <Box sx={{ display: "grid", gap: 2 }}>
      <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "1fr", sm: "200px 1fr" }, alignItems: "start" }}>
        <DateInput
          label={dateLabel ?? t("Nueva fecha de servicio")} required fullWidth
          value={values.serviceDate} min={today()} disabled={disabled}
          onChange={(serviceDate) => set({ serviceDate })}
          error={Boolean(errors.serviceDate)} helperText={errors.serviceDate}
        />
        <TextField
          select size="small" fullWidth required label={t("Motivo")} disabled={disabled}
          value={values.reasonCode}
          onChange={(event) => set({ reasonCode: event.target.value as RescheduleReasonCode })}
          error={Boolean(errors.reasonCode)} helperText={errors.reasonCode}
        >
          {RESCHEDULE_REASON_CODES.map((code) => (
            <MenuItem key={code} value={code}>{enumLabel("rescheduleReason", code)}</MenuItem>
          ))}
        </TextField>
      </Box>
      <TextField
        size="small" fullWidth multiline minRows={2} disabled={disabled}
        label={values.reasonCode === "OTHER" ? t("Nota") : t("Nota (opcional)")}
        required={values.reasonCode === "OTHER"}
        value={values.note}
        onChange={(event) => set({ note: event.target.value })}
        error={Boolean(errors.note)}
        helperText={errors.note ?? `${values.note.length}/${RESCHEDULE_NOTE_MAX}`}
        slotProps={{ htmlInput: { maxLength: RESCHEDULE_NOTE_MAX } }}
      />
    </Box>
  );
}
