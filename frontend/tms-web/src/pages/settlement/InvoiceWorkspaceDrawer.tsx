import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import {
  Alert, Box, Button, Table, TableBody, TableCell, TableContainer, TableHead, TableRow,
  TextField, ToggleButton, ToggleButtonGroup, Typography,
} from "@mui/material";
import { DownloadRounded, ReceiptLongRounded } from "@mui/icons-material";
import {
  approveInvoice, beginInvoiceReview, exportInvoice, fetchInvoice, matchInvoice, rejectInvoice,
  resolveDiscrepancy,
  type ExportFormat, type FreightDiscrepancyView, type InvoiceLineView, type InvoiceStatus, type PayableExportView,
} from "../../shared/api/settlementApi";
import { saveDownloadedFile, type ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { FormDrawer, StatusChip } from "../../shared/ui/components";
import { DetailSection, KeyFacts } from "../../shared/ui/components/DetailLayout";
import { EXPECTED_BASIS_TONE, INVOICE_STATUS_TONE, MATCH_STATUS_TONE } from "../../shared/ui/statusTones";
import { confirmDialog, notifyError, notifySuccess } from "../../lib/ui";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDate, fmtDateTime, fmtDecimal, formatMoney } from "../../lib/locale";
import { DiscrepancyAiExplainer } from "./DiscrepancyAiExplainer";
import { R, T } from "../../theme";

/**
 * Entrega al navegador lo que se exportó, tal cual lo guardó el servidor. No se vuelve a pedir:
 * el payload ya está en la pantalla, y una segunda llamada podría devolver otra cosa si alguien
 * tocara la exportación entre medias.
 */
function downloadExport(exported: PayableExportView) {
  const csv = exported.format === "CSV";
  const blob = new Blob([exported.payload], { type: csv ? "text/csv;charset=utf-8" : "application/json" });
  saveDownloadedFile({ blob, fileName: null }, `${exported.exportReference}.${csv ? "csv" : "json"}`);
}

/** Fase 65: los estados que dicen algo del pago. Antes de exportar no hay nada que pagar todavía. */
const PAYMENT_STATUSES: readonly InvoiceStatus[] = ["SCHEDULED", "PARTIALLY_PAID", "PAID", "ON_HOLD"];

interface InvoiceWorkspaceDrawerProps {
  companyId: string;
  invoiceId: string;
  onClose: () => void;
  onChanged: () => void;
  /** IA-3 (ADR-035): muestra "Explicar con IA" en cada diferencia abierta (`AI_COPILOT_VIEW`). */
  canExplainWithAi?: boolean;
}

/**
 * Una factura de transportista, con todo lo necesario para responder **por qué** (migración V46).
 *
 * <h2>La regla de esta pantalla</h2>
 * **El razonamiento no se esconde detrás de un estado.** Una pantalla que mostrara "CON DIFERENCIAS"
 * y nada más obligaría a reconstruir la comparación a mano — que es exactamente el trabajo que este
 * módulo existe para quitar. Así que cada línea lleva lo que TMS esperaba al lado de lo facturado,
 * y cada diferencia lleva la frase que la explica.
 *
 * <h2>Null se pinta como hueco, nunca como cero</h2>
 * Un envío que nunca se tarificó no tiene importe esperado. Se muestra un guion. Pintar 0,00 diría
 * que el transportista cobró de más el importe entero, y sería una cifra inventada con aspecto de
 * medición.
 */
