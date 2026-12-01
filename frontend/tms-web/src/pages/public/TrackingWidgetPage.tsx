import { useEffect, useRef, useState, type FormEvent, type RefObject } from "react";
import { useParams, useSearchParams } from "react-router-dom";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Alert, Box, Button, InputAdornment, Paper, TextField, Typography } from "@mui/material";
import { LocalShippingRounded, LockRounded, PhoneIphoneRounded, ReceiptLongRounded, SearchRounded } from "@mui/icons-material";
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

  const onColor = readableOn(color);
  const standalone = typeof window !== "undefined" && window.parent === window;

  return (
    <Box
      ref={rootRef}
      component="main"
      sx={{
        bgcolor: "background.default", color: "text.primary", display: "flex", justifyContent: "center",
        alignItems: standalone ? "center" : "flex-start", minHeight: standalone ? "100dvh" : undefined,
        width: "100%", overflowX: "hidden",
      }}
    >
      <Box sx={{ width: "100%", maxWidth: 460, px: 2, py: standalone ? 4 : 2, boxSizing: "border-box" }}>
        {found && refresh.data ? (
          <>
            <TrackingCard view={refresh.data} showExpiry={false} />
            <Button fullWidth sx={{ mt: 1.5, color, fontWeight: 700 }} onClick={again}>{t("Buscar otro pedido")}</Button>
          </>
        ) : (
          <Paper
            variant="outlined" component="form" onSubmit={submit} noValidate aria-labelledby="widget-title"
            sx={{ borderRadius: "18px", overflow: "hidden", boxShadow: "0 18px 40px -24px rgba(16,24,20,.35)" }}
          >
            <Box sx={{ height: 6, bgcolor: color }} />
            <Box sx={{ p: { xs: 2.5, sm: 3 }, display: "grid", gap: 2.25 }}>
              <Box sx={{ display: "flex", alignItems: "center", gap: 1.5 }}>
                <Box aria-hidden sx={{
                  width: 44, height: 44, borderRadius: "12px", display: "grid", placeItems: "center", flexShrink: 0,
                  bgcolor: color, color: onColor,
                }}>
                  <LocalShippingRounded />
                </Box>
                <Box sx={{ minWidth: 0 }}>
                  <Typography id="widget-title" component="h1" sx={{ fontWeight: 800, fontSize: 20, lineHeight: 1.2, letterSpacing: "-0.01em" }}>
                    {t("¿Dónde está mi pedido?")}
                  </Typography>
                  <Typography sx={{ fontSize: 13.5, color: "text.secondary", mt: 0.25 }}>
                    {t("Consulta el estado de tu entrega en segundos.")}
                  </Typography>
                </Box>
              </Box>

              <WidgetField
                id="widget-order" label={t("Número de pedido")}
                helper={t("Está en tu boleta, guía o mensaje de confirmación.")}
              >
                <TextField
                  id="widget-order" value={orderNumber} fullWidth autoComplete="off" placeholder={t("Ej.: PV-000123")}
                  onChange={(e) => setOrderNumber(e.target.value.slice(0, 100))}
                  slotProps={{
                    htmlInput: { maxLength: 100, "data-testid": "widget-order", "aria-describedby": "widget-order-help", autoCapitalize: "characters", spellCheck: false },
                    input: { startAdornment: <InputAdornment position="start"><ReceiptLongRounded fontSize="small" /></InputAdornment> },
                  }}
                  sx={fieldSx(color)}
                />
              </WidgetField>

              <WidgetField
                id="widget-digits" label={t("Últimos 4 dígitos del teléfono")}
                helper={t("Del teléfono de quien recibe el pedido.")}
                trailing={`${digits.length}/4`}
              >
                <TextField
                  id="widget-digits" value={digits} fullWidth autoComplete="off" placeholder="• • • •"
                  onChange={(e) => setDigits(e.target.value.replace(/[^0-9]/g, "").slice(0, 4))}
                  slotProps={{
                    htmlInput: {
                      inputMode: "numeric", maxLength: 4, pattern: "[0-9]{4}", "data-testid": "widget-digits",
                      "aria-describedby": "widget-digits-help",
                      style: { letterSpacing: "0.5em", fontVariantNumeric: "tabular-nums", fontWeight: 700 },
                    },
                    input: { startAdornment: <InputAdornment position="start"><PhoneIphoneRounded fontSize="small" /></InputAdornment> },
                  }}
                  sx={fieldSx(color)}
                />
              </WidgetField>

              {error && <Alert severity={status === 404 ? "info" : "warning"} role="alert" sx={{ borderRadius: 2 }}>{error}</Alert>}

              <Button
                type="submit" variant="contained" size="large" startIcon={<SearchRounded />}
                disabled={!ready || lookup.isPending}
                sx={{
                  minHeight: 50, borderRadius: "12px", fontWeight: 800, fontSize: 16, boxShadow: "none",
                  bgcolor: color, color: onColor,
                  "&:hover": { bgcolor: color, filter: "brightness(0.93)", boxShadow: "none" },
                  "&.Mui-disabled": { bgcolor: color, color: onColor, opacity: 0.45 },
                }}
              >
                {lookup.isPending ? t("Buscando...") : t("Buscar")}
              </Button>

              <Box sx={{ display: "flex", alignItems: "center", gap: 0.75, color: "text.secondary", fontSize: 12 }}>
                <LockRounded sx={{ fontSize: 14 }} aria-hidden />
                <span>{t("Solo mostramos el estado de la entrega: nunca precios ni direcciones.")}</span>
              </Box>
            </Box>
          </Paper>
        )}
        <Typography variant="caption" color="text.secondary" component="p" sx={{ mt: 2, textAlign: "center" }}>
          {t("Seguimiento provisto por eTMS · by EBIM")}
        </Typography>
      </Box>
    </Box>
  );
}

/** Etiqueta encima del campo (no flotante: dentro del iframe de un tercero, la flotante se descuadra). */
function WidgetField(props: { id: string; label: string; helper: string; trailing?: string; children: React.ReactNode }) {
  return (
    <Box sx={{ display: "grid", gap: 0.75 }}>
      <Box sx={{ display: "flex", alignItems: "baseline", justifyContent: "space-between", gap: 1 }}>
        <Typography component="label" htmlFor={props.id} sx={{ fontSize: 13.5, fontWeight: 700 }}>{props.label}</Typography>
        {props.trailing && <Typography aria-hidden sx={{ fontSize: 12, color: "text.secondary", fontVariantNumeric: "tabular-nums" }}>{props.trailing}</Typography>}
      </Box>
      {props.children}
      <Typography id={`${props.id}-help`} sx={{ fontSize: 12, color: "text.secondary" }}>{props.helper}</Typography>
    </Box>
  );
}

function fieldSx(color: string) {
  return {
    "& .MuiOutlinedInput-root": { borderRadius: "12px", bgcolor: "background.paper", minHeight: 50 },
    "& .MuiOutlinedInput-root.Mui-focused .MuiOutlinedInput-notchedOutline": { borderColor: color, borderWidth: 2 },
    "& .MuiInputAdornment-root": { color: "text.secondary" },
  } as const;
}

/** Texto blanco o casi negro sobre el color del embarcador, el que más contraste dé. */
function readableOn(hex: string): string {
  const channel = (i: number) => {
    const v = parseInt(hex.slice(i, i + 2), 16) / 255;
    return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
  };
  const luminance = 0.2126 * channel(1) + 0.7152 * channel(3) + 0.0722 * channel(5);
  return (1.05) / (luminance + 0.05) >= (luminance + 0.05) / 0.05 ? "#FFFFFF" : "#111A16";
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
