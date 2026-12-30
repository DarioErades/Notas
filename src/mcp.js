import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { StreamableHTTPServerTransport } from "@modelcontextprotocol/sdk/server/streamableHttp.js";
import { z } from "zod";
import fs from "node:fs/promises";
import * as almacen from "./almacen.js";
import * as apuntes from "./apuntes.js";
import * as recortes from "./recortes.js";
import * as drive from "./drive.js";
import * as tablas from "./tablas.js";

const imagenPng = png => ({ type: "image", data: png.toString("base64"), mimeType: "image/png" });
const fallo = e => ({ content: [{ type: "text", text: e.message }], isError: true });

// Maqueta con las imágenes img:xxxx ya sustituidas; sus avisos se suman a los de la maquetación
async function maquetar(entrada, fn) {
  const { opciones, avisos } = await recortes.sustituirImagenes(apuntes.opciones(entrada));
  const resultado = await fn(opciones);
  return { ...resultado, avisos: [...avisos, ...(resultado.avisos ?? [])] };
}

const NOMBRES = process.env.USUARIOS ? ` (${process.env.USUARIOS})` : "";
const mensaje = t => ({ type: "text", text: t });
const campoUsuario = z.string().optional().describe(`Usuario de la tablet${NOMBRES}. Por defecto, todos`);

const resumen = m => ({
  id: m.id,
  usuario: m.usuario,
  ruta: almacen.rutaTexto(m),
  paginas: m.numPaginas,
  modificada: new Date(m.modificada).toISOString(),
  texto: almacen.textoNota(m).slice(0, 400),
});

async function contenidoNota(meta, paginas) {
  const numeros = paginas?.length ? paginas : Array.from({ length: meta.numPaginas }, (_, i) => i + 1);
  const imagenes = [];
  for (const n of numeros) {
    try {
      const png = await almacen.leerPagina(meta.usuario, meta.id, n);
      imagenes.push(mensaje(`Página ${n}`), { type: "image", data: png.toString("base64"), mimeType: almacen.tipoImagen(png) });
    } catch {
      imagenes.push(mensaje(`Página ${n}: aún sin imagen`));
    }
  }
  const cabecera = `${almacen.rutaTexto(meta)}\nModificada: ${new Date(meta.modificada).toISOString()}\n\nTexto reconocido (aproximado):\n${almacen.textoNota(meta)}`;
  return { content: [mensaje(cabecera), ...imagenes] };
}

