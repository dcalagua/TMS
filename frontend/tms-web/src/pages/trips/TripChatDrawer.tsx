import { useEffect, useRef, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Alert, Badge, Box, Button, CircularProgress, Drawer, IconButton, TextField, Typography,
} from "@mui/material";
import {
  AttachFileRounded, ChatRounded, CloseRounded, ImageRounded, SendRounded,
} from "@mui/icons-material";
import {
  MAX_MESSAGE_LENGTH, downloadTripMessagePhoto, fetchTripMessages, markTripMessagesRead, sendTripMessage,
  type TripMessage, type TripMessageThread,
} from "../../shared/api/driverAppApi";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { downscalePhoto, photoProblem } from "../../lib/images";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { notifyError } from "../../lib/ui";
import { R } from "../../theme";

/** Cada cuánto pregunta la oficina por mensajes del conductor. Sin Realtime (diferido por decisión). */
export const OFFICE_CHAT_POLL_MS = 20_000;

export const tripMessagesKey = (companyId: string, tripId: string) => ["trip-messages", companyId, tripId];

/** El hilo del viaje, preguntado cada pocos segundos: alimenta el botón y la hoja. */
export function useTripMessages(companyId: string, tripId: string) {
  return useQuery<TripMessageThread>({
    queryKey: tripMessagesKey(companyId, tripId),
    queryFn: ({ signal }) => fetchTripMessages(companyId, tripId, signal),
    enabled: companyId !== "" && tripId !== "",
    refetchInterval: OFFICE_CHAT_POLL_MS,
  });
}

/**
 * «Chat con conductor» en el espacio de trabajo del viaje (V82): el botón con los mensajes sin leer
 * y la hoja lateral con la conversación. Abrirla marca leído lo del transportista y apaga la alerta
 * TRIP_MESSAGE_RECEIVED de la campana.
 */
export function TripChatButton({ companyId, tripId, shipmentNumber, canWrite }: {
  companyId: string;
  tripId: string;
  shipmentNumber: string;
  canWrite: boolean;
}) {
  const [open, setOpen] = useState(false);
  const thread = useTripMessages(companyId, tripId);
  const unread = thread.data?.unreadCount ?? 0;
  return (
    <>
      <Badge color="error" badgeContent={unread} invisible={unread === 0} overlap="rectangular">
        <Button variant="outlined" startIcon={<ChatRounded />} onClick={() => setOpen(true)}
          aria-label={unread > 0 ? t("Chat con conductor ({{n}} sin leer)", { n: unread }) : t("Chat con conductor")}>
          {t("Chat con conductor")}
        </Button>
      </Badge>
      {open && (
        <TripChatDrawer companyId={companyId} tripId={tripId} shipmentNumber={shipmentNumber}
          canWrite={canWrite} onClose={() => setOpen(false)} />
      )}
    </>
  );
}

