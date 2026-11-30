import { useEffect, useMemo, useRef, useState } from "react";
import { Alert, Box, Button, CircularProgress, IconButton, Paper, TextField, Typography } from "@mui/material";
import {
  CloseRounded, CloudUploadRounded, ErrorOutlineRounded, ImageRounded, SendRounded,
} from "@mui/icons-material";
import {
  MAX_MESSAGE_LENGTH, downloadPortalMessagePhoto, fetchPortalMessages, markPortalMessagesRead,
  type TripMessage, type TripMessageThread,
} from "../../shared/api/driverAppApi";
import { StatusChip } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtTime } from "../../lib/locale";
import { notifyError } from "../../lib/ui";
import { R } from "../../theme";
import { usePortalOffline } from "./offline/offlineContext";
import { haptic } from "./offline/network";
import { usePortalQuery } from "./offline/usePortalQuery";
import { isDriverEntry, type DriverOutboxEntry } from "./offline/types";
import { portalMessagesKey, useDriverAction } from "./driverAppOutbox";
import { ExecutionRejectedError } from "./portalExecution";
import { PhotoPickerButton } from "./PortalSheet";
import { describeLoadError } from "./portalReport";

/** Cada cuánto pregunta el chat por mensajes nuevos con señal. Sin Realtime (diferido por decisión). */
export const CHAT_POLL_MS = 15_000;

/** Un mensaje como se pinta: del servidor, o aún en la cola del teléfono. */
interface ShownMessage extends TripMessage {
  pendingSync: boolean;
  syncFailed: boolean;
  localPhoto: Blob | null;
}

/** Los mensajes del servidor más los que esperan en la cola, en el orden en que se escribieron. */
export function mergeQueuedMessages(thread: TripMessageThread | null, queued: DriverOutboxEntry[]): ShownMessage[] {
  const shown: ShownMessage[] = (Array.isArray(thread?.messages) ? thread.messages : []).map((message) => ({
    ...message, pendingSync: false, syncFailed: false, localPhoto: null,
  }));
  for (const entry of queued) {
    if (entry.action.type !== "MESSAGE") continue;
    const input = entry.action.input;
    shown.push({
      id: `pending-${entry.id}`, authorSide: "CARRIER", authorName: null, body: input.body,
      hasPhoto: input.photo !== null, sentAt: input.sentAt, readAt: null, mine: true,
      pendingSync: entry.state !== "FAILED", syncFailed: entry.state === "FAILED", localPhoto: input.photo,
    });
  }
  return shown.sort((a, b) => a.sentAt.localeCompare(b.sentAt));
}

/**
 * El chat del viaje con la oficina (V82): texto y una foto por mensaje. Sin señal el mensaje se
 * guarda en la cola del teléfono con su `Idempotency-Key` y sale cuando vuelve la red; con señal,
 * el chat pregunta por mensajes nuevos cada pocos segundos. Al verlo, lo de la oficina queda leído.
 */
