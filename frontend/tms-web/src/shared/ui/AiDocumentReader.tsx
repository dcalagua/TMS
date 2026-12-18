import { useMutation } from "@tanstack/react-query";
import { useRef, useState, type ChangeEvent } from "react";
import {
  Alert, Box, Button, Chip, Table, TableBody, TableCell, TableHead, TableRow, Tooltip, Typography,
} from "@mui/material";
import { AutoAwesomeRounded, CheckRounded, DocumentScannerRounded } from "@mui/icons-material";
import type { ApiError } from "../api/httpClient";
import { describeApiError } from "../api/problemMessages";
import {
  extractDocument, type DocumentExtractionContext, type DocumentExtractionView, type ReadableDocumentType,
} from "../api/intelligenceApi";
import { downscalePhoto } from "../../lib/images";
import { t } from "../../lib/i18n";
import { formatMoney } from "../../lib/locale";
import { AI_ACCENT, AiDisclaimer, AiInsightCard, aiAlpha } from "./AiInsightCard";
import { FormDrawer } from "./components";
import {
  DOCUMENT_TYPE_LABEL, confidenceLevel, crossCheckMessage, crossCheckSeverity, displayValue,
  extractionStatusMessage, fieldLabel, problemCount, sortCrossChecks,
} from "./aiDocuments";
import { useAiAssist } from "./useAiAssist";
import { WidgetBoundary } from "../errors/WidgetBoundary";
import type { ComponentProps } from "react";

/** El límite del servidor (DocumentFile.MAX_BYTES). */
export const MAX_DOCUMENT_BYTES = 10 * 1024 * 1024;
/** Una foto se reduce en el navegador a esto: legible para el modelo y ligera por datos móviles. */
const DOCUMENT_PHOTO_EDGE = 2400;
const ACCEPT = "image/jpeg,image/png,image/webp,image/gif,application/pdf";
const DISCLAIMER = "Generado por IA · verifique antes de guardar";

export interface AiDocumentReaderProps {
  companyId: string;
  documentType: ReadableDocumentType;
  /** Con qué se compara lo leído (viaje, pedido, entrega, transportista). Nunca se envía al modelo. */
  context?: DocumentExtractionContext;
  /**
   * «Usar estos datos»: recibe la lectura y llena el formulario de quien llama. Sin él, el panel
   * solo verifica (la guía de remisión, que TMS recibe del ERP y no registra a mano).
   */
  onApply?: (view: DocumentExtractionView) => void;
  applyLabel?: string;
  buttonLabel?: string;
}

/**
 * IA-2 (ADR-035, adenda): «Leer con IA». Elige o fotografía un documento, lo envía al servidor y
 * abre un panel lateral con lo leído, la confianza de cada valor y los cruces con TMS - decididos
 * por reglas en el servidor, no por el modelo.
 *
 * Nunca guarda nada: «Usar estos datos» solo llena el formulario abierto, y es su «Guardar» - con
 * los permisos de quien lo pulsa - lo que registra. Sin `AI_COPILOT_VIEW` no se pinta; con la IA
 * apagada se ve deshabilitado con el motivo.
 */
