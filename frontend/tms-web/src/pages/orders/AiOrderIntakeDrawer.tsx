import { useEffect, useMemo, useRef, useState, type ChangeEvent } from "react";
import {
  Alert, Autocomplete, Box, Button, Checkbox, Chip, CircularProgress, FormControlLabel, MenuItem, Paper, Stack,
  TextField, ToggleButton, ToggleButtonGroup, Typography,
} from "@mui/material";
import {
  AutoAwesomeRounded, CheckCircleRounded, ErrorOutlineRounded, UploadFileRounded, WarningAmberRounded,
} from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import {
  readOrdersFromFile, readOrdersFromText,
  type AiConfidence, type MasterMatch, type OrderIntakeSource, type OrderIntakeView,
} from "../../shared/api/intelligenceApi";
import { createOrder, ORDER_PRIORITIES, type OrderPriority } from "../../shared/api/ordersApi";
import { fetchDestinations } from "../../shared/api/destinationsApi";
import { fetchOrigins } from "../../shared/api/originsApi";
import { describeApiError } from "../../shared/api/problemMessages";
import { FormDrawer } from "../../shared/ui/components";
import { AI_ACCENT, AI_GRADIENT } from "../../shared/ui/AiInsightCard";
import { confirmDialog, notifySuccess } from "../../lib/ui";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtQuantity } from "../../lib/locale";
import {
  MATCH_TONE, draftProblems, issueMessage, matchLabel, toEditable, toOrderRequest,
  type EditableDraft, type EditableLine,
} from "./aiIntakeModel";

const SOURCES: { value: OrderIntakeSource; label: string }[] = [
  { value: "EMAIL", label: "Correo" },
  { value: "WHATSAPP", label: "WhatsApp" },
  { value: "SPREADSHEET", label: "Hoja de cálculo" },
  { value: "TEXT", label: "Texto" },
];

const ACCEPT = ".txt,.eml,.csv,.xlsx";
const MAX_TEXT = 30000;

/** Lo que se dice cuando la IA no leyó nada, según `aiStatus`. */
function statusMessage(status: OrderIntakeView["aiStatus"]): string {
  switch (status) {
    case "INSTALLATION_DISABLED":
    case "NOT_CONFIGURED":
      return t("La asistencia IA no está activada en esta instalación. Use «Importar» con la plantilla.");
    case "COMPANY_DISABLED":
      return t("La asistencia IA está desactivada para esta empresa (Configuración de la empresa).");
    case "BUDGET_EXHAUSTED":
      return t("Se agotó el cupo diario de IA de la empresa; se renueva a las 00:00 UTC.");
    case "REFUSED":
      return t("El modelo no quiso leer este texto.");
    default:
      return t("La IA no respondió a tiempo o con un formato válido. Pruebe de nuevo.");
  }
}

type CreateResult = { orderNumber: string } | { error: string };

interface AiOrderIntakeDrawerProps {
  companyId: string;
  onClose: () => void;
  /** Se llama tras crear al menos un pedido, para refrescar la lista. */
  onCreated: () => void;
}

/**
 * IA-4 «Crear pedidos con IA» (ADR-035): pegar un correo, un WhatsApp o filas de una hoja
 * desordenada —o subir el archivo—, revisar lo que leyó la IA y crear los pedidos.
 *
 * El modelo solo lee; los maestros (origen, destino, material) los resuelve el backend contra los
 * de la empresa y aquí se ve cómo: por código, por nombre, «varios posibles» con candidatos o «no
 * encontrado» en rojo. Nada se crea sin «Crear N pedidos» y su confirmación, y cada pedido pasa por
 * el `POST /orders` de siempre: las mismas reglas, auditoría y permisos que uno hecho a mano.
 */
