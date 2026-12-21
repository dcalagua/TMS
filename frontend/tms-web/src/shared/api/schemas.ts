import type { components, paths } from './api.gen'

/**
 * The shapes the backend publishes, generated from its OpenAPI contract (`npm run api:types`, EBIM guideline
 * F-02: types are generated, never written by hand). A type that mirrors a backend record is an alias of one
 * of these, under the name the screens already import:
 *
 *     export type ZoneView = Schemas['ZoneView']
 *     export type ZoneRequest = Schemas['ZoneRequest']
 *
 * See docs/frontend/API_TYPES.md.
 */
export type Schemas = components['schemas']

/** A path of the TMS API as the clients write it, without `/api/v1`: `'/fleet/vehicles'`, `'/orders/{id}'`. */
export type ApiPath = keyof paths extends infer K ? (K extends `/api/v1${infer P}` ? P : never) : never

type Method = 'get' | 'put' | 'post' | 'delete' | 'patch'

/**
 * The query parameters an operation takes, as its contract publishes them - a list's filters and its page:
 *
 *     export type ZoneListParams = Query<'/masterdata/zones'> & { companyId: string; signal?: AbortSignal }
 *
 * The path is the one the client calls, placeholders included; the method is `get` unless said otherwise.
 * `never` when the operation takes no query, so a typo in the path does not pass for an empty one.
 */
export type Query<P extends ApiPath, M extends Method = 'get'> = NonNullable<
  paths[`/api/v1${P}`][M] extends { parameters: { query?: infer Q } } ? Q : never
>
