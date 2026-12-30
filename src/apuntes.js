import crypto from "node:crypto";
import { PDFDocument } from "pdf-lib";
import puppeteer from "puppeteer-core";
import { incrustar, numeroEnlace } from "./tablas.js";

// Apuntes maquetados por Claude: HTML + el kit de public/apuntes, impreso a PDF con Chromium.
// La tablet usa ese PDF como fondo de las páginas de una nota, para poder escribir encima.

const PUERTO = Number(process.env.PORT ?? 3000);
const BASE = process.env.BASE_PATH ?? "/notas";
const ORIGEN = `http://127.0.0.1:${PUERTO}${BASE}/`;

export const TEMAS = ["pastel", "cuaderno", "academico", "moderno", "bullet", "pizarra"];
export const PAPELES = ["blanco", "cuadricula", "puntos", "rayas", "cuaderno", "crema", "kraft"];
export const TAMANOS = { A4: [210, 297], "A4-horizontal": [297, 210], A5: [148, 210], carta: [215.9, 279.4] };

const PAPEL_DE_TEMA = { pastel: "puntos", cuaderno: "cuaderno", academico: "blanco", moderno: "blanco", bullet: "puntos", pizarra: "blanco" };
const MERMAID_DE_TEMA = { cuaderno: "handDrawn", bullet: "handDrawn", pizarra: "handDrawn" };

// Solo se descargan las que de verdad se usan en la página, así que da igual que la lista sea larga
const FUENTES = [
  "Caveat:wght@400..700", "Patrick+Hand", "Kalam:wght@300;400;700", "Gochi+Hand", "Architects+Daughter", "Permanent+Marker",
  "Amatic+SC:wght@400;700", "Shadows+Into+Light", "Indie+Flower", "Nunito:ital,wght@0,300..900;1,300..900",
  "Inter:ital,opsz,wght@0,14..32,300..800;1,14..32,400", "Poppins:ital,wght@0,300;0,400;0,500;0,600;0,700;0,800;1,400",
  "Quicksand:wght@300..700", "Lexend:wght@300..700", "Space+Grotesk:wght@300..700", "Fredoka:wght@300..700",
  "Merriweather:ital,wght@0,300;0,400;0,700;1,400", "Source+Serif+4:ital,opsz,wght@0,8..60,300..800;1,8..60,400",
  "Playfair+Display:ital,wght@0,400..900;1,400..900", "Lora:ital,wght@0,400..700;1,400..700", "DM+Serif+Display",
  "JetBrains+Mono:wght@400..700", "Comfortaa:wght@300..700", "Baloo+2:wght@400..800", "Bebas+Neue", "Pacifico",
  "Dancing+Script:wght@400..700", "Montserrat:ital,wght@0,300..900;1,400", "Roboto+Slab:wght@300..800", "Cormorant+Garamond:ital,wght@0,400..700;1,400",
];

const escapar = t => String(t).replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);

function documento({ html, css, tema, papel, tamano, margen, fuentes, titulo, mermaid }) {
  const [ancho, alto] = TAMANOS[tamano];
  const familias = [...FUENTES, ...fuentes.map(f => encodeURIComponent(f.trim()).replace(/%20/g, "+"))].map(f => `family=${f}`).join("&");
  const usa = clave => html.includes(clave);
  const scripts = [
    "recursos/katex/katex.min.js",
    "recursos/katex/contrib/auto-render.min.js",
    "recursos/katex/contrib/mhchem.min.js",
    "recursos/rough-notation/rough-notation.iife.js",
    usa("a-mano") && "recursos/roughjs/rough.js",
    usa("mermaid") && "recursos/mermaid/mermaid.min.js",
    usa("grafica") && "recursos/chartjs/chart.umd.min.js",
    usa("funcion") && "recursos/function-plot/function-plot.js",
  ].filter(Boolean);
  return `<!doctype html>
<html lang="es" class="tema-${tema} papel-${papel}"${mermaid ? ` data-mermaid="${mermaid}"` : ""}>
<head>
<meta charset="utf-8">
<base href="${BASE}/">
<title>${escapar(titulo)}</title>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?${familias}&display=block">
<link rel="stylesheet" href="recursos/katex/katex.min.css">
<link rel="stylesheet" href="apuntes/kit.css">
<style>@page { size: ${ancho}mm ${alto}mm; margin: ${margen}mm ${margen}mm ${margen + 4}mm; }</style>
<style>${css}</style>
</head>
<body>
${html}
${scripts.map(s => `<script src="${s}"></script>`).join("\n")}
<script src="apuntes/kit.js"></script>
</body>
</html>`;
}

