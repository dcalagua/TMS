import { useEffect, useRef, useState, type FormEvent } from "react";
import { Alert, Box, Button, TextField, Typography } from "@mui/material";
import { KeyboardRounded, QrCodeScannerRounded } from "@mui/icons-material";
import { t } from "../../lib/i18n";
import { PortalSheet } from "./PortalSheet";

/**
 * Escanear la etiqueta del bulto o la guía (QR o código de barras) con la cámara del teléfono.
 *
 * Primero el lector del propio navegador (`BarcodeDetector`: Chrome en Android, sin descargar nada);
 * donde no existe (Safari en iPhone, Firefox) se carga ZXing en ese momento, nunca antes. Sin cámara,
 * sin permiso o sin HTTPS queda siempre escribir el código a mano: el buscador no depende de la cámara.
 */

interface DetectedBarcode { rawValue: string }
interface BarcodeDetectorLike { detect(source: HTMLVideoElement): Promise<DetectedBarcode[]> }
type BarcodeDetectorCtor = new (options?: { formats?: string[] }) => BarcodeDetectorLike;

const FORMATS = ["qr_code", "code_128", "code_39", "code_93", "ean_13", "ean_8", "itf", "data_matrix", "pdf417", "codabar", "upc_a"];

function nativeDetector(): BarcodeDetectorCtor | null {
  const ctor = (globalThis as { BarcodeDetector?: BarcodeDetectorCtor }).BarcodeDetector;
  return typeof ctor === "function" ? ctor : null;
}

export function ScanCodeSheet({ onClose, onCode }: { onClose: () => void; onCode: (code: string) => void }) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const [cameraError, setCameraError] = useState<string | null>(null);
  const [starting, setStarting] = useState(true);
  const [manual, setManual] = useState("");
  const doneRef = useRef(false);
  // La cámara se abre una vez: un `onCode` nuevo en cada render del padre no la reinicia.
  const onCodeRef = useRef(onCode);
  useEffect(() => { onCodeRef.current = onCode; }, [onCode]);

  useEffect(() => {
    let cancelled = false;
    let stopScan: (() => void) | null = null;

    function deliver(code: string) {
      if (doneRef.current || cancelled || code.trim() === "") return;
      doneRef.current = true;
      try { navigator.vibrate?.(80); } catch { /* sin vibración */ }
      onCodeRef.current(code.trim());
    }

    async function start() {
      const video = videoRef.current;
      if (!video) return;
      if (!navigator.mediaDevices?.getUserMedia) {
        setCameraError(t("Este navegador no da acceso a la cámara. Escribe el código abajo."));
        setStarting(false);
        return;
      }
      const constraints: MediaStreamConstraints = { video: { facingMode: { ideal: "environment" } }, audio: false };
      const Native = nativeDetector();
      try {
        if (Native) {
          const stream = await navigator.mediaDevices.getUserMedia(constraints);
          if (cancelled) { stream.getTracks().forEach((track) => track.stop()); return; }
          video.srcObject = stream;
          await video.play();
          setStarting(false);
          const detector = new Native({ formats: FORMATS });
          let timer = 0;
          const tick = async () => {
            if (cancelled || doneRef.current) return;
            try {
              const found = await detector.detect(video);
              if (found[0]?.rawValue) { deliver(found[0].rawValue); return; }
            } catch { /* un cuadro ilegible no es un error */ }
            timer = window.setTimeout(() => void tick(), 180);
          };
          void tick();
          stopScan = () => { window.clearTimeout(timer); stream.getTracks().forEach((track) => track.stop()); };
        } else {
          const { BrowserMultiFormatReader } = await import("@zxing/browser");
          if (cancelled) return;
          const reader = new BrowserMultiFormatReader();
          const controls = await reader.decodeFromConstraints(constraints, video, (result) => {
            if (result) deliver(result.getText());
          });
          if (cancelled) { controls.stop(); return; }
          setStarting(false);
          stopScan = () => controls.stop();
        }
      } catch (error) {
        const name = (error as { name?: string })?.name;
        setCameraError(name === "NotAllowedError"
          ? t("No se dio permiso para usar la cámara. Actívalo en el navegador o escribe el código abajo.")
          : t("No se pudo abrir la cámara. Escribe el código abajo."));
        setStarting(false);
      }
    }

    void start();
    return () => { cancelled = true; stopScan?.(); };
  }, []);

  function submitManual(event: FormEvent) {
    event.preventDefault();
    if (manual.trim() !== "") { doneRef.current = true; onCode(manual.trim()); }
  }

  return (
    <PortalSheet
      labelId="portal-scan-title"
      title={t("Escanear pedido o guía")}
      subtitle={t("Apunta la cámara al QR o al código de barras de la etiqueta.")}
      onClose={onClose}
    >
      <Box sx={{ display: "grid", gap: 2, p: 2, overflowY: "auto" }}>
        {cameraError ? (
          <Alert severity="info" icon={<QrCodeScannerRounded />} sx={{ fontSize: 15 }}>{cameraError}</Alert>
        ) : (
          <Box sx={{
            position: "relative", borderRadius: 3, overflow: "hidden", bgcolor: "#000", aspectRatio: "4 / 3",
            display: "grid", placeItems: "center",
          }}>
            <Box component="video" ref={videoRef} muted playsInline autoPlay
              sx={{ width: "100%", height: "100%", objectFit: "cover" }} />
            {/* El marco donde va la etiqueta: el conductor sabe dónde poner el código. */}
            <Box aria-hidden sx={{
              position: "absolute", inset: "22% 12%", border: "3px solid", borderColor: "primary.light",
              borderRadius: 2, boxShadow: "0 0 0 2000px rgba(0,0,0,.35)",
            }} />
            {starting && (
              <Typography sx={{ position: "absolute", color: "#fff", fontWeight: 700 }}>{t("Abriendo la cámara...")}</Typography>
            )}
          </Box>
        )}

        <Box component="form" onSubmit={submitManual} sx={{ display: "grid", gap: 1 }}>
          <TextField
            label={t("O escribe el código")} placeholder={t("Pedido, guía o referencia")}
            value={manual} onChange={(event) => setManual(event.target.value)}
            slotProps={{ htmlInput: { autoCapitalize: "characters", autoCorrect: "off", spellCheck: false } }}
            fullWidth
          />
          <Button type="submit" variant="contained" startIcon={<KeyboardRounded />} disabled={manual.trim() === ""}
            sx={{ minHeight: 48, fontWeight: 800, textTransform: "none", fontSize: 16 }}>
            {t("Buscar este código")}
          </Button>
        </Box>
      </Box>
    </PortalSheet>
  );
}
