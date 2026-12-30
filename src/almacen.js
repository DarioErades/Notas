import fs from "node:fs/promises";
import path from "node:path";
import crypto from "node:crypto";

const RAIZ = path.join(process.env.DATOS ?? "./datos", "notas");
const USUARIO_INICIAL = (process.env.USUARIOS ?? "dario").split(",")[0].trim();

const limpiar = id => String(id).replace(/[^\w-]/g, "");
export const limpiarUsuario = u => String(u ?? USUARIO_INICIAL).toLowerCase().replace(/[^a-z0-9_-]/g, "") || USUARIO_INICIAL;
const carpeta = (usuario, id) => path.join(RAIZ, limpiarUsuario(usuario), limpiar(id));
const rutaPagina = (usuario, id, n) => path.join(carpeta(usuario, id), `pagina-${Number(n)}.png`);

const existe = ruta => fs.access(ruta).then(() => true, () => false);

// Las notas de antes de haber usuarios estaban directamente en notas/<id>: pasan al usuario inicial
export async function migrar() {
  await fs.mkdir(path.join(RAIZ, USUARIO_INICIAL), { recursive: true });
  for (const nombre of await fs.readdir(RAIZ)) {
    if (await existe(path.join(RAIZ, nombre, "meta.json"))) {
      await fs.rename(path.join(RAIZ, nombre), path.join(RAIZ, USUARIO_INICIAL, nombre));
    }
  }
}

async function leerMeta(usuario, id) {
  try {
    const meta = JSON.parse(await fs.readFile(path.join(carpeta(usuario, id), "meta.json"), "utf8"));
    return { ...meta, usuario: limpiarUsuario(usuario) };
  } catch {
    return null;
  }
}

export async function usuarios() {
  const entradas = await fs.readdir(RAIZ, { withFileTypes: true });
  return entradas.filter(e => e.isDirectory()).map(e => e.name);
}

/** Sin usuario, lista las notas de todos */
export async function listar(usuario) {
  const lista = usuario ? [limpiarUsuario(usuario)] : await usuarios();
  const metas = [];
  for (const u of lista) {
    const ids = await fs.readdir(path.join(RAIZ, u)).catch(() => []);
    metas.push(...(await Promise.all(ids.map(id => leerMeta(u, id)))).filter(Boolean));
  }
  return metas.sort((a, b) => b.modificada - a.modificada);
}

/** Sin usuario, busca el id entre todos */
export async function leer(usuario, id) {
  if (usuario) return leerMeta(usuario, id);
  for (const u of await usuarios()) {
    const meta = await leerMeta(u, id);
    if (meta) return meta;
  }
  return null;
}

export async function guardarMeta(usuario, id, meta) {
  const dir = carpeta(usuario, id);
  await fs.mkdir(dir, { recursive: true });
  const numPaginas = Number(meta.numPaginas) || 1;
  const guardada = { ...meta, id: limpiar(id), usuario: limpiarUsuario(usuario), numPaginas, recibida: Date.now() };
  await fs.writeFile(path.join(dir, "meta.json"), JSON.stringify(guardada, null, 2));
  for (const archivo of await fs.readdir(dir)) {
    const n = Number(archivo.match(/^pagina-(\d+)\.png$/)?.[1]);
    if (n > numPaginas) await fs.rm(path.join(dir, archivo));
  }
  return guardada;
}

// Cambio solo de datos de la nota (título, carpeta, ruta): no toca las páginas ni el texto reconocido.
// Devuelve null si la nota no está en el servidor (la tablet entonces la sube entera).
export async function actualizarMeta(usuario, id, cambios) {
  const archivo = path.join(carpeta(usuario, id), "meta.json");
  let meta;
  try {
    meta = JSON.parse(await fs.readFile(archivo, "utf8"));
  } catch {
    return null;
  }
  for (const clave of ["titulo", "ruta", "carpetaId", "modificada"]) if (clave in cambios) meta[clave] = cambios[clave];
  meta.recibida = Date.now();
  await fs.writeFile(archivo, JSON.stringify(meta, null, 2));
  return meta;
}

export async function guardarPagina(usuario, id, n, png) {
  await fs.mkdir(carpeta(usuario, id), { recursive: true });
  await fs.writeFile(rutaPagina(usuario, id, n), png);
}

// Las páginas con PDF o fotos llegan en JPEG aunque el archivo se llame .png
export const tipoImagen = datos => (datos[0] === 0xff && datos[1] === 0xd8 ? "image/jpeg" : "image/png");

export const leerPagina = (usuario, id, n) => fs.readFile(rutaPagina(usuario, id, n));

export async function borrar(usuario, id) {
  await fs.rm(carpeta(usuario, id), { recursive: true, force: true });
  await registrarBorrada(usuario, id);
}

// Recuerda qué notas se han borrado (desde la tablet o desde la web) para que la tablet
// pueda enterarse y borrarlas también de su copia local la próxima vez que sincronice.
const ARCHIVO_BORRADAS = path.join(RAIZ, "borradas.json");
const DIAS_A_CONSERVAR = 180;

