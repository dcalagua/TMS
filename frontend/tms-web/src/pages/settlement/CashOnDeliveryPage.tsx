import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import {
  Alert, Box, Button, Chip, MenuItem, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, TextField,
  ToggleButton, ToggleButtonGroup, Typography,
} from "@mui/material";
import {
  AccountBalanceWalletRounded, CheckRounded, CloseRounded, CreditScoreRounded, DownloadRounded, PaymentsRounded,
  PendingActionsRounded, PointOfSaleRounded, ReceiptRounded, SavingsRounded, TrendingDownRounded,
} from "@mui/icons-material";
import {
  CASH_PAYMENT_METHODS, confirmCodHandover, downloadCodExport, downloadCodVoucher, fetchCodReport, fetchCodTrip,
  parseMoney, recordCodAdjustment, recordCodHandover, recordOfficeCollection, rejectCodHandover,
  type CashPaymentMethod, type CodHandIn, type CodOrder, type CodTotal, type CodTripDetail, type CodTripRow,
} from "../../shared/api/cashOnDeliveryApi";
import { saveCsvAsExcel } from "../../shared/api/excelDownload";
import { saveDownloadedFile, type ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import { useCompany } from "../../shared/company/CompanyContext";
import {
  AppCard, DateRangeFilter, ErrorState, FormDrawer, KpiCard, LoadingState, PageHeader, StatusChip, dataTableSx,
} from "../../shared/ui/components";
import { lastDays } from "../../lib/dateRange";
import { confirmDialog, notifyError, notifySuccess, promptDialog } from "../../lib/ui";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDate, fmtDateTime, fmtMoney, fmtQuantity } from "../../lib/locale";

const MAX_RANGE_DAYS = 31;
const COD_KEY = "cash-on-delivery";

type GroupBy = "trip" | "driver" | "day";

/** Una fila agregada para «por conductor» y «por día». */
interface GroupRow {
  key: string;
  label: string;
  currency: string;
  trips: number;
  due: number;
  paid: number;
  credit: number;
  difference: number;
  toHandIn: number;
  pendingHandovers: number;
  driverId: string | null;
}

/**
 * «Cobranza en ruta» (V93, ADR-041): lo que los pedidos pedían cobrar contra lo que los conductores
 * dicen que cobraron, por viaje, conductor o día, y la liquidación de caja con cuatro ojos.
 *
 * TMS **registra** — no cobra, no deposita, no concilia bancos (D-01). La exportación es lo que el ERP
 * contabiliza. Las cifras llegan sumadas del backend; aquí solo se agrupa lo ya sumado para mirar.
 */
