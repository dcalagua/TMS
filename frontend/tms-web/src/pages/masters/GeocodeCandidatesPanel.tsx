import { useState } from "react";
import {
  Alert, Box, Button, Chip, List, ListItemButton, ListItemText, Paper, Typography,
} from "@mui/material";
import { AutoAwesomeRounded, CheckRounded, TravelExploreRounded } from "@mui/icons-material";
import {
  geocodePreview, type GeocodeCandidate, type GeocodePreview, type GeocodePreviewRequest,
} from "../../shared/api/geocodingApi";
import {
  aiGeocodePreview, type AddressNormalizationView, type AiGeocodePreview,
} from "../../shared/api/intelligenceApi";
import { AI_ACCENT, AiDisclaimer, aiAlpha } from "../../shared/ui/AiInsightCard";
import { useAiAssist } from "../../shared/ui/useAiAssist";
import { isRoutablePrecision, precisionLabel } from "./geoProvenance";
import { t } from "../../lib/i18n";

interface GeocodeCandidatesPanelProps {
  companyId: string;
  /** La dirección tal como está ahora en el formulario, guardada o no. Se lee al pulsar el botón. */
  readAddress: () => GeocodePreviewRequest;
  /** El candidato cuyas coordenadas están ahora en el formulario, para marcarlo como elegido. */
  chosen: GeocodeCandidate | null;
  /** Se elige un candidato: el formulario copia sus coordenadas y recuerda que es GEOCODED. */
  onPick: (candidate: GeocodeCandidate) => void;
  /** Los candidatos que hay que dibujar en el mapa del formulario (o ninguno). */
  onCandidatesChange: (candidates: GeocodeCandidate[]) => void;
  /**
   * IA-5: «Usar dirección normalizada» copia las partes al formulario. Sin él, la normalización
   * solo se enseña. Nada se guarda hasta «Guardar».
   */
  onUseNormalized?: (normalization: AddressNormalizationView) => void;
}

/**
 * «Ubicar en el mapa»: pregunta al backend por la dirección del formulario y ofrece los
 * candidatos, con su precisión y su confianza, numerados igual que en el mapa (V79).
 *
 * POR QUÉ UN BOTÓN Y NO BÚSQUEDA AL ESCRIBIR. El geocodificador por defecto es Nominatim, cuya
 * política es una petición por segundo y nada de autocompletado; el backend lo hace cumplir, y
 * esta pantalla no lo provoca. Se pregunta cuando la persona lo pide.
 *
 * Nada se guarda aquí: elegir un candidato rellena latitud y longitud, y es «Guardar» lo que lo
 * persiste - con `geoSource: GEOCODED` y la precisión, para que la tabla diga de dónde salió.
 */
