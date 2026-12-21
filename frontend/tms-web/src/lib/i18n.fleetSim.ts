// ── Simulador de flota (ADR-040) ──
// Planificación › «Simulador de flota»: el día de un plan con otras flotas, ventanas o depósitos.
// Su propio mapa, fundido en `i18n.ts`. La clave sigue siendo el texto en español.
export const EN_FLEET_SIM: Record<string, string> = {
  // Página y formulario
  "Simulador de flota": "Fleet simulator",
  "Simular flota": "Simulate fleet",
  "¿Con cuántos camiones atiendes el día a tiempo y cuánto cuesta cada opción? Se simula con el optimizador; nada se guarda.":
    "How many trucks serve the day on time, and what does each option cost? Simulated with the optimiser; nothing is saved.",
  "Escenarios": "Scenarios",
  "Plan a simular": "Plan to simulate",
  "Planes en borrador: sus pedidos elegibles y su flota libre.": "Draft plans: their eligible orders and free fleet.",
  "No hay planes en borrador entre {{from}} y {{to}}.": "No draft plans between {{from}} and {{to}}.",
  "Tamaño de flota": "Fleet size",
  "Tipo de camión": "Truck type",
  "El más común de la flota libre": "The most common in the free fleet",
  "Si faltan camiones, se suman copias de uno real: se costean como él.":
    "Missing trucks are added as copies of a real one and costed as it.",
  "Ventanas horarias más amplias": "Wider time windows",
  "Abrir cada ventana": "Open each window",
  "{{m}} min antes y después": "{{m}} min before and after",
  "Segundo depósito": "Second depot",
  "Depósito": "Depot",
  "Camiones que salen de él": "Trucks leaving from it",
  "{{n}} escenarios (máx. {{max}})": "{{n}} scenarios (max. {{max}})",
  "Simular": "Simulate",
  "Simulando": "Simulating",
  "Simulando {{n}} escenarios con el optimizador... puede tardar hasta un minuto.":
    "Simulating {{n}} scenarios with the optimiser... it can take up to a minute.",
  "Elige un plan y los escenarios": "Choose a plan and the scenarios",
  "La flota actual se simula siempre como base. Cada escenario cambia una sola cosa.":
    "The current fleet is always simulated as the baseline. Each scenario changes one thing.",
  // Escenarios
  "Flota actual ({{n}})": "Current fleet ({{n}})",
  "{{n}} camiones": "{{n}} trucks",
  "{{n}} camiones {{type}}": "{{n}} {{type}} trucks",
  "Ventanas +{{m}} min": "Windows +{{m}} min",
  "2.º depósito {{depot}}": "2nd depot {{depot}}",
  // La frase
  "Con {{n}} camiones atiendes todo a tiempo": "With {{n}} trucks you serve everything on time",
  "Con tu flota actual atiendes todo a tiempo usando {{n}} camiones":
    "Your current fleet serves everything on time using {{n}} trucks",
  "con {{n}}, {{what}}": "with {{n}}, {{what}}",
  "{{n}} paradas tarde": "{{n}} stops late",
  "{{n}} sin asignar": "{{n}} unassigned",
  " y ": " and ",
  "Ningún escenario atiende todo a tiempo; el mejor es «{{label}}» con {{what}}":
    "No scenario serves everything on time; the best is “{{label}}” with {{what}}",
  "ahorro {{amount}}/día vs hoy": "saves {{amount}}/day vs today",
  "{{amount}}/día más que hoy": "{{amount}}/day more than today",
  "{{orders}} pedidos del {{date}} · flota libre {{fleet}} · {{seconds}} s de cálculo":
    "{{orders}} orders on {{date}} · free fleet {{fleet}} · {{seconds}} s of computing",
  "{{n}} fuera del calendario de ese día": "{{n}} outside that day's calendar",
  "Algún escenario no terminó dentro del tiempo máximo. Simula menos escenarios a la vez.":
    "A scenario did not finish within the time limit. Simulate fewer scenarios at once.",
  // Indicadores, gráficos y tabla
  "Camiones": "Trucks",
  "Costo por día": "Cost per day",
  "CO₂ estimado": "Estimated CO₂",
  "CO₂": "CO₂",
  "Falta factor de emisión": "Emission factor missing",
  "igual que hoy": "same as today",
  "{{v}} menos que hoy": "{{v}} less than today",
  "{{v}} más que hoy": "{{v}} more than today",
  "Paradas fuera de hora": "Stops out of time",
  "Paradas tarde": "Late stops",
  "Paradas tarde y sin asignar por escenario": "Late and unassigned stops per scenario",
  "Costo por escenario": "Cost per scenario",
  "Kilómetros por escenario": "Kilometres per scenario",
  "Comparación de escenarios": "Scenario comparison",
  "Escenario": "Scenario",
  "Costo/día": "Cost/day",
  "vs hoy": "vs today",
  "Recomendado": "Recommended",
  "Hoy": "Today",
  "+{{n}} simulados": "+{{n}} simulated",
  "Camiones que no existen: copias de uno real, costeadas como él.":
    "Trucks that do not exist: copies of a real one, costed as it.",
  "Sin tiempo": "Out of time",
  "No terminó dentro del tiempo máximo.": "Did not finish within the time limit.",
  "Distancias estimadas por coordenadas. Todos los escenarios usan la misma regla, así que la comparación es válida.":
    "Distances estimated from coordinates. Every scenario uses the same rule, so the comparison holds.",
  "Distancias por carretera.": "Road distances.",
  "Cada búsqueda tuvo {{s}} s como máximo.": "Each search had at most {{s}} s.",
  // Por qué no hay costo o no hay escenario
  "Falta tarifa para algún viaje": "A trip has no rate card",
  "Falta perfil de costo de flota propia": "Own-fleet cost profile missing",
  "Costo incompleto": "Incomplete cost",
  "{{n}} de {{total}} viajes con algún cargo sin calcular.": "{{n}} of {{total}} trips with a charge that was not calculated.",
  "El costo de los escenarios marcados «Costo incompleto» puede quedarse corto: alguna tarifa cobra algo que no se pudo calcular porque falta un dato. Revisa que las paradas tengan coordenadas, los pedidos su peso, volumen y pallets, y las unidades sus medidas.":
    "The cost of the scenarios marked «Incomplete cost» may fall short: some rate charges for something that could not be calculated because a datum is missing. Check that the stops have coordinates, the orders their weight, volume and pallets, and the trucks their dimensions.",
  "Monedas distintas": "Different currencies",
  "No resuelto": "Not solved",
  "Tipo de vehículo sin camiones": "Vehicle type without trucks",
  "No hay flota libre ese día": "No free fleet that day",
  "Depósito no encontrado": "Depot not found",
  "El depósito no tiene coordenadas": "The depot has no coordinates",
  "Es el mismo origen del plan": "It is the plan's own origin",
  "La flota es muy chica para repartirla": "The fleet is too small to split",
  "Flota demasiado grande": "Fleet too large",
  "El optimizador falló": "The optimiser failed",
  "Todos los escenarios atienden el día a tiempo": "Every scenario serves the day on time",
  "Ninguna parada tarde ni sin asignar.": "No late or unassigned stops.",
  "Hoy · {{n}} camiones": "Today · {{n}} trucks",
};