export function AiOrderIntakeDrawer({ companyId, onClose, onCreated }: AiOrderIntakeDrawerProps) {
  const [source, setSource] = useState<OrderIntakeSource>("EMAIL");
  const [text, setText] = useState("");
  const [reading, setReading] = useState(false);
  const [readError, setReadError] = useState<string | null>(null);
  const [view, setView] = useState<OrderIntakeView | null>(null);
  const [drafts, setDrafts] = useState<EditableDraft[]>([]);
  const [results, setResults] = useState<Record<string, CreateResult>>({});
  const [creating, setCreating] = useState(false);
  const fileInput = useRef<HTMLInputElement>(null);

  const creatable = drafts.filter((draft) => draft.include && !(results[draft.key] && "orderNumber" in results[draft.key])
    && draftProblems(draft).length === 0);
  const reviewing = view !== null && view.aiStatus === "GENERATED";

  function accept(next: OrderIntakeView) {
    setView(next);
    setDrafts(next.drafts.map(toEditable));
    setResults({});
  }

  async function readText() {
    if (text.trim() === "" || reading) return;
    setReading(true);
    setReadError(null);
    try {
      accept(await readOrdersFromText(companyId, { text, source }));
    } catch (error) {
      setReadError(describeApiError(error as ApiError));
    } finally {
      setReading(false);
    }
  }

  async function readFile(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file || reading) return;
    setReading(true);
    setReadError(null);
    try {
      const lower = file.name.toLowerCase();
      const kind: OrderIntakeSource | undefined = lower.endsWith(".xlsx") || lower.endsWith(".csv") ? "SPREADSHEET"
        : lower.endsWith(".eml") ? "EMAIL" : undefined;
      if (kind) setSource(kind);
      accept(await readOrdersFromFile(companyId, file, kind));
    } catch (error) {
      setReadError(describeApiError(error as ApiError));
    } finally {
      setReading(false);
    }
  }

  function update(key: string, change: Partial<EditableDraft>) {
    setDrafts((current) => current.map((draft) => (draft.key === key ? { ...draft, ...change } : draft)));
  }

  function updateLine(draftKey: string, lineKey: string, change: Partial<EditableLine>) {
    setDrafts((current) => current.map((draft) => (draft.key !== draftKey ? draft : {
      ...draft, lines: draft.lines.map((line) => (line.key === lineKey ? { ...line, ...change } : line)),
    })));
  }

  async function createAll() {
    const batch = creatable;
    if (batch.length === 0 || creating) return;
    const confirmed = await confirmDialog({
      title: batch.length === 1 ? t("¿Crear 1 pedido?") : t("¿Crear {{n}} pedidos?", { n: batch.length }),
      text: t("Se crearán como «No listo», con las mismas validaciones que un pedido hecho a mano. Los que fallen quedan aquí para corregirlos."),
      confirmLabel: batch.length === 1 ? t("Crear 1 pedido") : t("Crear {{n}} pedidos", { n: batch.length }),
    });
    if (!confirmed) return;
    setCreating(true);
    let created = 0;
    for (const draft of batch) {
      try {
        const order = await createOrder(companyId, toOrderRequest(draft));
        created += 1;
        setResults((current) => ({ ...current, [draft.key]: { orderNumber: order.orderNumber } }));
      } catch (error) {
        setResults((current) => ({ ...current, [draft.key]: { error: describeApiError(error as ApiError) } }));
      }
    }
    setCreating(false);
    if (created > 0) {
      notifySuccess(created === 1 ? t("1 pedido creado") : t("{{n}} pedidos creados", { n: created }));
      onCreated();
    }
  }

  const pending = drafts.filter((draft) => !(results[draft.key] && "orderNumber" in results[draft.key]));

  return (
    <FormDrawer
      open
      size="xl"
      icon={<AutoAwesomeRounded sx={{ color: AI_ACCENT }} />}
      title={t("Crear pedidos con IA")}
      subtitle={t("Pegue un correo, un WhatsApp o filas de Excel. La IA propone; usted revisa y crea.")}
      onClose={onClose}
      dirty={!creating && (text.trim() !== "" || drafts.length > 0) && pending.length > 0}
      footerStart={reviewing ? (
        <Typography variant="body2" color="text.secondary">
          {t("{{ready}} de {{total}} listos para crear", { ready: creatable.length, total: pending.length })}
        </Typography>
      ) : undefined}
      footer={reviewing ? (
        <>
          <Button onClick={() => { setView(null); setDrafts([]); setResults({}); }} disabled={creating}>
            {t("Volver al texto")}
          </Button>
          <Button
            variant="contained" onClick={() => void createAll()} disabled={creatable.length === 0 || creating}
            startIcon={creating ? <CircularProgress size={18} color="inherit" /> : <CheckCircleRounded />}
          >
            {creatable.length === 1 ? t("Crear 1 pedido") : t("Crear {{n}} pedidos", { n: creatable.length })}
          </Button>
        </>
      ) : (
        <>
          <Button onClick={onClose}>{t("Cancelar")}</Button>
          <Button
            variant="contained" onClick={() => void readText()} disabled={text.trim() === "" || reading}
            startIcon={reading ? <CircularProgress size={18} color="inherit" /> : <AutoAwesomeRounded />}
            sx={{ background: AI_GRADIENT, color: "#fff", "&:hover": { background: AI_GRADIENT, filter: "brightness(1.06)" } }}
          >
            {reading ? t("Leyendo...") : t("Leer con IA")}
          </Button>
        </>
      )}
    >
      {!reviewing ? (
        <Stack spacing={2}>
          {view && view.aiStatus !== "GENERATED" && <Alert severity="info">{statusMessage(view.aiStatus)}</Alert>}
          {readError && <Alert severity="error">{readError}</Alert>}
          <ToggleButtonGroup
            exclusive size="small" value={source} onChange={(_e, next: OrderIntakeSource | null) => next && setSource(next)}
            aria-label={t("Origen del texto")} sx={{ flexWrap: "wrap" }}
          >
            {SOURCES.map((option) => (
              <ToggleButton key={option.value} value={option.value} sx={{ textTransform: "none", px: 2 }}>
                {t(option.label)}
              </ToggleButton>
            ))}
          </ToggleButtonGroup>
          <TextField
            label={t("Texto del pedido")} multiline minRows={10} maxRows={22} fullWidth value={text}
            onChange={(event) => setText(event.target.value.slice(0, MAX_TEXT))}
            placeholder={t("Ej.: «Para mañana: Tottus Megaplaza 120 cajas SKU-100 de 8 a 12. Plaza Vea Callao 30 bolsas...»")}
            helperText={`${fmtQuantity(text.length)} / ${fmtQuantity(MAX_TEXT)}`}
          />
          <Box sx={{ display: "flex", gap: 1.5, alignItems: "center", flexWrap: "wrap" }}>
            <input ref={fileInput} type="file" accept={ACCEPT} hidden onChange={(event) => void readFile(event)}
              data-testid="ai-intake-file" />
            <Button variant="outlined" startIcon={<UploadFileRounded />} onClick={() => fileInput.current?.click()} disabled={reading}>
              {t("Subir archivo (.txt, .eml, .csv, .xlsx)")}
            </Button>
            <Typography variant="body2" color="text.secondary">
              {t("Solo se envía el texto al modelo; los maestros se buscan aquí, en su empresa.")}
            </Typography>
          </Box>
        </Stack>
      ) : (
        <Stack spacing={2}>
          <Alert severity="info" icon={<AutoAwesomeRounded sx={{ color: AI_ACCENT }} />}>
            {t("La IA leyó {{n}} pedido(s). Revise lo marcado en rojo; nada se crea hasta que confirme.", { n: drafts.length })}
            {" "}
            <Typography component="span" variant="caption" color="text.secondary">
              {t("Generado por IA · verifique antes de actuar")}
            </Typography>
          </Alert>
          {view.warnings.length > 0 && (
            <Alert severity="warning">
              <Box component="ul" sx={{ m: 0, pl: 2 }}>
                {view.warnings.map((warning) => <li key={warning}>{warning}</li>)}
              </Box>
            </Alert>
          )}
          {drafts.length === 0 && <Alert severity="warning">{t("La IA no encontró pedidos en el texto.")}</Alert>}
          {drafts.map((draft, index) => (
            <DraftCard
              key={draft.key} companyId={companyId} draft={draft} number={index + 1} result={results[draft.key]}
              disabled={creating} onChange={(change) => update(draft.key, change)}
              onLineChange={(lineKey, change) => updateLine(draft.key, lineKey, change)}
            />
          ))}
        </Stack>
      )}
    </FormDrawer>
  );
}