async function leerBorradas() {
  try {
    return JSON.parse(await fs.readFile(ARCHIVO_BORRADAS, "utf8"));
  } catch {
    return [];
  }
}

async function registrarBorrada(usuario, id) {
  const limite = Date.now() - DIAS_A_CONSERVAR * 86400000;
  const lista = (await leerBorradas()).filter(b => b.ts > limite && b.id !== id);
  lista.push({ usuario: limpiarUsuario(usuario), id: limpiar(id), ts: Date.now() });
  await fs.writeFile(ARCHIVO_BORRADAS, JSON.stringify(lista));
}

export async function listarBorradas(usuario) {
  const propio = limpiarUsuario(usuario);
  return (await leerBorradas()).filter(b => b.usuario === propio).map(b => b.id);
}

// Cosas que se piden añadir a una nota desde fuera (por ejemplo, Claude por MCP): la tablet
// manda en el contenido, así que esto solo queda anotado hasta que ella sincronice y lo pinte.
const ARCHIVO_ADICIONES = path.join(RAIZ, "adiciones.json");

async function leerAdiciones() {
  try {
    return JSON.parse(await fs.readFile(ARCHIVO_ADICIONES, "utf8"));
  } catch {
    return [];
  }
}

// Leer y reescribir la cola de uno en uno: varias llamadas de Claude a la vez se pisarían entre sí
let turno = Promise.resolve();
function enSerie(fn) {
  const resultado = turno.then(fn);
  turno = resultado.catch(() => {});
  return resultado;
}

const nuevaAdicion = (usuario, id, item) => ({ adicionId: crypto.randomUUID(), usuario: limpiarUsuario(usuario), notaId: limpiar(id), ts: Date.now(), ...item });

export const anadirContenido = (usuario, id, item) => enSerie(async () => {
  const adicion = nuevaAdicion(usuario, id, item);
  const lista = await leerAdiciones();
  lista.push(adicion);
  await fs.writeFile(ARCHIVO_ADICIONES, JSON.stringify(lista));
  return adicion;
});

/** Añade páginas en blanco al final de una pizarra y devuelve sus números. Cada una se pide como "que exista
 * la página n", así que aplicarla dos veces no crea páginas de más */
export const crearPaginas = (usuario, id, cantidad) => enSerie(async () => {
  const archivo = path.join(carpeta(usuario, id), "meta.json");
  const meta = JSON.parse(await fs.readFile(archivo, "utf8"));
  const lista = await leerAdiciones();
  const pedidas = lista.filter(a => a.usuario === limpiarUsuario(usuario) && a.notaId === limpiar(id)).map(a => a.pagina ?? 0);
  const ultima = Math.max(Number(meta.numPaginas) || 1, ...pedidas);
  const numeros = Array.from({ length: cantidad }, (_, i) => ultima + 1 + i);
  lista.push(...numeros.map(pagina => nuevaAdicion(usuario, id, { tipo: "pagina", pagina })));
  await fs.writeFile(ARCHIVO_ADICIONES, JSON.stringify(lista));
  // La tablet puede tardar en subir la nota después de aplicarlas: se cuentan ya para no repetir números
  meta.numPaginas = numeros.at(-1);
  await fs.writeFile(archivo, JSON.stringify(meta, null, 2));
  return numeros;
});

// Las apps anteriores no saben pintar tablas y las darían por hechas: no se les mandan, esperan a que se actualice
export const VERSION_TABLAS = 70;
/** Tablas colocadas sobre unos apuntes maquetados */
export const VERSION_TABLAS_APUNTES = 71;
const necesita = a => (a.tablas?.length ? VERSION_TABLAS_APUNTES : a.tipo === "tabla" ? VERSION_TABLAS : 0);

export async function listarAdiciones(usuario, version) {
  const propio = limpiarUsuario(usuario);
  return (await leerAdiciones()).filter(a => a.usuario === propio && (Number(version) || 0) >= necesita(a));
}

export const confirmarAdicion = (usuario, adicionId) => enSerie(async () => {
  const propio = limpiarUsuario(usuario);
  const lista = (await leerAdiciones()).filter(a => !(a.usuario === propio && a.adicionId === adicionId));
  await fs.writeFile(ARCHIVO_ADICIONES, JSON.stringify(lista));
});

export const rutaTexto = meta => [meta.usuario, ...(meta.ruta ?? []), meta.titulo].filter(Boolean).join(" / ");

export const textoNota = meta =>
  (meta.paginas ?? []).map((p, i) => `--- Página ${i + 1} ---\n${p.texto ?? ""}`).join("\n");

// Apuntes maquetados por Claude (MCP crear_apuntes): el PDF espera aquí hasta que la tablet lo
// descarga y crea con él la nota (o añade las páginas a la nota indicada); luego se borra.
const DIR_APUNTES = path.join(process.env.DATOS ?? "./datos", "apuntes");
const ARCHIVO_APUNTES = path.join(DIR_APUNTES, "pendientes.json");
const rutaPdfApunte = id => path.join(DIR_APUNTES, `${limpiar(id)}.pdf`);

