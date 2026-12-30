// Tablas interactivas de la tablet (MCP crear_tabla). Aquí se montan las celdas, con su cabecera; la app decide
// los anchos y las pinta. fijas = columnas de datos a la izquierda, que no se rellenan tocando.

export const MAX_VARIABLES = 4;
const ESPERA = "–";
const ES = "E/S";
// Los mismos que COLORES_PROCESOS en la app
const COLORES = ["#3b6fe0", "#e0663b", "#2e9e6b", "#d6457f", "#7c5cd6", "#1594a8", "#c98a12", "#6b7280"];

const cuadrar = (filas, columnas) => filas.map(f => Array.from({ length: columnas }, (_, i) => String(f[i] ?? "")));

function verdad({ variables, formulas, valores }) {
  const n = variables?.length ?? 0;
  if (n < 1 || n > MAX_VARIABLES) throw new Error(`Una tabla de la verdad necesita entre 1 y ${MAX_VARIABLES} variables`);
  const resultados = formulas?.length ? formulas : [""];
  const total = 2 ** n;
  if (valores && valores.length > resultados.length) throw new Error("Hay más columnas en valores que en formulas");
  for (const v of valores ?? []) {
    if (!/^[VF ]*$/.test(v) || (v && v.length !== total)) throw new Error(`Cada elemento de valores lleva ${total} letras V o F (o espacios), una por fila`);
  }
  const filas = Array.from({ length: total }, (_, i) => [
    ...variables.map((_, j) => ((i >> (n - 1 - j)) & 1 ? "F" : "V")),
    ...resultados.map((_, k) => (valores?.[k]?.[i] ?? "").trim()),
  ]);
  return { tipo: "VERDAD", celdas: [[...variables, ...resultados], ...filas], fijas: n, cabecera: true };
}

const fasesDe = p => (p.fases?.length ? p.fases : [p.rafaga]);

/** Hasta que acaban todos: es el mismo con cualquier algoritmo que no deje la CPU parada habiendo trabajo */
export function duracion(procesos) {
  return [...procesos].sort((a, b) => a.llegada - b.llegada).reduce((t, p) => Math.max(t, p.llegada) + fasesDe(p)[0], 0);
}

function planificacion({ procesos, instantes, primerInstante = 1, solucion }) {
  if (!procesos?.length) throw new Error("Falta la lista de procesos");
  if (new Set(procesos.map(p => p.nombre)).size !== procesos.length) throw new Error("Hay dos procesos con el mismo nombre");
  if (procesos.some(p => !p.fases?.length && !p.rafaga)) throw new Error("Cada proceso necesita rafaga o fases");
  const conEs = procesos.some(p => fasesDe(p).length > 1);
  if (conEs && !instantes && !solucion) throw new Error("Con E/S la duración depende del algoritmo: indica instantes (las columnas hasta que acaban todos)");
  const total = instantes ?? Math.max(duracion(procesos), ...(solucion ?? []).map(s => s.length));
  if (total > 100) throw new Error("Como mucho 100 unidades de tiempo");
  if (solucion && (solucion.length !== procesos.length || solucion.some(s => !/^[XE\- ]*$/.test(s) || s.length > total))) {
    throw new Error(`solucion lleva una cadena por proceso, de como mucho ${total} caracteres: X (ejecuta), - (espera), E (entrada/salida) o espacio (vacía)`);
  }
  const prioridad = procesos.some(p => p.prioridad !== undefined);
  const datos = ["Proc.", "Lleg.", conEs ? "CPU-E/S" : "Ráf.", ...(prioridad ? ["Prior."] : [])];
  const tiempos = Array.from({ length: total }, (_, i) => i);
  const filas = procesos.map((p, f) => [
    p.nombre, String(p.llegada), fasesDe(p).join("-"), ...(prioridad ? [String(p.prioridad ?? "")] : []),
    ...tiempos.map(t => ({ X: p.nombre, "-": ESPERA, E: ES })[solucion?.[f]?.[t]] ?? ""),
  ]);
  return { tipo: "PROCESOS", celdas: [[...datos, ...tiempos.map(t => String(t + primerInstante))], ...filas], fijas: datos.length, cabecera: true, colores: procesos.map(p => p.color ?? null) };
}

