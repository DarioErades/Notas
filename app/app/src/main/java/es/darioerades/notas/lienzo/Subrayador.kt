package es.darioerades.notas.lienzo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import es.darioerades.notas.datos.Documento
import es.darioerades.notas.datos.Herramienta
import es.darioerades.notas.datos.Trazo
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Convierte un trazo de resaltador hecho a mano en bandas rectas sobre las líneas de texto que tiene debajo.
 * No lee el texto del PDF: mira los píxeles de la página ya pintada (PDF, imágenes y lo escrito), así que sirve
 * igual para PDFs escaneados, fotos o apuntes a mano. Las líneas son las franjas horizontales con tinta y las
 * palabras, los tramos de tinta separados por huecos más anchos que el espacio entre letras. */
object Subrayador {

    private const val MARGEN_V = 60f
    private const val MARGEN_H_PIZARRA = 700f
    private const val MAX_PIXELES = 4_000_000f
    private const val ALTO_MAX_LINEA = 160f

    private class Linea(val arriba: Int, val abajo: Int, val tinta: BooleanArray) {
        val alto get() = abajo - arriba + 1
        val centro get() = (arriba + abajo) / 2f
    }

    /** Oscuro, o de color vivo aunque sea claro (títulos naranjas, enlaces...). Deja fuera fondos tintados y la pauta */
    private fun esTinta(c: Int): Boolean {
        if (Color.alpha(c) <= 128) return false
        val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
        val luz = (r * 299 + g * 587 + b * 114) / 1000
        val saturacion = max(r, max(g, b)) - min(r, min(g, b))
        return luz < 175 || (saturacion >= 90 && luz < 225)
    }

    fun ajustar(render: Renderizador, documento: Documento, indice: Int, trazo: Trazo, escalaVista: Float): List<Trazo>? {
        val pagina = documento.paginas.getOrNull(indice) ?: return null
        val l = trazo.limites.let { RectF(it).apply { inset(trazo.anchoMaximo / 2, trazo.anchoMaximo / 2) } }
        val zona = if (documento.esPizarra) RectF(l.left - MARGEN_H_PIZARRA, l.top - MARGEN_V, l.right + MARGEN_H_PIZARRA, l.bottom + MARGEN_V)
        else RectF(0f, max(0f, l.top - MARGEN_V), documento.anchoDe(pagina), min(documento.altoDe(pagina), l.bottom + MARGEN_V))
        if (zona.width() < 4f || zona.height() < 4f) return null
        val f = min(1.5f, sqrt(MAX_PIXELES / (zona.width() * zona.height())))
        val ancho = (zona.width() * f).roundToInt().coerceAtLeast(1)
        val alto = (zona.height() * f).roundToInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        val tinta = try {
            val canvas = Canvas(bitmap)
            canvas.scale(f, f)
            canvas.translate(-zona.left, -zona.top)
            // Sin los otros subrayados: su color no es texto
            val ocultos = pagina.trazos.filter { it.herramienta == Herramienta.RESALTADOR }.toSet<Any>()
            render.dibujarPagina(canvas, pagina, documento, oscuro = false, ocultos = ocultos, visible = zona, escalaVista = escalaVista, sincrono = true)
            val px = IntArray(ancho * alto)
            bitmap.getPixels(px, 0, ancho, 0, 0, ancho, alto)
            BooleanArray(px.size) { i -> esTinta(px[i]) }
        } finally {
            bitmap.recycle()
        }

        fun col(x: Float) = ((x - zona.left) * f).roundToInt().coerceIn(0, ancho - 1)
        fun fila(y: Float) = ((y - zona.top) * f).roundToInt().coerceIn(0, alto - 1)

        // Franjas con tinta, mirando solo las columnas que cubre el trazo (así no se cuela otra columna de texto)
        val c0 = col(l.left); val c1 = col(l.right)
        val conTinta = BooleanArray(alto) { y -> (c0..c1).any { x -> tinta[y * ancho + x] } }
        val juntar = (2 * f).roundToInt().coerceAtLeast(1)
        val franjas = ArrayList<IntRange>()
        var y = 0
        while (y < alto) {
            if (!conTinta[y]) { y++; continue }
            var fin = y
            while (true) {
                var siguiente = fin + 1
                while (siguiente < alto && !conTinta[siguiente] && siguiente - fin <= juntar) siguiente++
                if (siguiente < alto && conTinta[siguiente] && siguiente - fin <= juntar + 1) fin = siguiente else break
            }
            franjas += y..fin
            y = fin + 1
        }
        val lineas = franjas
            .filter { (it.last - it.first + 1) / f in 5f..ALTO_MAX_LINEA }
            .map { r -> Linea(r.first, r.last, BooleanArray(ancho) { x -> r.any { yy -> tinta[yy * ancho + x] } }) }
        if (lineas.isEmpty()) return null

        fun lineaEn(yPagina: Float): Int? {
            val yy = fila(yPagina)
            val tolerancia = 25f * f
            return lineas.indices
                .map { i -> i to (if (yy in lineas[i].arriba..lineas[i].abajo) 0f else min(abs(yy - lineas[i].arriba), abs(yy - lineas[i].abajo)).toFloat()) }
                .filter { it.second <= tolerancia }
                .minByOrNull { it.second }?.first
        }

        val n = trazo.numPuntos
        val inicio = lineaEn(trazo.y(0))
        val final = lineaEn(trazo.y(n - 1))
        val centro = lineaEn(l.centerY())
        val (a, b) = when {
            inicio != null && final != null ->min(inicio, final) to max(inicio, final)
            else -> (inicio ?: final ?: centro ?: return null).let { it to it }
        }

        val resultado = ArrayList<Trazo>()
        fun banda(linea: Linea, izq: Int, der: Int) {
            if (der < izq) return
            val x0 = zona.left + izq / f
            val x1 = zona.left + (der + 1) / f
            val h = linea.alto / f * 1.15f + 4f
            val yc = zona.top + linea.centro / f
            // El extremo cuadrado del resaltador sobresale medio grosor: se compensa para que cubra justo el texto
            val m = (x0 + x1) / 2
            val xa = min(x0 - 2f + h / 2, m)
            val xb = max(x1 + 2f - h / 2, m + 0.01f)
            resultado += Trazo(Herramienta.RESALTADOR, trazo.color, h / 4f, floatArrayOf(xa, yc, 1f, 0f, xb, yc, 1f, 0f))
        }

        if (a == b) {
            val linea = lineas[a]
            val izq = ajustarIzquierda(linea, col(l.left), col(l.right))
            val der = ajustarDerecha(linea, col(l.right), izq)
            if (izq == null || der == null) return null
            banda(linea, izq, der)
            return resultado
        }

        // Varias líneas, como al seleccionar texto: la primera desde donde empieza el trazo hasta el final de
        // su renglón, la última desde el principio del suyo hasta donde acaba, y las de en medio enteras
        val (xArriba, xAbajo) = if ((inicio ?: a) <= (final ?: b)) trazo.x(0) to trazo.x(n - 1) else trazo.x(n - 1) to trazo.x(0)
        val primera = lineas[a]
        val ultima = lineas[b]
        val izqPrimera = ajustarIzquierda(primera, col(xArriba), ancho - 1)
        val derPrimera = izqPrimera?.let { finRenglon(primera, it, +1) }
        val derUltima = ajustarDerecha(ultima, col(xAbajo), 0)
        val izqUltima = derUltima?.let { finRenglon(ultima, it, -1) }
        val limiteIzq = min(izqUltima ?: col(l.left), col(l.left))
        val limiteDer = max(derPrimera ?: col(l.right), col(l.right))
        for (i in a..b) {
            val linea = lineas[i]
            when (i) {
                a -> if (izqPrimera != null && derPrimera != null) banda(linea, izqPrimera, derPrimera)
                b -> if (izqUltima != null && derUltima != null) banda(linea, izqUltima, derUltima)
                else -> {
                    val izq = (limiteIzq..limiteDer).firstOrNull { linea.tinta[it] }
                    val der = (limiteDer downTo limiteIzq).firstOrNull { linea.tinta[it] }
                    if (izq != null && der != null) banda(linea, izq, der)
                }
            }
        }
        return resultado.ifEmpty { null }
    }

