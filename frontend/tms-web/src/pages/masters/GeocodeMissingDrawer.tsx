import { useEffect, useRef, useState } from "react";
import {
  Alert, Box, Button, FormControlLabel, LinearProgress, Paper, Switch, Table, TableBody, TableCell, TableContainer,
  TableHead, TableRow, Tooltip, Typography,
} from "@mui/material";
import { AutoAwesomeRounded, TravelExploreRounded } from "@mui/icons-material";
import {
  applyGeocode, geocodeMissing, type GeocodeMissingItem, type GeocodeMissingReport, type GeocodeOutcome,
} from "../../shared/api/geocodingApi";
import { aiLocationGeocodePreview, type AiGeocodePreview } from "../../shared/api/intelligenceApi";
import { AI_ACCENT } from "../../shared/ui/AiInsightCard";
import { useAiAssist } from "../../shared/ui/useAiAssist";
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

/** Cuántas filas reintenta la IA por pasada: cada una es una llamada al modelo y al geocodificador. */
const AI_RETRY_LIMIT = 10;

/** Lo que la IA propuso para una fila «para revisar»; se aplica solo con el clic de una persona. */
interface AiProposal {
  state: "loading" | "done" | "error" | "applied";
  result?: AiGeocodePreview;
}

/** Las filas que merece la pena reintentar con la dirección normalizada. */
export function aiRetryCandidates(items: GeocodeMissingItem[], done: Record<string, unknown>): GeocodeMissingItem[] {
  return items.filter((item) => item.outcome !== "GEOCODED" && item.reason !== "PROVIDER_UNAVAILABLE"
    && item.reason !== "NO_ADDRESS" && !(item.locationId in done)).slice(0, AI_RETRY_LIMIT);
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
  const ai = useAiAssist();
  const [aiRetry, setAiRetry] = useState(false);
  const [proposals, setProposals] = useState<Record<string, AiProposal>>({});
  const retrying = useRef(false);

  // IA-5 (opt-in): las filas ambiguas o sin resultado se reintentan con la dirección normalizada,
  // de a una y sin guardar nada: la propuesta espera el «Aplicar» de una persona.
  useEffect(() => {
    if (!aiRetry || running || retrying.current) return;
    const pending = aiRetryCandidates(items, proposals);
    if (pending.length === 0) return;
    retrying.current = true;
    void (async () => {
      for (const item of pending) {
        setProposals((previous) => ({ ...previous, [item.locationId]: { state: "loading" } }));
        try {
          const result = await aiLocationGeocodePreview(companyId, item.locationId);
          setProposals((previous) => ({ ...previous, [item.locationId]: { state: "done", result } }));
        } catch {
          setProposals((previous) => ({ ...previous, [item.locationId]: { state: "error" } }));
        }
      }
      retrying.current = false;
    })();
  }, [aiRetry, running, items, proposals, companyId]);

  async function applyProposal(item: GeocodeMissingItem, proposal: AiProposal) {
    const candidate = proposal.result?.preview.candidates[0];
    if (!candidate) return;
    try {
      await applyGeocode(companyId, item.locationId, candidate);
      setProposals((previous) => ({ ...previous, [item.locationId]: { ...proposal, state: "applied" } }));
      onChanged();
    } catch {
      setError(t("No se pudo aplicar la ubicación. Inténtalo de nuevo."));
    }
  }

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

      {items.length > 0 && ai.visible && (
        <Box sx={{ mb: 1.5 }}>
          <Tooltip title={ai.enabled ? "" : ai.reason ?? ""}>
            <FormControlLabel
              disabled={!ai.enabled}
              control={<Switch checked={aiRetry} onChange={(event) => setAiRetry(event.target.checked)}
                sx={{ "& .Mui-checked": { color: AI_ACCENT } }} />}
              label={
                <Box component="span" sx={{ display: "inline-flex", alignItems: "center", gap: 0.5 }}>
                  <AutoAwesomeRounded sx={{ fontSize: 16, color: AI_ACCENT }} aria-hidden />
                  {t("Reintentar las ambiguas con la dirección normalizada por IA")}
                </Box>
              }
            />
          </Tooltip>
          {aiRetry && (
            <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
              {t("La IA propone; nada se guarda hasta que pulse «Aplicar» en cada fila.")}
            </Typography>
          )}
        </Box>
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
                      <AiProposalLine proposal={proposals[item.locationId]} />
                    </TableCell>
                    <TableCell align="right">
                      {proposals[item.locationId]?.state === "done"
                        && (proposals[item.locationId].result?.preview.candidates.length ?? 0) > 0 && (
                        <Button size="small" sx={{ color: AI_ACCENT }}
                          onClick={() => void applyProposal(item, proposals[item.locationId])}>
                          {t("Aplicar")}
                        </Button>
                      )}
                      {item.outcome !== "GEOCODED" && proposals[item.locationId]?.state !== "applied" && (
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

/** Lo que propuso la IA para una fila, en una línea. */
function AiProposalLine({ proposal }: { proposal: AiProposal | undefined }) {
  if (!proposal) return null;
  const caption = (text: string) => (
    <Typography variant="caption" sx={{ display: "block", color: AI_ACCENT, maxWidth: 320 }}>{text}</Typography>
  );
  if (proposal.state === "loading") return caption(t("IA: normalizando la dirección..."));
  if (proposal.state === "error") return caption(t("IA: no se pudo normalizar."));
  if (proposal.state === "applied") return caption(t("IA: ubicación aplicada."));
  const result = proposal.result;
  const candidate = result?.preview.candidates[0];
  if (!result || !candidate) return caption(t("IA: tampoco se encontró con la dirección normalizada."));
  const line = result.normalization.normalizedLine;
  return (
    <>
      {line && caption(t("IA: «{{line}}»", { line }))}
      {caption(`${precisionLabel(candidate.precision)} · ${candidate.label}${result.usedNormalized ? "" : ` (${t("sin cambios")})`}`)}
    </>
  );
}
