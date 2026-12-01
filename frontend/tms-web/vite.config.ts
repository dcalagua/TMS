import { createHash } from 'node:crypto'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { defineConfig } from 'vitest/config'
import type { Plugin } from 'vite'
import react from '@vitejs/plugin-react'

/**
 * Sella `dist/sw.js` con la huella del build y con los ficheros que debe precachear (ADR-019 §1).
 *
 * <h2>Por qué no basta con la caché en tiempo de ejecución</h2>
 * Un service worker nuevo puede activarse en el primer arranque SIN señal (las pestañas viejas ya
 * se cerraron). Al activarse borra las cachés del build anterior, y su `index.html` apunta a
 * ficheros con hash nuevos que nadie ha descargado todavía: pantalla en blanco justo donde el
 * portal tiene que funcionar. Por eso instala ya con la entrada de la app y las pantallas del
 * portal (y lo que estas importan), no con todo: Reportes o Planificación no hacen falta en ruta.
 *
 * <p>La huella cambia `sw.js` en cada despliegue, que es lo que hace que el navegador vea una
 * versión nueva y la app ofrezca «Nueva versión disponible».
 */
function serviceWorkerBuildStamp(): Plugin {
  let precache: string[] = []
  let buildId = 'dev'
  return {
    name: 'etms-sw-build-id',
    apply: 'build',
    generateBundle(_options, bundle) {
      const chunks = Object.values(bundle).filter((item) => item.type === 'chunk')
      const byName = new Map(chunks.map((chunk) => [chunk.fileName, chunk]))
      const wanted = new Set<string>()
      const visit = (fileName: string) => {
        if (wanted.has(fileName)) return
        const chunk = byName.get(fileName)
        if (!chunk) return
        wanted.add(fileName)
        chunk.viteMetadata?.importedCss.forEach((css) => wanted.add(css))
        chunk.imports.forEach(visit)
      }
      // Raíces: la entrada, la app que esta monta con `import()` (bootstrap, E3), el diccionario
      // inglés (por si el transportista usa la app en inglés) y las pantallas del portal.
      chunks
        .filter((chunk) => chunk.isEntry || chunk.moduleIds.some((id) =>
          id.includes('/src/pages/portal/') || id.endsWith('/src/bootstrap.tsx') || id.endsWith('/src/lib/i18n.en.ts')))
        .forEach((chunk) => visit(chunk.fileName))
      precache = [...wanted].sort().map((fileName) => `/${fileName}`)
      buildId = createHash('sha256').update(Object.keys(bundle).sort().join('\n')).digest('hex').slice(0, 12)
    },
    writeBundle(options) {
      const file = join(options.dir ?? 'dist', 'sw.js')
      if (!existsSync(file)) return
      const source = readFileSync(file, 'utf8')
        .replace('"__ETMS_BUILD_ID__"', JSON.stringify(buildId))
        .replace('[] /* __ETMS_PRECACHE__ */', JSON.stringify(precache))
      writeFileSync(file, source)
    },
  }
}

/**
 * `<link rel="modulepreload">` para la app que `main.tsx` monta con `import('./bootstrap')`.
 *
 * El arranque espera al diccionario del idioma antes de importar la app (`src/main.tsx`), y Vite
 * solo precarga en `index.html` lo que la entrada importa de forma estática. Sin esto, el
 * navegador descubriría el trozo de la app —y React, MUI, Supabase…— solo después de ejecutar
 * `main`: una ida y vuelta más en cada arranque. Con esto se piden todos a la vez desde el HTML.
 */
function preloadBootstrap(): Plugin {
  return {
    name: 'etms-preload-bootstrap',
    apply: 'build',
    transformIndexHtml: {
      order: 'post',
      handler(_html, ctx) {
        const bundle = ctx.bundle
        if (!bundle) return
        const chunks = Object.values(bundle).filter((item) => item.type === 'chunk')
        const byName = new Map(chunks.map((chunk) => [chunk.fileName, chunk]))
        const collect = (fileName: string, into: Set<string>) => {
          if (into.has(fileName)) return
          const chunk = byName.get(fileName)
          if (!chunk) return
          into.add(fileName)
          chunk.imports.forEach((child) => collect(child, into))
        }
        const already = new Set<string>()
        chunks.filter((chunk) => chunk.isEntry).forEach((chunk) => collect(chunk.fileName, already))
        const boot = chunks.find((chunk) => chunk.facadeModuleId?.endsWith('/src/bootstrap.tsx'))
        if (!boot) return
        const wanted = new Set<string>()
        collect(boot.fileName, wanted)
        // La CSS que ya enlaza la entrada no se repite.
        const linkedCss = new Set<string>()
        already.forEach((fileName) => byName.get(fileName)?.viteMetadata?.importedCss.forEach((file) => linkedCss.add(file)))
        const css = new Set<string>()
        wanted.forEach((fileName) => byName.get(fileName)?.viteMetadata?.importedCss.forEach((file) => {
          if (!linkedCss.has(file)) css.add(file)
        }))
        return [
          ...[...wanted].filter((fileName) => !already.has(fileName)).map((fileName) => ({
            tag: 'link', injectTo: 'head' as const, attrs: { rel: 'modulepreload', crossorigin: '', href: `/${fileName}` },
          })),
          ...[...css].map((fileName) => ({
            tag: 'link', injectTo: 'head' as const, attrs: { rel: 'stylesheet', crossorigin: '', href: `/${fileName}` },
          })),
        ]
      },
    },
  }
}