async function leerApuntes() {
  try {
    return JSON.parse(await fs.readFile(ARCHIVO_APUNTES, "utf8"));
  } catch {
    return [];
  }
}

export async function guardarApunte(usuario, datos, pdf) {
  await fs.mkdir(DIR_APUNTES, { recursive: true });
  const apunte = { apunteId: crypto.randomUUID(), usuario: limpiarUsuario(usuario), ts: Date.now(), ...datos };
  await fs.writeFile(rutaPdfApunte(apunte.apunteId), pdf);
  const lista = await leerApuntes();
  lista.push(apunte);
  await fs.writeFile(ARCHIVO_APUNTES, JSON.stringify(lista));
  return apunte;
}

export async function listarApuntes(usuario) {
  const propio = limpiarUsuario(usuario);
  return (await leerApuntes()).filter(a => a.usuario === propio);
}

export async function leerPdfApunte(usuario, id) {
  const propio = limpiarUsuario(usuario);
  if (!(await leerApuntes()).some(a => a.usuario === propio && a.apunteId === id)) return null;
  return fs.readFile(rutaPdfApunte(id));
}

export async function confirmarApunte(usuario, id) {
  const propio = limpiarUsuario(usuario);
  const lista = await leerApuntes();
  if (!lista.some(a => a.usuario === propio && a.apunteId === id)) return;
  await fs.writeFile(ARCHIVO_APUNTES, JSON.stringify(lista.filter(a => a.apunteId !== id)));
  await fs.rm(rutaPdfApunte(id), { force: true });
}

// Diagnóstico: cuándo y con qué versión de la app consultó cada tablet sus apuntes pendientes, y los
// errores que la tablet informa al aplicarlos (si no, un apunte atascado no se distingue de una app sin actualizar)
const ARCHIVO_CONSULTAS = path.join(DIR_APUNTES, "consultas.json");

async function leerConsultas() {
  try {
    return JSON.parse(await fs.readFile(ARCHIVO_CONSULTAS, "utf8"));
  } catch {
    return {};
  }
}

export async function registrarConsultaApuntes(usuario, version) {
  await fs.mkdir(DIR_APUNTES, { recursive: true });
  const consultas = await leerConsultas();
  consultas[limpiarUsuario(usuario)] = { ts: Date.now(), version: version ?? null };
  await fs.writeFile(ARCHIVO_CONSULTAS, JSON.stringify(consultas));
}

export async function ultimaConsultaApuntes(usuario) {
  return (await leerConsultas())[limpiarUsuario(usuario)] ?? null;
}

export async function registrarErrorApunte(usuario, id, error) {
  const propio = limpiarUsuario(usuario);
  const lista = await leerApuntes();
  const apunte = lista.find(a => a.usuario === propio && a.apunteId === id);
  if (!apunte) return;
  apunte.error = String(error ?? "").slice(0, 500);
  apunte.errorTs = Date.now();
  apunte.intentos = (apunte.intentos ?? 0) + 1;
  await fs.writeFile(ARCHIVO_APUNTES, JSON.stringify(lista));
}

// Notas creadas desde fuera (MCP crear_pizarra): el servidor reserva el id y deja una meta provisional
// (pendiente: true) para que se pueda escribir en ella ya; la tablet la crea con ese mismo id al sincronizar
const ARCHIVO_NUEVAS = path.join(DIR_APUNTES, "nuevas.json");

async function leerNuevas() {
  try {
    return JSON.parse(await fs.readFile(ARCHIVO_NUEVAS, "utf8"));
  } catch {
    return [];
  }
}

export async function crearNotaPendiente(usuario, { titulo, carpeta: ruta, tipo, fondo }) {
  const propio = limpiarUsuario(usuario);
  const notaId = crypto.randomBytes(8).toString("hex");
  const ahora = Date.now();
  await guardarMeta(propio, notaId, { titulo, ruta, carpetaId: null, modificada: ahora, numPaginas: 1, paginas: [], tipo, pendiente: true });
  await fs.mkdir(DIR_APUNTES, { recursive: true });
  const lista = await leerNuevas();
  lista.push({ notaId, usuario: propio, titulo, carpeta: ruta, tipo, fondo, ts: ahora });
  await fs.writeFile(ARCHIVO_NUEVAS, JSON.stringify(lista));
  return notaId;
}

export async function listarNuevas(usuario) {
  const propio = limpiarUsuario(usuario);
  return (await leerNuevas()).filter(n => n.usuario === propio);
}

export async function confirmarNueva(usuario, notaId) {
  const propio = limpiarUsuario(usuario);
  const lista = await leerNuevas();
  await fs.writeFile(ARCHIVO_NUEVAS, JSON.stringify(lista.filter(n => !(n.usuario === propio && n.notaId === notaId))));
}