    /** Hueco mínimo (en columnas) que separa dos palabras en esta línea */
    private fun huecoPalabra(linea: Linea) = max(2, (linea.alto * 0.4f).roundToInt())

    private fun hayTinta(linea: Linea, desde: Int, hasta: Int): Boolean {
        val a = max(0, min(desde, hasta)); val b = min(linea.tinta.lastIndex, max(desde, hasta))
        return (a..b).any { linea.tinta[it] }
    }

    /** Lleva el extremo izquierdo al principio de la palabra que toca o, si cae en blanco, a la siguiente palabra */
    private fun ajustarIzquierda(linea: Linea, x: Int, tope: Int): Int? {
        val g = huecoPalabra(linea)
        if (hayTinta(linea, x - g / 2, x + g / 2)) {
            var i = (x - g / 2..x + g / 2).first { it in linea.tinta.indices && linea.tinta[it] }
            while (hayTinta(linea, i - g, i - 1)) i--
            return i
        }
        return (x..min(tope, linea.tinta.lastIndex)).firstOrNull { linea.tinta[it] }
    }

    /** Lleva el extremo derecho al final de la palabra que toca o, si cae en blanco, al final de la anterior */
    private fun ajustarDerecha(linea: Linea, x: Int, tope: Int?): Int? {
        val g = huecoPalabra(linea)
        if (hayTinta(linea, x - g / 2, x + g / 2)) {
            var i = (x + g / 2 downTo x - g / 2).first { it in linea.tinta.indices && linea.tinta[it] }
            while (hayTinta(linea, i + 1, i + g)) i++
            return i
        }
        return (x downTo max(tope ?: 0, 0)).firstOrNull { linea.tinta[it] }
    }

    /** Desde x, recorre el renglón en la dirección dada mientras los huecos sean de palabra (no de columna) */
    private fun finRenglon(linea: Linea, x: Int, dir: Int): Int {
        val salto = max(4, (linea.alto * 2.5f).roundToInt())
        var i = x
        while (true) {
            val siguiente = (1..salto).map { i + it * dir }.firstOrNull { it in linea.tinta.indices && linea.tinta[it] } ?: return i
            i = siguiente
        }
    }
}