// Chromium carga el documento desde este mismo servidor (con setContent quedaba en about:blank y CORS
// bloqueaba las fuentes de KaTeX): así es del mismo origen que el kit y las librerías
const enCurso = new Map();
export const documentoEnCurso = id => enCurso.get(id);

let navegador;

async function obtenerNavegador() {
  const actual = await navegador;
  if (actual?.connected) return actual;
  navegador = puppeteer.launch({
    executablePath: process.env.CHROMIUM ?? "/usr/bin/chromium-browser",
    headless: true,
    args: ["--no-sandbox", "--disable-dev-shm-usage", "--disable-gpu", "--font-render-hinting=none", "--hide-scrollbars"],
  });
  return navegador;
}

/** Normaliza las opciones de maquetación que llegan por MCP */
export function opciones(entrada) {
  const tema = TEMAS.includes(entrada.tema) ? entrada.tema : "pastel";
  return {
    html: entrada.html ?? "",
    css: entrada.css ?? "",
    tema,
    papel: PAPELES.includes(entrada.papel) ? entrada.papel : PAPEL_DE_TEMA[tema],
    tamano: TAMANOS[entrada.tamano] ? entrada.tamano : "A4",
    margen: Math.min(40, Math.max(0, entrada.margen ?? 15)),
    fuentes: entrada.fuentes ?? [],
    titulo: entrada.titulo ?? "Apuntes",
    pie: entrada.pie ?? true,
    mermaid: entrada.diagramasAMano === false ? null : entrada.diagramasAMano ? "handDrawn" : MERMAID_DE_TEMA[tema] ?? null,
  };
}

/** Devuelve el PDF, la lista de avisos (diagramas o fórmulas que no compilan, imágenes que no cargan…) y las tablas
 * interactivas con su página y su sitio. Con dibujarTablas salen pintadas en el PDF; si no, se deja su hueco */
export async function renderizarPdf(o, { dibujarTablas = false } = {}) {
  const incrustado = incrustar(o.html, UNIDADES_POR_PX);
  o = { ...o, html: incrustado.html };
  const [ancho] = TAMANOS[o.tamano];
  const contexto = await (await obtenerNavegador()).createBrowserContext();
  const avisos = [];
  const id = crypto.randomUUID();
  enCurso.set(id, documento(o));
  try {
    const pagina = await contexto.newPage();
    pagina.on("pageerror", e => avisos.push(`Error de JavaScript: ${e.message}`));
    pagina.on("requestfailed", r => {
      if (!r.url().includes("fonts.gstatic.com")) avisos.push(`No se pudo cargar ${r.url().slice(0, 160)} (${r.failure()?.errorText})`);
    });
    await pagina.emulateMediaType("print");
    // Mismo ancho que la caja de texto impresa: así lo que se coloca con JavaScript (anotaciones a mano,
    // gráficas) queda en el mismo sitio al paginar
    await pagina.setViewport({ width: Math.round(((ancho - 2 * o.margen) * 96) / 25.4), height: 1100, deviceScaleFactor: 2 });
    await pagina.goto(`${ORIGEN}apuntes/documento/${id}`, { waitUntil: "networkidle0", timeout: 60000 });
    await pagina.waitForFunction(() => document.documentElement.dataset.listo === "1", { timeout: 60000 });
    avisos.push(...(await pagina.evaluate(() => window.__errores ?? [])));
    const pie = `<div style="width:100%;font-family:sans-serif;font-size:7.5px;color:#9aa0aa;padding:0 ${o.margen}mm;display:flex;justify-content:space-between">` +
      `<span>${escapar(o.titulo)}</span><span><span class="pageNumber"></span> / <span class="totalPages"></span></span></div>`;
    // El fondo del html solo se imprime dentro de los márgenes: el contenido sale sin fondo y luego se
    // estampa encima de una hoja de papel impresa sin márgenes
    await pagina.evaluate(() => document.documentElement.classList.add("solo-contenido"));
    if (!dibujarTablas) await pagina.addStyleTag({ content: OCULTAR_TABLAS });
    const contenido = await pagina.pdf({
      preferCSSPageSize: true,
      printBackground: true,
      displayHeaderFooter: o.pie,
      headerTemplate: "<span></span>",
      footerTemplate: pie,
      timeout: 120000,
    });
    await pagina.evaluate(() => document.documentElement.classList.replace("solo-contenido", "solo-papel"));
    await pagina.addStyleTag({ content: "@page { margin: 0 !important; }" });
    const papel = await pagina.pdf({ preferCSSPageSize: true, printBackground: true, pageRanges: "1" });
    const tablas = incrustado.tablas.length ? await situarTablas(contenido, incrustado.tablas) : [];
    if (tablas.length < incrustado.tablas.length) avisos.push("Alguna tabla interactiva no ha quedado en ninguna página");
    return { pdf: await sobrePapel(contenido, papel), avisos: [...incrustado.avisos, ...avisos], tablas };
  } finally {
    enCurso.delete(id);
    await contexto.close().catch(() => {});
  }
}

