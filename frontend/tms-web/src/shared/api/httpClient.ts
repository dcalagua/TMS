import { appEnv } from "../config/env";
import { noteNetworkFailure, noteNetworkSuccess } from "./connectivity";

/** Nombres de cabecera del contrato de API. En un solo sitio para que un renombrado no se
 * desincronice entre el cliente, la capa de auth y los tests. */
export const COMPANY_ID_HEADER = "X-Company-Id";
export const CORRELATION_ID_HEADER = "X-Correlation-Id";

/** Los valores de `code` que documenta el backend (API_CONVENTIONS §4.1). */
export type ProblemCode =
  | "unauthenticated"
  | "invalid-token"
  | "principal-not-provisioned"
  | "company-scope-required"
  | "company-scope-invalid"
  | "company-scope-forbidden"
  /** El contrato comercial de la organización (EBIM MasterAdmin) no permite operar ahora. No es un permiso. */
  | "commercial-access-suspended"
  /**
   * ADR-021: EBIM MasterAdmin suspendió la operación de la organización (`lifecycle.v1`). HTTP 423:
   * las escrituras se rechazan y la lectura sigue. Distinto de lo comercial y de un permiso.
   */
  | "tenant-suspended"
  | "access-denied"
  | "validation-failed"
  | "malformed-request"
  | "resource-not-found"
  | "conflict"
  /** Una capacidad opcional para la que este despliegue no está configurado — hoy, los webhooks salientes. */
  | "feature-not-configured"
  /** ADR-013 §13.8: la empresa exige la confirmación del almacén y el despacho manual no trae override. */
  | "dispatch-requires-external-confirmation"
  /** ADR-044: la empresa no deja que el conductor inicie el viaje desde el portal o la app. HTTP 409. */
  | "driver-start-disabled"
  /** ADR-045: la empresa no deja que el conductor reordene sus paradas. HTTP 409. */
  | "stop-reorder-disabled"
  /** ADR-045: el orden de las paradas solo se cambia con el viaje en ruta; antes es de la oficina. HTTP 409. */
  | "stop-reorder-not-on-road"
  /** ADR-037/045: el viaje cambió (versión o paradas pendientes) desde que se calculó el orden. HTTP 409. */
  | "stop-sequence-changed"
  /** ADR-045: la propuesta de orden del conductor ya no está pendiente. HTTP 409. */
  | "stop-reorder-proposal-closed"
  /**
   * V98 (ADR-046): la empresa tiene apagadas las tareas de cobro sin entrega
   * («Permitir tareas de cobro sin entrega»). HTTP 409.
   */
  | "cod-feature-disabled"
  /** Demasiadas solicitudes seguidas (ADR-029, ADR-031). HTTP 429, con `Retry-After`. */
  | "rate-limited"
  /** ADR-030: un cálculo necesita coordenadas que el maestro de ubicaciones aún no tiene. */
  | "missing-coordinates"
  /** ADR-030: el asistente de IA falló, tardó demasiado o respondió algo inutilizable. HTTP 502. */
  | "ai-unavailable"
  /** ADR-018 §5: la misma `Idempotency-Key` llegó con otro cuerpo. HTTP 409. */
  | "idempotency-key-reused"
  /** El fichero supera el tamaño que acepta el servidor. HTTP 413. */
  | "payload-too-large"
  /** ADR-006/020: el almacén de evidencias no está configurado. HTTP 503. */
  | "storage-unavailable"
  | "internal-error";

export interface ProblemFieldError {
  field: string;
  message: string;
}

/** Un documento `application/problem+json` (RFC 9457), tal y como lo forma `ApiExceptionHandler`. */
export interface ProblemDetails {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  code?: ProblemCode | string;
  timestamp?: string;
  correlationId?: string;
  errors?: ProblemFieldError[];
}

function isProblemDetails(payload: unknown): payload is ProblemDetails {
  return typeof payload === "object" && payload !== null && "code" in payload;
}