function AiDocumentReaderView({
  companyId, documentType, context, onApply, applyLabel, buttonLabel,
}: AiDocumentReaderProps) {
  const ai = useAiAssist();
  const input = useRef<HTMLInputElement>(null);
  const [open, setOpen] = useState(false);
  const [fileError, setFileError] = useState<string | null>(null);
  const mutation = useMutation({
    mutationFn: (file: File) => extractDocument(companyId, documentType, file, context ?? {}),
  });

  if (!ai.visible) return null;

  async function onFile(event: ChangeEvent<HTMLInputElement>) {
    const chosen = event.target.files?.[0];
    event.target.value = "";
    if (!chosen) return;
    setOpen(true);
    setFileError(null);
    mutation.reset();
    const file = chosen.type.startsWith("image/") ? await downscalePhoto(chosen, DOCUMENT_PHOTO_EDGE) : chosen;
    if (file.size > MAX_DOCUMENT_BYTES) {
      setFileError(t("El archivo supera 10 MB. Envíe una foto o un PDF más liviano."));
      return;
    }
    mutation.mutate(file);
  }

  const button = (
    <Button
      size="small" variant="outlined" startIcon={<AutoAwesomeRounded />}
      onClick={() => input.current?.click()} disabled={!ai.enabled}
      sx={{ color: AI_ACCENT, borderColor: aiAlpha(0.4), "&:hover": { borderColor: AI_ACCENT } }}
    >
      {buttonLabel ?? t("Leer con IA")}
    </Button>
  );

  const view = mutation.data;
  const error = mutation.error as ApiError | null;
  return (
    <>
      <input ref={input} type="file" accept={ACCEPT} hidden data-testid="ai-document-input"
        onChange={(event) => void onFile(event)} />
      {ai.enabled ? button : (
        <Tooltip title={ai.reason ?? ""}><span>{button}</span></Tooltip>
      )}
      {open && (
        <FormDrawer
          open
          size="md"
          icon={<DocumentScannerRounded />}
          title={t("Lectura con IA · {{type}}", { type: t(DOCUMENT_TYPE_LABEL[documentType]) })}
          subtitle={t("La IA propone los datos; usted los revisa. Nada se guarda desde aquí.")}
          onClose={() => setOpen(false)}
          closeOnBackdrop={!mutation.isPending}
          footer={
            <>
              <Button color="inherit" sx={{ color: "text.secondary" }} onClick={() => setOpen(false)}>
                {onApply ? t("Cancelar") : t("Cerrar")}
              </Button>
              <Button onClick={() => input.current?.click()} disabled={mutation.isPending}>
                {t("Leer otro documento")}
              </Button>
              {onApply && (
                <Button
                  variant="contained" startIcon={<CheckRounded />}
                  disabled={!view || view.aiStatus !== "GENERATED" || Object.keys(view.fields).length === 0}
                  onClick={() => { if (view) { onApply(view); setOpen(false); } }}
                >
                  {applyLabel ?? t("Usar estos datos")}
                </Button>
              )}
            </>
          }
        >
          <ExtractionPanel
            loading={mutation.isPending}
            view={view}
            errorMessage={fileError ?? (error
              ? error.status === 429
                ? t("Se agotó el cupo diario de IA de la empresa; se renueva a las 00:00 UTC.")
                : describeApiError(error)
              : null)}
          />
        </FormDrawer>
      )}
    </>
  );
}

