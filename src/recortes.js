import crypto from "node:crypto";
import fs from "node:fs/promises";
import path from "node:path";
import { Resvg } from "@resvg/resvg-js";
import * as drive from "./drive.js";

// PDF subidos por Claude (hojas de problemas, apuntes de clase…) y figuras recortadas de ellos, para
// meterlas en los apuntes con <img src="img:xxxx">. Son comunes a todos los usuarios y se reutilizan.

const DIR = path.join(process.env.DATOS ?? "./datos", "recortes");
const DIR_PDFS = path.join(DIR, "pdfs");
const DIR_IMAGENES = path.join(DIR, "imagenes");
const INDICE = path.join(DIR, "indice.json");
const MAX_BYTES = 100 * 1024 * 1024;
const MM_POR_PT = 25.4 / 72;

let mupdf;
const cargarMupdf = async () => (mupdf ??= await import("mupdf"));

const limpiarId = (id, prefijo) => String(id ?? "").trim().replace(new RegExp(`^${prefijo}:`), "").toLowerCase().replace(/[^0-9a-f]/g, "");

async function leerIndice() {
  try {
    return JSON.parse(await fs.readFile(INDICE, "utf8"));
  } catch {
    return { pdfs: {}, imagenes: {} };
  }
}

// Las llamadas MCP pueden llegar a la vez: el índice se escribe de una en una
let cola = Promise.resolve();
function modificarIndice(fn) {
  const tarea = cola.then(async () => {
    const indice = await leerIndice();
    const resultado = await fn(indice);
    await fs.mkdir(DIR, { recursive: true });
    await fs.writeFile(INDICE, JSON.stringify(indice));
    return resultado;
  });
  cola = tarea.catch(() => {});
  return tarea;
}

const error = (mensaje, status = 400) => Object.assign(new Error(mensaje), { status });

/** Enlaces de compartir de Dropbox y Google Drive → descarga directa */
export function urlDescarga(url) {
  const u = new URL(url);
  if (/(^|\.)dropbox\.com$/.test(u.hostname) && !u.hostname.startsWith("dl.")) {
    u.searchParams.delete("raw");
    u.searchParams.set("dl", "1");
    return u.toString();
  }
  if (u.hostname === "drive.google.com" || u.hostname === "docs.google.com") {
    const id = u.pathname.match(/\/d\/([\w-]+)/)?.[1] ?? u.searchParams.get("id");
    if (id) return `https://drive.google.com/uc?export=download&confirm=t&id=${id}`;
  }
  return u.toString();
}

async function descargar(url) {
  const directa = urlDescarga(url);
  const r = await fetch(directa, { redirect: "follow", signal: AbortSignal.timeout(60000), headers: { "user-agent": "notas-servidor" } });
  if (!r.ok) throw error(`La descarga falló (HTTP ${r.status}) desde ${directa.slice(0, 120)}`);
  if (Number(r.headers.get("content-length") ?? 0) > MAX_BYTES) throw error("El PDF pasa de 100 MB");
  return Buffer.from(await r.arrayBuffer());
}

/** Guarda un PDF (desde una URL o en base64). Si ya estaba subido, devuelve el mismo pdfId */
export async function subirPdf({ url, base64, datos, nombre, driveId }) {
  let pdf = datos;
  let nombreOrigen = "";
  // Los enlaces de Drive se leen con la cuenta conectada (archivos privados); si no hay cuenta, como enlace público
  const deDrive = driveId ?? (url && drive.idDe(url) && /(^|\.)google\.com$/.test(new URL(url).hostname) && (await drive.estado()).conectado ? url : null);
  if (!pdf && deDrive) ({ datos: pdf, nombre: nombreOrigen } = await drive.descargarPdf(deDrive));
  if (!pdf && url) pdf = await descargar(url);
  if (!pdf && base64) pdf = Buffer.from(base64.replace(/^data:[^,]*,/, ""), "base64");
  if (!pdf?.length) throw error("Falta el PDF: da una url o el contenido en base64");
  if (pdf.length > MAX_BYTES) throw error("El PDF pasa de 100 MB");
  if (!pdf.subarray(0, 1024).toString("latin1").includes("%PDF")) {
    const inicio = pdf.subarray(0, 200).toString("utf8").replace(/\s+/g, " ");
    throw error(
      `Lo descargado no es un PDF (empieza por: ${inicio.slice(0, 120)}…). Si es un enlace de Drive, conecta el Drive ` +
        "(conectar_drive) o usa driveId; si no, un enlace de descarga temporal de Dropbox o una referencia de archivo."
    );
  }
  const m = await cargarMupdf();
  const doc = m.Document.openDocument(pdf, "application/pdf");
  const paginas = doc.countPages();
  const [x0, y0, x1, y1] = doc.loadPage(0).getBounds();
  const hash = crypto.createHash("sha256").update(pdf).digest("hex").slice(0, 10);
  const nombreFinal = (nombre || nombreOrigen || (url ? decodeURIComponent(new URL(url).pathname.split("/").pop() || "") : "") || "documento.pdf").slice(0, 200);
  await fs.mkdir(DIR_PDFS, { recursive: true });
  await fs.writeFile(path.join(DIR_PDFS, `${hash}.pdf`), pdf);
  return modificarIndice(indice => {
    const previo = indice.pdfs[hash];
    indice.pdfs[hash] = {
      pdfId: `pdf:${hash}`, nombre: previo?.nombre ?? nombreFinal, paginas, bytes: pdf.length,
      anchoMm: Math.round((x1 - x0) * MM_POR_PT), altoMm: Math.round((y1 - y0) * MM_POR_PT), ts: previo?.ts ?? Date.now(),
    };
    return { ...indice.pdfs[hash], yaExistia: Boolean(previo) };
  });
}

