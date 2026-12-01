import { useState } from "react";
import { useSearchParams } from "react-router-dom";
import { useQueryClient } from "@tanstack/react-query";
import { Box, Button, Paper, Stack, Typography } from "@mui/material";
import {
  AutoAwesomeRounded, BadgeRounded, FactCheckRounded, Inventory2Rounded, LocalShippingRounded, PlaceRounded,
  StorefrontRounded, TuneRounded, VisibilityOffRounded,
} from "@mui/icons-material";
import type { ReactNode } from "react";
import type { SmartImportTarget } from "../../shared/api/smartImportApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { PageHeader } from "../../shared/ui/components";
import { AI_ACCENT } from "../../shared/ui/AiInsightCard";
import { t } from "../../lib/i18n";
import { SmartImportWizard } from "./smartImport/SmartImportWizard";
import { TARGETS } from "./smartImport/smartImportModel";

const ICONS: Record<SmartImportTarget, ReactNode> = {
  CUSTOMERS: <StorefrontRounded />,
  LOCATIONS: <PlaceRounded />,
  VEHICLES: <LocalShippingRounded />,
  DRIVERS: <BadgeRounded />,
  ORDERS: <Inventory2Rounded />,
};

const PROMISES: { icon: ReactNode; title: string; text: string }[] = [
  { icon: <AutoAwesomeRounded />, title: "La IA propone",
    text: "Lee los encabezados de su archivo y sugiere qué columna va a cada campo, con su nivel de confianza." },
  { icon: <FactCheckRounded />, title: "TMS valida",
    text: "Cada fila pasa por las mismas reglas que un registro hecho a mano: duplicados, formatos, referencias." },
  { icon: <TuneRounded />, title: "Usted confirma",
    text: "Ajusta el mapeo, corrige filas en la vista previa y elige qué importar. Nada se crea sin su clic." },
  { icon: <VisibilityOffRounded />, title: "Sus datos no salen",
    text: "La IA solo ve encabezados y ejemplos enmascarados. Sin IA, los presets hacen el mapeo igual." },
];

/**
 * «Importación inteligente» en Maestros: la puerta para traer los maestros de otro sistema
 * (Drivin, una hoja de Excel...) en una tarde. Cada tarjeta abre el asistente con ese maestro; el
 * orden sugerido es el de las dependencias: primero lugares y flota, después pedidos.
 */
export function SmartImportPage() {
  const { selected, hasPermission } = useCompany();
  const queryClient = useQueryClient();
  const [params, setParams] = useSearchParams();
  const requested = params.get("target") as SmartImportTarget | null;
  const [open, setOpen] = useState<SmartImportTarget | null>(
    requested && TARGETS.some((option) => option.value === requested) ? requested : null);
  const companyId = selected?.id ?? "";

  function close() {
    setOpen(null);
    if (params.has("target")) setParams({}, { replace: true });
  }

  return (
    <>
      <PageHeader
        icon={<AutoAwesomeRounded />}
        title={t("Importación inteligente")}
        subtitle={t("Traiga sus clientes, flota, conductores y pedidos desde Drivin u otro sistema, con su propio archivo.")}
      />

      <Paper variant="outlined" sx={{ p: { xs: 2, md: 2.5 }, mb: 3, borderColor: AI_ACCENT }}>
        <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr", sm: "1fr 1fr", lg: "repeat(4, 1fr)" } }}>
          {PROMISES.map((promise) => (
            <Stack key={promise.title} direction="row" spacing={1.25} sx={{ alignItems: "flex-start" }}>
              <Box sx={{ color: AI_ACCENT, display: "flex", mt: 0.25 }}>{promise.icon}</Box>
              <Box>
                <Typography sx={{ fontWeight: 700 }}>{t(promise.title)}</Typography>
                <Typography variant="body2" color="text.secondary">{t(promise.text)}</Typography>
              </Box>
            </Stack>
          ))}
        </Box>
      </Paper>

      <Typography variant="subtitle2" component="h2" sx={{ mb: 1.25 }}>
        {t("¿Qué quiere importar? Orden sugerido: clientes y ubicaciones, flota, conductores y, al final, pedidos.")}
      </Typography>
      <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr", sm: "1fr 1fr", lg: "repeat(3, 1fr)" } }}>
        {TARGETS.map((option) => {
          const allowed = hasPermission(option.permission);
          return (
            <Paper key={option.value} variant="outlined" sx={{ p: 2, display: "flex", flexDirection: "column", gap: 1 }}>
              <Stack direction="row" spacing={1} sx={{ alignItems: "center" }}>
                <Box sx={{ color: "primary.main", display: "flex" }}>{ICONS[option.value]}</Box>
                <Typography sx={{ fontWeight: 700 }}>{t(option.label)}</Typography>
              </Stack>
              <Typography variant="body2" color="text.secondary" sx={{ flex: 1 }}>{t(option.description)}</Typography>
              <Box>
                <Button variant={option.value === "CUSTOMERS" ? "contained" : "outlined"} size="small"
                  disabled={!allowed || !companyId} onClick={() => setOpen(option.value)}
                  aria-label={t("Importar {{what}}", { what: t(option.many) })}>
                  {allowed ? t("Importar") : t("Sin permiso")}
                </Button>
              </Box>
            </Paper>
          );
        })}
      </Box>

      {open && companyId && (
        <SmartImportWizard
          companyId={companyId}
          initialTarget={open}
          onClose={close}
          onImported={() => { void queryClient.invalidateQueries(); }}
        />
      )}
    </>
  );
}
