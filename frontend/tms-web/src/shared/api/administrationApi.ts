import { apiRequest } from './httpClient'
import type { OrganizationView } from './meApi'
import type { PageResponse } from './pageResponse'
import type { CostAllocationBasis } from './costToServeApi'
import type { TrackingPlateDisplay } from './trackingLinksApi'

/** Mirrors the backend's `CompanySettingsView` (migration V34). */
export interface CompanySettingsView {
  /** ISO 3166-1 alpha-2. Applied to a location import row that leaves `country` blank. */
  defaultCountry: string
  /** Goes in front of the order sequence: `TO-` + eight digits. */
  orderNumberPrefix: string
  shipmentNumberPrefix: string
  /**
   * Quién despacha un envío en esta empresa (ADR-013 §1, migración V52). Opcional en el tipo
   * porque un backend anterior a V52 no lo envía; la pantalla lo trata entonces como `MANUAL`,
   * que es el valor por defecto del servidor.
   */
  dispatchConfirmationMode?: DispatchConfirmationMode
  /** Cuándo nace la provisión de flete (V65, ADR-023, D-07). Ausente en un backend anterior: `DISPATCHED`. */
  accrualTrigger?: AccrualTrigger
  /**
   * Cómo se reparte el costo de un viaje entre sus pedidos (V68, ADR-026). Null = el valor por
   * defecto de la instalación (peso); ausente en un backend anterior.
   */
  costAllocationBasis?: CostAllocationBasis | null
  /** Cómo el enlace de seguimiento del cliente muestra la placa (V74, ADR-029). Ausente en un backend anterior: `MASKED`. */
  trackingPlateDisplay?: TrackingPlateDisplay
}

/** Mirrors `AccrualTrigger` (`shared/settings`): al despachar (por defecto) o al entregar. */
export type AccrualTrigger = 'DISPATCHED' | 'DELIVERED'

export const ACCRUAL_TRIGGERS: AccrualTrigger[] = ['DISPATCHED', 'DELIVERED']

/**
 * Mirrors the backend's `DispatchConfirmationMode` enum (`shared/settings`).
 *
 * - `MANUAL`: despacha una persona desde TMS; lo que diga el almacén solo se concilia.
 * - `EXTERNAL_REQUIRED`: despacha la confirmación del almacén (WMS). Una persona necesita
 *   `planning.trip:dispatch-override` y un motivo.
 * - `HYBRID`: el primero que confirme despacha; el segundo solo concilia.
 */
export type DispatchConfirmationMode = 'MANUAL' | 'EXTERNAL_REQUIRED' | 'HYBRID'

export const DISPATCH_CONFIRMATION_MODES: DispatchConfirmationMode[] = ['MANUAL', 'EXTERNAL_REQUIRED', 'HYBRID']

/**
 * Mirrors the backend's `CompanyProfileView`.
 *
 * Distinct from `CompanyAccessView` in `meApi`, which the shell reads on every sign-in to decide
 * what the menu shows. This is read by one screen and carries what the company *is* rather than
 * what the caller may do in it.
 */
export interface CompanyProfileView {
  id: string
  code: string
  name: string
  taxIdentifier: string | null
  timeZone: string
  active: boolean
  organization: OrganizationView
  /** A deactivated organization revokes every membership below it; shown, never edited here. */
  organizationActive: boolean
  /**
   * Whether this caller holds an organization-wide role and may therefore add a company. Not
   * derivable from any permission the shell already has - `iam.company:manage` is held by a
   * company administrator too. Hiding is UX only; the endpoint re-checks and answers 403.
   */
  canCreateCompany: boolean
  settings: CompanySettingsView
}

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
 * Mirrors the backend's `AdministeredUserView`.
 *
 * The identifier acted on is `membershipId`, not `appUserId`: what an administrator of one company
 * grants and revokes is a membership, and the same person may hold several.
 */
export interface AdministeredUserView {
  membershipId: string
  appUserId: string
  email: string
  fullName: string
  /** Installation-wide account flag. Shown so a disabled account is explicable; never written here. */
  userActive: boolean
  membershipActive: boolean
  /** Reaches every company of the organization, so this screen shows it and cannot change it. */
  organizationWide: boolean
  roleCodes: string[]
  createdAt: string
  /**
   * ADR-018 §1: el transportista de una membresía de transportista; `null` para una de oficina.
   * Opcional porque un backend anterior a V57 no lo envía.
   */
  carrierId?: string | null
  carrierName?: string | null
  /**
   * ADR-044: el conductor de la flota al que está ligada una membresía `CARRIER_DRIVER`; `null` para
   * un operador del transportista o una membresía de oficina.
   */
  driverId?: string | null
  driverName?: string | null
  /**
   * ADR-031: si la persona tiene cuenta de acceso. `false` mientras no la tiene — recién invitada, o
   * invitada antes de que existiera el correo de bienvenida —; «Reenviar invitación» lo resuelve.
   * Opcional para tolerar un backend anterior.
   */
  accountLinked?: boolean
}

/** Mirrors the backend's `RoleView`. */
export interface RoleView {
  code: string
  name: string
  description: string | null
  /**
   * `CARRIER` (ADR-018): solo se concede a una membresía de transportista, y una membresía de
   * transportista solo recibe roles `CARRIER`. La pantalla ofrece una familia u otra según si se
   * eligió transportista.
   */
  scopeLevel: 'ORGANIZATION' | 'COMPANY' | 'CARRIER' | 'DRIVER'
  /** An ORGANIZATION role on a company membership grants nothing, so the picker refuses it. */
  assignable: boolean
  permissionCodes: string[]
}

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
 * Mirrors the backend's `CompanyLoadGeometryView` (V62, ADR-022 §4-5): el alto de referencia contra
 * el que se apilan las líneas y el factor de piso por defecto, con su origen. **Solo lectura**:
 * ninguna petición escribe todavía esas dos columnas, así que la pantalla las muestra sin campo.
 */
export interface CompanyLoadGeometryView {
  referenceHeightM: number
  /** `COMPANY`: valor propio de la empresa. `DEPLOYMENT`: el del despliegue (`tms.planning.geometry.*`). */
  referenceHeightSource: 'COMPANY' | 'DEPLOYMENT'
  floorFillFactor: number
  floorFillFactorSource: 'COMPANY' | 'DEPLOYMENT'
}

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
