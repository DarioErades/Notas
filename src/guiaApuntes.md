# Guía para maquetar apuntes

Los apuntes se escriben en **HTML** (solo el contenido del `<body>`) más CSS opcional. Chromium los imprime a PDF con el kit
de estilos de abajo y la tablet los recibe como una nota cuyas páginas tienen ese PDF de fondo: el estudiante escribe y
subraya encima con el lápiz. Puedes usar cualquier HTML/CSS/SVG que soporte Chrome; el kit solo te da piezas bonitas
ya hechas.

Flujo recomendado: escribe el HTML → `previsualizar_apuntes` (mira las imágenes y los avisos, corrige solapes, cortes
de página feos, huecos) → `crear_apuntes`. Si quieres añadir luego trazos encima de una página concreta, `escribir_en_nota`.

**En una pizarra infinita** (para copiar enunciados con buen formato): `crear_apuntes` con `notaId` de la pizarra pega
el HTML como una sola imagen transparente, sin papel, pie ni saltos de página, debajo de lo último que haya (o en `pagina` y `x`/`y`; las páginas nuevas de la pizarra se crean con `crear_paginas_pizarra`).
Revísalo antes con `previsualizar_apuntes` y `pizarra: true`. Mejor contenido corto (un enunciado, una caja) que apuntes enteros.

## Opciones de página

- `tema`: `pastel` (por defecto: Nunito + Fredoka, lila/rosa/menta, papel de puntos), `cuaderno` (letra a mano
  Patrick Hand + Caveat, azul bolígrafo/rojo, papel de libreta con margen), `academico` (Source Serif + Playfair, azul
  marino/granate, sobrio), `moderno` (Inter + Space Grotesk, índigo/rosa/esmeralda), `bullet` (bullet journal: Kalam +
  Amatic SC, terracota/mostaza/salvia, papel crema de puntos), `pizarra` (fondo verde oscuro y tiza; ojo, se escribe
  peor encima con tinta oscura).
- `papel`: `blanco`, `cuadricula`, `puntos`, `rayas`, `cuaderno` (rayas + margen rojo), `crema`, `kraft`. Por defecto el del tema.
- `tamano`: `A4` (por defecto), `A4-horizontal`, `A5`, `carta`. `margen` en mm (15 por defecto).
- `fuentes`: familias extra de Google Fonts por nombre (p. ej. `["Pacifico", "Gloria Hallelujah"]`); ya están cargadas:
  Caveat, Patrick Hand, Kalam, Gochi Hand, Architects Daughter, Permanent Marker, Amatic SC, Shadows Into Light, Indie
  Flower, Nunito, Inter, Poppins, Quicksand, Lexend, Space Grotesk, Fredoka, Merriweather, Source Serif 4, Playfair
  Display, Lora, DM Serif Display, JetBrains Mono, Comfortaa, Baloo 2, Bebas Neue, Pacifico, Dancing Script, Montserrat,
  Roboto Slab, Cormorant Garamond. Emojis en color disponibles.
- `pie`: pie de página con título y número de página (true por defecto).
- `diagramasAMano`: fuerza (true) o quita (false) el estilo dibujado a mano de los diagramas Mermaid (por defecto, a mano
  en cuaderno, bullet y pizarra).

## Personalizar colores y letra (CSS)

Todo son variables; sobrescríbelas en `css` con `:root { ... }`:
`--papel --tinta --suave --linea --rejilla` · acentos `--acento --acento-2 --acento-3 --acento-4` · colores de
rotulador `--amarillo --verde --rosa --azul --naranja --lila --gris` · `--marcador` (color por defecto de `<mark>`) ·
`--fuente --fuente-titulos --fuente-mano --fuente-mono` · `--tam` (tamaño base, p. ej. 11.5pt) · `--interlineado`
· `--radio` (redondeo) · `--sombra` · `--h2-marcador` (color de la franja bajo los h2) · `--mermaid-1/2/3` (relleno de
nodos). Puedes añadir cualquier regla CSS propia (gradientes, `transform`, `@font-face`, `columns`…).

## Títulos

