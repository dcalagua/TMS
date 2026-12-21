import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { CostAllocationBasis } from './costToServeApi'
import type { TrackingPlateDisplay } from './trackingLinksApi'
import type { Schemas } from './schemas'

/**
 * The backend's `CompanySettingsView` record (migration V34), generated from its contract. `defaultCountry` is
 * applied to a location import row that leaves `country` blank; `accrualTrigger` dice cuándo nace la provisión de
 * flete (V65, D-07); `costAllocationBasis` null = el valor por defecto de la instalación (V68, ADR-026).
 */
export type CompanySettingsView = Schemas['CompanySettingsView']

/** The backend's `AccrualTrigger` enum: al despachar (por defecto) o al entregar. */
export type AccrualTrigger = CompanySettingsView['accrualTrigger']

export const ACCRUAL_TRIGGERS: AccrualTrigger[] = ['DISPATCHED', 'DELIVERED']

/**
 * The backend's `DispatchConfirmationMode` enum: quién despacha un envío en esta empresa (ADR-013 §1).
 *
 * - `MANUAL`: despacha una persona desde TMS; lo que diga el almacén solo se concilia.
 * - `EXTERNAL_REQUIRED`: despacha la confirmación del almacén (WMS). Una persona necesita
 *   `planning.trip:dispatch-override` y un motivo.
 * - `HYBRID`: el primero que confirme despacha; el segundo solo concilia.
 */
export type DispatchConfirmationMode = CompanySettingsView['dispatchConfirmationMode']

export const DISPATCH_CONFIRMATION_MODES: DispatchConfirmationMode[] = ['MANUAL', 'EXTERNAL_REQUIRED', 'HYBRID']

/**
 * The backend's `CompanyProfileView` record, generated from its contract.
 *
 * Distinct from `CompanyAccessView` in `meApi`, which the shell reads on every sign-in to decide
 * what the menu shows. This is read by one screen and carries what the company *is* rather than
 * what the caller may do in it. `organizationActive` false revokes every membership below it: shown,
 * never edited here. `canCreateCompany` is UX only; the endpoint re-checks and answers 403.
 */
export type CompanyProfileView = Schemas['CompanyProfileView']

/** Mirrors the backend's `CompanyProfileRequest`: profile and settings saved as one screen. */
export interface CompanyProfileRequest {
  name: string
  taxIdentifier?: string | null
  timeZone: string
  defaultCountry: string
  orderNumberPrefix: string
  shipmentNumberPrefix: string
  /** Opcional: omitirlo conserva el modo actual en lugar de devolverlo a `MANUAL`. */
  dispatchConfirmationMode?: DispatchConfirmationMode
  /** Opcional, como el modo: omitirlo conserva el disparador actual. */
  accrualTrigger?: AccrualTrigger
  /** Opcional: omitirlo conserva la base actual (V68). */
  costAllocationBasis?: CostAllocationBasis
  /** Opcional: omitirlo conserva cómo se muestra la placa en los enlaces de seguimiento (V74). */
  trackingPlateDisplay?: TrackingPlateDisplay
}

/** Mirrors the backend's `CompanyCreateRequest`. There is no `organizationId`: the caller's own is used. */
export interface CompanyCreateRequest {
  code: string
  name: string
  taxIdentifier?: string | null
  timeZone: string
}

/**
 * The backend's `AdministeredUserView` record, generated from its contract.
 *
 * The identifier acted on is `membershipId`, not `appUserId`: what an administrator of one company
 * grants and revokes is a membership, and the same person may hold several. `userActive` is the
 * installation-wide account flag, shown and never written here; `organizationWide` reaches every company, so
 * this screen shows it and cannot change it.
 *
 * - `carrierId` (ADR-018 §1): el transportista de una membresía de transportista; `null` en una de oficina.
 * - `driverId` (ADR-044): el conductor de la flota al que está ligada una membresía `CARRIER_DRIVER`.
 * - `accountLinked` (ADR-031): si la persona tiene cuenta de acceso. `false` si se la acaba de invitar o se la
 *   invitó antes de que existiera el correo de bienvenida; «Reenviar invitación» lo resuelve.
 */
export type AdministeredUserView = Schemas['AdministeredUserView']

/**
 * The backend's `RoleView` record, generated from its contract. An ORGANIZATION role on a company membership
 * grants nothing, so `assignable` is false and the picker refuses it. `scopeLevel` `CARRIER` (ADR-018) solo se
 * concede a una membresía de transportista, que a su vez solo recibe roles de su familia: la pantalla ofrece
 * una u otra según si se eligió transportista.
 */
export type RoleView = Schemas['RoleView']

/**
 * ADR-018: los roles que admite una membresía. Una de transportista solo recibe roles `CARRIER`,
 * y una de oficina ninguno; el backend rechaza cualquier otra pareja, así que no se ofrece.
 */
export function rolesForMembership(roles: RoleView[], carrierScoped: boolean): RoleView[] {
  return roles.filter((role) => isCarrierFamily(role.scopeLevel) === carrierScoped)
}

/** ADR-044: los roles de un transportista son de dos ámbitos, operador (`CARRIER`) y conductor (`DRIVER`). */
export function isCarrierFamily(scopeLevel: RoleView['scopeLevel']): boolean {
  return scopeLevel === 'CARRIER' || scopeLevel === 'DRIVER'
}

