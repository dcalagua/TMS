import { useEffect, useRef, useState } from "react";
import {
  Alert, Box, Button, LinearProgress, Paper, Table, TableBody, TableCell, TableContainer, TableHead,
  TableRow, Typography,
} from "@mui/material";
import { TravelExploreRounded } from "@mui/icons-material";
import {
  geocodeMissing, type GeocodeMissingItem, type GeocodeMissingReport, type GeocodeOutcome,
} from "../../shared/api/geocodingApi";
import { FormDrawer, StatusChip } from "../../shared/ui/components";
import type { StatusTone } from "../../theme";
import { t } from "../../lib/i18n";
import { precisionLabel, reasonLabel } from "./geoProvenance";

interface GeocodeMissingDrawerProps {
  companyId: string;
  onClose: () => void;
  /** Se llama tras cada lote que guardó algo, para que la tabla de detrás se refresque. */
  onChanged: () => void;
  /** Abre una ubicación «para revisar» en su formulario, donde se ven los candidatos en el mapa. */
  onOpenLocation: (locationId: string) => void;
}

const OUTCOME_TONE: Record<GeocodeOutcome, StatusTone> = {
  GEOCODED: "done",
  AMBIGUOUS: "inProgress",
  FAILED: "overdue",
};

/**
 * El resultado de «Geocodificar ubicaciones sin coordenadas» (V79): un lote acotado que el
 * backend recorre por código, con lo que se ubicó, lo que queda para revisar a mano y lo que no
 * tuvo resultado.
 *
 * El lote empieza al abrir el drawer - la confirmación ya se pidió en la página - y «Continuar con
 * las siguientes» manda el `nextAfterCode` del informe anterior, de modo que las que quedaron para
 * revisar no se vuelven a preguntar.
 */
export function GeocodeMissingDrawer({ companyId, onClose, onChanged, onOpenLocation }: GeocodeMissingDrawerProps) {
  const [running, setRunning] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [report, setReport] = useState<GeocodeMissingReport | null>(null);
  const [items, setItems] = useState<GeocodeMissingItem[]>([]);
  const started = useRef(false);

  async function run(afterCode: string | null) {
    setRunning(true);
    setError(null);
    try {
      const next = await geocodeMissing(companyId, afterCode ? { afterCode } : {});
      setReport(next);
      setItems((previous) => [...previous, ...next.items]);
      if (next.geocoded > 0) onChanged();
    } catch {
      setError(t("No se pudo geocodificar. Inténtalo de nuevo."));
    } finally {
      setRunning(false);
    }
  }

  useEffect(() => {
    // Una vez por apertura, también bajo el doble montaje de StrictMode en desarrollo.
    if (started.current) return;
    started.current = true;
    void run(null);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const totals = items.reduce(
    (acc, item) => ({ ...acc, [item.outcome]: acc[item.outcome] + 1 }),
    { GEOCODED: 0, AMBIGUOUS: 0, FAILED: 0 } as Record<GeocodeOutcome, number>,
  );

  return (
    <FormDrawer
      open
      icon={<TravelExploreRounded />}
      title={t("Resultado de la geocodificación")}
      subtitle={report ? t("Proveedor: {{provider}}", { provider: report.provider }) : undefined}
      size="lg"
      onClose={onClose}
      closeOnBackdrop={!running}
      footer={
        <>
          <Button onClick={onClose} disabled={running} color="inherit" sx={{ color: "text.secondary" }}>
            {t("Cerrar")}
          </Button>
          {report?.available && report.nextAfterCode && (
            <Button
              variant="contained"
              startIcon={<TravelExploreRounded />}
              disabled={running}
              onClick={() => void run(report.nextAfterCode)}
            >
              {running ? t("Geocodificando...") : t("Continuar con las siguientes")}
            </Button>
          )}
        </>
      }
    >
      {running && <LinearProgress sx={{ mb: 2 }} aria-label={t("Geocodificando...")} />}
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}

      {report && !report.available && report.provider === "NONE" && (
        <Alert severity="info" sx={{ mb: 2 }}>
          {t("La geocodificación no está configurada en este entorno. Pide a un administrador que active un proveedor (TMS_GEOCODING_PROVIDER).")}
        </Alert>
      )}
      {report && !report.available && report.provider !== "NONE" && (
        <Alert severity="warning" sx={{ mb: 2 }}>{t("Servicio de geocodificación no disponible")}</Alert>
      )}

      {items.length > 0 && (
        <>
          <Box sx={{ display: "grid", gridTemplateColumns: "repeat(4, minmax(0, 1fr))", gap: 1.5, mb: 2 }}>
            {[
              { label: t("Revisadas"), value: items.length },
              { label: t("Ubicadas"), value: totals.GEOCODED },
              { label: t("Para revisar"), value: totals.AMBIGUOUS },
              { label: t("Sin resultado"), value: totals.FAILED },
            ].map((tile) => (
              <Paper key={tile.label} variant="outlined" sx={{ p: 1.5 }}>
                <Typography variant="caption" color="text.secondary">{tile.label}</Typography>
                <Typography sx={{ fontSize: 20, fontWeight: 800, fontVariantNumeric: "tabular-nums" }}>
                  {tile.value}
                </Typography>
              </Paper>
            ))}
          </Box>

          <TableContainer component={Paper} variant="outlined" sx={{ maxHeight: 420 }}>
            <Table size="small" stickyHeader>
              <TableHead>
                <TableRow>
                  <TableCell>{t("Estado")}</TableCell>
                  <TableCell>{t("Código")}</TableCell>
                  <TableCell>{t("Nombre")}</TableCell>
                  <TableCell>{t("Detalle")}</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((item, index) => (
                  <TableRow key={`${item.locationId}-${index}`}>
                    <TableCell>
                      <StatusChip label={reasonLabel(item.reason)} tone={OUTCOME_TONE[item.outcome]} />
                    </TableCell>
                    <TableCell sx={{ fontWeight: 700 }}>{item.code}</TableCell>
                    <TableCell>{item.name}</TableCell>
                    <TableCell>
                      {item.candidate ? (
                        <Typography variant="caption" color="text.secondary" sx={{ display: "block", maxWidth: 320 }}>
                          {precisionLabel(item.candidate.precision)} · {item.candidate.label}
                        </Typography>
                      ) : "-"}
                    </TableCell>
                    <TableCell align="right">
                      {item.outcome !== "GEOCODED" && (
                        <Button size="small" onClick={() => onOpenLocation(item.locationId)}>
                          {t("Abrir para ubicar")}
                        </Button>
                      )}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
        </>
      )}

      {report?.available && (
        <Typography variant="body2" color="text.secondary" sx={{ mt: 2 }}>
          {report.remaining > 0
            ? t("Quedan {{count}} ubicaciones sin coordenadas.", { count: report.remaining })
            : t("No quedan ubicaciones sin coordenadas por revisar.")}
        </Typography>
      )}
    </FormDrawer>
  );
}
