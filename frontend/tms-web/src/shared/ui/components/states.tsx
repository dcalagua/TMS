import type { ReactNode } from "react";
import { Alert, Box, Button, CircularProgress, Skeleton as MuiSkeleton, Stack, Typography } from "@mui/material";
import { InboxRounded, ErrorOutlineRounded, RefreshRounded } from "@mui/icons-material";
import { t } from "../../../lib/i18n";
import { fmtTime } from "../../../lib/locale";
import { ApiError } from "../../api/httpClient";
import { describeApiError, errorTitle, isRetryable } from "../../api/problemMessages";

/**
 * Los tres estados que toda pantalla de lista tiene que saber pintar — cargando, error y
 * vacío — en un solo sitio, para que veintitantas pantallas no inventen cada una el suyo.
 */

export function LoadingState({ label, minHeight = 220 }: { label?: string; minHeight?: number | string }) {
  return (
    <Box sx={{ display: "grid", placeItems: "center", minHeight, gap: 1.5, py: 4 }} role="status">
      {/* El nombre lo da el texto de al lado (`role="status"`); el disco es decorativo. */}
      <CircularProgress size={30} aria-hidden />
      <Typography variant="body2" color="text.secondary">{label ?? t("Cargando...")}</Typography>
    </Box>
  );
}

export function ErrorState({ message, onRetry, title, correlationId }: {
  message: string; onRetry?: () => void;
  /** Por defecto «Algo salió mal». */
  title?: string;
  /** El `X-Correlation-Id` del backend, para que soporte encuentre la traza. */
  correlationId?: string | null;
}) {
  return (
    <Box sx={{ display: "grid", placeItems: "center", textAlign: "center", py: 5, px: 2, gap: 1 }}>
      <Box sx={{
        width: 52, height: 52, borderRadius: "50%", display: "grid", placeItems: "center",
        bgcolor: (th) => (th.palette.mode === "dark" ? "rgba(240,138,130,.14)" : "rgba(192,57,43,.09)"),
        color: "error.main", "& svg": { fontSize: 28 },
      }}>
        <ErrorOutlineRounded />
      </Box>
      {/* `p` y no el `h6` por defecto de subtitle1: un estado no es un apartado, y un h6 tras el h1
          de la página es un salto de nivel para quien navega por encabezados. */}
      <Typography variant="subtitle1" component="p">{title ?? t("Algo salió mal")}</Typography>
      <Typography variant="body2" color="text.secondary" sx={{ maxWidth: 460 }}>{message}</Typography>
      {correlationId && (
        <Typography variant="caption" color="text.secondary">
          {t("Código de referencia")}:{" "}
          <Box component="code" sx={{ fontFamily: "ui-monospace, SFMono-Regular, Menlo, monospace", userSelect: "all", wordBreak: "break-all" }}>
            {correlationId}
          </Box>
        </Typography>
      )}
      {onRetry && (
        <Button onClick={onRetry} startIcon={<RefreshRounded />} size="small" sx={{ mt: 1 }}>
          {t("Reintentar")}
        </Button>
      )}
    </Box>
  );
}

/**
 * {@link ErrorState} a partir del error de una consulta: el texto, el título y el código de
 * referencia salen del propio error, y «Reintentar» solo aparece cuando reintentar puede servir
 * (un 403 no se arregla pulsando otra vez).
 */
export function QueryErrorState({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  return (
    <ErrorState
      title={errorTitle(error)}
      message={describeApiError(error)}
      correlationId={error instanceof ApiError ? error.correlationId : null}
      onRetry={onRetry && isRetryable(error) ? onRetry : undefined}
    />
  );
}

/**
 * La consulta falló al refrescarse pero hay datos de antes: se siguen mostrando, con este aviso
 * encima. Mejor una lista de hace dos minutos, dicha como tal, que una pantalla de error.
 */
export function StaleDataNotice({ onRetry, updatedAt, message }: {
  onRetry?: () => void;
  /** `query.dataUpdatedAt` (ms). */
  updatedAt?: number;
  message?: string;
}) {
  const when = updatedAt ? fmtTime(new Date(updatedAt)) : null;
  return (
    <Alert severity="warning" variant="outlined" role="status"
      action={onRetry ? <Button color="inherit" size="small" onClick={onRetry}>{t("Reintentar")}</Button> : undefined}
      sx={{ mb: 1.5, py: 0.25 }}>
      {message ?? (when
        ? t("No se pudo actualizar. Mostrando los datos de las {{time}}.", { time: when })
        : t("No se pudo actualizar. Mostrando los últimos datos cargados."))}
    </Alert>
  );
}

export function EmptyState({
  title, message, action, icon,
}: { title?: string; message?: string; action?: ReactNode; icon?: ReactNode }) {
  return (
    <Box sx={{ display: "grid", placeItems: "center", textAlign: "center", py: 5, px: 2, gap: 1 }}>
      {/* Diseño v2: el icono dentro de dos anillos concéntricos, el gesto de «aquí aún no hay
          nada» de todo el producto. Decorativo: el título ya lo dice. */}
      <Box aria-hidden sx={(th) => ({
        width: 76, height: 76, borderRadius: "50%", display: "grid", placeItems: "center", mb: 0.5,
        background: `radial-gradient(circle, ${th.palette.mode === "dark" ? "rgba(255,255,255,.07)" : "rgba(15,27,28,.05)"} 0 38%, transparent 39%),
          radial-gradient(circle, ${th.palette.mode === "dark" ? "rgba(255,255,255,.035)" : "rgba(15,27,28,.025)"} 0 70%, transparent 71%)`,
        color: "text.secondary", "& svg": { fontSize: 26 },
      })}>
        {icon ?? <InboxRounded />}
      </Box>
      <Typography variant="subtitle1" component="p" sx={{ fontWeight: 800 }}>{title ?? t("Sin resultados")}</Typography>
      {message && (
        <Typography variant="body2" color="text.secondary" sx={{ maxWidth: 460 }}>{message}</Typography>
      )}
      {action && <Box sx={{ mt: 1 }}>{action}</Box>}
    </Box>
  );
}

/** Esqueleto de tabla: mismas columnas y alto de fila que la tabla real, para que la pantalla
 * no dé un salto cuando llegan los datos. */
export function SkeletonTable({ columns = 5, rows = 6 }: { columns?: number; rows?: number }) {
  return (
    <Box sx={{ p: 2 }}>
      <Stack spacing={1.2}>
        {Array.from({ length: rows }).map((_, r) => (
          <Stack key={r} direction="row" spacing={1.5}>
            {Array.from({ length: columns }).map((__, c) => (
              <MuiSkeleton key={c} variant="rounded" height={18} sx={{ flex: c === 0 ? 2 : 1, borderRadius: "4px" }} />
            ))}
          </Stack>
        ))}
      </Stack>
    </Box>
  );
}

export { MuiSkeleton as Skeleton };
