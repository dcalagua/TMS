import type { components } from './api.gen'

/**
 * The shapes the backend publishes, generated from its OpenAPI contract (`npm run api:types`, EBIM guideline
 * F-02: types are generated, never written by hand). A type that mirrors a backend record is an alias of one
 * of these, under the name the screens already import:
 *
 *     export type ZoneView = Schemas['ZoneView']
 *
 * See docs/frontend/API_TYPES.md.
 */
export type Schemas = components['schemas']
