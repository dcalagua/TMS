import { useEffect, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Link, useParams } from "react-router-dom";
import { Box, Button, Typography } from "@mui/material";
import { ArrowBackRounded, PlayCircleRounded, PrintRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import {
  downloadDeliveryEvidence, fetchTripEvents, type OrderDeliveryView, type TransportEventView,
} from "../../shared/api/planningApi";
import { describeApiError } from "../../shared/api/problemMessages";
import { useCompany } from "../../shared/company/CompanyContext";
import { ErrorState, LoadingState } from "../../shared/ui/components";
import { VideoPlayerDialog } from "../../shared/ui/VideoPlayerDialog";
import { enumLabel } from "../../lib/enums";
import { t } from "../../lib/i18n";
import { fmtDateTime, fmtNumber, fmtQuantity } from "../../lib/locale";
import { useTripDetail } from "./tripQueries";

/** Las imágenes de una entrega, como object URLs; se liberan al salir. */
function useEvidenceImages(companyId: string, tripId: string, deliveries: OrderDeliveryView[]) {
  const [images, setImages] = useState<Record<string, string>>({});
  const [done, setDone] = useState(false);
  const wanted = useMemo(() => deliveries.flatMap((delivery) => delivery.evidence
    .filter((evidence) => evidence.contentType.startsWith("image/"))
    .map((evidence) => ({ deliveryId: delivery.id, evidenceId: evidence.id }))), [deliveries]);

  useEffect(() => {
    let active = true;
    const urls: string[] = [];
    void Promise.all(wanted.map(async ({ deliveryId, evidenceId }) => {
      try {
        const file = await downloadDeliveryEvidence(companyId, tripId, deliveryId, evidenceId);
        const url = URL.createObjectURL(file.blob);
        urls.push(url);
        return [evidenceId, url] as const;
      } catch {
        return null;
      }
    })).then((pairs) => {
      if (!active) return;
      setImages(Object.fromEntries(pairs.filter((pair): pair is readonly [string, string] => pair !== null)));
      setDone(true);
    });
    return () => { active = false; urls.forEach((url) => URL.revokeObjectURL(url)); };
  }, [companyId, tripId, wanted]);

  return { images, done: done || wanted.length === 0 };
}

/**
 * `/trips/:tripId/stops/:stopId/pod`: la «Constancia de entrega» de una parada, lista para imprimir
 * o guardar como PDF desde el navegador (V82). Lo que el transportista registró en la puerta: cada
 * pedido con su resultado, quién recibió, las horas, dónde marcó la llegada, las fotos y la firma.
 * Fuera del armazón de la oficina, como la hoja de ruta: lo que se ve es lo que sale en el papel.
 */
export function StopPodPrintPage() {
  const { tripId = "", stopId = "" } = useParams<{ tripId: string; stopId: string }>();
  const { selected } = useCompany();
  const companyId = selected?.id ?? "";
  const [printedAt] = useState(() => new Date());
  /** V88: el video que se está viendo en pantalla. En papel solo queda la línea «Video adjunto». */
  const [watching, setWatching] = useState<{ deliveryId: string; evidenceId: string; name: string } | null>(null);
  const tripQuery = useTripDetail(companyId, tripId);
  const eventsQuery = useQuery({
    queryKey: ["trip-events", companyId, tripId],
    queryFn: ({ signal }) => fetchTripEvents(companyId, tripId, signal),
    enabled: companyId !== "" && tripId !== "",
    retry: false,
  });

  const detail = tripQuery.data;
  const stop = detail?.stops.find((candidate) => candidate.id === stopId) ?? null;
  const deliveries = useMemo(
    () => (detail?.deliveries ?? []).filter((delivery) => delivery.tripStopId === stopId),
    [detail, stopId],
  );
  const { images, done } = useEvidenceImages(companyId, tripId, deliveries);

  if (tripQuery.isPending) return <LoadingState label={t("Preparando la constancia...")} />;
  if (tripQuery.isError || !detail) return <ErrorState message={describeApiError(tripQuery.error as ApiError)} />;
  if (!stop) return <ErrorState message={t("La parada no pertenece a este viaje.")} />;

  const arrival: TransportEventView | undefined = (eventsQuery.data ?? [])
    .find((event) => event.tripStopId === stopId && event.eventType === "ARRIVED_AT_STOP");
  const trip = detail.trip;
  const cell = { border: "1px solid #999", p: "4px 6px", fontSize: 12, verticalAlign: "top" } as const;

  return (
    <Box sx={{ bgcolor: "#e9e9e9", minHeight: "100vh", py: { xs: 0, sm: 3 }, "@media print": { bgcolor: "#fff", py: 0 } }}>
      <Box sx={{
        maxWidth: "210mm", mx: "auto", mb: 2, px: { xs: 2, sm: 0 }, pt: { xs: 2, sm: 0 },
        display: "flex", gap: 1, alignItems: "center", "@media print": { display: "none" },
      }}>
        <Button component={Link} to={`/trips/${tripId}`} startIcon={<ArrowBackRounded />} color="inherit">
          {t("Volver al viaje")}
        </Button>
        <Box sx={{ flex: 1 }} />
        {!done && <Typography variant="body2" color="text.secondary">{t("Cargando fotos...")}</Typography>}
        <Button variant="contained" startIcon={<PrintRounded />} onClick={() => window.print()} disabled={!done}>
          {t("Imprimir / Guardar PDF")}
        </Button>
      </Box>

      <Box component="article" aria-label={t("Constancia de entrega")} sx={{
        width: "210mm", maxWidth: "100%", minHeight: "297mm", mx: "auto", bgcolor: "#fff", color: "#111",
        p: "14mm", boxSizing: "border-box", boxShadow: "0 2px 12px rgba(0,0,0,.15)",
        "@media print": { boxShadow: "none", p: "10mm", width: "auto", minHeight: 0 },
      }}>
        <Box sx={{ display: "flex", justifyContent: "space-between", borderBottom: "2px solid #111", pb: 1, mb: 2 }}>
          <Box>
            <Typography sx={{ fontSize: 20, fontWeight: 800 }}>{t("Constancia de entrega")}</Typography>
            <Typography sx={{ fontSize: 12 }}>{selected?.name ?? ""}</Typography>
          </Box>
          <Box sx={{ textAlign: "right" }}>
            <Typography sx={{ fontSize: 14, fontWeight: 800 }}>{trip.shipmentNumber}</Typography>
            <Typography sx={{ fontSize: 12 }}>{t("Parada {{n}}", { n: stop.sequence })}</Typography>
          </Box>
        </Box>

        <Box component="table" sx={{ width: "100%", borderCollapse: "collapse", mb: 2 }}>
          <tbody>
            <tr><Box component="th" sx={{ ...cell, textAlign: "left", width: "28%" }}>{t("Cliente / destino")}</Box>
              <Box component="td" sx={cell}>{stop.destinationName ?? stop.destinationCode ?? ""}{stop.address ? ` · ${stop.address}` : ""}</Box></tr>
            <tr><Box component="th" sx={{ ...cell, textAlign: "left" }}>{t("Vehículo / conductor")}</Box>
              <Box component="td" sx={cell}>{[trip.vehicleLicensePlate, trip.driverName, trip.carrierName].filter(Boolean).join(" · ")}</Box></tr>
            <tr><Box component="th" sx={{ ...cell, textAlign: "left" }}>{t("Llegada / salida")}</Box>
              <Box component="td" sx={cell}>
                {[stop.actualArrivalAt ? `${t("Llegada")} ${fmtDateTime(stop.actualArrivalAt)}` : null,
                  stop.actualDepartureAt ? `${t("Salida")} ${fmtDateTime(stop.actualDepartureAt)}` : null]
                  .filter(Boolean).join(" · ") || "—"}
              </Box></tr>
            <tr><Box component="th" sx={{ ...cell, textAlign: "left" }}>{t("Ubicación")}</Box>
              <Box component="td" sx={cell}>
                {stop.latitude !== null && stop.longitude !== null
                  ? `${fmtNumber(stop.latitude, { maximumFractionDigits: 6 })}, ${fmtNumber(stop.longitude, { maximumFractionDigits: 6 })}`
                  : t("Destino sin coordenadas")}
                {arrival?.distanceToStopKm != null
                  && ` · ${t("Llegada marcada a {{km}} km del destino", { km: fmtNumber(arrival.distanceToStopKm, { maximumFractionDigits: 2 }) })}`}
              </Box></tr>
          </tbody>
        </Box>

        {deliveries.length === 0 ? (
          <Typography sx={{ fontSize: 13 }}>{t("Aún no hay entregas registradas en esta parada.")}</Typography>
        ) : deliveries.map((delivery) => {
          const photos = delivery.evidence.filter((evidence) => evidence.evidenceType === "PHOTO");
          const signature = delivery.evidence.find((evidence) => evidence.evidenceType === "SIGNATURE");
          const videos = delivery.evidence.filter((evidence) => evidence.evidenceType === "VIDEO");
          return (
            <Box key={delivery.id} sx={{ border: "1px solid #999", p: 1.5, mb: 2, breakInside: "avoid" }}>
              <Box sx={{ display: "flex", justifyContent: "space-between", mb: 1 }}>
                <Typography sx={{ fontSize: 14, fontWeight: 800 }}>{t("Pedido")} {delivery.orderNumber ?? ""}</Typography>
                <Typography sx={{ fontSize: 14, fontWeight: 800 }}>{enumLabel("deliveryResult", delivery.result)}</Typography>
              </Box>
              <Typography sx={{ fontSize: 12 }}>
                {[delivery.deliveredAt ? `${t("Entregado")} ${fmtDateTime(delivery.deliveredAt)}` : null,
                  `${t("Registrado")} ${fmtDateTime(delivery.recordedAt)}`,
                  delivery.source === "CARRIER_PORTAL" ? t("desde el portal del transportista") : t("por la oficina"),
                  delivery.recordedByName].filter(Boolean).join(" · ")}
              </Typography>
              <Typography sx={{ fontSize: 12 }}>
                {t("Recibió")}: {delivery.receiverName ?? "—"}{delivery.receiverDocument ? ` · ${t("Doc.")} ${delivery.receiverDocument}` : ""}
              </Typography>
              {delivery.quantities && (
                <Typography sx={{ fontSize: 12 }}>
                  {t("Entregado")}: {fmtQuantity(delivery.quantities.deliveredWeightKg ?? 0)} kg
                  {delivery.quantities.refusedWeightKg ? ` · ${t("Rechazado")}: ${fmtQuantity(delivery.quantities.refusedWeightKg)} kg` : ""}
                </Typography>
              )}
              {(delivery.lines ?? []).filter((line) => line.quantityRefused > 0).map((line) => (
                <Typography key={line.orderLineId} sx={{ fontSize: 12 }}>
                  {t("Rechazó")} {fmtQuantity(line.quantityRefused)} {line.uom} {line.materialCode ?? ""}{line.notes ? ` · ${line.notes}` : ""}
                </Typography>
              ))}
              {delivery.notes && <Typography sx={{ fontSize: 12, fontStyle: "italic" }}>{delivery.notes}</Typography>}
              {photos.length > 0 && (
                <Box sx={{ display: "grid", gridTemplateColumns: "repeat(3, 1fr)", gap: 1, mt: 1 }}>
                  {photos.map((photo) => images[photo.id] ? (
                    <Box key={photo.id} component="img" src={images[photo.id]} alt={t("Foto de la entrega")}
                      sx={{ width: "100%", height: "45mm", objectFit: "cover", border: "1px solid #ccc" }} />
                  ) : null)}
                </Box>
              )}
              {videos.map((video) => (
                <Box key={video.id} sx={{ mt: 1, display: "flex", alignItems: "center", gap: 1, flexWrap: "wrap" }}>
                  <Typography sx={{ fontSize: 12 }}>
                    <Box component="span" sx={{ fontWeight: 800 }}>{t("Video adjunto")}</Box>
                    {` · ${video.originalFilename ?? video.contentType} · ${fmtDateTime(video.uploadedAt)} · `}
                    {t("Video adjunto: no se imprime. Míralo en TMS desde el viaje.")}
                  </Typography>
                  <Button size="small" startIcon={<PlayCircleRounded />} sx={{ "@media print": { display: "none" } }}
                    onClick={() => setWatching({ deliveryId: delivery.id, evidenceId: video.id,
                      name: video.originalFilename ?? `video-${video.id}` })}>
                    {t("Ver video")}
                  </Button>
                </Box>
              ))}
              <Box sx={{ mt: 1.5, display: "flex", gap: 2, alignItems: "flex-end" }}>
                <Box sx={{ width: "70mm", borderBottom: "1px solid #111", minHeight: "25mm", display: "grid", placeItems: "end center" }}>
                  {signature && images[signature.id]
                    ? <Box component="img" src={images[signature.id]} alt={t("Firma del cliente")} sx={{ maxWidth: "100%", maxHeight: "25mm" }} />
                    : null}
                </Box>
                <Typography sx={{ fontSize: 11 }}>
                  {signature ? t("Firma del cliente") : t("Sin firma registrada")}
                  {delivery.receiverName ? ` · ${delivery.receiverName}` : ""}
                </Typography>
              </Box>
            </Box>
          );
        })}

        <Typography sx={{ fontSize: 10, color: "#555", mt: 2 }}>
          {t("Impreso el {{when}} desde TMS by EBIM. Las fotos y la firma son las registradas en el sistema.", { when: fmtDateTime(printedAt) })}
        </Typography>
      </Box>
      {watching && (
        <VideoPlayerDialog
          title={t("Video de la entrega")} fallbackName={watching.name} onClose={() => setWatching(null)}
          load={() => downloadDeliveryEvidence(companyId, tripId, watching.deliveryId, watching.evidenceId)}
        />
      )}
    </Box>
  );
}
