import { useState } from "react";
import { Link as RouterLink } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Alert, Box, Button, FormControlLabel, Link, Switch, TextField, Typography } from "@mui/material";
import { SaveRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  fetchCustomerNotifications, fetchOrderNotificationContact, saveOrderNotificationContact,
  type CustomerNotificationView, type OrderNotificationContact,
} from "../../shared/api/customerNotificationsApi";
import { CAPABILITY } from "../../shared/api/meApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { LoadingState, SectionHeader, StatusChip } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { notifyError, notifySuccess } from "../../lib/ui";
import { channelLabel, eventLabel, skipReasonLabel, statusLabel, statusTone } from "../settings/customerNotifications";

/** La misma forma que acepta el backend (V86): algo@algo.dominio, sin espacios. */
const EMAIL_SHAPE = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;

/**
 * «Avisos al cliente» de un pedido (ADR-032): el teléfono al que se le escribe (o, si falta, el del
 * contacto del destino) con la opción de no enviarle nada, y la línea de tiempo de lo que ya se le
 * mandó. El teléfono completo solo se ve aquí, a quien puede editarlo; el historial lo enmascara.
 */
export function OrderCustomerNotificationsPanel({ companyId, orderId }: { companyId: string; orderId: string }) {
  const { hasCapability } = useCompany();
  const canEdit = hasCapability(CAPABILITY.CUSTOMER_NOTIFICATIONS_MANAGE) || hasCapability("ORDERS_MANAGE");
  const queryClient = useQueryClient();
  const contactKey = ["order-notification-contact", companyId, orderId];
  const historyKey = ["customer-notifications", companyId, { orderId, size: 50 }];

  const contactQuery = useQuery({
    queryKey: contactKey,
    queryFn: ({ signal }) => fetchOrderNotificationContact(companyId, orderId, signal),
    enabled: companyId !== "" && orderId !== "",
    retry: false,
  });
  const historyQuery = useQuery({
    queryKey: historyKey,
    queryFn: ({ signal }) => fetchCustomerNotifications(companyId, { orderId, size: 50, page: 0 }, signal),
    enabled: companyId !== "" && orderId !== "",
    retry: false,
  });

  const contact = contactQuery.data;
  const notifications = historyQuery.data?.content ?? [];

  return (
    <Box component="section" aria-label={t("Avisos al cliente")}>
      <SectionHeader
        title={t("Avisos al cliente")}
        actions={(
          <Link component={RouterLink} to={`/settings/customer-notifications?tab=history&orderId=${encodeURIComponent(orderId)}`} variant="body2">
            {t("Ver en el historial")}
          </Link>
        )}
      />
      {contactQuery.isPending ? (
        <LoadingState minHeight={60} />
      ) : contactQuery.isError ? (
        <Alert severity="warning" sx={{ mb: 1.5 }}>{describeApiError(contactQuery.error as ApiError)}</Alert>
      ) : contact && (
        <ContactForm
          key={`${contact.version ?? "new"}-${contact.phone ?? ""}-${contact.contactEmail ?? ""}-${contact.optedOut}`}
          companyId={companyId} contact={contact} canEdit={canEdit}
          onSaved={(saved) => queryClient.setQueryData(contactKey, saved)}
        />
      )}

      {historyQuery.isPending ? (
        <LoadingState minHeight={60} />
      ) : historyQuery.isError ? (
        <Alert severity="warning">{describeApiError(historyQuery.error as ApiError)}</Alert>
      ) : notifications.length === 0 ? (
        <Typography variant="body2" color="text.secondary">{t("Todavía no se envió ningún aviso de este pedido.")}</Typography>
      ) : (
        <Box component="ol" aria-label={t("Avisos enviados")} sx={{ listStyle: "none", p: 0, m: 0 }}>
          {notifications.map((notification, index) => (
            <NotificationStep key={notification.id} notification={notification} last={index === notifications.length - 1} />
          ))}
        </Box>
      )}
    </Box>
  );
}