`h1` (grande, color acento, con barra degradada), `h2` (con franja de rotulador detrás), `h3` (▸ en acento 2), `h4`
(versalitas). Bloques de cabecera:
- `<div class="portada"><h1>Tema 3</h1><div class="subtitulo">Termodinámica</div><div class="meta">Física · 2º</div></div>`
- `<div class="cabecera"><span class="tema">Tema 3 · Calor</span><span class="info">21/10/2026</span></div>`

## Texto: rotulador, subrayados, color

- Rotulador: `<mark>texto</mark>` (amarillo) o `<mark class="verde|rosa|azul|naranja|lila|gris">`. `class="marca medio"`
  = rotulador solo en la mitad inferior. Cualquier color: `<mark style="--c:#ffd1dc">`.
- Subrayados CSS: `.subrayado`, `.ondulado`, `.doble`, `.punteado`, `.tachar` (color con `style="--c-linea:#e11"`).
- **A mano alzada** (trazo irregular, como hecho con boli): `.rodear` (círculo alrededor), `.recuadro`, `.subrayado-mano`,
  `.resaltado-mano`, `.tachado`, `.cruzado` (aspa), `.corchete`. Opcional: `data-color="#e11d48"` o `data-color="--acento-3"`,
  `data-grosor="2"`, `data-iteraciones="2"`, `data-margen="6"`, `data-lados="left right"` (corchete). Ej.:
  `<span class="rodear" data-color="#e11d48">mitocondria</span>`. También genérico: `data-notacion="circle|box|underline|highlight|strike-through|crossed-off|bracket"`.
- `.clave` (negrita en acento), `.mano` (letra manuscrita), `.anotacion` (comentario manuscrito en acento 2, algo
  girado), `.mayus`, `.peque`, `.grande`, `.centro`.
- Colores de texto: `.c-acento .c-acento2 .c-acento3 .c-acento4 .c-rojo .c-azul .c-verde .c-naranja .c-morado .c-suave`.
- `<span class="etiqueta">Examen</span>` (píldora; color con `class="etiqueta rosa"` o `style="--c:..."`),
  `<span class="num">1</span>` (número en círculo), `<kbd>`, `<code>`.

## Cajas

`<div class="caja TIPO" data-titulo="Título opcional">…</div>`. Tipos con icono y color propios: `definicion`,
`teorema`, `propiedad`, `formula`, `ejemplo`, `ejercicio`, `ojo`, `truco`, `nota`, `importante`, `resumen`,
`pregunta`, `recuerda`, `historia`, `cita`. Modificadores: `plana`, `llena` (fondo sólido), `sin-titulo`. Color propio:
`style="--c:#0ea5e9; --icono:'🧪'; --etq:'Laboratorio'"`.

Otros bloques:
- `.tarjeta` (tarjeta blanca con sombra), `.postit` (nota adhesiva girada; `amarillo|rosa|verde|azul|naranja|lila`;
  `izquierda`/`derecha` para flotarla al lado del texto), `.cinta` (añade cinta washi encima de cualquier bloque;
  color con `style="--cinta:#7c5cd6"`), `.globo` (bocadillo), `.destacado` (frase grande entre comillas),
  `.nota-margen` (comentario manuscrito flotando a la derecha), `.formula-grande`, `.enmarcado`.
- `.columnas` (2 columnas; `c3`, `c4`, `c1-2`, `c2-1`), `.fila` (flex), `.figura` + `<figcaption>`,
  `.separador` (línea ondulada; `.separador.estrellas`), `.salto` (empieza página nueva), `.no-partir`,
  `.espacio-escribir` (recuadro vacío para que el estudiante escriba; alto con `style="--alto:8em"`), `.limpiar`.

## Listas

`ol.pasos` (pasos numerados en círculos unidos), `ul.linea-tiempo` (`<li><b>1789</b> Revolución…</li>`), `ul.check`
(`<li class="hecho">`), `ul.flechas`, `ul.estrellas`, `ul.puntos-color`. Las tablas normales salen ya con estilo.

