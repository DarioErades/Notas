import crypto from "node:crypto";
import fs from "node:fs/promises";
import path from "node:path";

// Acceso de solo lectura al Google Drive del usuario (OAuth con refresh token), para que subir_pdf pueda
// leer PDF privados sin hacerlos públicos. Credenciales del cliente OAuth en GOOGLE_CLIENT_ID/SECRET.

const CLIENTE = process.env.GOOGLE_CLIENT_ID;
const SECRETO = process.env.GOOGLE_CLIENT_SECRET;
const URL_PUBLICA = (process.env.URL_PUBLICA ?? "https://vps.darioerades.es/notas").replace(/\/$/, "");
export const REDIRECCION = `${URL_PUBLICA}/drive/callback`;
const ALCANCE = "https://www.googleapis.com/auth/drive.readonly";
const ARCHIVO = path.join(process.env.DATOS ?? "./datos", "drive", "credenciales.json");
const API = "https://www.googleapis.com/drive/v3";

const error = (mensaje, status = 400) => Object.assign(new Error(mensaje), { status });

export const configurado = () => Boolean(CLIENTE && SECRETO);

async function leerCredenciales() {
  try {
    return JSON.parse(await fs.readFile(ARCHIVO, "utf8"));
  } catch {
    return null;
  }
}

// Estados de OAuth pendientes: autorizan el callback durante 15 minutos
const estados = new Map();

/** URL de Google para dar permiso de lectura del Drive (se abre en el navegador del usuario) */
export function urlConexion() {
  if (!configurado()) throw error("Falta configurar GOOGLE_CLIENT_ID y GOOGLE_CLIENT_SECRET en el .env del servidor");
  const estado = crypto.randomBytes(16).toString("hex");
  estados.set(estado, Date.now() + 15 * 60 * 1000);
  const p = new URLSearchParams({
    client_id: CLIENTE, redirect_uri: REDIRECCION, response_type: "code", scope: ALCANCE,
    access_type: "offline", prompt: "consent", include_granted_scopes: "true", state: estado,
  });
  return `https://accounts.google.com/o/oauth2/v2/auth?${p}`;
}

async function pedirToken(parametros) {
  const r = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ client_id: CLIENTE, client_secret: SECRETO, ...parametros }),
  });
  const datos = await r.json().catch(() => ({}));
  if (!r.ok) throw error(`Google rechazó el token: ${datos.error ?? r.status} ${datos.error_description ?? ""}`.trim(), 502);
  return datos;
}

/** Callback de OAuth: cambia el código por un refresh token y lo guarda */
export async function completarConexion(codigo, estado) {
  const caduca = estados.get(estado);
  estados.delete(estado);
  if (!caduca || caduca < Date.now()) throw error("Enlace de conexión caducado o no válido: pide uno nuevo", 403);
  const t = await pedirToken({ code: codigo, grant_type: "authorization_code", redirect_uri: REDIRECCION });
  if (!t.refresh_token) throw error("Google no devolvió refresh token: quita el acceso de la app en tu cuenta de Google y vuelve a conectar");
  acceso = { token: t.access_token, caduca: Date.now() + (t.expires_in - 60) * 1000 };
  const yo = await llamar(`${API}/about?fields=user(emailAddress)`).then(r => r.json());
  await fs.mkdir(path.dirname(ARCHIVO), { recursive: true });
  await fs.writeFile(ARCHIVO, JSON.stringify({ refreshToken: t.refresh_token, email: yo.user?.emailAddress ?? null, ts: Date.now() }), { mode: 0o600 });
  return yo.user?.emailAddress ?? "tu cuenta";
}

export async function estado() {
  const c = await leerCredenciales();
  return { configurado: configurado(), conectado: Boolean(c?.refreshToken), email: c?.email ?? null };
}

let acceso = null;

async function tokenAcceso() {
  if (acceso && acceso.caduca > Date.now()) return acceso.token;
  const c = await leerCredenciales();
  if (!configurado() || !c?.refreshToken) throw error("El Drive no está conectado: usa conectar_drive", 409);
  try {
    const t = await pedirToken({ refresh_token: c.refreshToken, grant_type: "refresh_token" });
    acceso = { token: t.access_token, caduca: Date.now() + (t.expires_in - 60) * 1000 };
    return acceso.token;
  } catch (e) {
    if (/invalid_grant/.test(e.message)) throw error("El permiso del Drive ha caducado o se ha revocado: vuelve a conectarlo con conectar_drive", 409);
    throw e;
  }
}

async function llamar(url) {
  const r = await fetch(url, { headers: { authorization: `Bearer ${await tokenAcceso()}` }, signal: AbortSignal.timeout(90000) });
  if (r.ok) return r;
  const detalle = await r.json().then(d => d.error?.message).catch(() => "");
  if (r.status === 404) throw error("Ese archivo no existe en tu Drive (o no tienes acceso)", 404);
  throw error(`Drive respondió ${r.status}: ${detalle}`, 502);
}

/** Saca el id de un enlace de Drive (o lo devuelve tal cual si ya es un id) */
export function idDe(referencia) {
  const texto = String(referencia ?? "").trim();
  if (!/^https?:/.test(texto)) return texto;
  const u = new URL(texto);
  if (!/(^|\.)google\.com$/.test(u.hostname)) return null;
  return u.pathname.match(/\/d\/([\w-]+)/)?.[1] ?? u.searchParams.get("id");
}

/** Descarga un archivo de Drive como PDF (los Docs/Slides de Google se exportan a PDF) */
export async function descargarPdf(referencia) {
  const id = idDe(referencia);
  if (!id) throw error("No es un enlace ni un id de Google Drive");
  const meta = await llamar(`${API}/files/${encodeURIComponent(id)}?fields=name,mimeType,size&supportsAllDrives=true`).then(r => r.json());
  const url = meta.mimeType.startsWith("application/vnd.google-apps.")
    ? `${API}/files/${encodeURIComponent(id)}/export?mimeType=application/pdf`
    : `${API}/files/${encodeURIComponent(id)}?alt=media&supportsAllDrives=true`;
  const datos = Buffer.from(await (await llamar(url)).arrayBuffer());
  return { datos, nombre: meta.name };
}

/** PDF del Drive cuyo nombre contiene el texto, los más recientes primero */
export async function buscarPdfs(texto, carpeta) {
  const escapar = t => t.replace(/\\/g, "\\\\").replace(/'/g, "\\'");
  let q = `trashed = false and mimeType = 'application/pdf' and name contains '${escapar(texto)}'`;
  if (carpeta) {
    const carpetas = await llamar(
      `${API}/files?${new URLSearchParams({ q: `trashed = false and mimeType = 'application/vnd.google-apps.folder' and name contains '${escapar(carpeta)}'`, fields: "files(id)", pageSize: "20", supportsAllDrives: "true", includeItemsFromAllDrives: "true" })}`
    ).then(r => r.json());
    if (!carpetas.files.length) return [];
    q += ` and (${carpetas.files.map(c => `'${c.id}' in parents`).join(" or ")})`;
  }
  const r = await llamar(
    `${API}/files?${new URLSearchParams({ q, fields: "files(id,name,size,modifiedTime,parents)", orderBy: "modifiedTime desc", pageSize: "25", supportsAllDrives: "true", includeItemsFromAllDrives: "true" })}`
  ).then(r => r.json());
  return r.files;
}
