import express from "express";
import crypto from "node:crypto";
import path from "node:path";
import { fileURLToPath } from "node:url";
import * as almacen from "./almacen.js";
import * as actualizacion from "./appActualizacion.js";
import { motor, motoresDisponibles, resolver } from "./matematicas.js";
import { manejarMcp } from "./mcp.js";
import { documentoEnCurso } from "./apuntes.js";
import { enviarNotaComoPdf, nombreArchivoPdf } from "./pdf.js";
import { subirPdf } from "./recortes.js";
import * as drive from "./drive.js";

const TOKEN = process.env.NOTAS_TOKEN;
const BASE = process.env.BASE_PATH ?? "/notas";
const PUERTO = Number(process.env.PORT ?? 3000);
if (!TOKEN) throw new Error("Falta NOTAS_TOKEN");

const iguales = (a, b) => a.length === b.length && crypto.timingSafeEqual(Buffer.from(a), Buffer.from(b));

function exigirToken(req, res, next) {
  const dado = req.params.token ?? (req.get("authorization") ?? "").replace(/^Bearer /, "");
  if (iguales(dado, TOKEN)) return next();
  res.status(401).json({ error: "No autorizado" });
}

const envolver = fn => (req, res) =>
  fn(req, res).catch(e => {
    console.error(e);
    if (!res.headersSent) res.status(e.status ?? 500).json({ error: e.message });
  });

const imagen = express.raw({ type: ["image/png", "image/jpeg"], limit: "30mb" });
const json = express.json({ limit: "5mb" });
const r = express.Router();
// La app manda su usuario en X-Usuario; el visor y las consultas pueden usar ?usuario=
const usuarioDe = req => req.get("x-usuario") ?? req.query.usuario;

const raizServidor = path.join(path.dirname(fileURLToPath(import.meta.url)), "..");
r.use(express.static(path.join(raizServidor, "public")));

// Librerías que usa Chromium al maquetar los apuntes (src/apuntes.js)
const librerias = {
  katex: "katex/dist", mermaid: "mermaid/dist", "rough-notation": "rough-notation/lib", roughjs: "roughjs/bundled",
  chartjs: "chart.js/dist", "function-plot": "function-plot/dist",
};
for (const [nombre, dir] of Object.entries(librerias)) {
  r.use(`/recursos/${nombre}`, express.static(path.join(raizServidor, "node_modules", dir), { maxAge: "7d" }));
}

// El documento que está imprimiendo Chromium ahora mismo; el id es aleatorio y solo vive durante la impresión
r.get("/apuntes/documento/:id", (req, res) => {
  const html = documentoEnCurso(req.params.id);
  html ? res.type("html").send(html) : res.status(404).end();
});

r.get("/api/estado", exigirToken, envolver(async (req, res) => {
  res.json({ ok: true, notas: (await almacen.listar()).length, matematicas: motor(), motores: motoresDisponibles() });
}));

// Las provisionales (crear_pizarra) aún no existen en la tablet: no se ofrecen para descargar
r.get("/api/notas", exigirToken, envolver(async (req, res) => res.json((await almacen.listar(usuarioDe(req))).filter(m => !m.pendiente))));

r.get("/api/notas/nuevas", exigirToken, envolver(async (req, res) => res.json(await almacen.listarNuevas(usuarioDe(req)))));

r.delete("/api/notas/nuevas/:notaId", exigirToken, envolver(async (req, res) => {
  await almacen.confirmarNueva(usuarioDe(req), req.params.notaId);
  res.json({ ok: true });
}));

// Antes de "/api/notas/:id": si no, "borradas"/"adiciones" se interpretarían como un id de nota
r.get("/api/notas/borradas", exigirToken, envolver(async (req, res) => {
  res.json(await almacen.listarBorradas(usuarioDe(req)));
}));

r.get("/api/notas/adiciones", exigirToken, envolver(async (req, res) => {
  res.json(await almacen.listarAdiciones(usuarioDe(req)));
}));

r.delete("/api/notas/adiciones/:adicionId", exigirToken, envolver(async (req, res) => {
  await almacen.confirmarAdicion(usuarioDe(req), req.params.adicionId);
  res.json({ ok: true });
}));

r.get("/api/apuntes", exigirToken, envolver(async (req, res) => {
  await almacen.registrarConsultaApuntes(usuarioDe(req), req.get("x-version"));
  res.json(await almacen.listarApuntes(usuarioDe(req)));
}));

r.post("/api/apuntes/:apunteId/error", exigirToken, json, envolver(async (req, res) => {
  await almacen.registrarErrorApunte(usuarioDe(req), req.params.apunteId, req.body?.error);
  res.json({ ok: true });
}));

r.get("/api/apuntes/:apunteId.pdf", exigirToken, envolver(async (req, res) => {
  const pdf = await almacen.leerPdfApunte(usuarioDe(req), req.params.apunteId);
  pdf ? res.type("application/pdf").send(pdf) : res.status(404).json({ error: "No existe" });
}));

r.delete("/api/apuntes/:apunteId", exigirToken, envolver(async (req, res) => {
  await almacen.confirmarApunte(usuarioDe(req), req.params.apunteId);
  res.json({ ok: true });
}));

