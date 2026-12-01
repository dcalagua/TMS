import { useState, type ChangeEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Alert, Box, Button, Chip, FormControlLabel, IconButton, Paper, Switch, TextField, Tooltip, Typography,
} from "@mui/material";
import {
  AddRounded, AutorenewRounded, ContentCopyRounded, OpenInNewRounded, WidgetsRounded,
} from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  fetchTrackingWidget, normalizeOrigin, rotateTrackingWidgetKey, saveTrackingWidget, widgetSnippet,
  type TrackingWidgetRequest, type TrackingWidgetView,
} from "../../shared/api/trackingWidgetApi";
import { CAPABILITY } from "../../shared/api/meApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { EmptyState, ErrorState, LoadingState, PageHeader, StatusChip } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { confirmDialog, notifyError, notifySuccess } from "../../lib/ui";

const COLOR_SHAPE = /^#[0-9A-Fa-f]{6}$/;

/**
 * Configuración › «Widget de seguimiento» (V86, addendum 2 de ADR-029): el cliente del embarcador busca su
 * pedido desde la web del embarcador con el número y los 4 últimos dígitos del teléfono. Aquí se enciende,
 * se dice en qué sitios puede vivir, se elige el color y se copia el fragmento para pegar en la web.
 */
export function TrackingWidgetSettingsPage() {
  const { selected, hasCapability } = useCompany();
  const companyId = selected?.id ?? "";
  const canView = hasCapability(CAPABILITY.CUSTOMER_NOTIFICATIONS_VIEW) || hasCapability(CAPABILITY.CUSTOMER_NOTIFICATIONS_MANAGE);
  const canManage = hasCapability(CAPABILITY.CUSTOMER_NOTIFICATIONS_MANAGE);
  const queryClient = useQueryClient();
  const queryKey = ["tracking-widget", companyId];

  const widgetQuery = useQuery({
    queryKey,
    queryFn: ({ signal }) => fetchTrackingWidget(companyId, signal),
    enabled: companyId !== "" && canView,
    retry: false,
  });

  if (!canView) {
    return (
      <EmptyState
        title={t("Sin acceso al widget de seguimiento")}
        message={t("Pide a un administrador el permiso para ver los avisos al cliente.")}
      />
    );
  }

  return (
    <>
      <PageHeader
        icon={<WidgetsRounded />}
        title={t("Widget de seguimiento")}
        subtitle={t("Tus clientes buscan su pedido desde tu propia web, con el número y los 4 últimos dígitos del teléfono.")}
      />
      {widgetQuery.isPending ? (
        <LoadingState label={t("Cargando el widget...")} />
      ) : widgetQuery.isError ? (
        <ErrorState message={describeApiError(widgetQuery.error as ApiError)} onRetry={() => void widgetQuery.refetch()} />
      ) : (
        <WidgetForm
          key={`${widgetQuery.data.version ?? "new"}-${widgetQuery.data.widgetKey ?? ""}`}
          companyId={companyId}
          widget={widgetQuery.data}
          canManage={canManage}
          onSaved={(saved) => queryClient.setQueryData(queryKey, saved)}
        />
      )}
    </>
  );
}

