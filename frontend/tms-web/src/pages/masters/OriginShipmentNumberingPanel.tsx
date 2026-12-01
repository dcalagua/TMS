import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { Alert, Box, Button, Chip, TextField, Typography } from "@mui/material";
import { SaveRounded } from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import { describeApiError } from "../../shared/api/problemMessages";
import {
  fetchOriginShipmentNumbering, NUMBER_PREFIX_PATTERN, setOriginShipmentPrefix,
} from "../../shared/api/numberingApi";
import { t } from "../../lib/i18n";

interface OriginShipmentNumberingPanelProps {
  companyId: string;
  originId: string;
  canManage: boolean;
}

/**
 * «Numeración de envíos» de un origen (V94, ADR-042): el prefijo con que este almacén numera sus
 * envíos y el próximo número, con un contador propio e independiente de los demás orígenes. Se
 * guarda por su cuenta, como el calendario de servicio.
 */
export function OriginShipmentNumberingPanel({ companyId, originId, canManage }: OriginShipmentNumberingPanelProps) {
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: ["origin-shipment-numbering", companyId],
    queryFn: ({ signal }) => fetchOriginShipmentNumbering(companyId, signal),
    enabled: Boolean(companyId),
  });
  const current = query.data?.find((row) => row.originId === originId) ?? null;
  const [prefix, setPrefix] = useState("");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    if (current) setPrefix(current.prefix);
  }, [current]);

  const valid = NUMBER_PREFIX_PATTERN.test(prefix);
  const changed = prefix.toUpperCase() !== (current?.prefix ?? "");

  async function save() {
    setError(null);
    setSaved(false);
    setSaving(true);
    try {
      await setOriginShipmentPrefix(companyId, originId, prefix.trim().toUpperCase());
      await queryClient.invalidateQueries({ queryKey: ["origin-shipment-numbering", companyId] });
      setSaved(true);
    } catch (failure) {
      setError(describeApiError(failure as ApiError));
    } finally {
      setSaving(false);
    }
  }

  if (query.isError) {
    return <Alert severity="error">{describeApiError(query.error as ApiError)}</Alert>;
  }

  return (
    <Box sx={{ display: "grid", gap: 1.25 }}>
      <Box sx={{ display: "flex", gap: 1, alignItems: "center", flexWrap: "wrap" }}>
        <Typography variant="body2" color="text.secondary">{t("Próximo número")}:</Typography>
        {current
          ? <Chip size="small" color="primary" label={current.nextNumber} sx={{ fontWeight: 700 }} className="tnum" />
          : <Chip size="small" variant="outlined" label={t("Numeración de la empresa")} />}
      </Box>
      {canManage && (
        <Box sx={{ display: "flex", gap: 1, alignItems: "flex-start", flexWrap: "wrap" }}>
          <TextField
            label={t("Prefijo de envío")} size="small" placeholder="CAL-" value={prefix}
            onChange={(event) => { setPrefix(event.target.value.toUpperCase()); setSaved(false); }}
            error={prefix !== "" && !valid}
            helperText={prefix !== "" && !valid ? t("Una letra, hasta cinco letras o dígitos y un guion, p. ej. CAL-") : t("Contador propio de este origen")}
            sx={{ width: 220 }}
          />
          <Button variant="outlined" startIcon={<SaveRounded />} disabled={!valid || !changed || saving} onClick={() => void save()} sx={{ mt: 0.25 }}>
            {saving ? t("Guardando...") : t("Guardar prefijo")}
          </Button>
        </Box>
      )}
      {saved && <Alert severity="success">{t("Prefijo guardado. Los próximos envíos de este origen usarán su propia numeración.")}</Alert>}
      {error && <Alert severity="error">{error}</Alert>}
    </Box>
  );
}
