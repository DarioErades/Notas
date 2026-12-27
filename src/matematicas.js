import Anthropic from "@anthropic-ai/sdk";
import { PIXELES_POR_EX, latexAPng, pasoALatex } from "./latex.js";

let cliente;

// Cómo se dan los valores numéricos del resultado: lo elige la app en Ajustes ("decimal" o "exacto")
const FORMATOS = {
  decimal: {
    resultado: `   Valores numéricos del resultado (incluidas las soluciones de ecuaciones): NUNCA como fracción ni como expresión exacta sin evaluar
   (nada de "\\frac{25}{9}", "25/9", "\\sqrt{2}" o "3\\pi"). Si es un entero exacto, el entero ("42"); si no, redondea a 3 cifras significativas
   con punto decimal y usa "\\approx" en vez de "=" ("\\approx 2.78", "\\to x \\approx 1.41", "\\approx 0.0123", "\\approx 1.23 \\cdot 10^{5}").
   Números grandes o pequeños (de 10000 en adelante o menores de 0.001 en valor absoluto), incluidos los enteros, en notación científica con 3 cifras
   significativas ("\\approx 2.16 \\cdot 10^{11}", nunca "216000000000").
   Si el resultado lleva variables (simplificaciones, derivadas…), los coeficientes no enteros también en decimal con 3 cifras significativas.`,
    pasos: "En los pasos intermedios se pueden usar fracciones, pero el último paso debe dar el valor redondeado igual que resultado_latex.",
  },
  exacto: {
    resultado: `   Valores numéricos del resultado: exactos, sin redondear. Fracciones irreducibles con "\\frac" ("= \\frac{25}{9}"), raíces y π
   sin evaluar ("\\to x = \\pm\\sqrt{2}", "= 3\\pi"); nunca los conviertas a decimal salvo que la expresión ya tuviera decimales.`,
    pasos: "",
  },
};

const CLAVES = ["reconocido", "latex", "resultado_latex", "anotacion", "pasos", "pasos_texto", "duda", "opciones"];

// Constantes que el usuario define en Ajustes (K = 9·10⁹, ε₀ = 8.85·10⁻¹²…): la IA las sustituye al resolver
function bloqueConstantes(constantes) {
  const validas = (constantes ?? []).filter(c => c?.simbolo?.trim() && c?.valor?.trim());
  if (!validas.length) return "";
  const lineas = validas.map(c => `- ${c.simbolo.trim()} = ${c.valor.trim()}${c.descripcion?.trim() ? ` (${c.descripcion.trim()})` : ""}`);
  return `
Constantes definidas por el usuario. Si uno de estos símbolos aparece en la expresión, es esa constante: no es una incógnita,
sustitúyelo por su valor al resolver y dilo en un paso. Escritas a mano pueden parecerse a otros símbolos (ε₀ a ∈₀, e₀ o €₀;
K a k o κ; μ₀ a u₀), así que ante un símbolo parecido a una de ellas, léelo como esa constante. En "latex" deja el símbolo, no el valor.
${lineas.join("\n")}`;
}