export function InvoiceWorkspaceDrawer({
  companyId, invoiceId, onClose, onChanged, canExplainWithAi = false,
}: InvoiceWorkspaceDrawerProps) {
  const [busy, setBusy] = useState(false);
  const [rejectReason, setRejectReason] = useState("");
  // El formato se elige antes de exportar. Una factura ya exportada conserva el suyo: el servidor
  // devuelve la exportación existente, pida lo que se pida.
  const [exportFormat, setExportFormat] = useState<ExportFormat>("JSON");

  const invoiceQuery = useQuery({
    queryKey: ["settlement-invoice", companyId, invoiceId],
    queryFn: ({ signal }) => fetchInvoice(companyId, invoiceId, signal),
  });

  const invoice = invoiceQuery.data;

  async function run(action: () => Promise<unknown>, success: string) {
    setBusy(true);
    try {
      await action();
      notifySuccess(success);
      await invoiceQuery.refetch();
      onChanged();
    } catch (error) {
      // El servidor nombra la razón - la diferencia sin resolver, el estado que no permite el
      // movimiento. Traducirlo a "no se pudo" tiraría justo la parte que dice qué hacer.
      notifyError(t("No se pudo completar"), describeApiError(error as ApiError));
    } finally {
      setBusy(false);
    }
  }

  /** Un importe que puede no existir. El guion es la respuesta honesta. */
  function amount(value: number | null | undefined, currency: string) {
    return value === null || value === undefined ? "—" : formatMoney(value, currency);
  }

  function difference(value: number | null | undefined, currency: string) {
    if (value === null || value === undefined) return "—";
    return formatMoney(value, currency, { signed: true });
  }

  /** "Línea N" para una diferencia que habla de una línea; nada para la cabecera o el viaje. */
  function lineLabel(lineId: string | null): string | null {
    if (lineId === null) return null;
    const line = invoice?.lines.find((candidate) => candidate.id === lineId);
    return line ? t("Línea {{n}}", { n: line.lineNumber }) : null;
  }

  const openDifferences = invoice?.discrepancies.filter((d) => d.status === "OPEN") ?? [];
  const canApprove = Boolean(invoice?.allowedTransitions.includes("APPROVED")) && openDifferences.length === 0;

  return (
    <FormDrawer
      open
      title={invoice ? `${t("Factura")} ${invoice.invoiceNumber}` : t("Factura")}
      subtitle={invoice?.carrierName ?? undefined}
      titleAdornment={invoice && (
        <StatusChip
          label={enumLabel("invoiceStatus", invoice.status)}
          tone={INVOICE_STATUS_TONE[invoice.status]}
          variant="solid"
        />
      )}
      icon={<ReceiptLongRounded />}
      onClose={onClose}
      size="lg"
      footer={
        <>
          <Button variant="outlined" color="inherit" onClick={onClose} disabled={busy} sx={{ borderColor: "divider" }}>
            {t("Cerrar")}
          </Button>
          <Box sx={{ flex: 1 }} />
          {/* --- acciones, sólo las que el servidor permite --- */}
          {invoice?.allowedTransitions.includes("UNDER_REVIEW") && (
            <Button
              variant="outlined" disabled={busy}
              onClick={() => void run(() => beginInvoiceReview(companyId, invoice.id), t("En revisión"))}
            >
              {t("Revisar")}
            </Button>
          )}
          {invoice?.allowedTransitions.includes("MATCHING") && (
            <Button
              variant="contained" disabled={busy}
              onClick={() => void run(() => matchInvoice(companyId, invoice.id), t("Comparada"))}
            >
              {t("Comparar")}
            </Button>
          )}
          {invoice?.allowedTransitions.includes("APPROVED") && (
            <Button
              variant="contained" color="success" disabled={busy || !canApprove}
              onClick={() => void run(() => approveInvoice(companyId, invoice.id), t("Aprobada"))}
            >
              {t("Aprobar")}
            </Button>
          )}
          {invoice?.status === "APPROVED" && (
            <>
              <ToggleButtonGroup
                size="small" exclusive value={exportFormat} disabled={busy}
                aria-label={t("Formato de exportación")}
                onChange={(_event, value: ExportFormat | null) => { if (value) setExportFormat(value); }}
              >
                <ToggleButton value="JSON">JSON</ToggleButton>
                <ToggleButton value="CSV">CSV</ToggleButton>
              </ToggleButtonGroup>
              <Button
                variant="contained" disabled={busy}
                onClick={() => void run(() => exportInvoice(companyId, invoice.id, exportFormat), t("Exportada"))}
              >
                {t("Exportar a contabilidad")}
              </Button>
            </>
          )}
        </>
      }
    >
      {invoiceQuery.isLoading || !invoice ? (
        <Typography variant="body2" color="text.secondary">{t("Cargando...")}</Typography>
      ) : (
        <Box sx={{ display: "grid", gap: 2.5 }}>
          {/* --- cabecera --- */}
          <Box sx={{ display: "flex", gap: 1, alignItems: "center", flexWrap: "wrap" }}>
            <StatusChip
              label={enumLabel("invoiceStatus", invoice.status)}
              tone={INVOICE_STATUS_TONE[invoice.status]}
              variant="solid"
            />
            {invoice.match && (
              <StatusChip
                label={enumLabel("matchStatus", invoice.match.status)}
                tone={MATCH_STATUS_TONE[invoice.match.status]}
              />
            )}
            <Box sx={{ flex: 1 }} />
            <Typography variant="caption" color="text.secondary">
              {t("Recibida")}: {fmtDate(invoice.invoiceDate)}
            </Typography>
          </Box>

          {/* El aviso que explica un botón deshabilitado, en vez de dejar a alguien adivinando. */}
          {invoice.allowedTransitions.includes("APPROVED") && !canApprove && (
            <Alert severity="warning" variant="outlined">
              {t("Quedan {{count}} diferencias sin resolver. Acepta o rechaza cada una antes de aprobar.", {
                count: openDifferences.length,
              })}
            </Alert>
          )}

          {invoice.export && (
            <Alert
              severity="success" variant="outlined"
              action={(
                <Button
                  size="small" color="inherit" startIcon={<DownloadRounded />}
                  onClick={() => invoice.export && downloadExport(invoice.export)}
                >
                  {t("Descargar {{format}}", { format: invoice.export.format })}
                </Button>
              )}
            >
              {t("Exportada a contabilidad el {{when}} con la referencia {{reference}} ({{format}}).", {
                when: fmtDateTime(invoice.export.exportedAt),
                reference: invoice.export.exportReference,
                format: invoice.export.format,
              })}
            </Alert>
          )}

          {/* --- el pago (fase 65): lo que el ERP informó. Se gestiona en Cuentas por pagar. --- */}
          {(invoice.dueDate || (invoice.paidAmount ?? 0) > 0 || PAYMENT_STATUSES.includes(invoice.status)) && (
            <DetailSection title={t("Pago")}>
              <KeyFacts columns={3} items={[
                { label: t("Vencimiento"), value: invoice.dueDate ? fmtDate(invoice.dueDate) : null },
                {
                  label: t("Pagado"),
                  value: invoice.paidAmount === undefined ? null : amount(invoice.paidAmount, invoice.currency),
                },
                {
                  label: t("Estado de pago"),
                  value: PAYMENT_STATUSES.includes(invoice.status)
                    ? enumLabel("invoiceStatus", invoice.status)
                    : t("Sin pagos registrados"),
                  sub: invoice.status === "ON_HOLD" ? invoice.onHoldReason ?? undefined : undefined,
                },
              ]} />
            </DetailSection>
          )}

          {/* --- lo fiscal (ADR-027): comprobante, desglose, retenciones y notas, en el vocabulario del régimen --- */}
          {invoice.fiscal && (() => {
            const fiscal = invoice.fiscal;
            const vat = fiscal.vatLabel ?? t("Impuesto");
            const kindLabel = enumLabel("documentKind", fiscal.documentKind);
            return (
              <DetailSection title={t("Comprobante e impuestos")}>
                <KeyFacts columns={4} items={[
                  {
                    label: t("Tipo"),
                    value: fiscal.fiscalDocumentCode ? `${kindLabel} (${fiscal.fiscalDocumentCode})` : kindLabel,
                    sub: fiscal.referencedInvoiceNumber
                      ? t("Corrige la factura {{number}}", { number: fiscal.referencedInvoiceNumber })
                      : fiscal.fiscalCountry ? t("Régimen {{country}}", { country: fiscal.fiscalCountry }) : undefined,
                  },
                  {
                    label: t("Comprobante"),
                    value: fiscal.documentNumber,
                    sub: fiscal.issuerTaxId ? t("Emisor {{taxId}}", { taxId: fiscal.issuerTaxId }) : undefined,
                  },
                  { label: t("Subtotal"), value: amount(fiscal.subtotalAmount, invoice.currency) },
                  {
                    label: vat,
                    value: amount(fiscal.taxAmount, invoice.currency),
                    sub: fiscal.taxRate !== null ? `${fmtDecimal(fiscal.taxRate, 2)} %` : undefined,
                  },
                  ...fiscal.withholdings.map((withholding) => ({
                    label: withholding.label ?? enumLabel("withholdingKind", withholding.kind),
                    value: amount(withholding.amount, invoice.currency),
                    sub: [
                      withholding.rate !== null
                        ? (withholding.code
                          ? t("Código {{code}} al {{rate}} %", { code: withholding.code, rate: fmtDecimal(withholding.rate, 2) })
                          : t("Al {{rate}} %", { rate: fmtDecimal(withholding.rate, 2) }))
                        : null,
                      withholding.overrideReason
                        ? t("Cambiada: {{reason}}", { reason: withholding.overrideReason })
                        : null,
                      withholding.certificateNumber
                        ? t("Comprobante {{number}}", { number: withholding.certificateNumber })
                        : t("Comprobante pendiente"),
                    ].filter(Boolean).join(" · "),
                  })),
                  {
                    label: t("Neto con notas"),
                    value: fiscal.netAmount !== null ? amount(fiscal.netAmount, invoice.currency) : null,
                  },
                  {
                    label: t("Validación electrónica"),
                    // Nunca «válido»: TMS no consulta a la autoridad tributaria, y lo dice.
                    value: fiscal.electronicValidation === "EXTERNAL_DEPENDENCY"
                      ? t("No disponible (dependencia externa)")
                      : fiscal.electronicValidation,
                  },
                ]} />
                {fiscal.withholdings.length === 0 && (
                  <Typography variant="caption" color="text.secondary">{t("Sin retenciones en este documento.")}</Typography>
                )}
                {fiscal.notes.length > 0 && (
                  <Box sx={{ mt: 1, display: "grid", gap: 0.5 }}>
                    {fiscal.notes.map((note) => (
                      <Typography key={note.id} variant="body2" sx={{ fontVariantNumeric: "tabular-nums" }}>
                        {`${enumLabel("documentKind", note.documentKind)} ${note.invoiceNumber} · ${fmtDate(note.invoiceDate)} · `}
                        {`${formatMoney(note.documentKind === "CREDIT_NOTE" ? -note.totalAmount : note.totalAmount, invoice.currency, { signed: true })} · `}
                        {enumLabel("invoiceStatus", note.status)}
                      </Typography>
                    ))}
                  </Box>
                )}
              </DetailSection>
            );
          })()}

          {/* --- la comparación, que es la razón de existir de la pantalla --- */}
          <DetailSection title={t("La comparación")}>
            {invoice.match === null ? (
              <Alert severity="info" variant="outlined">
                {t("Todavía no se ha comparado. Pulsa Comparar para enfrentarla con lo que TMS esperaba.")}
              </Alert>
            ) : (
              <>
                {/* UNMATCHABLE no es un problema con la factura: TMS no tiene con qué compararla. */}
                {invoice.match.status === "UNMATCHABLE" && (
                  <Alert severity="info" variant="outlined" sx={{ mb: 1.5 }}>
                    {t("Ningún envío de esta factura tiene coste estimado, así que TMS no tiene con qué compararla. No es un sobrecoste: es que no hay opinión que dar.")}
                  </Alert>
                )}
                {/* Mixto avisa de que el esperado suma cifras firmes y provisionales. */}
                {invoice.match.expectedBasis === "MIXED" && (
                  <Alert severity="info" variant="outlined" sx={{ mb: 1.5 }}>
                    {t("Algunos viajes se compararon contra su costo real cerrado y otros contra el estimado, porque su costo aún no se cerró.")}
                  </Alert>
                )}
                <KeyFacts columns={4} items={[
                  {
                    label: t("Esperado"),
                    value: amount(invoice.match.expectedAmount, invoice.currency),
                    // Junto al esperado y no en una nota al pie: comparar contra una estimación es una
                    // afirmación provisional, y quien aprueba tiene que saberlo antes de aprobar.
                    sub: invoice.match.expectedBasis && (
                      <StatusChip
                        label={enumLabel("expectedBasis", invoice.match.expectedBasis)}
                        tone={EXPECTED_BASIS_TONE[invoice.match.expectedBasis]}
                      />
                    ),
                  },
                  { label: t("Coste real"), value: amount(invoice.match.actualAmount, invoice.currency) },
                  { label: t("Facturado"), value: amount(invoice.match.invoicedAmount, invoice.currency) },
                  {
                    label: t("Diferencia"),
                    value: (
                      <Typography component="span" sx={{ fontWeight: 800, fontSize: T.body + 2 }}>
                        {difference(invoice.match.differenceAmount, invoice.currency)}
                      </Typography>
                    ),
                  },
                ]} />
                <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 0.75 }}>
                  {/* La tolerancia congelada: ampliarla mañana no reescribe por qué esta cuadró. */}
                  {invoice.match.tolerancePercentage !== null || invoice.match.toleranceAbsolute !== null
                    ? t("Comparada con una tolerancia de {{tolerance}}, congelada el {{when}}.", {
                        tolerance: [
                          invoice.match.toleranceAbsolute !== null ? formatMoney(invoice.match.toleranceAbsolute, invoice.currency) : null,
                          invoice.match.tolerancePercentage !== null ? `${invoice.match.tolerancePercentage}%` : null,
                        ].filter(Boolean).join(" o "),
                        when: fmtDateTime(invoice.match.computedAt),
                      })
                    : t("Sin tolerancia configurada: cualquier diferencia se reporta.")}
                </Typography>
              </>
            )}
          </DetailSection>

          {/* --- las líneas, cada una con lo esperado al lado --- */}
          <DetailSection title={t("Líneas")}>
            <TableContainer sx={{ border: "1px solid", borderColor: "divider", borderRadius: `${R.md}px` }}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell align="right">#</TableCell>
                    <TableCell>{t("Cargo")}</TableCell>
                    <TableCell>{t("Concepto")}</TableCell>
                    <TableCell>{t("Envío")}</TableCell>
                    <TableCell align="right">{t("Esperado")}</TableCell>
                    <TableCell align="right">{t("Facturado")}</TableCell>
                    <TableCell align="right">{t("Diferencia")}</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {invoice.lines.map((line: InvoiceLineView) => (
                    <TableRow key={line.id} hover>
                      <TableCell align="right" sx={{ color: "text.secondary" }}>{line.lineNumber}</TableCell>
                      <TableCell sx={{ whiteSpace: "nowrap" }}>{enumLabel("chargeCode", line.chargeCode)}</TableCell>
                      <TableCell>{line.description}</TableCell>
                      <TableCell>
                        {line.shipmentNumber ?? (
                          <Typography variant="caption" color="text.secondary">
                            {t("Sin envío")}
                          </Typography>
                        )}
                      </TableCell>
                      <TableCell align="right">
                        {/* Una penalidad no tiene estimación: no es un hueco, es que no se compara. */}
                        {line.chargeCode === "PENALTY" ? (
                          <Typography variant="caption" color="text.secondary">{t("Fuera de la comparación")}</Typography>
                        ) : (
                          <>
                            {amount(line.expectedAmount, invoice.currency)}
                            {line.expectedBasis && (
                              <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                                {line.expectedBasis === "ACTUAL" ? t("costo real") : t("estimado")}
                              </Typography>
                            )}
                          </>
                        )}
                      </TableCell>
                      <TableCell align="right">{formatMoney(line.lineAmount, invoice.currency)}</TableCell>
                      <TableCell align="right">{difference(line.differenceAmount, invoice.currency)}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          </DetailSection>

          {/* --- las diferencias, cada una con su frase --- */}
          {invoice.discrepancies.length > 0 && (
            <DetailSection
              title={t("Diferencias")}
              extra={openDifferences.length > 0
                ? <StatusChip label={t("{{count}} sin resolver", { count: openDifferences.length })} tone="inProgress" />
                : undefined}
            >
              <Box sx={{ display: "grid", gap: 1 }}>
                {invoice.discrepancies.map((discrepancy: FreightDiscrepancyView) => (
                  <Box
                    key={discrepancy.id}
                    sx={{
                      p: 1.5, border: "1px solid", borderColor: "divider", borderRadius: `${R.md}px`,
                      borderLeft: "3px solid",
                      borderLeftColor: discrepancy.status === "OPEN" ? "warning.main" : "divider",
                    }}
                  >
                    <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap" }}>
                      <Typography variant="body2" sx={{ fontWeight: 700 }}>
                        {enumLabel("discrepancyType", discrepancy.type)}
                      </Typography>
                      {lineLabel(discrepancy.invoiceLineId) && (
                        <StatusChip label={lineLabel(discrepancy.invoiceLineId) ?? ""} />
                      )}
                      {discrepancy.status !== "OPEN" && (
                        <Typography variant="caption" color="text.secondary">
                          {discrepancy.status === "ACCEPTED" ? t("Aceptada") : t("Rechazada")}
                        </Typography>
                      )}
                    </Box>
                    {/* La frase compuesta en el servidor: los números y la explicación no pueden
                        discrepar porque salen del mismo sitio. */}
                    <Typography variant="caption" color="text.secondary" sx={{ display: "block", mt: 0.25 }}>
                      {discrepancy.detail}
                    </Typography>
                    {discrepancy.status === "OPEN" && (
                      <Box sx={{ display: "flex", gap: 1, mt: 1 }}>
                        <Button
                          size="small" variant="outlined" disabled={busy}
                          onClick={() => void run(
                            () => resolveDiscrepancy(companyId, invoice.id, discrepancy.id, "ACCEPTED"),
                            t("Diferencia aceptada"),
                          )}
                        >
                          {t("Aceptar")}
                        </Button>
                        <Button
                          size="small" variant="outlined" color="error" disabled={busy}
                          onClick={() => void run(
                            () => resolveDiscrepancy(companyId, invoice.id, discrepancy.id, "REJECTED"),
                            t("Diferencia rechazada"),
                          )}
                        >
                          {t("Rechazar")}
                        </Button>
                      </Box>
                    )}
                    {discrepancy.status === "OPEN" && canExplainWithAi && (
                      <DiscrepancyAiExplainer companyId={companyId} discrepancyId={discrepancy.id} />
                    )}
                  </Box>
                ))}
              </Box>
            </DetailSection>
          )}

          {/* --- las decisiones --- */}
          {invoice.approvals.length > 0 && (
            <DetailSection title={t("Decisiones")}>
              {invoice.approvals.map((approval) => (
                <Typography key={approval.id} variant="body2" sx={{ mb: 0.5 }}>
                  {approval.decision === "APPROVED" ? t("Aprobada") : t("Rechazada")} ·{" "}
                  {fmtDateTime(approval.decidedAt)}
                  {approval.comment ? ` · ${approval.comment}` : ""}
                </Typography>
              ))}
            </DetailSection>
          )}

          {/* El rechazo pide un motivo, así que se queda en el cuerpo junto a su campo. */}
          {invoice.allowedTransitions.includes("REJECTED") && (
            <DetailSection title={t("Rechazo")}>
              <Box sx={{ display: "grid", gap: 1 }}>
                <TextField
                  size="small" label={t("Motivo del rechazo")} value={rejectReason}
                  onChange={(e) => setRejectReason(e.target.value)}
                  helperText={t("Obligatorio: el transportista tiene que poder responderlo.")}
                />
                <Box>
                  <Button
                    variant="outlined" color="error" disabled={busy || rejectReason.trim() === ""}
                    onClick={async () => {
                      const confirmed = await confirmDialog({
                        title: t("¿Rechazar la factura?"),
                        text: t("Una factura rechazada es definitiva: el transportista emite una nota de crédito y un número nuevo."),
                        confirmLabel: t("Sí, rechazar"),
                        dangerous: true,
                      });
                      if (confirmed) {
                        void run(() => rejectInvoice(companyId, invoice.id, rejectReason.trim()), t("Rechazada"));
                      }
                    }}
                  >
                    {t("Rechazar factura")}
                  </Button>
                </Box>
              </Box>
            </DetailSection>
          )}
        </Box>
      )}
    </FormDrawer>
  );
}