export function TripChatDrawer({ companyId, tripId, shipmentNumber, canWrite, onClose }: {
  companyId: string;
  tripId: string;
  shipmentNumber: string;
  canWrite: boolean;
  onClose: () => void;
}) {
  const queryClient = useQueryClient();
  const thread = useTripMessages(companyId, tripId);
  const [body, setBody] = useState("");
  const [photo, setPhoto] = useState<Blob | null>(null);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);
  const bottom = useRef<HTMLDivElement>(null);
  const unread = thread.data?.unreadCount ?? 0;

  useEffect(() => {
    if (unread === 0) return;
    markTripMessagesRead(companyId, tripId)
      .then((fresh) => {
        queryClient.setQueryData(tripMessagesKey(companyId, tripId), fresh);
        void queryClient.invalidateQueries({ queryKey: ["notifications", companyId] });
      })
      .catch(() => undefined);
  }, [unread, companyId, tripId, queryClient]);

  const messages = thread.data?.messages ?? [];
  useEffect(() => { bottom.current?.scrollIntoView?.({ block: "end" }); }, [messages.length]);

  async function pick(file: File | undefined) {
    if (!file) return;
    let picked: Blob = file;
    try { picked = await downscalePhoto(file); } catch { /* tal cual */ }
    if (photoProblem(picked)) { setError(t("La foto debe ser JPEG, PNG o WebP y pesar menos de 6 MB.")); return; }
    setPhoto(picked);
  }

  async function submit() {
    const text = body.trim();
    if (text === "" && !photo) { setError(t("Escribe algo o adjunta una foto.")); return; }
    setSending(true);
    setError(null);
    try {
      const fresh = await sendTripMessage(companyId, tripId,
        { body: text === "" ? null : text, sentAt: new Date().toISOString(), photo }, crypto.randomUUID());
      queryClient.setQueryData(tripMessagesKey(companyId, tripId), fresh);
      setBody("");
      setPhoto(null);
    } catch (failure) {
      setError(describeApiError(failure as ApiError));
    } finally {
      setSending(false);
    }
  }

  return (
    <Drawer anchor="right" open onClose={onClose} slotProps={{ paper: { sx: { width: 440, maxWidth: "100%", display: "flex", flexDirection: "column" } } }}>
      <Box sx={{ display: "flex", alignItems: "center", gap: 1, px: 2, py: 1.5, borderBottom: "1px solid", borderColor: "divider" }}>
        <ChatRounded color="primary" />
        <Box sx={{ flex: 1, minWidth: 0 }}>
          <Typography component="h2" variant="h6" sx={{ fontWeight: 800, lineHeight: 1.2 }}>{t("Chat con conductor")}</Typography>
          <Typography variant="caption" color="text.secondary">{shipmentNumber}</Typography>
        </Box>
        <IconButton aria-label={t("Cerrar")} onClick={onClose}><CloseRounded /></IconButton>
      </Box>
      <Box sx={{ flex: 1, overflowY: "auto", px: 2, py: 1.5, display: "grid", alignContent: "start", gap: 1 }}>
        {thread.isPending ? <CircularProgress sx={{ justifySelf: "center", my: 4 }} />
          : thread.isError ? <Alert severity="error">{describeApiError(thread.error as ApiError)}</Alert>
            : messages.length === 0 ? (
              <Typography color="text.secondary" variant="body2" sx={{ textAlign: "center", py: 4 }}>
                {t("Sin mensajes todavía. El transportista ve aquí lo que le escribas, también sin señal al recuperarla.")}
              </Typography>
            ) : messages.map((message) => (
              <OfficeBubble key={message.id} message={message} companyId={companyId} tripId={tripId} />
            ))}
        <div ref={bottom} />
      </Box>
      {canWrite && (
        <Box sx={{ borderTop: "1px solid", borderColor: "divider", p: 1.5, display: "grid", gap: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {photo && (
            <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
              <ImageRounded color="action" fontSize="small" />
              <Typography variant="body2" sx={{ flex: 1 }}>{t("Foto adjunta")}</Typography>
              <IconButton size="small" aria-label={t("Quitar foto")} onClick={() => setPhoto(null)}><CloseRounded fontSize="small" /></IconButton>
            </Box>
          )}
          <TextField
            size="small" multiline minRows={2} maxRows={6} fullWidth label={t("Mensaje al conductor")}
            value={body} onChange={(event) => setBody(event.target.value)}
            onKeyDown={(event) => { if (event.key === "Enter" && (event.ctrlKey || event.metaKey)) void submit(); }}
            slotProps={{ htmlInput: { maxLength: MAX_MESSAGE_LENGTH } }}
          />
          <Box sx={{ display: "flex", gap: 1 }}>
            <input ref={fileInput} type="file" accept="image/*" hidden
              onChange={(event) => { void pick(event.target.files?.[0]); event.target.value = ""; }} />
            <Button size="small" startIcon={<AttachFileRounded />} onClick={() => fileInput.current?.click()} disabled={sending}>
              {t("Foto")}
            </Button>
            <Button variant="contained" size="small" sx={{ ml: "auto" }} onClick={() => void submit()} disabled={sending}
              startIcon={sending ? <CircularProgress size={16} color="inherit" /> : <SendRounded />}>
              {t("Enviar")}
            </Button>
          </Box>
        </Box>
      )}
    </Drawer>
  );
}

function OfficeBubble({ message, companyId, tripId }: { message: TripMessage; companyId: string; tripId: string }) {
  const office = message.authorSide === "OFFICE";
  const [photoUrl, setPhotoUrl] = useState<string | null>(null);
  useEffect(() => () => { if (photoUrl) URL.revokeObjectURL(photoUrl); }, [photoUrl]);

  async function showPhoto() {
    try {
      const file = await downloadTripMessagePhoto(companyId, tripId, message.id);
      setPhotoUrl(URL.createObjectURL(file.blob));
    } catch {
      notifyError(t("No se pudo abrir la foto."));
    }
  }

  return (
    <Box sx={{ display: "flex", justifyContent: office ? "flex-end" : "flex-start" }}>
      <Box sx={{
        maxWidth: "85%", px: 1.25, py: 0.75, borderRadius: `${R.md}px`,
        bgcolor: office ? "primary.main" : "action.hover", color: office ? "primary.contrastText" : "text.primary",
      }}>
        <Typography variant="caption" sx={{ fontWeight: 700, display: "block", opacity: 0.9 }}>
          {office ? (message.mine ? t("Tú") : message.authorName ?? t("Oficina")) : `${t("Transportista")} · ${message.authorName ?? ""}`}
        </Typography>
        {message.body && <Typography variant="body2" sx={{ whiteSpace: "pre-line", overflowWrap: "anywhere" }}>{message.body}</Typography>}
        {message.hasPhoto && (photoUrl
          ? <Box component="img" src={photoUrl} alt={t("Foto del mensaje")} sx={{ maxWidth: "100%", borderRadius: `${R.sm}px`, mt: 0.5 }} />
          : <Button size="small" color="inherit" startIcon={<ImageRounded />} onClick={() => void showPhoto()}>{t("Ver foto")}</Button>)}
        <Typography variant="caption" sx={{ display: "block", textAlign: "right", opacity: 0.75 }}>
          {fmtDateTime(message.sentAt)}{!office && message.readAt === null ? ` · ${t("Nuevo")}` : ""}
        </Typography>
      </Box>
    </Box>
  );
}