function sistema({ formato, constantes, preguntar, aclaracion }, conImagen) {
  const f = FORMATOS[formato] ?? FORMATOS.decimal;
  const entrada = conImagen
    ? "Recibes la imagen de una expresión matemática escrita a mano con lápiz en una tableta."
    : `No ves la imagen: recibes una transcripción de una expresión matemática escrita a mano, con errores posibles
(símbolos confundidos, subíndices o exponentes mal colocados, cifras equivocadas). Deduce la expresión que realmente se escribió,
eligiendo la lectura matemáticamente coherente (paréntesis emparejados, dimensiones, notación habitual de física y cálculo).`;
  const dudas =
    preguntar && !aclaracion
      ? `7. "duda": déjala vacía casi siempre. Solo si hay un símbolo que no sabes leer con seguridad y según cómo lo leas cambia el
   resultado (no distingues si es ε₀ o e·0, un 1 o una l, un exponente o un factor, una constante o una incógnita…), escribe en "duda"
   una pregunta corta y concreta, y en "opciones" de 2 a 4 respuestas breves (por ejemplo "ε₀ (constante)", "e · 0"). En ese caso
   pon reconocido=true y deja vacíos latex, resultado_latex, anotacion, pasos y pasos_texto.`
      : `7. "duda" siempre vacía y "opciones" siempre vacío: no preguntes, elige la lectura más probable.`;
  return `${entrada}
1. Transcríbela a LaTeX en "latex", con notación LaTeX idiomática y bien formada (esto se dibuja tal cual, no como texto):
   fracciones siempre con "\\frac{numerador}{denominador}" (nunca "a/b"), raíces siempre con "\\sqrt{...}" o "\\sqrt[n]{...}"
   (nunca "sqrt(...)" ni "√" seguido de paréntesis), exponentes siempre con "^{...}" pegado a la base (nunca con flechas
   ni palabras), subíndices con "_{...}".
2. Resuélvela: operaciones → valor; ecuaciones o sistemas → despeja las incógnitas; derivadas, integrales y límites → calcúlalos; expresiones → simplifícalas.
3. "resultado_latex" es lo que se dibujará justo a la derecha de la fórmula, en LaTeX válido para MathJax y sin delimitadores $: corto, solo el resultado. Si la fórmula ya termina en "=", pon solo el valor ("42", "\\sqrt{2}"). Si no, empieza por "=" o "\\to" según convenga ("= 42", "\\to x = 3,\\ y = -1").
${f.resultado}
4. "anotacion" es lo mismo que resultado_latex pero en texto plano sin LaTeX (usa ², √, π, ·), por si no se puede dibujar.
5. "pasos": el desarrollo completo. Para una ecuación o un sistema, NO resumas: escribe cada manipulación algebraica (agrupar términos, despejar, dividir, factorizar, aplicar una fórmula) como un paso independiente, normalmente entre 3 y 8; para una operación o simplificación directa basta con 1-3. Cada paso es una sola línea de LaTeX válido: el texto va dentro de \\text{...} y la parte matemática fuera, por ejemplo "\\text{Restar 3 en ambos lados: } 2x = 4". Frases breves. ${f.pasos}
6. "pasos_texto": los mismos pasos que "pasos", en el mismo orden, pero en texto plano sin ningún comando LaTeX (usa ², √, π, · en vez de \\text, \\frac, \\cdot…), por si no se pueden dibujar.
${dudas}
Si no hay matemáticas reconocibles, reconocido=false y el resto vacío.${bloqueConstantes(constantes)}
Responde solo con un objeto JSON con exactamente estas claves: ${JSON.stringify(CLAVES)}.`;
}

// Lo que se pide al modelo además de la imagen: la transcripción (si no hay imagen) y la respuesta a su duda anterior
function peticionUsuario({ lineas, aclaracion }, conImagen) {
  const partes = [];
  if (!conImagen) partes.push(`Expresión transcrita (una línea por renglón):\n${(lineas ?? []).map(c => c[0] ?? "").join("\n")}`);
  if (aclaracion) partes.push(`Antes te pregunté una duda y el usuario respondió: ${aclaracion}\nUsa esa lectura y resuelve.`);
  partes.push(conImagen ? "Reconoce y resuelve esta expresión." : "Resuelve esta expresión.");
  return partes.join("\n\n");
}

const ESQUEMA = {
  type: "object",
  properties: {
    reconocido: { type: "boolean" },
    latex: { type: "string" },
    resultado_latex: { type: "string" },
    anotacion: { type: "string" },
    pasos: { type: "array", items: { type: "string" } },
    pasos_texto: { type: "array", items: { type: "string" } },
    duda: { type: "string" },
    opciones: { type: "array", items: { type: "string" } },
  },
  required: CLAVES,
  additionalProperties: false,
};

