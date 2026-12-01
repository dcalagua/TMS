import type { ReactNode } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import { useQueryErrorResetBoundary } from "@tanstack/react-query";
import { Box, Button, Stack, Typography } from "@mui/material";
import { ErrorOutlineRounded, HomeRounded, RefreshRounded, SystemUpdateAltRounded } from "@mui/icons-material";
import { t } from "../../lib/i18n";
import { isChunkLoadError } from "./chunkLoad";
import { ErrorBoundary } from "./ErrorBoundary";
import { correlationIdOf, sanitizeRoute } from "./clientErrorLog";

/** «Código de referencia: …», seleccionable para copiarlo. Nada si no hay código. */
export function CorrelationReference({ id }: { id: string | null | undefined }) {
  if (!id) return null;
  return (
    <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 0.5 }}>
      {t("Código de referencia")}:{" "}
      <Box component="code" sx={{ fontFamily: "ui-monospace, SFMono-Regular, Menlo, monospace", userSelect: "all", wordBreak: "break-all" }}>
        {id}
      </Box>
    </Typography>
  );
}

interface RouteErrorFallbackProps {
  error: unknown;
  reset: () => void;
  /** null en las páginas públicas: quien las abre no tiene cuenta, «Volver al inicio» lo mandaría al login. */
  homePath: string | null;
}

/**
 * Lo que se ve cuando una pantalla entera falla al pintarse. El armazón (menú, barra superior)
 * sigue ahí, así que la persona nunca queda frente a una página en blanco ni pierde la navegación.
 */
export function RouteErrorFallback({ error, reset, homePath }: RouteErrorFallbackProps) {
  const navigate = useNavigate();
  const outdated = isChunkLoadError(error);

  return (
    <Box role="alert" sx={{ display: "grid", placeItems: "center", textAlign: "center", py: { xs: 6, md: 10 }, px: 2, gap: 1.5 }}>
      <Box aria-hidden sx={{
        width: 64, height: 64, borderRadius: "50%", display: "grid", placeItems: "center",
        bgcolor: (th) => (outdated ? "action.hover" : th.palette.mode === "dark" ? "rgba(240,138,130,.14)" : "rgba(192,57,43,.09)"),
        color: outdated ? "primary.main" : "error.main", "& svg": { fontSize: 32 },
      }}>
        {outdated ? <SystemUpdateAltRounded /> : <ErrorOutlineRounded />}
      </Box>
      <Typography variant="h5" component="h1">
        {outdated ? t("Hay una versión nueva de eTMS") : t("Algo salió mal en esta pantalla")}
      </Typography>
      <Typography variant="body2" color="text.secondary" sx={{ maxWidth: 480 }}>
        {outdated
          ? t("Esta pantalla no se pudo descargar, normalmente porque se publicó una actualización. Recarga la página para continuar.")
          : t("El resto de eTMS sigue funcionando. Puedes reintentar o volver al inicio; si vuelve a pasar, comparte el código de referencia con soporte.")}
      </Typography>
      <CorrelationReference id={correlationIdOf(error)} />
      <Stack direction={{ xs: "column", sm: "row" }} spacing={1} sx={{ mt: 1 }}>
        {outdated ? (
          <Button variant="contained" startIcon={<RefreshRounded />} onClick={() => window.location.reload()}>
            {t("Recargar página")}
          </Button>
        ) : (
          <Button variant="contained" startIcon={<RefreshRounded />} onClick={reset}>
            {t("Reintentar")}
          </Button>
        )}
        {homePath !== null && (
          <Button variant="outlined" startIcon={<HomeRounded />} onClick={() => { reset(); navigate(homePath); }}>
            {t("Volver al inicio")}
          </Button>
        )}
      </Stack>
    </Box>
  );
}

/**
 * El límite de una pantalla. Va DENTRO del armazón (`AppLayout`, `PortalLayout`) y alrededor del
 * `<Outlet />`, de modo que un fallo se queda en el hueco de la pantalla.
 *
 * Se reinicia solo al cambiar de ruta: pulsar otra entrada del menú sale del error sin recargar.
 * «Reintentar» también reinicia las consultas que lanzaron su error hacia aquí.
 */
export function RouteErrorBoundary({ children, homePath = "/", scope }: {
  children: ReactNode; homePath?: string | null; scope?: string;
}) {
  const location = useLocation();
  const { reset: resetQueries } = useQueryErrorResetBoundary();
  return (
    <ErrorBoundary
      scope={scope ?? sanitizeRoute(location.pathname)}
      kind="render"
      resetKeys={[location.pathname]}
      onReset={resetQueries}
      fallback={({ error, reset }) => <RouteErrorFallback error={error} reset={reset} homePath={homePath} />}
    >
      {children}
    </ErrorBoundary>
  );
}