/**
 * El error de cualquier respuesta no-2xx del backend. Lleva el status HTTP y el `code` estable
 * del documento Problem Details, para que quien lo consuma ramifique por `code` y nunca por
 * `detail` (API_CONVENTIONS §4): `detail` es prosa para humanos y puede reescribirse.
 */
export class ApiError extends Error {
  readonly status: number;
  readonly code: ProblemCode | string | null;
  readonly correlationId: string | null;
  readonly fieldErrors: ProblemFieldError[];
  readonly problem: ProblemDetails | null;
  /** `Retry-After` de un 429/503, en segundos; null si el servidor no lo mandó. */
  readonly retryAfterSeconds: number | null;

  constructor(status: number, problem: ProblemDetails | null, correlationId: string, fallbackMessage: string,
    retryAfterSeconds: number | null = null) {
    super(problem?.detail ?? fallbackMessage);
    this.name = "ApiError";
    this.status = status;
    this.code = problem?.code ?? null;
    this.correlationId = problem?.correlationId ?? correlationId;
    this.fieldErrors = problem?.errors ?? [];
    this.problem = problem;
    this.retryAfterSeconds = retryAfterSeconds;
  }
}

/** `Retry-After` en segundos (la forma que usa el backend); una fecha HTTP se convierte. */
function parseRetryAfter(value: string | null): number | null {
  if (!value) return null;
  const seconds = Number(value);
  if (Number.isFinite(seconds) && seconds >= 0) return Math.round(seconds);
  const at = Date.parse(value);
  return Number.isNaN(at) ? null : Math.max(0, Math.round((at - Date.now()) / 1000));
}

/** Los dos `code` que significan "este bearer token ya no se acepta". Un 401 pelado cuenta
 * también: es lo que responde el backend cuando no llegó ninguna cabecera `Authorization`. */
const AUTH_FAILURE_CODES: ReadonlySet<string> = new Set(["unauthenticated", "invalid-token"]);

/** Compartido por el reintento de aquí y por `problemMessages.isAuthProblem`, para que
 * "¿esto es un fallo de autenticación?" tenga exactamente una definición en la app. */
export function isAuthFailureResponse(status: number, code: string | null): boolean {
  return status === 401 || (code !== null && AUTH_FAILURE_CODES.has(code));
}

/**
 * Provee el bearer token de las peticiones salientes. `AuthContext` registra un lector
 * síncrono sobre la sesión que tiene en ese momento; hasta que exista una sesión las
 * peticiones salen sin autenticar y el backend responde 401, que es el comportamiento correcto.
 */
type TokenProvider = () => Promise<string | null> | string | null;

let tokenProvider: TokenProvider = () => null;

export function setAuthTokenProvider(provider: TokenProvider): void {
  tokenProvider = provider;
}

/**
 * Intenta obtener un access token fresco para una petición que el backend acaba de rechazar,
 * resolviendo a `null` cuando la sesión realmente no se puede recuperar. Lo registra
 * `AuthContext`; el de por defecto se niega, así que una app que nunca registre uno
 * sencillamente nunca reintenta.
 */
type AuthRefreshHandler = () => Promise<string | null>;

let authRefreshHandler: AuthRefreshHandler = () => Promise.resolve(null);

export function setAuthRefreshHandler(handler: AuthRefreshHandler): void {
  authRefreshHandler = handler;
}

let inFlightRefresh: Promise<string | null> | null = null;

/**
 * Refresh de un solo vuelo. Varias pantallas fallando con 401 en el mismo instante deben
 * producir un refresh, no uno cada una: si no, una página con seis queries dispara seis
 * refreshes y los últimos invalidan el token que acaban de obtener los primeros.
 */
function refreshAuthOnce(): Promise<string | null> {
  inFlightRefresh ??= Promise.resolve()
    .then(() => authRefreshHandler())
    .catch(() => null)
    .finally(() => {
      inFlightRefresh = null;
    });
  return inFlightRefresh;
}

/** Costura para tests: descarta cualquier refresh en vuelo para que un test no filtre estado al siguiente. */
export function resetAuthRefreshState(): void {
  inFlightRefresh = null;
}