// Mismo esquema en el formato OpenAPI que pide Gemini
const ESQUEMA_GEMINI = {
  type: "OBJECT",
  properties: {
    reconocido: { type: "BOOLEAN" },
    latex: { type: "STRING" },
    resultado_latex: { type: "STRING" },
    anotacion: { type: "STRING" },
    pasos: { type: "ARRAY", items: { type: "STRING" } },
    pasos_texto: { type: "ARRAY", items: { type: "STRING" } },
    duda: { type: "STRING" },
    opciones: { type: "ARRAY", items: { type: "STRING" } },
  },
  required: CLAVES,
  propertyOrdering: CLAVES,
};

// 2.5-flash primero: los 3.x suelen dar 429/503 y cada intento fallido suma segundos
const MODELOS_GEMINI = [process.env.GEMINI_MODELO, "gemini-2.5-flash", "gemini-3.8-flash", "gemini-3.5-flash", "gemini-flash-latest"].filter(Boolean);
const REINTENTABLES = new Set([404, 429, 500, 503]);

const MODELOS_GROQ = [process.env.GROQ_MODELO, "qwen/qwen3.8-27b"].filter(Boolean);

const disponibles = () => ({
  gemini: !!process.env.GEMINI_API_KEY,
  groq: !!process.env.GROQ_API_KEY,
  claude: !!process.env.ANTHROPIC_API_KEY,
});

// "preferido" es el motor que pide la app en sus ajustes; si no tiene clave se usa el primero que la tenga
export const motor = preferido => {
  const activos = disponibles();
  // Las versiones antiguas de la app no mandan motor: MOTOR_PREFERIDO decide por ellas
  const pedido = preferido ?? process.env.MOTOR_PREFERIDO;
  if (activos[pedido]) return pedido;
  return ["gemini", "groq", "claude"].find(m => activos[m]) ?? null;
};

export const motoresDisponibles = () => Object.entries(disponibles()).filter(([, v]) => v).map(([k]) => k);

