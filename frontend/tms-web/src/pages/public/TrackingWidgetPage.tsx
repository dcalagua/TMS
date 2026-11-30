import { useEffect, useRef, useState, type FormEvent, type RefObject } from "react";
import { useParams, useSearchParams } from "react-router-dom";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Alert, Box, Button, Paper, TextField, Typography } from "@mui/material";
import { SearchRounded } from "@mui/icons-material";
import { ApiError } from "../../shared/api/httpClient";
import { fetchPublicTracking } from "../../shared/api/trackingLinksApi";
import { embeddingOrigin, lookupFromWidget, type WidgetLookupResult } from "../../shared/api/trackingWidgetApi";
import { t } from "../../lib/i18n";
import { TrackingCard } from "./TrackingPublicPage";

/**
 * El widget de seguimiento (V86, addendum 2 de ADR-029): lo que se ve dentro del iframe que `widget.js`
 * pinta en la web del embarcador. El cliente escribe su número de pedido y los 4 últimos dígitos del
 * teléfono de quien recibe, y ve la misma tarjeta que el enlace de WhatsApp - nada más.
 *
 * Sin sesión y fuera de todo armazón. El color llega en `?c=#RRGGBB` desde el fragmento. La página le
 * dice a quien la enmarca cuánto mide (`postMessage` con la altura y nada más), para que el iframe crezca.
 */

const COLOR = /^#[0-9A-Fa-f]{6}$/;
const REFRESH_MS = 60_000;

const WIDGET_HEIGHT_MESSAGE = "etms-widget-height";

export function TrackingWidgetPage() {
  const { widgetKey = "" } = useParams<{ widgetKey: string }>();
  const [searchParams] = useSearchParams();
  const requested = searchParams.get("c") ?? "";
  const color = COLOR.test(requested) ? requested : "#1565C0";

  const [orderNumber, setOrderNumber] = useState("");
  const [digits, setDigits] = useState("");
  const [found, setFound] = useState<WidgetLookupResult | null>(null);
  const rootRef = useRef<HTMLDivElement | null>(null);

  usePublicWidgetMeta();
  useReportHeight(rootRef);

  const lookup = useMutation({
    mutationFn: () => lookupFromWidget(widgetKey, {
      orderNumber: orderNumber.trim(),
      verification: digits,
      embedOrigin: embeddingOrigin(),
    }),
    onSuccess: (result) => setFound(result),
  });

  const refresh = useQuery({
    queryKey: ["widget-tracking", found?.trackingToken],
    queryFn: ({ signal }) => fetchPublicTracking(found?.trackingToken ?? "", signal),
    enabled: found !== null,
    initialData: found?.tracking,
    retry: false,
    refetchInterval: (query) => (query.state.status === "error" ? false : REFRESH_MS),
  });

  const ready = orderNumber.trim() !== "" && /^[0-9]{4}$/.test(digits);

  function submit(event: FormEvent) {
    event.preventDefault();
    if (ready && !lookup.isPending) lookup.mutate();
  }

  function again() {
    setFound(null);
    setDigits("");
    lookup.reset();
  }

  const status = lookup.error instanceof ApiError ? lookup.error.status : 0;
  const error = !lookup.isError
    ? null
    : status === 404
      ? t("No encontramos un pedido con esos datos. Revisa el número y los 4 últimos dígitos del teléfono de quien recibe.")
      : status === 429
        ? t("Demasiados intentos seguidos. Espera unos minutos y vuelve a intentarlo.")
        : t("No pudimos buscar tu pedido. Revisa tu conexión y vuelve a intentarlo.");

  return (
    <Box
      ref={rootRef}
      component="main"
      sx={{ bgcolor: "background.default", color: "text.primary", display: "flex", justifyContent: "center", overflowX: "hidden" }}
    >
      <Box sx={{ width: "100%", maxWidth: 480, px: 2, py: 2, boxSizing: "border-box" }}>
        {found && refresh.data ? (
          <>
            <TrackingCard view={refresh.data} showExpiry={false} />
            <Button fullWidth sx={{ mt: 1.5, color }} onClick={again}>{t("Buscar otro pedido")}</Button>
          </>
        ) : (
          <Paper variant="outlined" component="form" onSubmit={submit} sx={{ p: 2.5, borderRadius: 3, display: "grid", gap: 1.5 }}
            aria-labelledby="widget-title" noValidate>
            <Typography id="widget-title" component="h1" variant="h6" sx={{ fontWeight: 800 }}>
              {t("¿Dónde está mi pedido?")}
            </Typography>
            <Typography variant="body2" color="text.secondary">
              {t("Escribe tu número de pedido y los 4 últimos dígitos del teléfono de quien recibe.")}
            </Typography>
            <TextField
              label={t("Número de pedido")} value={orderNumber} fullWidth autoComplete="off"
              onChange={(e) => setOrderNumber(e.target.value.slice(0, 100))}
              slotProps={{ htmlInput: { maxLength: 100, "data-testid": "widget-order" } }}
            />
            <TextField
              label={t("Últimos 4 dígitos del teléfono")} value={digits} fullWidth autoComplete="off"
              onChange={(e) => setDigits(e.target.value.replace(/[^0-9]/g, "").slice(0, 4))}
              slotProps={{ htmlInput: { inputMode: "numeric", maxLength: 4, pattern: "[0-9]{4}", "data-testid": "widget-digits" } }}
            />
            {error && <Alert severity={status === 404 ? "info" : "warning"} role="alert" sx={{ borderRadius: 2 }}>{error}</Alert>}
            <Button
              type="submit" variant="contained" size="large" startIcon={<SearchRounded />}
              disabled={!ready || lookup.isPending}
              sx={{ minHeight: 48, bgcolor: color, "&:hover": { bgcolor: color, filter: "brightness(0.92)" } }}
            >
              {lookup.isPending ? t("Buscando...") : t("Buscar")}
            </Button>
          </Paper>
        )}
        <Typography variant="caption" color="text.secondary" component="p" sx={{ mt: 2, textAlign: "center" }}>
          {t("Seguimiento provisto por eTMS · by EBIM")}
        </Typography>
      </Box>
    </Box>
  );
}

/** Que la página no se indexe ni filtre por Referer el enlace que obtiene. */
function usePublicWidgetMeta() {
  useEffect(() => {
    const previousTitle = document.title;
    document.title = t("Seguimiento de pedido") + " · eTMS";
    const added: HTMLMetaElement[] = [];
    for (const [name, content] of [["robots", "noindex, nofollow"], ["referrer", "no-referrer"]] as const) {
      const meta = document.createElement("meta");
      meta.name = name;
      meta.content = content;
      document.head.appendChild(meta);
      added.push(meta);
    }
    return () => {
      document.title = previousTitle;
      added.forEach((meta) => meta.remove());
    };
  }, []);
}

/**
 * Avisa a la página que enmarca la altura del contenido, para que `widget.js` ajuste el iframe. Solo la
 * altura: ningún dato del pedido sale por `postMessage`.
 */
function useReportHeight(ref: RefObject<HTMLDivElement | null>) {
  useEffect(() => {
    if (window.parent === window || typeof ResizeObserver === "undefined" || !ref.current) return;
    const element = ref.current;
    const observer = new ResizeObserver(() => {
      window.parent.postMessage({ type: WIDGET_HEIGHT_MESSAGE, height: Math.ceil(element.scrollHeight) }, "*");
    });
    observer.observe(element);
    return () => observer.disconnect();
  }, [ref]);
}