Estudio: `.tarjetas` (flashcards: `<div class="tarjetas"><div><b>Pregunta</b><span>Respuesta</span></div>…</div>`,
`c3` para 3 columnas), `.comparar` (dos columnas enfrentadas: `<div class="comparar"><div><h4>A</h4>…</div><div><h4>B</h4>…</div></div>`),
`.mapa` (mapa conceptual simple: `<div class="mapa"><div class="centro-mapa">Célula</div><div class="ramas"><div>…</div></div></div>`).

## Tablas interactivas (ejercicios para rellenar tocando)

`<div class="tabla-interactiva"><script type="application/json">{…}</script></div>` pone en la hoja una tabla que el
estudiante rellena tocando las casillas en la tablet. El JSON lleva los mismos campos que la herramienta `crear_tabla`
(sin `id`, `pagina`, `x`, `y`); `altoFila` es 56 por defecto y, si no cabe a lo ancho, se reduce entera.

- **Planificación de procesos** (FCFS, SJF, SRTF, Round Robin…), con un color por proceso y casillas redondeadas:
  `{"tipo":"procesos","procesos":[{"nombre":"A","llegada":0,"rafaga":3},{"nombre":"B","llegada":1,"rafaga":6}]}`.
  Con E/S, `fases` en vez de `rafaga` (CPU, E/S, CPU…) y las columnas en `instantes`:
  `{"tipo":"procesos","instantes":16,"procesos":[{"nombre":"A","llegada":0,"fases":[3,2,4]},{"nombre":"B","llegada":1,"rafaga":5}]}`.
  Colores propios con `"color":"#rrggbb"` en cada proceso. Cada toque pasa de la letra (ejecuta) a – (espera), E/S y vacía:
  explícalo en una línea del enunciado, junto con el algoritmo, el quantum, los desempates y a qué columna corresponde cada llegada.
- **Tabla de la verdad**: `{"tipo":"verdad","variables":["p","q"],"formulas":["p → q"]}`.
- **Libre**, para escribir a mano (tiempos de retorno y espera…): `{"tipo":"libre","cabecera":["Proceso","Retorno","Espera"],"filas":[["A"],["B"]]}`.

No pongas la solución en un ejercicio. Para enseñar uno resuelto, `solucion` o `valores`. Hasta 21 columnas de tiempo caben bien
en A4 vertical; con más, usa `A4-horizontal`. En la vista previa sale dibujada; en la tablet, la tabla ocupa ese mismo sitio.

## Fórmulas (KaTeX)

`$...$` en línea, `$$...$$` o `\[...\]` en bloque, química con `\ce{H2O}`. Pon un dólar literal como `\$` o dentro de
un elemento con clase `sin-mates`. Colorea partes con `\color{#e11d48}{x}` o `\textcolor{}{}`, y recuadra con `\boxed{}`.

## Diagramas (Mermaid)

`<pre class="mermaid">flowchart LR\n A[Inicio] --> B{¿Duda?}</pre>` o, para no escapar `<`/`>`,
`<script type="text/x-mermaid">…</script>`. Sirve flowchart, sequenceDiagram, classDiagram, stateDiagram, erDiagram,
mindmap, timeline, gantt, pie, quadrantChart, xychart, sankey, block… Estilo por diagrama con frontmatter:
`---\nconfig:\n  look: handDrawn\n  theme: base\n---`. Colores de nodos con `classDef`/`style`. Ancho: `data-ancho="70%"`.
Si un diagrama falla, sale el error en rojo en la página y en los avisos.

## Gráficas (Chart.js 4)

`<div class="grafica" data-alto="260"><script type="application/json">{"type":"bar","data":{"labels":["A","B"],"datasets":[{"label":"Ventas","data":[3,5]}]}}</script></div>`.
Tipos: bar, line, pie, doughnut, radar, polarArea, scatter, bubble. Los colores salen solos de la paleta del tema si no
los pones.

## Funciones matemáticas (function-plot)

`<div class="funcion" data-alto="300" data-ancho="520"><script type="application/json">{"data":[{"fn":"x^2-2"},{"fn":"sin(x)"}],"xAxis":{"domain":[-4,4]},"yAxis":{"domain":[-3,6]}}</script></div>`.
Admite `annotations` (`[{"x":1,"text":"x=1"}]`), puntos (`{"points":[[1,2]],"fnType":"points","graphType":"scatter"}`),
paramétricas y polares (`fnType`), derivadas (`derivative`), áreas (`closed:true`) y `title`.

