#!/usr/bin/env node
// =============================================================================
// OpenAPI contract -> TypeScript types (EBIM guideline F-02: types are GENERATED).
// -----------------------------------------------------------------------------
//   node scripts/openapi-types.mjs snapshot [--check]
//       Takes the document the backend generated - OpenApiContractIntegrationTest
//       writes it to backend/tms-api/target/openapi/tms-api.json - and stores it,
//       normalised, in openapi/tms-api.json at the repository root, which is what
//       is versioned. With --check it writes nothing and fails when the backend's
//       contract is no longer the versioned one.
//
//   node scripts/openapi-types.mjs types [--check]
//       openapi/tms-api.json -> src/shared/api/api.gen.ts. With --check it writes
//       nothing and fails when the versioned file is not what the contract gives.
//
// The frontend NEVER needs the backend to build: it reads the snapshot, which is
// refreshed on purpose when a DTO changes. See docs/frontend/API_TYPES.md.
// `snapshot` needs no dependency, so CI can run it in the backend job with a bare
// Node; `types` imports openapi-typescript.
// =============================================================================
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join, relative } from 'node:path'
import { fileURLToPath } from 'node:url'

const FRONTEND = join(dirname(fileURLToPath(import.meta.url)), '..')
const REPOSITORY = join(FRONTEND, '..', '..')
const GENERATED_BY_BACKEND = join(REPOSITORY, 'backend/tms-api/target/openapi/tms-api.json')
const SNAPSHOT = join(REPOSITORY, 'openapi/tms-api.json')
const TYPES = join(FRONTEND, 'src/shared/api/api.gen.ts')

const [command, ...flags] = process.argv.slice(2)
const checkOnly = flags.includes('--check')

const HEADER = `/* eslint-disable */
// =============================================================================
// GENERATED - do not edit by hand.
//
// Comes from openapi/tms-api.json (the contract the backend publishes) through
// \`npm run api:types\`. To change a type, change the Java record, refresh the
// snapshot and generate this file again. See docs/frontend/API_TYPES.md.
// =============================================================================
`

function sortedKeys(object) {
  return Object.fromEntries(Object.keys(object).sort().map((key) => [key, object[key]]))
}

/**
 * What is versioned: the document without what depends on where it ran.
 * `servers` is MockMvc's URL; paths, schemas and tags are sorted so that a pull
 * request's diff shows what changed and not a reordering - the order springdoc
 * meets the controllers in is the classpath scan's, which need not be the same
 * on a developer's machine and on the CI runner.
 */
function normalise(document) {
  const { servers: _servers, ...rest } = document
  return {
    ...rest,
    ...(rest.tags ? { tags: [...rest.tags].sort((a, b) => a.name.localeCompare(b.name, 'en')) } : {}),
    paths: sortedKeys(rest.paths ?? {}),
    components: {
      ...rest.components,
      schemas: sortedKeys(rest.components?.schemas ?? {}),
    },
  }
}

function asText(document) {
  return `${JSON.stringify(document, null, 2)}\n`
}

function fail(message) {
  console.error(`✗ ${message}`)
  process.exit(1)
}

async function generateTypes() {
  const { default: openapiTS, astToString } = await import('openapi-typescript')
  const contract = JSON.parse(readFileSync(SNAPSHOT, 'utf8'))
  const ast = await openapiTS(contract, {
    // No backend response carries fields outside its record: an object that
    // declares no `additionalProperties` is NOT an open dictionary.
    additionalProperties: false,
  })
  return HEADER + astToString(ast)
}

async function main() {
  if (command === 'snapshot') {
    if (!existsSync(GENERATED_BY_BACKEND)) {
      fail(`${relative(REPOSITORY, GENERATED_BY_BACKEND)} does not exist. Generate it with (Docker running):\n`
        + '  cd backend/tms-api && ./mvnw test -Dtest=OpenApiContractIntegrationTest')
    }
    const fresh = asText(normalise(JSON.parse(readFileSync(GENERATED_BY_BACKEND, 'utf8'))))
    if (checkOnly) {
      const current = existsSync(SNAPSHOT) ? readFileSync(SNAPSHOT, 'utf8') : ''
      if (current !== fresh) {
        fail('The backend contract changed and openapi/tms-api.json did not. In frontend/tms-web: '
          + 'npm run api:spec && npm run api:types, then commit both files with the Java change.')
      }
      console.log('✓ openapi/tms-api.json matches the backend contract')
      return
    }
    mkdirSync(dirname(SNAPSHOT), { recursive: true })
    writeFileSync(SNAPSHOT, fresh)
    console.log(`✓ ${relative(REPOSITORY, SNAPSHOT)} updated`)
    return
  }

  if (command === 'types') {
    const fresh = await generateTypes()
    if (checkOnly) {
      const current = existsSync(TYPES) ? readFileSync(TYPES, 'utf8') : ''
      if (current !== fresh) {
        fail(`${relative(FRONTEND, TYPES)} is not what openapi/tms-api.json gives: `
          + 'npm run api:types (it is never edited by hand)')
      }
      console.log(`✓ ${relative(FRONTEND, TYPES)} matches openapi/tms-api.json`)
      return
    }
    writeFileSync(TYPES, fresh)
    console.log(`✓ ${relative(FRONTEND, TYPES)} generated`)
    return
  }

  fail('Usage: node scripts/openapi-types.mjs <snapshot|types> [--check]')
}

await main()
