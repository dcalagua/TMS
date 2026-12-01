import { useMemo, useRef, useState, type ChangeEvent, type DragEvent } from "react";
import { useNavigate } from "react-router-dom";
import {
  Accordion, AccordionDetails, AccordionSummary, Alert, Box, Button, Checkbox, Chip, CircularProgress,
  FormControlLabel, IconButton, LinearProgress, MenuItem, Paper, Stack, Step, StepLabel, Stepper, Switch, Table,
  TableBody, TableCell, TableContainer, TableHead, TablePagination, TableRow, TextField, ToggleButton,
  ToggleButtonGroup, Tooltip, Typography,
} from "@mui/material";
import {
  AutoAwesomeRounded, CheckCircleRounded, DownloadRounded, EditRounded, ErrorOutlineRounded, ExpandMoreRounded,
  RefreshRounded, TravelExploreRounded, UploadFileRounded, VisibilityOffRounded, WarningAmberRounded,
} from "@mui/icons-material";
import type { ApiError } from "../../../shared/api/httpClient";
import { describeApiError } from "../../../shared/api/problemMessages";
import {
  COMMIT_BATCH_MAX, analyzeImport, commitImportBatch, validateImportRows,
  type ColumnMapping, type CommitRowResult, type ImportPreset, type ImportTransform, type PreviewRow, type RowStatus,
  type SmartImportAnalysis, type SmartImportTarget, type TargetField,
} from "../../../shared/api/smartImportApi";
import { useCompany } from "../../../shared/company/CompanyContext";
import { FormDrawer, OptionCard } from "../../../shared/ui/components";
import { AI_ACCENT } from "../../../shared/ui/AiInsightCard";
import { confirmDialog, notifySuccess } from "../../../lib/ui";
import { enumLabel } from "../../../lib/enums";
import { t } from "../../../lib/i18n";
import { XLSX_MIME, buildXlsx, excelFileName } from "../../../lib/xlsx";
import { GeocodeMissingDrawer } from "../GeocodeMissingDrawer";
import {
  CONFIDENCE_COLOR, CONFIDENCE_LABEL, SOURCE_LABEL, STATUS_COLOR, STATUS_LABEL, TARGETS, TRANSFORM_LABELS,
  aiStatusMessage, canSelect, chunk, fieldLabel, issueMessage, mappingIssueMessage, mappingKey, previewColumns,
  selectableByDefault, targetOption, transformsFor, updateMapping,
} from "./smartImportModel";

/** Filas por lote de confirmación: progreso visible sin pedir cientos de llamadas. */
const IMPORT_BATCH_SIZE = Math.min(100, COMMIT_BATCH_MAX);
const MAX_BYTES = 5 * 1024 * 1024;
const PAGE_SIZE = 50;
const STEPS = ["Subir archivo", "Mapeo sugerido", "Vista previa", "Importar"];
const ENUM_GROUP: Record<string, "locationType" | "locationRole" | "vehicleAvailability" | "orderPriority"> = {
  type: "locationType", roles: "locationRole", availabilityStatus: "vehicleAvailability", priority: "orderPriority",
};

type Filter = "ALL" | RowStatus;

interface ImportTotals {
  created: number;
  skipped: number;
  failed: number;
  withoutCoordinates: number;
  rows: CommitRowResult[];
}

interface SmartImportWizardProps {
  companyId: string;
  initialTarget?: SmartImportTarget;
  onClose: () => void;
  /** Tras crear al menos un registro, para refrescar la lista de detrás. */
  onImported?: (target: SmartImportTarget) => void;
}

/**
 * «Importación inteligente»: los maestros de un cliente que viene de Drivin (o de cualquier otro
 * sistema) en una tarde. Cuatro pasos en un panel lateral: subir el archivo, revisar el mapeo que
 * propone la IA (o el preset, si la IA está apagada), ver cada fila con sus problemas y corregirla
 * ahí mismo, e importar por lotes con progreso.
 *
 * La IA solo ve encabezados y ejemplos enmascarados; quien decide es el backend (valida el mapeo y
 * cada fila con las reglas del maestro) y quien confirma es la persona. Cada registro se crea con el
 * servicio de siempre de su módulo: las mismas reglas, auditoría y permisos que uno hecho a mano.
 */
