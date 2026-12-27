import PDFDocument from "pdfkit";
import * as almacen from "./almacen.js";

export const nombreArchivoPdf = titulo => (titulo || "Nota").replace(/[\\/:*?"<>|]/g, "_") + ".pdf";

// Arma un PDF con las páginas ya renderizadas de la nota (una imagen por página) y lo escribe en `salida`
export async function enviarNotaComoPdf(meta, salida) {
  const doc = new PDFDocument({ autoFirstPage: false });
  doc.pipe(salida);
  let paginas = 0;
  for (let i = 1; i <= meta.numPaginas; i++) {
    const datos = await almacen.leerPagina(meta.usuario, meta.id, i).catch(() => null);
    if (!datos) continue;
    // Una página corrupta o ilegible no debe tirar abajo el PDF entero
    try {
      const { width, height } = doc.openImage(datos);
      doc.addPage({ size: [width, height], margin: 0 });
      doc.image(datos, 0, 0, { width, height });
      paginas++;
    } catch (e) {
      console.error(`Página ${i} de ${meta.id} omitida del PDF:`, e.message);
    }
  }
  if (paginas === 0) doc.addPage(); // nota sin páginas todavía: PDF con una hoja en blanco
  doc.end();
}
