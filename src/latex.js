import { Resvg } from "@resvg/resvg-js";
import MathJax from "mathjax";

const PX_POR_EX = 9;
const ZOOM = 4;
export const PIXELES_POR_EX = PX_POR_EX * ZOOM;

let motor;

async function iniciar() {
  motor ??= MathJax.init({
    loader: { load: ["input/tex-full", "output/svg"] },
    svg: { fontCache: "none" },
  });
  return motor;
}

/** Compila LaTeX y lo devuelve como PNG transparente en base64 */
export async function latexAPng(latex, color) {
  const mj = await iniciar();
  const svg = mj.startup.adaptor
    .innerHTML(mj.tex2svg(latex, { display: true }))
    .replaceAll("currentColor", color)
    // resvg no entiende las unidades ex que usa MathJax
    .replace(/(width|height)="(-?[\d.]+)ex"/g, (_, atributo, valor) => `${atributo}="${(valor * PX_POR_EX).toFixed(2)}"`);
  if (svg.includes('data-mml-node="merror"')) throw new Error(`LaTeX no válido: ${latex}`);
  return new Resvg(svg, { fitTo: { mode: "zoom", value: ZOOM } }).render().asPng().toString("base64");
}

const escaparTexto = t => t.replace(/[\\{}$&#%_^~]/g, c => (c === "\\" ? "\\textbackslash " : `\\${c}`));

/** Los pasos pueden venir en LaTeX o en texto plano */
export const pasoALatex = paso => (/\\[a-zA-Z]|[\^_{]/.test(paso) ? paso : `\\text{${escaparTexto(paso)}}`);