/**
 * Reacción central a una respuesta fallida, registrada por las capas de auth/empresa en vez de
 * manejarse ad hoc en cada llamada. Los handlers no deben lanzar nuevas peticiones de forma
 * síncrona desde el callback: así es como un handler de 401 provoca un bucle infinito de refresh.
 *
 * Un fallo de autenticación llega aquí solo después de que el único refresh+reintento de abajo
 * haya fallado ya, así que un handler que cierre la sesión puede confiar en que la sesión es
 * de verdad irrecuperable y no simplemente vieja.
 */
type ResponseErrorHandler = (error: ApiError) => void;

const responseErrorHandlers = new Set<ResponseErrorHandler>();

export function onApiResponseError(handler: ResponseErrorHandler): () => void {
  responseErrorHandlers.add(handler);
  return () => responseErrorHandlers.delete(handler);
}

function reportResponseError(error: ApiError): void {
  for (const handler of responseErrorHandlers) {
    handler(error);
  }
}

function generateCorrelationId(): string {
  return crypto.randomUUID();
}

export interface RequestOptions {
  method?: "GET" | "POST" | "PUT" | "PATCH" | "DELETE";
  body?: unknown;
  /** Un cuerpo `multipart/form-data` — subida de ficheros. Excluyente con `body`; el
   * `Content-Type` lo pone el navegador, porque solo él conoce el boundary del multipart. */
  formData?: FormData;
  signal?: AbortSignal;
  /** Parámetros de query; los valores `undefined` y `null` se omiten. */
  query?: Record<string, string | number | boolean | undefined | null>;
  /** UUID de empresa, enviado como `X-Company-Id` en los endpoints con ámbito de empresa. */
  companyId?: string;
  /** `blob` para una descarga; el camino de error sigue siendo JSON en cualquier caso, porque
   * una descarga fallida responde igualmente con un documento RFC 9457. */
  responseType?: "json" | "blob";
  /**
   * Cabecera `Accept` de la petición. Por defecto `application/json`; un endpoint que declara
   * otro tipo de éxito (el documento original de un despacho es `text/plain`) la necesita
   * distinta o el servidor responde 406. Conviene seguir aceptando `application/problem+json`
   * para que un fallo llegue igualmente como Problem Details.
   */
  accept?: string;
  /**
   * Cabeceras adicionales propias de un endpoint concreto - hoy, el `Idempotency-Key` de las
   * mutaciones del portal de transportistas (ADR-018 §5). No pueden pisar las del contrato
   * (`Authorization`, `X-Company-Id`, `X-Correlation-Id`, `Accept`, `Content-Type`): esas las
   * pone siempre este cliente.
   */
  headers?: Record<string, string>;
  /**
   * V88: el avance de la subida de un `formData`, de 0 a 1 - un video de 30 MB tarda en salir con
   * poca señal y la persona tiene que ver que avanza. `fetch` no informa del avance de lo que
   * envía, así que con esta opción la petición va por `XMLHttpRequest`; el resto (cabeceras,
   * errores, el único reintento tras refrescar la sesión) es idéntico.
   */
  onUploadProgress?: (fraction: number) => void;
}

/**
 * Una subida por `XMLHttpRequest`, devuelta como un `Response` para que el resto del cliente no
 * distinga por qué camino salió. Solo se usa con `onUploadProgress`.
 */
