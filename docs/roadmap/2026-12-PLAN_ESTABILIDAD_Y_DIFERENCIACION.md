# Plan de estabilidad y diferenciación · TMS by EBIM vs Drivin

> Escrito el 2026-11-30 (noche), después de cuatro rondas de trabajo sobre `feature/tms-vs-drivin`
> (V77–V90, 3448 pruebas de backend y 874 de frontend en verde). En castellano para el negocio.
> Objetivo: que Grupo Valle Norte (y cualquier cliente de Drivin) elija EBIM porque la plataforma es
> **más estable**, **más completa** y **demuestra su valor**.

## 1 · Dónde estamos

- **Funcionalidad:** paridad con Drivin en ruteo, mapa en vivo, app del conductor, avisos al cliente,
  e-commerce básico; ventaja clara en finanzas del flete, documentos, almacén integrado e IA.
- **Riesgos de estabilidad:** mucho código nuevo integrado en horas; las pruebas automáticas pasan, pero
  falta (a) recorrer los flujos de punta a punta en un navegador contra el backend real, (b) medir con
  volumen real (10.000 pedidos al día, 300 vehículos), (c) CI corriendo en GitHub, (d) un ambiente de
  producción con respaldos, alertas y vuelta atrás ensayada.

## 2 · Frentes (ejecutados en paralelo esta noche)

| # | Frente | Por qué gana la venta | Entregable |
|---|---|---|---|
| E1 | **Pruebas de punta a punta (E2E)** con Playwright contra el stack local y los datos de Grupo Valle Norte | Estabilidad demostrable: cada flujo de la demo se prueba solo | Suite E2E de flujos críticos + script de humo |
| E2 | **Rendimiento a escala** (10.000 pedidos/día, 300 vehículos) | "¿Aguanta mi operación?" con números | Generador de volumen, medición por endpoint, índices y consultas corregidas |
| E3 | **Robustez del frontend** | Nada se rompe en pantalla frente al cliente | Manejo de errores por pantalla, estados de red, carga diferida y tamaño del bundle, accesibilidad |
| E4 | **Ingeniería de releases y operación** | Salir a producción sin miedo | CI completo, plantillas de PRD, respaldos/restauración, alertas, runbooks, vuelta atrás |
| E5 | **Conectores II**: Jumpseller, Tiendanube, SAP Business One | Drivin los lista; nosotros también | Tres conectores sobre el marco de ADR-038 |
| E6 | **Paridad con Drivin II**: registro de cobranza contra entrega, scorecard de conductores, POD en PDF al cliente | Distribución de consumo masivo cobra en la bodega | Funciones + ADR (sin mover dinero, D-01) |
| E7 | **Calidad de la IA**: evaluaciones y barandas | La IA no puede quedar mal en una demo | Banco de evaluación por función, pruebas de inyección, reportes |

## 3 · Lo que no se hace sin una persona

- Push, PR, despliegue a QAS o PRD, cambios en bases remotas, cuentas externas (Meta, Firebase, MailHub,
  Anthropic): quedan listos y documentados en `docs/operations/DEPLOY_CHECKLIST_2026-12_TMS_VS_DRIVIN.md`.

## 4 · Criterio de terminado

- Todas las suites en verde (backend, frontend, E2E local), migraciones contiguas, checklist de despliegue
  actualizado y un informe final con lo hecho, lo medido y lo pendiente.