export function PortalTripChat({ companyId, tripId, shipmentNumber, canWrite }: {
  companyId: string;
  tripId: string;
  shipmentNumber: string | null;
  canWrite: boolean;
}) {
  const offline = usePortalOffline();
  const send = useDriverAction(companyId, tripId, shipmentNumber);
  const [body, setBody] = useState("");
  const [photo, setPhoto] = useState<Blob | null>(null);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const bottom = useRef<HTMLDivElement>(null);

  const query = usePortalQuery({
    queryKey: portalMessagesKey(companyId, tripId),
    companyId,
    snapshotKey: `messages:${tripId}`,
    fetcher: (signal) => fetchPortalMessages(companyId, tripId, signal),
    enabled: companyId !== "" && tripId !== "",
  });
  const { refetch } = query;

  // Con señal, preguntar cada pocos segundos; sin señal, nada que preguntar.
  useEffect(() => {
    if (!offline.online) return;
    const timer = window.setInterval(() => void refetch(), CHAT_POLL_MS);
    return () => window.clearInterval(timer);
  }, [offline.online, refetch]);

  const thread = query.data?.data ?? null;
  const unread = typeof thread?.unreadCount === "number" ? thread.unreadCount : 0;
  // Lo que la oficina escribió queda leído al verlo (solo con señal: no es algo que encolar).
  useEffect(() => {
    if (unread > 0 && offline.online && query.data?.savedAt === null) {
      markPortalMessagesRead(companyId, tripId).catch(() => undefined);
    }
  }, [unread, offline.online, query.data?.savedAt, companyId, tripId]);

  const queued = useMemo(
    () => offline.entries.filter((entry): entry is DriverOutboxEntry =>
      isDriverEntry(entry) && entry.tripId === tripId && entry.companyId === companyId),
    [offline.entries, tripId, companyId],
  );
  const messages = useMemo(() => mergeQueuedMessages(thread, queued), [thread, queued]);

  useEffect(() => {
    bottom.current?.scrollIntoView?.({ block: "end" });
  }, [messages.length]);

  async function submit() {
    if (sending) return;
    const text = body.trim();
    if (text === "" && !photo) { setError(t("Escribe algo o adjunta una foto.")); return; }
    if (text.length > MAX_MESSAGE_LENGTH) { setError(t("Como mucho {{n}} caracteres.", { n: MAX_MESSAGE_LENGTH })); return; }
    setError(null);
    setSending(true);
    const sentAt = new Date().toISOString();
    try {
      await send({ type: "MESSAGE", input: { body: text === "" ? null : text, sentAt, photo } },
        t("Mensaje a la oficina"), crypto.randomUUID(), sentAt);
      haptic(20);
      setBody("");
      setPhoto(null);
    } catch (failure) {
      setError(failure instanceof ExecutionRejectedError ? failure.message : t("No se pudo enviar."));
    } finally {
      setSending(false);
    }
  }

  return (
    <Box sx={{ display: "grid", gap: 1.5 }} aria-label={t("Chat con la oficina")}>
      {query.isPending ? (
        <Box role="status" sx={{ display: "grid", placeItems: "center", py: 4 }}><CircularProgress /></Box>
      ) : query.isError && !thread ? (
        <Alert severity="warning">{describeLoadError(query.error)}</Alert>
      ) : messages.length === 0 ? (
        <Typography color="text.secondary" sx={{ fontSize: 15, textAlign: "center", py: 3 }}>
          {t("Aún no hay mensajes. Escribe a la oficina si necesitas algo en este viaje.")}
        </Typography>
      ) : (
        <Box component="ol" aria-label={t("Mensajes")} sx={{ listStyle: "none", m: 0, p: 0, display: "grid", gap: 1 }}>
          {messages.map((message) => (
            <MessageBubble key={message.id} message={message} companyId={companyId} tripId={tripId} />
          ))}
        </Box>
      )}
      <div ref={bottom} />

      {canWrite && (
        <Paper variant="outlined" sx={{ p: 1.25, borderRadius: `${R.lg}px`, display: "grid", gap: 1 }}>
          {!offline.online && (
            <Typography color="text.secondary" sx={{ fontSize: 14 }}>
              {t("Sin conexión: el mensaje se enviará al recuperar señal.")}
            </Typography>
          )}
          <TextField
            fullWidth multiline minRows={2} maxRows={6}
            label={t("Mensaje a la oficina")} value={body}
            onChange={(event) => { setBody(event.target.value); setError(null); }}
            slotProps={{ htmlInput: { maxLength: MAX_MESSAGE_LENGTH } }}
          />
          {photo && (
            <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
              <ImageRounded color="action" />
              <Typography sx={{ flex: 1, fontSize: 15 }}>{t("Foto adjunta")}</Typography>
              <IconButton aria-label={t("Quitar foto")} onClick={() => setPhoto(null)}><CloseRounded /></IconButton>
            </Box>
          )}
          {error && <Alert severity="error" sx={{ fontSize: 15 }}>{error}</Alert>}
          <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap" }}>
            {(thread?.photosEnabled ?? true) && (
              <PhotoPickerButton
                label={t("Foto")} disabled={sending} onPicked={setPhoto} onProblem={setError}
              />
            )}
            <Button
              variant="contained" onClick={() => void submit()} disabled={sending}
              startIcon={sending ? <CircularProgress size={20} color="inherit" /> : <SendRounded />}
              sx={{ ml: "auto", minHeight: 48, fontWeight: 800, textTransform: "none", px: 3 }}
            >
              {t("Enviar")}
            </Button>
          </Box>
        </Paper>
      )}
    </Box>
  );
}