const OCULTAR_TABLAS = ".tabla-puesta svg { visibility: hidden !important; }";
const UNIDADES_POR_PT = 1240 / 595.28;

/** En qué página y dónde ha quedado cada tabla, en unidades de la tablet, por los enlaces del PDF */
async function situarTablas(pdf, tablas) {
  const mupdf = await import("mupdf");
  const doc = mupdf.Document.openDocument(pdf, "application/pdf");
  const puestas = [];
  for (let i = 0; i < doc.countPages(); i++) {
    for (const enlace of doc.loadPage(i).getLinks()) {
      const n = numeroEnlace(enlace.getURI());
      if (n === null || puestas.some(p => p.tabla === tablas[n])) continue;
      const [x0, y0, x1] = enlace.getBounds().map(v => v * UNIDADES_POR_PT);
      puestas.push({ pagina: i + 1, x: x0, y: y0, ancho: x1 - x0, tabla: tablas[n] });
    }
  }
  return puestas;
}

// Texto con fórmulas entre $...$, $$...$$, \(...\) o \[...\] (lo que Claude escribe en una nota por MCP)
export const tieneLatex = texto => /\$[^$]+\$|\\\(|\\\[/.test(texto);

function documentoTexto({ texto, tamano, ancho, color }) {
  return `<!doctype html>
<html lang="es">
<head>
<meta charset="utf-8">
<base href="${BASE}/">
<link rel="stylesheet" href="recursos/katex/katex.min.css">
<style>
html, body { margin: 0; background: transparent; }
#texto { display: inline-block; max-width: ${ancho}px; font: ${tamano}px/1.35 "Noto Sans", "DejaVu Sans", sans-serif; color: ${color}; white-space: pre-wrap; overflow-wrap: break-word; }
.katex-display { margin: 0.3em 0; }
</style>
</head>
<body><div id="texto">${escapar(texto)}</div>
<script src="recursos/katex/katex.min.js"></script>
<script src="recursos/katex/contrib/auto-render.min.js"></script>
<script src="recursos/katex/contrib/mhchem.min.js"></script>
<script>
window.__errores = [];
renderMathInElement(document.getElementById("texto"), {
  delimiters: [
    { left: "$$", right: "$$", display: true },
    { left: "\\\\[", right: "\\\\]", display: true },
    { left: "$", right: "$", display: false },
    { left: "\\\\(", right: "\\\\)", display: false },
  ],
  throwOnError: false,
  errorCallback: (msg, e) => window.__errores.push(\`KaTeX: \${msg} \${e?.message ?? ""}\`),
  strict: "ignore",
});
document.fonts.ready.then(() => (document.documentElement.dataset.listo = "1"));
</script>
</body>
</html>`;
}

/** Pinta el texto con sus fórmulas como PNG transparente; ancho y alto vienen en unidades de la página */
export async function textoAPng({ texto, tamano, ancho, color }) {
  const ESCALA = 2;
  const contexto = await (await obtenerNavegador()).createBrowserContext();
  const id = crypto.randomUUID();
  // Las fórmulas aparte ya son un bloque: el salto de línea pegado a ellas dejaría una línea en blanco
  const sinSaltos = texto.replace(/\n?(\$\$[\s\S]+?\$\$|\\\[[\s\S]+?\\\])\n?/g, "$1");
  enCurso.set(id, documentoTexto({ texto: sinSaltos, tamano, ancho, color }));
  try {
    const pagina = await contexto.newPage();
    await pagina.setViewport({ width: Math.ceil(ancho) + 20, height: 600, deviceScaleFactor: ESCALA });
    await pagina.goto(`${ORIGEN}apuntes/documento/${id}`, { waitUntil: "networkidle0", timeout: 30000 });
    await pagina.waitForFunction(() => document.documentElement.dataset.listo === "1", { timeout: 30000 });
    const avisos = await pagina.evaluate(() => window.__errores);
    const caja = await pagina.$("#texto");
    const { width, height } = await caja.boundingBox();
    const png = Buffer.from(await caja.screenshot({ omitBackground: true }));
    return { png, ancho: width, alto: height, avisos };
  } finally {
    enCurso.delete(id);
    await contexto.close().catch(() => {});
  }
}

// Una hoja A4 de la tablet mide 1240 unidades de ancho: con esta proporción los apuntes pegados en una
// pizarra salen con el mismo tamaño de letra que en una nota de apuntes
const UNIDADES_POR_PX = 1240 / ((210 * 96) / 25.4);

/** Maqueta el HTML del kit como un único PNG transparente (sin papel, sin pie ni saltos de página), para
 * pegarlo en una pizarra infinita. ancho y alto vienen en unidades de la página */
export async function apuntesAPng(o, anchoUnidades, { dibujarTablas = false } = {}) {
  const incrustado = incrustar(o.html, UNIDADES_POR_PX);
  o = { ...o, html: incrustado.html };
  const ESCALA = 2.5;
  const anchoPx = Math.round(anchoUnidades ? anchoUnidades / UNIDADES_POR_PX : ((TAMANOS[o.tamano][0] - 2 * o.margen) * 96) / 25.4);
  const contexto = await (await obtenerNavegador()).createBrowserContext();
  const avisos = [];
  const id = crypto.randomUUID();
  enCurso.set(id, documento(o));
  try {
    const pagina = await contexto.newPage();
    pagina.on("pageerror", e => avisos.push(`Error de JavaScript: ${e.message}`));
    pagina.on("requestfailed", r => {
      if (!r.url().includes("fonts.gstatic.com")) avisos.push(`No se pudo cargar ${r.url().slice(0, 160)} (${r.failure()?.errorText})`);
    });
    await pagina.emulateMediaType("print");
    await pagina.setViewport({ width: anchoPx, height: 1100, deviceScaleFactor: ESCALA });
    await pagina.goto(`${ORIGEN}apuntes/documento/${id}`, { waitUntil: "networkidle0", timeout: 60000 });
    await pagina.waitForFunction(() => document.documentElement.dataset.listo === "1", { timeout: 60000 });
    avisos.push(...(await pagina.evaluate(() => window.__errores ?? [])));
    await pagina.evaluate(() => document.documentElement.classList.add("solo-contenido"));
    await pagina.addStyleTag({ content: "html, body { margin: 0 !important; padding: 0 !important; } body { display: flow-root; }" });
    const { width, height } = await pagina.evaluate(() => {
      const r = document.body.getBoundingClientRect();
      return { width: Math.ceil(Math.max(r.width, document.body.scrollWidth)), height: Math.ceil(Math.max(r.height, document.body.scrollHeight)) };
    });
    if (!dibujarTablas) await pagina.addStyleTag({ content: OCULTAR_TABLAS });
    const cajas = await pagina.$$eval(".tabla-puesta", els => els.map(el => el.getBoundingClientRect()).map(r => [r.x + scrollX, r.y + scrollY, r.width]));
    const tablas = cajas.map((c, i) => ({ x: c[0] * UNIDADES_POR_PX, y: c[1] * UNIDADES_POR_PX, ancho: c[2] * UNIDADES_POR_PX, tabla: incrustado.tablas[i] }));
    const png = Buffer.from(await pagina.screenshot({ clip: { x: 0, y: 0, width, height }, omitBackground: true, captureBeyondViewport: true }));
    return { png, ancho: width * UNIDADES_POR_PX, alto: height * UNIDADES_POR_PX, avisos: [...incrustado.avisos, ...avisos], tablas };
  } finally {
    enCurso.delete(id);
    await contexto.close().catch(() => {});
  }
}

async function sobrePapel(contenido, papel) {
  const salida = await PDFDocument.create();
  const [hoja] = await salida.embedPdf(papel, [0]);
  const original = await PDFDocument.load(contenido);
  const paginas = await salida.embedPdf(original, original.getPageIndices());
  for (const pagina of paginas) {
    const nueva = salida.addPage([pagina.width, pagina.height]);
    nueva.drawPage(hoja, { x: 0, y: 0, width: pagina.width, height: pagina.height });
    nueva.drawPage(pagina);
  }
  return Buffer.from(await salida.save());
}

/** Páginas del PDF como PNG, para que Claude vea cómo han quedado */
export async function pdfAPng(pdf, { desde = 1, maximo = 4, escala = 1.4 } = {}) {
  const mupdf = await import("mupdf");
  const doc = mupdf.Document.openDocument(pdf, "application/pdf");
  const total = doc.countPages();
  const imagenes = [];
  for (let i = desde - 1; i < Math.min(total, desde - 1 + maximo); i++) {
    const pixeles = doc.loadPage(i).toPixmap(mupdf.Matrix.scale(escala, escala), mupdf.ColorSpace.DeviceRGB, false, true);
    imagenes.push({ numero: i + 1, png: Buffer.from(pixeles.asPNG()) });
  }
  return { total, imagenes };
}
