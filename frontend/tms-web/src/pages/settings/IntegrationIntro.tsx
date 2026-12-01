import type { ReactNode } from "react";
import { Alert, Box, Typography } from "@mui/material";

/**
 * La explicación al inicio de cada pestaña de Integraciones: para qué sirve y cuándo se usa, en
 * palabras de operaciones. Va antes que cualquier tabla, porque una tabla de credenciales o de
 * webhooks no se entiende sin saber qué problema resuelve.
 */
export function IntegrationIntro({ icon, title, children, when }: {
  icon: ReactNode;
  title: string;
  children: ReactNode;
  /** «Cuándo usarlo»: ejemplos concretos. */
  when?: ReactNode;
}) {
  return (
    <Alert severity="info" icon={icon} sx={{ mb: 3, "& .MuiAlert-message": { width: "100%" } }}>
      <Typography variant="subtitle2" sx={{ fontWeight: 800, mb: 0.25 }}>{title}</Typography>
      <Typography variant="body2">{children}</Typography>
      {when && (
        <Box sx={{ mt: 0.75 }}>
          <Typography variant="body2" color="text.secondary">{when}</Typography>
        </Box>
      )}
    </Alert>
  );
}
