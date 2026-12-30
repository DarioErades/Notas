package es.darioerades.notas.lienzo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import androidx.core.content.res.ResourcesCompat
import es.darioerades.notas.R
import es.darioerades.notas.datos.ALTO_PAGINA
import es.darioerades.notas.datos.ANCHO_PAGINA
import es.darioerades.notas.datos.COLOR_LAPIZ
import es.darioerades.notas.datos.Documento
import es.darioerades.notas.datos.ENTRADA_SALIDA
import es.darioerades.notas.datos.ESPERA
import es.darioerades.notas.datos.Fondo
import es.darioerades.notas.datos.FondoPdf
import es.darioerades.notas.datos.Imagen
import es.darioerades.notas.datos.Herramienta
import es.darioerades.notas.datos.Pagina
import es.darioerades.notas.datos.Tabla
import es.darioerades.notas.datos.Texto
import es.darioerades.notas.datos.TipoTabla
import es.darioerades.notas.datos.Trazo
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

class Renderizador(private val contexto: Context, val adjuntos: Adjuntos) {

    // Si cada PDF o imagen se ha hecho para papel claro (y por tanto se oscurece con el papel oscuro)
    private val paraPapelClaro = ConcurrentHashMap<String, Boolean>()

    // Invierte la luminosidad conservando el tono (c + 1 - 2·luma): el blanco pasa al color del papel
    // oscuro, el negro al de la tinta clara y los colores siguen siendo reconocibles
    private val filtroOscuro by lazy {
        val papel = colorPapel(true)
        val fila = { canal: Int, base: Int ->
            val s = (0xEC - base) / 255f
            val luma = floatArrayOf(0.213f, 0.715f, 0.072f)
            FloatArray(5) { i -> if (i < 3) s * ((if (i == canal) 1f else 0f) - 2 * luma[i]) else if (i == 4) base + 255 * s else 0f }
        }
        ColorMatrixColorFilter(
            fila(0, Color.red(papel)) + fila(1, Color.green(papel)) + fila(2, Color.blue(papel)) + floatArrayOf(0f, 0f, 0f, 1f, 0f),
        )
    }

    private fun muestras(bitmap: Bitmap): List<Int> {
        val n = 64
        return (0 until n * n).map { i ->
            bitmap.getPixel((i % n * 2 + 1) * bitmap.width / (n * 2), (i / n * 2 + 1) * bitmap.height / (n * 2))
        }.filter { Color.alpha(it) > 128 }
    }

    private fun pdfClaro(bitmap: Bitmap) = muestras(bitmap).map { Color.luminance(it) }.average() > 0.5

    // Texto o apuntes con fondo transparente: están hechos para papel claro si llevan tinta oscura
    private fun tintaOscura(bitmap: Bitmap) = muestras(bitmap).let { m -> m.count { Color.luminance(it) < 0.18f } > m.size * 0.02f }

    private fun pincelImagen(oscurecer: Boolean) = pinceles.get()!!.imagen.apply { colorFilter = if (oscurecer) filtroOscuro else null }

    private fun dibujarPdf(canvas: Canvas, pdf: FondoPdf, area: RectF, escalaVista: Float, sincrono: Boolean, oscuro: Boolean) {
        val p = pinceles.get()!!.relleno
        p.style = Paint.Style.FILL
        p.color = colorPapel(oscuro)
        canvas.drawRect(area, p)
        val bitmap = adjuntos.paginaPdf(pdf, Adjuntos.resolucion(area.width() * escalaVista), sincrono) ?: return
        val oscurecer = oscuro && paraPapelClaro.getOrPut("${pdf.archivo}#${pdf.indice}") { pdfClaro(bitmap) }
        canvas.drawBitmap(bitmap, null, area, pincelImagen(oscurecer))
    }