/**
 * ADR-044: una membresía de transportista es de operador o de conductor, nunca las dos. Al marcar un
 * rol de un ámbito se desmarcan los del otro; con un rol `DRIVER` hay que elegir el conductor.
 */
export function selectCarrierRole(roles: RoleView[], selected: string[], code: string): string[] {
  const scope = roles.find((role) => role.code === code)?.scopeLevel
  const kept = selected.filter((candidate) => roles.find((role) => role.code === candidate)?.scopeLevel === scope)
  return kept.includes(code) ? kept : [...kept, code]
}

/** Si los roles elegidos son de conductor (ADR-044): entonces se pide `driverId`. */
export function needsDriver(roles: RoleView[], selected: string[]): boolean {
  return selected.some((code) => roles.find((role) => role.code === code)?.scopeLevel === 'DRIVER')
}

export interface UserInviteRequest {
  email: string
  fullName: string
  roleCodes: string[]
  /** ADR-018: con transportista, la membresía es de transportista y solo admite roles `CARRIER`. */
  carrierId?: string | null
  /** ADR-044: con conductor (requiere transportista), solo roles `DRIVER` (`CARRIER_DRIVER`). */
  driverId?: string | null
}

export interface UserListParams {
  companyId: string
  page?: number
  size?: number
  sort?: string
  /** Matched against email and full name together - one box, because that is how people search. */
  search?: string
  active?: boolean
  signal?: AbortSignal
}

export function fetchCompanyProfile(companyId: string, signal?: AbortSignal): Promise<CompanyProfileView> {
  return apiRequest<CompanyProfileView>('/admin/companies/current', { companyId, signal })
}

/**
 * The backend's `CompanyLoadGeometryView` record (V62, ADR-022 §4-5): el alto de referencia contra el que se
 * apilan las líneas y el factor de piso por defecto, con su origen (`COMPANY`: valor propio de la empresa;
 * `DEPLOYMENT`: el del despliegue, `tms.planning.geometry.*`). **Solo lectura**: ninguna petición escribe
 * todavía esas dos columnas, así que la pantalla las muestra sin campo.
 */
export type CompanyLoadGeometryView = Schemas['CompanyLoadGeometryView']

export function fetchCompanyLoadGeometry(companyId: string, signal?: AbortSignal): Promise<CompanyLoadGeometryView> {
  return apiRequest<CompanyLoadGeometryView>('/admin/companies/current/load-geometry', { companyId, signal })
}

export function updateCompanyProfile(
  companyId: string,
  request: CompanyProfileRequest,
): Promise<CompanyProfileView> {
  return apiRequest<CompanyProfileView>('/admin/companies/current', { method: 'PUT', companyId, body: request })
}

export function createCompany(companyId: string, request: CompanyCreateRequest): Promise<CompanyProfileView> {
  return apiRequest<CompanyProfileView>('/admin/companies', { method: 'POST', companyId, body: request })
}

export function fetchAdministeredUsers(params: UserListParams): Promise<PageResponse<AdministeredUserView>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<AdministeredUserView>>('/admin/users', { companyId, signal, query })
}

export function fetchAssignableRoles(companyId: string, signal?: AbortSignal): Promise<RoleView[]> {
  return apiRequest<RoleView[]>('/admin/users/roles', { companyId, signal })
}

export function inviteUser(companyId: string, request: UserInviteRequest): Promise<AdministeredUserView> {
  return apiRequest<AdministeredUserView>('/admin/users', { method: 'POST', companyId, body: request })
}

export function updateUserProfile(
  companyId: string,
  membershipId: string,
  fullName: string,
): Promise<AdministeredUserView> {
  return apiRequest<AdministeredUserView>(`/admin/users/${membershipId}`, {
    method: 'PUT',
    companyId,
    body: { fullName },
  })
}

export function updateUserRoles(
  companyId: string,
  membershipId: string,
  roleCodes: string[],
  /** ADR-044: para una membresía de transportista, el conductor si los roles son de conductor. */
  driverId?: string | null,
): Promise<AdministeredUserView> {
  return apiRequest<AdministeredUserView>(`/admin/users/${membershipId}/roles`, {
    method: 'PUT',
    companyId,
    body: driverId === undefined ? { roleCodes } : { roleCodes, driverId },
  })
}

/**
 * «Reenviar invitación» (ADR-031): el correo de bienvenida otra vez, con un enlace nuevo para crear la
 * contraseña. 202 sin cuerpo; 429 si se reenvió demasiadas veces, 503 si el correo no está configurado.
 */
export function resendInvitation(companyId: string, membershipId: string): Promise<void> {
  return apiRequest<void>(`/admin/users/${membershipId}/resend-invitation`, { method: 'POST', companyId })
}

export function revokeUserAccess(companyId: string, membershipId: string): Promise<AdministeredUserView> {
  return apiRequest<AdministeredUserView>(`/admin/users/${membershipId}/revoke`, { method: 'POST', companyId })
}

export function restoreUserAccess(companyId: string, membershipId: string): Promise<AdministeredUserView> {
  return apiRequest<AdministeredUserView>(`/admin/users/${membershipId}/restore`, { method: 'POST', companyId })
}