/**
 * Los trozos de terceros (E3). Separarlos de la app tiene dos efectos: ningún trozo supera los
 * 500 kB, y un despliegue que solo cambia pantallas no invalida en la caché del navegador
 * React, MUI ni Supabase, que cambian una vez por trimestre.
 *
 * Los que solo usan pantallas perezosas (gráficos, mapas) tienen su propio trozo y siguen
 * descargándose solo cuando se abre una de esas pantallas. Dos que no se agrupan, a propósito:
 * - Los iconos: cada uno es un módulo diminuto, y juntarlos haría bajar en el arranque los de
 *   todas las pantallas.
 * - Los selectores de fecha (`@mui/x-date-pickers`): el arranque monta su `LocalizationProvider`
 *   (ver `DatePickersProvider.tsx`), y un grupo arrastraría con él todos los selectores. Sin grupo,
 *   el reparto automático deja el proveedor en el arranque y los selectores en las pantallas.
 */
const VENDOR_GROUPS = [
  { name: 'vendor-react', priority: 40, test: /[\\/]node_modules[\\/](react|react-dom|scheduler|react-router|react-router-dom|cookie|set-cookie-parser)[\\/]/ },
  { name: 'vendor-mui', priority: 30, test: /[\\/]node_modules[\\/](@mui[\\/](material|system|utils|styled-engine|private-theming|core-downloads-tracker|types)|@emotion|@popperjs|react-transition-group|react-is|stylis|clsx|hoist-non-react-statics|prop-types|@babel[\\/]runtime)[\\/]/ },
  { name: 'vendor-supabase', priority: 30, test: /[\\/]node_modules[\\/](@supabase|tslib|iceberg-js)[\\/]/ },
  { name: 'vendor-charts', priority: 30, test: /[\\/]node_modules[\\/](recharts|victory-vendor|d3-[\\w-]+|internmap|@reduxjs|redux|react-redux|reselect|immer|decimal\\.js-light|es-toolkit|eventemitter3|tiny-invariant|use-sync-external-store)[\\/]/ },
  { name: 'vendor-leaflet', priority: 30, test: /[\\/]node_modules[\\/]leaflet[\\/]/ },
  { name: 'vendor-data', priority: 20, test: /[\\/]node_modules[\\/](@tanstack|react-hook-form)[\\/]/ },
]

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), serviceWorkerBuildStamp(), preloadBootstrap()],
  server: {
    // El backend se alcanza por URL absoluta (VITE_API_BASE_URL), no por proxy de desarrollo,
    // para que local y desplegado ejerciten exactamente el mismo camino de código.
    port: 5173,
    strictPort: false,
  },
  /**
   * Las dependencias que solo se alcanzan desde una ruta perezosa, declaradas a mano.
   *
   * <h2>El fallo que esto cierra</h2>
   * Al arrancar, Vite pre-empaqueta las dependencias que encuentra recorriendo el grafo desde
   * `index.html`. `recharts` y `@googlemaps/js-api-loader` no están en ese grafo: cuelgan de
   * pantallas que se cargan con `lazy()`, así que Vite no los ve hasta que alguien abre
   * Destinos o Reportes por primera vez. Ahí lanza una optimización nueva, cambia el `?v=` de
   * TODAS las dependencias y devuelve `504 (Outdated Optimize Dep)` a las peticiones que ya
   * estaban en vuelo con el hash viejo — que es justo el `import()` de la pantalla que acaba de
   * pedirse. El resultado es «Failed to fetch dynamically imported module» al abrir la pantalla,
   * y se arregla recargando, que no es un arreglo.
   *
   * <p>Declaradas aquí entran en la primera pasada, con el resto: no hay segunda optimización y
   * por tanto no hay hash que se invalide a mitad de sesión.
   *
   * <p>Solo afecta al servidor de desarrollo. `vite build` recorre el grafo entero, incluidos
   * los `import()`, y nunca tuvo este problema.
   */
  optimizeDeps: {
    include: ['recharts', '@googlemaps/js-api-loader'],
  },
  build: {
    outDir: 'dist',
    // No source maps in the production build, because nothing consumes them and the artefact is
    // public. `true` handed the full source of a private product to anyone who opened dev tools.
    // 'hidden' was the first attempt and was not enough: it only drops the //# sourceMappingURL
    // comment. The maps are still written next to each chunk in dist/assets, amplify.yml
    // publishes dist with `files: '**/*'`, and every chunk name is public in index.html - so the
    // full source stayed one request away at `<chunk>.js.map`. Hiding the pointer is not hiding
    // the file.
    //
    // If an error-tracking service is ever added, generate maps only for that service: build
    // with maps, upload them from the pipeline, then delete every *.map from dist before the
    // artefact is published - never ship them inside it. Until then, `false`.
    sourcemap: false,
    rolldownOptions: {
      output: {
        codeSplitting: {
          groups: VENDOR_GROUPS,
        },
      },
    },
  },
  test: {
    environment: 'jsdom',
    globals: false,
    // MUI renderiza a través de Emotion, que inyecta estilos por componente y hace que un
    // montaje pese bastante más que un markup plano. Los 5s por defecto de Vitest se quedan
    // cortos con varios workers compartiendo máquina.
    testTimeout: 20_000,
    hookTimeout: 20_000,
    setupFiles: ['./src/test/setup.ts'],
    // Las fechas se dibujan en el huso del navegador, y los fixtures están escritos en hora de
    // Lima. Sin fijarlo, la suite pasa en una máquina de Lima y falla en el CI, que corre en UTC.
    env: { TZ: 'America/Lima' },
    include: ['src/**/*.{test,spec}.{ts,tsx}'],
  },
})
