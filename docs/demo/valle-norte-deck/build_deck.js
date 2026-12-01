// Deck: TMS by EBIM · Propuesta para Grupo Valle Norte (datos ficticios de demostración)
const path = require("path");
const pptxgen = require("pptxgenjs");
const React = require("react");
const ReactDOMServer = require("react-dom/server");
const sharp = require("sharp");
const md = require("react-icons/md");
const { applyTheme } = require(process.env.SKILL_DIR + "/scripts/apply_theme.js");

const SHOTS = process.env.SHOTS;
const OUT = process.env.OUT;

const THEME = {
  name: "EBIM TMS",
  headFontFace: "Calibri",
  bodyFontFace: "Calibri",
  colors: {
    dk1: "0F1B1C", lt1: "FFFFFF", dk2: "0F2E25", lt2: "F1F5F3",
    accent1: "1D7A52", accent2: "6D4AFF", accent3: "0E7C86",
    accent4: "C98A00", accent5: "C93C3C", accent6: "5C6B6C",
    hlink: "0E7C86", folHlink: "6D4AFF",
  },
};
const HEX = THEME.colors;

async function icon(Comp, color, size = 256) {
  const svg = ReactDOMServer.renderToStaticMarkup(React.createElement(Comp, { color: "#" + color, size }));
  const buf = await sharp(Buffer.from(svg)).png().toBuffer();
  return "image/png;base64," + buf.toString("base64");
}

