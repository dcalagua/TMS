import { t } from "../../lib/i18n";
import { describeCapacityRefusal } from "../geometry/loadGeometry";
import { ApiError, isAuthFailureResponse, type ProblemCode } from "./httpClient";
import { isNetworkError } from "./connectivity";

/**
 * Texto de cara al usuario para cada `code` del backend (API_CONVENTIONS §4.1).
 *
 * La rama es siempre por `code`, nunca por `detail`: `detail` es prosa pensada para los logs,
 * está escrita en un solo idioma y puede reescribirse sin avisar. Cada código tiene aquí su
 * copy en español, y la traducción al inglés la resuelve el diccionario de `lib/i18n.ts`.
 */
const CODE_COPY: Record<ProblemCode, string> = {
  "unauthenticated": "Tu sesión expiró. Vuelve a iniciar sesión.",
  "invalid-token": "Tu sesión ya no es válida. Vuelve a iniciar sesión.",
  "principal-not-provisioned":
    "Tu cuenta aún no está dada de alta en TMS. Contacta a un administrador para solicitar acceso.",
  "company-scope-required": "No hay una compañía seleccionada. Elige una compañía e inténtalo de nuevo.",
  "company-scope-invalid": "La compañía seleccionada no es válida. Elige una compañía e inténtalo de nuevo.",
  "company-scope-forbidden": "Ya no tienes acceso a esa compañía. Elige otra.",
  "commercial-access-suspended":
    "La suscripción de TMS de tu organización no está activa. Tus datos se conservan; contacta a tu ejecutivo de EBIM.",
  "tenant-suspended":
    "La cuenta de tu organización está suspendida: puedes consultar y exportar tus datos, pero no registrar cambios. Si es por falta de pago, regulariza el pago con tu proveedor.",
  "access-denied": "No tienes permiso para realizar esta acción.",
  "validation-failed": "Hay campos que debes corregir.",
  "malformed-request": "No se pudo procesar la solicitud.",
  "resource-not-found": "No se encontró el elemento solicitado.",
  "conflict": "Alguien cambió esto mientras lo tenías abierto. Recarga para ver la versión actual y vuelve a intentarlo.",
  "feature-not-configured":
    "Esta funcionalidad no está configurada en esta instalación. Un administrador debe habilitarla antes de poder usarla.",
  "internal-error": "Ocurrió un error de nuestro lado. Vuelve a intentarlo.",
  "rate-limited": "Demasiados intentos. Espera unos minutos y vuelve a intentarlo.",
  "missing-coordinates":
    "El origen o alguna parada no tiene coordenadas. Cárgalas en Maestros › Ubicaciones y vuelve a intentarlo.",
  "ai-unavailable": "El asistente de IA no respondió a tiempo o dio una respuesta no válida. Vuelve a intentarlo en un momento.",
  "idempotency-key-reused": "Este envío ya se registró con otros datos. Recarga para ver lo que quedó guardado.",
  "payload-too-large": "El fichero es demasiado grande. Prueba con uno más pequeño o comprímelo.",
  "storage-unavailable":
    "El almacenamiento de fotos y evidencias no está configurado en esta instalación. Un administrador debe habilitarlo.",
  "dispatch-requires-external-confirmation":
    "En esta empresa el despacho lo confirma el almacén (WMS). Espera su confirmación o despacha con override indicando un motivo.",
  "driver-start-disabled":
    "En esta empresa el conductor no puede iniciar el viaje: lo despacha la oficina.",
  "stop-reorder-disabled":
    "En esta empresa el conductor sigue el orden de la oficina: no puede reordenar sus paradas.",
  "stop-reorder-not-on-road":
    "El orden de las paradas solo se cambia con el viaje en ruta. Antes de salir, el orden es de la oficina.",
  "stop-sequence-changed":
    "El viaje cambió mientras tanto (una parada se atendió o alguien más lo modificó). Recarga y vuelve a intentarlo.",
  "stop-reorder-proposal-closed":
    "Esta propuesta ya no está pendiente: otra persona la resolvió o el conductor envió una más nueva.",
  "cod-feature-disabled":
    "Las tareas de cobro sin entrega están desactivadas en esta empresa. Actívalas en Configuración › Empresa › Cobranza contra entrega.",
  "issuer-tax-id-mismatch":
    "La identificación tributaria del emisor no coincide con la del transportista. Revisa si el documento es de otro transportista o si sus datos están mal.",
  "payment-exceeds-balance":
    "El pago supera el saldo pendiente de la factura. Revisa el monto, o si falta registrar una nota de crédito o débito.",
  "payment-currency-mismatch":
    "El pago está en otra moneda que la factura. TMS no convierte monedas: regístralo en la moneda de la factura.",
};

