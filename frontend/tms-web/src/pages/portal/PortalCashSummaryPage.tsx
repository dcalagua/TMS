import { useState, type ReactNode } from "react";
import { useNavigate } from "react-router-dom";
import { Box, Card, CircularProgress, IconButton, Skeleton, TextField, Typography } from "@mui/material";
import { ArrowBackRounded, PointOfSaleRounded, RefreshRounded } from "@mui/icons-material";
import {
  fetchPortalCashSummary, type PortalCashItem, type PortalCashMethods, type PortalCashTotal, type PortalCashTrip,
  type PortalCashTripCurrency,
} from "../../shared/api/portalApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { EmptyState, ErrorState, StatusChip } from "../../shared/ui/components";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDate, formatMoney, fmtTime } from "../../lib/locale";
import { R } from "../../theme";
import { OfflineBanner } from "./OfflineBanner";
import { usePortalQuery } from "./offline/usePortalQuery";
import { describeLoadError } from "./portalReport";
import { PORTAL_BAR_HEIGHT, PORTAL_PAGE_GRID, READABLE_INPUTS, SAFE_AREA } from "./portalUi";

/** El día de hoy en el teléfono, `YYYY-MM-DD`. */
export function localToday(now: Date = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

const portalCashKey = (companyId: string, date: string) => ["portal-cash-summary", companyId, date];

const METHODS: { key: keyof PortalCashMethods; code: string }[] = [
  { key: "cash", code: "CASH" },
  { key: "transfer", code: "TRANSFER" },
  { key: "yapePlin", code: "YAPE_PLIN" },
  { key: "check", code: "CHECK" },
  { key: "credit", code: "CREDIT" },
];

const HANDOVER_TONE: Record<string, "overdue" | "inProgress" | "done"> = {
  NOT_COUNTED: "overdue",
  PENDING: "inProgress",
  CONFIRMED: "done",
};

/**
 * «Mi caja» (V98): lo que el conductor cobró en el día —por moneda y por medio de pago—, lo que tiene
 * que rendir (efectivo y cheques) y si la oficina ya lo contó; viaje por viaje y parada por parada,
 * con lo que aún falta cobrar. Con el rol de transportista, la de todos sus conductores.
 *
 * Solo lectura. TMS registra lo cobrado y lo contado; no mueve dinero (D-01). Sin señal se enseña la
 * última copia leída de ese día, con su hora.
 */
export function PortalCashSummaryPage() {
  const navigate = useNavigate();
  const { selected } = useCompany();
  const companyId = selected?.id ?? "";
  const [date, setDate] = useState(() => localToday());

  const query = usePortalQuery({
    queryKey: portalCashKey(companyId, date),
    companyId,
    snapshotKey: `cash:${date}`,
    fetcher: (signal) => fetchPortalCashSummary(companyId, date, signal),
    enabled: companyId !== "" && date !== "",
    keepPrevious: true,
  });
  const summary = query.data?.data;

  return (
    <Box data-testid="portal-cash-page" sx={{ ...PORTAL_PAGE_GRID, ...READABLE_INPUTS }}>
      <Box sx={{
        position: "sticky", top: `calc(${SAFE_AREA.top} + ${PORTAL_BAR_HEIGHT}px)`, zIndex: 2,
        mx: -2, mt: -2, px: 2, pt: 1, pb: 1.25, bgcolor: "background.default",
        borderBottom: "1px solid", borderColor: "divider", display: "flex", alignItems: "center", gap: 0.5,
      }}>
        <IconButton onClick={() => navigate("/portal")} aria-label={t("Volver")} edge="start" sx={{ width: 48, height: 48 }}>
          <ArrowBackRounded />
        </IconButton>
        <Box sx={{ flex: 1, minWidth: 0 }}>
          <Typography component="h1" sx={{ fontWeight: 800, fontSize: 20, lineHeight: 1.2, display: "flex", alignItems: "center", gap: 0.75 }}>
            <PointOfSaleRounded aria-hidden color="success" />
            {t("Mi caja")}
          </Typography>
          {summary && (
            <Typography color="text.secondary" sx={{ fontSize: 14, fontWeight: 600 }}>
              {summary.scope === "CARRIER" ? t("Todos los conductores · {{date}}", { date: fmtDate(summary.date) }) : fmtDate(summary.date)}
            </Typography>
          )}
        </Box>
        <IconButton onClick={() => void query.refetch()} aria-label={t("Recargar")} disabled={query.isFetching} sx={{ width: 48, height: 48 }}>
          {query.isFetching && !query.isPending ? <CircularProgress size={22} /> : <RefreshRounded />}
        </IconButton>
      </Box>

      <TextField
        type="date" label={t("Día")} value={date} onChange={(event) => { if (event.target.value) setDate(event.target.value); }}
        slotProps={{ inputLabel: { shrink: true }, htmlInput: { max: localToday() } }}
      />

      <OfflineBanner savedAt={query.data?.savedAt ?? null} />

      {query.isPending ? (
        <Box role="status" aria-label={t("Cargando tu caja...")} sx={{ display: "grid", gap: 1.5 }}>
          <Skeleton variant="rounded" height={160} />
          <Skeleton variant="rounded" height={120} />
        </Box>
      ) : query.isError ? (
        <ErrorState message={describeLoadError(query.error)} onRetry={() => void query.refetch()} />
      ) : !summary || (summary.totals.length === 0 && summary.trips.length === 0) ? (
        <EmptyState
          icon={<PointOfSaleRounded />}
          title={t("Nada que cobrar este día")}
          message={t("Aquí verás lo que cobraste en tus viajes del día y lo que tienes que rendir.")}
        />
      ) : (
        <>
          {summary.totals.map((total) => <TotalCard key={total.currency} total={total} />)}
          {summary.trips.map((trip) => <TripCard key={trip.tripId} trip={trip} showDriver={summary.scope === "CARRIER"} />)}
        </>
      )}

      <Typography color="text.secondary" sx={{ fontSize: 13 }}>
        {t("TMS registra lo que cobraste y lo que la oficina contó; no mueve dinero. Entrega el efectivo y los cheques en la liquidación de caja.")}
      </Typography>
    </Box>
  );
}

function Row({ label, children, strong = false, tone }: {
  label: string; children: ReactNode; strong?: boolean; tone?: string;
}) {
  return (
    <Box sx={{ display: "flex", justifyContent: "space-between", alignItems: "baseline", gap: 2, py: 0.5 }}>
      <Typography color="text.secondary" sx={{ fontSize: 15, minWidth: 0, overflowWrap: "anywhere" }}>{label}</Typography>
      <Typography color={tone} sx={{
        fontSize: 15, fontWeight: strong ? 800 : 600, fontVariantNumeric: "tabular-nums", whiteSpace: "nowrap", flexShrink: 0,
      }}>
        {children}
      </Typography>
    </Box>
  );
}

function TotalCard({ total }: { total: PortalCashTotal }) {
  const money = (value: number) => formatMoney(value, total.currency);
  return (
    <Card variant="outlined" component="section" aria-label={t("Total en {{currency}}", { currency: total.currency })}
      sx={{ borderRadius: `${R.lg}px`, p: 2, display: "grid", gap: 1 }}>
      <Box sx={{ display: "flex", justifyContent: "space-between", alignItems: "baseline", gap: 1, flexWrap: "wrap" }}>
        <Typography component="h2" sx={{ fontWeight: 800, fontSize: 17 }}>{t("Cobrado hoy")}</Typography>
        <Typography color="text.secondary" sx={{ fontWeight: 700 }}>{total.currency}</Typography>
      </Box>
      <Typography sx={{ fontWeight: 800, fontSize: 28, fontVariantNumeric: "tabular-nums" }}>{money(total.paid)}</Typography>
      <Box>
        {METHODS.filter(({ key }) => total.byMethod[key] !== 0).map(({ key, code }) => (
          <Row key={key} label={enumLabel("cashPaymentMethod", code)}>{money(total.byMethod[key])}</Row>
        ))}
      </Box>
      <Box sx={{ borderTop: "1px solid", borderColor: "divider", pt: 1 }}>
        <Row label={t("Por rendir (efectivo y cheques)")} strong>{money(total.toHandIn)}</Row>
        <Row label={t("Ya rendido")}>{money(total.handedIn)}</Row>
        <Row label={t("Pendiente de rendir")} strong tone={total.pendingHandIn > 0 ? "warning.main" : "success.main"}>
          {money(total.pendingHandIn)}
        </Row>
        {total.stillToCollect > 0 && (
          <Row label={t("Aún por cobrar")} tone="warning.main">{money(total.stillToCollect)}</Row>
        )}
      </Box>
    </Card>
  );
}

function TripCard({ trip, showDriver }: { trip: PortalCashTrip; showDriver: boolean }) {
  return (
    <Card variant="outlined" component="section" aria-label={t("Viaje {{trip}}", { trip: trip.shipmentNumber })}
      sx={{ borderRadius: `${R.lg}px`, p: 2, display: "grid", gap: 1.25 }}>
      <Box>
        <Typography component="h2" sx={{ fontWeight: 800, fontSize: 17, fontVariantNumeric: "tabular-nums" }}>{trip.shipmentNumber}</Typography>
        <Typography color="text.secondary" sx={{ fontSize: 14 }}>
          {[enumLabel("tripStatus", trip.tripStatus), showDriver ? trip.driverName : null].filter(Boolean).join(" · ")}
        </Typography>
      </Box>
      {trip.currencies.map((currency) => <TripCurrency key={currency.currency} currency={currency} />)}
      {trip.stops.length > 0 && (
        <Box component="ol" aria-label={t("Paradas")} sx={{ listStyle: "none", m: 0, p: 0, display: "grid", gap: 1 }}>
          {trip.stops.map((stop) => (
            <Box component="li" key={stop.stopId} sx={{ borderLeft: "3px solid", borderColor: "divider", pl: 1.25 }}>
              <Typography sx={{ fontWeight: 700, fontSize: 15 }}>
                {[stop.sequence !== null ? t("Parada {{n}}", { n: stop.sequence }) : null, stop.destinationName].filter(Boolean).join(" · ")}
              </Typography>
              <Box component="ul" sx={{ listStyle: "none", m: 0, p: 0, display: "grid", gap: 0.5 }}>
                {stop.items.map((item) => <CashItem key={`${item.kind}-${item.id}`} item={item} />)}
              </Box>
            </Box>
          ))}
        </Box>
      )}
    </Card>
  );
}

function TripCurrency({ currency }: { currency: PortalCashTripCurrency }) {
  const money = (value: number) => formatMoney(value, currency.currency);
  const handover = currency.handover;
  const status = handover?.status ?? "NOT_COUNTED";
  return (
    <Box sx={{ bgcolor: "action.hover", borderRadius: `${R.md}px`, px: 1.5, py: 1 }}>
      <Row label={t("Cobrado ({{currency}})", { currency: currency.currency })} strong>{money(currency.paid)}</Row>
      <Row label={t("Por rendir")}>{money(currency.toHandIn)}</Row>
      {currency.toHandIn > 0 && (
        <Box sx={{ display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap", py: 0.5 }}>
          <StatusChip label={enumLabel("portalCashHandoverStatus", status)} tone={HANDOVER_TONE[status] ?? "neutral"} />
          {handover && status !== "NOT_COUNTED" && (
            <Typography color="text.secondary" sx={{ fontSize: 14, fontVariantNumeric: "tabular-nums" }}>
              {t("Contado {{handed}} de {{expected}}", { handed: money(handover.handedAmount), expected: money(handover.expectedAmount) })}
            </Typography>
          )}
        </Box>
      )}
      {handover && handover.outstanding > 0 && (
        <Row label={t("Falta rendir")} tone="warning.main">{money(handover.outstanding)}</Row>
      )}
      {currency.stillToCollect > 0 && <Row label={t("Aún por cobrar")} tone="warning.main">{money(currency.stillToCollect)}</Row>}
    </Box>
  );
}

function CashItem({ item }: { item: PortalCashItem }) {
  const money = (value: number) => formatMoney(value, item.currency);
  return (
    <Box component="li" sx={{ py: 0.5 }}>
      <Box sx={{ display: "flex", justifyContent: "space-between", gap: 1, alignItems: "baseline" }}>
        <Typography sx={{ fontSize: 15, fontWeight: 600, minWidth: 0, overflowWrap: "anywhere" }}>
          {item.kind === "TASK" ? `${t("Cobro")} · ${item.label}` : item.label}
        </Typography>
        <Typography sx={{ fontSize: 15, fontWeight: 700, fontVariantNumeric: "tabular-nums", whiteSpace: "nowrap" }}
          color={item.remaining > 0 ? "warning.main" : "success.main"}>
          {item.remaining > 0
            ? t("Falta {{remaining}}", { remaining: money(item.remaining) })
            : money(item.collectedHere)}
        </Typography>
      </Box>
      <Typography color="text.secondary" sx={{ fontSize: 13 }}>
        {[item.customerName, item.deliveryResult ? enumLabel("deliveryResult", item.deliveryResult) : null,
          t("Cobrado aquí {{collected}} de {{amount}}", { collected: money(item.collectedHere), amount: money(item.amount) })]
          .filter(Boolean).join(" · ")}
      </Typography>
      {item.collections.length > 0 && (
        <Typography color="text.secondary" sx={{ fontSize: 13, fontVariantNumeric: "tabular-nums" }}>
          {item.collections.map((collection) => [
            enumLabel("cashPaymentMethod", collection.method), money(collection.amount), collection.reference,
            fmtTime(collection.collectedAt),
          ].filter(Boolean).join(" ")).join(" · ")}
        </Typography>
      )}
    </Box>
  );
}