## Dibujos

- `<svg class="a-mano" viewBox="0 0 400 200" width="400">…</svg>`: cada `rect`, `circle`, `ellipse`, `line`,
  `polyline`, `polygon` y `path` se vuelve a trazar como dibujado a mano (rough.js) con su `stroke`, `stroke-width` y
  `fill`. Un relleno se pinta rayado (`data-relleno="hachure|solid|zigzag|cross-hatch|dots|dashed|zigzag-line"` en el
  svg o en cada figura), `data-rugosidad="1.3"` (0 = recto, 3 = muy temblón), `data-separacion="6"` (del rayado).
  Las figuras con `class="exacto"` y los `<text>` se dejan tal cual (los textos usan la letra manuscrita).
- Flechas: `marker-end="url(#flecha)"` (también `#flecha-acento`, `#flecha-acento2`, `#flecha-acento3`,
  `#flecha-acento4`, `#flecha-suave`) en líneas y paths, dentro o fuera de `.a-mano`.
- `<svg class="dibujo">` para SVG exacto (esquemas, circuitos, geometría precisa). Usa colores de las variables con
  `style="stroke:var(--acento)"`.
- Imágenes: `<img src="https://...">` o data URI.
- Figuras de un PDF (enunciados, hojas de problemas): `subir_pdf` una vez → `ver_pagina_pdf` (rejilla en %) o
  `buscar_en_pdf` → `recortar_pdf` y revisar su vista previa → `<img src="img:xxxx" style="width:45%">`. El servidor
  cambia `img:xxxx` por la figura (SVG nítido si es vectorial). Sin ancho sale a su tamaño real en el PDF. Vale también
  en CSS (`url(img:xxxx)`). Los recortes se reutilizan entre notas: mira `listar_recortes` antes de recortar otra vez.
  Un `img:` que no existe sale como recuadro rojo y aparece en los avisos.
  Para colocar figura y enunciado lado a lado: `<div style="display:flex;gap:4mm;align-items:flex-start"><div style="flex:1">…</div><img src="img:xxxx" style="width:40%"></div>`.

## Consejos de diseño

- Jerarquía clara: portada o cabecera, h2 por sección, cajas solo para lo que importa (definiciones, fórmulas, ojo).
- Un color por función: acento para conceptos, acento 2 para avisos/errores típicos, acento 3 para ejemplos.
- Mezcla 2-3 recursos visuales por página (un diagrama, un post-it, rotulador en las palabras clave) sin saturar.
- Deja aire: el estudiante va a escribir encima; `.espacio-escribir` o márgenes amplios para sus notas.
- Revisa en la vista previa los saltos de página: usa `.salto` antes de una sección que quede cortada.

## Ejemplo

```html
<div class="portada">
  <h1>La célula</h1>
  <div class="subtitulo">estructura y funciones</div>
  <div class="meta"><span class="etiqueta">Biología</span> <span class="etiqueta rosa">Tema 2</span></div>
</div>
<h2>¿Qué es?</h2>
<p>La célula es la <mark>unidad básica de la vida</mark>: todo ser vivo está formado por <span class="rodear">una o más</span> células.</p>
<div class="caja definicion"><p><b>Célula eucariota:</b> tiene el ADN dentro de un <span class="clave">núcleo</span> con membrana.</p></div>
<div class="postit derecha rosa">¡La mitocondria entra siempre en el examen! ✨</div>
<h3>Orgánulos</h3>
<ul class="flechas"><li><b>Mitocondria</b>: respiración celular → ATP</li><li><b>Ribosoma</b>: síntesis de proteínas</li></ul>
<pre class="mermaid">mindmap
  root((Célula))
    Membrana
    Citoplasma
      Mitocondria
      Ribosomas
    Núcleo</pre>
<div class="caja formula">$$C_6H_{12}O_6 + 6\,O_2 \rightarrow 6\,CO_2 + 6\,H_2O + \text{ATP}$$</div>
<div class="caja ojo">No confundas <span class="subrayado-mano" data-color="--acento-2">mitosis</span> con meiosis.</div>
```