const FALLBACK = "Algo salió mal. Vuelve a intentarlo.";
const NETWORK = "No se pudo contactar con el servidor. Revisa tu conexión y vuelve a intentarlo.";
const AI_BUDGET =
  "Se agotó el presupuesto diario de IA de tu empresa. Se renueva cada día a las 00:00 UTC; el resto de eTMS funciona con normalidad.";
const SERVER_DOWN = "El servidor no está disponible en este momento. Vuelve a intentarlo en unos minutos.";

function knownCode(code: string | null | undefined): code is ProblemCode {
  return typeof code === "string" && Object.prototype.hasOwnProperty.call(CODE_COPY, code);
}

/**
 * Un 429 de un asistente de IA es el presupuesto diario de tokens de la empresa
 * (`AiBudgetExhaustedException`), no un exceso de clics: se dice distinto porque la espera es
 * hasta mañana, no unos minutos. Se reconoce por la ruta (`instance`), nunca por `detail`.
 */
export function isAiBudgetExhausted(error: ApiError): boolean {
  if (error.status !== 429 && error.code !== "rate-limited") return false;
  const instance = error.problem?.instance ?? "";
  return /\/intelligence(\/|$)|\/assist(\/|$|\?)/.test(instance);
}

/**
 * Texto amable dirigido por `code` para un {@link ApiError} — nunca `error.message`/`detail`.
 *
 * Acepta también lo que no es un `ApiError` (un `TypeError` de red, un error de programación),
 * porque `query.error` puede ser cualquiera de los dos y la pantalla no debería tener que mirar.
 */
export function describeApiError(error: ApiError | unknown): string {
  if (!(error instanceof ApiError)) {
    return t(isNetworkError(error) ? NETWORK : FALLBACK);
  }
  if (isAiBudgetExhausted(error)) return t(AI_BUDGET);
  if (knownCode(error.code)) return t(CODE_COPY[error.code]);
  // Sin `code`: un proxy delante del backend (502/503/504 de la plataforma) o un 409 pelado.
  if (error.status === 409) return t(CODE_COPY.conflict);
  if (error.status === 429) return t(CODE_COPY["rate-limited"]);
  if (error.status === 502 || error.status === 503 || error.status === 504) return t(SERVER_DOWN);
  return t(FALLBACK);
}

/** Alias semántico para `query.error`, que es `unknown` a efectos prácticos. */
export const describeError = describeApiError;

/** Si tiene sentido ofrecer «Reintentar»: un fallo de red o del servidor sí; un 403 o un 404, no. */
export function isRetryable(error: unknown): boolean {
  if (!(error instanceof ApiError)) return true;
  if (isAiBudgetExhausted(error)) return false;
  return error.status >= 500 || error.status === 408 || error.status === 429 || error.status === 409;
}

/** Un título corto para el estado de error de una pantalla, según la familia del fallo. */
export function errorTitle(error: unknown): string {
  if (!(error instanceof ApiError)) return t(isNetworkError(error) ? "Sin conexión con el servidor" : "Algo salió mal");
  if (isAuthProblem(error)) return t("Tu sesión expiró");
  if (error.code === "tenant-suspended") return t("Cuenta suspendida");
  if (error.code === "commercial-access-suspended") return t("Suscripción inactiva");
  if (error.status === 403) return t("Sin permiso");
  if (error.status === 404) return t("No encontrado");
  if (error.status === 409) return t("Alguien cambió esto");
  if (isAiBudgetExhausted(error)) return t("Presupuesto de IA agotado");
  if (error.status === 429) return t("Demasiadas solicitudes");
  return t("Algo salió mal");
}