function libre({ cabecera, filas, numFilas, numColumnas }) {
  const contenido = [...(cabecera ? [cabecera] : []), ...(filas ?? [])];
  const columnas = Math.max(numColumnas ?? 0, ...contenido.map(f => f.length));
  const total = Math.max((numFilas ?? 0) + (cabecera ? 1 : 0), contenido.length);
  if (!columnas || !total) throw new Error("Indica filas, o numFilas y numColumnas para una tabla en blanco");
  if (columnas > 100 || total > 101) throw new Error("Como mucho 100 filas y 100 columnas");
  return { tipo: "LIBRE", celdas: cuadrar([...contenido, ...Array(total - contenido.length).fill([])], columnas), fijas: 0, cabecera: Boolean(cabecera) };
}

const tipos = { verdad, procesos: planificacion, libre };
export const TIPOS = Object.keys(tipos);
export const crear = ({ tipo, ...datos }) => tipos[tipo](datos);

export const comoTexto = tabla => tabla.celdas.map(f => `| ${f.map(c => c || " ").join(" | ")} |`).join("\n");

// --- Tablas dentro de los apuntes maquetados (crear_apuntes) ---
// En el HTML van como <div class="tabla-interactiva"><script type="application/json">{…}</script></div>. Aquí se
// cambian por su dibujo, dentro de un enlace: Chromium guarda en el PDF la página y el rectángulo de cada enlace,
// y así se sabe dónde ha caído el hueco sobre el que la tablet pone la tabla de verdad.

const ENLACE = "https://tabla.invalid/";
export const numeroEnlace = uri => (uri?.startsWith(ENLACE) ? Number(uri.slice(ENLACE.length)) : null);

const escapar = t => String(t).replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);
const largo = (texto, tamano) => texto.length * tamano * 0.56;

function anchosDe({ tipo, celdas, fijas, altoFila: h }) {
  return celdas[0].map((_, c) => {
    if (tipo === "PROCESOS" && c >= fijas) return h;
    const medido = Math.max(...celdas.map(f => largo(f[c], h * 0.5))) + h * 0.6;
    const minimo = { PROCESOS: 1.44, VERDAD: c < fijas ? 1.4 : 2.6, LIBRE: 2.6 }[tipo] * h;
    return Math.round(Math.max(minimo, medido));
  });
}

