package es.darioerades.notas.lienzo

import android.graphics.PointF
import android.graphics.RectF
import es.darioerades.notas.datos.Herramienta
import es.darioerades.notas.datos.ModoEjes
import es.darioerades.notas.datos.OpcionesEjes
import es.darioerades.notas.datos.ParamFigura
import es.darioerades.notas.datos.Pagina
import es.darioerades.notas.datos.Trazo
import es.darioerades.notas.datos.TipoFigura
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object Geometria {

    // Dirección (en pantalla, y hacia abajo) de cada semieje, en el orden en que se guardan sus longitudes.
    // 2D: +x, -x, +y, -y. 3D: +x, +y, +z, -x, -y, -z, con el eje Z hacia abajo a la izquierda (210°)
    // para dar sensación de profundidad
    private val Z3D = PointF(cos(Math.toRadians(210.0)).toFloat(), -sin(Math.toRadians(210.0)).toFloat())
    private val DIRECCIONES_EJES = mapOf(
        TipoFigura.EJES_2D to listOf(PointF(1f, 0f), PointF(-1f, 0f), PointF(0f, -1f), PointF(0f, 1f)),
        TipoFigura.EJES_3D to listOf(PointF(1f, 0f), PointF(0f, -1f), Z3D, PointF(-1f, 0f), PointF(0f, 1f), PointF(-Z3D.x, -Z3D.y)),
    )

    /** Lo que define la figura dibujada arrastrando de (x0, y0) a (x1, y1) */
    fun parametros(tipo: TipoFigura, x0: Float, y0: Float, x1: Float, y1: Float, ejes: OpcionesEjes? = null): ParamFigura {
        if (tipo != TipoFigura.EJES_2D && tipo != TipoFigura.EJES_3D) return ParamFigura(tipo, listOf(x0, y0, x1, y1))
        val l = min(x0, x1); val r = max(x0, x1); val t = min(y0, y1); val b = max(y0, y1)
        val w = r - l; val h = b - t
        val cx = (l + r) / 2; val cy = (t + b) / 2
        val opciones = ejes ?: OpcionesEjes(if (tipo == TipoFigura.EJES_3D) ModoEjes.POSITIVOS else ModoEjes.COMPLETOS)
        val p = if (tipo == TipoFigura.EJES_2D) when (opciones.modo) {
            ModoEjes.COMPLETOS -> listOf(cx, cy, w / 2, w / 2, h / 2, h / 2)
            ModoEjes.POSITIVOS -> listOf(l, b, w, 0f, h, 0f)
            ModoEjes.SOLO_Y_POSITIVO -> listOf(cx, b, w / 2, w / 2, h, 0f)
            ModoEjes.SOLO_X_POSITIVO -> listOf(l, cy, w, 0f, h / 2, h / 2)
        } else {
            val z = hypot(w / 2, h / 2) * 0.7f
            if (opciones.modo == ModoEjes.COMPLETOS) listOf(cx, cy, w / 2, h / 2, z, w / 2, h / 2, z)
            else listOf(cx, cy, w / 2, h / 2, z, 0f, 0f, 0f)
        }
        return ParamFigura(tipo, p, opciones)
    }

    fun figura(tipo: TipoFigura, x0: Float, y0: Float, x1: Float, y1: Float, grosor: Float, ejes: OpcionesEjes? = null): FloatArray =
        puntosDe(parametros(tipo, x0, y0, x1, y1, ejes), grosor)

    /** La figura como trazo que recuerda sus parámetros, para poder editar luego sus vértices */
    fun trazoFigura(herramienta: Herramienta, color: Int, grosor: Float, param: ParamFigura) =
        Trazo(herramienta, color, grosor, puntosDe(param, grosor), param)

    private fun puntaFlecha(xy: MutableList<Float>, xa: Float, ya: Float, xb: Float, yb: Float, punta: Float) {
        val angulo = atan2(yb - ya, xb - xa)
        val abertura = Math.toRadians(28.0).toFloat()
        xy += listOf(
            xb - punta * cos(angulo - abertura), yb - punta * sin(angulo - abertura),
            xb, yb,
            xb - punta * cos(angulo + abertura), yb - punta * sin(angulo + abertura),
        )
    }

    fun puntosDe(param: ParamFigura, grosor: Float): FloatArray {
        val p = param.p
        val x0 = p[0]; val y0 = p[1]
        val xy: MutableList<Float> = when (param.tipo) {
            TipoFigura.LINEA, TipoFigura.LINEA_DISCONTINUA -> mutableListOf(x0, y0, p[2], p[3])
            TipoFigura.FLECHA -> {
                val x1 = p[2]; val y1 = p[3]
                mutableListOf(x0, y0, x1, y1).also { puntaFlecha(it, x0, y0, x1, y1, min(hypot(x1 - x0, y1 - y0) * 0.3f, 50f) + grosor * 2) }
            }
            TipoFigura.RECTANGULO -> mutableListOf(x0, y0, p[2], y0, p[2], p[3], x0, p[3], x0, y0)
            TipoFigura.TRIANGULO -> mutableListOf((x0 + p[2]) / 2, y0, p[2], p[3], x0, p[3], (x0 + p[2]) / 2, y0)
            TipoFigura.ELIPSE -> {
                val x1 = p[2]; val y1 = p[3]
                (0..72).flatMap { i ->
                    val a = 2 * Math.PI * i / 72
                    listOf((x0 + x1) / 2 + (x1 - x0) / 2 * cos(a).toFloat(), (y0 + y1) / 2 + (y1 - y0) / 2 * sin(a).toFloat())
                }.toMutableList()
            }
            // Un solo trazo continuo: cada semieje se recorre de ida y de vuelta al origen (la vuelta
            // repinta la misma línea, así que no se ve) para no tener que levantar el "lápiz"
            TipoFigura.EJES_2D, TipoFigura.EJES_3D -> {
                val flechas = param.ejes?.flechas == true
                val lista = mutableListOf(x0, y0)
                DIRECCIONES_EJES.getValue(param.tipo).forEachIndexed { i, d ->
                    val largo = p.getOrElse(i + 2) { 0f }
                    if (largo < 0.5f) return@forEachIndexed
                    val fx = x0 + d.x * largo; val fy = y0 + d.y * largo
                    lista += listOf(fx, fy)
                    // Tras la punta se vuelve a su vértice antes de bajar al origen: si no, la vuelta salía
                    // desde la barba de la flecha y se veía como una línea de más hacia esa punta
                    if (flechas) {
                        puntaFlecha(lista, x0, y0, fx, fy, min(largo * 0.1f, 14f) + grosor)
                        lista += listOf(fx, fy)
                    }
                    lista += listOf(x0, y0)
                }
                if (lista.size == 2) lista += listOf(x0, y0)
                lista
            }
            // Una X: la diagonal de vuelta al centro repinta la mitad de la primera (no se ve) y
            // desde ahí se traza la segunda diagonal entera, sin levantar el "lápiz"
            TipoFigura.CRUZ -> {
                val x1 = p[2]; val y1 = p[3]
                mutableListOf(x0, y0, x1, y1, (x0 + x1) / 2, (y0 + y1) / 2, x1, y0, x0, y1)
            }
            // Un visto: dos segmentos que ya forman una única línea continua
            TipoFigura.TICK -> mutableListOf(x0, y0 + (p[3] - y0) * 0.6f, x0 + (p[2] - x0) * 0.35f, p[3], p[2], y0)
        }
        val puntos = FloatArray(xy.size * 2)
        for (i in 0 until xy.size / 2) {
            puntos[i * 4] = xy[i * 2]
            puntos[i * 4 + 1] = xy[i * 2 + 1]
            puntos[i * 4 + 2] = 1f
        }
        return puntos
    }

    // region Vértices de las figuras

    private const val MAX_VERTICES = 12

    private fun esFigura(t: Trazo) = t.herramienta == Herramienta.FIGURA || t.herramienta == Herramienta.LINEA_DISCONTINUA

    /** Las figuras que no son polígonos (flecha, elipse, cruz, ejes) se editan por sus parámetros;
     * el resto (líneas, rectángulos, triángulos, tablas pequeñas…) moviendo libremente cada vértice */
    private fun parametrica(t: Trazo) = t.figura?.takeIf {
        it.tipo == TipoFigura.FLECHA || it.tipo == TipoFigura.ELIPSE || it.tipo == TipoFigura.CRUZ || it.esEjes
    }

    private fun verticesDistintos(t: Trazo): List<PointF> {
        val lista = ArrayList<PointF>()
        for (i in 0 until t.numPuntos) {
            if (lista.none { abs(it.x - t.x(i)) < 0.5f && abs(it.y - t.y(i)) < 0.5f }) lista.add(PointF(t.x(i), t.y(i)))
            if (lista.size > MAX_VERTICES) return emptyList()
        }
        return lista
    }

    private fun semiejesVisibles(param: ParamFigura) =
        DIRECCIONES_EJES.getValue(param.tipo).indices.filter { param.p.getOrElse(it + 2) { 0f } >= 0.5f }

    /** Puntos que se pueden arrastrar para cambiar la forma de la figura (coordenadas de la página) */
    fun asas(t: Trazo): List<PointF> {
        if (!esFigura(t)) return emptyList()
        val param = parametrica(t) ?: return verticesDistintos(t)
        val p = param.p
        return when {
            param.esEjes -> semiejesVisibles(param).map { i ->
                val d = DIRECCIONES_EJES.getValue(param.tipo)[i]
                PointF(p[0] + d.x * p[i + 2], p[1] + d.y * p[i + 2])
            }
            param.tipo == TipoFigura.FLECHA -> listOf(PointF(p[0], p[1]), PointF(p[2], p[3]))
            else -> listOf(PointF(p[0], p[1]), PointF(p[2], p[1]), PointF(p[2], p[3]), PointF(p[0], p[3]))
        }
    }

    /** La figura con el asa número [indice] (de las que devuelve asas()) llevada a (x, y) */
    fun moverAsa(t: Trazo, indice: Int, x: Float, y: Float): Trazo {
        val param = parametrica(t)
        if (param == null) {
            val v = verticesDistintos(t).getOrNull(indice) ?: return t
            val nuevos = t.puntos.copyOf()
            for (i in 0 until t.numPuntos) {
                if (abs(t.x(i) - v.x) < 0.5f && abs(t.y(i) - v.y) < 0.5f) {
                    nuevos[i * 4] = x
                    nuevos[i * 4 + 1] = y
                }
            }
            // Deja de ser el rectángulo/triángulo "perfecto" que recordaban los parámetros
            return Trazo(t.herramienta, t.color, t.grosor, nuevos)
        }
        val p = param.p.toMutableList()
        when {
            param.esEjes -> {
                val i = semiejesVisibles(param).getOrNull(indice) ?: return t
                val d = DIRECCIONES_EJES.getValue(param.tipo)[i]
                p[i + 2] = max(10f, (x - p[0]) * d.x + (y - p[1]) * d.y)
            }
            param.tipo == TipoFigura.FLECHA -> { p[indice * 2] = x; p[indice * 2 + 1] = y }
            else -> {
                if (indice == 0 || indice == 3) p[0] = x else p[2] = x
                if (indice == 0 || indice == 1) p[1] = y else p[3] = y
            }
        }
        return trazoFigura(t.herramienta, t.color, t.grosor, param.copy(p = p))
    }

    // endregion

    /** Tabla de filas x columnas como un solo trazo continuo. Recorre las líneas horizontales en zigzag
     * (los tramos de unión van por el borde vertical, que ya se dibuja) y luego las verticales, con las
     * uniones por el borde de abajo y de arriba: así no hay que levantar el "lápiz" y no se ve ningún tramo repetido. */
    fun tabla(x0: Float, y0: Float, filas: Int, columnas: Int, ancho: Float, alto: Float): FloatArray {
        val x1 = x0 + columnas * ancho
        val y1 = y0 + filas * alto
        val xy = ArrayList<Float>()
        for (f in 0..filas) {
            val y = y0 + f * alto
            if (f % 2 == 0) xy += listOf(x0, y, x1, y) else xy += listOf(x1, y, x0, y)
        }
        // Tras los renglones se está en el borde de abajo: las columnas suben y bajan alternando
        for (c in 0..columnas) {
            val x = x0 + c * ancho
            if (c % 2 == 0) xy += listOf(x, y1, x, y0) else xy += listOf(x, y0, x, y1)
        }
        val puntos = FloatArray(xy.size / 2 * 4)
        for (i in 0 until xy.size / 2) {
            puntos[i * 4] = xy[i * 2]
            puntos[i * 4 + 1] = xy[i * 2 + 1]
            puntos[i * 4 + 2] = 1f
        }
        return puntos
    }

    private fun distancia2Segmento(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val largo2 = dx * dx + dy * dy
        val t = if (largo2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / largo2).coerceIn(0f, 1f)
        val cx = ax + t * dx - px
        val cy = ay + t * dy - py
        return cx * cx + cy * cy
    }

    /** Distancia del punto a la línea central del trazo */
    fun distancia(t: Trazo, x: Float, y: Float): Float {
        if (t.numPuntos == 1) return hypot(t.x(0) - x, t.y(0) - y)
        var minimo = Float.MAX_VALUE
        for (i in 1 until t.numPuntos) minimo = min(minimo, distancia2Segmento(x, y, t.x(i - 1), t.y(i - 1), t.x(i), t.y(i)))
        return sqrt(minimo)
    }

    fun toca(t: Trazo, x: Float, y: Float, radio: Float): Boolean {
        val r2 = radio * radio
        if (t.numPuntos == 1) return distancia2Segmento(x, y, t.x(0), t.y(0), t.x(0), t.y(0)) < r2
        for (i in 1 until t.numPuntos) {
            if (distancia2Segmento(x, y, t.x(i - 1), t.y(i - 1), t.x(i), t.y(i)) < r2) return true
        }
        return false
    }

    /** Devuelve los fragmentos que quedan tras borrar alrededor de (x, y), o null si no toca */
    fun partir(t: Trazo, x: Float, y: Float, radio: Float): List<Trazo>? {
        if (!toca(t, x, y, radio)) return null
        val r2 = radio * radio
        val partes = ArrayList<Trazo>()
        val actual = ListaFloat()
        fun cerrar() {
            if (actual.tamano >= 8 || (actual.tamano == 4 && t.numPuntos == 1)) {
                partes.add(Trazo(t.herramienta, t.color, t.grosor, actual.copia()))
            }
            actual.limpiar()
        }
        for (i in 0 until t.numPuntos) {
            val dx = t.x(i) - x
            val dy = t.y(i) - y
            if (dx * dx + dy * dy < r2) {
                cerrar()
                continue
            }
            if (i > 0 && actual.tamano > 0 &&
                distancia2Segmento(x, y, t.x(i - 1), t.y(i - 1), t.x(i), t.y(i)) < r2
            ) cerrar()
            actual.anadir(t.x(i), t.y(i), t.presion(i), t.puntos[i * 4 + 3])
        }
        cerrar()
        return partes
    }

    fun dentro(x: Float, y: Float, poligono: List<PointF>): Boolean {
        var dentro = false
        var j = poligono.lastIndex
        for (i in poligono.indices) {
            val a = poligono[i]
            val b = poligono[j]
            if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) dentro = !dentro
            j = i
        }
        return dentro
    }

    fun dentroDelLazo(t: Trazo, lazo: List<PointF>): Boolean {
        val paso = max(1, t.numPuntos / 40)
        var muestras = 0
        var dentros = 0
        for (i in 0 until t.numPuntos step paso) {
            muestras++
            if (dentro(t.x(i), t.y(i), lazo)) dentros++
        }
        return dentros * 2 >= muestras
    }

    private fun distanciaRect(r: RectF, p: PointF): Float {
        val dx = max(0f, max(r.left - p.x, p.x - r.right))
        val dy = max(0f, max(r.top - p.y, p.y - r.bottom))
        return hypot(dx, dy)
    }

    private fun esBarra(r: RectF) = r.width() > 30f && r.width() > r.height() * 3f

    private fun apiladoConBarra(a: RectF, b: RectF): Boolean {
        if (!esBarra(a) && !esBarra(b)) return false
        val solapeH = min(a.right, b.right) - max(a.left, b.left)
        val huecoV = max(0f, max(a.top - b.bottom, b.top - a.bottom))
        return solapeH > min(a.width(), b.width()) * 0.4f && huecoV < 90f
    }

    /** Agrupa los trazos que forman la expresión escrita en la línea bajo el punto */
    fun lineaEn(pagina: Pagina, punto: PointF): List<Trazo> {
        val candidatos = pagina.trazos.filter { it.herramienta != Herramienta.RESALTADOR }
        val semilla = candidatos.minByOrNull { distanciaRect(it.limites, punto) } ?: return emptyList()
        if (distanciaRect(semilla.limites, punto) > 60f) return emptyList()
        val grupo = linkedSetOf(semilla)
        val caja = RectF(semilla.limites)
        var cambio = true
        while (cambio) {
            cambio = false
            for (t in candidatos) {
                if (t in grupo) continue
                val l = t.limites
                val altura = max(caja.height(), 40f)
                val solapeV = min(l.bottom, caja.bottom) - max(l.top, caja.top)
                val huecoH = max(0f, max(l.left - caja.right, caja.left - l.right))
                val enLinea = solapeV > min(l.height(), caja.height()) * 0.25f && huecoH < altura * 1.2f
                if (enLinea || grupo.any { apiladoConBarra(it.limites, l) }) {
                    grupo.add(t)
                    caja.union(l)
                    cambio = true
                }
            }
        }
        return candidatos.filter { it in grupo }
    }

    /** Agrupa trazos en renglones, de arriba abajo */
    fun renglones(trazos: List<Trazo>): List<List<Trazo>> {
        val lineas = ArrayList<Pair<RectF, MutableList<Trazo>>>()
        for (t in trazos.sortedBy { it.limites.centerY() }) {
            val l = t.limites
            val linea = lineas.find { (caja, _) ->
                val solape = min(l.bottom, caja.bottom) - max(l.top, caja.top)
                solape > min(l.height(), caja.height()) * 0.5f
            }
            if (linea == null) lineas.add(RectF(l) to mutableListOf(t))
            else {
                linea.first.union(l)
                linea.second.add(t)
            }
        }
        val orden = trazos.withIndex().associate { it.value to it.index }
        return lineas.sortedBy { it.first.top }.map { (_, grupo) -> grupo.sortedBy { orden[it] } }
    }
}
