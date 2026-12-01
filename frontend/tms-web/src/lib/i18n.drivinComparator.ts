// ── Comparador Drivin vs EBIM ──
// Planificación › «Comparador Drivin»: la exportación de rutas de Drivin medida y re-planificada con
// la misma regla. Su propio mapa, fundido en `i18n.en.ts`. La clave sigue siendo el texto en español.
export const EN_DRIVIN_COMPARATOR: Record<string, string> = {
  // Navegación y paleta
  "Comparador Drivin": "Drivin comparator",
  "Comparar con Drivin": "Compare with Drivin",
  "Suba sus rutas de Drivin y vea cuánto ahorra EBIM": "Upload your Drivin routes and see how much EBIM saves",
  // Página y carga
  "Comparador Drivin vs EBIM": "Drivin vs EBIM comparator",
  "Suba la exportación de rutas de Drivin: EBIM mide esas rutas y planifica las mismas paradas con la misma flota, con la misma regla. No se guarda nada.":
    "Upload the Drivin route export: EBIM measures those routes and plans the same stops with the same fleet, on the same ruler. Nothing is saved.",
  "1. Exportación de Drivin": "1. Drivin export",
  "Arrastre aquí la exportación de rutas de Drivin (.xlsx o .csv), o haga clic para elegirla":
    "Drop the Drivin route export (.xlsx or .csv) here, or click to choose it",
  "Una fila por parada: ruta o patente, secuencia, cliente, coordenadas o dirección; ventanas, servicio y peso si los tiene. Hasta 2.000 paradas.":
    "One row per stop: route or plate, sequence, customer, coordinates or address; windows, service time and weight if present. Up to 2,000 stops.",
  "Costo por km (S/)": "Cost per km (S/)",
  "Se aplica igual a ambos planes.": "Applied equally to both plans.",
  "Comparar con EBIM": "Compare with EBIM",
  "Comparando": "Comparing",
  "Midiendo las rutas de Drivin y optimizando con EBIM... puede tardar hasta un minuto.":
    "Measuring the Drivin routes and optimising with EBIM... it can take up to a minute.",
  // Titular
  "EBIM recorre {{p}} % menos km con {{n}} camiones menos": "EBIM drives {{p}} % fewer km with {{n}} fewer trucks",
  "EBIM recorre {{p}} % menos km con 1 camión menos": "EBIM drives {{p}} % fewer km with 1 truck fewer",
  "EBIM recorre {{p}} % menos km con la misma flota": "EBIM drives {{p}} % fewer km with the same fleet",
  "EBIM atiende las mismas paradas con {{n}} camiones menos": "EBIM serves the same stops with {{n}} fewer trucks",
  "EBIM y Drivin quedan parejos en kilómetros: revise el detalle por ruta":
    "EBIM and Drivin are even on kilometres: check the per-route detail",
  "{{stops}} paradas · {{routes}} rutas de Drivin · mismo depósito, misma flota y misma regla de medición":
    "{{stops}} stops · {{routes}} Drivin routes · same depot, same fleet and same measuring ruler",
  "Optimizado en {{s}} s": "Optimised in {{s}} s",
  "Distancias por carretera": "Road distances",
  "{{n}} sin coordenadas (fuera de ambos planes)": "{{n}} without coordinates (left out of both plans)",
  // Indicadores
  "Camiones usados": "Trucks used",
  "Drivin: {{v}} · {{d}}": "Drivin: {{v}} · {{d}}",
  "{{n}} menos": "{{n}} fewer",
  "igual": "same",
  "Drivin: {{v}}": "Drivin: {{v}}",
  "Drivin: {{v}} · −{{p}} %": "Drivin: {{v}} · −{{p}} %",
  "Drivin: {{v}} · +{{p}} %": "Drivin: {{v}} · +{{p}} %",
  "Indique un costo por km": "Enter a cost per km",
  "CO₂ estimado: Drivin {{d}} · EBIM {{e}} · {{s}} menos (factor {{f}} kg CO₂e/km, igual para ambos)":
    "Estimated CO₂: Drivin {{d}} · EBIM {{e}} · {{s}} less (factor {{f}} kg CO₂e/km, the same for both)",
  // Gráfico y mapas
  "Kilómetros por camión": "Kilometres per truck",
  "Kilómetros por camión, Drivin y EBIM": "Kilometres per truck, Drivin and EBIM",
  "Camión {{n}}": "Truck {{n}}",
  "Rutas de Drivin ({{n}})": "Drivin routes ({{n}})",
  "Mapa de las rutas de Drivin": "Map of the Drivin routes",
  "Rutas de EBIM ({{n}})": "EBIM routes ({{n}})",
  "Mapa de las rutas de EBIM": "Map of the EBIM routes",
  // Tabla
  "Detalle por ruta": "Per-route detail",
  "Km": "Km",
  "Carga": "Load",
  "Uso": "Use",
  "Km según Drivin": "Km per Drivin",
  "Rutas abiertas desde el depósito, mismo tiempo de servicio y misma hora de salida; «Km según Drivin» es la cifra del archivo y no se usa para comparar.":
    "Open routes from the depot, same service time and same departure time; «Km per Drivin» is the file's figure and is not used to compare.",
  "{{n}} paradas sin coordenadas quedaron fuera de ambos planes por igual.":
    "{{n}} stops without coordinates were left out of both plans equally.",
  "Misma regla de medición para ambos planes: distancias por carretera.":
    "Same measuring ruler for both plans: road distances.",
  "Misma regla de medición para ambos planes: distancias estimadas en línea recta.":
    "Same measuring ruler for both plans: straight-line estimated distances.",
  // Mapeo
  "Mapeo de columnas ({{n}} reconocidas)": "Column mapping ({{n}} recognised)",
  "Revisar": "Review",
  "El preset «Drivin rutas» reconoció las columnas del archivo. Si alguna quedó mal, corríjala y vuelva a comparar.":
    "The «Drivin routes» preset recognised the file's columns. If any is wrong, correct it and compare again.",
  "— Sin columna —": "— No column —",
  "Volver a comparar": "Compare again",
  "Vehículo / patente": "Vehicle / plate",
  "Secuencia": "Sequence",
  "Código cliente": "Customer code",
  "Coordenadas (lat, lon)": "Coordinates (lat, lon)",
  "Ventana inicio": "Window start",
  "Ventana fin": "Window end",
  "Ventana (rango)": "Window (range)",
  "Volumen (m³)": "Volume (m³)",
  "Km de Drivin": "Drivin km",
  "Latitud del depósito": "Depot latitude",
  "Longitud del depósito": "Depot longitude",
  // Excel
  "Drivin vs EBIM": "Drivin vs EBIM",
  "Carga (kg)": "Load (kg)",
  "Uso de capacidad (%)": "Capacity use (%)",
  "Km informados por Drivin": "Km reported by Drivin",
  "TOTAL": "TOTAL",
  "{{n}} vehículos": "{{n}} vehicles",
  "Ahorro EBIM (km)": "EBIM saving (km)",
  "Ahorro EBIM (%)": "EBIM saving (%)",
};