interface DraftCardProps {
  companyId: string;
  draft: EditableDraft;
  number: number;
  result: CreateResult | undefined;
  disabled: boolean;
  onChange: (change: Partial<EditableDraft>) => void;
  onLineChange: (lineKey: string, change: Partial<EditableLine>) => void;
}

function confidenceHint(level: AiConfidence | undefined): string | undefined {
  if (level === "LOW") return t("IA: confianza baja, verifique");
  if (level === "MEDIUM") return t("IA: deducido del texto");
  return undefined;
}

function DraftCard({ companyId, draft, number, result, disabled, onChange, onLineChange }: DraftCardProps) {
  const problems = draftProblems(draft);
  const created = result && "orderNumber" in result ? result.orderNumber : null;
  const failed = result && "error" in result ? result.error : null;
  const locked = disabled || created !== null;
  const has = (field: string) => problems.some((problem) => problem.field === field);

  return (
    <Paper
      variant="outlined" data-testid={`ai-draft-${number}`}
      sx={{ p: 2, borderLeft: "4px solid", borderLeftColor: created ? "success.main" : problems.length ? "error.main" : "success.light" }}
    >
      <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap", mb: 1.5 }}>
        <FormControlLabel
          control={<Checkbox checked={draft.include} disabled={locked} onChange={(event) => onChange({ include: event.target.checked })} />}
          label={<Typography sx={{ fontWeight: 700 }}>{t("Pedido {{n}}", { n: number })}</Typography>}
        />
        {created ? (
          <Chip color="success" size="small" icon={<CheckCircleRounded />} label={t("Creado {{number}}", { number: created })} />
        ) : problems.length === 0 ? (
          <Chip color="success" variant="outlined" size="small" label={t("Listo")} />
        ) : (
          <Chip color="error" variant="outlined" size="small" icon={<ErrorOutlineRounded />}
            label={problems.length === 1 ? t("1 dato por revisar") : t("{{n}} datos por revisar", { n: problems.length })} />
        )}
        {draft.sourceExcerpt && (
          <Typography variant="caption" color="text.secondary" sx={{ fontStyle: "italic", flexBasis: "100%", overflowWrap: "anywhere" }}>
            «{draft.sourceExcerpt}»
          </Typography>
        )}
      </Box>

      <Box sx={{ display: "grid", gridTemplateColumns: { xs: "1fr", md: "repeat(3, minmax(0, 1fr))" }, gap: 1.5 }}>
        <MasterPicker
          companyId={companyId} role="ORIGIN" label={t("Origen")} match={draft.origin} disabled={locked}
          value={draft.originId ? { id: draft.originId, label: draft.originLabel ?? "" } : null}
          error={has("origin")} hint={confidenceHint(draft.confidence.origin)}
          onChange={(picked) => onChange({ originId: picked?.id ?? null, originLabel: picked?.label ?? null })}
        />
        <MasterPicker
          companyId={companyId} role="DESTINATION" label={t("Destino")} match={draft.destination} disabled={locked}
          value={draft.destinationId ? { id: draft.destinationId, label: draft.destinationLabel ?? "" } : null}
          error={has("destination")} hint={confidenceHint(draft.confidence.destination)}
          onChange={(picked) => onChange({ destinationId: picked?.id ?? null, destinationLabel: picked?.label ?? null })}
        />
        <TextField
          label={t("Fecha de servicio")} type="date" size="small" value={draft.serviceDate} disabled={locked}
          onChange={(event) => onChange({ serviceDate: event.target.value })} error={has("serviceDate")}
          helperText={confidenceHint(draft.confidence.serviceDate)} slotProps={{ inputLabel: { shrink: true } }}
        />
        <TextField
          label={t("Cliente")} size="small" value={draft.customerName} disabled={locked}
          onChange={(event) => onChange({ customerName: event.target.value })}
          helperText={confidenceHint(draft.confidence.customer)} slotProps={{ htmlInput: { maxLength: 200 } }}
        />
        <TextField
          label={t("Referencia del cliente (OC)")} size="small" value={draft.customerReference} disabled={locked}
          onChange={(event) => onChange({ customerReference: event.target.value })} slotProps={{ htmlInput: { maxLength: 100 } }}
        />
        <TextField
          select label={t("Prioridad")} size="small" value={draft.priority} disabled={locked}
          onChange={(event) => onChange({ priority: event.target.value as OrderPriority })}
        >
          {ORDER_PRIORITIES.map((priority) => (
            <MenuItem key={priority} value={priority}>{enumLabel("orderPriority", priority)}</MenuItem>
          ))}
        </TextField>
        <TextField
          label={t("Ventana desde")} type="time" size="small" value={draft.windowStart} disabled={locked}
          onChange={(event) => onChange({ windowStart: event.target.value })} error={has("window")}
          helperText={confidenceHint(draft.confidence.window)} slotProps={{ inputLabel: { shrink: true } }}
        />
        <TextField
          label={t("Ventana hasta")} type="time" size="small" value={draft.windowEnd} disabled={locked}
          onChange={(event) => onChange({ windowEnd: event.target.value })} error={has("window")}
          slotProps={{ inputLabel: { shrink: true } }}
        />
      </Box>

      <Typography variant="subtitle2" sx={{ mt: 2, mb: 1, fontWeight: 700 }}>
        {t("Líneas")} {confidenceHint(draft.confidence.lines) && (
          <Typography component="span" variant="caption" color="warning.dark">· {confidenceHint(draft.confidence.lines)}</Typography>
        )}
      </Typography>
      {draft.lines.length === 0 && <Typography variant="body2" color="text.secondary">{t("Sin líneas.")}</Typography>}
      <Stack spacing={1}>
        {draft.lines.map((line, index) => (
          <Box key={line.key} sx={{
            display: "grid", gap: 1, alignItems: "start",
            gridTemplateColumns: { xs: "1fr 1fr", md: "minmax(0, 1.2fr) minmax(0, 2fr) 110px 90px" },
          }}>
            <TextField
              label={t("Material")} size="small" value={line.materialCode} disabled={locked}
              onChange={(event) => onLineChange(line.key, { materialCode: event.target.value })}
              error={has(`lines[${index}].materialCode`)}
              helperText={line.material.status === "RESOLVED" ? matchLabel(line.material)
                : line.materialCode ? t("No está en el maestro") : undefined}
              slotProps={{ htmlInput: { maxLength: 64 } }}
            />
            <TextField
              label={t("Descripción")} size="small" value={line.materialDescription} disabled={locked}
              onChange={(event) => onLineChange(line.key, { materialDescription: event.target.value })}
              helperText={confidenceHint(line.confidence)} slotProps={{ htmlInput: { maxLength: 200 } }}
            />
            <TextField
              label={t("Cantidad")} size="small" value={line.quantity} disabled={locked}
              onChange={(event) => onLineChange(line.key, { quantity: event.target.value })}
              error={has(`lines[${index}].quantity`)} slotProps={{ htmlInput: { inputMode: "decimal" } }}
            />
            <TextField
              label={t("Unidad")} size="small" value={line.uom} disabled={locked}
              onChange={(event) => onLineChange(line.key, { uom: event.target.value.toUpperCase() })}
              error={has(`lines[${index}].uom`)} slotProps={{ htmlInput: { maxLength: 16 } }}
            />
          </Box>
        ))}
      </Stack>

      {(problems.length > 0 || draft.warnings.length > 0 || failed) && !created && (
        <Box sx={{ mt: 1.5, display: "grid", gap: 0.5 }}>
          {problems.map((problem) => (
            <Typography key={problem.field} variant="body2" color="error" sx={{ display: "flex", gap: 0.5, alignItems: "center" }}>
              <ErrorOutlineRounded fontSize="inherit" /> {problem.message}
            </Typography>
          ))}
          {draft.warnings.map((warning) => (
            <Typography key={`${warning.field}-${warning.code}`} variant="body2" color="warning.dark" sx={{ display: "flex", gap: 0.5, alignItems: "center" }}>
              <WarningAmberRounded fontSize="inherit" /> {issueMessage(warning)}
            </Typography>
          ))}
          {failed && <Alert severity="error" sx={{ mt: 0.5 }}>{t("No se creó: {{reason}}", { reason: failed })}</Alert>}
        </Box>
      )}
    </Paper>
  );
}

