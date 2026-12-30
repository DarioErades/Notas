// Tablas interactivas de la tablet (MCP crear_tabla). Aquí se montan las celdas, con su cabecera; la app decide
// los anchos y las pinta. fijas = columnas de datos a la izquierda, que no se rellenan tocando.

export const MAX_VARIABLES = 4;
const ESPERA = "–";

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

/** Hasta que acaban todos: es el mismo con cualquier algoritmo que no deje la CPU parada habiendo trabajo */
export function duracion(procesos) {
  return [...procesos].sort((a, b) => a.llegada - b.llegada).reduce((t, p) => Math.max(t, p.llegada) + p.rafaga, 0);
}

function planificacion({ procesos, instantes, primerInstante = 1, solucion }) {
  if (!procesos?.length) throw new Error("Falta la lista de procesos");
  if (new Set(procesos.map(p => p.nombre)).size !== procesos.length) throw new Error("Hay dos procesos con el mismo nombre");
  const total = instantes ?? Math.max(duracion(procesos), ...(solucion ?? []).map(s => s.length));
  if (total > 100) throw new Error("Como mucho 100 unidades de tiempo");
  if (solucion && (solucion.length !== procesos.length || solucion.some(s => !/^[X\- ]*$/.test(s) || s.length > total))) {
    throw new Error(`solucion lleva una cadena por proceso, de como mucho ${total} caracteres: X (ejecuta), - (espera) o espacio (vacía)`);
  }
  const prioridad = procesos.some(p => p.prioridad !== undefined);
  const datos = ["Proc.", "Lleg.", "Ráf.", ...(prioridad ? ["Prior."] : [])];
  const tiempos = Array.from({ length: total }, (_, i) => i);
  const filas = procesos.map((p, f) => [
    p.nombre, String(p.llegada), String(p.rafaga), ...(prioridad ? [String(p.prioridad ?? "")] : []),
    ...tiempos.map(t => ({ X: p.nombre, "-": ESPERA })[solucion?.[f]?.[t]] ?? ""),
  ]);
  return { tipo: "PROCESOS", celdas: [[...datos, ...tiempos.map(t => String(t + primerInstante))], ...filas], fijas: datos.length, cabecera: true };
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
