import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Query, Schemas } from './schemas'

/**
 * Perfiles de material: las dimensiones, el peso y las reglas de apilado de un material tal como
 * las declara el sistema de almacén (EWM). El almacén es el dueño; TMS los recibe por la API de
 * integración y aquí solo los lee. No hay alta, edición ni baja desde la oficina.
 */

/** Cómo se apila un material, como lo publica `MaterialProfileView`. `null` en el perfil significa que el
 * almacén no lo declaró. */
export type StackMode = NonNullable<Schemas['MaterialProfileView']['stackMode']>

export const STACK_MODES: StackMode[] = ['NONE', 'STACKABLE', 'NESTABLE']

/**
 * The backend's `MaterialProfileView` record, generated from its contract. `sourceSystem` es el sistema que
 * originó el perfil (p. ej. `EWM_EBIM`); `sourceUpdatedAt`, cuándo lo cambió el almacén; `updatedAt`, cuándo lo
 * recibió TMS por última vez. `nestIncrementM`, solo para `NESTABLE`: lo que crece la pila por unidad anidada.
 */
export type MaterialProfileView = Schemas['MaterialProfileView']

/** Claves de orden que acepta el backend. */
export type MaterialProfileSortKey = 'materialCode' | 'sourceUpdatedAt' | 'updatedAt'

/**
 * - `search`: Contiene, sin distinguir mayúsculas, sobre código o descripción.
 * - `sort`: `clave,dirección`, p. ej. `materialCode,asc`.
 */
export type MaterialProfileListParams = Omit<Query<'/masterdata/material-profiles'>, 'sort'> & {
  companyId: string
  signal?: AbortSignal
  sort?: `${MaterialProfileSortKey},${'asc' | 'desc'}`
}

export function fetchMaterialProfiles(params: MaterialProfileListParams): Promise<PageResponse<MaterialProfileView>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<MaterialProfileView>>('/masterdata/material-profiles', { companyId, signal, query })
}

export function fetchMaterialProfile(companyId: string, id: string, signal?: AbortSignal): Promise<MaterialProfileView> {
  return apiRequest<MaterialProfileView>(`/masterdata/material-profiles/${id}`, { companyId, signal })
}