interface PickerOption {
  id: string;
  label: string;
}

interface MasterPickerProps {
  companyId: string;
  role: "ORIGIN" | "DESTINATION";
  label: string;
  match: MasterMatch;
  value: PickerOption | null;
  error: boolean;
  hint?: string;
  disabled: boolean;
  onChange: (picked: PickerOption | null) => void;
}

/**
 * Origen o destino del borrador: muestra cómo lo resolvió el backend y deja elegir otro. Las
 * opciones son primero los candidatos que propuso el backend y, al escribir, la búsqueda de
 * siempre del maestro de ubicaciones (código, nombre o referencia externa).
 */
function MasterPicker({ companyId, role, label, match, value, error, hint, disabled, onChange }: MasterPickerProps) {
  const candidates = useMemo<PickerOption[]>(() => match.candidates
    .filter((candidate) => candidate.id !== null)
    .map((candidate) => ({ id: candidate.id!, label: `${candidate.code} · ${candidate.name}` })), [match]);
  const [search, setSearch] = useState("");
  const [found, setFound] = useState<PickerOption[]>([]);

  useEffect(() => {
    const term = search.trim();
    if (term.length < 2 || term === value?.label) return;
    const controller = new AbortController();
    const timer = window.setTimeout(() => {
      const fetcher = role === "ORIGIN" ? fetchOrigins : fetchDestinations;
      fetcher({ companyId, search: term, active: true, size: 20, signal: controller.signal })
        .then((page) => setFound(page.content.map((location) => ({ id: location.id, label: `${location.code} · ${location.name}` }))))
        .catch(() => setFound([]));
    }, 250);
    return () => { window.clearTimeout(timer); controller.abort(); };
  }, [companyId, role, search, value?.label]);

  const searching = search.trim().length >= 2 && search.trim() !== value?.label;
  const options = [...candidates, ...(searching ? found : []).filter((option) => !candidates.some((candidate) => candidate.id === option.id))];
  const tone = value ? (match.status === "RESOLVED" && value.id === match.id ? "success" : "info") : MATCH_TONE[match.status];
  const status = value
    ? (match.status === "RESOLVED" && value.id === match.id ? matchLabel(match) : t("Elegido a mano"))
    : match.status === "AMBIGUOUS" ? t("Varios posibles: elija uno") : t("No encontrado: busque en el maestro");

  return (
    <Autocomplete
      size="small" disabled={disabled} options={options} value={value}
      isOptionEqualToValue={(option, selected) => option.id === selected.id}
      getOptionLabel={(option) => option.label}
      filterOptions={(all) => all}
      onChange={(_event, picked) => onChange(picked)}
      onInputChange={(_event, input) => setSearch(input)}
      noOptionsText={t("Escriba para buscar")}
      renderInput={(params) => (
        <TextField
          {...params} label={label} error={error}
          helperText={
            <Box component="span" sx={{ display: "flex", gap: 0.5, flexWrap: "wrap", alignItems: "center" }}>
              <Box component="span" sx={{ color: `${tone}.main`, fontWeight: 600 }}>{status}</Box>
              {match.query && <Box component="span">· «{match.query}»</Box>}
              {hint && <Box component="span">· {hint}</Box>}
            </Box>
          }
        />
      )}
    />
  );
}