r.get("/api/notas/:id", exigirToken, envolver(async (req, res) => {
  const meta = await almacen.leer(usuarioDe(req), req.params.id);
  meta ? res.json(meta) : res.status(404).json({ error: "No existe" });
}));

r.put("/api/notas/:id", exigirToken, json, envolver(async (req, res) => {
  res.json(await almacen.guardarMeta(almacen.limpiarUsuario(usuarioDe(req)), req.params.id, req.body));
}));

r.patch("/api/notas/:id", exigirToken, json, envolver(async (req, res) => {
  const meta = await almacen.actualizarMeta(almacen.limpiarUsuario(usuarioDe(req)), req.params.id, req.body ?? {});
  meta ? res.json({ ok: true }) : res.status(404).json({ error: "No existe" });
}));

r.put("/api/notas/:id/paginas/:n", exigirToken, imagen, envolver(async (req, res) => {
  await almacen.guardarPagina(almacen.limpiarUsuario(usuarioDe(req)), req.params.id, req.params.n, req.body);
  res.json({ ok: true });
}));

r.get("/api/notas/:id/paginas/:n.png", exigirToken, envolver(async (req, res) => {
  const meta = await almacen.leer(usuarioDe(req), req.params.id);
  if (!meta) return res.status(404).json({ error: "No existe" });
  const datos = await almacen.leerPagina(meta.usuario, req.params.id, req.params.n);
  res.type(almacen.tipoImagen(datos)).set("Cache-Control", "no-store").send(datos);
}));

r.delete("/api/notas/:id", exigirToken, envolver(async (req, res) => {
  await almacen.borrar(almacen.limpiarUsuario(usuarioDe(req)), req.params.id);
  res.json({ ok: true });
}));

r.get("/api/notas/:id/pdf", exigirToken, envolver(async (req, res) => {
  const meta = await almacen.leer(usuarioDe(req), req.params.id);
  if (!meta) return res.status(404).json({ error: "No existe" });
  res.type("application/pdf").set("Content-Disposition", `attachment; filename="${nombreArchivoPdf(meta.titulo)}"`);
  await enviarNotaComoPdf(meta, res);
}));

r.post("/api/matematicas", exigirToken, express.json({ limit: "30mb" }), envolver(async (req, res) => {
  res.json(await resolver(req.body));
}));

r.get("/api/app/version", exigirToken, envolver(async (req, res) => res.json(await actualizacion.leerVersion())));

r.put("/api/app/version", exigirToken, json, envolver(async (req, res) => {
  await actualizacion.guardarVersion(req.body);
  res.json({ ok: true });
}));

r.get("/api/app/apk", exigirToken, envolver(async (req, res) => {
  const datos = await actualizacion.leerApk();
  if (!datos) return res.status(404).json({ error: "No hay ningún APK publicado" });
  res.type("application/vnd.android.package-archive").set("Content-Disposition", 'attachment; filename="notas.apk"').send(datos);
}));

r.put("/api/app/apk", exigirToken, express.raw({ type: "application/vnd.android.package-archive", limit: "200mb" }), envolver(async (req, res) => {
  await actualizacion.guardarApk(req.body);
  res.json({ ok: true });
}));

// PDF para recortar figuras (MCP subir_pdf/recortar_pdf), subido directamente desde un ordenador:
// curl -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/pdf" --data-binary @archivo.pdf ".../api/pdfs?nombre=..."
r.post("/api/pdfs", exigirToken, express.raw({ type: "application/pdf", limit: "100mb" }), envolver(async (req, res) => {
  res.json(await subirPdf({ datos: req.body, nombre: req.query.nombre }));
}));

// Conexión con Google Drive (solo lectura) para subir_pdf: el enlace sale de aquí o de la herramienta conectar_drive
r.get("/api/drive", exigirToken, envolver(async (req, res) => {
  const e = await drive.estado();
  res.json(e.conectado && !req.query.renovar ? e : { ...e, enlace: drive.urlConexion() });
}));

// Sin token: lo autoriza el state de un solo uso que generó urlConexion
r.get("/drive/callback", envolver(async (req, res) => {
  const pagina = (titulo, texto) =>
    `<!doctype html><meta charset="utf-8"><title>${titulo}</title><body style="font-family:sans-serif;max-width:32em;margin:4em auto"><h1>${titulo}</h1><p>${texto}</p>`;
  if (req.query.error) return res.status(400).type("html").send(pagina("No conectado", "Has cancelado el permiso."));
  try {
    const email = await drive.completarConexion(String(req.query.code ?? ""), String(req.query.state ?? ""));
    res.type("html").send(pagina("Drive conectado", `Claude ya puede leer los PDF de ${email.replace(/[<>&]/g, "")} (solo lectura). Puedes cerrar esta pestaña.`));
  } catch (e) {
    res.status(e.status ?? 500).type("html").send(pagina("No conectado", e.message.replace(/[<>&]/g, "")));
  }
}));

r.post(["/mcp", "/mcp/:token"], exigirToken, express.json({ limit: "80mb" }), envolver(manejarMcp));
r.all(["/mcp", "/mcp/:token"], (req, res) => res.status(405).json({ error: "Método no permitido" }));

const app = express();
app.disable("x-powered-by");
app.use(BASE, r);
await almacen.migrar();
app.listen(PUERTO, () => console.log(`Notas escuchando en :${PUERTO}${BASE}`));
