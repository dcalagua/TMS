/**
 * Videos como evidencia (V88, ADR-020 addendum): los límites que el teléfono aplica antes de subir
 * nada. El servidor manda - mira los primeros bytes y aplica `tms.storage.evidence.max-video-size` -,
 * pero enterarse en la puerta del cliente, antes de esperar a que suban 40 MB, es lo útil.
 */

/** El límite del servidor por defecto (`tms.storage.evidence.max-video-size`). */
export const MAX_VIDEO_BYTES = 30 * 1024 * 1024;

/**
 * Lo que la cola sin señal guarda de un video. IndexedDB en un Android de gama baja tiene una cuota
 * pequeña y compartida con las fotos y las copias de los viajes: un video de 30 MB por cada entrega
 * pendiente podría desalojar el resto de la cola. Con señal el límite es el del servidor.
 */
export const MAX_OFFLINE_VIDEO_BYTES = 15 * 1024 * 1024;

/** Los contenedores que acepta el servidor; un video sin tipo declarado se deja pasar (lo mira él). */
const VIDEO_TYPES = ["video/mp4", "video/webm", "video/quicktime"];

export type VideoProblem = "type" | "size" | "offlineSize";

/**
 * Por qué no se puede enviar este video, o `null`.
 *
 * @param willQueue si se va a guardar en el teléfono (sin señal, o detrás de otra acción en cola)
 */
export function videoProblem(file: Blob, willQueue: boolean): VideoProblem | null {
  const type = file.type.split(";")[0].trim().toLowerCase();
  if (type !== "" && !VIDEO_TYPES.includes(type) && !type.startsWith("video/")) return "type";
  if (file.size === 0) return "type";
  if (file.size > MAX_VIDEO_BYTES) return "size";
  if (willQueue && file.size > MAX_OFFLINE_VIDEO_BYTES) return "offlineSize";
  return null;
}

/** «12,4 MB». */
export function fmtMegabytes(bytes: number): string {
  return `${(bytes / (1024 * 1024)).toLocaleString("es", { maximumFractionDigits: 1 })} MB`;
}