    fun dibujarImagen(canvas: Canvas, imagen: Imagen, escalaVista: Float, sincrono: Boolean, oscuro: Boolean) {
        val bitmap = adjuntos.imagen(imagen.archivo, Adjuntos.resolucion(imagen.ancho * escalaVista), sincrono) ?: return
        val origen = imagen.recorte?.takeIf { it.size == 4 }?.let { (l, t, r, b) ->
            val f = bitmap.width.toFloat() / adjuntos.anchoOriginal(imagen.archivo)
            android.graphics.Rect((l * f).toInt(), (t * f).toInt(), (r * f).toInt(), (b * f).toInt())
        }
        // Las fotos se quedan como están; las fórmulas y los apuntes pegados son tinta sobre fondo transparente
        val oscurecer = oscuro && imagen.matematica && paraPapelClaro.getOrPut(imagen.archivo) { tintaOscura(bitmap) }
        canvas.drawBitmap(bitmap, origen, RectF(imagen.x, imagen.y, imagen.x + imagen.ancho, imagen.y + imagen.alto), pincelImagen(oscurecer))
    }

    private class Pinceles {
        val trazo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val relleno = Paint(Paint.ANTI_ALIAS_FLAG)
        val texto = TextPaint(Paint.ANTI_ALIAS_FLAG)
        val imagen = Paint(Paint.FILTER_BITMAP_FLAG)
    }

    private val pinceles = ThreadLocal.withInitial { Pinceles() }
    private val caminos = Collections.synchronizedMap(WeakHashMap<Trazo, Path>())
    private val maquetas = LruCache<Texto, StaticLayout>(300)
    private val fuentes = HashMap<String, Typeface>()

    @Synchronized
    fun fuente(nombre: String): Typeface = fuentes.getOrPut(nombre) {
        val id = when (nombre) {
            "kalam" -> R.font.kalam
            "patrick_hand" -> R.font.patrick_hand
            "sans" -> return@getOrPut Typeface.SANS_SERIF
            else -> R.font.caveat
        }
        runCatching { ResourcesCompat.getFont(contexto, id) }.getOrNull() ?: Typeface.DEFAULT
    }

    fun colorVisible(color: Int, oscuro: Boolean) =
        if (oscuro && Color.luminance(color) < 0.18f) 0xFFECECEC.toInt() else color

    fun colorPapel(oscuro: Boolean) = if (oscuro) 0xFF1F2023.toInt() else Color.WHITE

    fun dibujarFondo(canvas: Canvas, fondo: Fondo, oscuro: Boolean, area: RectF, esPagina: Boolean) {
        val p = pinceles.get()!!.relleno
        p.style = Paint.Style.FILL
        p.color = colorPapel(oscuro)
        canvas.drawRect(area, p)
        p.color = if (oscuro) 0xFF3A3D44.toInt() else 0xFFD5DCE8.toInt()
        p.strokeWidth = 2f
        // Recorre las posiciones de la trama que caen dentro del área; si son demasiadas (zoom muy lejano) no dibuja
        fun serie(desde: Float, hasta: Float, paso: Float, desfase: Float = 0f, accion: (Float) -> Unit) {
            if ((hasta - desde) / paso > 1500) return
            var v = ceil((desde - desfase) / paso) * paso + desfase
            while (v < hasta) {
                accion(v)
                v += paso
            }
        }
        when (fondo) {
            Fondo.BLANCO -> Unit
            Fondo.RAYAS -> {
                val izquierda = if (esPagina) area.left + 70f else area.left
                val derecha = if (esPagina) area.right - 70f else area.right
                serie(if (esPagina) max(area.top, 150f) else area.top, if (esPagina) area.bottom - 40f else area.bottom, 56f, 38f) { y ->
                    canvas.drawLine(izquierda, y, derecha, y, p)
                }
            }
            Fondo.CUADRICULA -> {
                p.strokeWidth = 1.5f
                serie(area.left, area.right, 48f) { x -> canvas.drawLine(x, area.top, x, area.bottom, p) }
                serie(area.top, area.bottom, 48f) { y -> canvas.drawLine(area.left, y, area.right, y, p) }
            }
            Fondo.PUNTOS -> if (area.width() / 48f * (area.height() / 48f) < 60000) {
                serie(area.top, area.bottom, 48f) { y ->
                    serie(area.left, area.right, 48f) { x -> canvas.drawCircle(x, y, 2.6f, p) }
                }
            }
        }
    }

    fun limitesContenido(pagina: Pagina): RectF? {
        if (pagina.vacia) return null
        val r = RectF()
        pagina.trazos.forEach { r.union(it.limites) }
        pagina.textos.forEach { r.union(limitesTexto(it)) }
        pagina.imagenes.forEach { r.union(it.x, it.y, it.x + it.ancho, it.y + it.alto) }
        pagina.tablas.forEach { r.union(it.limites) }
        return r
    }