function crearServidor() {
  const servidor = new McpServer({ name: "notas-manuscritas", version: "1.0.0" });

  servidor.registerTool(
    "listar_notas",
    {
      description: "Lista las notas manuscritas hechas en la tablet (cada una con su usuario, carpeta, fecha y un extracto del texto reconocido). Las más recientes primero.",
      inputSchema: {
        usuario: campoUsuario,
        carpeta: z.string().optional().describe("Filtra por nombre de carpeta (coincidencia parcial)"),
      },
    },
    async ({ usuario, carpeta }) => {
      let notas = await almacen.listar(usuario);
      if (carpeta) notas = notas.filter(m => (m.ruta ?? []).some(c => c.toLowerCase().includes(carpeta.toLowerCase())));
      return { content: [mensaje(JSON.stringify(notas.map(resumen), null, 2))] };
    }
  );

  servidor.registerTool(
    "ver_nota",
    {
      description: "Devuelve las imágenes de las páginas de una nota y su texto reconocido. Mira siempre las imágenes: el reconocimiento de texto puede fallar.",
      inputSchema: {
        id: z.string().describe("id de la nota"),
        usuario: campoUsuario,
        paginas: z.array(z.number().int().positive()).optional().describe("Páginas concretas (1 = primera). Por defecto todas"),
      },
    },
    async ({ id, usuario, paginas }) => {
      const meta = await almacen.leer(usuario, id);
      return meta ? contenidoNota(meta, paginas) : { content: [mensaje("No existe esa nota")], isError: true };
    }
  );

  servidor.registerTool(
    "ultima_nota",
    {
      description: "La nota modificada más recientemente, con sus imágenes: normalmente lo que se está escribiendo ahora mismo.",
      inputSchema: { usuario: campoUsuario },
    },
    async ({ usuario }) => {
      const [meta] = await almacen.listar(usuario);
      return meta ? contenidoNota(meta) : { content: [mensaje("Todavía no hay notas")] };
    }
  );

  servidor.registerTool(
    "buscar_notas",
    {
      description: "Busca notas por título, carpeta o texto reconocido.",
      inputSchema: { consulta: z.string(), usuario: campoUsuario },
    },
    async ({ consulta, usuario }) => {
      const q = consulta.toLowerCase();
      const notas = (await almacen.listar(usuario)).filter(m =>
        `${almacen.rutaTexto(m)}\n${almacen.textoNota(m)}`.toLowerCase().includes(q)
      );
      return { content: [mensaje(JSON.stringify(notas.map(resumen), null, 2))] };
    }
  );

  const figuras = ["linea", "linea_discontinua", "flecha", "rectangulo", "elipse", "triangulo", "ejes_2d", "ejes_3d", "cruz", "tick"];

  servidor.registerTool(
    "escribir_en_nota",
    {
      description:
        "Añade texto, una imagen, una figura o un trazo libre a una nota, con control total sobre dónde y con qué " +
        "tamaño se pinta. No es instantáneo: la tablet lo descarga y lo pinta la próxima vez que abra esa nota o la " +
        "app. Usos típicos: añadir el enunciado de un ejercicio, completar algo que falta, señalar un error (por " +
        "ejemplo en rojo), o corregir ejercicios poniendo una 'cruz' o un 'tick' junto a cada uno.\n" +
        "Coordenadas: (0,0) es la esquina superior izquierda de la página y las unidades crecen hacia la derecha y " +
        "hacia abajo. Una hoja A4 vertical mide unas 1240x1754 unidades (otros tamaños son proporcionales); mira la " +
        "imagen de la página con ver_nota/ultima_nota para calcular a ojo dónde poner cada cosa. Si no se indica x/y, " +
        "el contenido se coloca debajo de lo último que haya en la página. Para tablas usa crear_tabla, no las dibujes con líneas.",
      inputSchema: {
        id: z.string().describe("id de la nota"),
        usuario: z.string().describe(`Usuario de la tablet${NOMBRES}. Obligatorio, para saber en qué biblioteca escribir`),
        pagina: z.number().int().positive().optional().describe("Página donde añadir el contenido (1 = primera). Por defecto, la última. En una pizarra, las nuevas se crean con crear_paginas_pizarra"),
        x: z.number().optional().describe("Posición X donde empieza el contenido. Por defecto, el margen izquierdo"),
        y: z.number().optional().describe("Posición Y donde empieza el contenido. Por defecto, debajo de lo último que haya en la página"),
        color: z.string().optional().describe("Color en #rrggbb del texto, la figura o el trazo. Por defecto negro; usa un rojo como #d32f2f para señalar errores"),
        texto: z.string().optional().describe(
          "Texto a añadir; se pinta con una fuente normal (sans-serif). Puede llevar fórmulas LaTeX (KaTeX, con mhchem " +
          "para química) entre $...$ o \\(...\\) en línea y $$...$$ o \\[...\\] aparte, p. ej. para copiar bien un enunciado: " +
          "entonces se pinta como imagen (ya no se puede editar como texto en la tablet) y la respuesta devuelve cómo ha quedado. " +
          "Los saltos de línea se respetan"
        ),
        tamano: z.number().positive().optional().describe("Tamaño de letra del texto. Por defecto, el tamaño medio del texto que ya haya en la nota (35 si el texto lleva LaTeX)"),
        ancho: z.number().positive().optional().describe("Ancho del texto (para forzar el salto de línea) o de la imagen. Por defecto se ajusta al ancho de la página o de la imagen original"),
        imagenBase64: z.string().optional().describe("Imagen (PNG o JPEG) en base64 para añadir, en vez de texto, figura o trazo"),
        imagenTipo: z.enum(["image/png", "image/jpeg"]).optional().describe("Tipo de imagenBase64; por defecto image/png"),
        imgId: z.string().optional().describe("Figura recortada con recortar_pdf (\"img:xxxx\") para añadir como imagen, en vez de imagenBase64. Por defecto sale a su tamaño real en el PDF"),
        alto: z.number().positive().optional().describe("Alto de la imagen. Si solo se da ancho o alto, se escala manteniendo la proporción original"),
        figura: z.enum(figuras).optional().describe(
          "Dibuja una figura hecha de líneas rectas en vez de texto, imagen o trazo: " +
          "cruz y tick para corregir ejercicios (incorrecto/correcto), linea, linea_discontinua, flecha, " +
          "rectangulo, elipse y triangulo (todos dentro del rectángulo (x,y)-(x1,y1)), y ejes_2d/ejes_3d para dibujar " +
          "unos ejes de coordenadas en ese mismo rectángulo"
        ),
        x1: z.number().optional().describe("Segunda esquina del rectángulo donde se dibuja 'figura', junto con x,y como primera esquina. Por defecto, un cuadrado pequeño desde (x,y)"),
        y1: z.number().optional().describe("Segunda esquina del rectángulo donde se dibuja 'figura'; ver x1"),
        grosor: z.number().positive().optional().describe("Grosor del trazo de 'figura' o 'puntos'. Por defecto 6"),
        puntos: z.array(z.number()).min(4).optional().describe(
          "Trazo libre en vez de texto, imagen o figura: lista plana [x0,y0,x1,y1,x2,y2,...] de al menos dos puntos " +
          "que se unen con líneas rectas, para dibujar cualquier forma que no esté entre las de 'figura'"
        ),
      },
    },
    async ({ id, usuario, pagina, x, y, color, texto: contenidoTexto, tamano, ancho, imagenBase64, imagenTipo, imgId, alto, figura, x1, y1, grosor, puntos }) => {
      if (imgId && !imagenBase64) {
        const recorte = await recortes.leerImagen(imgId);
        if (!recorte) return { content: [mensaje(`No existe la imagen ${imgId}`)], isError: true };
        imagenBase64 = recorte.png.toString("base64");
        imagenTipo = "image/png";
        // 1240 unidades = 210 mm de ancho de hoja
        if (!ancho && !alto) ancho = (recorte.meta.anchoMm * 1240) / 210;
      }
      if (!contenidoTexto && !imagenBase64 && !figura && !puntos) {
        return { content: [mensaje("Falta texto, imagen, figura o puntos que añadir")], isError: true };
      }
      if (puntos && puntos.length % 2 !== 0) return { content: [mensaje("puntos debe tener un número par de valores (pares x,y)")], isError: true };
      const meta = await almacen.leer(usuario, id);
      if (!meta) return { content: [mensaje("No existe esa nota")], isError: true };
      const item = { pagina: pagina ?? null, x: x ?? null, y: y ?? null };
      let vistaPrevia = [];
      if (contenidoTexto && apuntes.tieneLatex(contenidoTexto)) {
        // La tablet no sabe pintar LaTeX: se manda ya renderizado como imagen, con su tamaño en unidades de página
        const colorCss = /^#[0-9a-f]{6}$/i.test(color ?? "") ? color : "#000000";
        const { png, ancho: anchoPng, alto: altoPng, avisos } = await apuntes.textoAPng({ texto: contenidoTexto, tamano: tamano ?? 35, ancho: ancho ?? 1090, color: colorCss });
        item.tipo = "imagen";
        item.datos = png.toString("base64");
        item.mimeType = "image/png";
        item.ancho = anchoPng;
        item.alto = altoPng;
        item.borrable = true;
        vistaPrevia = [mensaje(`Así se pintará (${Math.round(anchoPng)}x${Math.round(altoPng)} unidades de página):${textoAvisos(avisos)}`), { type: "image", data: item.datos, mimeType: "image/png" }];
      } else if (contenidoTexto) {
        item.tipo = "texto";
        item.contenido = contenidoTexto;
        item.color = color ?? "#000000";
        item.tamano = tamano ?? null;
        item.ancho = ancho ?? null;
      } else if (imagenBase64) {
        item.tipo = "imagen";
        item.datos = imagenBase64;
        item.mimeType = imagenTipo ?? "image/png";
        item.ancho = ancho ?? null;
        item.alto = alto ?? null;
      } else if (figura) {
        item.tipo = "figura";
        item.figura = figura;
        item.color = color ?? "#000000";
        item.x1 = x1 ?? null;
        item.y1 = y1 ?? null;
        item.grosor = grosor ?? null;
      } else {
        item.tipo = "trazo";
        item.puntos = puntos;
        item.color = color ?? "#000000";
        item.grosor = grosor ?? null;
      }
      await almacen.anadirContenido(usuario, id, item);
      return { content: [mensaje(`Añadido a "${almacen.rutaTexto(meta)}". Se pintará en la tablet la próxima vez que sincronice.`), ...vistaPrevia] };
    }
  );

  servidor.registerTool(
    "crear_tabla",
    {
      description:
        "Añade a una nota o pizarra una tabla interactiva, que en la tablet se mueve, se escala y crece con sus botones de añadir " +
        "fila y columna. Tipos:\n" +
        "- verdad: tabla de la verdad. Con las variables (1 a 4) salen todas las combinaciones, en el orden VVV, VVF, VFV… FFF; las " +
        "columnas de las fórmulas quedan en blanco y el usuario pone V o F tocando cada celda.\n" +
        "- procesos: planificación de CPU (FCFS, SJF, SRTF, Round Robin, prioridades…). Una fila por proceso con su llegada y su " +
        "ráfaga, y una columna por unidad de tiempo, con un color por proceso. El usuario la rellena tocando: letra del proceso = ejecuta, guion = espera, " +
        "E/S = entrada/salida, vacía = no ha llegado o ya ha terminado. Pon el enunciado aparte (algoritmo, quantum, si es expropiativo, criterio de " +
        "desempate y a qué columna corresponde cada llegada) con escribir_en_nota, encima de la tabla.\n" +
        "- libre: tabla normal, en blanco para escribir a mano o con el texto que le des.\n" +
        "Para corregir lo que ha rellenado el usuario, usa ver_nota: las celdas vienen exactas en el texto, además de en la imagen. " +
        "No le des la solución al ponerle un ejercicio; para enseñar una tabla ya resuelta están valores y solucion.\n" +
        "Coordenadas como en escribir_en_nota: una hoja A4 mide 1240x1754. Aparece cuando la tablet sincroniza. Necesita la app v70 o posterior (v71 para la E/S).\n" +
        "Para un ejercicio maquetado, con el enunciado y la tabla en la misma hoja, mejor crear_apuntes con un tabla-interactiva (ver guia_apuntes).",
      inputSchema: {
        id: z.string().describe("id de la nota o pizarra"),
        usuario: z.string().describe(`Usuario de la tablet${NOMBRES}`),
        tipo: z.enum(tablas.TIPOS),
        pagina: z.number().int().positive().optional().describe("Página (1 = primera). Por defecto, la última"),
        x: z.number().optional().describe("Posición X de la esquina superior izquierda. Por defecto, el margen izquierdo"),
        y: z.number().optional().describe("Posición Y. Por defecto, debajo de lo último que haya en la página"),
        altoFila: z.number().min(20).max(300).optional().describe("Alto de cada fila en unidades; la letra va en proporción. Por defecto 50 (60 en las libres). En una hoja, si la tabla no cabe a lo ancho se reduce entera"),
        color: z.string().regex(/^#[0-9a-f]{6}$/i).optional().describe("Color de las líneas y los datos en #rrggbb. Por defecto negro"),
        variables: z.array(z.string().min(1)).max(tablas.MAX_VARIABLES).optional().describe("verdad: nombres de las variables, p. ej. [\"p\", \"q\", \"r\"]"),
        formulas: z.array(z.string()).max(12).optional().describe("verdad: una columna por fórmula, en texto con símbolos Unicode (sin LaTeX), p. ej. [\"p ∧ q\", \"(p ∧ q) → ¬r\"]. Sin ellas, una columna sin título"),
        valores: z.array(z.string()).optional().describe("verdad, solo para darla resuelta: por cada fórmula, sus V y F de arriba abajo, p. ej. [\"VFFF\"]"),
        procesos: z.array(z.object({
          nombre: z.string().min(1).max(4).describe("Corto, p. ej. A o P1"),
          llegada: z.number().int().min(0),
          rafaga: z.number().int().min(1).optional().describe("Tiempo de CPU, si no hace E/S"),
          fases: z.array(z.number().int().min(1)).max(9).optional().describe("Si hace E/S, en vez de rafaga: CPU, E/S, CPU… p. ej. [3, 2, 4]. Obliga a dar instantes"),
          prioridad: z.number().int().optional(),
          color: z.string().regex(/^#[0-9a-f]{6}$/i).optional().describe("#rrggbb. Por defecto, uno distinto por proceso"),
        })).max(20).optional().describe("procesos: los del ejercicio"),
        instantes: z.number().int().min(1).max(100).optional().describe("procesos: cuántas columnas de tiempo. Por defecto, las justas hasta que acaban todos"),
        primerInstante: z.number().int().min(0).max(1).optional().describe("procesos: número de la primera columna de tiempo. Por defecto 1"),
        solucion: z.array(z.string()).optional().describe("procesos, solo para darla resuelta: por cada proceso, un carácter por columna: X ejecuta, - espera, E entrada/salida, espacio vacía. P. ej. [\"XXX\", \" --XX\"]"),
        cabecera: z.array(z.string()).optional().describe("libre: títulos de las columnas"),
        filas: z.array(z.array(z.string())).optional().describe("libre: contenido por filas, sin la cabecera; deja \"\" en lo que haya que rellenar"),
        numFilas: z.number().int().min(1).max(100).optional().describe("libre: filas en total, sin contar la cabecera (las que falten van en blanco)"),
        numColumnas: z.number().int().min(1).max(100).optional().describe("libre: columnas en total"),
      },
    },
    async ({ id, usuario, pagina, x, y, altoFila, color, ...datos }) => {
      try {
        const meta = await almacen.leer(usuario, id);
        if (!meta) throw new Error("No existe esa nota para ese usuario");
        const tabla = { ...tablas.crear(datos), altoFila: altoFila ?? (datos.tipo === "libre" ? 60 : 50) };
        await almacen.anadirContenido(usuario, id, { tipo: "tabla", pagina: pagina ?? null, x: x ?? null, y: y ?? null, color: color ?? "#1d1d1f", tabla });
        const version = Number((await almacen.ultimaConsultaApuntes(usuario))?.version);
        const aviso = version && version < almacen.VERSION_TABLAS
          ? `\n\nOJO: la tablet tiene la versión ${version} de la app, que no sabe pintar tablas. Queda en cola hasta que se actualice (Ajustes → Buscar actualización).`
          : "";
        return { content: [mensaje(`Tabla añadida a "${almacen.rutaTexto(meta)}" (${tabla.celdas.length * tabla.altoFila} unidades de alto como mucho). Se pintará cuando la tablet sincronice.${aviso}\n\n${tablas.comoTexto(tabla)}`)] };
      } catch (e) {
        return fallo(e);
      }
    }
  );

  const camposMaquetacion = {
    html: z.string().describe("Contenido del <body> en HTML, usando el kit de apuntes (ver guia_apuntes)"),
    css: z.string().optional().describe("CSS extra: sobrescribe variables (:root { --acento: ... }) o añade reglas propias"),
    tema: z.enum(apuntes.TEMAS).optional().describe("Estilo base. Por defecto pastel"),
    papel: z.enum(apuntes.PAPELES).optional().describe("Fondo del papel. Por defecto el del tema"),
    tamano: z.enum(Object.keys(apuntes.TAMANOS)).optional().describe("Tamaño de página. Por defecto A4"),
    margen: z.number().min(0).max(40).optional().describe("Margen en mm. Por defecto 15"),
    fuentes: z.array(z.string()).optional().describe("Familias extra de Google Fonts, por nombre"),
    pie: z.boolean().optional().describe("Pie con título y número de página. Por defecto true"),
    diagramasAMano: z.boolean().optional().describe("Diagramas Mermaid con estilo dibujado a mano. Por defecto según el tema"),
  };

  const camposPizarra = {
    pagina: z.number().int().positive().optional().describe("Solo en pizarras: página donde pegar los apuntes (1 = primera). Por defecto, la última. Las nuevas se crean con crear_paginas_pizarra"),
    x: z.number().optional().describe("Solo en pizarras: posición X donde pegar los apuntes. Por defecto, el margen izquierdo"),
    y: z.number().optional().describe("Solo en pizarras: posición Y donde pegarlos. Por defecto, debajo de lo último que haya"),
    ancho: z.number().positive().optional().describe("Solo en pizarras: ancho en unidades (una hoja A4 son 1240). Por defecto, el ancho útil de la página elegida en tamano"),
  };

  const imagenesDe = async (pdf, desde, maximo) => {
    const { total, imagenes } = await apuntes.pdfAPng(pdf, { desde, maximo });
    return {
      total,
      contenido: imagenes.flatMap(({ numero, png }) => [mensaje(`Página ${numero} de ${total}`), { type: "image", data: png.toString("base64"), mimeType: "image/png" }]),
    };
  };
  const textoAvisos = avisos => (avisos.length ? `\n\nAvisos (revísalos):\n- ${[...new Set(avisos)].join("\n- ")}` : "");

  const avisoTablas = async (usuario, tablas) => {
    if (!tablas.length) return "";
    const version = Number((await almacen.ultimaConsultaApuntes(usuario))?.version);
    return `\n\nTablas interactivas: ${tablas.length}. En la imagen se ve su hueco; la tabla la pinta la tablet encima.` +
      (version && version < almacen.VERSION_TABLAS_APUNTES
        ? ` OJO: la tablet tiene la versión ${version} de la app y hace falta la ${almacen.VERSION_TABLAS_APUNTES}: esto espera en cola hasta que se actualice (Ajustes → Buscar actualización).`
        : "");
  };

  servidor.registerTool(
    "guia_apuntes",
    {
      description: "Guía del kit para maquetar apuntes con crear_apuntes: temas, papeles, cajas, rotulador, subrayados y círculos a mano, post-its, diagramas, fórmulas, gráficas, dibujos y un ejemplo. Léela antes de crear apuntes.",
      inputSchema: {},
    },
    async () => ({ content: [mensaje(await fs.readFile(new URL("./guiaApuntes.md", import.meta.url), "utf8"))] })
  );

  servidor.registerTool(
    "previsualizar_apuntes",
    {
      description:
        "Maqueta unos apuntes (igual que crear_apuntes) pero no los envía a la tablet: devuelve las páginas como imágenes y los " +
        "avisos (fórmulas o diagramas con errores, imágenes que no cargan). Úsalo para revisar y pulir el diseño antes de crearlos.",
      inputSchema: {
        ...camposMaquetacion,
        titulo: z.string().optional().describe("Título (sale en el pie de página)"),
        desde: z.number().int().positive().optional().describe("Primera página a devolver. Por defecto 1"),
        paginas: z.number().int().positive().max(8).optional().describe("Cuántas páginas devolver como imagen. Por defecto 4"),
        pizarra: z.boolean().optional().describe("Muestra cómo quedaría pegado en una pizarra (una sola imagen, sin papel ni pie) en vez de como páginas"),
        ancho: camposPizarra.ancho,
      },
    },
    async entrada => {
      if (entrada.pizarra) {
        const { png, ancho, alto, avisos } = await maquetar(entrada, o => apuntes.apuntesAPng(o, entrada.ancho, { dibujarTablas: true }));
        return {
          content: [mensaje(`${Math.round(ancho)}x${Math.round(alto)} unidades de pizarra.${textoAvisos(avisos)}`), { type: "image", data: png.toString("base64"), mimeType: "image/png" }],
        };
      }
      const { pdf, avisos } = await maquetar(entrada, o => apuntes.renderizarPdf(o, { dibujarTablas: true }));
      const { total, contenido } = await imagenesDe(pdf, entrada.desde ?? 1, entrada.paginas ?? 4);
      return { content: [mensaje(`${total} página(s).${textoAvisos(avisos)}`), ...contenido] };
    }
  );

  servidor.registerTool(
    "crear_apuntes",
    {
      description:
        "Crea unos apuntes maquetados (HTML + el kit de estilos: temas, colores, tipografías, rotulador, subrayados y círculos a " +
        "mano, cajas, post-its, diagramas Mermaid, fórmulas KaTeX, gráficas, funciones y dibujos) y los manda a la tablet como " +
        "una nota nueva cuyas páginas llevan ese PDF de fondo, para escribir encima con el lápiz. Con notaId, las páginas se " +
        "añaden al final de esa nota en vez de crear una. Si notaId es una pizarra infinita, los apuntes se pegan en ella como " +
        "una imagen (sin papel de fondo ni pie), debajo de lo último que haya o en x/y: útil para copiar enunciados con buen " +
        "formato. Los ejercicios pueden llevar tablas que el usuario rellena tocando, como la de planificación de procesos (tabla-interactiva, en la guía). Llama antes a guia_apuntes y revisa el resultado con " +
        "previsualizar_apuntes. No es instantáneo: la nota aparece cuando la tablet sincroniza (al abrir la app o volver a la biblioteca).",
      inputSchema: {
        usuario: z.string().describe(`Usuario de la tablet${NOMBRES}`),
        titulo: z.string().describe("Título de la nota"),
        carpeta: z.string().optional().describe("Carpeta donde crearla, con subcarpetas separadas por / (p. ej. \"Universidad/Física\"); se crean si no existen. Por defecto, la raíz"),
        notaId: z.string().optional().describe("Si se indica, añade las páginas al final de esa nota en vez de crear una nueva (en una pizarra, las pega como imagen)"),
        ...camposPizarra,
        ...camposMaquetacion,
      },
    },
    async entrada => {
      const usuario = almacen.limpiarUsuario(entrada.usuario);
      const destino = entrada.notaId ? await almacen.leer(usuario, entrada.notaId) : null;
      if (entrada.notaId && !destino) {
        return { content: [mensaje("No existe esa nota para ese usuario")], isError: true };
      }
      if (destino?.tipo === "pizarra") {
        const { png, ancho, alto, avisos, tablas } = await maquetar(entrada, o => apuntes.apuntesAPng(o, entrada.ancho));
        await almacen.anadirContenido(usuario, destino.id, {
          pagina: entrada.pagina ?? null, x: entrada.x ?? null, y: entrada.y ?? null,
          tipo: "imagen", datos: png.toString("base64"), mimeType: "image/png", ancho, alto, borrable: true, tablas,
        });
        return {
          content: [
            mensaje(`Pegado en la pizarra "${almacen.rutaTexto(destino)}" (${Math.round(ancho)}x${Math.round(alto)} unidades). Se pintará en la tablet la próxima vez que sincronice.${await avisoTablas(usuario, tablas)}${textoAvisos(avisos)}`),
            { type: "image", data: png.toString("base64"), mimeType: "image/png" },
          ],
        };
      }
      const { pdf, avisos, tablas } = await maquetar(entrada, apuntes.renderizarPdf);
      const { total, contenido } = await imagenesDe(pdf, 1, 1);
      const carpeta = (entrada.carpeta ?? "").split("/").map(c => c.trim()).filter(Boolean);
      const apunte = await almacen.guardarApunte(
        usuario,
        { titulo: entrada.titulo, carpeta, notaId: entrada.notaId ?? null, paginas: total, avisos: [...new Set(avisos)].slice(0, 20), tablas },
        pdf
      );
      const donde = entrada.notaId ? "se añadirán al final de la nota indicada" : `se creará la nota "${[...carpeta, entrada.titulo].join(" / ")}"`;
      const consulta = await almacen.ultimaConsultaApuntes(usuario);
      const aviso = consulta
        ? ""
        : `\n\nOJO: la tablet de ${usuario} nunca ha consultado los apuntes pendientes, así que probablemente tiene una versión de la app anterior a la 55, que no sabe recibirlos. Hay que actualizarla (Ajustes → Buscar actualización); el apunte queda en cola y llegará después.`;
      return {
        content: [mensaje(`Apuntes en cola (id ${apunte.apunteId}, ${total} página(s)): ${donde} en cuanto la tablet de ${usuario} sincronice. Con estado_apuntes puedes comprobar si ha llegado.${aviso}${await avisoTablas(usuario, tablas)}${textoAvisos(avisos)}`), ...contenido],
      };
    }
  );

  servidor.registerTool(
    "crear_pizarra",
    {
      description:
        "Crea una pizarra infinita vacía en la tablet y devuelve su notaId, que ya se puede usar en escribir_en_nota y en " +
        "crear_apuntes (notaId) para pegar enunciados, figuras o apuntes: todo se aplica en orden cuando la tablet sincroniza " +
        "(al abrir la app o volver a la biblioteca). Necesita la app v62 o posterior.",
      inputSchema: {
        usuario: z.string().describe(`Usuario de la tablet${NOMBRES}`),
        titulo: z.string().describe("Título de la pizarra"),
        carpeta: z.string().optional().describe("Carpeta, con subcarpetas separadas por / (p. ej. \"Universidad/Física\"); se crean si no existen. Por defecto, la raíz"),
        fondo: z.enum(["blanco", "rayas", "cuadricula", "puntos"]).optional().describe("Fondo. Por defecto blanco (liso)"),
      },
    },
    async ({ usuario, titulo, carpeta, fondo }) => {
      const ruta = (carpeta ?? "").split("/").map(c => c.trim()).filter(Boolean);
      const notaId = await almacen.crearNotaPendiente(usuario, { titulo, carpeta: ruta, tipo: "pizarra", fondo: fondo ?? "blanco" });
      return {
        content: [mensaje(
          `notaId: ${notaId}\nPizarra "${[...ruta, titulo].join(" / ")}" en cola para la tablet de ${almacen.limpiarUsuario(usuario)}. ` +
            "Ya puedes añadirle contenido con escribir_en_nota o crear_apuntes (notaId); aparecerá cuando la tablet sincronice."
        )],
      };
    }
  );

  servidor.registerTool(
    "crear_paginas_pizarra",
    {
      description:
        "Añade páginas en blanco al final de una pizarra (cada una es un lienzo infinito independiente) y devuelve sus números, " +
        "que ya se pueden usar en 'pagina' de escribir_en_nota y crear_apuntes. Sirve también para una pizarra recién creada con " +
        "crear_pizarra, que empieza con una página. Aparecen cuando la tablet sincroniza. Necesita la app v65 o posterior.",
      inputSchema: {
        usuario: z.string().describe(`Usuario de la tablet${NOMBRES}`),
        notaId: z.string().describe("id de la pizarra"),
        cantidad: z.number().int().min(1).max(30).optional().describe("Cuántas páginas añadir. Por defecto 1"),
      },
    },
    async ({ usuario, notaId, cantidad }) => {
      const meta = await almacen.leer(usuario, notaId);
      if (!meta) return fallo(new Error("No existe esa nota para ese usuario"));
      if (meta.tipo !== "pizarra") return fallo(new Error("Esa nota no es una pizarra: para añadirle páginas usa crear_apuntes con notaId"));
      const numeros = await almacen.crearPaginas(usuario, notaId, cantidad ?? 1);
      const version = Number((await almacen.ultimaConsultaApuntes(usuario))?.version);
      const aviso = version && version < 65
        ? `\n\nOJO: la tablet tiene la versión ${version} de la app, que no sabe crear páginas vacías. Hay que actualizarla (Ajustes → Buscar actualización) antes de que sincronice.`
        : "";
      return { content: [mensaje(`Páginas nuevas en "${almacen.rutaTexto(meta)}": ${numeros.join(", ")}. Aparecerán cuando la tablet sincronice.${aviso}`)] };
    }
  );

  const campoPdf = z.string().describe("pdfId que devolvió subir_pdf (\"pdf:xxxx\")");
  const porcentaje = z.number().min(0).max(100);

  servidor.registerTool(
    "subir_pdf",
    {
      description:
        "FILE REFERENCES: to upload a file you can read here, don't type its base64; set base64Content to a file reference, " +
        "sha256:<64 lowercase hex>:<its absolute path, with / between folders>. The app fills in the file's content once the " +
        "user approves the call.\n" +
        "Sube un PDF (hoja de problemas, apuntes de clase, examen…) al servidor para ver sus páginas y recortar figuras con " +
        "ver_pagina_pdf y recortar_pdf. Se sube una sola vez: si ya estaba, devuelve el mismo pdfId (mira antes listar_recortes). " +
        "Si el PDF está en tu entorno (adjuntado por el usuario o descargado), pasa base64Content como referencia de archivo " +
        "(ver arriba) y el nombre. Si está en el Google Drive del usuario, driveId (id o enlace; con buscar_en_drive lo " +
        "encuentras): se lee con su cuenta, aunque sea privado. Si no, una url: un enlace de descarga temporal de Dropbox (download_link del conector de " +
        "Dropbox, sirve para archivos privados), un enlace de compartir de Dropbox o cualquier url directa. Nunca escribas el " +
        "base64 a mano.",
      inputSchema: {
        base64Content: z.string().optional().describe(
          "El PDF: referencia de archivo sha256:<64 hex en minúsculas>:<ruta absoluta> (la app la cambia por el contenido) o, si no hay más remedio, su base64"
        ),
        driveId: z.string().optional().describe("Id o enlace de un archivo del Google Drive del usuario (privado o no). Los Docs/Slides de Google se exportan a PDF"),
        url: z.string().url().optional().describe("URL del PDF, si no se da base64Content"),
        base64: z.string().optional().describe("Obsoleto: usa base64Content"),
        nombre: z.string().optional().describe("Nombre para reconocerlo luego, p. ej. \"FF Tema 2 problemas\". Por defecto, el del archivo"),
      },
    },
    async ({ url, driveId, base64Content, base64, nombre }) => {
      try {
        const contenido = base64Content ?? base64;
        // Si la app no ha sustituido la referencia, llega tal cual: mejor un error claro que "no es un PDF"
        const referencia = contenido?.trim().match(/^sha256:[0-9a-f]{64}:(.+)$/i);
        if (referencia) {
          return fallo(new Error(
            `La referencia de archivo ha llegado sin resolver (${referencia[1]}): este cliente no rellena el contenido. ` +
              "Usa una url (p. ej. download_link de Dropbox) o súbelo con curl a /notas/api/pdfs."
          ));
        }
        const pdf = await recortes.subirPdf({ url, driveId, base64: contenido, nombre });
        return {
          content: [mensaje(
            `${pdf.yaExistia ? "Ya estaba subido" : "Subido"}: ${pdf.pdfId} · "${pdf.nombre}" · ${pdf.paginas} página(s) de ${pdf.anchoMm}x${pdf.altoMm} mm.\n` +
              "Siguiente paso: ver_pagina_pdf para ver una página con la rejilla de coordenadas (o buscar_en_pdf para encontrar un problema por su texto)."
          )],
        };
      } catch (e) {
        return fallo(e);
      }
    }
  );

  servidor.registerTool(
    "buscar_en_drive",
    {
      description: "Busca PDF en el Google Drive del usuario por nombre (y opcionalmente por carpeta), con su driveId para subir_pdf. Funciona con archivos privados si el Drive está conectado (conectar_drive).",
      inputSchema: {
        nombre: z.string().describe("Parte del nombre del archivo, p. ej. \"Tema 2\""),
        carpeta: z.string().optional().describe("Parte del nombre de la carpeta donde está, p. ej. \"Prácticas de Problemas\""),
      },
    },
    async ({ nombre, carpeta }) => {
      try {
        const archivos = await drive.buscarPdfs(nombre, carpeta);
        return {
          content: [mensaje(archivos.length
            ? archivos.map(a => `- ${a.name} · driveId ${a.id} · ${Math.round((a.size ?? 0) / 1024)} KB · ${a.modifiedTime.slice(0, 10)}`).join("\n")
            : "No hay PDF con ese nombre en el Drive.")],
        };
      } catch (e) {
        return fallo(e);
      }
    }
  );

  servidor.registerTool(
    "conectar_drive",
    {
      description: "Estado de la conexión con el Google Drive del usuario y, si no está conectado o hay que renovarla, un enlace para que el usuario dé permiso de solo lectura desde su navegador (caduca en 15 minutos).",
      inputSchema: { renovar: z.boolean().optional().describe("Da un enlace nuevo aunque ya esté conectado") },
    },
    async ({ renovar }) => {
      try {
        const e = await drive.estado();
        if (e.conectado && !renovar) return { content: [mensaje(`Drive conectado (${e.email ?? "cuenta desconocida"}), solo lectura.`)] };
        return { content: [mensaje(`Pide al usuario que abra este enlace y acepte el permiso de lectura de su Drive:\n${drive.urlConexion()}`)] };
      } catch (e) {
        return fallo(e);
      }
    }
  );

  servidor.registerTool(
    "ver_pagina_pdf",
    {
      description:
        "Imagen de una página de un PDF subido con una rejilla de coordenadas encima, en % de la página: X (líneas rojas, " +
        "etiquetas arriba y abajo) de 0 a 100 de izquierda a derecha, Y (líneas azules, etiquetas a los lados) de 0 a 100 de " +
        "arriba abajo. Úsala para decidir la zona exacta de recortar_pdf. Con x0..y1 amplías solo esa zona (la rejilla se hace " +
        "más fina y sigue en % de la página entera), útil para ajustar el recorte al milímetro.",
      inputSchema: {
        pdfId: campoPdf,
        pagina: z.number().int().positive().describe("Página (1 = primera)"),
        x0: porcentaje.optional().describe("Zona a ampliar, en % de la página (opcional)"),
        y0: porcentaje.optional(),
        x1: porcentaje.optional(),
        y1: porcentaje.optional(),
      },
    },
    async ({ pdfId, pagina, x0, y0, x1, y1 }) => {
      try {
        const zona = [x0, y0, x1, y1].every(v => v !== undefined) ? [x0, y0, x1, y1] : null;
        const { png, total, paso, meta } = await recortes.verPagina(pdfId, pagina, zona);
        return {
          content: [
            mensaje(`"${meta.nombre}", página ${pagina} de ${total}${zona ? ` (zona x ${x0}–${x1} %, y ${y0}–${y1} %)` : ""}. Rejilla cada ${paso} % (etiquetas cada ${paso * 2} %).`),
            imagenPng(png),
          ],
        };
      } catch (e) {
        return fallo(e);
      }
    }
  );

  servidor.registerTool(
    "buscar_en_pdf",
    {
      description: "Busca un texto (p. ej. \"Problema 12\" o una frase del enunciado) en un PDF subido y dice en qué páginas está y en qué posición (en %, la misma que la rejilla de ver_pagina_pdf). Solo funciona si el PDF tiene texto (no escaneado).",
      inputSchema: { pdfId: campoPdf, texto: z.string().min(1) },
    },
    async ({ pdfId, texto }) => {
      try {
        const encontrados = await recortes.buscar(pdfId, texto);
        return {
          content: [mensaje(encontrados.length
            ? encontrados.map(r => `- página ${r.pagina}, x ${r.x} %, y ${r.y} %`).join("\n")
            : "No aparece (o el PDF es escaneado y no tiene texto): mira las páginas con ver_pagina_pdf.")],
        };
      } catch (e) {
        return fallo(e);
      }
    }
  );

  servidor.registerTool(
    "recortar_pdf",
    {
      description:
        "Recorta una zona de una página de un PDF subido (coordenadas en % de la página, como la rejilla de ver_pagina_pdf) y " +
        "la guarda como imagen reutilizable. Devuelve un imgId (\"img:xxxx\") y una vista previa: compruébala y, si se ha " +
        "comido algo o sobra margen, recorta otra vez. Si la figura es vectorial se guarda en SVG (nítida a cualquier zoom); " +
        "si el PDF es escaneado, en PNG. Para usarla en crear_apuntes o previsualizar_apuntes: <img src=\"img:xxxx\" " +
        "style=\"width:45%\"> (sin ancho sale a su tamaño real en el PDF). También vale en CSS (url(img:xxxx)) y en " +
        "escribir_en_nota (imgId). El mismo imgId sirve en todas las notas.",
      inputSchema: {
        pdfId: campoPdf,
        pagina: z.number().int().positive().describe("Página (1 = primera)"),
        x0: porcentaje.describe("Borde izquierdo, en % del ancho de la página"),
        y0: porcentaje.describe("Borde superior, en % del alto de la página"),
        x1: porcentaje.describe("Borde derecho"),
        y1: porcentaje.describe("Borde inferior"),
        dpi: z.number().min(72).max(600).optional().describe("Resolución del PNG (y de la vista previa). Por defecto 200"),
        fondoTransparente: z.boolean().optional().describe("Sin fondo blanco, para que encaje sobre cualquier papel. Por defecto true"),
        formato: z.enum(["auto", "svg", "png"]).optional().describe("auto (por defecto): SVG si la figura es vectorial, si no PNG"),
        nombre: z.string().optional().describe("Descripción para encontrarla luego, p. ej. \"FF T2 problema 12: esfera con cavidad\""),
      },
    },
    async entrada => {
      try {
        const r = await recortes.recortar(entrada);
        return {
          content: [
            mensaje(
              `${r.imgId} · ${r.formato.toUpperCase()} · ${r.anchoMm}x${r.altoMm} mm (página ${r.pagina} de "${r.pdf}").\n` +
                `Úsalo así: <img src="${r.imgId}" style="width:45%">\nVista previa:`
            ),
            imagenPng(r.png),
          ],
        };
      } catch (e) {
        return fallo(e);
      }
    }
  );

  servidor.registerTool(
    "listar_recortes",
    {
      description: "PDF subidos y figuras recortadas de ellos (imgId, de qué PDF y página, zona, tamaño y nombre), las más recientes primero. Mira aquí antes de subir o recortar algo que quizá ya existe.",
      inputSchema: { pdfId: z.string().optional().describe("Solo los de este PDF") },
    },
    async ({ pdfId }) => {
      const { pdfs, imagenes } = await recortes.listar(pdfId);
      const lineas = [
        pdfs.length ? `PDF (${pdfs.length}):` : "No hay PDF subidos.",
        ...pdfs.map(p => `- ${p.pdfId} · "${p.nombre}" · ${p.paginas} pág.`),
        imagenes.length ? `\nRecortes (${imagenes.length}):` : "\nNo hay recortes.",
        ...imagenes.map(i => `- ${i.imgId} · ${i.nombre ? `"${i.nombre}" · ` : ""}${i.pdf} p.${i.pagina} [${i.zona.join(", ")}] · ${i.formato} · ${i.anchoMm}x${i.altoMm} mm`),
      ];
      return { content: [mensaje(lineas.join("\n"))] };
    }
  );

  servidor.registerTool(
    "estado_apuntes",
    {
      description:
        "Apuntes creados con crear_apuntes (y pizarras de crear_pizarra) que la tablet aún no ha recibido (si uno ya no aparece, es que llegó), con el " +
        "error que haya informado la tablet al aplicarlos y los avisos de la maquetación (fórmulas rotas, imágenes img: que no existen), y cuándo y con qué versión de la app consultó la tablet por última vez.",
      inputSchema: { usuario: z.string().describe(`Usuario de la tablet${NOMBRES}`) },
    },
    async ({ usuario }) => {
      const fecha = ts => new Date(ts).toLocaleString("es-ES", { timeZone: "Europe/Madrid" });
      const consulta = await almacen.ultimaConsultaApuntes(usuario);
      const pendientes = await almacen.listarApuntes(usuario);
      const lineas = [
        consulta
          ? `Última consulta de la tablet: ${fecha(consulta.ts)} (app v${consulta.version ?? "55"})`
          : "La tablet nunca ha consultado los apuntes: tiene una app anterior a la v55 y hay que actualizarla (Ajustes → Buscar actualización).",
        pendientes.length ? `Pendientes (${pendientes.length}):` : "No hay apuntes pendientes: todos han llegado a la tablet.",
        ...pendientes.map(a =>
          `- ${a.apunteId} · "${a.titulo}" · ${a.notaId ? `añadir a la nota ${a.notaId}` : [...a.carpeta, a.titulo].join(" / ")} · ${a.paginas} pág. · creado ${fecha(a.ts)}` +
          (a.error ? ` · ERROR en la tablet (${a.intentos} intento(s), último ${fecha(a.errorTs)}): ${a.error}` : "") +
          (a.avisos?.length ? `\n    Avisos al maquetarlo: ${a.avisos.join(" | ")}` : "")
        ),
      ];
      const nuevas = await almacen.listarNuevas(usuario);
      if (nuevas.length) {
        lineas.push(`Pizarras creadas con crear_pizarra que la tablet aún no ha creado (${nuevas.length}):`,
          ...nuevas.map(n => `- ${n.notaId} · ${[...n.carpeta, n.titulo].join(" / ")} · ${fecha(n.ts)}`));
      }
      return { content: [mensaje(lineas.join("\n"))] };
    }
  );

  return servidor;
}

export async function manejarMcp(req, res) {
  const servidor = crearServidor();
  const transporte = new StreamableHTTPServerTransport({ sessionIdGenerator: undefined });
  res.on("close", () => {
    transporte.close();
    servidor.close();
  });
  await servidor.connect(transporte);
  await transporte.handleRequest(req, res, req.body);
}