/** True para los dos códigos que significan "el bearer token ya no sirve". Delega en
 * `httpClient` para que la UI y la lógica de reintento no puedan discrepar sobre qué es un
 * fallo de autenticación. */
export function isAuthProblem(error: ApiError): boolean {
  return isAuthFailureResponse(error.status, error.code);
}

/** True cuando el servidor rechazó una escritura porque la operación de la organización está suspendida (ADR-021). */
export function isTenantSuspended(error: ApiError): boolean {
  return error.code === "tenant-suspended";
}

/** True para el único código que significa "recarga `/me`, la empresa elegida está obsoleta". */
export function isCompanyScopeStale(error: ApiError): boolean {
  return error.code === "company-scope-forbidden";
}

/**
 * Prefiere el `detail` del backend sobre el copy genérico por código, para la única familia de
 * pantallas donde eso es el contrato documentado: los rechazos `conflict`/`malformed-request`
 * de planificación se escriben en el servidor para mostrarse tal cual a un planificador — los
 * fallos de capacidad nombran cada dimensión que no cupo, los de elegibilidad nombran el
 * desajuste de origen/fecha. Cualquier otra pantalla sigue usando `describeApiError`, de modo
 * que un cambio de redacción en `detail` no puede alterar su copy en silencio.
 */
export function describePlanningError(error: ApiError): string {
  if ((error.code === "conflict" || error.code === "malformed-request") && error.problem?.detail) {
    return error.problem.detail;
  }
  return describeApiError(error);
}

/**
 * {@link describePlanningError}, con los rechazos de capacidad dichos en castellano: el backend
 * nombra cada dimensión que no cupo (peso, volumen, pallets, piso, alto) y la unidad más alta que el
 * vehículo (`ITEM_TALLER_THAN_VEHICLE`) en una frase técnica en inglés; aquí se reescriben con sus
 * cifras. Si la frase no tiene esa forma se muestra el `detail` tal cual, como siempre.
 */
export function describePlanningRefusal(error: ApiError): string {
  if (error.code === "conflict") {
    const refusal = describeCapacityRefusal(error.problem?.detail);
    if (refusal) return refusal;
  }
  return describePlanningError(error);
}

/**
 * La misma excepción para las cuentas por pagar (fase 65): un 422 (`payment-exceeds-balance`,
 * `payment-currency-mismatch`) o un 409 (quien confirma es quien pidió el pago, la factura no
 * admite la acción) trae en `detail` la cifra o la regla exacta, escrita para quien registra.
 */
export function describePaymentError(error: ApiError): string {
  if ((error.status === 409 || error.status === 422) && error.problem?.detail) return error.problem.detail;
  return describeApiError(error);
}

/**
 * La misma excepción que {@link describePlanningError}, para la importación masiva de pedidos.
 *
 * Los rechazos de fichero completo — "el fichero pesa más de 2 MB", "solo se pueden importar
 * .xlsx y .csv", "hace falta un sistema de origen" — se escriben en `OrderImportService` para
 * que los lea el operador que tiene el fichero delante, y cada uno nombra lo que tiene que
 * cambiar. Colapsar los tres en el copy genérico de `malformed-request` solo le diría que algo
 * iba mal en una subida en la que él no ve nada mal.
 *
 * Los problemas por fila nunca pasan por aquí: son datos, no un status de error, y viajan en
 * `OrderImportReport.issues` (por eso un fichero inservible sigue siendo un 200).
 */
export function describeImportError(error: ApiError): string {
  if (error.code === "malformed-request" && error.problem?.detail) {
    return error.problem.detail;
  }
  return describeApiError(error);
}