async function abrirPagina(pdfId, numero) {
  const hash = limpiarId(pdfId, "pdf");
  const meta = (await leerIndice()).pdfs[hash];
  if (!meta) throw error(`No existe el PDF ${pdfId}. Súbelo con subir_pdf (o mira listar_recortes)`, 404);
  const m = await cargarMupdf();
  const doc = m.Document.openDocument(await fs.readFile(path.join(DIR_PDFS, `${hash}.pdf`)), "application/pdf");
  const total = doc.countPages();
  if (numero !== undefined && (numero < 1 || numero > total)) throw error(`El PDF tiene ${total} página(s)`);
  return { m, doc, meta, total, pagina: numero ? doc.loadPage(numero - 1) : null };
}

/** Zona en % de la página (origen arriba a la izquierda) → rectángulo en puntos PDF */
function zonaAPuntos(pagina, [x0, y0, x1, y1]) {
  const [a, b, c, d] = pagina.getBounds();
  const [px0, px1] = [Math.min(x0, x1), Math.max(x0, x1)].map(v => a + ((c - a) * Math.min(100, Math.max(0, v))) / 100);
  const [py0, py1] = [Math.min(y0, y1), Math.max(y0, y1)].map(v => b + ((d - b) * Math.min(100, Math.max(0, v))) / 100);
  if (px1 - px0 < 1 || py1 - py0 < 1) throw error("La zona está vacía: x1 tiene que ser mayor que x0 e y1 mayor que y0");
  return [px0, py0, px1, py1];
}

function renderizar(m, pagina, r, escala, alfa) {
  const matriz = m.Matrix.concat(m.Matrix.translate(-r[0], -r[1]), m.Matrix.scale(escala, escala));
  const pixmap = new m.Pixmap(m.ColorSpace.DeviceRGB, [0, 0, Math.ceil((r[2] - r[0]) * escala), Math.ceil((r[3] - r[1]) * escala)], alfa);
  pixmap.clear(alfa ? undefined : 255);
  const dispositivo = new m.DrawDevice(matriz, pixmap);
  pagina.run(dispositivo, m.Matrix.identity);
  dispositivo.close();
  return Buffer.from(pixmap.asPNG());
}

const pasoBonito = rango => [0.5, 1, 2, 5, 10, 20].find(p => rango / p <= 14) ?? 25;