function NotificationStep({ notification, last }: { notification: CustomerNotificationView; last: boolean }) {
  return (
    <Box component="li" sx={{ display: "flex", gap: 1.25, pb: last ? 0 : 1.5 }}>
      <Box sx={{ display: "flex", flexDirection: "column", alignItems: "center", pt: 0.75 }}>
        <Box aria-hidden sx={{
          width: 10, height: 10, borderRadius: "50%",
          bgcolor: notification.status === "SENT" ? "success.main" : notification.status === "FAILED" ? "error.main" : "text.disabled",
        }} />
        {!last && <Box aria-hidden sx={{ flex: 1, width: 2, mt: 0.5, bgcolor: "divider" }} />}
      </Box>
      <Box sx={{ minWidth: 0, flex: 1 }}>
        <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap" }}>
          <Typography variant="body2" sx={{ fontWeight: 600 }}>{eventLabel(notification.eventType)}</Typography>
          <StatusChip label={statusLabel(notification.status)} tone={statusTone(notification.status)} />
          <Typography variant="caption" color="text.secondary">
            {fmtDateTime(notification.sentAt ?? notification.createdAt)} · {channelLabel(notification.channel)}
            {notification.recipientMasked ? ` · ${notification.recipientMasked}` : ""}
          </Typography>
        </Box>
        {notification.skipReason && (
          <Typography variant="caption" color="text.secondary" component="p">{skipReasonLabel(notification.skipReason)}</Typography>
        )}
        <Typography variant="body2" color="text.secondary" sx={{ whiteSpace: "pre-wrap", overflowWrap: "anywhere", mt: 0.25 }}>
          {notification.body}
        </Typography>
      </Box>
    </Box>
  );
}

function ContactForm({ companyId, contact, canEdit, onSaved }: {
  companyId: string;
  contact: OrderNotificationContact;
  canEdit: boolean;
  onSaved: (saved: OrderNotificationContact) => void;
}) {
  const [phone, setPhone] = useState(contact.phone ?? "");
  const [email, setEmail] = useState(contact.contactEmail ?? "");
  const [optedOut, setOptedOut] = useState(contact.optedOut);
  const emailInvalid = email.trim() !== "" && !EMAIL_SHAPE.test(email.trim());

  const save = useMutation({
    mutationFn: () => saveOrderNotificationContact(companyId, contact.orderId, {
      phone: phone.trim() === "" ? null : phone.trim(),
      contactEmail: email.trim() === "" ? null : email.trim(),
      optedOut,
      version: contact.version,
    }),
    onSuccess: (saved) => {
      onSaved(saved);
      notifySuccess(t("Contacto de avisos guardado"));
    },
    onError: (error) => notifyError(t("No se pudo guardar el contacto"), describeApiError(error as ApiError)),
  });

  const dirty = (contact.phone ?? "") !== phone.trim() || (contact.contactEmail ?? "") !== email.trim()
    || contact.optedOut !== optedOut;

  return (
    <Box sx={{ display: "grid", gap: 1, mb: 2 }}>
      <Box sx={{ display: "flex", gap: 1, alignItems: "flex-start", flexWrap: "wrap" }}>
        <TextField
          size="small" label={t("Teléfono para avisos")} value={phone} disabled={!canEdit}
          onChange={(e) => setPhone(e.target.value)} sx={{ minWidth: 220, flex: 1 }}
          placeholder="+51 987 654 321"
          slotProps={{ htmlInput: { maxLength: 40, inputMode: "tel" } }}
          helperText={contact.destinationContactPhone
            ? t("Si lo dejas vacío se usa el del destino: {{name}} {{phone}}", {
              name: contact.destinationContactName ?? "", phone: contact.destinationContactPhone,
            })
            : t("El destino no tiene teléfono de contacto.")}
        />
        <TextField
          size="small" type="email" label={t("Correo para avisos")} value={email} disabled={!canEdit}
          onChange={(e) => setEmail(e.target.value)} sx={{ minWidth: 220, flex: 1 }}
          placeholder="cliente@correo.pe" error={emailInvalid}
          slotProps={{ htmlInput: { maxLength: 254, inputMode: "email" } }}
          helperText={emailInvalid
            ? t("No parece un correo válido.")
            : contact.destinationContactEmail
              ? t("Si lo dejas vacío se usa el del destino: {{email}}", { email: contact.destinationContactEmail })
              : t("El destino no tiene correo de contacto.")}
        />
        {canEdit && (
          <Button size="small" variant="outlined" startIcon={<SaveRounded />} sx={{ mt: 0.5 }}
            disabled={!dirty || emailInvalid || save.isPending} onClick={() => save.mutate()}>
            {t("Guardar")}
          </Button>
        )}
      </Box>
      <FormControlLabel
        control={<Switch size="small" checked={optedOut} disabled={!canEdit} onChange={(e) => setOptedOut(e.target.checked)} />}
        label={t("El cliente no quiere recibir avisos de este pedido")}
      />
    </Box>
  );
}