async function resolverGemini(png, o) {
  const conImagen = png.length > 0;
  let error;
  for (const modelo of MODELOS_GEMINI) {
    const respuesta = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${modelo}:generateContent`, {
      method: "POST",
      headers: { "content-type": "application/json", "x-goog-api-key": process.env.GEMINI_API_KEY },
      signal: AbortSignal.timeout(40000),
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: sistema(o, conImagen) }] },
        contents: [
          {
            role: "user",
            parts: [
              ...(conImagen ? [{ inlineData: { mimeType: "image/png", data: png.toString("base64") } }] : []),
              { text: peticionUsuario(o, conImagen) },
            ],
          },
        ],
        // Sin tope, 2.5-flash "piensa" ~5000 tokens y tarda 25 s; con 1024 lee igual de bien en ~7 s
        generationConfig: {
          responseMimeType: "application/json",
          responseSchema: ESQUEMA_GEMINI,
          ...(modelo.startsWith("gemini-2.5") ? { thinkingConfig: { thinkingBudget: 1024 } } : {}),
        },
      }),
    });
    const datos = await respuesta.json();
    // Modelo retirado, saturado o sin cuota: se prueba el siguiente
    if (REINTENTABLES.has(respuesta.status)) {
      error = new Error(`Gemini (${modelo}): ${datos.error?.message ?? respuesta.status}`);
      continue;
    }
    if (!respuesta.ok) throw new Error(`Gemini: ${datos.error?.message ?? respuesta.status}`);
    const candidato = datos.candidates?.[0];
    const texto = candidato?.content?.parts?.filter(p => !p.thought).map(p => p.text ?? "").join("");
    if (!texto) throw new Error(`Gemini no respondió (${candidato?.finishReason ?? datos.promptFeedback?.blockReason ?? "sin motivo"})`);
    return { ...JSON.parse(texto), motor: "gemini", modelo };
  }
  throw error;
}

const SISTEMA_LECTURA = `Transcribes a LaTeX una expresión matemática escrita a mano con lápiz (puede haber varias líneas).
Fíjate en cada símbolo: subíndices y superíndices (posición y tamaño), fracciones, raíces, derivadas parciales (∂), letras griegas,
vectores con flecha o gorro, signos + − · ×, y distingue 1/l/I, 0/O, 2/z, 5/s, 9/g/q, x/×, u/v, y con cuidado el tamaño relativo
de las cifras. Copia exactamente lo escrito, aunque parezca incorrecto: no lo corrijas ni lo resuelvas. Varias líneas se separan con "\\\\".
Responde solo con el LaTeX, sin explicaciones ni delimitadores.`;

const lecturaConConstantes = constantes => {
  const simbolos = (constantes ?? []).map(c => c?.simbolo?.trim()).filter(Boolean);
  return simbolos.length ? `${SISTEMA_LECTURA}\nEl usuario usa estos símbolos de constantes; si ves algo parecido, transcríbelo así: ${simbolos.join(", ")}.` : SISTEMA_LECTURA;
};

const MODELO_RAZONAMIENTO_GROQ = process.env.GROQ_MODELO_TEXTO ?? "openai/gpt-oss-120b";
const lista = v => (Array.isArray(v) ? v.map(String) : typeof v === "string" && v ? v.split(/\n+/) : []);

// El plan gratuito de Groq limita los tokens por minuto (una imagen gasta unos 2000): ante un 429 se
// espera lo que indica el propio mensaje ("try again in 1.5s") y se reintenta antes de rendirse
async function llamarGroq(cuerpo, intentos = 2) {
  for (let intento = 1; ; intento++) {
    const respuesta = await fetch("https://api.groq.com/openai/v1/chat/completions", {
      method: "POST",
      headers: { "content-type": "application/json", authorization: `Bearer ${process.env.GROQ_API_KEY}` },
      signal: AbortSignal.timeout(90000),
      body: JSON.stringify(cuerpo),
    });
    const datos = await respuesta.json();
    if (respuesta.ok) {
      const texto = datos.choices?.[0]?.message?.content;
      if (!texto) throw new Error(`Groq no respondió (${datos.choices?.[0]?.finish_reason ?? "sin motivo"})`);
      return texto;
    }
    const mensaje = datos.error?.message ?? String(respuesta.status);
    const espera = /try again in ([\d.]+)(ms|s|m)/.exec(mensaje);
    const milisegundos = espera ? Number(espera[1]) * { ms: 1, s: 1000, m: 60000 }[espera[2]] : 2000;
    if (respuesta.status !== 429 || intento >= intentos || milisegundos > 1500) {
      throw new Error(`Groq (${cuerpo.model}): ${mensaje}`);
    }
    await new Promise(r => setTimeout(r, milisegundos + 250));
  }
}

const sinDelimitadores = t =>
  t.replace(/<think>[\s\S]*?<\/think>/g, "").replace(/^\s*(```(?:latex|tex)?|\$\$)\s*/i, "").replace(/\s*(```|\$\$)\s*$/, "").trim();

// Lectura y resolución por separado: el modelo de visión transcribe la imagen y uno de razonamiento la resuelve
async function resolverGroq(png, o) {
  let lineas = o.lineas;
  if (png.length > 0) {
    const imagen = { type: "image_url", image_url: { url: `data:image/png;base64,${png.toString("base64")}` } };
    const lectura = sinDelimitadores(
      await llamarGroq({
        model: MODELOS_GROQ[0],
        temperature: 0,
        messages: [
          { role: "system", content: lecturaConConstantes(o.constantes) },
          { role: "user", content: [imagen, { type: "text", text: "Transcribe esta expresión a LaTeX." }] },
        ],
      })
    );
    if (!lectura) throw new Error("Groq no pudo leer la imagen");
    lineas = [[lectura]];
  }
  const texto = await llamarGroq({
    model: MODELO_RAZONAMIENTO_GROQ,
    temperature: 0.2,
    response_format: { type: "json_object" },
    messages: [
      { role: "system", content: sistema(o, false) },
      { role: "user", content: peticionUsuario({ ...o, lineas }, false) },
    ],
  });
  const resultado = JSON.parse(texto);
  return {
    reconocido: !!resultado.reconocido,
    latex: resultado.latex ?? "",
    resultado_latex: resultado.resultado_latex ?? "",
    anotacion: resultado.anotacion ?? "",
    pasos: lista(resultado.pasos),
    pasos_texto: lista(resultado.pasos_texto),
    duda: resultado.duda ?? "",
    opciones: lista(resultado.opciones),
    motor: "groq",
    modelo: `${MODELOS_GROQ[0]} + ${MODELO_RAZONAMIENTO_GROQ}`,
  };
}

async function resolverConMotor(png, o) {
  const elegido = motor(o.motor);
  if (!elegido) throw Object.assign(new Error("No hay ninguna IA configurada en el servidor"), { status: 503 });
  if (png.length === 0 && !(o.lineas ?? []).some(c => c?.[0]?.trim())) return { reconocido: false };
  const resolvedores = { gemini: resolverGemini, groq: resolverGroq, claude: resolverClaude };
  // Si la elegida está saturada o sin cuota se prueban las demás que tengan clave, antes de dar error
  const orden = [elegido, ...motoresDisponibles().filter(m => m !== elegido)];
  const errores = [];
  for (const m of orden) {
    try {
      const resultado = await resolvedores[m](png, o);
      return m === elegido ? resultado : { ...resultado, respaldoDe: elegido };
    } catch (e) {
      console.error(e);
      errores.push(e.message);
    }
  }
  throw Object.assign(new Error(errores.join(" · ")), { status: 502 });
}

// Compila el LaTeX del resultado y de los pasos a PNG; lo que no compile se queda solo como texto
async function dibujar(resultado, color, colorPasos) {
  const intentar = latex => (latex ? latexAPng(latex, color).catch(() => null) : null);
  const imagenResultado = await intentar(resultado.resultado_latex);
  // La transcripción también se compila: "pasar a limpio" la pinta tipografiada (fracciones, raíces…)
  // en vez de como texto plano, y solo cae a "leido" si esto no compila.
  const imagenLeido = await intentar(resultado.latex);
  const imagenesPasos = await Promise.all(
    (resultado.pasos ?? []).map(p => latexAPng(pasoALatex(p), colorPasos).catch(() => null))
  );
  return { ...resultado, imagenResultado, imagenLeido, imagenesPasos, pxPorEx: PIXELES_POR_EX };
}

const SUPERINDICES = { "0": "⁰", "1": "¹", "2": "²", "3": "³", "4": "⁴", "5": "⁵", "6": "⁶", "7": "⁷", "8": "⁸", "9": "⁹", "+": "⁺", "-": "⁻" };
const aSuperindice = s => [...s].map(c => SUPERINDICES[c] ?? c).join("");
const aSubindice = s => [...s].map(c => "₀₁₂₃₄₅₆₇₈₉"[c] ?? c).join("");
const SIMBOLOS = Object.fromEntries(
  "alpha α beta β gamma γ delta δ epsilon ε zeta ζ eta η theta θ kappa κ lambda λ mu μ nu ν xi ξ pi π rho ρ sigma σ tau τ phi φ chi χ psi ψ omega ω Gamma Γ Delta Δ Theta Θ Lambda Λ Xi Ξ Pi Π Sigma Σ Phi Φ Psi Ψ Omega Ω infty ∞ approx ≈ neq ≠ leq ≤ geq ≥ div ÷"
    .split(" ")
    .reduce((pares, x, i, todo) => (i % 2 ? pares : [...pares, [x, todo[i + 1]]]), [])
);

// Por si el modelo deja restos de LaTeX en un campo que debería ser texto plano
function limpiarLatex(texto) {
  if (!texto) return texto ?? "";
  let t = texto;
  for (let i = 0; i < 3; i++) t = t.replace(/\\(?:text|mathrm|mathbf|operatorname)\{([^{}]*)\}/g, "$1");
  t = t
    // Exponentes numéricos como superíndice de verdad (x^{2} -> x²); el resto de "^{...}" se
    // queda para la regla general de abajo, que al menos quita las llaves (x^{2n} -> x^2n)
    .replace(/\^\{([-+]?[0-9]+)\}/g, (_, n) => aSuperindice(n))
    .replace(/\^([-+]?[0-9]+)/g, (_, n) => aSuperindice(n))
    .replace(/_\{([0-9]+)\}/g, (_, n) => aSubindice(n))
    .replace(/_([0-9])/g, (_, n) => aSubindice(n))
    .replace(/\\(?:var)?([a-zA-Z]+)/g, (todo, nombre) => SIMBOLOS[nombre] ?? todo)
    .replace(/\\times/g, "·")
    .replace(/\\cdot/g, "·")
    .replace(/\\pm/g, "±")
    .replace(/\\sqrt\{([^{}]*)\}/g, "√($1)")
    .replace(/\\frac\{([^{}]*)\}\{([^{}]*)\}/g, "$1/$2")
    .replace(/\\to/g, "→")
    .replace(/\\quad/g, " ")
    .replace(/\\,/g, " ")
    .replace(/\\ /g, " ")
    .replace(/[{}]/g, "")
    .replace(/\\[a-zA-Z]+/g, "");
  return t.replace(/\s+/g, " ").trim();
}

// formato, constantes, preguntar y aclaracion los mandan las versiones nuevas de la app; las antiguas no
export async function resolver({ imagen, lineas, color, colorPasos, motor, formato, constantes, preguntar, aclaracion }) {
  const o = { lineas, motor, formato, constantes, preguntar: !!preguntar, aclaracion: aclaracion?.trim() || "" };
  const resultado = await resolverConMotor(Buffer.from(imagen ?? "", "base64"), o);
  if (!resultado.reconocido) return { reconocido: false, latex: "", anotacion: "", pasos: [] };
  // La IA no está segura de cómo leer algo: la app pregunta y vuelve a llamar con la respuesta en "aclaracion"
  if (o.preguntar && !o.aclaracion && resultado.duda?.trim()) {
    return { reconocido: true, latex: "", anotacion: "", pasos: [], duda: resultado.duda.trim(), opciones: lista(resultado.opciones).filter(Boolean), motor: resultado.motor };
  }
  delete resultado.duda;
  delete resultado.opciones;
  resultado.anotacion = limpiarLatex(resultado.anotacion);
  resultado.pasos_texto = (resultado.pasos_texto ?? resultado.pasos ?? []).map(limpiarLatex);
  resultado.leido = limpiarLatex(resultado.latex);
  const valido = c => (/^#[0-9a-fA-F]{6}$/.test(c ?? "") ? c : null);
  return dibujar(resultado, valido(color) ?? "#4F6BED", valido(colorPasos) ?? "#1D1D1F");
}

async function resolverClaude(png, o) {
  const conImagen = png.length > 0;
  cliente ??= new Anthropic();
  const respuesta = await cliente.beta.messages.create({
    model: "claude-opus-5",
    max_tokens: 16000,
    betas: ["server-side-fallback-2026-07-01"],
    fallbacks: "default",
    output_config: { effort: "medium", format: { type: "json_schema", schema: ESQUEMA } },
    system: sistema(o, conImagen),
    messages: [
      {
        role: "user",
        content: [
          ...(conImagen ? [{ type: "image", source: { type: "base64", media_type: "image/png", data: png.toString("base64") } }] : []),
          { type: "text", text: peticionUsuario(o, conImagen) },
        ],
      },
    ],
  });
  if (respuesta.stop_reason === "refusal") throw new Error("La petición fue rechazada");
  const texto = respuesta.content.find(b => b.type === "text")?.text;
  if (!texto) throw new Error(`Respuesta vacía (${respuesta.stop_reason})`);
  return { ...JSON.parse(texto), motor: "claude" };
}