function MessageBubble({ message, companyId, tripId }: { message: ShownMessage; companyId: string; tripId: string }) {
  const mine = message.authorSide === "CARRIER";
  const [photoUrl, setPhotoUrl] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => () => { if (photoUrl) URL.revokeObjectURL(photoUrl); }, [photoUrl]);

  async function showPhoto() {
    if (message.localPhoto) { setPhotoUrl(URL.createObjectURL(message.localPhoto)); return; }
    setLoading(true);
    try {
      const file = await downloadPortalMessagePhoto(companyId, tripId, message.id);
      setPhotoUrl(URL.createObjectURL(file.blob));
    } catch {
      notifyError(t("No se pudo abrir la foto."));
    } finally {
      setLoading(false);
    }
  }

  return (
    <Box component="li" sx={{ display: "flex", justifyContent: mine ? "flex-end" : "flex-start" }}>
      <Box sx={{
        maxWidth: "85%", px: 1.5, py: 1, borderRadius: `${R.lg}px`,
        bgcolor: mine ? "primary.main" : "action.hover", color: mine ? "primary.contrastText" : "text.primary",
        display: "grid", gap: 0.5,
      }}>
        {!mine && (
          <Typography sx={{ fontSize: 13, fontWeight: 800 }}>{message.authorName ?? t("Oficina")}</Typography>
        )}
        {message.body && <Typography sx={{ fontSize: 16, whiteSpace: "pre-line", overflowWrap: "anywhere" }}>{message.body}</Typography>}
        {message.hasPhoto && (photoUrl
          ? <Box component="img" src={photoUrl} alt={t("Foto del mensaje")} sx={{ maxWidth: "100%", borderRadius: `${R.md}px` }} />
          : (
            <Button size="small" color="inherit" startIcon={loading ? <CircularProgress size={16} color="inherit" /> : <ImageRounded />}
              onClick={() => void showPhoto()} sx={{ justifySelf: "start", textTransform: "none", fontWeight: 700 }}>
              {t("Ver foto")}
            </Button>
          ))}
        <Box sx={{ display: "flex", gap: 0.75, alignItems: "center", justifyContent: "flex-end", flexWrap: "wrap" }}>
          {message.pendingSync && <StatusChip tone="inProgress" icon={<CloudUploadRounded />} label={t("Pendiente de sincronizar")} />}
          {message.syncFailed && <StatusChip tone="overdue" icon={<ErrorOutlineRounded />} label={t("No se pudo sincronizar")} />}
          <Typography sx={{ fontSize: 12, opacity: 0.8, fontVariantNumeric: "tabular-nums" }}>{fmtTime(message.sentAt)}</Typography>
        </Box>
      </Box>
    </Box>
  );
}

/** Cuántos mensajes de la oficina no ha visto el conductor, para la pestaña. */
export function usePortalUnread(companyId: string, tripId: string): number {
  const query = usePortalQuery({
    queryKey: portalMessagesKey(companyId, tripId),
    companyId,
    snapshotKey: `messages:${tripId}`,
    fetcher: (signal) => fetchPortalMessages(companyId, tripId, signal),
    enabled: companyId !== "" && tripId !== "",
  });
  const { refetch } = query;
  const { online } = usePortalOffline();
  useEffect(() => {
    if (!online) return;
    const timer = window.setInterval(() => void refetch(), CHAT_POLL_MS * 2);
    return () => window.clearInterval(timer);
  }, [online, refetch]);
  const unread = query.data?.data?.unreadCount;
  return typeof unread === "number" ? unread : 0;
}