export function GeocodeCandidatesPanel({
  companyId, readAddress, chosen, onPick, onCandidatesChange, onUseNormalized,
}: GeocodeCandidatesPanelProps) {
  const ai = useAiAssist();
  const [aiResult, setAiResult] = useState<AiGeocodePreview | null>(null);
  const [loading, setLoading] = useState(false);
  const [preview, setPreview] = useState<GeocodePreview | null>(null);
  const [message, setMessage] = useState<{ severity: "info" | "warning" | "error"; text: string } | null>(null);

  async function locate() {
    const request = readAddress();
    const hasSomething = [request.address, request.district, request.province, request.department]
      .some((part) => part && part.trim() !== "");
    setPreview(null);
    setAiResult(null);
    onCandidatesChange([]);
    if (!hasSomething) {
      setMessage({ severity: "warning", text: t("Escribe al menos la dirección o el distrito para poder ubicarla.") });
      return;
    }
    setMessage(null);
    setLoading(true);
    try {
      // IA-5: con la IA encendida, el servidor geocodifica la dirección tal cual y, si sale ambigua
      // o sin resultado, también la normalizada. Si la IA falla, la búsqueda de siempre.
      let result: GeocodePreview;
      if (ai.enabled) {
        try {
          const assisted = await aiGeocodePreview(companyId, request);
          setAiResult(assisted);
          result = assisted.preview;
        } catch {
          result = await geocodePreview(companyId, request);
        }
      } else {
        result = await geocodePreview(companyId, request);
      }
      setPreview(result);
      if (result.status === "UNAVAILABLE") {
        setMessage({
          severity: "info",
          text: result.provider === "NONE"
            ? t("La geocodificación no está configurada. Marca el punto en el mapa o escribe las coordenadas.")
            : t("El servicio de geocodificación no respondió. Marca el punto en el mapa o inténtalo más tarde."),
        });
        return;
      }
      if (result.status === "NOT_FOUND" || result.candidates.length === 0) {
        setMessage({
          severity: "warning",
          text: t("No se encontró «{{query}}». Revisa la dirección o marca el punto en el mapa.", { query: result.query }),
        });
        return;
      }
      onCandidatesChange(result.candidates);
      // Un único candidato fino no merece un clic de confirmación; uno grueso sí se deja elegir.
      if (result.candidates.length === 1 && isRoutablePrecision(result.candidates[0].precision)) {
        onPick(result.candidates[0]);
      }
    } catch {
      setMessage({ severity: "error", text: t("No se pudo consultar la dirección. Inténtalo de nuevo.") });
    } finally {
      setLoading(false);
    }
  }

  const candidates = preview?.candidates ?? [];
  const isChosen = (candidate: GeocodeCandidate) =>
    chosen !== null && chosen.latitude === candidate.latitude && chosen.longitude === candidate.longitude;

  return (
    <Box sx={{ mb: 1.5 }}>
      <Button
        variant="outlined"
        size="small"
        startIcon={<TravelExploreRounded />}
        onClick={() => void locate()}
        disabled={loading}
      >
        {loading ? t("Buscando la dirección...") : t("Ubicar en el mapa")}
      </Button>

      {message && (
        <Alert severity={message.severity} sx={{ mt: 1.5 }} role="status">{message.text}</Alert>
      )}

      {aiResult?.normalization.aiStatus === "GENERATED" && aiResult.normalization.normalizedLine && (
        <NormalizedAddress result={aiResult} onUse={onUseNormalized} />
      )}

      {candidates.length > 0 && (
        <>
          <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 1.5, mb: 0.75 }}>
            {t("Elige el punto correcto. Se usará para medir rutas y distancias.")}
          </Typography>
          <Paper variant="outlined" sx={{ maxHeight: 220, overflowY: "auto" }}>
            <List dense disablePadding aria-label={t("Candidatos para la dirección")}>
              {candidates.map((candidate, index) => (
                <ListItemButton
                  key={`${candidate.latitude},${candidate.longitude},${index}`}
                  selected={isChosen(candidate)}
                  onClick={() => onPick(candidate)}
                  sx={{ alignItems: "flex-start", gap: 1 }}
                >
                  <Typography variant="body2" sx={{ fontWeight: 800, minWidth: 18, pt: 0.25 }}>{index + 1}</Typography>
                  <ListItemText
                    primary={candidate.label}
                    secondary={
                      <Box component="span" sx={{ display: "inline-flex", gap: 0.75, flexWrap: "wrap", mt: 0.5 }}>
                        <Chip
                          component="span"
                          size="small"
                          variant="outlined"
                          color={isRoutablePrecision(candidate.precision) ? "success" : "warning"}
                          label={precisionLabel(candidate.precision)}
                          sx={{ height: 20 }}
                        />
                        <Chip
                          component="span"
                          size="small"
                          variant="outlined"
                          label={t("Confianza {{value}} %", { value: Math.round(candidate.confidence * 100) })}
                          sx={{ height: 20 }}
                        />
                        {isChosen(candidate) && (
                          <Chip component="span" size="small" color="primary" icon={<CheckRounded />}
                            label={t("Elegido")} sx={{ height: 20 }} />
                        )}
                      </Box>
                    }
                    slotProps={{
                      primary: { variant: "body2", sx: { lineHeight: 1.35 } },
                      secondary: { component: "span" },
                    }}
                  />
                </ListItemButton>
              ))}
            </List>
          </Paper>
        </>
      )}
    </Box>
  );
}

/** «Dirección normalizada por IA»: antes y después, la referencia aparte, y si ayudó a encontrarla. */
function NormalizedAddress({ result, onUse }: {
  result: AiGeocodePreview;
  onUse?: (normalization: AddressNormalizationView) => void;
}) {
  const normalization = result.normalization;
  return (
    <Box
      sx={{ mt: 1.5, p: 1.25, borderRadius: 1, bgcolor: aiAlpha(0.06), borderLeft: "3px solid", borderLeftColor: AI_ACCENT }}
      aria-label={t("Dirección normalizada por IA")}
    >
      <Box sx={{ display: "flex", alignItems: "center", gap: 0.75, mb: 0.5, flexWrap: "wrap" }}>
        <AutoAwesomeRounded sx={{ fontSize: 16, color: AI_ACCENT }} aria-hidden />
        <Typography variant="body2" sx={{ fontWeight: 700 }}>{t("Dirección normalizada por IA")}</Typography>
        {result.usedNormalized && (
          <Chip size="small" color="success" variant="outlined" sx={{ height: 20 }}
            label={t("Encontrada gracias a la normalización")} />
        )}
      </Box>
      <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
        {t("Antes")}: {normalization.original}
      </Typography>
      <Typography variant="body2">
        {t("Después")}: <strong>{normalization.normalizedLine}</strong>
      </Typography>
      {normalization.reference && (
        <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
          {t("Referencia")}: {normalization.reference}
        </Typography>
      )}
      {onUse && (
        <Button size="small" sx={{ mt: 0.5, color: AI_ACCENT }} onClick={() => onUse(normalization)}>
          {t("Usar dirección normalizada")}
        </Button>
      )}
      <AiDisclaimer model={normalization.aiModel} cached={normalization.aiCached}
        text={t("Generado por IA · verifique antes de guardar")} />
    </Box>
  );
}