function sendWithProgress(url: string, method: string, headers: Record<string, string>, formData: FormData,
  signal: AbortSignal | undefined, onProgress: (fraction: number) => void): Promise<Response> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open(method, url);
    // Texto: una subida con avance responde JSON (el viaje, o un Problem Details), nunca un fichero.
    xhr.responseType = "text";
    for (const [name, value] of Object.entries(headers)) xhr.setRequestHeader(name, value);
    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable && event.total > 0) onProgress(Math.min(1, event.loaded / event.total));
    };
    xhr.onload = () => {
      try {
        const responseHeaders = new Headers();
        xhr.getAllResponseHeaders().trim().split(/[\r\n]+/).forEach((line) => {
          const separator = line.indexOf(":");
          if (separator > 0) responseHeaders.append(line.slice(0, separator).trim(), line.slice(separator + 1).trim());
        });
        onProgress(1);
        const empty = xhr.status === 204 || xhr.status === 205 || xhr.status === 304;
        const text = typeof xhr.response === "string" ? xhr.response : String(xhr.responseText ?? "");
        resolve(new Response(empty ? null : text, { status: xhr.status, headers: responseHeaders }));
      } catch (failure) {
        reject(failure);
      }
    };
    // Como `fetch`: sin respuesta es un TypeError, que la cola del portal lee como «sin red».
    xhr.onerror = () => reject(new TypeError("Network request failed"));
    xhr.ontimeout = () => reject(new TypeError("Network request timed out"));
    xhr.onabort = () => reject(new DOMException("Aborted", "AbortError"));
    if (signal) {
      if (signal.aborted) { xhr.abort(); return; }
      signal.addEventListener("abort", () => xhr.abort(), { once: true });
    }
    xhr.send(formData);
  });
}

function buildUrl(path: string, query?: RequestOptions["query"]): string {
  const normalizedPath = path.startsWith("/") ? path : `/${path}`;
  const url = new URL(`${appEnv.apiBaseUrl}${normalizedPath}`);

  for (const [key, value] of Object.entries(query ?? {})) {
    if (value !== undefined && value !== null) {
      url.searchParams.set(key, String(value));
    }
  }

  return url.toString();
}

async function parseBody(response: Response, responseType: "json" | "blob"): Promise<unknown> {
  if (response.status === 204 || response.headers.get("content-length") === "0") {
    return null;
  }

  const contentType = response.headers.get("content-type") ?? "";
  // Solo una petición de blob *con éxito* devuelve un blob. Una fallida trae problem+json, y
  // devolver eso como un Blob opaco perdería el error que hay que mostrar.
  if (responseType === "blob" && response.ok) {
    return { blob: await response.blob(), fileName: fileNameFromDisposition(response) };
  }
  return contentType.includes("json") ? response.json() : response.text();
}

/**
 * El nombre con el que el servidor pidió al navegador guardar el fichero. Se parsea en lugar
 * de adivinarse de la URL, para que renombrar la plantilla en el servidor renombre la
 * descarga; y solo se conserva el último segmento del path para que una cabecera manipulada
 * no pueda sugerir un directorio.
 */
function fileNameFromDisposition(response: Response): string | null {
  const disposition = response.headers.get("content-disposition");
  if (!disposition) return null;

  const encoded = /filename\*=UTF-8''([^;]+)/i.exec(disposition)?.[1];
  if (encoded !== undefined) return lastSegment(decodeURIComponent(encoded));

  const plain = /filename="?([^";]+)"?/i.exec(disposition)?.[1];
  return plain === undefined ? null : lastSegment(plain.trim());
}

/** El nombre de fichero pelado: lo que haya antes del último separador es un directorio que el
 * servidor no tiene por qué sugerir. Devuelve null para un valor que sea solo separadores. */
function lastSegment(value: string): string | null {
  const bare = value.split(/[\\/]/).pop();
  return bare === undefined || bare === "" ? null : bare;
}

/** A qué resuelve una petición con `responseType: 'blob'`. */
export interface DownloadedFile {
  blob: Blob;
  fileName: string | null;
}

interface Attempt {
  ok: boolean;
  payload: unknown;
  error: ApiError | null;
}