    fun dibujarPagina(
        canvas: Canvas,
        pagina: Pagina,
        documento: Documento,
        oscuro: Boolean,
        ocultos: Set<Any> = emptySet(),
        visible: RectF? = null,
        escalaVista: Float = 1f,
        sincrono: Boolean = true,
        fondo: Boolean = true,
        tinta: Boolean = true,
    ) {
        val area = if (documento.esPizarra) visible ?: limitesContenido(pagina) ?: RectF(0f, 0f, ANCHO_PAGINA, ALTO_PAGINA)
        else RectF(0f, 0f, documento.anchoDe(pagina), documento.altoDe(pagina))
        canvas.save()
        if (!documento.esPizarra) canvas.clipRect(area)
        if (fondo) {
            if (pagina.pdf == null) dibujarFondo(canvas, documento.fondo, oscuro, area, !documento.esPizarra)
            else dibujarPdf(canvas, pagina.pdf, area, escalaVista, sincrono, oscuro)
            pagina.imagenes.filter { it !in ocultos }.forEach { dibujarImagen(canvas, it, escalaVista, sincrono, oscuro) }
        }
        if (tinta) {
            pagina.tablas.filter { it !in ocultos }.forEach { dibujarTabla(canvas, it, oscuro) }
            val dibujables = pagina.trazos.filter { it !in ocultos && (visible == null || RectF.intersects(visible, it.limites)) }
            dibujables.filter { it.herramienta == Herramienta.RESALTADOR }.forEach { dibujarTrazo(canvas, it, oscuro) }
            dibujables.filter { it.herramienta != Herramienta.RESALTADOR }.forEach { dibujarTrazo(canvas, it, oscuro) }
            pagina.textos.filter { it !in ocultos }.forEach { dibujarTexto(canvas, it, oscuro) }
        }
        canvas.restore()
    }

    fun dibujarTrazo(canvas: Canvas, t: Trazo, oscuro: Boolean, cachear: Boolean = true) {
        val pin = pinceles.get()!!
        // El grafito se aclara menos que la tinta negra, para que el lápiz se siga distinguiendo del bolígrafo
        val color = if (oscuro && t.herramienta == Herramienta.LAPIZ && t.color == COLOR_LAPIZ) 0xFFB4B4B8.toInt() else colorVisible(t.color, oscuro)
        if (t.herramienta == Herramienta.PLUMA) {
            val camino = if (cachear) caminos.getOrPut(t) { contornoPluma(t) } else contornoPluma(t)
            pin.relleno.style = Paint.Style.FILL
            pin.relleno.color = color
            canvas.drawPath(camino, pin.relleno)
            return
        }
        val crear = { if (t.herramienta == Herramienta.FIGURA || t.herramienta == Herramienta.LINEA_DISCONTINUA) caminoRecto(t) else caminoSuave(t) }
        val camino = if (cachear) caminos.getOrPut(t, crear) else crear()
        val p = pin.trazo
        p.color = color
        p.strokeCap = Paint.Cap.ROUND
        p.pathEffect = null // se reusa este Paint entre trazos: sin esto, el guion se quedaría pegado en el siguiente
        when (t.herramienta) {
            Herramienta.BOLIGRAFO, Herramienta.FIGURA -> p.strokeWidth = t.grosor * 0.75f
            Herramienta.LINEA_DISCONTINUA, Herramienta.DISCONTINUO -> {
                p.strokeWidth = t.grosor * 0.75f
                p.pathEffect = DashPathEffect(floatArrayOf(t.grosor * 3.2f, t.grosor * 2.4f), 0f)
            }
            Herramienta.LAPIZ -> {
                p.strokeWidth = t.grosor * 0.6f
                p.alpha = (140 + 100 * presionMedia(t)).toInt().coerceIn(0, 255)
            }
            Herramienta.RESALTADOR -> {
                p.strokeWidth = t.grosor * 4f
                p.strokeCap = Paint.Cap.SQUARE
                // Antes quedaba muy lavado incluso con un color muy saturado: sigue siendo
                // translúcido (se ve lo que hay debajo) pero ahora se nota bastante más el color
                p.alpha = if (oscuro) 165 else 150
            }
            Herramienta.PLUMA -> Unit
        }
        canvas.drawPath(camino, p)
    }