/** El cuerpo del panel: estado, cruces, campos, líneas y observaciones. Exportado para probarlo. */
export function ExtractionPanel({ loading, view, errorMessage }: {
  loading: boolean;
  view: DocumentExtractionView | undefined;
  errorMessage: string | null;
}) {
  const status = view ? extractionStatusMessage(view.aiStatus) : null;
  const checks = view ? sortCrossChecks(view.crossChecks) : [];
  const problems = view ? problemCount(view) : 0;
  const fieldNames = view ? Object.keys(view.fields) : [];
  const warnedFields = new Set((view?.warnings ?? []).map((warning) => warning.field).filter(Boolean));

  return (
    <Box sx={{ display: "grid", gap: 2 }}>
      <AiInsightCard
        title={t("Datos leídos del documento")}
        loading={loading}
        statusMessage={status}
      >
        {loading && (
          <Typography variant="body2" color="text.secondary">{t("Leyendo el documento...")}</Typography>
        )}
        {errorMessage && <Alert severity="warning">{errorMessage}</Alert>}
        {view?.warnings.some((warning) => warning.code === "NOT_EXPECTED_DOCUMENT") && (
          <Alert severity="warning">{t("No parece el documento esperado. Revise que subió el archivo correcto.")}</Alert>
        )}
        {view && view.aiStatus === "GENERATED" && fieldNames.length > 0 && (
          <Box>
            <Table size="small" aria-label={t("Datos leídos del documento")}>
              <TableHead>
                <TableRow>
                  <TableCell>{t("Campo")}</TableCell>
                  <TableCell>{t("Valor leído")}</TableCell>
                  <TableCell align="right">{t("Confianza")}</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {fieldNames.map((name) => {
                  const field = view.fields[name];
                  return (
                    <TableRow key={name}>
                      <TableCell sx={{ color: "text.secondary", whiteSpace: "nowrap" }}>{fieldLabel(name)}</TableCell>
                      <TableCell sx={{ fontWeight: 600, wordBreak: "break-word" }}>{displayValue(field.value)}</TableCell>
                      <TableCell align="right">
                        <ConfidenceChip confidence={field.confidence} flagged={warnedFields.has(name)} />
                      </TableCell>
                    </TableRow>
                  );
                })}
              </TableBody>
            </Table>
            {view.lines.length > 0 && (
              <Box sx={{ mt: 1.5 }}>
                <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 700 }}>
                  {t("Líneas leídas")}
                </Typography>
                <Table size="small">
                  <TableBody>
                    {view.lines.map((line, index) => (
                      <TableRow key={index}>
                        <TableCell>{line.description ?? "-"}</TableCell>
                        <TableCell>{line.shipmentNumber ?? line.shipmentReference ?? ""}</TableCell>
                        <TableCell align="right" sx={{ fontVariantNumeric: "tabular-nums" }}>
                          {line.lineAmount === null ? "-" : formatMoney(line.lineAmount, view.fields.currency?.value)}
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Box>
            )}
            {view.notes.length > 0 && (
              <Box sx={{ mt: 1.5, p: 1.25, borderRadius: 1, bgcolor: aiAlpha(0.06), borderLeft: "3px solid", borderLeftColor: AI_ACCENT }}>
                <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 700 }}>
                  {t("Observaciones de la IA")}
                </Typography>
                {view.notes.map((note) => <Typography key={note} variant="body2">{note}</Typography>)}
              </Box>
            )}
            <AiDisclaimer model={view.aiModel} cached={view.aiCached} text={t(DISCLAIMER)} />
          </Box>
        )}
      </AiInsightCard>

      {checks.length > 0 && (
        <Box sx={{ display: "grid", gap: 0.75 }} aria-label={t("Verificaciones")}>
          <Typography variant="subtitle2" sx={{ fontWeight: 700 }}>
            {problems > 0
              ? t("Verificaciones con TMS · {{count}} por revisar", { count: problems })
              : t("Verificaciones con TMS")}
          </Typography>
          {checks.map((check, index) => (
            <Alert key={`${check.code}-${check.field}-${index}`} severity={crossCheckSeverity(check.status)}
              variant="outlined" sx={{ py: 0 }}>
              {crossCheckMessage(check)}
            </Alert>
          ))}
          <Typography variant="caption" color="text.secondary">
            {t("Las verificaciones las hace TMS con reglas y con sus propios datos, no la IA.")}
          </Typography>
        </Box>
      )}
    </Box>
  );
}

function ConfidenceChip({ confidence, flagged }: { confidence: number; flagged: boolean }) {
  const level = flagged ? "low" : confidenceLevel(confidence);
  const percent = Math.round(confidence * 100);
  const label = level === "low" ? t("Revisar · {{value}} %", { value: percent }) : `${percent} %`;
  return (
    <Chip
      size="small" variant="outlined" label={label}
      color={level === "high" ? "success" : level === "medium" ? "default" : "warning"}
      sx={{ height: 20, fontVariantNumeric: "tabular-nums" }}
    />
  );
}

/** Protegido por su propio límite: si falla, falla en su recuadro y no tumba la pantalla. */
export function AiDocumentReader(props: ComponentProps<typeof AiDocumentReaderView>) {
  return <WidgetBoundary label="el lector de documentos con IA"><AiDocumentReaderView {...props} /></WidgetBoundary>;
}