export function CashOnDeliveryPage() {
  const { selected, hasCapability } = useCompany();
  const companyId = selected?.id ?? "";
  const queryClient = useQueryClient();
  const [defaultRange] = useState(() => lastDays(7));
  const [applied, setApplied] = useState(defaultRange);
  const [carrierId, setCarrierId] = useState("");
  const [driverId, setDriverId] = useState("");
  const [groupBy, setGroupBy] = useState<GroupBy>("trip");
  const [openTripId, setOpenTripId] = useState<string | null>(null);
  const [exporting, setExporting] = useState(false);

  const reportQuery = useQuery({
    queryKey: [COD_KEY, "report", companyId, applied],
    queryFn: ({ signal }) => fetchCodReport({ companyId, from: applied.from, to: applied.to, signal }),
    enabled: companyId !== "",
  });

  const rows = useMemo(() => (reportQuery.data?.trips ?? [])
    .filter((row) => carrierId === "" || (row.carrierId ?? "OWN") === carrierId)
    .filter((row) => driverId === "" || row.driverId === driverId), [reportQuery.data, carrierId, driverId]);

  const carriers = useMemo(() => distinct((reportQuery.data?.trips ?? [])
    .map((row) => [row.carrierId ?? "OWN", row.carrierName ?? t("Flota propia")] as const)), [reportQuery.data]);
  const drivers = useMemo(() => distinct((reportQuery.data?.trips ?? [])
    .filter((row) => row.driverId !== null)
    .map((row) => [row.driverId as string, row.driverName ?? t("Conductor")] as const)), [reportQuery.data]);

  async function exportExcel() {
    setExporting(true);
    try {
      const file = await downloadCodExport({
        companyId, from: applied.from, to: applied.to,
        carrierId: carrierId === "" || carrierId === "OWN" ? null : carrierId, driverId: driverId || null,
      });
      await saveCsvAsExcel(file, "cobranza.csv", t("Cobranza en ruta"));
    } catch (error) {
      notifyError(t("No se pudo exportar"), describeApiError(error as ApiError));
    } finally {
      setExporting(false);
    }
  }

  if (reportQuery.isPending) return <LoadingState label={t("Cargando la cobranza...")} />;
  if (reportQuery.isError) {
    return <ErrorState message={describeApiError(reportQuery.error as ApiError)} onRetry={() => void reportQuery.refetch()} />;
  }
  const report = reportQuery.data;
  const filtered = carrierId !== "" || driverId !== "";
  const totals = filtered ? totalsOf(rows) : report.totals;

  return (
    <>
      <PageHeader
        icon={<PointOfSaleRounded />}
        title={t("Cobranza en ruta")}
        subtitle={t("{{from}} → {{to}} · esperado contra cobrado, y la liquidación de caja del conductor", {
          from: fmtDate(report.from), to: fmtDate(report.to),
        })}
        filters={
          <DateRangeFilter
            label={t("Periodo")} required maxDays={MAX_RANGE_DAYS}
            from={applied.from} to={applied.to} defaultFrom={defaultRange.from} defaultTo={defaultRange.to}
            onChange={(from, to) => setApplied({ from, to })}
          />
        }
        onRefresh={() => void reportQuery.refetch()}
        refreshing={reportQuery.isFetching}
        actions={
          <Button variant="contained" startIcon={<DownloadRounded />} disabled={exporting} onClick={() => void exportExcel()}>
            {t("Exportar a Excel")}
          </Button>
        }
      />

      <Typography variant="caption" color="text.secondary" component="p" sx={{ mt: -2, mb: 2 }}>
        {t("TMS registra lo que se pidió cobrar, lo que el conductor reporta y lo que la oficina contó. No cobra ni mueve dinero: el ERP contabiliza la exportación.")}
      </Typography>

      {totals.length === 0 ? (
        <Alert severity="info" sx={{ mb: 3 }}>{t("Ningún viaje del periodo tiene cobro contra entrega.")}</Alert>
      ) : totals.map((total) => <TotalTiles key={total.currency} total={total} multi={totals.length > 1} />)}

      <AppCard
        title={t("Detalle")}
        flush
        actions={
          <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap", alignItems: "center" }}>
            <TextField select size="small" label={t("Transportista")} value={carrierId} sx={{ minWidth: 180 }}
              onChange={(e) => setCarrierId(e.target.value)}>
              <MenuItem value="">{t("Todos")}</MenuItem>
              {carriers.map(([id, name]) => <MenuItem key={id} value={id}>{name}</MenuItem>)}
            </TextField>
            <TextField select size="small" label={t("Conductor")} value={driverId} sx={{ minWidth: 180 }}
              onChange={(e) => setDriverId(e.target.value)}>
              <MenuItem value="">{t("Todos")}</MenuItem>
              {drivers.map(([id, name]) => <MenuItem key={id} value={id}>{name}</MenuItem>)}
            </TextField>
            <ToggleButtonGroup size="small" exclusive value={groupBy} aria-label={t("Agrupar por")}
              onChange={(_e, next: GroupBy | null) => { if (next) setGroupBy(next); }}>
              <ToggleButton value="trip">{t("Viaje")}</ToggleButton>
              <ToggleButton value="driver">{t("Conductor")}</ToggleButton>
              <ToggleButton value="day">{t("Día")}</ToggleButton>
            </ToggleButtonGroup>
          </Box>
        }
      >
        {rows.length === 0 ? (
          <Typography variant="body2" color="text.secondary" sx={{ p: 2 }}>{t("Sin viajes con cobranza para estos filtros.")}</Typography>
        ) : groupBy === "trip" ? (
          <TripTable rows={rows} onOpen={(row) => setOpenTripId(row.tripId)} />
        ) : (
          <GroupTable rows={groupRows(rows, groupBy)} groupBy={groupBy}
            onDrill={(row) => { if (row.driverId) { setDriverId(row.driverId); setGroupBy("trip"); } }} />
        )}
      </AppCard>

      <CodTripDrawer
        companyId={companyId}
        tripId={openTripId}
        canRecord={hasCapability("CASH_ON_DELIVERY_RECORD")}
        canConfirm={hasCapability("CASH_ON_DELIVERY_CONFIRM")}
        onClose={() => setOpenTripId(null)}
        onChanged={() => void queryClient.invalidateQueries({ queryKey: [COD_KEY, "report"] })}
      />
    </>
  );
}