    private fun presionMedia(t: Trazo): Float {
        var suma = 0f
        for (i in 0 until t.numPuntos) suma += t.presion(i)
        return suma / max(1, t.numPuntos)
    }

    private fun caminoRecto(t: Trazo): Path {
        val camino = Path()
        camino.moveTo(t.x(0), t.y(0))
        for (i in 1 until t.numPuntos) camino.lineTo(t.x(i), t.y(i))
        if (t.numPuntos == 1) camino.lineTo(t.x(0) + 0.01f, t.y(0))
        return camino
    }

    private fun caminoSuave(t: Trazo): Path {
        val camino = Path()
        camino.moveTo(t.x(0), t.y(0))
        val n = t.numPuntos
        if (n == 1) {
            camino.lineTo(t.x(0) + 0.01f, t.y(0))
            return camino
        }
        for (i in 1 until n - 1) {
            camino.quadTo(t.x(i), t.y(i), (t.x(i) + t.x(i + 1)) / 2, (t.y(i) + t.y(i + 1)) / 2)
        }
        camino.lineTo(t.x(n - 1), t.y(n - 1))
        return camino
    }

    // Unión de círculos y cuadriláteros todos en sentido horario: sin huecos al rellenar
    private fun contornoPluma(t: Trazo): Path {
        val n = t.numPuntos
        val xs = FloatArray(n)
        val ys = FloatArray(n)
        val an = FloatArray(n)
        for (i in 0 until n) {
            val a = max(0, i - 1)
            val b = minOf(n - 1, i + 1)
            xs[i] = (t.x(a) + t.x(i) + t.x(b)) / 3
            ys[i] = (t.y(a) + t.y(i) + t.y(b)) / 3
            var presion = 0f
            val desde = max(0, i - 2)
            val hasta = minOf(n - 1, i + 2)
            for (j in desde..hasta) presion += t.presion(j)
            presion /= (hasta - desde + 1)
            an[i] = t.grosor * (0.28f + 0.72f * presion.coerceIn(0f, 1f)) / 2
        }
        xs[0] = t.x(0); ys[0] = t.y(0)
        xs[n - 1] = t.x(n - 1); ys[n - 1] = t.y(n - 1)

        val camino = Path()
        for (i in 0 until n) camino.addCircle(xs[i], ys[i], an[i], Path.Direction.CW)
        for (i in 0 until n - 1) {
            val dx = xs[i + 1] - xs[i]
            val dy = ys[i + 1] - ys[i]
            val largo = sqrt(dx * dx + dy * dy)
            if (largo < 0.01f) continue
            val nx = -dy / largo
            val ny = dx / largo
            val ax = xs[i] + nx * an[i]; val ay = ys[i] + ny * an[i]
            val bx = xs[i + 1] + nx * an[i + 1]; val by = ys[i + 1] + ny * an[i + 1]
            val cx = xs[i + 1] - nx * an[i + 1]; val cy = ys[i + 1] - ny * an[i + 1]
            val ex = xs[i] - nx * an[i]; val ey = ys[i] - ny * an[i]
            val area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)
            camino.moveTo(ax, ay)
            if (area >= 0) {
                camino.lineTo(bx, by); camino.lineTo(cx, cy); camino.lineTo(ex, ey)
            } else {
                camino.lineTo(ex, ey); camino.lineTo(cx, cy); camino.lineTo(bx, by)
            }
            camino.close()
        }
        return camino
    }

    fun maqueta(texto: Texto): StaticLayout {
        maquetas.get(texto)?.let { return it }
        val pintura = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = texto.tamano
            typeface = fuente(texto.fuente)
            color = texto.color
        }
        return StaticLayout.Builder
            .obtain(texto.contenido, 0, texto.contenido.length, pintura, max(10, texto.ancho.toInt()))
            .setIncludePad(false)
            .build()
            .also { maquetas.put(texto, it) }
    }

    fun limitesTexto(texto: Texto) = RectF(texto.x, texto.y, texto.x + texto.ancho, texto.y + maqueta(texto).height)

    fun dibujarTexto(canvas: Canvas, texto: Texto, oscuro: Boolean) {
        val maqueta = maqueta(texto)
        maqueta.paint.color = colorVisible(texto.color, oscuro)
        canvas.save()
        canvas.translate(texto.x, texto.y)
        maqueta.draw(canvas)
        canvas.restore()
    }

    /** Las tablas con cabecera van sobre una tarjeta redondeada de líneas suaves; las libres, con sus líneas tal cual */
    fun dibujarTabla(canvas: Canvas, t: Tabla, oscuro: Boolean) {
        val pin = pinceles.get()!!
        val color = colorVisible(t.color, oscuro)
        val marco = t.limites
        val radio = t.altoFila * 0.28f
        val relleno = pin.relleno
        relleno.style = Paint.Style.FILL
        if (t.cabecera) {
            relleno.color = colorPapel(oscuro)
            canvas.drawRoundRect(marco, radio, radio, relleno)
            canvas.save()
            canvas.clipPath(Path().apply { addRoundRect(marco, radio, radio, Path.Direction.CW) })
            relleno.color = conAlfa(color, 0x14)
            canvas.drawRect(marco.left, marco.top, marco.right, marco.top + t.altoFila, relleno)
            canvas.restore()
        }
        val p = pin.trazo
        p.pathEffect = null
        p.strokeCap = if (t.cabecera) Paint.Cap.BUTT else Paint.Cap.SQUARE
        p.strokeWidth = t.grosor
        p.color = if (t.cabecera) conAlfa(color, 0x38) else color
        for (f in (if (t.cabecera) 1 until t.filas else 0..t.filas)) canvas.drawLine(marco.left, t.y + f * t.altoFila, marco.right, t.y + f * t.altoFila, p)
        var x = t.x
        for (c in 0..t.columnas) {
            // Una raya más marcada separa los datos de lo que hay que rellenar
            val separa = t.fijas > 0 && c == t.fijas
            if (separa) p.color = conAlfa(color, 0x90)
            if (!t.cabecera || c in 1 until t.columnas) canvas.drawLine(x, marco.top, x, marco.bottom, p)
            if (separa) p.color = conAlfa(color, 0x38)
            if (c < t.columnas) x += t.anchos[c]
        }
        if (t.cabecera) canvas.drawRoundRect(marco, radio, radio, p)

        t.celdas.forEachIndexed { f, fila ->
            x = t.x
            fila.forEachIndexed { c, valor ->
                if (valor.isNotEmpty()) dibujarCelda(canvas, t, f, c, valor, x, color, oscuro, pin)
                x += t.anchos[c]
            }
        }
    }

    private fun dibujarCelda(canvas: Canvas, t: Tabla, f: Int, c: Int, valor: String, x: Float, color: Int, oscuro: Boolean, pin: Pinceles) {
        val tocada = t.rellenable(f, c)
        val y = t.y + f * t.altoFila
        val ancho = t.anchos[c]
        val texto = pin.texto
        texto.typeface = if (t.cabecera && f == 0) Typeface.DEFAULT_BOLD else Typeface.SANS_SERIF
        texto.color = if (tocada) (if (oscuro) 0xFF8FA5FF.toInt() else 0xFF2F4FD0.toInt()) else color
        if (t.tipo == TipoTabla.PROCESOS && f > 0 && (tocada || c == 0)) {
            // Lleno = ejecuta, tenue = espera, solo el borde = E/S
            val propio = t.colorProceso(f)
            val margen = t.altoFila * 0.09f
            val ficha = RectF(x + margen, y + margen, x + ancho - margen, y + t.altoFila - margen)
            val radio = t.altoFila * 0.22f
            val lleno = c == 0 || (valor != ESPERA && valor != ENTRADA_SALIDA)
            pin.relleno.style = Paint.Style.FILL
            pin.relleno.color = if (lleno) propio else conAlfa(propio, if (valor == ESPERA) 0x2E else 0x10)
            canvas.drawRoundRect(ficha, radio, radio, pin.relleno)
            if (valor == ENTRADA_SALIDA) {
                pin.trazo.pathEffect = null
                pin.trazo.color = propio
                pin.trazo.strokeWidth = t.altoFila * 0.05f
                canvas.drawRoundRect(ficha, radio, radio, pin.trazo)
            }
            texto.typeface = Typeface.DEFAULT_BOLD
            texto.color = if (lleno) Color.WHITE else if (oscuro) aclarar(propio) else propio
        }
        texto.textSize = t.altoFila * 0.5f
        val medido = texto.measureText(valor)
        val hueco = ancho - t.altoFila * 0.3f
        if (medido > hueco) texto.textSize *= hueco / medido
        canvas.drawText(valor, x + (ancho - texto.measureText(valor)) / 2, y + (t.altoFila - texto.ascent() - texto.descent()) / 2, texto)
    }

    private fun conAlfa(color: Int, alfa: Int) = (color and 0xFFFFFF) or (alfa shl 24)

    private fun aclarar(color: Int): Int {
        val canal = { v: Int -> v + (255 - v) * 2 / 5 }
        return Color.rgb(canal(Color.red(color)), canal(Color.green(color)), canal(Color.blue(color)))
    }

    fun medirAncho(contenido: String, tamano: Float, fuente: String): Float {
        val pintura = pinceles.get()!!.texto
        pintura.textSize = tamano
        pintura.typeface = fuente(fuente)
        return contenido.lines().maxOf { pintura.measureText(it) }
    }

    /** Las páginas con PDF o imágenes van en JPEG: en PNG ocuparían varias veces más */
    fun exportarPagina(documento: Documento, indice: Int): Pair<ByteArray, Boolean> {
        val pagina = documento.paginas[indice]
        val jpeg = pagina.tieneAdjuntos
        if (!documento.esPizarra) {
            val bitmap = Bitmap.createBitmap(documento.anchoDe(pagina).toInt(), documento.altoDe(pagina).toInt(), Bitmap.Config.ARGB_8888)
            dibujarPagina(Canvas(bitmap), pagina, documento, oscuro = false)
            return comprimir(bitmap, jpeg) to jpeg
        }
        val area = limitesContenido(pagina)?.apply { inset(-60f, -60f) } ?: RectF(0f, 0f, ANCHO_PAGINA, 800f)
        val escala = minOf(1f, 3200f / max(area.width(), area.height()))
        val bitmap = Bitmap.createBitmap((area.width() * escala).toInt().coerceAtLeast(1), (area.height() * escala).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(escala, escala)
        canvas.translate(-area.left, -area.top)
        dibujarPagina(canvas, pagina, documento, oscuro = false, visible = area)
        return comprimir(bitmap, jpeg) to jpeg
    }

    // Las unidades del documento no son puntos de PDF: ANCHO_PAGINA (1240) está pensado para que una
    // página "normal" equivalga a un A4 (595.28pt), así que 1 punto son unos 2.08 unidades. Sin esta
    // conversión el PDF salía con el doble de tamaño físico del que debía (por eso se veía "pocha": la
    // misma imagen repartida en una página física más grande sale con menos resolución por pulgada), y
    // al volver a importar ese PDF la página quedaba más grande en unidades y el boli se veía más fino.
    private val PUNTOS_POR_UNIDAD = 595.28f / ANCHO_PAGINA

    // Las paginas elegidas (o todas) de la nota en un unico PDF; en la pizarra, cada una recortada a su contenido.
    // Cada página se rasteriza a unos 300 ppp (2 px por unidad en un A4) y se escribe en el archivo antes de
    // pasar a la siguiente, así que la memoria no crece con el número de páginas.
    fun exportarComoPdf(
        documento: Documento,
        salida: OutputStream,
        oscuro: Boolean = false,
        indices: List<Int>? = null,
        progreso: (hechas: Int, total: Int) -> Unit = { _, _ -> },
    ) {
        val elegidas = (indices ?: documento.paginas.indices.toList()).filter { it in documento.paginas.indices }.distinct().sorted()
        val pdf = EscritorPdf(salida)
        elegidas.forEachIndexed { n, i ->
            val pagina = documento.paginas[i]
            val area = if (documento.esPizarra) limitesContenido(pagina)?.apply { inset(-60f, -60f) } ?: RectF(0f, 0f, ANCHO_PAGINA, 800f)
            else RectF(0f, 0f, documento.anchoDe(pagina), documento.altoDe(pagina))
            // 2 px por unidad, salvo en páginas enormes (pizarras), donde se limita a ~12 Mpx por capa
            val escala = minOf(2f, sqrt(12_000_000f / (area.width() * area.height()).coerceAtLeast(1f)))
            val anchoPx = (area.width() * escala).toInt().coerceAtLeast(1)
            val altoPx = (area.height() * escala).toInt().coerceAtLeast(1)
            fun capa(fondo: Boolean, tinta: Boolean): Bitmap {
                val bitmap = Bitmap.createBitmap(anchoPx, altoPx, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                if (fondo && documento.esPizarra) canvas.drawColor(colorPapel(oscuro))
                canvas.scale(anchoPx / area.width(), altoPx / area.height())
                canvas.translate(-area.left, -area.top)
                dibujarPagina(canvas, pagina, documento, oscuro, visible = area, escalaVista = escala, fondo = fondo, tinta = tinta)
                return bitmap
            }
            val ancho = area.width() * PUNTOS_POR_UNIDAD
            val alto = area.height() * PUNTOS_POR_UNIDAD
            if (pagina.tieneAdjuntos) {
                // Foto o PDF de fondo en JPEG (en PNG ocuparía muchísimo) y la tinta encima sin pérdida
                val fondo = capa(fondo = true, tinta = false)
                val tinta = capa(fondo = false, tinta = true)
                try {
                    pdf.pagina(ancho, alto, listOf(EscritorPdf.Capa.Jpeg(fondo), EscritorPdf.Capa.SinPerdida(tinta, alfa = true)))
                } finally {
                    fondo.recycle()
                    tinta.recycle()
                }
            } else {
                val todo = capa(fondo = true, tinta = true)
                try {
                    pdf.pagina(ancho, alto, listOf(EscritorPdf.Capa.SinPerdida(todo, alfa = false)))
                } finally {
                    todo.recycle()
                }
            }
            progreso(n + 1, elegidas.size)
        }
        pdf.cerrar()
    }

    fun miniatura(documento: Documento, anchoPx: Int, oscuro: Boolean, indice: Int = 0): Bitmap {
        val altoPx = (anchoPx * ALTO_PAGINA / ANCHO_PAGINA).toInt()
        val pagina = documento.paginas[indice.coerceIn(0, documento.paginas.lastIndex)]
        val area = if (documento.esPizarra) limitesContenido(pagina)?.apply { inset(-40f, -40f) } ?: RectF(0f, 0f, ANCHO_PAGINA, ALTO_PAGINA)
        else RectF(0f, 0f, documento.anchoDe(pagina), documento.altoDe(pagina))
        val escala = minOf(anchoPx / area.width(), altoPx / area.height())
        val bitmap = Bitmap.createBitmap(anchoPx, altoPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (documento.esPizarra) canvas.drawColor(colorPapel(oscuro))
        canvas.translate((anchoPx - area.width() * escala) / 2, (altoPx - area.height() * escala) / 2)
        canvas.scale(escala, escala)
        canvas.translate(-area.left, -area.top)
        dibujarPagina(canvas, pagina, documento, oscuro, visible = area, escalaVista = escala)
        return bitmap
    }

    fun recortePng(trazos: List<Trazo>, limites: RectF): ByteArray {
        val margen = 24f
        val ancho = limites.width() + margen * 2
        val alto = limites.height() + margen * 2
        val escala = minOf(1600f / max(ancho, alto), 2f)
        val bitmap = Bitmap.createBitmap((ancho * escala).toInt().coerceAtLeast(1), (alto * escala).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.scale(escala, escala)
        canvas.translate(margen - limites.left, margen - limites.top)
        trazos.forEach { dibujarTrazo(canvas, it, oscuro = false) }
        return comprimir(bitmap)
    }

    private fun comprimir(bitmap: Bitmap, jpeg: Boolean = false): ByteArray {
        val salida = ByteArrayOutputStream()
        if (jpeg) bitmap.compress(Bitmap.CompressFormat.JPEG, 82, salida)
        else bitmap.compress(Bitmap.CompressFormat.PNG, 100, salida)
        bitmap.recycle()
        return salida.toByteArray()
    }
}
