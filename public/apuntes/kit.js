// Da vida a los apuntes antes de imprimirlos: fórmulas, diagramas, gráficas, dibujos a mano y
// anotaciones a mano alzada. Al acabar marca <html data-listo="1"> y deja los fallos en window.__errores.
(async () => {
  const errores = (window.__errores = []);
  const raiz = document.documentElement;
  const estilo = getComputedStyle(raiz);
  const v = nombre => estilo.getPropertyValue(nombre).trim();
  const paleta = ["--acento", "--acento-2", "--acento-3", "--acento-4"].map(v).concat(["#8b5cf6", "#06b6d4", "#84cc16", "#f43f5e"]);
  const datosDe = el => {
    const script = el.querySelector('script[type="application/json"]');
    return JSON.parse(script ? script.textContent : el.dataset.config);
  };
  // Antes de cualquier espera: si no, Mermaid se adelanta él solo al cargar la página y luego ya no
  // queda el código de los diagramas, sino su SVG
  window.mermaid?.initialize({ startOnLoad: false });
  for (const script of document.querySelectorAll('script[type="text/x-mermaid"]')) {
    const div = document.createElement("div");
    div.className = "mermaid " + (script.className || "");
    div.textContent = script.textContent;
    script.replaceWith(div);
  }
  const diagramas = [...document.querySelectorAll(".mermaid")].map(el => [el, el.textContent.trim()]);
  const intentar = async (que, fn) => {
    try {
      await fn();
    } catch (e) {
      errores.push(`${que}: ${String(e?.message ?? e).slice(0, 400)}`);
    }
  };

  await document.fonts.ready;

  if (window.renderMathInElement) {
    renderMathInElement(document.body, {
      delimiters: [
        { left: "$$", right: "$$", display: true },
        { left: "\\[", right: "\\]", display: true },
        { left: "$", right: "$", display: false },
        { left: "\\(", right: "\\)", display: false },
      ],
      ignoredClasses: ["mermaid", "sin-mates", "grafica", "funcion"],
      throwOnError: false,
      errorCallback: (msg, e) => errores.push(`KaTeX: ${msg} ${e?.message ?? ""}`),
      trust: true,
      strict: "ignore",
    });
  }

  // Mermaid: <pre class="mermaid"> o <script type="text/x-mermaid"> (en este no hay que escapar < >)
  if (diagramas.length && window.mermaid) {
    mermaid.initialize({
      startOnLoad: false,
      theme: "base",
      look: raiz.dataset.mermaid || "classic",
      fontFamily: v("--fuente"),
      securityLevel: "loose",
      themeVariables: {
        fontFamily: v("--fuente"),
        fontSize: "15px",
        background: v("--papel"),
        primaryColor: v("--mermaid-1") || mezclar(v("--acento"), 0.16),
        primaryBorderColor: v("--acento"),
        primaryTextColor: v("--tinta"),
        secondaryColor: v("--mermaid-2") || mezclar(v("--acento-2"), 0.16),
        secondaryBorderColor: v("--acento-2"),
        tertiaryColor: v("--mermaid-3") || mezclar(v("--acento-3"), 0.16),
        tertiaryBorderColor: v("--acento-3"),
        lineColor: v("--suave"),
        textColor: v("--tinta"),
        edgeLabelBackground: v("--papel"),
        noteBkgColor: "#fff6b8",
        noteBorderColor: "#e0c341",
        cScale0: v("--acento"), cScale1: v("--acento-2"), cScale2: v("--acento-3"), cScale3: v("--acento-4"),
        pie1: paleta[0], pie2: paleta[1], pie3: paleta[2], pie4: paleta[3], pie5: paleta[4], pie6: paleta[5],
      },
      flowchart: { curve: "basis", htmlLabels: true, padding: 14 },
      mindmap: { padding: 14 },
    });
    for (const [i, [el, codigo]] of diagramas.entries()) {
      await intentar(`Diagrama Mermaid ${i + 1}`, async () => {
        try {
          const { svg } = await mermaid.render(`diagrama-${i}`, codigo);
          el.innerHTML = svg;
          const ancho = el.dataset.ancho;
          if (ancho) el.querySelector("svg").style.width = ancho;
        } catch (e) {
          el.classList.add("error");
          el.textContent = `Error en el diagrama:\n${e?.message ?? e}\n\n${codigo}`;
          document.getElementById(`ddiagrama-${i}`)?.remove();
          throw e;
        }
      });
    }
  }

  // Gráficas de Chart.js: <div class="grafica" data-alto="260"><script type="application/json">{config}</script></div>
  for (const [i, el] of [...document.querySelectorAll(".grafica")].entries()) {
    await intentar(`Gráfica ${i + 1}`, async () => {
      const config = datosDe(el);
      const lienzo = document.createElement("canvas");
      el.replaceChildren(lienzo);
      el.style.height = `${el.dataset.alto ?? 260}px`;
      Chart.defaults.font.family = v("--fuente");
      Chart.defaults.font.size = 13;
      Chart.defaults.color = v("--tinta");
      Chart.defaults.borderColor = v("--linea");
      const circular = ["pie", "doughnut", "polarArea"].includes(config.type);
      (config.data?.datasets ?? []).forEach((ds, j) => {
        const color = paleta[j % paleta.length];
        if (circular) ds.backgroundColor ??= ds.data.map((_, k) => paleta[k % paleta.length]);
        else {
          ds.backgroundColor ??= config.type === "line" || config.type === "radar" ? mezclar(color, 0.25) : mezclar(color, 0.75);
          ds.borderColor ??= color;
          ds.borderWidth ??= 2.5;
          if (config.type === "line") ds.tension ??= 0.35;
        }
        if (circular) ds.borderColor ??= v("--papel");
      });
      config.options = { responsive: true, maintainAspectRatio: false, animation: false, devicePixelRatio: 3, ...config.options };
      config.options.plugins = { legend: { labels: { usePointStyle: true } }, ...config.options.plugins };
      new Chart(lienzo, config);
    });
  }

  // Funciones matemáticas (function-plot): <div class="funcion" data-alto="300"><script type="application/json">{opciones}</script></div>
  for (const [i, el] of [...document.querySelectorAll(".funcion")].entries()) {
    await intentar(`Función ${i + 1}`, async () => {
      const opciones = datosDe(el);
      el.replaceChildren();
      (opciones.data ?? []).forEach((d, j) => {
        d.color ??= paleta[j % paleta.length];
        d.attr = { "stroke-width": 2.6, ...d.attr };
      });
      functionPlot({
        target: el,
        width: Number(el.dataset.ancho ?? Math.min(el.clientWidth || 520, 560)),
        height: Number(el.dataset.alto ?? 300),
        grid: true,
        disableZoom: true,
        ...opciones,
      });
    });
  }

  // Dibujos a mano: dentro de <svg class="a-mano"> cada figura básica se vuelve a trazar con rough.js
  ponerMarcadores();
  for (const [i, svg] of [...document.querySelectorAll("svg.a-mano")].entries()) {
    await intentar(`Dibujo a mano ${i + 1}`, () => dibujarAMano(svg, i));
  }

  await document.fonts.ready;

  // Anotaciones a mano alzada (rough-notation): círculos, recuadros, tachones, subrayados…
  const atajos = {
    rodear: "circle", rodeado: "circle", recuadro: "box", tachado: "strike-through", cruzado: "crossed-off",
    "subrayado-mano": "underline", "resaltado-mano": "highlight", corchete: "bracket",
  };
  const colorPorDefecto = { circle: "--acento-2", box: "--acento", "strike-through": "--acento-2", "crossed-off": "--acento-2", underline: "--acento", highlight: "--amarillo", bracket: "--acento-2" };
  const selector = ["[data-notacion]", ...Object.keys(atajos).map(c => `.${c}`)].join(",");
  for (const el of document.querySelectorAll(selector)) {
    await intentar("Anotación a mano", () => {
      const tipo = el.dataset.notacion || atajos[[...el.classList].find(c => atajos[c])];
      // El SVG va dentro de un envoltorio propio: así se mueve con el texto aunque la paginación lo desplace
      const envoltorio = document.createElement("span");
      envoltorio.className = "envoltorio-notacion";
      envoltorio.style.position = "relative";
      if (getComputedStyle(el).display !== "inline") envoltorio.style.display = getComputedStyle(el).display === "block" ? "block" : "inline-block";
      el.replaceWith(envoltorio);
      envoltorio.append(el);
      if (tipo === "highlight") el.style.position = "relative";
      const color = el.dataset.color || v(colorPorDefecto[tipo] ?? "--acento");
      RoughNotation.annotate(el, {
        type: tipo,
        color: color.startsWith("--") ? v(color) : color,
        strokeWidth: Number(el.dataset.grosor ?? (tipo === "highlight" ? 1 : 2)),
        padding: Number(el.dataset.margen ?? (tipo === "circle" ? 7 : tipo === "box" ? 4 : 2)),
        iterations: Number(el.dataset.iteraciones ?? 2),
        multiline: true,
        animate: false,
        brackets: (el.dataset.lados ?? "left right").split(/[\s,]+/),
      }).show();
    });
  }

  raiz.dataset.listo = "1";

  function mezclar(color, opacidad) {
    const c = document.createElement("canvas").getContext("2d");
    c.fillStyle = color;
    const hex = c.fillStyle;
    if (!hex.startsWith("#")) return color;
    const a = Math.round(opacidad * 255).toString(16).padStart(2, "0");
    return hex + a;
  }

  function ponerMarcadores() {
    const colores = { flecha: "--tinta", "flecha-acento": "--acento", "flecha-acento2": "--acento-2", "flecha-acento3": "--acento-3", "flecha-acento4": "--acento-4", "flecha-suave": "--suave" };
    const defs = Object.entries(colores).map(([id, c]) =>
      `<marker id="${id}" viewBox="0 0 12 12" refX="10" refY="6" markerWidth="9" markerHeight="9" markerUnits="userSpaceOnUse" orient="auto-start-reverse">` +
      `<path d="M1.5 1.5 L10.5 6 L1.5 10.5" fill="none" stroke="${v(c)}" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"/></marker>`
    ).join("");
    document.body.insertAdjacentHTML("afterbegin", `<svg width="0" height="0" style="position:absolute"><defs>${defs}</defs></svg>`);
  }

  function dibujarAMano(svg, indice) {
    const rc = rough.svg(svg);
    const base = {
      roughness: Number(svg.dataset.rugosidad ?? 1.3),
      bowing: Number(svg.dataset.curvatura ?? 1),
      fillStyle: svg.dataset.relleno ?? "hachure",
      hachureGap: Number(svg.dataset.separacion ?? 6),
      fillWeight: Number(svg.dataset.grosorRelleno ?? 1.4),
    };
    const figuras = [...svg.querySelectorAll("rect, circle, ellipse, line, polyline, polygon, path")].filter(f => !f.closest("defs, marker, clipPath, mask, pattern, .exacto"));
    figuras.forEach((f, j) => {
      const css = getComputedStyle(f);
      const sinColor = c => !c || c === "none" || c === "transparent" || c === "rgba(0, 0, 0, 0)";
      const num = n => Number(f.getAttribute(n) ?? 0);
      const opciones = {
        ...base,
        seed: indice * 997 + j + 1,
        stroke: sinColor(css.stroke) ? "none" : css.stroke,
        strokeWidth: parseFloat(css.strokeWidth) || 1.5,
        fill: sinColor(css.fill) || f.tagName === "line" || f.tagName === "polyline" ? undefined : css.fill,
      };
      for (const [dato, clave] of [["relleno", "fillStyle"], ["rugosidad", "roughness"], ["separacion", "hachureGap"], ["curvatura", "bowing"]]) {
        if (f.dataset[dato] != null) opciones[clave] = clave === "fillStyle" ? f.dataset[dato] : Number(f.dataset[dato]);
      }
      if (css.strokeDasharray && css.strokeDasharray !== "none") opciones.strokeLineDash = css.strokeDasharray.split(/[\s,]+/).map(parseFloat);
      const puntos = () => (f.getAttribute("points") ?? "").trim().split(/[\s,]+/).map(Number).reduce((acc, n, k, todos) => (k % 2 ? acc : [...acc, [n, todos[k + 1]]]), []);
      let nodo;
      switch (f.tagName) {
        case "rect": nodo = rc.rectangle(num("x"), num("y"), num("width"), num("height"), opciones); break;
        case "circle": nodo = rc.circle(num("cx"), num("cy"), num("r") * 2, opciones); break;
        case "ellipse": nodo = rc.ellipse(num("cx"), num("cy"), num("rx") * 2, num("ry") * 2, opciones); break;
        case "line": nodo = rc.line(num("x1"), num("y1"), num("x2"), num("y2"), opciones); break;
        case "polyline": nodo = rc.linearPath(puntos(), opciones); break;
        case "polygon": nodo = rc.polygon(puntos(), opciones); break;
        default: nodo = rc.path(f.getAttribute("d") ?? "", opciones);
      }
      if (f.getAttribute("transform")) nodo.setAttribute("transform", f.getAttribute("transform"));
      if (css.opacity !== "1") nodo.setAttribute("opacity", css.opacity);
      const trazos = [...nodo.querySelectorAll("path")].filter(p => p.getAttribute("stroke") && p.getAttribute("stroke") !== "none" && p.getAttribute("fill") === "none");
      const ultimo = trazos.at(-1);
      for (const marcador of ["marker-start", "marker-end", "marker-mid"]) {
        const valor = f.getAttribute(marcador) ?? (css[marcador.replace(/-(\w)/, (_, l) => l.toUpperCase())] !== "none" ? css[marcador.replace(/-(\w)/, (_, l) => l.toUpperCase())] : null);
        if (valor && ultimo) ultimo.setAttribute(marcador, valor);
      }
      for (const p of nodo.querySelectorAll("path")) p.setAttribute("stroke-linecap", "round");
      f.replaceWith(nodo);
    });
  }
})().catch(e => {
  (window.__errores ??= []).push(`Kit de apuntes: ${e?.message ?? e}`);
  document.documentElement.dataset.listo = "1";
});