/** Página (o una zona ampliada) con una rejilla en % de la página encima, para decidir dónde recortar */
export async function verPagina(pdfId, numero, zona) {
  const { m, pagina, total, meta } = await abrirPagina(pdfId, numero);
  const z = zona ?? [0, 0, 100, 100];
  const r = zonaAPuntos(pagina, z);
  const [zx0, zy0, zx1, zy1] = [Math.min(z[0], z[2]), Math.min(z[1], z[3]), Math.max(z[0], z[2]), Math.max(z[1], z[3])].map(v => Math.min(100, Math.max(0, v)));
  const escala = 1500 / Math.max(r[2] - r[0], r[3] - r[1]);
  const png = renderizar(m, pagina, r, escala, false);
  const ancho = Math.ceil((r[2] - r[0]) * escala);
  const alto = Math.ceil((r[3] - r[1]) * escala);
  const paso = pasoBonito(Math.max(zx1 - zx0, zy1 - zy0));
  const lineas = [];
  const etiqueta = (x, y, texto, ancla) =>
    `<text x="${x}" y="${y}" text-anchor="${ancla}" font-family="DejaVu Sans, Arial, sans-serif" font-size="15" font-weight="bold" fill="#c62828" stroke="#fff" stroke-width="4" paint-order="stroke">${texto}</text>`;
  const fmt = v => String(Math.round(v * 10) / 10);
  for (let v = Math.ceil(zx0 / paso) * paso; v <= zx1 + 1e-9; v += paso) {
    const x = ((v - zx0) / (zx1 - zx0)) * ancho;
    const fuerte = Math.abs(v / (paso * 2) - Math.round(v / (paso * 2))) < 1e-6;
    lineas.push(`<line x1="${x}" y1="0" x2="${x}" y2="${alto}" stroke="${fuerte ? "#e53935" : "#ef9a9a"}" stroke-width="${fuerte ? 1.4 : 0.8}" stroke-opacity="0.75"/>`);
    if (fuerte) lineas.push(etiqueta(x + 3, 16, fmt(v), "start"), etiqueta(x + 3, alto - 6, fmt(v), "start"));
  }
  for (let v = Math.ceil(zy0 / paso) * paso; v <= zy1 + 1e-9; v += paso) {
    const y = ((v - zy0) / (zy1 - zy0)) * alto;
    const fuerte = Math.abs(v / (paso * 2) - Math.round(v / (paso * 2))) < 1e-6;
    lineas.push(`<line x1="0" y1="${y}" x2="${ancho}" y2="${y}" stroke="${fuerte ? "#1e88e5" : "#90caf9"}" stroke-width="${fuerte ? 1.4 : 0.8}" stroke-opacity="0.75"/>`);
    if (fuerte) lineas.push(etiqueta(4, y - 3, fmt(v), "start"), etiqueta(ancho - 4, y - 3, fmt(v), "end"));
  }
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="${ancho}" height="${alto}">` +
    `<image width="${ancho}" height="${alto}" xlink:href="data:image/png;base64,${png.toString("base64")}"/>${lineas.join("")}</svg>`;
  const conRejilla = new Resvg(svg, { font: { loadSystemFonts: true, defaultFontFamily: "DejaVu Sans" } }).render().asPng();
  return { png: Buffer.from(conRejilla), total, paso, meta };
}

/** Busca un texto en el PDF y devuelve en qué páginas y dónde (en %) aparece */
export async function buscar(pdfId, texto) {
  const { doc, total } = await abrirPagina(pdfId);
  const resultados = [];
  for (let i = 0; i < total && resultados.length < 60; i++) {
    const pagina = doc.loadPage(i);
    const [a, b, c, d] = pagina.getBounds();
    for (const quads of pagina.search(texto, "ignore-case")) {
      const xs = quads.flatMap(q => [q[0], q[2], q[4], q[6]]);
      const ys = quads.flatMap(q => [q[1], q[3], q[5], q[7]]);
      resultados.push({
        pagina: i + 1,
        x: Math.round(((Math.min(...xs) - a) / (c - a)) * 1000) / 10,
        y: Math.round(((Math.min(...ys) - b) / (d - b)) * 1000) / 10,
      });
    }
  }
  return resultados;
}

/** SVG con tamaño físico (pt), para que <img> salga a su tamaño real si no se le da ancho */
const svgConTamano = (svg, anchoPt, altoPt) =>
  svg.replace(/<svg\b([^>]*?)\swidth="[^"]*"\s+height="[^"]*"/, `<svg$1 width="${anchoPt.toFixed(2)}pt" height="${altoPt.toFixed(2)}pt"`);

const envolverPng = (png, anchoPt, altoPt) =>
  `<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="${anchoPt.toFixed(2)}pt" height="${altoPt.toFixed(2)}pt" viewBox="0 0 ${anchoPt.toFixed(2)} ${altoPt.toFixed(2)}">` +
  `<image width="100%" height="100%" preserveAspectRatio="none" xlink:href="data:image/png;base64,${png.toString("base64")}"/></svg>`;

/** Recorta una zona (en % de la página) como SVG vectorial si se puede, o como PNG */
export async function recortar({ pdfId, pagina: numero, x0, y0, x1, y1, dpi = 200, fondoTransparente = true, formato = "auto", nombre }) {
  const { m, pagina, meta } = await abrirPagina(pdfId, numero);
  const r = zonaAPuntos(pagina, [x0, y0, x1, y1]);
  const anchoPt = r[2] - r[0];
  const altoPt = r[3] - r[1];
  const escala = Math.min(600, Math.max(72, dpi)) / 72;
  const png = renderizar(m, pagina, r, escala, fondoTransparente);

  let svg = null;
  if (formato !== "png") {
    const buffer = new m.Buffer();
    const escritor = new m.DocumentWriter(buffer, "svg", "text=path");
    const dispositivo = escritor.beginPage([0, 0, anchoPt, altoPt]);
    pagina.run(dispositivo, m.Matrix.translate(-r[0], -r[1]));
    escritor.endPage();
    escritor.close();
    svg = svgConTamano(buffer.asString(), anchoPt, altoPt);
    if (!fondoTransparente) svg = svg.replace(/(<svg\b[^>]*>)/, '$1<rect width="100%" height="100%" fill="#fff"/>');
    // Un PDF escaneado da un SVG que solo envuelve la foto de la página entera: mejor el PNG recortado
    if (formato === "auto" && (svg.includes("<image") || svg.length > 3 * 1024 * 1024)) svg = null;
  }

  const hash = crypto.randomBytes(4).toString("hex");
  await fs.mkdir(DIR_IMAGENES, { recursive: true });
  await fs.writeFile(path.join(DIR_IMAGENES, `${hash}.png`), png);
  if (svg) await fs.writeFile(path.join(DIR_IMAGENES, `${hash}.svg`), svg);
  const datos = {
    imgId: `img:${hash}`, pdfId: meta.pdfId, pdf: meta.nombre, pagina: numero, zona: [x0, y0, x1, y1],
    formato: svg ? "svg" : "png", dpi: escala * 72, anchoMm: Math.round(anchoPt * MM_POR_PT * 10) / 10, altoMm: Math.round(altoPt * MM_POR_PT * 10) / 10,
    nombre: nombre ?? null, ts: Date.now(),
  };
  await modificarIndice(indice => (indice.imagenes[hash] = datos));
  return { ...datos, png };
}

export async function listar(pdfId) {
  const indice = await leerIndice();
  const filtro = pdfId ? `pdf:${limpiarId(pdfId, "pdf")}` : null;
  return {
    pdfs: Object.values(indice.pdfs).filter(p => !filtro || p.pdfId === filtro).sort((a, b) => b.ts - a.ts),
    imagenes: Object.values(indice.imagenes).filter(i => !filtro || i.pdfId === filtro).sort((a, b) => b.ts - a.ts),
  };
}

export async function leerImagen(imgId) {
  const hash = limpiarId(imgId, "img");
  const meta = (await leerIndice()).imagenes[hash];
  if (!meta) return null;
  const png = await fs.readFile(path.join(DIR_IMAGENES, `${hash}.png`));
  const svg = meta.formato === "svg" ? await fs.readFile(path.join(DIR_IMAGENES, `${hash}.svg`), "utf8") : null;
  return { meta, png, svg };
}

const placeholder = id =>
  `<svg xmlns="http://www.w3.org/2000/svg" width="220" height="60"><rect x="1" y="1" width="218" height="58" rx="6" fill="#ffebee" stroke="#d32f2f" stroke-dasharray="5 3"/>` +
  `<text x="110" y="36" text-anchor="middle" font-family="sans-serif" font-size="14" fill="#d32f2f">${id} no existe</text></svg>`;

const aDataUri = svg => `data:image/svg+xml;base64,${Buffer.from(svg).toString("base64")}`;

const PATRON_IMG = /(["'(\s=])img:([0-9a-f]{4,16})\b/gi;

/** Cambia cada img:xxxx del HTML/CSS de unos apuntes por la imagen real; los que no existen salen como un recuadro rojo y un aviso */
export async function sustituirImagenes(o) {
  const ids = new Set([...`${o.html}\n${o.css}`.matchAll(PATRON_IMG)].map(c => c[2].toLowerCase()));
  if (!ids.size) return { opciones: o, avisos: [] };
  const uris = new Map();
  const avisos = [];
  for (const id of ids) {
    const imagen = await leerImagen(id).catch(() => null);
    if (!imagen) avisos.push(`La imagen img:${id} no existe (mira listar_recortes o recórtala con recortar_pdf)`);
    const { meta, png, svg } = imagen ?? {};
    uris.set(id, aDataUri(imagen ? svg ?? envolverPng(png, (meta.anchoMm / MM_POR_PT), (meta.altoMm / MM_POR_PT)) : placeholder(`img:${id}`)));
  }
  const cambiar = texto => texto.replace(PATRON_IMG, (_, antes, id) => `${antes}${uris.get(id.toLowerCase())}`);
  return { opciones: { ...o, html: cambiar(o.html), css: cambiar(o.css) }, avisos };
}