function distinct(entries: (readonly [string, string])[]): [string, string][] {
  const map = new Map<string, string>();
  entries.forEach(([id, name]) => { if (!map.has(id)) map.set(id, name); });
  return [...map.entries()].sort((a, b) => a[1].localeCompare(b[1]));
}

/** Los totales de las filas filtradas, por moneda (las mismas sumas que hace el servidor). */
export function totalsOf(rows: CodTripRow[]): CodTotal[] {
  const byCurrency = new Map<string, CodTotal>();
  for (const row of rows) {
    const total = byCurrency.get(row.currency) ?? {
      currency: row.currency, trips: 0, due: 0, pending: 0, paid: 0, credit: 0, difference: 0, toHandIn: 0,
      handedConfirmed: 0, handoversPending: 0, tripsWithoutHandover: 0, tripsWithDifference: 0,
    };
    total.trips += 1;
    total.due += row.due;
    total.pending += row.pending;
    total.paid += row.paid;
    total.credit += row.credit;
    total.difference += row.difference;
    total.toHandIn += row.toHandIn;
    if (row.handover?.status === "CONFIRMED") total.handedConfirmed += row.handover.handedAmount;
    if (row.handover?.status === "PENDING") total.handoversPending += 1;
    if (!row.handover && row.toHandIn > 0) total.tripsWithoutHandover += 1;
    if (row.difference !== 0) total.tripsWithDifference += 1;
    byCurrency.set(row.currency, total);
  }
  return [...byCurrency.values()].sort((a, b) => a.currency.localeCompare(b.currency));
}

function groupRows(rows: CodTripRow[], groupBy: Exclude<GroupBy, "trip">): GroupRow[] {
  const map = new Map<string, GroupRow>();
  for (const row of rows) {
    const id = groupBy === "driver" ? row.driverId ?? "none" : row.planningDate;
    const key = `${id}|${row.currency}`;
    const group = map.get(key) ?? {
      key, currency: row.currency, trips: 0, due: 0, paid: 0, credit: 0, difference: 0, toHandIn: 0,
      pendingHandovers: 0, driverId: groupBy === "driver" ? row.driverId : null,
      label: groupBy === "driver" ? (row.driverName ?? t("Sin conductor")) : fmtDate(row.planningDate),
    };
    group.trips += 1;
    group.due += row.due;
    group.paid += row.paid;
    group.credit += row.credit;
    group.difference += row.difference;
    group.toHandIn += row.toHandIn;
    if (row.handover?.status === "PENDING" || (!row.handover && row.toHandIn > 0)) group.pendingHandovers += 1;
    map.set(key, group);
  }
  return [...map.values()].sort((a, b) => groupBy === "day" ? b.key.localeCompare(a.key) : a.label.localeCompare(b.label));
}

function TotalTiles({ total, multi }: { total: CodTotal; multi: boolean }) {
  const money = (value: number) => fmtMoney(value, total.currency);
  return (
    <Box sx={{ mb: 3 }}>
      {multi && <Typography variant="overline" color="text.secondary">{total.currency}</Typography>}
      <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "repeat(2, minmax(0,1fr))", md: "repeat(3, minmax(0,1fr))", xl: "repeat(6, minmax(0,1fr))" } }}>
        <KpiCard icon={<ReceiptRounded />} color="primary.main" title={t("Esperado")} value={money(total.due)}
          sub={total.pending > 0 ? t("{{amount}} aún por entregar", { amount: money(total.pending) }) : t("De pedidos entregados")} />
        <KpiCard icon={<PaymentsRounded />} color="success.main" title={t("Cobrado")} value={money(total.paid)}
          sub={t("Efectivo, transferencia, Yape/Plin y cheque")} />
        <KpiCard icon={<CreditScoreRounded />} color="info.main" title={t("Crédito")} value={money(total.credit)}
          sub={t("Queda en la cuenta del cliente")} />
        <KpiCard icon={<TrendingDownRounded />} color={total.difference < 0 ? "error.main" : "success.main"} title={t("Diferencia")}
          value={signedMoney(total.difference, total.currency)}
          sub={t("{{n}} viajes con diferencia", { n: fmtQuantity(total.tripsWithDifference) })} />
        <KpiCard icon={<SavingsRounded />} color="warning.main" title={t("Por rendir")} value={money(total.toHandIn)}
          sub={t("Efectivo y cheques · {{amount}} confirmado", { amount: money(total.handedConfirmed) })} />
        <KpiCard icon={<PendingActionsRounded />} color="warning.main" title={t("Liquidaciones pendientes")}
          value={fmtQuantity(total.handoversPending + total.tripsWithoutHandover)}
          sub={t("{{p}} por confirmar · {{n}} sin registrar", { p: fmtQuantity(total.handoversPending), n: fmtQuantity(total.tripsWithoutHandover) })} />
      </Box>
    </Box>
  );
}