export function SmartImportWizard({ companyId, initialTarget = "CUSTOMERS", onClose, onImported }: SmartImportWizardProps) {
  const { hasPermission } = useCompany();
  const navigate = useNavigate();
  const canUseAi = hasPermission("intelligence.copilot:read");
  const [step, setStep] = useState(0);
  const [target, setTarget] = useState<SmartImportTarget>(
    hasPermission(targetOption(initialTarget).permission) ? initialTarget
      : (TARGETS.find((option) => hasPermission(option.permission))?.value ?? initialTarget));
  const [preset, setPreset] = useState<ImportPreset>("DRIVIN");
  const [useAi, setUseAi] = useState(canUseAi);
  const [file, setFile] = useState<File | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [analysis, setAnalysis] = useState<SmartImportAnalysis | null>(null);
  const [mapping, setMapping] = useState<ColumnMapping[]>([]);
  const [rows, setRows] = useState<PreviewRow[]>([]);
  const [selected, setSelected] = useState<Set<number>>(new Set());
  const [filter, setFilter] = useState<Filter>("ALL");
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<number | null>(null);
  const [geocodeAfter, setGeocodeAfter] = useState(true);
  const [progress, setProgress] = useState<{ done: number; total: number } | null>(null);
  const [totals, setTotals] = useState<ImportTotals | null>(null);
  const [showGeocode, setShowGeocode] = useState(false);
  const fileInput = useRef<HTMLInputElement>(null);

  const option = targetOption(target);
  const fields = analysis?.fields ?? [];
  const missingRequired = fields.filter((field) => field.required && !field.generated
    && !mapping.some((line) => line.field === field.key && (line.column !== null || (line.constant ?? "") !== "")));

  function acceptAnalysis(next: SmartImportAnalysis) {
    setAnalysis(next);
    setMapping(next.mapping);
    setRows(next.rows);
    setSelected(new Set(next.rows.filter(selectableByDefault).map((row) => row.rowNumber)));
    setFilter("ALL");
    setPage(0);
    setEditing(null);
    setGeocodeAfter(Boolean(next.geocoding?.available && next.geocoding.toGeocode > 0));
  }

  function pickFile(candidate: File | undefined | null) {
    setError(null);
    if (!candidate) return;
    const lower = candidate.name.toLowerCase();
    if (!lower.endsWith(".xlsx") && !lower.endsWith(".csv")) {
      setError(t("Solo se pueden importar archivos .xlsx o .csv."));
      return;
    }
    if (candidate.size > MAX_BYTES) {
      setError(t("El archivo pesa más de 5 MB. Divídalo e impórtelo por partes."));
      return;
    }
    setFile(candidate);
  }

  async function analyze() {
    if (!file || busy) return;
    setBusy(true);
    setError(null);
    try {
      acceptAnalysis(await analyzeImport(companyId, file, { target, preset, useAi: useAi && canUseAi }));
      setStep(1);
    } catch (failure) {
      setError(describeApiError(failure as ApiError));
    } finally {
      setBusy(false);
    }
  }

  /** Paso 2 -> 3: si la persona tocó el mapeo, el backend vuelve a leer todas las filas con él. */
  async function toPreview() {
    if (!file || !analysis || busy) return;
    if (mappingKey(mapping) === mappingKey(analysis.mapping)) {
      setStep(2);
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const next = await analyzeImport(companyId, file, { target, preset, useAi: false, mapping });
      acceptAnalysis({ ...next, mappingSource: "MANUAL", aiStatus: analysis.aiStatus, aiNotes: analysis.aiNotes });
      setStep(2);
    } catch (failure) {
      setError(describeApiError(failure as ApiError));
    } finally {
      setBusy(false);
    }
  }

  async function revalidate(row: PreviewRow) {
    if (!analysis) return;
    setBusy(true);
    try {
      const [checked] = await validateImportRows(companyId, {
        target, fileHash: analysis.fileHash, preset, rows: [{ rowNumber: row.rowNumber, values: row.values }],
      });
      if (checked) {
        setRows((current) => current.map((item) => (item.rowNumber === checked.rowNumber ? checked : item)));
        setSelected((current) => {
          const next = new Set(current);
          if (selectableByDefault(checked)) next.add(checked.rowNumber); else next.delete(checked.rowNumber);
          return next;
        });
        if (checked.status !== "ERROR") setEditing(null);
      }
    } catch (failure) {
      setError(describeApiError(failure as ApiError));
    } finally {
      setBusy(false);
    }
  }

  function editValue(rowNumber: number, key: string, value: string) {
    setRows((current) => current.map((row) => (row.rowNumber !== rowNumber ? row
      : { ...row, values: { ...row.values, [key]: value } })));
  }

  const chosen = rows.filter((row) => selected.has(row.rowNumber) && canSelect(row));

  async function runImport() {
    if (!analysis || chosen.length === 0) return;
    const confirmed = await confirmDialog({
      title: t("¿Importar {{n}} {{what}}?", { n: chosen.length, what: chosen.length === 1 ? t(option.one) : t(option.many) }),
      text: t("Cada registro se crea con las mismas reglas, auditoría y permisos que uno hecho a mano. Lo que ya exista se omite; volver a importar el mismo archivo no duplica nada."),
      confirmLabel: t("Importar"),
    });
    if (!confirmed) return;
    setStep(3);
    setError(null);
    const batches = chunk(chosen, IMPORT_BATCH_SIZE);
    const sum: ImportTotals = { created: 0, skipped: 0, failed: 0, withoutCoordinates: 0, rows: [] };
    setProgress({ done: 0, total: chosen.length });
    for (const batch of batches) {
      try {
        const report = await commitImportBatch(companyId, {
          target, fileHash: analysis.fileHash, preset,
          rows: batch.map((row) => ({ rowNumber: row.rowNumber, values: row.values })),
        });
        sum.created += report.created;
        sum.skipped += report.skipped;
        sum.failed += report.failed;
        sum.withoutCoordinates += report.withoutCoordinates;
        sum.rows.push(...report.rows);
      } catch (failure) {
        const message = describeApiError(failure as ApiError);
        sum.failed += batch.length;
        sum.rows.push(...batch.map((row) => ({
          rowNumber: row.rowNumber, outcome: "FAILED" as const, code: row.values.code ?? null, id: null, reference: null,
          issues: [{ field: null, severity: "ERROR" as const, code: "NOT_SAVED", message }],
        })));
      }
      setProgress((current) => current && { ...current, done: Math.min(current.total, current.done + batch.length) });
    }
    setTotals({ ...sum });
    setProgress(null);
    if (sum.created > 0) {
      notifySuccess(t("Importación terminada"), t("{{n}} creados", { n: sum.created }));
      onImported?.(target);
      if (target === "CUSTOMERS" || target === "LOCATIONS") {
        if (geocodeAfter && sum.withoutCoordinates > 0 && analysis.geocoding?.available) setShowGeocode(true);
      }
    }
  }

  function downloadErrors() {
    if (!totals) return;
    const failed = totals.rows.filter((row) => row.outcome === "FAILED");
    const byNumber = new Map(rows.map((row) => [row.rowNumber, row]));
    const columns = previewColumns(target);
    const sheet: (string | number | null)[][] = [
      [t("Fila"), ...columns.map((key) => fieldLabel(key, target)), t("Problema")],
      ...failed.map((result) => [
        result.rowNumber,
        ...columns.map((key) => byNumber.get(result.rowNumber)?.values[key] ?? null),
        result.issues.map((issue) => issueMessage(issue, target)).join(" · "),
      ]),
    ];
    const blob = new Blob([buildXlsx(sheet, t("Errores")) as BlobPart], { type: XLSX_MIME });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = excelFileName(`importacion-${target.toLowerCase()}-errores`);
    link.click();
    URL.revokeObjectURL(url);
  }

  const dirty = step > 0 && step < 3 && !busy;

  const footer = (() => {
    switch (step) {
      case 0: return (
        <>
          <Button onClick={onClose}>{t("Cancelar")}</Button>
          <Button variant="contained" onClick={() => void analyze()} disabled={!file || busy || !hasPermission(option.permission)}
            startIcon={busy ? <CircularProgress size={18} color="inherit" /> : (useAi && canUseAi ? <AutoAwesomeRounded /> : <UploadFileRounded />)}
            sx={useAi && canUseAi ? { bgcolor: AI_ACCENT, "&:hover": { bgcolor: AI_ACCENT, filter: "brightness(0.92)" } } : undefined}>
            {busy ? t("Analizando...") : t("Analizar archivo")}
          </Button>
        </>
      );
      case 1: return (
        <>
          <Button onClick={() => setStep(0)} disabled={busy}>{t("Atrás")}</Button>
          <Button variant="contained" onClick={() => void toPreview()} disabled={busy || missingRequired.length > 0}
            startIcon={busy ? <CircularProgress size={18} color="inherit" /> : undefined}>
            {t("Ver vista previa")}
          </Button>
        </>
      );
      case 2: return (
        <>
          <Button onClick={() => setStep(1)} disabled={busy}>{t("Atrás")}</Button>
          <Button variant="contained" onClick={() => void runImport()} disabled={busy || chosen.length === 0}
            startIcon={<CheckCircleRounded />}>
            {t("Importar {{n}} {{what}}", { n: chosen.length, what: chosen.length === 1 ? t(option.one) : t(option.many) })}
          </Button>
        </>
      );
      default: return (
        <Button variant="contained" onClick={onClose} disabled={progress !== null}>{t("Cerrar")}</Button>
      );
    }
  })();

  return (
    <>
      <FormDrawer
        open
        size="xl"
        icon={<AutoAwesomeRounded sx={{ color: AI_ACCENT }} />}
        title={t("Importación inteligente")}
        subtitle={t("Traiga sus maestros desde Drivin u otro sistema: la IA propone, usted revisa y confirma.")}
        onClose={onClose}
        dirty={dirty}
        footerStart={step === 2 ? (
          <Typography variant="body2" color="text.secondary">
            {t("{{n}} de {{total}} filas seleccionadas", { n: chosen.length, total: rows.length })}
          </Typography>
        ) : undefined}
        footer={footer}
      >
        <Stepper activeStep={step} alternativeLabel sx={{ mb: 3 }}>
          {STEPS.map((label) => <Step key={label}><StepLabel>{t(label)}</StepLabel></Step>)}
        </Stepper>
        {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}

        {step === 0 && (
          <Stack spacing={2.5}>
            <Box>
              <Typography variant="subtitle2" sx={{ mb: 1 }}>{t("¿Qué va a importar?")}</Typography>
              <Box sx={{ display: "grid", gap: 1, gridTemplateColumns: { xs: "1fr", sm: "1fr 1fr" } }}>
                {TARGETS.map((candidate) => (
                  <OptionCard key={candidate.value} selected={target === candidate.value}
                    onSelect={() => setTarget(candidate.value)} title={t(candidate.label)}
                    description={hasPermission(candidate.permission) ? t(candidate.description)
                      : t("Necesita el permiso para gestionar este maestro.")}
                    disabled={!hasPermission(candidate.permission)} />
                ))}
              </Box>
            </Box>
            <Box>
              <Typography variant="subtitle2" sx={{ mb: 1 }}>{t("¿De dónde viene el archivo?")}</Typography>
              <ToggleButtonGroup exclusive size="small" value={preset}
                onChange={(_event, value: ImportPreset | null) => value && setPreset(value)}>
                <ToggleButton value="DRIVIN">{t("Exportación de Drivin")}</ToggleButton>
                <ToggleButton value="AUTO">{t("Otro sistema o Excel")}</ToggleButton>
              </ToggleButtonGroup>
              <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 0.75 }}>
                {t("El preset reconoce encabezados habituales («Código cliente», «Comuna», «Ventana», «Patente», «Capacidad kg»...). Funciona sin IA.")}
              </Typography>
            </Box>
            <Paper variant="outlined" sx={{ p: 1.5, borderColor: useAi && canUseAi ? AI_ACCENT : undefined }}>
              <FormControlLabel
                control={<Switch checked={useAi && canUseAi} onChange={(event) => setUseAi(event.target.checked)} disabled={!canUseAi} />}
                label={<Typography sx={{ fontWeight: 600 }}>{t("Proponer el mapeo con IA")}</Typography>}
              />
              <Stack direction="row" spacing={1} sx={{ mt: 0.5, alignItems: "flex-start" }}>
                <VisibilityOffRounded fontSize="small" color="action" />
                <Typography variant="body2" color="text.secondary">
                  {canUseAi
                    ? t("La IA solo ve los encabezados y hasta 5 ejemplos por columna, enmascarados: sin nombres, teléfonos, correos, documentos ni direcciones. Usted revisa cada propuesta.")
                    : t("Su usuario no tiene la asistencia IA: el mapeo lo propondrá el preset y usted podrá ajustarlo.")}
                </Typography>
              </Stack>
            </Paper>
            <Paper
              variant="outlined"
              onDragOver={(event: DragEvent) => event.preventDefault()}
              onDrop={(event: DragEvent) => { event.preventDefault(); pickFile(event.dataTransfer.files?.[0]); }}
              sx={{ p: 3, textAlign: "center", borderStyle: "dashed", borderWidth: 2, cursor: "pointer" }}
              onClick={() => fileInput.current?.click()}
            >
              <UploadFileRounded color="action" sx={{ fontSize: 40 }} />
              <Typography sx={{ fontWeight: 600, mt: 1 }}>
                {file ? file.name : t("Arrastre aquí su archivo .xlsx o .csv, o haga clic para elegirlo")}
              </Typography>
              <Typography variant="caption" color="text.secondary">
                {file ? t("{{kb}} KB · haga clic para cambiarlo", { kb: Math.max(1, Math.round(file.size / 1024)) })
                  : t("Hasta 5 MB y 5.000 filas. La primera fila debe ser la de encabezados.")}
              </Typography>
              <input ref={fileInput} hidden type="file" accept=".xlsx,.csv" data-testid="smart-import-file"
                onChange={(event: ChangeEvent<HTMLInputElement>) => { pickFile(event.target.files?.[0]); event.target.value = ""; }} />
            </Paper>
          </Stack>
        )}

        {step === 1 && analysis && (
          <MappingStep analysis={analysis} mapping={mapping} target={target} missingRequired={missingRequired}
            onChange={(field, change) => setMapping((current) => updateMapping(current, field, change))} />
        )}

        {step === 2 && analysis && (
          <PreviewStep
            analysis={analysis} rows={rows} target={target} filter={filter} page={page} selected={selected}
            editing={editing} busy={busy} geocodeAfter={geocodeAfter}
            onFilter={(next) => { setFilter(next); setPage(0); }} onPage={setPage}
            onToggle={(rowNumber, on) => setSelected((current) => {
              const next = new Set(current);
              if (on) next.add(rowNumber); else next.delete(rowNumber);
              return next;
            })}
            onToggleAll={(rowNumbers, on) => setSelected((current) => {
              const next = new Set(current);
              rowNumbers.forEach((rowNumber) => (on ? next.add(rowNumber) : next.delete(rowNumber)));
              return next;
            })}
            onEdit={setEditing} onEditValue={editValue} onRevalidate={(row) => void revalidate(row)}
            onGeocodeAfter={setGeocodeAfter}
          />
        )}

        {step === 3 && (
          <ResultStep target={target} progress={progress} totals={totals}
            canGeocode={Boolean(analysis?.geocoding?.available)} onGeocode={() => setShowGeocode(true)}
            onDownloadErrors={downloadErrors} />
        )}
      </FormDrawer>
      {showGeocode && (
        <GeocodeMissingDrawer companyId={companyId} onClose={() => setShowGeocode(false)}
          onChanged={() => onImported?.(target)} onOpenLocation={() => navigate("/masters/locations")} />
      )}
    </>
  );
}