function WidgetForm({ companyId, widget, canManage, onSaved }: {
  companyId: string;
  widget: TrackingWidgetView;
  canManage: boolean;
  onSaved: (saved: TrackingWidgetView) => void;
}) {
  const [enabled, setEnabled] = useState(widget.enabled);
  const [origins, setOrigins] = useState<string[]>(widget.allowedOrigins);
  const [newOrigin, setNewOrigin] = useState("");
  const [color, setColor] = useState(widget.themeColor);
  const [error, setError] = useState<string | null>(null);

  const candidate = newOrigin.trim() === "" ? null : normalizeOrigin(newOrigin);
  const originInvalid = newOrigin.trim() !== "" && candidate === null;
  const colorInvalid = !COLOR_SHAPE.test(color);
  const dirty = enabled !== widget.enabled || color !== widget.themeColor
    || JSON.stringify(origins) !== JSON.stringify(widget.allowedOrigins) || !widget.configured;

  const save = useMutation({
    mutationFn: (request: TrackingWidgetRequest) => saveTrackingWidget(companyId, request),
    onSuccess: (saved) => {
      setError(null);
      onSaved(saved);
      notifySuccess(t("Widget de seguimiento guardado"));
    },
    onError: (failure) => setError(describeApiError(failure as ApiError)),
  });

  const rotate = useMutation({
    mutationFn: () => rotateTrackingWidgetKey(companyId),
    onSuccess: (saved) => {
      onSaved(saved);
      notifySuccess(t("Clave nueva generada"), t("Actualiza el fragmento en tu web: el anterior ya no funciona."));
    },
    onError: (failure) => notifyError(t("No se pudo cambiar la clave"), describeApiError(failure as ApiError)),
  });

  function addOrigin() {
    if (!candidate || origins.includes(candidate)) {
      setNewOrigin("");
      return;
    }
    setOrigins([...origins, candidate]);
    setNewOrigin("");
  }

  async function askRotate() {
    const confirmed = await confirmDialog({
      title: t("¿Generar una clave nueva?"),
      text: t("El fragmento que ya está pegado en tu web dejará de funcionar hasta que pegues el nuevo."),
      confirmLabel: t("Generar clave nueva"),
      dangerous: true,
    });
    if (confirmed) rotate.mutate();
  }

  const snippet = widget.widgetKey ? widgetSnippet(widget.widgetKey, widget.themeColor) : null;

  async function copySnippet() {
    if (!snippet) return;
    try {
      await navigator.clipboard.writeText(snippet);
      notifySuccess(t("Fragmento copiado"));
    } catch {
      notifyError(t("No se pudo copiar"), t("Selecciona el texto y cópialo a mano."));
    }
  }

  return (
    <Box sx={{ display: "grid", gap: 2.5, gridTemplateColumns: { xs: "1fr", lg: "minmax(0, 1fr) minmax(0, 1fr)" }, alignItems: "start" }}>
      <Paper variant="outlined" sx={{ p: 2.5, display: "grid", gap: 2 }}>
        {!canManage && <Alert severity="info">{t("Puedes ver el widget, pero no cambiarlo.")}</Alert>}
        {error && <Alert severity="error">{error}</Alert>}
        <FormControlLabel
          control={<Switch checked={enabled} disabled={!canManage} onChange={(e) => setEnabled(e.target.checked)} />}
          label={enabled ? t("Activo: tus clientes pueden buscar pedidos") : t("Apagado: el widget no encuentra nada")}
        />

        <Box>
          <Typography variant="subtitle2" component="h2">{t("Sitios donde puede mostrarse")}</Typography>
          <Typography variant="caption" color="text.secondary" component="p" sx={{ mb: 1 }}>
            {t("La dirección de tu web, p. ej. https://www.mitienda.pe. Sin ruta. Si no agregas ninguna, el widget solo funciona como página propia.")}
          </Typography>
          {/* Una lista solo cuando hay sitios: un role="list" sin elementos (con un texto dentro)
              es una lista rota para un lector de pantalla. */}
          {origins.length === 0 && (
            <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t("Ningún sitio todavía.")}</Typography>
          )}
          <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.75, mb: origins.length ? 1 : 0 }}
            aria-label={origins.length ? t("Sitios permitidos") : undefined} role={origins.length ? "list" : undefined}>
            {origins.map((origin) => (
              <Chip
                key={origin} label={origin} role="listitem" size="small"
                onDelete={canManage ? () => setOrigins(origins.filter((value) => value !== origin)) : undefined}
              />
            ))}
          </Box>
          {canManage && (
            <Box sx={{ display: "flex", gap: 1, alignItems: "flex-start" }}>
              <TextField
                size="small" fullWidth label={t("Agregar sitio")} placeholder="https://www.mitienda.pe"
                value={newOrigin} onChange={(e) => setNewOrigin(e.target.value)}
                onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); addOrigin(); } }}
                error={originInvalid}
                helperText={originInvalid ? t("Usa https://dominio (http solo para localhost), sin ruta ni *.") : " "}
              />
              <Button variant="outlined" startIcon={<AddRounded />} disabled={!candidate} onClick={addOrigin} sx={{ mt: 0.25 }}>
                {t("Agregar")}
              </Button>
            </Box>
          )}
        </Box>

        <Box sx={{ display: "flex", gap: 1.5, alignItems: "center" }}>
          <TextField
            size="small" label={t("Color del widget")} value={color} disabled={!canManage}
            onChange={(e) => setColor(e.target.value)} error={colorInvalid}
            helperText={colorInvalid ? t("Formato #RRGGBB, p. ej. #1565C0.") : " "}
            sx={{ maxWidth: 180 }}
          />
          <Box
            component="input" type="color" aria-label={t("Elegir color")} value={COLOR_SHAPE.test(color) ? color : "#1565C0"}
            disabled={!canManage}
            onChange={(e: ChangeEvent<HTMLInputElement>) => setColor(e.target.value.toUpperCase())}
            sx={{ width: 44, height: 36, p: 0, border: 0, bgcolor: "transparent", cursor: canManage ? "pointer" : "default", mb: 2.5 }}
          />
        </Box>

        {canManage && (
          <Box sx={{ display: "flex", gap: 1, justifyContent: "flex-end" }}>
            <Button
              variant="contained" disabled={!dirty || colorInvalid || save.isPending}
              onClick={() => save.mutate({ enabled, allowedOrigins: origins, themeColor: color, version: widget.version })}
            >
              {save.isPending ? t("Guardando...") : widget.configured ? t("Guardar") : t("Crear widget")}
            </Button>
          </Box>
        )}
        {widget.updatedAt && (
          <Typography variant="caption" color="text.secondary">{t("Guardado {{when}}", { when: fmtDateTime(widget.updatedAt) })}</Typography>
        )}
      </Paper>

      <Paper variant="outlined" sx={{ p: 2.5, display: "grid", gap: 1.5 }}>
        <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap" }}>
          <Typography variant="subtitle2" component="h2" sx={{ flex: 1 }}>{t("Fragmento para tu web")}</Typography>
          {widget.configured && (
            <StatusChip label={widget.enabled ? t("Activo") : t("Apagado")} tone={widget.enabled ? "done" : "neutral"} />
          )}
        </Box>
        {!snippet ? (
          <Typography variant="body2" color="text.secondary">
            {t("Guarda el widget una vez para obtener su clave y el fragmento.")}
          </Typography>
        ) : (
          <>
            <Typography variant="body2" color="text.secondary">
              {t("Pégalo en la página de tu web donde quieras el buscador. Muestra estado, hora estimada y entrega; nunca precios, direcciones ni datos del conductor.")}
            </Typography>
            <Box
              component="pre" data-testid="widget-snippet"
              sx={{
                m: 0, p: 1.5, borderRadius: 1, bgcolor: "action.hover", fontSize: 12.5, whiteSpace: "pre-wrap",
                overflowWrap: "anywhere", fontFamily: "ui-monospace, SFMono-Regular, Menlo, monospace",
              }}
            >
              {snippet}
            </Box>
            <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap" }}>
              <Button size="small" variant="outlined" startIcon={<ContentCopyRounded />} onClick={() => void copySnippet()}>
                {t("Copiar fragmento")}
              </Button>
              <Button size="small" startIcon={<OpenInNewRounded />} href={`/w/${widget.widgetKey}?c=${encodeURIComponent(widget.themeColor)}`}
                target="_blank" rel="noopener">
                {t("Probar el widget")}
              </Button>
              {canManage && (
                <Tooltip title={t("Si alguien usa tu clave en otro sitio, genera una nueva.")}>
                  <IconButton size="small" aria-label={t("Generar clave nueva")} disabled={rotate.isPending}
                    onClick={() => void askRotate()}>
                    <AutorenewRounded fontSize="small" />
                  </IconButton>
                </Tooltip>
              )}
            </Box>
            <Typography variant="caption" color="text.secondary">
              {t("Clave pública del widget: {{key}}. No es una contraseña: va a la vista en tu web.", { key: widget.widgetKey ?? "" })}
            </Typography>
          </>
        )}
      </Paper>
    </Box>
  );
}