/** Con signo explícito: «+S/ 5.00» sobra, «−S/ 20.00» falta. */
export function signedMoney(value: number, currency: string): string {
  if (value === 0) return fmtMoney(0, currency);
  return `${value > 0 ? "+" : "−"}${fmtMoney(Math.abs(value), currency)}`;
}

function DifferenceChip({ value, currency }: { value: number; currency: string }) {
  if (value === 0) return <StatusChip label={t("Cuadra")} tone="done" />;
  return (
    <StatusChip
      label={`${signedMoney(value, currency)} · ${value < 0 ? t("Faltante") : t("Sobrante")}`}
      tone={value < 0 ? "overdue" : "inProgress"}
    />
  );
}

function HandoverChip({ row }: { row: CodTripRow }) {
  if (row.handover) {
    return <StatusChip label={enumLabel("codHandoverStatus", row.handover.status)} tone={row.handover.status === "CONFIRMED" ? "done" : "inProgress"} />;
  }
  if (row.toHandIn > 0) return <StatusChip label={t("Sin liquidar")} tone="overdue" />;
  return <Typography variant="body2" color="text.disabled" component="span">—</Typography>;
}

function TripTable({ rows, onOpen }: { rows: CodTripRow[]; onOpen: (row: CodTripRow) => void }) {
  return (
    <TableContainer tabIndex={0}>
      <Table size="small" sx={dataTableSx}>
        <TableHead>
          <TableRow>
            <TableCell>{t("Fecha")}</TableCell>
            <TableCell>{t("Viaje")}</TableCell>
            <TableCell>{t("Conductor")}</TableCell>
            <TableCell className="numeric-col">{t("Esperado")}</TableCell>
            <TableCell className="numeric-col">{t("Cobrado")}</TableCell>
            <TableCell className="numeric-col">{t("Crédito")}</TableCell>
            <TableCell>{t("Diferencia")}</TableCell>
            <TableCell className="numeric-col">{t("Por rendir")}</TableCell>
            <TableCell>{t("Liquidación")}</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {rows.map((row) => (
            <TableRow key={`${row.tripId}|${row.currency}`} hover sx={{ cursor: "pointer" }} onClick={() => onOpen(row)}>
              <TableCell>{fmtDate(row.planningDate)}</TableCell>
              <TableCell sx={{ fontWeight: 600 }}>
                <Button size="small" sx={{ p: 0, minWidth: 0, fontWeight: 700 }} onClick={(e) => { e.stopPropagation(); onOpen(row); }}>
                  {row.shipmentNumber}
                </Button>
                <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                  {t("{{n}} de {{m}} pedidos entregados", { n: fmtQuantity(row.ordersDue), m: fmtQuantity(row.ordersWithTerms) })}
                </Typography>
              </TableCell>
              <TableCell>
                {row.driverName ?? "—"}
                <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>{row.carrierName ?? t("Flota propia")}</Typography>
              </TableCell>
              <TableCell className="numeric-col">{fmtMoney(row.due, row.currency)}</TableCell>
              <TableCell className="numeric-col">{fmtMoney(row.paid, row.currency)}</TableCell>
              <TableCell className="numeric-col">{fmtMoney(row.credit, row.currency)}</TableCell>
              <TableCell><DifferenceChip value={row.difference} currency={row.currency} /></TableCell>
              <TableCell className="numeric-col">{fmtMoney(row.toHandIn, row.currency)}</TableCell>
              <TableCell><HandoverChip row={row} /></TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </TableContainer>
  );
}

function GroupTable({ rows, groupBy, onDrill }: { rows: GroupRow[]; groupBy: "driver" | "day"; onDrill: (row: GroupRow) => void }) {
  return (
    <TableContainer tabIndex={0}>
      <Table size="small" sx={dataTableSx}>
        <TableHead>
          <TableRow>
            <TableCell>{groupBy === "driver" ? t("Conductor") : t("Día")}</TableCell>
            <TableCell className="numeric-col">{t("Viajes")}</TableCell>
            <TableCell className="numeric-col">{t("Esperado")}</TableCell>
            <TableCell className="numeric-col">{t("Cobrado")}</TableCell>
            <TableCell className="numeric-col">{t("Crédito")}</TableCell>
            <TableCell>{t("Diferencia")}</TableCell>
            <TableCell className="numeric-col">{t("Por rendir")}</TableCell>
            <TableCell className="numeric-col">{t("Liquidaciones pendientes")}</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {rows.map((row) => (
            <TableRow key={row.key} hover sx={{ cursor: row.driverId ? "pointer" : "default" }} onClick={() => onDrill(row)}>
              <TableCell sx={{ fontWeight: 600 }}>{row.label}</TableCell>
              <TableCell className="numeric-col">{fmtQuantity(row.trips)}</TableCell>
              <TableCell className="numeric-col">{fmtMoney(row.due, row.currency)}</TableCell>
              <TableCell className="numeric-col">{fmtMoney(row.paid, row.currency)}</TableCell>
              <TableCell className="numeric-col">{fmtMoney(row.credit, row.currency)}</TableCell>
              <TableCell><DifferenceChip value={Math.round(row.difference * 100) / 100} currency={row.currency} /></TableCell>
              <TableCell className="numeric-col">{fmtMoney(row.toHandIn, row.currency)}</TableCell>
              <TableCell className="numeric-col">{fmtQuantity(row.pendingHandovers)}</TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </TableContainer>
  );
}

// --- the trip drawer ------------------------------------------------------------------------

function CodTripDrawer({ companyId, tripId, canRecord, canConfirm, onClose, onChanged }: {
  companyId: string; tripId: string | null; canRecord: boolean; canConfirm: boolean;
  onClose: () => void; onChanged: () => void;
}) {
  const queryClient = useQueryClient();
  const tripQuery = useQuery({
    queryKey: [COD_KEY, "trip", companyId, tripId],
    queryFn: ({ signal }) => fetchCodTrip(companyId, tripId ?? "", signal),
    enabled: companyId !== "" && tripId !== null,
  });
  const detail = tripQuery.data;

  function applied(next: CodTripDetail) {
    queryClient.setQueryData([COD_KEY, "trip", companyId, tripId], next);
    onChanged();
  }

  return (
    <FormDrawer
      open={tripId !== null}
      onClose={onClose}
      title={detail ? t("Cobranza del viaje {{trip}}", { trip: detail.shipmentNumber }) : t("Cobranza del viaje")}
      subtitle={detail ? [fmtDate(detail.planningDate), detail.driverName, detail.carrierName ?? t("Flota propia")].filter(Boolean).join(" · ") : undefined}
      icon={<AccountBalanceWalletRounded />}
      size="lg"
      loading={tripQuery.isPending && tripId !== null}
    >
      {tripQuery.isError ? (
        <Alert severity="error">{describeApiError(tripQuery.error as ApiError)}</Alert>
      ) : detail && (
        <Box sx={{ display: "grid", gap: 3 }}>
          {detail.handIn.map((handIn) => (
            <HandInBlock key={handIn.currency} companyId={companyId} tripId={detail.tripId} handIn={handIn}
              canRecord={canRecord} canConfirm={canConfirm} onApplied={applied} />
          ))}
          <OrdersBlock companyId={companyId} detail={detail} />
          {canRecord && <OfficeMovementForm companyId={companyId} detail={detail} onApplied={applied} />}
        </Box>
      )}
    </FormDrawer>
  );
}

function OrdersBlock({ companyId, detail }: { companyId: string; detail: CodTripDetail }) {
  async function viewVoucher(collectionId: string) {
    try {
      const file = await downloadCodVoucher(companyId, detail.tripId, collectionId);
      saveDownloadedFile(file, `voucher-${collectionId}.jpg`);
    } catch (error) {
      notifyError(t("No se pudo abrir el voucher"), describeApiError(error as ApiError));
    }
  }
  return (
    <Box>
      <Typography component="h3" variant="subtitle1" sx={{ fontWeight: 700, mb: 1 }}>{t("Pedidos")}</Typography>
      <TableContainer>
        <Table size="small" sx={dataTableSx}>
          <TableHead>
            <TableRow>
              <TableCell>{t("Pedido")}</TableCell>
              <TableCell>{t("Resultado")}</TableCell>
              <TableCell className="numeric-col">{t("Esperado")}</TableCell>
              <TableCell>{t("Cobros")}</TableCell>
              <TableCell>{t("Diferencia")}</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {detail.orders.map((order) => (
              <TableRow key={order.orderId}>
                <TableCell sx={{ fontWeight: 600 }}>
                  {order.orderNumber ?? "—"}
                  <Typography variant="caption" color="text.secondary" sx={{ display: "block" }}>
                    {[order.stopSequence !== null ? t("Parada {{n}}", { n: order.stopSequence }) : null, order.customerName ?? order.destinationName]
                      .filter(Boolean).join(" · ")}
                  </Typography>
                </TableCell>
                <TableCell>{order.deliveryResult ? enumLabel("deliveryResult", order.deliveryResult) : t("Sin registrar")}</TableCell>
                <TableCell className="numeric-col">{fmtMoney(order.expected, order.currency)}</TableCell>
                <TableCell>
                  {order.collections.length === 0 ? (
                    <Typography variant="body2" color="text.disabled" component="span">{t("Nada cobrado")}</Typography>
                  ) : (
                    <Box component="ul" sx={{ m: 0, p: 0, listStyle: "none", display: "grid", gap: 0.5 }}>
                      {order.collections.map((collection) => (
                        <Box component="li" key={collection.id} sx={{ display: "flex", gap: 0.75, alignItems: "center", flexWrap: "wrap" }}>
                          <Typography variant="body2" sx={{ fontVariantNumeric: "tabular-nums" }}>
                            {`${enumLabel("cashPaymentMethod", collection.method)} ${signedMoney(collection.amount, collection.currency)}`}
                          </Typography>
                          {collection.kind === "ADJUSTMENT" && <Chip size="small" label={t("Corrección")} />}
                          {collection.source === "OFFICE" && collection.kind === "COLLECTION" && <Chip size="small" variant="outlined" label={t("Oficina")} />}
                          <Typography variant="caption" color="text.secondary">
                            {[collection.reference, collection.reason, fmtDateTime(collection.collectedAt)].filter(Boolean).join(" · ")}
                          </Typography>
                          {collection.hasVoucher && (
                            <Button size="small" onClick={() => void viewVoucher(collection.id)}>{t("Ver voucher")}</Button>
                          )}
                        </Box>
                      ))}
                    </Box>
                  )}
                </TableCell>
                <TableCell>
                  {order.difference === null
                    ? <Typography variant="body2" color="text.disabled" component="span">—</Typography>
                    : <DifferenceChip value={order.difference} currency={order.currency} />}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
    </Box>
  );
}

/** La liquidación de caja de una moneda: registrar el conteo (primer par de ojos) y confirmarlo (segundo). */
function HandInBlock({ companyId, tripId, handIn, canRecord, canConfirm, onApplied }: {
  companyId: string; tripId: string; handIn: CodHandIn; canRecord: boolean; canConfirm: boolean;
  onApplied: (next: CodTripDetail) => void;
}) {
  const [amount, setAmount] = useState("");
  const [notes, setNotes] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const live = handIn.live;
  const money = (value: number) => fmtMoney(value, handIn.currency);

  async function run(action: () => Promise<CodTripDetail>, success: string) {
    setBusy(true);
    setError(null);
    try {
      onApplied(await action());
      notifySuccess(success);
    } catch (failure) {
      setError(describeApiError(failure as ApiError));
    } finally {
      setBusy(false);
    }
  }

  async function record() {
    const handed = amount.trim() === "0" ? 0 : parseMoney(amount);
    if (handed === null) { setError(t("Escribe el monto contado, con dos decimales como mucho.")); return; }
    await run(() => recordCodHandover(companyId, tripId, { currency: handIn.currency, handedAmount: handed, notes: notes.trim() || null }),
      t("Liquidación registrada. Otra persona debe confirmarla."));
  }

  async function confirm() {
    if (!live) return;
    const ok = await confirmDialog({
      title: t("¿Confirmar la liquidación?"),
      text: t("El conductor entregó {{handed}} contra {{expected}} esperados. Confirmar cierra su caja de este viaje.", {
        handed: money(live.handedAmount), expected: money(live.expectedAmount),
      }),
      confirmLabel: t("Confirmar liquidación"),
    });
    if (!ok) return;
    await run(() => confirmCodHandover(companyId, live.id, live.version), t("Liquidación confirmada"));
  }

  async function reject() {
    if (!live) return;
    const reason = await promptDialog({
      title: t("Rechazar la liquidación"), text: t("Se podrá contar de nuevo."), inputLabel: t("Motivo"),
      required: true, maxLength: 500, confirmLabel: t("Rechazar"), dangerous: true,
    });
    if (!reason) return;
    await run(() => rejectCodHandover(companyId, live.id, live.version, reason), t("Liquidación rechazada"));
  }

  return (
    <Box sx={{ border: "1px solid", borderColor: "divider", borderRadius: 2, p: 2, display: "grid", gap: 1.5 }}>
      <Box sx={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 1, flexWrap: "wrap" }}>
        <Typography component="h3" variant="subtitle1" sx={{ fontWeight: 700 }}>
          {t("Liquidación de caja · {{currency}}", { currency: handIn.currency })}
        </Typography>
        {live && <StatusChip label={enumLabel("codHandoverStatus", live.status)} tone={live.status === "CONFIRMED" ? "done" : "inProgress"} />}
      </Box>
      <Typography variant="body2">
        {t("Por rendir según los cobros (efectivo y cheques): {{amount}}", { amount: money(handIn.expectedNow) })}
      </Typography>
      {error && <Alert severity="error">{error}</Alert>}
      {live ? (
        <>
          <Box sx={{ display: "grid", gridTemplateColumns: "repeat(3, minmax(0,1fr))", gap: 1 }}>
            <Fact label={t("Esperado")} value={money(live.expectedAmount)} />
            <Fact label={t("Entregado")} value={money(live.handedAmount)} />
            <Fact label={t("Diferencia")} value={signedMoney(live.difference, handIn.currency)} />
          </Box>
          <Typography variant="caption" color="text.secondary">
            {[t("Contado {{when}}", { when: fmtDateTime(live.recordedAt) }), live.notes,
              live.confirmedAt ? t("Confirmado {{when}}", { when: fmtDateTime(live.confirmedAt) }) : null].filter(Boolean).join(" · ")}
          </Typography>
          {live.status === "PENDING" && canConfirm && (
            <Box sx={{ display: "flex", gap: 1, flexWrap: "wrap", alignItems: "center" }}>
              <Button variant="contained" startIcon={<CheckRounded />} disabled={busy || live.recordedByMe} onClick={() => void confirm()}>
                {t("Confirmar liquidación")}
              </Button>
              <Button color="error" startIcon={<CloseRounded />} disabled={busy} onClick={() => void reject()}>
                {t("Rechazar")}
              </Button>
              {live.recordedByMe && (
                <Typography variant="caption" color="text.secondary">{t("Otra persona debe confirmar: tú registraste el conteo.")}</Typography>
              )}
            </Box>
          )}
        </>
      ) : canRecord ? (
        <Box sx={{ display: "grid", gap: 1, gridTemplateColumns: { xs: "1fr", sm: "160px 1fr auto" }, alignItems: "start" }}>
          <TextField size="small" label={t("Monto contado ({{currency}})", { currency: handIn.currency })} value={amount}
            onChange={(e) => setAmount(e.target.value)} slotProps={{ htmlInput: { inputMode: "decimal" } }} />
          <TextField size="small" label={t("Observación (opcional)")} value={notes} onChange={(e) => setNotes(e.target.value)}
            slotProps={{ htmlInput: { maxLength: 500 } }} />
          <Button variant="contained" disabled={busy} onClick={() => void record()}>{t("Registrar liquidación")}</Button>
        </Box>
      ) : (
        <Typography variant="body2" color="text.secondary">{t("Sin liquidación registrada.")}</Typography>
      )}
      {handIn.history.length > 0 && (
        <Typography variant="caption" color="text.secondary">
          {t("Rechazadas")}: {handIn.history.map((item) => `${money(item.handedAmount)} (${item.rejectionReason ?? ""})`).join(" · ")}
        </Typography>
      )}
    </Box>
  );
}

function Fact({ label, value }: { label: string; value: string }) {
  return (
    <Box>
      <Typography variant="caption" color="text.secondary">{label}</Typography>
      <Typography sx={{ fontWeight: 700, fontVariantNumeric: "tabular-nums" }}>{value}</Typography>
    </Box>
  );
}

/** Un cobro que el conductor no pudo registrar, o una corrección con motivo. */
function OfficeMovementForm({ companyId, detail, onApplied }: {
  companyId: string; detail: CodTripDetail; onApplied: (next: CodTripDetail) => void;
}) {
  const [kind, setKind] = useState<"COLLECTION" | "ADJUSTMENT">("COLLECTION");
  const [orderId, setOrderId] = useState("");
  const [method, setMethod] = useState<CashPaymentMethod>("CASH");
  const [amount, setAmount] = useState("");
  const [text, setText] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const order: CodOrder | undefined = detail.orders.find((candidate) => candidate.orderId === orderId);

  async function submit() {
    setError(null);
    if (!order) { setError(t("Elige el pedido.")); return; }
    const raw = amount.trim().replace(",", ".");
    const negative = kind === "ADJUSTMENT" && raw.startsWith("-");
    const value = parseMoney(negative ? raw.slice(1) : raw);
    if (value === null) { setError(t("Escribe un importe válido, con dos decimales como mucho.")); return; }
    if (kind === "ADJUSTMENT" && text.trim() === "") { setError(t("Una corrección necesita su motivo.")); return; }
    if (kind === "COLLECTION" && !order.stopId) { setError(t("El pedido no tiene parada en este viaje.")); return; }
    setBusy(true);
    try {
      const next = kind === "COLLECTION"
        ? await recordOfficeCollection(companyId, detail.tripId, order.stopId as string, order.orderId, {
          method, amount: value, currency: order.currency, reference: text.trim() || null,
        })
        : await recordCodAdjustment(companyId, detail.tripId, order.orderId, {
          method, amount: negative ? -value : value, reason: text.trim(),
        });
      onApplied(next);
      notifySuccess(kind === "COLLECTION" ? t("Cobro registrado") : t("Corrección registrada"));
      setAmount("");
      setText("");
    } catch (failure) {
      setError(describeApiError(failure as ApiError));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Box sx={{ border: "1px dashed", borderColor: "divider", borderRadius: 2, p: 2, display: "grid", gap: 1.5 }}>
      <Typography component="h3" variant="subtitle1" sx={{ fontWeight: 700 }}>{t("Registrar en oficina")}</Typography>
      <ToggleButtonGroup size="small" exclusive value={kind} onChange={(_e, next) => { if (next) setKind(next); }}>
        <ToggleButton value="COLLECTION">{t("Cobro")}</ToggleButton>
        <ToggleButton value="ADJUSTMENT">{t("Corrección")}</ToggleButton>
      </ToggleButtonGroup>
      {error && <Alert severity="error">{error}</Alert>}
      <Box sx={{ display: "grid", gap: 1, gridTemplateColumns: { xs: "1fr", sm: "1fr 1fr" } }}>
        <TextField select size="small" label={t("Pedido")} value={orderId} onChange={(e) => setOrderId(e.target.value)}>
          {detail.orders.map((candidate) => (
            <MenuItem key={candidate.orderId} value={candidate.orderId}>{candidate.orderNumber ?? candidate.orderId}</MenuItem>
          ))}
        </TextField>
        <TextField select size="small" label={t("Medio de pago")} value={method} onChange={(e) => setMethod(e.target.value as CashPaymentMethod)}>
          {(order && kind === "COLLECTION" ? order.acceptedMethods : [...CASH_PAYMENT_METHODS]).map((candidate) => (
            <MenuItem key={candidate} value={candidate}>{enumLabel("cashPaymentMethod", candidate)}</MenuItem>
          ))}
        </TextField>
        <TextField size="small" label={kind === "ADJUSTMENT" ? t("Importe (negativo resta)") : t("Importe")} value={amount}
          onChange={(e) => setAmount(e.target.value)} slotProps={{ htmlInput: { inputMode: "decimal" } }} />
        <TextField size="small" label={kind === "ADJUSTMENT" ? t("Motivo") : t("Referencia (opcional)")} value={text}
          onChange={(e) => setText(e.target.value)} slotProps={{ htmlInput: { maxLength: kind === "ADJUSTMENT" ? 500 : 100 } }} />
      </Box>
      <Box>
        <Button variant="outlined" disabled={busy} onClick={() => void submit()}>
          {kind === "COLLECTION" ? t("Registrar cobro") : t("Registrar corrección")}
        </Button>
      </Box>
    </Box>
  );
}