/* ─────────────────────────────── paso 2: mapeo ─────────────────────────────── */

function MappingStep({ analysis, mapping, target, missingRequired, onChange }: {
  analysis: SmartImportAnalysis;
  mapping: ColumnMapping[];
  target: SmartImportTarget;
  missingRequired: TargetField[];
  onChange: (field: string, change: Partial<ColumnMapping>) => void;
}) {
  const byField = new Map(mapping.map((line) => [line.field, line]));
  const usedColumns = new Set(mapping.map((line) => line.column).filter((column): column is string => column !== null));
  const unused = analysis.headers.filter((header) => !usedColumns.has(header));
  const statusNote = aiStatusMessage(analysis.aiStatus);
  const shown = analysis.mappingIssues.filter((issue) => issue.severity !== "INFO" || issue.code !== "AI_LINE_DROPPED");
  const dropped = analysis.mappingIssues.filter((issue) => issue.code === "AI_LINE_DROPPED");

  return (
    <Stack spacing={2}>
      <Stack direction="row" spacing={1} useFlexGap sx={{ alignItems: "center", flexWrap: "wrap" }}>
        <Typography sx={{ fontWeight: 700 }}>{analysis.fileName}</Typography>
        <Chip size="small" label={t("{{n}} filas", { n: analysis.rowCount })} />
        <Chip size="small" label={t("{{n}} columnas", { n: analysis.headers.length })} />
        {analysis.mappingSource === "AI"
          ? <Chip size="small" icon={<AutoAwesomeRounded />} label={t("Mapeo propuesto por IA")}
              sx={{ bgcolor: AI_ACCENT, color: "#fff", "& .MuiChip-icon": { color: "#fff" } }} />
          : <Chip size="small" color="primary" variant="outlined"
              label={analysis.preset === "DRIVIN" ? t("Preset «Exportación de Drivin»") : t("Preset automático")} />}
      </Stack>
      {analysis.mappingSource === "AI" && (
        <Alert severity="info" icon={<AutoAwesomeRounded sx={{ color: AI_ACCENT }} />}>
          {t("Generado por IA · verifique antes de actuar. Cada línea muestra su confianza; cambie lo que no corresponda.")}
          {analysis.aiNotes.map((note) => <Box key={note} sx={{ mt: 0.5 }}>• {note}</Box>)}
        </Alert>
      )}
      {statusNote && analysis.mappingSource !== "AI" && <Alert severity="info">{statusNote}</Alert>}
      {missingRequired.length > 0 && (
        <Alert severity="error">
          {t("Faltan campos obligatorios: {{fields}}. Elija una columna o un valor fijo.",
            { fields: missingRequired.map((field) => fieldLabel(field.key, target)).join(", ") })}
        </Alert>
      )}
      {shown.filter((issue) => issue.code !== "REQUIRED_FIELD_UNMAPPED").map((issue, index) => (
        <Alert key={`${issue.code}-${index}`} severity={issue.severity === "ERROR" ? "error" : issue.severity === "WARNING" ? "warning" : "info"}>
          {mappingIssueMessage(issue, target)}
        </Alert>
      ))}
      {dropped.length > 0 && (
        <Typography variant="caption" color="text.secondary">
          {t("{{n}} propuesta(s) de la IA se descartaron por no ser válidas; el preset completó esos campos.", { n: dropped.length })}
        </Typography>
      )}

      <TableContainer component={Paper} variant="outlined">
        <Table size="small" aria-label={t("Mapeo de columnas")}>
          <TableHead>
            <TableRow>
              <TableCell>{t("Campo de TMS")}</TableCell>
              <TableCell>{t("Columna del archivo")}</TableCell>
              <TableCell>{t("Transformación")}</TableCell>
              <TableCell>{t("Valor fijo / si está vacío")}</TableCell>
              <TableCell>{t("Confianza")}</TableCell>
              <TableCell>{t("Ejemplo")}</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {analysis.fields.map((field) => {
              const line = byField.get(field.key);
              const transforms = transformsFor(field);
              const example = line?.column ? analysis.examples[line.column]?.[0] : undefined;
              return (
                <TableRow key={field.key} data-testid={`mapping-${field.key}`}>
                  <TableCell sx={{ minWidth: 170 }}>
                    <Typography variant="body2" sx={{ fontWeight: 600 }}>
                      {fieldLabel(field.key, target)}{field.required && !field.generated ? " *" : ""}
                    </Typography>
                    {field.generated && (
                      <Typography variant="caption" color="text.secondary">{t("Si falta, TMS lo genera")}</Typography>
                    )}
                  </TableCell>
                  <TableCell sx={{ minWidth: 180 }}>
                    <TextField select size="small" fullWidth value={line?.column ?? ""}
                      slotProps={{ htmlInput: { "aria-label": t("Columna para {{field}}", { field: fieldLabel(field.key, target) }) } }}
                      onChange={(event) => onChange(field.key, { column: event.target.value === "" ? null : event.target.value })}>
                      <MenuItem value=""><em>{t("— Sin asignar —")}</em></MenuItem>
                      {analysis.headers.map((header) => <MenuItem key={header} value={header}>{header}</MenuItem>)}
                    </TextField>
                  </TableCell>
                  <TableCell sx={{ minWidth: 170 }}>
                    <TextField select size="small" fullWidth value={line?.transform ?? "NONE"} disabled={!line?.column}
                      slotProps={{ htmlInput: { "aria-label": t("Transformación para {{field}}", { field: fieldLabel(field.key, target) }) } }}
                      onChange={(event) => onChange(field.key, { transform: event.target.value as ImportTransform })}>
                      {transforms.map((transform) => (
                        <MenuItem key={transform} value={transform}>{t(TRANSFORM_LABELS[transform])}</MenuItem>
                      ))}
                    </TextField>
                  </TableCell>
                  <TableCell sx={{ minWidth: 150 }}>
                    <ConstantInput field={field} value={line?.constant ?? ""} target={target}
                      onChange={(value) => onChange(field.key, { constant: value === "" ? null : value })} />
                  </TableCell>
                  <TableCell>
                    {line?.confidence && line.column ? (
                      <Tooltip title={line.reason ?? ""}>
                        <Chip size="small" variant="outlined" color={CONFIDENCE_COLOR[line.confidence]}
                          icon={line.source === "AI" ? <AutoAwesomeRounded /> : undefined}
                          label={`${t(SOURCE_LABEL[line.source])} · ${t(CONFIDENCE_LABEL[line.confidence])}`} />
                      </Tooltip>
                    ) : line?.source === "MANUAL" ? <Chip size="small" label={t("Manual")} /> : null}
                  </TableCell>
                  <TableCell sx={{ maxWidth: 180, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>
                    <Typography variant="caption" color="text.secondary" title={example}>{example ?? ""}</Typography>
                  </TableCell>
                </TableRow>
              );
            })}
          </TableBody>
        </Table>
      </TableContainer>

      {unused.length > 0 && (
        <Box>
          <Typography variant="caption" color="text.secondary">{t("Columnas del archivo que no se importan:")}</Typography>
          <Stack direction="row" spacing={0.75} useFlexGap sx={{ mt: 0.5, flexWrap: "wrap" }}>
            {unused.map((header) => <Chip key={header} size="small" variant="outlined" label={header} />)}
          </Stack>
        </Box>
      )}

      <Accordion disableGutters variant="outlined">
        <AccordionSummary expandIcon={<ExpandMoreRounded />}>
          <VisibilityOffRounded fontSize="small" sx={{ mr: 1 }} color="action" />
          <Typography variant="body2">{t("Lo que puede ver la IA de este archivo")}</Typography>
        </AccordionSummary>
        <AccordionDetails>
          <Typography variant="caption" color="text.secondary" sx={{ display: "block", mb: 1 }}>
            {t("Encabezados, la forma de cada columna y hasta 5 ejemplos enmascarados. Nada más sale de TMS.")}
          </Typography>
          <Table size="small">
            <TableBody>
              {analysis.columns.map((column) => (
                <TableRow key={column.column}>
                  <TableCell sx={{ fontWeight: 600 }}>{column.column}</TableCell>
                  <TableCell><Chip size="small" label={column.shape} /></TableCell>
                  <TableCell sx={{ fontFamily: "monospace", fontSize: 12 }}>{column.samples.join("  ·  ")}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </AccordionDetails>
      </Accordion>
    </Stack>
  );
}

function ConstantInput({ field, value, target, onChange }: {
  field: TargetField; value: string; target: SmartImportTarget; onChange: (value: string) => void;
}) {
  const label = t("Valor fijo para {{field}}", { field: fieldLabel(field.key, target) });
  if (field.kind === "ENUM" || field.kind === "ENUM_LIST") {
    const group = ENUM_GROUP[field.key];
    const options = field.kind === "ENUM_LIST" && field.allowedValues.length === 2
      ? [...field.allowedValues, field.allowedValues.join(",")] : field.allowedValues;
    return (
      <TextField select size="small" fullWidth value={value} slotProps={{ htmlInput: { "aria-label": label } }}
        onChange={(event) => onChange(event.target.value)}>
        <MenuItem value=""><em>{t("— Ninguno —")}</em></MenuItem>
        {options.map((option) => (
          <MenuItem key={option} value={option}>
            {option.split(",").map((part) => (group ? enumLabel(group, part) : part)).join(" + ")}
          </MenuItem>
        ))}
      </TextField>
    );
  }
  return (
    <TextField size="small" fullWidth value={value} placeholder={t("Opcional")} slotProps={{ htmlInput: { "aria-label": label } }}
      onChange={(event) => onChange(event.target.value)} />
  );
}

/* ─────────────────────────────── paso 3: vista previa ─────────────────────────────── */

function PreviewStep({
  analysis, rows, target, filter, page, selected, editing, busy, geocodeAfter,
  onFilter, onPage, onToggle, onToggleAll, onEdit, onEditValue, onRevalidate, onGeocodeAfter,
}: {
  analysis: SmartImportAnalysis;
  rows: PreviewRow[];
  target: SmartImportTarget;
  filter: Filter;
  page: number;
  selected: Set<number>;
  editing: number | null;
  busy: boolean;
  geocodeAfter: boolean;
  onFilter: (filter: Filter) => void;
  onPage: (page: number) => void;
  onToggle: (rowNumber: number, on: boolean) => void;
  onToggleAll: (rowNumbers: number[], on: boolean) => void;
  onEdit: (rowNumber: number | null) => void;
  onEditValue: (rowNumber: number, key: string, value: string) => void;
  onRevalidate: (row: PreviewRow) => void;
  onGeocodeAfter: (on: boolean) => void;
}) {
  const counts = useMemo(() => {
    const result: Record<Filter, number> = { ALL: rows.length, VALID: 0, WARNING: 0, ERROR: 0, DUPLICATE: 0 };
    rows.forEach((row) => { result[row.status] += 1; });
    return result;
  }, [rows]);
  const visible = filter === "ALL" ? rows : rows.filter((row) => row.status === filter);
  const pageRows = visible.slice(page * PAGE_SIZE, page * PAGE_SIZE + PAGE_SIZE);
  const selectableOnPage = pageRows.filter(canSelect).map((row) => row.rowNumber);
  const allOnPage = selectableOnPage.length > 0 && selectableOnPage.every((rowNumber) => selected.has(rowNumber));
  const columns = previewColumns(target);
  const geocoding = analysis.geocoding;
  const FILTERS: { value: Filter; label: string }[] = [
    { value: "ALL", label: "Todas" }, { value: "VALID", label: "Válidas" }, { value: "WARNING", label: "Advertencias" },
    { value: "ERROR", label: "Errores" }, { value: "DUPLICATE", label: "Duplicados" },
  ];

  return (
    <Stack spacing={2}>
      <ToggleButtonGroup exclusive size="small" value={filter} onChange={(_event, value: Filter | null) => value && onFilter(value)}
        aria-label={t("Filtrar filas")} sx={{ flexWrap: "wrap" }}>
        {FILTERS.map((item) => (
          <ToggleButton key={item.value} value={item.value}>{t(item.label)} ({counts[item.value]})</ToggleButton>
        ))}
      </ToggleButtonGroup>

      {geocoding && (
        <Alert severity={geocoding.toGeocode > 0 && !geocoding.available ? "warning" : "info"} icon={<TravelExploreRounded />}>
          {t("{{with}} con coordenadas · {{to}} sin coordenadas con dirección · {{none}} sin dirección.",
            { with: geocoding.withCoordinates, to: geocoding.toGeocode, none: geocoding.withoutAddress })}
          {" "}
          {geocoding.available
            ? t("Las que no traen coordenadas se pueden geocodificar al terminar (lo dudoso queda para revisar, con ayuda de la IA).")
            : t("No hay geocodificador configurado: podrá ubicarlas luego desde Ubicaciones.")}
          {geocoding.available && geocoding.toGeocode > 0 && (
            <Box>
              <FormControlLabel control={<Checkbox size="small" checked={geocodeAfter}
                onChange={(event) => onGeocodeAfter(event.target.checked)} />} label={t("Geocodificar después de importar")} />
            </Box>
          )}
        </Alert>
      )}
      {!analysis.duplicateCheckComplete && (
        <Alert severity="warning">{t("La empresa tiene muchos registros: la búsqueda de duplicados por nombre revisó solo una parte. Los duplicados por código sí se detectan siempre al importar.")}</Alert>
      )}

      <TableContainer component={Paper} variant="outlined">
        <Table size="small" aria-label={t("Vista previa de filas")}>
          <TableHead>
            <TableRow>
              <TableCell padding="checkbox">
                <Checkbox size="small" checked={allOnPage} disabled={selectableOnPage.length === 0}
                  slotProps={{ input: { "aria-label": t("Seleccionar las filas de esta página") } }}
                  onChange={(event) => onToggleAll(selectableOnPage, event.target.checked)} />
              </TableCell>
              <TableCell>{t("Fila")}</TableCell>
              <TableCell>{t("Estado")}</TableCell>
              {columns.map((key) => <TableCell key={key}>{fieldLabel(key, target)}</TableCell>)}
              <TableCell>{t("Observaciones")}</TableCell>
              <TableCell />
            </TableRow>
          </TableHead>
          <TableBody>
            {pageRows.map((row) => {
              const notes = row.issues.filter((issue) => issue.severity !== "INFO" || issue.code === "EXISTS" || issue.code === "AUTO_CODE");
              return [
                <TableRow key={row.rowNumber} hover data-testid={`preview-row-${row.rowNumber}`}>
                  <TableCell padding="checkbox">
                    <Checkbox size="small" checked={selected.has(row.rowNumber) && canSelect(row)} disabled={!canSelect(row)}
                      slotProps={{ input: { "aria-label": t("Importar la fila {{n}}", { n: row.rowNumber }) } }}
                      onChange={(event) => onToggle(row.rowNumber, event.target.checked)} />
                  </TableCell>
                  <TableCell>{row.rowNumber}</TableCell>
                  <TableCell>
                    <Chip size="small" color={STATUS_COLOR[row.status]} variant={row.status === "DUPLICATE" ? "outlined" : "filled"}
                      icon={row.status === "ERROR" ? <ErrorOutlineRounded /> : row.status === "WARNING" ? <WarningAmberRounded /> : undefined}
                      label={t(STATUS_LABEL[row.status])} />
                  </TableCell>
                  {columns.map((key) => (
                    <TableCell key={key} sx={{ maxWidth: 180, overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}>
                      {row.values[key] ?? ""}
                    </TableCell>
                  ))}
                  <TableCell sx={{ minWidth: 220 }}>
                    {notes.slice(0, 2).map((issue, index) => (
                      <Typography key={index} variant="caption" sx={{ display: "block" }}
                        color={issue.severity === "ERROR" ? "error" : issue.severity === "WARNING" ? "warning.main" : "text.secondary"}>
                        {issueMessage(issue, target)}
                      </Typography>
                    ))}
                    {notes.length > 2 && <Typography variant="caption" color="text.secondary">{t("+{{n}} más", { n: notes.length - 2 })}</Typography>}
                    {row.geocode?.plan === "WILL_GEOCODE" && (
                      <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                        {t("Se geocodificará: {{query}}", { query: row.geocode.query ?? "" })}
                      </Typography>
                    )}
                  </TableCell>
                  <TableCell padding="checkbox">
                    {row.status !== "DUPLICATE" && (
                      <IconButton size="small" aria-label={t("Corregir la fila {{n}}", { n: row.rowNumber })}
                        onClick={() => onEdit(editing === row.rowNumber ? null : row.rowNumber)}>
                        <EditRounded fontSize="small" />
                      </IconButton>
                    )}
                  </TableCell>
                </TableRow>,
                editing === row.rowNumber && (
                  <TableRow key={`${row.rowNumber}-edit`}>
                    <TableCell colSpan={columns.length + 5} sx={{ bgcolor: "action.hover" }}>
                      <Box sx={{ display: "grid", gap: 1.25, gridTemplateColumns: { xs: "1fr", sm: "repeat(3, minmax(0, 1fr))" } }}>
                        {analysis.fields.map((field) => (
                          <TextField key={field.key} size="small" label={fieldLabel(field.key, target)}
                            value={row.values[field.key] ?? ""}
                            error={row.issues.some((issue) => issue.field === field.key && issue.severity === "ERROR")}
                            onChange={(event) => onEditValue(row.rowNumber, field.key, event.target.value)} />
                        ))}
                      </Box>
                      <Stack direction="row" spacing={1} sx={{ mt: 1.5, justifyContent: "flex-end" }}>
                        <Button size="small" onClick={() => onEdit(null)}>{t("Cerrar")}</Button>
                        <Button size="small" variant="contained" startIcon={busy ? <CircularProgress size={14} color="inherit" /> : <RefreshRounded />}
                          disabled={busy} onClick={() => onRevalidate(row)}>
                          {t("Revalidar fila")}
                        </Button>
                      </Stack>
                    </TableCell>
                  </TableRow>
                ),
              ];
            })}
            {pageRows.length === 0 && (
              <TableRow><TableCell colSpan={columns.length + 5}>
                <Typography variant="body2" color="text.secondary">{t("No hay filas con este filtro.")}</Typography>
              </TableCell></TableRow>
            )}
          </TableBody>
        </Table>
      </TableContainer>
      {visible.length > PAGE_SIZE && (
        <TablePagination component="div" count={visible.length} page={page} rowsPerPage={PAGE_SIZE}
          rowsPerPageOptions={[PAGE_SIZE]} onPageChange={(_event, next) => onPage(next)} />
      )}
    </Stack>
  );
}

/* ─────────────────────────────── paso 4: importar ─────────────────────────────── */

function ResultStep({ target, progress, totals, canGeocode, onGeocode, onDownloadErrors }: {
  target: SmartImportTarget;
  progress: { done: number; total: number } | null;
  totals: ImportTotals | null;
  canGeocode: boolean;
  onGeocode: () => void;
  onDownloadErrors: () => void;
}) {
  if (progress) {
    return (
      <Box sx={{ py: 4 }} role="status">
        <Typography sx={{ fontWeight: 600, mb: 1 }}>
          {t("Importando {{done}} de {{total}}...", { done: progress.done, total: progress.total })}
        </Typography>
        <LinearProgress variant="determinate" value={progress.total === 0 ? 100 : (progress.done / progress.total) * 100} />
        <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 1 }}>
          {t("Por lotes de {{n}} filas. Si se corta, vuelva a importar el mismo archivo: lo ya creado se omite.", { n: IMPORT_BATCH_SIZE })}
        </Typography>
      </Box>
    );
  }
  if (!totals) return null;
  const failed = totals.rows.filter((row) => row.outcome === "FAILED");
  const stats: { label: string; value: number; color: string }[] = [
    { label: "Creados", value: totals.created, color: "success.main" },
    { label: "Ya existían (omitidos)", value: totals.skipped, color: "text.secondary" },
    { label: "Con error", value: totals.failed, color: "error.main" },
  ];
  return (
    <Stack spacing={2}>
      <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "1fr", sm: "repeat(3, 1fr)" } }}>
        {stats.map((stat) => (
          <Paper key={stat.label} variant="outlined" sx={{ p: 2 }}>
            <Typography variant="caption" color="text.secondary">{t(stat.label)}</Typography>
            <Typography sx={{ fontSize: 30, fontWeight: 800, color: stat.color }} data-testid={`result-${stat.label}`}>{stat.value}</Typography>
          </Paper>
        ))}
      </Box>
      {(target === "CUSTOMERS" || target === "LOCATIONS") && totals.withoutCoordinates > 0 && (
        <Alert severity="info" icon={<TravelExploreRounded />}
          action={canGeocode ? <Button size="small" onClick={onGeocode}>{t("Geocodificar ahora")}</Button> : undefined}>
          {t("{{n}} ubicaciones se crearon sin coordenadas.", { n: totals.withoutCoordinates })}{" "}
          {canGeocode ? t("Geocodifíquelas ahora o más tarde desde Ubicaciones.") : t("Ubíquelas desde Ubicaciones cuando haya un geocodificador.")}
        </Alert>
      )}
      {failed.length > 0 && (
        <>
          <Stack direction="row" sx={{ alignItems: "center", justifyContent: "space-between" }}>
            <Typography sx={{ fontWeight: 700 }}>{t("Filas no importadas")}</Typography>
            <Button size="small" startIcon={<DownloadRounded />} onClick={onDownloadErrors}>{t("Descargar errores (.xlsx)")}</Button>
          </Stack>
          <TableContainer component={Paper} variant="outlined" sx={{ maxHeight: 320 }}>
            <Table size="small" stickyHeader>
              <TableHead><TableRow><TableCell>{t("Fila")}</TableCell><TableCell>{t("Código")}</TableCell><TableCell>{t("Motivo")}</TableCell></TableRow></TableHead>
              <TableBody>
                {failed.map((row) => (
                  <TableRow key={row.rowNumber}>
                    <TableCell>{row.rowNumber}</TableCell>
                    <TableCell>{row.code ?? ""}</TableCell>
                    <TableCell>{row.issues.map((issue) => issueMessage(issue, target)).join(" · ")}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
        </>
      )}
      {totals.failed === 0 && (
        <Alert severity="success">{t("Todo lo seleccionado quedó en TMS.")}</Alert>
      )}
    </Stack>
  );
}