(async () => {
  const pres = new pptxgen();
  pres.layout = "LAYOUT_WIDE"; // 13.333 x 7.5
  pres.author = "EBIM";
  pres.company = "EBIM";
  pres.title = "TMS by EBIM · Propuesta para Grupo Valle Norte";
  pres.theme = { headFontFace: THEME.headFontFace, bodyFontFace: THEME.bodyFontFace };
  const C = pres.SchemeColor;
  const W = 13.333;

  pres.defineSlideMaster({
    title: "TITLE_DARK",
    background: { color: HEX.dk2 },
    objects: [
      { placeholder: { options: { name: "title", type: "title", x: 0.8, y: 2.0, w: 11.7, h: 1.7,
        fontSize: 44, bold: true, color: C.background1, valign: "bottom", align: "left", margin: 0 }, text: "" } },
      { placeholder: { options: { name: "body", type: "body", x: 0.8, y: 3.9, w: 11.0, h: 1.2,
        fontSize: 20, color: "A8E6C8", valign: "top", align: "left", margin: 0 }, text: "" } },
    ],
  });
  pres.defineSlideMaster({
    title: "CONTENT",
    background: { color: HEX.lt1 },
    margin: [0.5, 0.6, 0.6, 0.6],
    objects: [
      { placeholder: { options: { name: "title", type: "title", x: 0.6, y: 0.35, w: 12.1, h: 0.85,
        fontSize: 30, bold: true, color: C.text2, valign: "middle", align: "left", margin: 0 }, text: "" } },
      { text: { text: "TMS by EBIM · Propuesta para Grupo Valle Norte · datos ficticios de demostración",
        options: { x: 0.6, y: 7.05, w: 10, h: 0.3, fontSize: 10, color: C.accent6, margin: 0 } } },
    ],
    slideNumber: { x: 12.35, y: 7.05, w: 0.4, h: 0.3, fontSize: 10, color: HEX.accent6 },
  });

  const shot = (f) => path.join(SHOTS, f);
  const I = {
    route: await icon(md.MdAltRoute, HEX.lt1), map: await icon(md.MdSatelliteAlt, HEX.lt1),
    money: await icon(md.MdPayments, HEX.lt1), ai: await icon(md.MdAutoAwesome, HEX.lt1),
    doc: await icon(md.MdDescription, HEX.lt1), chat: await icon(md.MdQuestionAnswer, HEX.lt1),
    trend: await icon(md.MdTrendingUp, HEX.lt1), lock: await icon(md.MdLock, HEX.lt1),
    phone: await icon(md.MdPhoneIphone, HEX.lt1), store: await icon(md.MdStorefront, HEX.lt1),
    upload: await icon(md.MdUploadFile, HEX.lt1), check: await icon(md.MdCheckCircle, HEX.lt1),
    warehouse: await icon(md.MdWarehouse, HEX.lt1), shield: await icon(md.MdShield, HEX.lt1),
    eye: await icon(md.MdVisibility, HEX.lt1), bulb: await icon(md.MdLightbulb, HEX.lt1),
  };
  const circleIcon = (slide, img, x, y, color, d = 0.6) => {
    slide.addShape(pres.shapes.OVAL, { x, y, w: d, h: d, fill: { color }, line: { color, width: 0 } });
    slide.addImage({ data: img, x: x + d * 0.2, y: y + d * 0.2, w: d * 0.6, h: d * 0.6 });
  };
  const card = (slide, x, y, w, h, fill = HEX.lt2) =>
    slide.addShape(pres.shapes.ROUNDED_RECTANGLE, { x, y, w, h, rectRadius: 0.12, fill: { color: fill },
      line: { color: "DCE5E1", width: 0.75 } });
  const frame = (slide, file, x, y, w) => {
    const h = w * (900 / 1440);
    slide.addShape(pres.shapes.ROUNDED_RECTANGLE, { x: x - 0.06, y: y - 0.06, w: w + 0.12, h: h + 0.12,
      rectRadius: 0.1, fill: { color: "FFFFFF" }, line: { color: "D5DFDB", width: 0.75 },
      shadow: { type: "outer", color: "000000", opacity: 0.18, blur: 8, offset: 3, angle: 90 } });
    slide.addImage({ path: shot(file), x, y, w, h });
    return h;
  };

  // 1. Portada
  pres.addSection({ title: "Apertura" });
  let s = pres.addSlide({ masterName: "TITLE_DARK", sectionTitle: "Apertura" });
  s.addText("Gobierne todo su transporte, con IA en cada paso", { placeholder: "title" });
  s.addText([{ text: "TMS by EBIM · Propuesta para Grupo Valle Norte", options: { breakLine: true } },
    { text: "1 de diciembre de 2026", options: { color: "C9D6D0", fontSize: 16 } }], { placeholder: "body" });
  circleIcon(s, I.ai, 0.8, 0.8, HEX.accent2, 0.9);
  s.addNotes("Abrir con la promesa: Drivin optimiza la ruta; EBIM gobierna el transporte completo, del almacén a la factura del transportista, con IA que lee, explica, predice y propone. Todos los datos de la demo son ficticios.");

  // 2. El punto de partida
  pres.addSection({ title: "El reto" });
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "El reto" });
  s.addText("Hoy la ruta está optimizada, pero el transporte no está gobernado", { placeholder: "title" });
  const pains = [
    [I.route, HEX.accent1, "Ruteo aislado", "La optimización vive en una herramienta; pedidos, almacén, documentos y facturas viven en otras y en Excel."],
    [I.eye, HEX.accent3, "Visibilidad que llega tarde", "Se ve dónde está el camión, pero no qué parada va a llegar tarde ni por qué, hasta que ya pasó."],
    [I.money, HEX.accent4, "Flete sin conciliar", "Facturas de transportistas con recargos, paradas extra, IGV y detracción revisados a mano."],
  ];
  pains.forEach(([img, col, t, d], i) => {
    const x = 0.6 + i * 4.1;
    card(s, x, 1.6, 3.8, 4.6);
    circleIcon(s, img, x + 0.35, 1.95, col, 0.8);
    s.addText(t, { x: x + 0.35, y: 3.0, w: 3.2, h: 0.6, fontSize: 22, bold: true, color: C.text2, margin: 0, isTextBox: true });
    s.addText(d, { x: x + 0.35, y: 3.7, w: 3.2, h: 2.2, fontSize: 16, color: C.text1, valign: "top", margin: 0, isTextBox: true });
  });
  s.addNotes("Validar con el cliente estos tres dolores. Preguntar: cuántos vehículos y paradas por día, qué GPS usan, cómo concilian facturas de transportistas.");

  // 3. La propuesta
  pres.addSection({ title: "La plataforma" });
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "La plataforma" });
  s.addText("Una sola plataforma, del pedido al pago del flete", { placeholder: "title" });
  const pillars = [
    [I.route, HEX.accent1, "Planifica", "Liberación con reglas, optimización de rutas a escala, simulador de flota, licitación a transportistas"],
    [I.map, HEX.accent3, "Ejecuta", "Mapa en vivo, app del conductor sin señal, POD con foto, firma y video, chat, avisos al cliente"],
    [I.money, HEX.accent4, "Liquida", "Conciliación de facturas con IGV, detracción y retención, provisiones, costo por servir, CO₂"],
    [I.ai, HEX.accent2, "Inteligencia", "Copiloto, riesgo de retraso predictivo, lectura de documentos, preguntas en lenguaje natural"],
  ];
  pillars.forEach(([img, col, t, d], i) => {
    const x = 0.6 + i * 3.08;
    card(s, x, 1.6, 2.85, 3.9);
    circleIcon(s, img, x + 0.3, 1.9, col, 0.75);
    s.addText(t, { x: x + 0.3, y: 2.85, w: 2.4, h: 0.55, fontSize: 22, bold: true, color: C.text2, margin: 0, isTextBox: true });
    s.addText(d, { x: x + 0.3, y: 3.45, w: 2.4, h: 1.9, fontSize: 14, color: C.text1, valign: "top", margin: 0, isTextBox: true });
  });
  card(s, 0.6, 5.8, 12.1, 0.9, "E7F3ED");
  circleIcon(s, I.warehouse, 0.85, 5.95, HEX.dk2, 0.6);
  s.addText("Integrado de fábrica con el almacén EWM by EBIM, e-commerce (Shopify, WooCommerce), Odoo y GPS (Geotab, Wialon, webhook)",
    { x: 1.65, y: 5.85, w: 10.9, h: 0.8, fontSize: 16, color: C.text2, valign: "middle", margin: 0, isTextBox: true });

  // 4. Inicio
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "La plataforma" });
  s.addText("El turno resumido por la IA, en la primera pantalla", { placeholder: "title" });
  frame(s, "02-inicio-light.png", 0.6, 1.45, 8.3);
  const homeBullets = [
    ["Resumen del turno", "La IA redacta qué pasa y qué atender primero; las reglas deciden los hallazgos"],
    ["Indicadores vivos", "Puntualidad, viajes en ruta, pedidos por planificar, km ahorrados"],
    ["Atención ahora", "Riesgos, ventanas incumplidas y facturas con diferencias, priorizados"],
    ["Ctrl + K", "Buscar o preguntar a la IA desde cualquier pantalla"],
  ];
  homeBullets.forEach(([h, d], i) => {
    const y = 1.5 + i * 1.3;
    s.addText(h, { x: 9.3, y, w: 3.5, h: 0.4, fontSize: 18, bold: true, color: C.accent1, margin: 0, isTextBox: true });
    s.addText(d, { x: 9.3, y: y + 0.4, w: 3.5, h: 0.8, fontSize: 14, color: C.text1, valign: "top", margin: 0, isTextBox: true });
  });

  // 5. Optimización
  pres.addSection({ title: "Planificar" });
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "Planificar" });
  s.addText("Optimización que se mide: mismo pedido, 73 % menos km", { placeholder: "title" });
  card(s, 0.6, 1.6, 5.6, 2.4, "E7F3ED");
  s.addText([{ text: "419,7 km", options: { color: HEX.accent6, strike: "sngStrike", fontSize: 28, breakLine: true } },
    { text: "111,6 km", options: { color: HEX.accent1, bold: true, fontSize: 60 } }],
    { x: 0.95, y: 1.75, w: 5.0, h: 1.6, margin: 0, valign: "middle", isTextBox: true });
  s.addText("Plan del día de CD Lurín: heurística vs optimizador, mismos pedidos y flota",
    { x: 0.95, y: 3.35, w: 5.0, h: 0.5, fontSize: 14, color: C.text1, margin: 0, isTextBox: true });
  const optStats = [["800", "paradas planificadas en ~21 s"], ["2", "depósitos en un mismo plan"], ["−41 %", "km pendientes al reoptimizar en ruta"]];
  optStats.forEach(([n, l], i) => {
    const y = 4.3 + i * 0.85;
    s.addText(n, { x: 0.6, y, w: 1.7, h: 0.7, fontSize: 32, bold: true, color: C.text2, margin: 0, valign: "middle", isTextBox: true });
    s.addText(l, { x: 2.35, y, w: 3.9, h: 0.7, fontSize: 16, color: C.text1, margin: 0, valign: "middle", isTextBox: true });
  });
  frame(s, "06b-tablero-de-planificacion-light.png", 6.55, 1.6, 6.15);
  s.addText("Simulador de flota: «con 9 camiones atiendes todo a tiempo; con 8, 4 paradas tarde»",
    { x: 6.55, y: 5.65, w: 6.15, h: 0.9, fontSize: 16, italic: true, color: C.accent3, margin: 0, valign: "top", isTextBox: true });
  s.addNotes("Cifras de la demo con distancias estimadas en línea recta; con OSRM son por carretera. No son una garantía de ahorro: se validan con los pedidos reales del cliente.");

  // 6. Mapa en vivo + riesgo
  pres.addSection({ title: "Ejecutar" });
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "Ejecutar" });
  s.addText("Saber qué camión llegará tarde, y por qué, antes de que pase", { placeholder: "title" });
  frame(s, "04-mapa-en-vivo-dark.png", 0.6, 1.45, 7.6);
  card(s, 8.6, 1.45, 4.1, 2.6, "EFEAFF");
  s.addText("91 %", { x: 8.9, y: 1.6, w: 3.6, h: 1.0, fontSize: 54, bold: true, color: C.accent2, margin: 0, isTextBox: true });
  s.addText("riesgo de retraso del camión de Carga Express en Lima Norte", { x: 8.9, y: 2.6, w: 3.6, h: 0.8, fontSize: 14, color: C.text1, margin: 0, valign: "top", isTextBox: true });
  s.addText("Factor: el transportista llega tarde a esa zona el 45 % de las veces", { x: 8.9, y: 3.35, w: 3.6, h: 0.65, fontSize: 12, italic: true, color: C.accent6, margin: 0, valign: "top", isTextBox: true });
  const execBullets = [
    "Aprende del historial propio y publica su calibración",
    "Reoptimiza lo pendiente desde la posición del camión",
    "GPS del celular, Geotab, Wialon o webhook",
    "Una posición informa; nunca cierra una parada sola",
  ];
  s.addText(execBullets.map((t, i) => ({ text: t, options: { bullet: true, breakLine: i < execBullets.length - 1 } })),
    { x: 8.6, y: 4.3, w: 4.1, h: 2.4, fontSize: 15, color: C.text1, paraSpaceAfter: 8, valign: "top", margin: 0, isTextBox: true });

  // 7. Conductor y cliente
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "Ejecutar" });
  s.addText("El conductor trabaja sin señal; el cliente se entera solo", { placeholder: "title" });
  // Portal en el teléfono: 390 x 844 px.
  s.addShape(pres.shapes.ROUNDED_RECTANGLE, { x: 0.62, y: 1.4, w: 2.61, h: 5.48, rectRadius: 0.25,
    fill: { color: HEX.dk1 }, line: { color: HEX.dk1, width: 0 } });
  s.addImage({ path: shot("11b-portal-parada-telefono.png"), x: 0.7, y: 1.49, w: 2.45, h: 5.3 });
  const drv = [
    [I.phone, HEX.accent1, "App del conductor", "Paradas, POD con foto, firma y video, confirmación de carga y chat con la oficina, todo funciona sin señal"],
    [I.chat, HEX.accent2, "Asistente por voz", "«Llegué y estaba cerrado» → la IA propone «Cliente cerrado»; el conductor confirma"],
    [I.store, HEX.accent3, "Avisos al cliente", "WhatsApp y correo: «Tu pedido salió», «El conductor llegó», «Entregado» con enlace de seguimiento"],
    [I.check, HEX.accent4, "Widget y encuesta", "Seguimiento en la web de Grupo Valle Norte y calificación de 5 estrellas tras la entrega"],
  ];
  drv.forEach(([img, col, t, d], i) => {
    const x = 3.6 + (i % 2) * 4.6, y = 1.55 + Math.floor(i / 2) * 2.65;
    card(s, x, y, 4.35, 2.4);
    circleIcon(s, img, x + 0.3, y + 0.3, col, 0.65);
    s.addText(t, { x: x + 1.1, y: y + 0.3, w: 3.0, h: 0.65, fontSize: 18, bold: true, color: C.text2, margin: 0, valign: "middle", isTextBox: true });
    s.addText(d, { x: x + 0.3, y: y + 1.05, w: 3.8, h: 1.25, fontSize: 14, color: C.text1, margin: 0, valign: "top", isTextBox: true });
  });

  // 8. IA
  pres.addSection({ title: "Inteligencia" });
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "Inteligencia" });
  s.addText("IA que lee, explica, predice y propone; usted decide", { placeholder: "title" });
  const aiCols = [
    ["Lee", HEX.accent3, I.doc, ["Facturas y guías desde una foto", "Pedidos desde correo, WhatsApp o Excel", "Exportaciones de Drivin al migrar"]],
    ["Explica", HEX.accent1, I.bulb, ["Resumen del turno", "Por qué una factura no cuadra", "Respuestas sobre sus propios datos"]],
    ["Predice", HEX.accent4, I.trend, ["Riesgo de retraso por parada", "Factores y calibración publicados", "Alertas proactivas en la campana"]],
    ["Propone", HEX.accent2, I.ai, ["Secuencia y plan optimizados", "Flota necesaria por escenario", "Direcciones normalizadas y ubicadas"]],
  ];
  aiCols.forEach(([t, col, img, items], i) => {
    const x = 0.6 + i * 3.08;
    card(s, x, 1.6, 2.85, 4.2);
    circleIcon(s, img, x + 0.3, 1.9, col, 0.7);
    s.addText(t, { x: x + 1.15, y: 1.9, w: 1.6, h: 0.7, fontSize: 24, bold: true, color: col, margin: 0, valign: "middle", isTextBox: true });
    s.addText(items.map((it, k) => ({ text: it, options: { bullet: true, breakLine: k < items.length - 1 } })),
      { x: x + 0.3, y: 2.9, w: 2.4, h: 2.7, fontSize: 15, color: C.text1, paraSpaceAfter: 10, valign: "top", margin: 0, isTextBox: true });
  });
  card(s, 0.6, 6.0, 12.1, 0.8, "EFEAFF");
  s.addText("Sin nombres, teléfonos ni direcciones hacia el modelo · cada llamada medida por empresa · tope diario · la persona confirma toda acción",
    { x: 0.9, y: 6.0, w: 11.6, h: 0.8, fontSize: 15, color: C.text2, valign: "middle", margin: 0, isTextBox: true });

  // 9. Pregúntale al TMS
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "Inteligencia" });
  s.addText("Pregúntele al TMS como le preguntaría a su jefe de tráfico", { placeholder: "title" });
  frame(s, "10-preguntale-al-tms.png", 4.4, 1.45, 8.3);
  const qs = ["¿Qué viajes están atrasados hoy y por qué?", "¿Qué transportista tuvo peor puntualidad este mes?",
    "¿Cuánto nos costó atender a cada cliente?", "¿Qué facturas tienen diferencias abiertas?"];
  qs.forEach((q, i) => {
    card(s, 0.6, 1.5 + i * 1.05, 3.5, 0.85, "EFEAFF");
    s.addText(q, { x: 0.8, y: 1.5 + i * 1.05, w: 3.2, h: 0.85, fontSize: 14, color: C.text2, valign: "middle", margin: 0, isTextBox: true });
  });
  s.addText("Solo lectura, con los permisos del usuario y solo su empresa; muestra qué datos consultó y enlaza a la pantalla de origen",
    { x: 0.6, y: 5.85, w: 3.5, h: 1.0, fontSize: 13, italic: true, color: C.accent6, valign: "top", margin: 0, isTextBox: true });

  // 10. Finanzas
  pres.addSection({ title: "Liquidar" });
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "Liquidar" });
  s.addText("El flete conciliado antes de pagar, con los impuestos de Perú", { placeholder: "title" });
  frame(s, "07-liquidacion-light.png", 0.6, 1.45, 7.6);
  const fin = [
    ["Factura F001-122", "Combustible cobrado al 15 % contra 8 % pactado: diferencia detectada y explicada por la IA"],
    ["IGV, detracción y retención", "Por régimen fiscal de la empresa; el TMS recibe y verifica, no emite"],
    ["Costo por servir", "Costo de cada viaje repartido por cliente, destino y ruta, más su CO₂"],
  ];
  fin.forEach(([h, d], i) => {
    const y = 1.5 + i * 1.7;
    card(s, 8.6, y, 4.1, 1.5);
    s.addText(h, { x: 8.85, y: y + 0.12, w: 3.7, h: 0.45, fontSize: 17, bold: true, color: C.accent1, margin: 0, isTextBox: true });
    s.addText(d, { x: 8.85, y: y + 0.55, w: 3.7, h: 0.9, fontSize: 13, color: C.text1, valign: "top", margin: 0, isTextBox: true });
  });

  // 11. ROI (ilustrativo)
  pres.addSection({ title: "Valor" });
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "Valor" });
  s.addText("Escenario ilustrativo: S/ 61 mil de ahorro al mes", { placeholder: "title" });
  s.addChart(pres.charts.BAR, [{ name: "Ahorro mensual (S/)", labels: ["Km evitados", "Facturas conciliadas", "Horas de planificación"], values: [52416, 5250, 3276] }], {
    x: 0.6, y: 1.5, w: 7.4, h: 4.9, barDir: "bar", chartColors: [HEX.accent1],
    showValue: true, dataLabelPosition: "outEnd", dataLabelFormatCode: "\"S/ \"#,##0", dataLabelFontSize: 13, dataLabelColor: HEX.dk1,
    dataLabelFontFace: "+mn-lt", catAxisLabelFontFace: "+mn-lt", valAxisLabelFontFace: "+mn-lt",
    catAxisLabelColor: HEX.dk1, catAxisLabelFontSize: 14, valAxisHidden: true,
    valGridLine: { style: "none" }, catGridLine: { style: "none" }, showLegend: false,
    showTitle: true, title: "Ahorro mensual estimado por palanca (S/)", titleFontSize: 14, titleColor: HEX.dk2, titleFontFace: "+mn-lt",
  });
  card(s, 8.4, 1.5, 4.3, 4.9);
  const roi = [
    ["S/ 731 mil", "al año (S/ 60.942 × 12)"],
    ["18.720 km", "menos al mes (15 % del recorrido)"],
    ["≈ 17 t CO₂", "evitadas al mes"],
  ];
  roi.forEach(([n, l], i) => {
    s.addText(n, { x: 8.7, y: 1.7 + i * 1.15, w: 3.8, h: 0.6, fontSize: 30, bold: true, color: C.text2, margin: 0, isTextBox: true });
    s.addText(l, { x: 8.7, y: 2.28 + i * 1.15, w: 3.8, h: 0.4, fontSize: 14, color: C.text1, margin: 0, isTextBox: true });
  });
  s.addText("Supuestos: 40 vehículos, 120 km por vehículo al día, 26 días, S/ 2,80 por km, 15 % menos km (conservador frente al 73 % de la demo), 1,5 % de S/ 350 mil de flete recuperado, 2 planificadores ahorran 60 % de 3 h diarias a S/ 35 la hora",
    { x: 8.7, y: 5.15, w: 3.8, h: 1.2, fontSize: 10, italic: true, color: C.accent6, valign: "top", margin: 0, isTextBox: true });
  s.addNotes("Cifras ilustrativas con supuestos explícitos; el TMS calcula el valor real en «Valor generado» con los datos del cliente, mostrando la fórmula de cada cifra.");

  // 12. Comparativo
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "Valor" });
  s.addText("Lo que Drivin cubre y lo que EBIM agrega", { placeholder: "title" });
  const hdr = (t) => ({ text: t, options: { bold: true, color: HEX.lt1, fill: { color: HEX.dk2 }, fontSize: 14 } });
  const row = (a, b, c) => [{ text: a, options: { bold: true, fontSize: 13, color: HEX.dk1 } },
    { text: b, options: { fontSize: 13, color: HEX.dk1 } }, { text: c, options: { fontSize: 13, color: HEX.dk1 } }];
  const rows = [
    [hdr("Capacidad"), hdr("Drivin (según su sitio)"), hdr("TMS by EBIM")],
    row("Optimización de rutas", "Núcleo del producto", "VRP a escala, multidepósito, simulador de flota, reoptimización en ruta"),
    row("Riesgo de retraso", "Sentinel, sin detalle público", "Predicción explicada por factores, con calibración publicada"),
    row("IA generativa", "No descrita", "Copiloto, preguntas en lenguaje natural, lectura de documentos, pedidos desde texto"),
    row("Facturas de transportistas", "Reporte de liquidación", "Conciliación con tolerancias, IGV, detracción, retención y provisiones"),
    row("Almacén", "Logo «WMS conectado»", "Integración nativa con EWM: despacho, plan y anulaciones"),
    row("Documentos", "Gestión documental genérica", "Guías y cargos con foto, verificación de placa y clave SRI"),
    row("Migración", "—", "Importación inteligente desde la exportación de Drivin"),
  ];
  s.addTable(rows, { x: 0.6, y: 1.45, w: 12.1, colW: [2.8, 3.6, 5.7], rowH: 0.62, valign: "middle",
    border: { type: "solid", pt: 0.75, color: "DCE5E1" }, fill: { color: "FFFFFF" }, margin: 0.08 });

  // 13. Seguridad
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "Valor" });
  s.addText("Seguridad por diseño, verificada", { placeholder: "title" });
  const sec = [
    [I.shield, HEX.accent1, "Aislamiento por empresa", "Cada consulta filtra por empresa en el servicio y otra vez en la base de datos (RLS)"],
    [I.lock, HEX.accent3, "Secretos cifrados", "Credenciales de GPS, tiendas y webhooks cifradas; se muestran una sola vez"],
    [I.eye, HEX.accent4, "Auditoría completa", "Quién cambió qué y cuándo, incluido cada uso de la IA medido por empresa"],
    [I.ai, HEX.accent2, "IA con datos mínimos", "Sin nombres, teléfonos ni direcciones; herramientas de solo lectura"],
  ];
  sec.forEach(([img, col, t, d], i) => {
    const x = 0.6 + (i % 2) * 6.15, y = 1.6 + Math.floor(i / 2) * 2.35;
    card(s, x, y, 5.95, 2.1);
    circleIcon(s, img, x + 0.3, y + 0.35, col, 0.75);
    s.addText(t, { x: x + 1.3, y: y + 0.3, w: 4.4, h: 0.55, fontSize: 19, bold: true, color: C.text2, margin: 0, isTextBox: true });
    s.addText(d, { x: x + 1.3, y: y + 0.85, w: 4.4, h: 1.1, fontSize: 14, color: C.text1, valign: "top", margin: 0, isTextBox: true });
  });
  s.addText("Revisión de seguridad de las superficies nuevas el 30-11-2026: sin hallazgos críticos; los altos y medios, corregidos",
    { x: 0.6, y: 6.4, w: 12.1, h: 0.5, fontSize: 13, italic: true, color: C.accent6, margin: 0, isTextBox: true });

  // 14. Plan de adopción
  pres.addSection({ title: "Cierre" });
  s = pres.addSlide({ masterName: "CONTENT", sectionTitle: "Cierre" });
  s.addText("De Drivin a EBIM sin cortar la operación", { placeholder: "title" });
  const steps = [
    ["Semana 1", "Importación inteligente de clientes, flota y conductores desde la exportación de Drivin; ubicación de direcciones"],
    ["Semanas 2-4", "Convivencia: EBIM gobierna pedidos, ejecución, documentos y finanzas mientras Drivin sigue ruteando"],
    ["Mes 2", "Optimización y mapa en vivo en EBIM; GPS y avisos al cliente encendidos; salida a producción"],
    ["Después", "App Android del conductor, conectores de e-commerce y medición de «Valor generado» mes a mes"],
  ];
  steps.forEach(([h, d], i) => {
    const x = 0.6 + i * 3.08;
    s.addShape(pres.shapes.OVAL, { x: x + 0.05, y: 1.75, w: 0.55, h: 0.55, fill: { color: HEX.accent1 }, line: { color: HEX.accent1, width: 0 } });
    s.addText(String(i + 1), { x: x + 0.05, y: 1.75, w: 0.55, h: 0.55, fontSize: 18, bold: true, color: C.background1, align: "center", valign: "middle", margin: 0, isTextBox: true });
    if (i < steps.length - 1) s.addShape(pres.shapes.LINE, { x: x + 0.7, y: 2.02, w: 2.3, h: 0, line: { color: "B9CCC4", width: 1.5, dashType: "dash" } });
    s.addText(h, { x, y: 2.55, w: 2.85, h: 0.5, fontSize: 20, bold: true, color: C.text2, margin: 0, isTextBox: true });
    s.addText(d, { x, y: 3.1, w: 2.85, h: 2.6, fontSize: 15, color: C.text1, valign: "top", margin: 0, isTextBox: true });
  });

  // 15. Cierre
  s = pres.addSlide({ masterName: "TITLE_DARK", sectionTitle: "Cierre" });
  s.addText("Próximo paso: una semana piloto con sus datos", { placeholder: "title" });
  s.addText("Traemos su exportación de Drivin, medimos km y conciliación con sus pedidos reales y le presentamos el «Valor generado»",
    { placeholder: "body" });
  circleIcon(s, I.trend, 0.8, 0.8, HEX.accent1, 0.9);

  await pres.writeFile({ fileName: OUT });
  await applyTheme(OUT, THEME);
  console.log("written", OUT);
})().catch((e) => { console.error(e); process.exit(1); });