async function sendRequest(path: string, options: RequestOptions, token: string | null): Promise<Attempt> {
  const { method = "GET", body, formData, signal, query, companyId, responseType = "json", accept } = options;
  const correlationId = generateCorrelationId();

  const headers: Record<string, string> = {
    ...options.headers,
    // Sigue siendo `application/json` para una descarga: lo que se negocia aquí es la forma
    // del *error*, y los endpoints que devuelven un fichero ignoran Accept en su caso de éxito.
    Accept: accept ?? "application/json",
    [CORRELATION_ID_HEADER]: correlationId,
  };
  if (body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  if (companyId) {
    headers[COMPANY_ID_HEADER] = companyId;
  }

  let response: Response;
  try {
    response = formData && options.onUploadProgress && typeof XMLHttpRequest !== "undefined"
      ? await sendWithProgress(buildUrl(path, query), method, headers, formData, signal, options.onUploadProgress)
      : await fetch(buildUrl(path, query), {
        method,
        headers,
        signal,
        // `Content-Type` se omite deliberadamente con FormData: fetch lo añade junto con el
        // boundary del multipart, y ponerlo a mano produce un cuerpo que el servidor no sabe partir.
        body: formData ?? (body === undefined ? undefined : JSON.stringify(body)),
      });
  } catch (failure) {
    // Sin respuesta: se anota para el aviso de conexión de la oficina y se relanza tal cual. Sigue
    // siendo el `TypeError` de siempre, que es lo que la cola del portal lee como «sin red».
    // Una cancelación (cambiar de pantalla) no dice nada de la red.
    if (!(failure instanceof DOMException && failure.name === "AbortError") && signal?.aborted !== true) {
      noteNetworkFailure();
    }
    throw failure;
  }
  noteNetworkSuccess();

  const payload = await parseBody(response, responseType);

  if (response.ok) {
    return { ok: true, payload, error: null };
  }

  const problem = isProblemDetails(payload) ? payload : null;
  const error = new ApiError(
    response.status,
    problem,
    response.headers.get(CORRELATION_ID_HEADER) ?? correlationId,
    `${method} ${path} falló con ${response.status}`,
    parseRetryAfter(response.headers.get("Retry-After")),
  );
  return { ok: false, payload, error };
}

/**
 * Ejecuta una petición JSON contra el backend de eTMS.
 *
 * Un fallo de autenticación tiene exactamente un intento de recuperación: refrescar la sesión
 * y reproducir la petición una vez si eso produjo un token distinto. No hay segundo reintento
 * ni reintento para ningún otro status, así que un backend que siga respondiendo 401 cuesta
 * una petición extra en total en lugar de entrar en bucle.
 */
export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const token = (await tokenProvider()) ?? null;
  const attempt = await sendRequest(path, options, token);

  if (attempt.ok) {
    return attempt.payload as T;
  }

  const error = attempt.error as ApiError;

  if (isAuthFailureResponse(error.status, error.code) && options.signal?.aborted !== true) {
    const refreshedToken = await refreshAuthOnce();

    if (refreshedToken !== null && refreshedToken !== token) {
      const retry = await sendRequest(path, options, refreshedToken);
      if (retry.ok) {
        return retry.payload as T;
      }
      const retryError = retry.error as ApiError;
      reportResponseError(retryError);
      throw retryError;
    }
  }

  reportResponseError(error);
  throw error;
}

/**
 * Sube un cuerpo `multipart/form-data` y lee una respuesta JSON. Todo lo demás — el bearer
 * token, la cabecera de empresa, el único refresh-y-reintento, la traducción de Problem
 * Details — es de {@link apiRequest}, porque una subida que falló la autenticación tiene que
 * comportarse exactamente igual que cualquier otra petición que la falló.
 */
export function apiUpload<T>(
  path: string,
  options: {
    companyId?: string; formData: FormData; signal?: AbortSignal; headers?: Record<string, string>;
    onUploadProgress?: (fraction: number) => void;
  },
): Promise<T> {
  return apiRequest<T>(path, { method: "POST", ...options });
}

/** Descarga un fichero, resolviendo a sus bytes y al nombre que sugirió el servidor. */
export function apiDownload(
  path: string,
  options: { companyId?: string; query?: RequestOptions["query"]; signal?: AbortSignal } = {},
): Promise<DownloadedFile> {
  return apiRequest<DownloadedFile>(path, { ...options, responseType: "blob" });
}

/** Entrega al navegador un fichero ya descargado. Un `<a download>` con un object URL es la
 * única forma de que la descarga conserve el nombre que puso el servidor. */
export function saveDownloadedFile(file: DownloadedFile, fallbackName: string): void {
  const url = URL.createObjectURL(file.blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = file.fileName ?? fallbackName;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  URL.revokeObjectURL(url);
}
