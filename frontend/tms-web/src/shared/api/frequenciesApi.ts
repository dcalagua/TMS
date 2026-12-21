import { apiRequest } from './httpClient'
import type { PageResponse } from './pageResponse'
import type { Query, Schemas } from './schemas'

/** The backend's `FrequencyView.WeeklyRuleView` record. ISO-8601: 1=Monday..7=Sunday. */
export type WeeklyRuleView = Schemas['FrequencyViewWeeklyRuleView']

/** The backend's `FrequencyRequest.WeeklyRuleRequest` record, generated from its contract. */
export type WeeklyRuleRequest = Schemas['FrequencyRequestWeeklyRuleRequest']

/** The backend's `FrequencyView` record, generated from its contract. */
export type FrequencyView = Schemas['FrequencyView']

/** The backend's `FrequencyRequest` record, generated from its contract - shared shape for create and update. The
 * whole weekly cadence is sent every time (`FrequencyService.replaceWeeklyRules`), not a delta. */
export type FrequencyRequest = Schemas['FrequencyRequest']

export type FrequencyListParams = Query<'/masterdata/frequencies'> & { companyId: string; signal?: AbortSignal }

export function fetchFrequencies(params: FrequencyListParams): Promise<PageResponse<FrequencyView>> {
  const { companyId, signal, ...query } = params
  return apiRequest<PageResponse<FrequencyView>>('/masterdata/frequencies', { companyId, signal, query })
}

export function fetchFrequency(companyId: string, id: string, signal?: AbortSignal): Promise<FrequencyView> {
  return apiRequest<FrequencyView>(`/masterdata/frequencies/${id}`, { companyId, signal })
}

export function createFrequency(companyId: string, request: FrequencyRequest): Promise<FrequencyView> {
  return apiRequest<FrequencyView>('/masterdata/frequencies', { method: 'POST', companyId, body: request })
}

export function updateFrequency(companyId: string, id: string, request: FrequencyRequest): Promise<FrequencyView> {
  return apiRequest<FrequencyView>(`/masterdata/frequencies/${id}`, { method: 'PUT', companyId, body: request })
}

export function activateFrequency(companyId: string, id: string): Promise<FrequencyView> {
  return apiRequest<FrequencyView>(`/masterdata/frequencies/${id}/activate`, { method: 'POST', companyId })
}

export function deactivateFrequency(companyId: string, id: string): Promise<FrequencyView> {
  return apiRequest<FrequencyView>(`/masterdata/frequencies/${id}/deactivate`, { method: 'POST', companyId })
}

/** The backend's `FrequencyExceptionView` record, generated from its contract. `cutoffTimeOverride` is `null`
 * when the date does not replace the weekly rule's cutoff, which is the ordinary case. */
export type FrequencyExceptionView = Schemas['FrequencyExceptionView']

/** The backend's `FrequencyExceptionRequest` record, generated from its contract. `cutoffTimeOverride` is only valid
 * together with `serviceOverride: true` - a closed date has no cutoff - and the backend answers
 * 400 if it is sent anyway. */
export type FrequencyExceptionRequest = Schemas['FrequencyExceptionRequest']

export function fetchFrequencyExceptions(
  companyId: string, frequencyId: string, signal?: AbortSignal,
): Promise<FrequencyExceptionView[]> {
  return apiRequest<FrequencyExceptionView[]>(`/masterdata/frequencies/${frequencyId}/exceptions`, {
    companyId, signal,
  })
}

export function createFrequencyException(
  companyId: string, frequencyId: string, request: FrequencyExceptionRequest,
): Promise<FrequencyExceptionView> {
  return apiRequest<FrequencyExceptionView>(`/masterdata/frequencies/${frequencyId}/exceptions`, {
    method: 'POST', companyId, body: request,
  })
}

export function deleteFrequencyException(companyId: string, frequencyId: string, exceptionId: string): Promise<void> {
  return apiRequest<void>(`/masterdata/frequencies/${frequencyId}/exceptions/${exceptionId}`, {
    method: 'DELETE', companyId,
  })
}