/** Cómo la pinta la tablet (Renderizador.dibujarTabla), para las vistas previas */
function dibujo({ tipo, celdas, fijas, cabecera, anchos, altoFila: h, colores }) {
  const ancho = anchos.reduce((a, b) => a + b, 0);
  const alto = celdas.length * h;
  const xs = anchos.reduce((v, a) => [...v, v.at(-1) + a], [0]);
  const tinta = "#1d1d1f";
  const r = cabecera ? h * 0.28 : 0;
  const linea = (x1, y1, x2, y2, opacidad) => `<path d="M${x1} ${y1}L${x2} ${y2}" stroke="${tinta}" stroke-opacity="${opacidad}" stroke-width="2"/>`;
  const suave = cabecera ? 0.22 : 1;
  const partes = [`<rect width="${ancho}" height="${alto}" rx="${r}" fill="${cabecera ? "#fff" : "none"}"/>`];
  if (cabecera) partes.push(`<path d="M0 ${h}V${r}Q0 0 ${r} 0H${ancho - r}Q${ancho} 0 ${ancho} ${r}V${h}Z" fill="${tinta}" fill-opacity=".08"/>`);
  for (let f = 1; f < celdas.length; f++) partes.push(linea(0, f * h, ancho, f * h, suave));
  for (let c = 1; c < anchos.length; c++) partes.push(linea(xs[c], 0, xs[c], alto, fijas && c === fijas ? 0.56 : suave));
  partes.push(`<rect width="${ancho}" height="${alto}" rx="${r}" fill="none" stroke="${tinta}" stroke-opacity="${suave}" stroke-width="2"/>`);
  celdas.forEach((fila, f) => fila.forEach((valor, c) => {
    if (!valor) return;
    const rellenable = tipo !== "LIBRE" && f > 0 && c >= fijas;
    let color = rellenable ? "#2f4fd0" : tinta;
    let negrita = cabecera && f === 0;
    if (tipo === "PROCESOS" && f > 0 && (rellenable || c === 0)) {
      const propio = colores?.[f - 1] ?? COLORES[(f - 1) % COLORES.length];
      const lleno = c === 0 || (valor !== ESPERA && valor !== ES);
      const m = h * 0.09;
      partes.push(`<rect x="${xs[c] + m}" y="${f * h + m}" width="${anchos[c] - 2 * m}" height="${h - 2 * m}" rx="${h * 0.22}" fill="${propio}" ` +
        `fill-opacity="${lleno ? 1 : valor === ESPERA ? 0.18 : 0.06}"${valor === ES ? ` stroke="${propio}" stroke-width="${h * 0.05}"` : ""}/>`);
      color = lleno ? "#fff" : propio;
      negrita = true;
    }
    const tamano = h * 0.5 * Math.min(1, (anchos[c] - h * 0.3) / largo(valor, h * 0.5));
    partes.push(`<text x="${xs[c] + anchos[c] / 2}" y="${f * h + h / 2 + tamano * 0.35}" text-anchor="middle" font-size="${tamano}" font-weight="${negrita ? 700 : 400}" fill="${color}">${escapar(valor)}</text>`);
  }));
  return { ancho, svg: `<svg viewBox="-1 -1 ${ancho + 2} ${alto + 2}" style="display:block;width:100%;overflow:visible;font-family:Roboto,'Noto Sans','DejaVu Sans',sans-serif">${partes.join("")}</svg>` };
}

const HUECO = /<div\b[^>]*\bclass=["'][^"']*\btabla-interactiva\b[^"']*["'][^>]*>\s*<script\b[^>]*>([\s\S]*?)<\/script>\s*<\/div>/g;

/** Cambia cada tabla del HTML por su dibujo y devuelve las tablas, en el orden de sus enlaces */
export function incrustar(html, unidadesPorPx) {
  const tablas = [];
  const avisos = [];
  const resultado = html.replace(HUECO, (_, datos) => {
    try {
      const { altoFila = 56, ...entrada } = JSON.parse(datos);
      if (!tipos[entrada.tipo]) throw new Error(`tipo debe ser ${TIPOS.join(", ")}`);
      const tabla = { ...crear(entrada), altoFila };
      tabla.anchos = anchosDe(tabla);
      const { ancho, svg } = dibujo(tabla);
      tablas.push(tabla);
      return `<a class="tabla-puesta" href="${ENLACE}${tablas.length - 1}" style="display:block;break-inside:avoid;margin:.6em auto 2em;width:${ancho / unidadesPorPx}px;max-width:100%">${svg}</a>`;
    } catch (e) {
      avisos.push(`Tabla interactiva: ${e.message}`);
      return `<p style="color:#c00;border:2px solid #c00;padding:.5em">Tabla interactiva: ${escapar(e.message)}</p>`;
    }
  });
  if (/class=["'][^"']*\btabla-interactiva\b/.test(resultado)) avisos.push('Hay un tabla-interactiva mal escrito: es <div class="tabla-interactiva"><script type="application/json">{…}</script></div>');
  return { html: resultado, tablas, avisos };
}
