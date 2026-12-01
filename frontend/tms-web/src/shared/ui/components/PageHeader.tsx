import type { ReactNode } from "react";
import { Box, Button, Typography } from "@mui/material";
import { RefreshRounded } from "@mui/icons-material";
import { TableSearch } from "./TableSearch";
import { t } from "../../../lib/i18n";
import { FONT_DISPLAY } from "../../../theme";

interface PageHeaderProps {
  /** Título de la página (h5). */
  title: string;
  /** Subtítulo opcional bajo el título. */
  subtitle?: string;
  /** Icono a la izquierda del título; se pinta dentro de la baldosa de identidad del módulo. */
  icon?: ReactNode;
  /**
   * @deprecated Diseño v2: todas las baldosas usan el primario del tema, para que la cabecera
   * se lea igual en todo el producto. Se conserva para no romper las llamadas existentes.
   */
  tint?: string;
  /** Datos cortos junto al título — un conteo, una fecha, un estado. */
  meta?: ReactNode;
  /** Si se pasa, muestra el buscador de tabla. */
  search?: { value: string; onChange: (v: string) => void; placeholder?: string };
  /** Filtros de la página entera (un periodo): van justo a la izquierda de «Recargar». */
  filters?: ReactNode;
  /** Si se pasa, muestra el botón de recargar. */
  onRefresh?: () => void;
  refreshing?: boolean;
  /** Acciones a la derecha (ej. botón "Nuevo …"). */
  actions?: ReactNode;
}

/**
 * Cabecera de página estándar de la suite EBIM: baldosa de icono + título (+subtítulo) a la
 * izquierda; buscador, recargar y acciones a la derecha.
 *
 * La baldosa es decorativa y va marcada `aria-hidden`: el encabezado ya nombra la página, y
 * anunciar un icono solo añadiría ruido. Lo que aporta es un ancla visual fija arriba a la
 * izquierda de cada pantalla, que es lo que hace que ocho listas distintas se sientan un solo
 * producto.
 */
export function PageHeader({
  title, subtitle, icon, meta, search, filters, onRefresh, refreshing, actions,
}: PageHeaderProps) {
  const tint = "primary.main";
  return (
    <Box
      sx={{
        display: "flex", alignItems: { xs: "stretch", sm: "center" },
        justifyContent: "space-between", flexDirection: { xs: "column", sm: "row" },
        // Con muchas acciones, las acciones bajan a su propia fila en vez de estrujar el título y
        // su descripción en una columna angosta.
        flexWrap: { sm: "wrap" },
        gap: 1.5, mb: 3,
      }}
    >
      <Box sx={{ display: "flex", alignItems: "center", gap: 1.75, minWidth: 0, flex: { sm: "1 1 380px" } }}>
        {icon && (
          <Box
            aria-hidden
            sx={(th) => {
              const [k, sub = "main"] = tint.split(".");
              const palette = th.palette as unknown as Record<string, Record<string, string>>;
              const main = tint.startsWith("#") ? tint : (palette[k]?.[sub] ?? th.palette.primary.main);
              // Baldosa v2: el primario con un brillo suave arriba y un filo interior, sin sombra
              // pesada. Se lee como «icono de producto» y no como un botón.
              return {
                width: 42, height: 42, flexShrink: 0, borderRadius: "12px",
                display: "grid", placeItems: "center",
                bgcolor: main, color: "#fff",
                backgroundImage: "linear-gradient(160deg, rgba(255,255,255,.22) 0%, rgba(255,255,255,0) 55%)",
                boxShadow: `inset 0 0 0 1px rgba(255,255,255,.12), 0 6px 14px -8px ${main}`,
                "& svg": { fontSize: 21 },
              };
            }}
          >
            {icon}
          </Box>
        )}
        <Box sx={{ minWidth: 0 }}>
          <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap" }}>
            <Typography variant="h5" component="h1" noWrap sx={{ fontFamily: FONT_DISPLAY, fontSize: { xs: 19, md: 22 }, fontWeight: 800, letterSpacing: "-0.025em" }}>{title}</Typography>
            {meta}
          </Box>
          {subtitle && (
            <Typography variant="body2" color="text.secondary" sx={{ mt: 0.25 }}>{subtitle}</Typography>
          )}
        </Box>
      </Box>

      <Box sx={{ display: "flex", gap: 1, alignItems: "center", flexShrink: 0, flexWrap: "wrap", justifyContent: "flex-end", ml: { sm: "auto" } }}>
        {search && (
          <TableSearch value={search.value} onChange={search.onChange} placeholder={search.placeholder} />
        )}
        {filters}
        {onRefresh && (
          <Button
            variant="outlined"
            color="inherit"
            onClick={onRefresh}
            disabled={refreshing}
            startIcon={<RefreshRounded />}
            sx={{ borderColor: "divider", whiteSpace: "nowrap" }}
          >
            {t("Recargar")}
          </Button>
        )}
        {actions}
      </Box>
    </Box>
  );
}
