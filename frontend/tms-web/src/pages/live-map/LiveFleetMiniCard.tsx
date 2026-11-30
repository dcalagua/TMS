import { useQuery } from "@tanstack/react-query";
import { useMemo } from "react";
import { Link } from "react-router-dom";
import { Box, Button, Stack, Typography } from "@mui/material";
import { SatelliteAltRounded } from "@mui/icons-material";
import { fetchLiveFleet, liveFleetKey } from "../../shared/api/liveFleetApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { LiveFleetMap } from "../../shared/maps/LiveFleetMap";
import { AppCard } from "../../shared/ui/components";
import { t } from "../../lib/i18n";
import { LIVE_STATE_COLOR, LIVE_STATE_LABEL, LIVE_STATE_ORDER, countByState, toMapVehicles } from "./liveMap";

/**
 * La flota en ruta en pequeño, en la torre de control (ADR-033): los camiones de colores y cuántos
 * hay en cada estado, con el acceso al mapa en vivo. Comparte consulta con la pantalla grande (la
 * misma clave), y si falla desaparece: perderla no puede tumbar la vista del día.
 */
export function LiveFleetMiniCard() {
  const { selected, hasCapability } = useCompany();
  const companyId = selected?.id ?? "";
  const allowed = hasCapability("TRANSPORT_MONITOR_VIEW");
  const query = useQuery({
    queryKey: liveFleetKey(companyId),
    queryFn: ({ signal }) => fetchLiveFleet(companyId, signal),
    enabled: allowed && companyId !== "",
    retry: false,
    refetchInterval: (q) => (q.state.data?.refreshSeconds ?? 25) * 1000,
  });
  const vehicles = useMemo(() => query.data?.vehicles ?? [], [query.data]);
  const mapVehicles = useMemo(() => toMapVehicles(vehicles), [vehicles]);
  const counts = useMemo(() => countByState(vehicles), [vehicles]);

  if (!allowed || !query.data) return null;

  return (
    <AppCard
      title={<Stack sx={{ alignItems: "center" }} direction="row" spacing={1}><SatelliteAltRounded fontSize="small" /><span>{t("Flota en ruta")}</span></Stack>}
      actions={<Button component={Link} to="/live-map" size="small">{t("Abrir mapa en vivo")}</Button>}
    >
      <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "1fr", md: "1fr 220px" } }}>
        <LiveFleetMap vehicles={mapVehicles} compact height={260} />
        <Stack sx={{ justifyContent: "center" }} spacing={0.75}>
          <Typography variant="h4" sx={{ fontWeight: 800 }}>{vehicles.length}</Typography>
          <Typography variant="caption" color="text.secondary">{t("Vehículos en ruta")}</Typography>
          {LIVE_STATE_ORDER.map((state) => (
            <Stack sx={{ alignItems: "center" }} key={state} direction="row" spacing={1}>
              <Box aria-hidden sx={{ width: 10, height: 10, borderRadius: "50%", bgcolor: LIVE_STATE_COLOR[state] }} />
              <Typography variant="body2" sx={{ flex: 1 }}>{t(LIVE_STATE_LABEL[state])}</Typography>
              <Typography variant="body2" sx={{ fontWeight: 800 }}>{counts[state]}</Typography>
            </Stack>
          ))}
        </Stack>
      </Box>
    </AppCard>
  );
}
