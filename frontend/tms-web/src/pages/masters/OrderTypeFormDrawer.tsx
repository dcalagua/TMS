import { useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { Alert, Box, Button, FormControlLabel, Switch, TextField, Typography } from "@mui/material";
import { CheckRounded, ReceiptLongRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { applyApiFieldErrors } from "../../shared/api/formErrors";
import {
  createOrderType, NUMBER_PREFIX_PATTERN, updateOrderType, type OrderTypeRequest, type OrderTypeView,
} from "../../shared/api/numberingApi";
import { ActiveBadge, FormDrawer, FormRow, FormSection } from "../../shared/ui/components";
import { t } from "../../lib/i18n";

const FORM_ID = "order-type-form";
const CODE_PATTERN = /^[A-Za-z0-9][A-Za-z0-9_-]{0,19}$/;

interface OrderTypeFormValues {
  code: string;
  name: string;
  numberPrefix: string;
  active: boolean;
}

const KNOWN_FIELDS = new Set<keyof OrderTypeFormValues>(["code", "name", "numberPrefix"]);

interface OrderTypeFormDrawerProps {
  companyId: string;
  orderType: OrderTypeView | null;
  onClose: () => void;
  onSaved: () => void;
}

/** Crear y editar un tipo de pedido (V94, ADR-042). */
export function OrderTypeFormDrawer({ companyId, orderType, onClose, onSaved }: OrderTypeFormDrawerProps) {
  const isEdit = orderType !== null;
  const [formError, setFormError] = useState<string | null>(null);
  const {
    register, handleSubmit, setError, control, setValue,
    formState: { errors, isDirty, isSubmitting },
  } = useForm<OrderTypeFormValues>({
    defaultValues: {
      code: orderType?.code ?? "",
      name: orderType?.name ?? "",
      numberPrefix: orderType?.numberPrefix ?? "",
      active: orderType?.active ?? true,
    },
  });
  const prefix = useWatch({ control, name: "numberPrefix" });
  const active = useWatch({ control, name: "active" });
  const preview = NUMBER_PREFIX_PATTERN.test(prefix ?? "") ? `${prefix.toUpperCase()}00001234` : null;

  async function onSubmit(values: OrderTypeFormValues) {
    setFormError(null);
    const request: OrderTypeRequest = {
      code: values.code.trim().toUpperCase(),
      name: values.name.trim(),
      numberPrefix: values.numberPrefix.trim().toUpperCase(),
      active: values.active,
    };
    try {
      if (isEdit) await updateOrderType(companyId, orderType.id, request);
      else await createOrderType(companyId, request);
      onSaved();
    } catch (error) {
      setFormError(applyApiFieldErrors(error as ApiError, KNOWN_FIELDS, setError, t("Corrige los campos marcados.")));
    }
  }

  return (
    <FormDrawer
      open
      icon={<ReceiptLongRounded />}
      title={isEdit ? t("Editar tipo de pedido") : t("Nuevo tipo de pedido")}
      subtitle={isEdit ? [orderType.code, orderType.name].join(" · ") : t("El tipo que envía el ERP y el prefijo con que se numeran sus pedidos.")}
      titleAdornment={isEdit ? <ActiveBadge active={orderType.active} /> : undefined}
      size="md"
      onClose={onClose}
      dirty={isDirty}
      closeOnBackdrop={!isSubmitting}
      footer={
        <>
          <Button onClick={onClose} disabled={isSubmitting} color="inherit" sx={{ color: "text.secondary" }}>{t("Cancelar")}</Button>
          <Button type="submit" form={FORM_ID} variant="contained" startIcon={<CheckRounded />} disabled={isSubmitting}>
            {isSubmitting ? t("Guardando...") : isEdit ? t("Guardar cambios") : t("Crear tipo")}
          </Button>
        </>
      }
    >
      <Box component="form" id={FORM_ID} onSubmit={(event) => void handleSubmit(onSubmit)(event)} noValidate>
        {formError && <Alert severity="error" sx={{ mb: 1 }}>{formError}</Alert>}
        <FormSection title={t("Identificación")} help={t("El código es el que envía el ERP en el campo «orderType».")}>
          <FormRow template="160px minmax(0, 1fr)">
            <TextField
              label={t("Código")} required fullWidth size="small" placeholder="PV"
              error={Boolean(errors.code)} helperText={errors.code?.message}
              {...register("code", {
                required: t("Este campo es obligatorio"),
                pattern: { value: CODE_PATTERN, message: t("Solo letras, dígitos, guion bajo o guion") },
              })}
            />
            <TextField
              label={t("Nombre")} required fullWidth size="small" placeholder={t("Pedido de venta")}
              error={Boolean(errors.name)} helperText={errors.name?.message}
              {...register("name", {
                required: t("Este campo es obligatorio"),
                maxLength: { value: 120, message: t("No puede superar los {{count}} caracteres", { count: 120 }) },
              })}
            />
          </FormRow>
        </FormSection>
        <FormSection title={t("Numeración")} help={t("Los pedidos de este tipo se numeran con este prefijo. Cambiarlo no renumera los pedidos ya creados.")}>
          <FormRow template="160px minmax(0, 1fr)">
            <TextField
              label={t("Prefijo")} required fullWidth size="small" placeholder="PV-"
              slotProps={{ htmlInput: { style: { textTransform: "uppercase" } } }}
              error={Boolean(errors.numberPrefix)} helperText={errors.numberPrefix?.message}
              {...register("numberPrefix", {
                required: t("Este campo es obligatorio"),
                pattern: { value: NUMBER_PREFIX_PATTERN, message: t("Una letra, hasta cinco letras o dígitos y un guion, p. ej. PV-") },
              })}
            />
            <Box sx={{ display: "flex", alignItems: "center", minHeight: 40 }}>
              <Typography variant="body2" color="text.secondary">
                {preview ? t("Ejemplo: {{number}}", { number: preview }) : t("Ejemplo: PV-00001234")}
              </Typography>
            </Box>
          </FormRow>
          <FormControlLabel
            control={<Switch checked={active} onChange={(event) => setValue("active", event.target.checked, { shouldDirty: true })} />}
            label={active ? t("Activo: el ERP puede enviarlo") : t("Inactivo: los pedidos con este tipo se rechazan")}
          />
        </FormSection>
      </Box>
    </FormDrawer>
  );
}
