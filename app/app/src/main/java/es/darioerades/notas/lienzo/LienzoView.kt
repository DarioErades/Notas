package es.darioerades.notas.lienzo

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import es.darioerades.notas.datos.ANCHO_PAGINA
import es.darioerades.notas.datos.AccionDedo
import es.darioerades.notas.datos.COLOR_LAPIZ
import es.darioerades.notas.datos.Contenido
import es.darioerades.notas.datos.Imagen
import es.darioerades.notas.datos.ModoEjes
import es.darioerades.notas.datos.OpcionesEjes
import es.darioerades.notas.datos.TipoFigura
import es.darioerades.notas.datos.Documento
import es.darioerades.notas.datos.Fondo
import es.darioerades.notas.datos.Herramienta
import es.darioerades.notas.datos.Pagina
import es.darioerades.notas.datos.SEPARACION_PAGINAS
import es.darioerades.notas.datos.Tabla
import es.darioerades.notas.datos.Texto
import es.darioerades.notas.datos.TipoTabla
import es.darioerades.notas.datos.Trazo
import es.darioerades.notas.datos.Utensilio
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class SeleccionLienzo(val pagina: Int, val contenido: Contenido, val limites: RectF) {
    val trazos get() = contenido.trazos
    val textos get() = contenido.textos
    val imagenes get() = contenido.imagenes
    val tablas get() = contenido.tablas
}

/** Zoom y desplazamiento de la vista, para recordarlos entre notas */
data class Vista(val escala: Float, val despX: Float, val despY: Float, val pagina: Int = 0)

/** Área de una página que se queda a la vista aunque se desplace la nota, con su zoom y su sitio en la pantalla (en píxeles) */
data class AreaFijada(val pagina: Int, val area: RectF, val escala: Float, val x: Float, val y: Float = 0f)

class LienzoView(contexto: Context, private val render: Renderizador) : View(contexto) {

    interface Oyente {
        fun alCambiarDocumento(documento: Documento)
        fun alCambiarHistorial(puedeDeshacer: Boolean, puedeRehacer: Boolean)
        fun alCambiarSeleccion(rectPantalla: RectF?)
        /** Dónde poner el botón de soltar el área fijada, o null si no toca enseñarlo */
        fun alPedirSoltarFijada(rectPantalla: RectF?)
        fun alCambiarPagina(actual: Int, total: Int)
        fun alCambiarZoom(porcentaje: Int, bloqueado: Boolean)
        /** La fila o columna pedida se saldría de la hoja */
        fun alNoCaberTabla()
    }

    var oyente: Oyente? = null

    var documento = Documento()
        private set

    var utensilio = Utensilio.PLUMA
        set(valor) {
            if (valor != field && valor != Utensilio.LAZO) quitarSeleccion()
            field = valor
        }
    var color = 0xFF1D1D1F.toInt()
    var grosor = 5f
    var detectaPresion = true
    var borradoParcial = true
    var radioBorrador = 22f
    var colorAcento = 0xFF4F6BED.toInt()
    var figura = TipoFigura.RECTANGULO
    var ejes2D = OpcionesEjes()
    var ejes3D = OpcionesEjes(ModoEjes.POSITIVOS)
    var seleccionRectangular = false
    var trazoDiscontinuo = false
    var figuraDiscontinua = false
    var resaltadorTexto = false
    var accionDedo = AccionDedo.BORRAR
    var papelOscuro = false
        set(valor) {
            field = valor
            invalidarCache()
        }
    var resaltado: Pair<Int, RectF>? = null
        set(valor) {
            field = valor
            invalidate()
        }

    private val densidad = resources.displayMetrics.density

    // pantalla = mundo * escala + desplazamiento
    private var escala = 0f
    private var despX = 0f
    private var despY = 0f
    private var zoomBloqueado = false

    private enum class GestoDedos { NINGUNO, BORRAR, RELLENAR, BOTON, LAZO, VISTA, MOVER, VERTICE, IGNORADO }
    private enum class AccionLapiz { NINGUNA, DIBUJAR, FIGURA, BORRAR, RELLENAR, BOTON, LAZO, MOVER, ESCALAR, ESCALAR_ANCHO, VERTICE, MOVER_FIJADA, ESCALAR_FIJADA }

    // Los que cambian el documento mientras duran, y se deshacen si resulta que era un deslizar con dos dedos
    private val GestoDedos.edita get() = this == GestoDedos.BORRAR || this == GestoDedos.RELLENAR

    private var gesto = GestoDedos.NINGUNO
    private val dedos = HashMap<Int, PointF>()
    private var refCentroX = 0f
    private var refCentroY = 0f
    // Distancia entre dedos y escala al empezar el gesto de 2 dedos: el zoom se calcula siempre
    // relativo a estas dos, no de un frame al siguiente, para que la "zona muerta" del umbral
    // no se quede enganchada y siga aplicando zoom el resto del gesto tras un solo cambio brusco
    private var distanciaBase = 0f
    private var escalaBase = 0f

    private var idLapiz = -1
    private var ultimoLapiz = 0L
    private var accion = AccionLapiz.NINGUNA
    private var paginaActiva = 0
    // Punto del mundo que estaba en el centro de la pantalla en cada hoja de la pizarra, para volver
    // a ella donde se dejó sin tocar el zoom
    private val centrosPizarra = mutableMapOf<Int, PointF>()
    private val puntos = ListaFloat()
    private var inicioTrazo = 0L
    private val lazo = ArrayList<PointF>()
    private var documentoAntesGesto: Documento? = null
    private var posBorrador: PointF? = null
    // Con el lápiz elegido, tanto el dedo como el botón del lápiz óptico solo borran lo pintado a lápiz
    private var borrarSoloLapiz = false
    // Al bajar el primer dedo se espera un poco por si llega un segundo (deslizar con dos dedos no debe borrar nada)
    private var borrarPendiente: Runnable? = null

    /** Botón de debajo de una tabla: el que añade una fila (izquierda) o una columna (derecha) */
    private class BotonTabla(val pagina: Int, val tabla: Int, val fila: Boolean, val rect: RectF)
    private var botonPulsado: BotonTabla? = null
    private val posBoton = PointF()
    // Relleno en curso: la celda donde empezó, qué valor del ciclo se va poniendo y la última celda alcanzada
    private class Relleno(val pagina: Int, val tabla: Int, val fila: Int, val columna: Int, val paso: Int) { var ultima = 0 }
    private var relleno: Relleno? = null
    private val inicioRelleno = PointF()

    private var seleccion: SeleccionLienzo? = null
    // Página y rectángulo marcados con el cuadrado, aunque dentro solo haya fondo (un PDF) y nada que seleccionar
    private var areaElegida: Pair<Int, RectF>? = null
    var fijada: AreaFijada? = null
        private set
    // Cómo estaba al empezar a arrastrarla con el lápiz, y dónde se la cogió
    private var fijadaAntes: AreaFijada? = null
    private var agarreFijada = PointF()
    private var fijadaArrastrada = false
    // El botón de soltarla y el asa de escalarla solo salen al tocarla con el lápiz, y se esconden solos
    private var soltarVisible = false
    private val esconderSoltar = Runnable { mostrarSoltar(false) }
    // El área fijada se pinta una vez y se reutiliza mientras no cambie lo que muestra
    private var bitmapFijada: Bitmap? = null
    private var paginaPintada: Pagina? = null
    private var fondoPintado: Fondo? = null
    private var oscuroPintado = false
    private val pinturaEstirar = Paint(Paint.FILTER_BITMAP_FLAG)
    private var movDx = 0f
    private var movDy = 0f
    private var movFactor = 1f
    private var movAnchoExtra = 0f
    private var agarreX = 0f
    private var agarreY = 0f
    // Vértice de la figura seleccionada que se está arrastrando, y cómo va quedando la figura
    private var asaArrastrada = -1
    private var figuraEditada: Trazo? = null

    private val historial = ArrayDeque<Documento>()
    private val rehacer = ArrayDeque<Documento>()

    private var cache: Bitmap? = null
    private var cacheValida = false
    private val cacheTransformacion = FloatArray(3)

    private val pintura = Paint(Paint.ANTI_ALIAS_FLAG)
    private val colorMesa get() = if (papelOscuro) 0xFF121214.toInt() else 0xFFE9E7E2.toInt()

    companion object {
        // Cuánto tiene que cambiar la distancia entre los dos dedos (proporción) para que se entienda que hay intención de zoom
        private const val UMBRAL_ZOOM = 0.25f
        // Cuánto se espera tras bajar el primer dedo antes de borrar, por si llega un segundo (deslizar con dos dedos).
        // 80ms se quedaba corto: si el segundo dedo del gesto de scroll llegaba un poco tarde, el borrado ya
        // se había disparado antes de poder cancelarlo (aunque se revierte, se notaba el parpadeo)
        private const val RETRASO_BORRADO_DEDO = 180L
        private var portapapeles: Contenido? = null
        // Sello del portapapeles del sistema al copiar dentro del lienzo: si cambia, se copió algo después en otra app
        private var selloSistemaAlCopiar = 0L
    }

    // region Documento e historial

    fun cargar(doc: Documento, vista: Vista? = null, areaFijada: AreaFijada? = null) {
        documento = conPaginaLibre(doc)
        paginaActiva = 0
        centrosPizarra.clear()
        historial.clear()
        rehacer.clear()
        seleccion = null
        areaElegida = null
        mostrarSoltar(false)
        fijada = areaFijada?.takeIf { it.pagina in documento.paginas.indices }
        paginaPintada = null
        paginaPendiente = null
        ultimaVista = null
        if (vista != null && vista.escala > 0f) {
            if (documento.esPizarra) paginaActiva = vista.pagina.coerceIn(0, documento.paginas.lastIndex)
            escala = vista.escala
            despX = vista.despX
            despY = vista.despY
            if (width > 0) { limitar(); asegurarPagina(vista.pagina); notificarZoom() } else paginaPendiente = vista.pagina
        } else if (width > 0) ajustarAncho()
        invalidarCache()
        notificarHistorial()
        oyente?.alCambiarSeleccion(null)
        notificarFijada()
        notificarPagina()
    }

    /** Zoom, desplazamiento y página actuales, para recordarlos al salir de la nota */
    fun vistaActual() = ultimaVista ?: Vista(escala, despX, despY, if (documento.esPizarra) paginaActiva else paginaVisible())

    // Última vista con la vista ya medida: al salir de la nota la vista puede estar ya desmontada
    // o sin tamaño, y calcular ahí la página daba la primera
    private var ultimaVista: Vista? = null

    // Página que había que mostrar al abrir cuando aún no se conocía el tamaño de la vista
    private var paginaPendiente: Int? = null

    // Si con el desplazamiento guardado no se ve la página en la que se estaba (la vista tiene otro alto,
    // las páginas cambiaron de tamaño…), se salta al principio de esa página
    private fun asegurarPagina(pagina: Int) {
        if (documento.esPizarra || pagina !in documento.paginas.indices) return
        if (paginaVisible() != pagina) irAPagina(pagina)
    }

    // Siempre queda una hoja libre al final donde seguir escribiendo, salvo tras una página de PDF:
    // ahí no se añade sola (se hace con la flecha de siguiente página o desde el menú) para que
    // insertar un PDF no deje una hoja en blanco que luego no se pueda quitar
    private fun conPaginaLibre(doc: Documento): Documento {
        val ultima = doc.paginas.lastOrNull() ?: return doc
        return if (!doc.esPizarra && !ultima.vacia && ultima.pdf == null) doc.copy(paginas = doc.paginas + Pagina()) else doc
    }

    private fun confirmar(nuevo: Documento, anterior: Documento = documento) {
        historial.addLast(anterior)
        if (historial.size > 150) historial.removeFirst()
        rehacer.clear()
        aplicarDocumento(conPaginaLibre(nuevo))
    }

    private fun aplicarDocumento(doc: Documento) {
        val anterior = documento
        documento = doc
        seguirPaginaFijada(anterior)
        invalidarCache()
        notificarHistorial()
        oyente?.alCambiarDocumento(doc)
        notificarPagina()
    }

    // Se llama tras cualquier cambio de documento, zoom o desplazamiento
    private fun notificarPagina() {
        if (escala <= 0f) return
        if (width > 0 && height > 0 && paginaPendiente == null) ultimaVista = Vista(escala, despX, despY, if (documento.esPizarra) paginaActiva else paginaVisible())
        oyente?.alCambiarPagina(paginaVisible(), documento.paginas.size)
    }

    private fun notificarZoom() {
        if (escala <= 0f) return
        oyente?.alCambiarZoom((escala * 100).roundToInt(), zoomBloqueado)
    }

    fun deshacer() {
        val anterior = historial.removeLastOrNull() ?: return
        soltarSeleccion()
        rehacer.addLast(documento)
        aplicarDocumento(anterior)
    }

    fun rehacer() {
        val siguiente = rehacer.removeLastOrNull() ?: return
        soltarSeleccion()
        historial.addLast(documento)
        aplicarDocumento(siguiente)
    }

    private fun notificarHistorial() = oyente?.alCambiarHistorial(historial.isNotEmpty(), rehacer.isNotEmpty())

    private fun conPagina(doc: Documento, indice: Int, pagina: Pagina) =
        doc.copy(paginas = doc.paginas.toMutableList().also { it[indice] = pagina })

    private fun reemplazar(doc: Documento, indice: Int, quitar: Contenido, poner: Contenido): Documento {
        val pagina = doc.paginas[indice]
        val sinTrazos = quitar.trazos.toSet()
        val sinTextos = quitar.textos.toSet()
        val sinImagenes = quitar.imagenes.toSet()
        val sinTablas = quitar.tablas.toSet()
        return conPagina(
            doc, indice,
            pagina.copy(
                trazos = pagina.trazos.filter { it !in sinTrazos } + poner.trazos,
                textos = pagina.textos.filter { it !in sinTextos } + poner.textos,
                imagenes = pagina.imagenes.filter { it !in sinImagenes } + poner.imagenes,
                tablas = pagina.tablas.filter { it !in sinTablas } + poner.tablas,
            ),
        )
    }

    fun cambiarFondo(fondo: Fondo) = confirmar(documento.copy(fondo = fondo))

    fun paginaVisible() = paginaEn(mundoY(height / 2f))

    fun irAPagina(indice: Int) {
        if (documento.esPizarra) {
            val nuevo = indice.coerceIn(0, documento.paginas.lastIndex)
            if (nuevo == paginaActiva) return
            soltarSeleccion()
            cambiarHojaPizarra(nuevo)
            return
        }
        despY = -documento.arriba(indice) * escala + margenArriba()
        limitar()
        invalidarCache()
    }

    fun ultimaPagina() = irAPagina(documento.paginas.lastIndex)

    fun cambiarTamano(ancho: Float, alto: Float) {
        if (documento.esPizarra) return
        confirmar(documento.copy(ancho = ancho, alto = alto))
        ajustarAncho()
    }

    fun borrarPaginaVisible() = borrarPagina(paginaVisible())

    fun borrarPagina(indice: Int) {
        if (documento.paginas.size <= 1 || indice !in documento.paginas.indices) return
        soltarSeleccion()
        confirmar(documento.copy(paginas = documento.paginas.toMutableList().also { it.removeAt(indice) }))
        if (documento.esPizarra) {
            centrosPizarra.clear()
            val nueva = (if (indice < paginaActiva) paginaActiva - 1 else paginaActiva).coerceIn(0, documento.paginas.lastIndex)
            paginaActiva = -1
            cambiarHojaPizarra(nueva)
        }
    }

    /** Mueve la página de la posición "desde" a la posición "hasta", desde el menú de páginas */
    fun reordenarPaginas(desde: Int, hasta: Int) {
        if (desde == hasta || desde !in documento.paginas.indices || hasta !in documento.paginas.indices) return
        soltarSeleccion()
        confirmar(documento.copy(paginas = documento.paginas.toMutableList().also { it.add(hasta, it.removeAt(desde)) }))
        paginaActiva = when {
            paginaActiva == desde -> hasta
            desde < paginaActiva && paginaActiva <= hasta -> paginaActiva - 1
            hasta <= paginaActiva && paginaActiva < desde -> paginaActiva + 1
            else -> paginaActiva
        }
        if (documento.esPizarra) {
            centrosPizarra.clear()
            notificarPagina()
        }
    }

    /** Inserta las páginas de uno o varios PDF después de la visible; si la visible es la hoja libre
     * del final, las páginas ocupan su lugar, y no queda ninguna hoja en blanco detrás del último PDF */
    fun insertarPdfs(nuevas: List<Pagina>) {
        if (documento.esPizarra || nuevas.isEmpty()) return
        soltarSeleccion()
        val paginas = documento.paginas.toMutableList()
        val actual = paginaVisible().coerceIn(0, paginas.lastIndex)
        val posicion = if (actual == paginas.lastIndex && paginas[actual].vacia) paginas.removeAt(actual).let { actual } else actual + 1
        paginas.addAll(posicion, nuevas)
        val fin = posicion + nuevas.size
        if (fin == paginas.lastIndex && paginas[fin].vacia) paginas.removeAt(fin)
        confirmar(documento.copy(paginas = paginas))
        irAPagina(posicion)
    }

    /** Añade una hoja en blanco que es a su vez una pizarra infinita independiente, antes o después
     * de la actual, y pasa a ella */
    fun insertarPaginaPizarra(despues: Boolean) {
        if (!documento.esPizarra) return
        soltarSeleccion()
        val posicion = (if (despues) paginaActiva + 1 else paginaActiva).coerceIn(0, documento.paginas.size)
        guardarCentroPizarra()
        val anteriores = centrosPizarra.toMap()
        centrosPizarra.clear()
        anteriores.forEach { (i, c) -> centrosPizarra[if (i >= posicion) i + 1 else i] = c }
        confirmar(documento.copy(paginas = documento.paginas.toMutableList().also { it.add(posicion, Pagina()) }))
        paginaActiva = -1
        cambiarHojaPizarra(posicion)
    }

    /** Añade hojas en blanco al final de la pizarra hasta que haya "total", sin moverse de la actual */
    fun asegurarPaginasPizarra(total: Int) {
        val faltan = total - documento.paginas.size
        if (!documento.esPizarra || faltan <= 0) return
        confirmar(documento.copy(paginas = documento.paginas + List(faltan) { Pagina() }))
    }

    /** Inserta páginas junto a la visible, con su mismo tamaño si son en blanco */
    fun insertarPaginas(despues: Boolean, nuevas: List<Pagina>? = null) {
        if (documento.esPizarra) return
        soltarSeleccion()
        val actual = paginaVisible()
        val referencia = documento.paginas[actual]
        val paginas = nuevas ?: listOf(
            Pagina(
                ancho = documento.anchoDe(referencia).takeIf { it != documento.ancho } ?: 0f,
                alto = documento.altoDe(referencia).takeIf { it != documento.alto } ?: 0f,
            )
        )
        val posicion = if (despues) actual + 1 else actual
        confirmar(documento.copy(paginas = documento.paginas.toMutableList().also { it.addAll(posicion, paginas) }))
        irAPagina(posicion)
    }

    fun insertarTexto(pagina: Int, texto: Texto) {
        if (pagina > documento.paginas.lastIndex) return
        confirmar(conPagina(documento, pagina, documento.paginas[pagina].let { it.copy(textos = it.textos + texto) }))
    }

    fun insertarTrazo(pagina: Int, trazo: Trazo) {
        if (pagina > documento.paginas.lastIndex) return
        confirmar(conPagina(documento, pagina, documento.paginas[pagina].let { it.copy(trazos = it.trazos + trazo) }))
    }

    fun insertarImagenEn(pagina: Int, imagen: Imagen, tablas: List<Tabla> = emptyList()) {
        if (pagina > documento.paginas.lastIndex) return
        confirmar(conPagina(documento, pagina, documento.paginas[pagina].let { it.copy(imagenes = it.imagenes + imagen, tablas = it.tablas + tablas) }))
    }

    fun insertarTablaEn(pagina: Int, tabla: Tabla) {
        if (pagina > documento.paginas.lastIndex) return
        confirmar(conPagina(documento, pagina, documento.paginas[pagina].let { it.copy(tablas = it.tablas + tabla) }))
    }

    /** Coloca la imagen centrada en la vista y la deja seleccionada para moverla o escalarla */
    fun insertarImagen(archivo: String, anchoPx: Int, altoPx: Int) {
        if (anchoPx <= 0 || altoPx <= 0) return
        val indice = paginaVisible()
        val pagina = documento.paginas[indice]
        val maximo = min(if (documento.esPizarra) width / escala else documento.anchoDe(pagina), width / escala) * 0.6f
        val factor = min(1f, maximo / max(anchoPx, altoPx))
        val ancho = anchoPx * factor
        val alto = altoPx * factor
        val imagen = Imagen(archivo, mundoX(width / 2f) - documento.izquierda(indice) - ancho / 2, mundoY(height / 2f) - documento.arriba(indice) - alto / 2, ancho, alto)
        soltarSeleccion()
        confirmar(conPagina(documento, indice, pagina.copy(imagenes = pagina.imagenes + imagen)))
        seleccionar(indice, Contenido(imagenes = listOf(imagen)))
    }

    // endregion

    // region Selección

    fun seleccionActual() = seleccion

    private fun soltarSeleccion() {
        if (seleccion == null && areaElegida == null) return
        seleccion = null
        areaElegida = null
        movDx = 0f; movDy = 0f; movFactor = 1f; movAnchoExtra = 0f
        asaArrastrada = -1; figuraEditada = null
        invalidarCache()
        oyente?.alCambiarSeleccion(null)
    }

    fun quitarSeleccion() = soltarSeleccion()

    private fun seleccionar(pagina: Int, contenido: Contenido) {
        if (contenido.vacio) return soltarSeleccion()
        areaElegida = null
        seleccion = SeleccionLienzo(pagina, contenido, limitesDe(contenido))
        movDx = 0f; movDy = 0f; movFactor = 1f; movAnchoExtra = 0f
        asaArrastrada = -1; figuraEditada = null
        invalidarCache()
        notificarSeleccion()
    }

    /** Solo se puede estirar el ancho (sin tocar el tamaño de letra) cuando hay un único texto seleccionado */
    private fun textoUnicoSeleccionado(): Texto? {
        val sel = seleccion ?: return null
        if (sel.trazos.isNotEmpty() || sel.imagenes.isNotEmpty() || sel.tablas.isNotEmpty()) return null
        return sel.textos.singleOrNull()
    }

    private fun anchoMinimoTexto(texto: Texto) = texto.tamano * 1.5f

    /** Una figura seleccionada sola (sin nada más) cuyos vértices se pueden arrastrar */
    private fun figuraSeleccionada(): Trazo? {
        val sel = seleccion ?: return null
        if (sel.textos.isNotEmpty() || sel.imagenes.isNotEmpty() || sel.tablas.isNotEmpty()) return null
        return sel.trazos.singleOrNull()?.takeIf { Geometria.asas(it).isNotEmpty() }
    }

    /** Las asas de la figura seleccionada en coordenadas de pantalla, siguiendo el arrastre o escalado en curso */
    private fun asasEnPantalla(): List<PointF> {
        val sel = seleccion ?: return emptyList()
        val editada = figuraEditada
        val figura = editada ?: figuraSeleccionada() ?: return emptyList()
        val o = sel.limites
        val izquierda = documento.izquierda(sel.pagina)
        val arriba = documento.arriba(sel.pagina)
        return Geometria.asas(figura).map { p ->
            val x = if (editada != null) p.x else (p.x - o.left) * movFactor + o.left + movDx
            val y = if (editada != null) p.y else (p.y - o.top) * movFactor + o.top + movDy
            PointF((x + izquierda) * escala + despX, (y + arriba) * escala + despY)
        }
    }

    /** El vértice más cercano al punto de pantalla, si lo hay a tiro, y a qué distancia está */
    private fun asaEn(sx: Float, sy: Float): Pair<Int, Float>? =
        asasEnPantalla().withIndex()
            .map { (i, p) -> i to hypot(p.x - sx, p.y - sy) }
            .filter { it.second < 26 * densidad }
            .minByOrNull { it.second }

    private fun moverVertice(sx: Float, sy: Float) {
        val sel = seleccion ?: return
        val figura = figuraSeleccionada() ?: return
        val lx = mundoX(sx) - documento.izquierda(sel.pagina)
        val ly = mundoY(sy) - documento.arriba(sel.pagina)
        figuraEditada = Geometria.moverAsa(figura, asaArrastrada, lx, ly)
        notificarSeleccion()
    }

    private fun aplicarEdicionFigura() {
        val sel = seleccion
        val nueva = figuraEditada
        asaArrastrada = -1
        figuraEditada = null
        if (sel == null || nueva == null) return invalidarCache()
        val contenido = Contenido(trazos = listOf(nueva))
        confirmar(reemplazar(documento, sel.pagina, sel.contenido, contenido))
        seleccionar(sel.pagina, contenido)
    }

    private fun descartarEdicionFigura() {
        asaArrastrada = -1
        figuraEditada = null
        notificarSeleccion()
    }

    /** Lo que hay bajo un punto de la página: un texto, si no el trazo más cercano y si no una imagen */
    private fun elementoEn(indice: Int, lx: Float, ly: Float): Contenido? {
        val pagina = documento.paginas.getOrNull(indice) ?: return null
        pagina.textos.lastOrNull { render.limitesTexto(it).contains(lx, ly) }?.let { return Contenido(textos = listOf(it)) }
        val radio = 14 * densidad / escala
        pagina.trazos
            .filter { RectF(it.limites).apply { inset(-radio, -radio) }.contains(lx, ly) }
            .map { it to Geometria.distancia(it, lx, ly) - it.anchoMaximo / 2 }
            .filter { it.second < radio }
            .minByOrNull { it.second }
            ?.let { return Contenido(trazos = listOf(it.first)) }
        pagina.tablas.lastOrNull { it.limites.contains(lx, ly) }?.let { return conLoEscrito(pagina, it) }
        pagina.imagenes.lastOrNull { lx >= it.x && lx <= it.x + it.ancho && ly >= it.y && ly <= it.y + it.alto }
            ?.let { return Contenido(imagenes = listOf(it)) }
        return null
    }

    /** La tabla con lo que se ha escrito encima, para que se muevan y escalen juntos */
    private fun conLoEscrito(pagina: Pagina, tabla: Tabla): Contenido {
        val r = tabla.limites
        return Contenido(
            pagina.trazos.filter { r.contains(it.limites.centerX(), it.limites.centerY()) },
            pagina.textos.filter { t -> render.limitesTexto(t).let { r.contains(it.centerX(), it.centerY()) } },
            tablas = listOf(tabla),
        )
    }

    private fun limitesDe(contenido: Contenido): RectF {
        val r = RectF()
        contenido.trazos.forEach { r.union(it.limites) }
        contenido.textos.forEach { r.union(render.limitesTexto(it)) }
        contenido.imagenes.forEach { r.union(it.x, it.y, it.x + it.ancho, it.y + it.alto) }
        contenido.tablas.forEach { r.union(it.limites) }
        return r
    }

    private fun rectSeleccionMundo(): RectF? {
        val sel = seleccion ?: return null
        val o = figuraEditada?.limites ?: sel.limites
        val arriba = documento.arriba(sel.pagina)
        val izquierda = documento.izquierda(sel.pagina)
        return RectF(
            o.left + movDx + izquierda, o.top + movDy + arriba,
            o.left + o.width() * movFactor + movDx + movAnchoExtra + izquierda, o.top + o.height() * movFactor + movDy + arriba,
        )
    }

    private fun notificarSeleccion() {
        val r = rectSeleccionMundo() ?: areaElegida?.let { (pagina, area) ->
            RectF(area).apply { offset(documento.izquierda(pagina), documento.arriba(pagina)) }
        }
        oyente?.alCambiarSeleccion(r?.let { RectF(it.left * escala + despX, it.top * escala + despY, it.right * escala + despX, it.bottom * escala + despY) })
    }

    private fun aplicarTransformacionSeleccion() {
        val sel = seleccion ?: return
        if (movAnchoExtra != 0f) {
            val texto = textoUnicoSeleccionado() ?: return
            val ancho = (texto.ancho + movAnchoExtra).coerceAtLeast(anchoMinimoTexto(texto))
            val nuevo = Contenido(textos = listOf(texto.copy(ancho = ancho)))
            confirmar(reemplazar(documento, sel.pagina, sel.contenido, nuevo))
            seleccionar(sel.pagina, nuevo)
            return
        }
        if (movDx == 0f && movDy == 0f && movFactor == 1f) return
        val o = sel.limites
        val nuevo = sel.contenido.transformado(o.left, o.top, movFactor, movDx, movDy)
        confirmar(reemplazar(documento, sel.pagina, sel.contenido, nuevo))
        seleccionar(sel.pagina, nuevo)
    }

    fun borrarSeleccion() {
        val sel = seleccion ?: return
        soltarSeleccion()
        confirmar(reemplazar(documento, sel.pagina, sel.contenido, Contenido()))
    }

    fun copiarSeleccion() {
        val sel = seleccion ?: return
        val o = sel.limites
        portapapeles = sel.contenido.transformado(o.left, o.top, 1f, -o.left, -o.top)
        selloSistemaAlCopiar = selloPortapapelesSistema()
    }

    fun hayPortapapeles() = portapapeles != null

    fun sistemaCopiadoDespues() = selloPortapapelesSistema() != selloSistemaAlCopiar

    // Solo la descripción (no el contenido), para no disparar el aviso de acceso al portapapeles
    private fun selloPortapapelesSistema(): Long =
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.primaryClipDescription?.timestamp ?: 0L

    // Copia y pega a la vez, en la misma página y algo desplazado para que se vea; queda seleccionado el duplicado
    fun duplicarSeleccion() {
        val sel = seleccion ?: return
        copiarSeleccion()
        val desplazamiento = 40f
        val nuevo = sel.contenido.transformado(0f, 0f, 1f, desplazamiento, desplazamiento)
        soltarSeleccion()
        confirmar(reemplazar(documento, sel.pagina, Contenido(), nuevo))
        seleccionar(sel.pagina, nuevo)
    }

    /** Inserta la tabla centrada en la vista (más pequeña si no cabe en la hoja) */
    fun insertarTabla(tabla: Tabla) {
        val indice = paginaVisible()
        val pagina = documento.paginas[indice]
        val margen = 24f
        val t = if (documento.esPizarra) tabla else tabla.ajustada(documento.anchoDe(pagina) - margen * 2)
        var x = mundoX(width / 2f) - documento.izquierda(indice) - t.ancho / 2
        var y = mundoY(height / 2f) - documento.arriba(indice) - t.alto / 2
        if (!documento.esPizarra) {
            x = x.coerceIn(margen, max(margen, documento.anchoDe(pagina) - t.ancho - margen))
            y = y.coerceIn(margen, max(margen, documento.altoDe(pagina) - t.alto - margen))
        }
        soltarSeleccion()
        insertarTablaEn(indice, t.copy(x = x, y = y))
    }

    // region Tablas

    private fun conTabla(indicePagina: Int, indice: Int, tabla: Tabla): Documento {
        val pagina = documento.paginas[indicePagina]
        return conPagina(documento, indicePagina, pagina.copy(tablas = pagina.tablas.toMutableList().also { it[indice] = tabla }))
    }

    /** La celda que se rellena tocándola que hay bajo un punto de la pantalla */
    private fun celdaRellenable(sx: Float, sy: Float): Relleno? {
        val indice = paginaEn(mundoY(sy))
        val lx = mundoX(sx) - documento.izquierda(indice)
        val ly = mundoY(sy) - documento.arriba(indice)
        val tablas = documento.paginas[indice].tablas
        for (i in tablas.indices.reversed()) {
            val (f, c) = tablas[i].celdaEn(lx, ly) ?: continue
            if (!tablas[i].rellenable(f, c)) return null
            val ciclo = tablas[i].ciclo(f)
            return Relleno(indice, i, f, c, ciclo.indexOf(tablas[i].siguiente(f, c)))
        }
        return null
    }

    private fun empezarRelleno(sx: Float, sy: Float) {
        val r = celdaRellenable(sx, sy) ?: return
        soltarSeleccion()
        documentoAntesGesto = documento
        relleno = r
        val tabla = documento.paginas[r.pagina].tablas[r.tabla]
        r.ultima = if (tabla.tipo == TipoTabla.VERDAD) r.fila else r.columna
        ponerCelda(r, r.fila, r.columna)
    }

    private fun ponerCelda(r: Relleno, fila: Int, columna: Int) {
        val tabla = documento.paginas[r.pagina].tablas[r.tabla]
        val valor = tabla.ciclo(fila)[r.paso]
        if (!tabla.rellenable(fila, columna) || tabla.valor(fila, columna) == valor) return
        documento = conTabla(r.pagina, r.tabla, tabla.conValor(fila, columna, valor))
        invalidarCache()
    }

    /** Al arrastrar se repite el valor: a lo largo del tiempo en los procesos, hacia abajo en la de la verdad */
    private fun rellenarHasta(sx: Float, sy: Float) {
        val r = relleno ?: return
        val tabla = documento.paginas[r.pagina].tablas[r.tabla]
        val vertical = tabla.tipo == TipoTabla.VERDAD
        val px = if (vertical) tabla.x else (mundoX(sx) - documento.izquierda(r.pagina)).coerceIn(tabla.x, tabla.x + tabla.ancho - 0.5f)
        val py = if (vertical) (mundoY(sy) - documento.arriba(r.pagina)).coerceIn(tabla.y, tabla.y + tabla.alto - 0.5f) else tabla.y
        val (f, c) = tabla.celdaEn(px, py) ?: return
        val actual = if (vertical) f else c
        while (r.ultima != actual) {
            r.ultima += if (actual > r.ultima) 1 else -1
            if (vertical) ponerCelda(r, r.ultima, r.columna) else ponerCelda(r, r.fila, r.ultima)
        }
    }

    /** Los botones de añadir fila y columna, justo debajo de cada tabla a la vista */
    private fun botonesTablas(): List<BotonTabla> {
        if (seleccion != null || documento.paginas.isEmpty()) return emptyList()
        val visibles = if (documento.esPizarra) listOf(paginaActiva.coerceIn(0, documento.paginas.lastIndex)) else documento.paginas.indices.toList()
        return visibles.flatMap { p ->
            documento.paginas[p].tablas.flatMapIndexed { i, t ->
                val izquierda = (t.x + documento.izquierda(p)) * escala + despX
                val derecha = izquierda + t.ancho * escala
                val arriba = (t.y + t.alto + documento.arriba(p)) * escala + despY + 4 * densidad
                val abajo = arriba + 32 * densidad
                // Con la tabla muy pequeña en pantalla se pisarían
                val ancho = 92 * densidad
                if (derecha - izquierda < ancho * (if (t.puedeCrecerFilas) 2 else 1) || arriba > height || abajo < 0) emptyList()
                else listOfNotNull(
                    if (t.puedeCrecerFilas) BotonTabla(p, i, true, RectF(izquierda, arriba, izquierda + ancho, abajo)) else null,
                    BotonTabla(p, i, false, RectF(derecha - ancho, arriba, derecha, abajo)),
                )
            }
        }
    }

    private fun botonEn(sx: Float, sy: Float) = botonesTablas().firstOrNull { it.rect.contains(sx, sy) }

    private fun soltarBoton(sx: Float, sy: Float) {
        val b = botonPulsado ?: return
        botonPulsado = null
        if (b.rect.contains(sx, sy)) ampliarTabla(b.pagina, b.tabla, b.fila)
    }

    private fun ampliarTabla(indicePagina: Int, indice: Int, fila: Boolean) {
        val pagina = documento.paginas.getOrNull(indicePagina) ?: return
        val tabla = pagina.tablas.getOrNull(indice) ?: return
        val nueva = if (fila) tabla.conFila() else tabla.conColumna()
        if (documento.esPizarra) return confirmar(conTabla(indicePagina, indice, nueva))
        val sobra = nueva.x + nueva.ancho - documento.anchoDe(pagina)
        if (nueva.y + nueva.alto > documento.altoDe(pagina) || nueva.ancho > documento.anchoDe(pagina)) {
            oyente?.alNoCaberTabla()
            return
        }
        if (fila || sobra <= 0f) return confirmar(conTabla(indicePagina, indice, nueva))
        // No cabe por la derecha pero sí corriéndola a la izquierda, con lo que lleve escrito
        val antes = conLoEscrito(pagina, tabla)
        confirmar(reemplazar(documento, indicePagina, antes, antes.copy(tablas = listOf(nueva)).transformado(0f, 0f, 1f, -sobra, 0f)))
    }

    private fun dibujarBotonesTablas(canvas: Canvas) {
        pintura.style = Paint.Style.FILL
        pintura.textSize = 14 * densidad
        for (b in botonesTablas()) {
            val pulsado = botonPulsado?.let { it.pagina == b.pagina && it.tabla == b.tabla && it.fila == b.fila } == true
            pintura.color = if (pulsado) colorAcento else if (papelOscuro) 0xFFA0A4AD.toInt() else 0xFF737883.toInt()
            pintura.textAlign = if (b.fila) Paint.Align.LEFT else Paint.Align.RIGHT
            canvas.drawText(if (b.fila) "+ Fila" else "+ Columna", if (b.fila) b.rect.left else b.rect.right, b.rect.centerY() - (pintura.ascent() + pintura.descent()) / 2, pintura)
        }
        pintura.textAlign = Paint.Align.LEFT
    }

    // endregion

    fun pegar() {
        val copiado = portapapeles ?: return
        val indice = paginaVisible()
        val limites = limitesDe(copiado)
        var dx = mundoX(width / 2f) - documento.izquierda(indice) - limites.width() / 2
        var dy = mundoY(height / 2f) - documento.arriba(indice) - limites.height() / 2
        if (!documento.esPizarra) {
            val pagina = documento.paginas[indice]
            dx = dx.coerceIn(0f, max(0f, documento.anchoDe(pagina) - limites.width()))
            dy = dy.coerceIn(0f, max(0f, documento.altoDe(pagina) - limites.height()))
        }
        val nuevo = copiado.transformado(0f, 0f, 1f, dx, dy)
        soltarSeleccion()
        confirmar(reemplazar(documento, indice, Contenido(), nuevo))
        seleccionar(indice, nuevo)
    }

    fun colorearSeleccion(nuevo: Int) {
        val sel = seleccion ?: return
        val coloreado = sel.contenido.copy(trazos = sel.trazos.map { it.conColor(nuevo) }, textos = sel.textos.map { it.copy(color = nuevo) }, tablas = sel.tablas.map { it.copy(color = nuevo) })
        confirmar(reemplazar(documento, sel.pagina, sel.contenido, coloreado))
        seleccionar(sel.pagina, coloreado)
    }

    fun cambiarTamanoTextos(nuevo: Float) {
        val sel = seleccion ?: return
        if (sel.textos.isEmpty()) return
        val tamano = nuevo.coerceIn(12f, 400f)
        val textos = sel.textos.map { t ->
            val ancho = max(t.ancho * tamano / t.tamano, render.medirAncho(t.contenido, tamano, t.fuente) + tamano * 0.3f)
            t.copy(tamano = tamano, ancho = ancho)
        }
        confirmar(reemplazar(documento, sel.pagina, Contenido(textos = sel.textos), Contenido(textos = textos)))
        seleccionar(sel.pagina, sel.contenido.copy(textos = textos))
    }

    // No depende de que la selección siga activa: así se puede soltar la selección para seguir
    // escribiendo mientras se reconoce, y aun así aplicar el resultado cuando llega
    fun reemplazarTrazosPorTextos(pagina: Int, quitar: List<Trazo>, textos: List<Texto>) {
        confirmar(reemplazar(documento, pagina, Contenido(trazos = quitar), Contenido(textos = textos)))
    }

    /** Igual que reemplazarTrazosPorTextos, pero con la expresión ya tipografiada como imagen */
    fun reemplazarTrazosPorImagen(pagina: Int, quitar: List<Trazo>, imagen: Imagen) {
        confirmar(reemplazar(documento, pagina, Contenido(trazos = quitar), Contenido(imagenes = listOf(imagen))))
    }

    /** recorte: izquierda, arriba, derecha, abajo en píxeles de la imagen original */
    fun recortarImagenSeleccionada(recorte: List<Int>) {
        val sel = seleccion ?: return
        val imagen = sel.imagenes.singleOrNull() ?: return
        val anchoRecorte = (recorte[2] - recorte[0]).coerceAtLeast(1)
        val altoRecorte = (recorte[3] - recorte[1]).coerceAtLeast(1)
        val centroY = imagen.y + imagen.alto / 2
        val nuevoAlto = imagen.ancho * altoRecorte / anchoRecorte
        val nueva = imagen.copy(recorte = recorte, y = centroY - nuevoAlto / 2, alto = nuevoAlto)
        confirmar(reemplazar(documento, sel.pagina, Contenido(imagenes = listOf(imagen)), Contenido(imagenes = listOf(nueva))))
        seleccionar(sel.pagina, sel.contenido.copy(imagenes = listOf(nueva)))
    }

    // endregion

    // region Área fijada

    /** Deja fija arriba el área marcada con el cuadrado o, si no la hay, lo que ocupa la selección */
    fun fijarSeleccion() {
        val (pagina, area) = areaElegida
            ?: seleccion?.let { it.pagina to RectF(it.limites).apply { inset(-16f, -16f) } }
            ?: return
        soltarSeleccion()
        fijada = AreaFijada(pagina, area, min(escala, height * 0.4f / area.height()), (area.left + documento.izquierda(pagina)) * escala + despX)
        paginaPintada = null
        recolocarTrasFijar()
    }

    fun quitarFijada() {
        if (fijada == null) return
        olvidarFijada()
        recolocarTrasFijar()
    }

    private fun olvidarFijada() {
        fijada = null
        paginaPintada = null
        bitmapFijada = null
        mostrarSoltar(false)
    }

    private fun recolocarTrasFijar() {
        limitar()
        invalidarCache()
        notificarFijada()
    }

    private fun mostrarSoltar(visible: Boolean) {
        removeCallbacks(esconderSoltar)
        soltarVisible = visible
        if (visible) postDelayed(esconderSoltar, 4000)
        notificarFijada()
    }

    private fun notificarFijada() = oyente?.alPedirSoltarFijada(if (soltarVisible) rectFijada() else null)

    // Las páginas se pueden mover, insertar o borrar: el área sigue a la suya, y si se borra deja de estar fija
    private fun seguirPaginaFijada(anterior: Documento) {
        val actual = fijada ?: return
        val pagina = anterior.paginas.getOrNull(actual.pagina)
        val indice = documento.paginas.indexOfFirst { it === pagina }
        when {
            indice >= 0 -> if (indice != actual.pagina) fijada = actual.copy(pagina = indice)
            documento.paginas.size < anterior.paginas.size || actual.pagina > documento.paginas.lastIndex -> olvidarFijada()
        }
    }

    private fun escalaFijada(f: AreaFijada) =
        minOf(f.escala, width / f.area.width(), height / f.area.height())

    /** Dónde se pinta el área fijada en la pantalla */
    private fun rectFijada(): RectF? {
        val f = fijada ?: return null
        if (width == 0 || height == 0) return null
        val e = escalaFijada(f)
        val ancho = f.area.width() * e
        val izquierda = f.x.coerceIn(0f, max(0f, width - ancho))
        val alto = f.area.height() * e
        val arriba = f.y.coerceIn(0f, max(0f, height - alto))
        return RectF(izquierda, arriba, izquierda + ancho, arriba + alto)
    }

    /** El asa de escalar, en la esquina de abajo a la derecha y siempre dentro de la pantalla */
    private fun asaFijada(r: RectF) = PointF(min(r.right, width - 12 * densidad), min(r.bottom, height - 12 * densidad))

    /** Coge el área fijada si el lápiz ha bajado sobre ella o sobre su asa */
    private fun agarrarFijada(sx: Float, sy: Float): Boolean {
        val r = rectFijada() ?: return false
        val asa = asaFijada(r)
        accion = when {
            soltarVisible && hypot(asa.x - sx, asa.y - sy) < 28 * densidad -> AccionLapiz.ESCALAR_FIJADA
            r.contains(sx, sy) -> AccionLapiz.MOVER_FIJADA
            else -> return false
        }
        fijadaAntes = fijada
        agarreFijada.set(sx, sy)
        fijadaArrastrada = false
        removeCallbacks(esconderSoltar)
        // Se parte de donde se ve, que puede no ser donde se dejó si la pantalla ha cambiado de tamaño
        fijada = fijada?.let { it.copy(escala = escalaFijada(it), x = r.left, y = r.top) }
        return true
    }

    private fun arrastrarFijada(sx: Float, sy: Float) {
        val f = fijada ?: return
        val r = rectFijada() ?: return
        if (!fijadaArrastrada) {
            // Hasta que no se mueve un poco es un toque
            if (hypot(sx - agarreFijada.x, sy - agarreFijada.y) < 6 * densidad) return
            fijadaArrastrada = true
            agarreFijada.set(sx, sy)
            return
        }
        fijada = if (accion == AccionLapiz.MOVER_FIJADA) f.copy(
            x = (f.x + sx - agarreFijada.x).coerceIn(0f, max(0f, width - r.width())),
            y = (f.y + sy - agarreFijada.y).coerceIn(0f, max(0f, height - r.height())),
        ) else {
            val antes = hypot(agarreFijada.x - r.left, agarreFijada.y - r.top)
            val maxima = min((width - r.left) / f.area.width(), (height - r.top) / f.area.height())
            val minima = min(maxima, 80 * densidad / f.area.width())
            f.copy(escala = (f.escala * hypot(sx - r.left, sy - r.top) / max(antes, 1f)).coerceIn(minima, maxima))
        }
        agarreFijada.set(sx, sy)
        notificarFijada()
    }

    private fun soltarArrastreFijada() {
        val eraToque = !fijadaArrastrada
        fijadaAntes = null
        fijadaArrastrada = false
        accion = AccionLapiz.NINGUNA
        // Un toque enseña o esconde los controles; tras arrastrarla se quedan un momento a mano
        mostrarSoltar(if (eraToque) !soltarVisible else true)
        if (!eraToque) recolocarTrasFijar()
    }

    private fun enFijada(sx: Float, sy: Float) = rectFijada()?.contains(sx, sy) == true

    /** Hueco sobre la primera página: con un área fijada arriba baja, para que no tape el principio de la hoja */
    private fun margenArriba() = 24 * densidad + (rectFijada()?.takeIf { it.top < 24 * densidad }?.bottom ?: 0f)

    private fun dibujarFijada(canvas: Canvas) {
        val f = fijada ?: return
        val r = rectFijada() ?: return
        dibujarCopiaFijada(canvas, f, r)
        if (!soltarVisible) return
        val asa = asaFijada(r)
        pintura.style = Paint.Style.FILL
        pintura.color = colorAcento
        canvas.drawCircle(asa.x, asa.y, 9 * densidad, pintura)
        pintura.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(asa.x, asa.y, 4 * densidad, pintura)
    }

    private fun dibujarCopiaFijada(canvas: Canvas, f: AreaFijada, r: RectF) {
        // Mientras se escala se estira la copia que ya hay; al soltar se vuelve a pintar nítida
        if (accion == AccionLapiz.ESCALAR_FIJADA) bitmapFijada?.let {
            canvas.drawBitmap(it, null, r, pinturaEstirar)
            return
        }
        val pagina = documento.paginas.getOrNull(f.pagina) ?: return
        val ancho = r.width().roundToInt().coerceAtLeast(1)
        val alto = r.height().roundToInt().coerceAtLeast(1)
        val previo = bitmapFijada?.takeIf { it.width == ancho && it.height == alto }
        val alDia = paginaPintada === pagina && fondoPintado == documento.fondo && oscuroPintado == papelOscuro
        // Mientras se borra no se repinta en cada movimiento, solo al terminar
        val bitmap = if (previo != null && (alDia || (paginaPintada != null && documentoAntesGesto != null))) previo
        else (previo ?: Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)).also {
            val e = escalaFijada(f)
            it.eraseColor(render.colorPapel(papelOscuro))
            val lienzo = Canvas(it)
            lienzo.scale(e, e)
            lienzo.translate(-f.area.left, -f.area.top)
            render.dibujarPagina(lienzo, pagina, documento, papelOscuro, visible = f.area, escalaVista = e, sincrono = false)
            bitmapFijada = it
            paginaPintada = pagina
            fondoPintado = documento.fondo
            oscuroPintado = papelOscuro
        }
        canvas.drawBitmap(bitmap, r.left, r.top, null)
    }

    // endregion

    // region Transformación

    private fun mundoX(sx: Float) = (sx - despX) / escala
    private fun mundoY(sy: Float) = (sy - despY) / escala
    private fun paginaEn(my: Float) =
        if (documento.esPizarra) paginaActiva
        else documento.indiceEn(my)

    override fun onSizeChanged(w: Int, h: Int, anteriorW: Int, anteriorH: Int) {
        if (w == 0 || h == 0) return
        if (escala == 0f) ajustarAncho() else limitar()
        paginaPendiente?.let { paginaPendiente = null; asegurarPagina(it) }
        invalidarCache()
        notificarFijada()
    }

    fun ajustarAncho() {
        if (width == 0) return
        if (documento.esPizarra) {
            val pagina = documento.paginas[paginaActiva.coerceIn(0, documento.paginas.lastIndex)]
            val contenido = render.limitesContenido(pagina)
            if (contenido == null) {
                escala = (width - 48 * densidad) / ANCHO_PAGINA
                despX = 24 * densidad
                despY = 24 * densidad
            } else {
                escala = min((width - 48 * densidad) / max(contenido.width(), 400f), (height - 48 * densidad) / max(contenido.height(), 400f))
                    .coerceIn(0.1f, 2f)
                despX = width / 2f - contenido.centerX() * escala
                despY = height / 2f - contenido.centerY() * escala
            }
        } else {
            escala = min((width - 48 * densidad) / documento.anchoMaximo, height * 1.6f / documento.alto)
            despY = margenArriba()
        }
        limitar()
        invalidarCache()
        notificarSeleccion()
        notificarZoom()
    }

    private fun guardarCentroPizarra() {
        if (escala > 0f && paginaActiva in documento.paginas.indices) centrosPizarra[paginaActiva] = PointF(mundoX(width / 2f), mundoY(height / 2f))
    }

    /** Pasa a otra hoja de la pizarra con el mismo zoom: vuelve a donde se dejó esa hoja o, si no se
     * ha visitado, se centra en su contenido (o en su esquina superior izquierda si está en blanco) */
    private fun cambiarHojaPizarra(nueva: Int) {
        if (escala <= 0f || width == 0) {
            paginaActiva = nueva
            ajustarAncho()
            return
        }
        guardarCentroPizarra()
        paginaActiva = nueva
        val centro = centrosPizarra[nueva] ?: render.limitesContenido(documento.paginas[nueva])?.let { PointF(it.centerX(), it.centerY()) }
        if (centro != null) {
            despX = width / 2f - centro.x * escala
            despY = height / 2f - centro.y * escala
        } else {
            despX = 24 * densidad
            despY = margenArriba()
        }
        limitar()
        invalidarCache()
        notificarSeleccion()
        notificarZoom()
    }

    fun alternarBloqueoZoom() {
        zoomBloqueado = !zoomBloqueado
        notificarZoom()
    }

    /** Vuelve al 100% (un punto del documento = un píxel), centrado en la vista actual */
    fun restablecerZoom() {
        if (escala <= 0f || escala == 1f) return
        aplicarZoom(1f / escala, width / 2f, height / 2f)
        limitar()
        invalidarCache()
        notificarSeleccion()
    }

    private fun limitar() {
        if (documento.esPizarra) {
            // La pizarra es infinita hacia la derecha y hacia abajo, pero no se puede scrolear más allá
            // de su esquina superior izquierda (con el mismo margen que al abrir una pizarra en blanco)
            val margen = 24 * densidad
            despX = despX.coerceAtMost(margen)
            despY = despY.coerceAtMost(margenArriba())
            notificarPagina()
            return
        }
        val margen = 24 * densidad
        val anchoContenido = documento.anchoMaximo * escala
        despX = if (anchoContenido <= width) (width - anchoContenido) / 2
        else despX.coerceIn(width - anchoContenido - margen, margen)
        val altoContenido = documento.altoTotal * escala
        val superior = margenArriba()
        despY = despY.coerceIn(min(superior, height - altoContenido - margen), superior)
        notificarPagina()
    }

    private fun zoom(factor: Float, cx: Float, cy: Float) {
        if (zoomBloqueado) return
        aplicarZoom(factor, cx, cy)
    }

    private fun aplicarZoom(factor: Float, cx: Float, cy: Float) {
        val nueva = (escala * factor).coerceIn(if (documento.esPizarra) 0.05f else 0.2f, 8f)
        val real = nueva / escala
        despX = cx - (cx - despX) * real
        despY = cy - (cy - despY) * real
        escala = nueva
        notificarZoom()
    }

    // endregion

    // region Entrada

    private fun esLapiz(e: MotionEvent, i: Int) = when (e.getToolType(i)) {
        MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.TOOL_TYPE_ERASER, MotionEvent.TOOL_TYPE_MOUSE -> true
        else -> false
    }

    override fun onHoverEvent(e: MotionEvent): Boolean {
        if (esLapiz(e, 0)) ultimoLapiz = e.eventTime
        return super.onHoverEvent(e)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (escala == 0f) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> punteroAbajo(e, e.actionIndex)
            MotionEvent.ACTION_MOVE -> mover(e)
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP ->
                punteroArriba(e, e.actionIndex, e.flags and MotionEvent.FLAG_CANCELED != 0)
            MotionEvent.ACTION_CANCEL -> cancelarTodo()
        }
        return true
    }

    private fun punteroAbajo(e: MotionEvent, i: Int) {
        val id = e.getPointerId(i)
        if (esLapiz(e, i)) {
            if (idLapiz != -1) return
            if (gesto.edita) { cancelarBorradoPendiente(); confirmarGesto() }
            botonPulsado = null
            if (gesto == GestoDedos.LAZO) lazo.clear()
            if (gesto != GestoDedos.NINGUNO) gesto = GestoDedos.IGNORADO
            idLapiz = id
            ultimoLapiz = e.eventTime
            requestUnbufferedDispatch(e)
            // Sobre el área fijada no se escribe (es una copia, y el trazo iría a lo que tapa): se mueve o se escala
            if (!agarrarFijada(e.getX(i), e.getY(i))) {
                if (soltarVisible) mostrarSoltar(false)
                empezarLapiz(e, i)
            }
            return
        }
        dedos[id] = PointF(e.getX(i), e.getY(i))
        if (dedos.size > 1) botonPulsado = null
        if (dedos.size > 1 && gesto.edita) {
            // Ha llegado un segundo dedo: era el principio de un gesto de deslizar con dos dedos, no un borrado
            cancelarBorradoPendiente()
            revertirGesto()
        }
        if (dedos.size > 1 && gesto == GestoDedos.VERTICE) descartarEdicionFigura()
        // Igual: con un segundo dedo el lazo que se empezaba a dibujar era en realidad un desplazamiento
        if (dedos.size > 1 && gesto == GestoDedos.LAZO) lazo.clear()
        if (dedos.size > 1 && gesto == GestoDedos.MOVER) {
            // Igual que con el borrado: un segundo dedo indica que era un deslizar con dos dedos, no arrastrar la selección
            movDx = 0f; movDy = 0f
            notificarSeleccion()
        }
        val sobreFijada = enFijada(e.getX(i), e.getY(i))
        val asa = if (dedos.size == 1 && idLapiz == -1 && !sobreFijada) asaEn(e.getX(i), e.getY(i)) else null
        gesto = when {
            idLapiz != -1 -> GestoDedos.IGNORADO
            asa != null && asa.second < distanciaAsaEscalar(e.getX(i), e.getY(i)) -> {
                paginaActiva = seleccion!!.pagina
                asaArrastrada = asa.first
                GestoDedos.VERTICE
            }
            dedos.size == 1 && !sobreFijada && dentroDeSeleccion(e.getX(i), e.getY(i)) -> {
                // Al haber algo seleccionado (p. ej. una imagen), tocarlo con un dedo lo arrastra en vez de borrar
                val sel = seleccion!!
                paginaActiva = sel.pagina
                agarreX = mundoX(e.getX(i)) - documento.izquierda(sel.pagina)
                agarreY = mundoY(e.getY(i)) - documento.arriba(sel.pagina)
                GestoDedos.MOVER
            }
            dedos.size == 1 -> {
                val boton = if (sobreFijada) null else botonEn(e.getX(i), e.getY(i))
                if (gesto == GestoDedos.IGNORADO || e.eventTime - ultimoLapiz < 500 || esPalma(e, i)) GestoDedos.IGNORADO
                else if (boton != null) {
                    botonPulsado = boton
                    GestoDedos.BOTON
                }
                else if (sobreFijada || fueraDelPapel(e.getX(i), e.getY(i))) {
                    // Fuera del papel (o sobre el área fijada) no hay nada que borrar ni seleccionar: un dedo desplaza la vista
                    soltarSeleccion()
                    tomarReferencias()
                    GestoDedos.VISTA
                } else if (utensilio != Utensilio.BORRADOR && celdaRellenable(e.getX(i), e.getY(i)) != null) {
                    inicioRelleno.set(e.getX(i), e.getY(i))
                    esperarSegundoDedo(id)
                    GestoDedos.RELLENAR
                } else if (accionDedo == AccionDedo.NADA) GestoDedos.IGNORADO
                else if (accionDedo == AccionDedo.SELECCIONAR) {
                    // Un dedo selecciona como el lazo: un toque elige lo tocado, arrastrar rodea
                    paginaActiva = paginaEn(mundoY(e.getY(i)))
                    lazo.clear()
                    lazo.add(PointF(mundoX(e.getX(i)) - documento.izquierda(paginaActiva), mundoY(e.getY(i)) - documento.arriba(paginaActiva)))
                    GestoDedos.LAZO
                } else {
                    // Un dedo borra, tanto si es un toque como si se arrastra (como la goma del lápiz), pero
                    // se espera un poco antes de borrar nada por si es el principio de un deslizar con dos dedos
                    esperarSegundoDedo(id)
                    GestoDedos.BORRAR
                }
            }
            else -> {
                tomarReferencias()
                GestoDedos.VISTA
            }
        }
        invalidate()
    }

    /** Si hay algo seleccionado y el punto cae sobre ello (con el mismo margen que usa el lápiz para arrastrarlo) */
    private fun dentroDeSeleccion(sx: Float, sy: Float): Boolean {
        val sel = seleccion ?: return false
        if (sel.pagina != paginaEn(mundoY(sy))) return false
        val lx = mundoX(sx) - documento.izquierda(sel.pagina)
        val ly = mundoY(sy) - documento.arriba(sel.pagina)
        return RectF(sel.limites).apply { inset(-16 / escala, -16 / escala) }.contains(lx, ly)
    }

    /** En los márgenes de la mesa o en el hueco entre páginas; la pizarra es toda papel */
    private fun fueraDelPapel(sx: Float, sy: Float): Boolean {
        if (documento.esPizarra) return false
        val indice = paginaEn(mundoY(sy))
        val pagina = documento.paginas[indice]
        val lx = mundoX(sx) - documento.izquierda(indice)
        val ly = mundoY(sy) - documento.arriba(indice)
        return lx < 0f || ly < 0f || lx > documento.anchoDe(pagina) || ly > documento.altoDe(pagina)
    }

    private fun esperarSegundoDedo(id: Int) {
        val runnable = Runnable { dedos[id]?.let(::empezarEdicionDedo) }
        borrarPendiente = runnable
        postDelayed(runnable, RETRASO_BORRADO_DEDO)
    }

    private fun empezarEdicionDedo(punto: PointF) {
        if (gesto != GestoDedos.RELLENAR) return empezarBorradoDedo(punto)
        borrarPendiente = null
        // Desde donde bajó el dedo, aunque ya se haya movido mientras se esperaba al segundo
        empezarRelleno(inicioRelleno.x, inicioRelleno.y)
        rellenarHasta(punto.x, punto.y)
    }

    private fun cancelarBorradoPendiente() {
        borrarPendiente?.let(::removeCallbacks)
        borrarPendiente = null
    }

    private fun empezarBorradoDedo(punto: PointF) {
        borrarPendiente = null
        borrarSoloLapiz = utensilio == Utensilio.LAPIZ
        soltarSeleccion()
        documentoAntesGesto = documento
        borrarEn(punto.x, punto.y)
        invalidate()
    }

    private fun esPalma(e: MotionEvent, i: Int) = e.getTouchMajor(i) > 110 * densidad

    private fun mover(e: MotionEvent) {
        if (idLapiz != -1) {
            val i = e.findPointerIndex(idLapiz)
            if (i >= 0) {
                for (h in 0 until e.historySize) {
                    moverLapiz(e.getHistoricalX(i, h), e.getHistoricalY(i, h), e.getHistoricalPressure(i, h), e.getHistoricalEventTime(h))
                }
                moverLapiz(e.getX(i), e.getY(i), e.getPressure(i), e.eventTime)
            }
        }
        if (gesto == GestoDedos.RELLENAR && documentoAntesGesto != null) {
            val i = dedos.keys.firstOrNull()?.let(e::findPointerIndex) ?: -1
            if (i >= 0) rellenarHasta(e.getX(i), e.getY(i))
        }
        if (gesto == GestoDedos.BORRAR && documentoAntesGesto != null) {
            val id = dedos.keys.firstOrNull() ?: return
            val i = e.findPointerIndex(id)
            if (i >= 0) {
                for (h in 0 until e.historySize) borrarEn(e.getHistoricalX(i, h), e.getHistoricalY(i, h))
                borrarEn(e.getX(i), e.getY(i))
            }
        }
        if (gesto == GestoDedos.LAZO && lazo.isNotEmpty()) {
            val id = dedos.keys.firstOrNull() ?: return
            val i = e.findPointerIndex(id)
            if (i >= 0) ampliarLazo(mundoX(e.getX(i)) - documento.izquierda(paginaActiva), mundoY(e.getY(i)) - documento.arriba(paginaActiva))
        }
        if (gesto == GestoDedos.VERTICE) {
            val id = dedos.keys.firstOrNull() ?: return
            val i = e.findPointerIndex(id)
            if (i >= 0) moverVertice(e.getX(i), e.getY(i))
        }
        if (gesto == GestoDedos.MOVER) {
            val id = dedos.keys.firstOrNull() ?: return
            val i = e.findPointerIndex(id)
            if (i >= 0) {
                movDx = mundoX(e.getX(i)) - documento.izquierda(paginaActiva) - agarreX
                movDy = mundoY(e.getY(i)) - documento.arriba(paginaActiva) - agarreY
                notificarSeleccion()
            }
        }
        for (j in 0 until e.pointerCount) dedos[e.getPointerId(j)]?.set(e.getX(j), e.getY(j))
        if (gesto == GestoDedos.VISTA) {
            val (cx, cy, distancia) = centroYDistancia()
            despX += cx - refCentroX
            despY += cy - refCentroY
            // El factor de zoom se calcula siempre desde el principio del gesto (no de un frame al
            // siguiente) y con una zona muerta: hasta que el cambio de distancia no sea claro, no
            // hay zoom. Así un desplazamiento con la mano poco firme no lo dispara, y si se vuelve
            // a juntar los dedos a la distancia de partida, el zoom para (no se queda "enganchado")
            if (distanciaBase > 0f && escala > 0f) {
                val factor = distancia / distanciaBase
                val factorClaro = when {
                    factor > 1f + UMBRAL_ZOOM -> factor - UMBRAL_ZOOM
                    factor < 1f - UMBRAL_ZOOM -> factor + UMBRAL_ZOOM
                    else -> 1f
                }
                zoom((escalaBase * factorClaro) / escala, cx, cy)
            }
            refCentroX = cx; refCentroY = cy
            limitar()
            notificarSeleccion()
        }
        invalidate()
    }

    private fun centroYDistancia(): Triple<Float, Float, Float> {
        val cx = dedos.values.map { it.x }.average().toFloat()
        val cy = dedos.values.map { it.y }.average().toFloat()
        val distancia = dedos.values.map { hypot(it.x - cx, it.y - cy) }.average().toFloat()
        return Triple(cx, cy, distancia)
    }

    private fun tomarReferencias() {
        if (dedos.isEmpty()) return
        val (cx, cy, distancia) = centroYDistancia()
        refCentroX = cx; refCentroY = cy
        distanciaBase = distancia
        escalaBase = escala
    }

    private fun punteroArriba(e: MotionEvent, i: Int, cancelado: Boolean) {
        val id = e.getPointerId(i)
        if (id == idLapiz) {
            if (cancelado) cancelarLapiz() else terminarLapiz()
            idLapiz = -1
            ultimoLapiz = e.eventTime
        } else if (dedos.remove(id) != null) {
            when (gesto) {
                GestoDedos.BOTON -> {
                    if (cancelado) botonPulsado = null else soltarBoton(e.getX(i), e.getY(i))
                    gesto = GestoDedos.NINGUNO
                }
                GestoDedos.BORRAR, GestoDedos.RELLENAR -> {
                    cancelarBorradoPendiente()
                    if (documentoAntesGesto == null && !cancelado) empezarEdicionDedo(PointF(e.getX(i), e.getY(i)))
                    if (cancelado) revertirGesto() else confirmarGesto()
                    posBorrador = null
                    gesto = if (dedos.isEmpty()) GestoDedos.NINGUNO else GestoDedos.IGNORADO
                }
                GestoDedos.VISTA -> {
                    gesto = when {
                        dedos.size >= 2 -> GestoDedos.VISTA
                        dedos.isEmpty() -> GestoDedos.NINGUNO
                        else -> GestoDedos.IGNORADO
                    }
                    tomarReferencias()
                    invalidarCache()
                }
                GestoDedos.MOVER -> {
                    if (cancelado) { movDx = 0f; movDy = 0f; notificarSeleccion() } else aplicarTransformacionSeleccion()
                    gesto = GestoDedos.NINGUNO
                    invalidarCache()
                }
                GestoDedos.VERTICE -> {
                    if (cancelado) descartarEdicionFigura() else aplicarEdicionFigura()
                    gesto = GestoDedos.NINGUNO
                    invalidarCache()
                }
                GestoDedos.LAZO -> {
                    if (cancelado) lazo.clear() else terminarLazo()
                    gesto = GestoDedos.NINGUNO
                }
                else -> if (dedos.isEmpty() && idLapiz == -1) gesto = GestoDedos.NINGUNO
            }
        }
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            if (gesto.edita) {
                cancelarBorradoPendiente()
                if (documentoAntesGesto == null && !cancelado) empezarEdicionDedo(PointF(e.getX(i), e.getY(i)))
                if (cancelado) revertirGesto() else confirmarGesto()
            }
            dedos.clear()
            idLapiz = -1
            if (gesto != GestoDedos.NINGUNO) invalidarCache()
            gesto = GestoDedos.NINGUNO
            posBorrador = null
        }
        invalidate()
    }

    private fun cancelarTodo() {
        if (idLapiz != -1) cancelarLapiz()
        if (gesto.edita) { cancelarBorradoPendiente(); revertirGesto() }
        botonPulsado = null
        if (gesto == GestoDedos.MOVER) { movDx = 0f; movDy = 0f; notificarSeleccion() }
        if (gesto == GestoDedos.VERTICE) descartarEdicionFigura()
        if (gesto == GestoDedos.LAZO) lazo.clear()
        idLapiz = -1
        dedos.clear()
        gesto = GestoDedos.NINGUNO
        posBorrador = null
        invalidarCache()
    }

    private fun confirmarGesto() {
        val antes = documentoAntesGesto ?: return
        documentoAntesGesto = null
        if (antes !== documento) confirmar(documento, antes)
    }

    private fun revertirGesto() {
        documentoAntesGesto?.let {
            documento = it
            invalidarCache()
        }
        documentoAntesGesto = null
    }

    private fun empezarLapiz(e: MotionEvent, i: Int) {
        val sx = e.getX(i)
        val sy = e.getY(i)
        paginaActiva = paginaEn(mundoY(sy))
        val lx = mundoX(sx) - documento.izquierda(paginaActiva)
        val ly = mundoY(sy) - documento.arriba(paginaActiva)
        val boton = e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY or MotionEvent.BUTTON_SECONDARY) != 0
        val sel = seleccion
        val asa = if (sel != null) asaEn(sx, sy) else null
        val botonTabla = if (utensilio == Utensilio.BORRADOR || boton) null else botonEn(sx, sy)
        accion = when {
            botonTabla != null -> {
                botonPulsado = botonTabla
                posBoton.set(sx, sy)
                inicioTrazo = e.eventTime
                AccionLapiz.BOTON
            }
            // El botón del lápiz borra (como la goma), igual que la punta de borrador o el
            // utensilio Borrador seleccionado. Hay lápices que al pulsar el botón se anuncian como borrador
            boton || e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER || utensilio == Utensilio.BORRADOR -> {
                soltarSeleccion()
                borrarSoloLapiz = utensilio == Utensilio.LAPIZ
                documentoAntesGesto = documento
                borrarEn(sx, sy)
                AccionLapiz.BORRAR
            }
            sel != null && asa != null && asa.second < distanciaAsaEscalar(sx, sy) -> {
                paginaActiva = sel.pagina
                asaArrastrada = asa.first
                AccionLapiz.VERTICE
            }
            sel != null && sel.pagina == paginaActiva && cercaDelAsa(sx, sy) -> {
                agarreX = lx; agarreY = ly
                AccionLapiz.ESCALAR
            }
            sel != null && sel.pagina == paginaActiva && cercaDelAsaAncho(sx, sy) -> {
                agarreX = lx
                AccionLapiz.ESCALAR_ANCHO
            }
            sel != null && sel.pagina == paginaActiva &&
                RectF(sel.limites).apply { inset(-16 / escala, -16 / escala) }.contains(lx, ly) -> {
                agarreX = lx; agarreY = ly
                AccionLapiz.MOVER
            }
            utensilio == Utensilio.LAZO -> {
                soltarSeleccion()
                lazo.clear()
                lazo.add(PointF(lx, ly))
                AccionLapiz.LAZO
            }
            utensilio == Utensilio.FIGURA -> {
                soltarSeleccion()
                lazo.clear()
                lazo.add(PointF(lx, ly))
                lazo.add(PointF(lx, ly))
                AccionLapiz.FIGURA
            }
            (utensilio == Utensilio.PLUMA || utensilio == Utensilio.LAPIZ) && celdaRellenable(sx, sy) != null -> {
                empezarRelleno(sx, sy)
                AccionLapiz.RELLENAR
            }
            else -> {
                soltarSeleccion()
                puntos.limpiar()
                inicioTrazo = e.eventTime
                anadirPunto(lx, ly, e.getPressure(i), e.eventTime)
                AccionLapiz.DIBUJAR
            }
        }
        invalidate()
    }

    // Con una figura seleccionada el recuadro se separa más, para que el asa de escalar no tape sus vértices
    private fun margenSeleccion() = (if (figuraSeleccionada() != null) 20 else 8) * densidad

    private fun distanciaAsaEscalar(sx: Float, sy: Float): Float {
        val r = rectSeleccionMundo() ?: return Float.MAX_VALUE
        val m = margenSeleccion()
        return hypot(r.right * escala + despX + m - sx, r.bottom * escala + despY + m - sy)
    }

    private fun cercaDelAsa(sx: Float, sy: Float) = distanciaAsaEscalar(sx, sy) < 28 * densidad

    /** El asa del borde derecho solo aparece cuando se puede estirar el ancho de un texto suelto */
    private fun cercaDelAsaAncho(sx: Float, sy: Float): Boolean {
        if (textoUnicoSeleccionado() == null) return false
        val r = rectSeleccionMundo() ?: return false
        return hypot(r.right * escala + despX - sx, r.centerY() * escala + despY - sy) < 28 * densidad
    }

    private fun moverLapiz(sx: Float, sy: Float, presion: Float, tiempo: Long) {
        val lx = mundoX(sx) - documento.izquierda(paginaActiva)
        val ly = mundoY(sy) - documento.arriba(paginaActiva)
        when (accion) {
            AccionLapiz.DIBUJAR -> anadirPunto(lx, ly, presion, tiempo)
            AccionLapiz.BORRAR -> borrarEn(sx, sy)
            AccionLapiz.RELLENAR -> rellenarHasta(sx, sy)
            AccionLapiz.BOTON -> if (hypot(sx - posBoton.x, sy - posBoton.y) > 8 * densidad) {
                // No era un toque: se está escribiendo debajo de la tabla
                botonPulsado = null
                accion = AccionLapiz.NINGUNA
                if (utensilio == Utensilio.PLUMA || utensilio == Utensilio.LAPIZ || utensilio == Utensilio.RESALTADOR) {
                    puntos.limpiar()
                    anadirPunto(mundoX(posBoton.x) - documento.izquierda(paginaActiva), mundoY(posBoton.y) - documento.arriba(paginaActiva), presion, inicioTrazo)
                    anadirPunto(lx, ly, presion, tiempo)
                    accion = AccionLapiz.DIBUJAR
                }
            }
            AccionLapiz.FIGURA -> lazo[1].set(lx, ly)
            AccionLapiz.LAZO -> ampliarLazo(lx, ly)
            AccionLapiz.MOVER -> {
                movDx = lx - agarreX
                movDy = ly - agarreY
                notificarSeleccion()
            }
            AccionLapiz.ESCALAR -> {
                val o = seleccion?.limites ?: return
                val antes = hypot(agarreX - o.left, agarreY - o.top)
                if (antes > 1f) movFactor = (hypot(lx - o.left, ly - o.top) / antes).coerceIn(0.1f, 10f)
                notificarSeleccion()
            }
            AccionLapiz.VERTICE -> moverVertice(sx, sy)
            AccionLapiz.MOVER_FIJADA, AccionLapiz.ESCALAR_FIJADA -> arrastrarFijada(sx, sy)
            AccionLapiz.ESCALAR_ANCHO -> {
                val texto = textoUnicoSeleccionado() ?: return
                movAnchoExtra = max(lx - agarreX, anchoMinimoTexto(texto) - texto.ancho)
                notificarSeleccion()
            }
            AccionLapiz.NINGUNA -> Unit
        }
    }

    private fun ampliarLazo(lx: Float, ly: Float) {
        if (seleccionRectangular) {
            if (lazo.size < 2) lazo.add(PointF(lx, ly)) else lazo[1].set(lx, ly)
        } else {
            val ultimo = lazo.last()
            if (hypot(ultimo.x - lx, ultimo.y - ly) * escala > 3f) lazo.add(PointF(lx, ly))
        }
    }

    private fun terminarLazo() {
        if (lazo.isEmpty()) return
        if (esToque()) seleccionarEn(lazo[0].x, lazo[0].y) else seleccionarConLazo()
        lazo.clear()
    }

    private fun anadirPunto(x: Float, y: Float, presion: Float, tiempo: Long) {
        val n = puntos.tamano
        if (n >= 4 && hypot(puntos[n - 4] - x, puntos[n - 3] - y) * escala < 1.2f) return
        puntos.anadir(x, y, presion.coerceIn(0f, 1f), (tiempo - inicioTrazo).toFloat())
    }

    // El bolígrafo es un solo utensilio; "detecta presión" decide con qué se dibuja cada trazo
    // (PLUMA = contorno sensible a la presión, BOLIGRAFO = trazo de grosor fijo)
    private fun herramientaActual() = when (utensilio) {
        Utensilio.RESALTADOR -> Herramienta.RESALTADOR
        Utensilio.LAPIZ -> Herramienta.LAPIZ
        else -> when {
            trazoDiscontinuo -> Herramienta.DISCONTINUO
            detectaPresion -> Herramienta.PLUMA
            else -> Herramienta.BOLIGRAFO
        }
    }

    private fun trazoEnCurso() = Trazo(herramientaActual(), if (utensilio == Utensilio.LAPIZ) COLOR_LAPIZ else color, grosor, puntos.copia())

    private fun figuraEnCurso(): Trazo? {
        if (lazo.size < 2 || hypot(lazo[1].x - lazo[0].x, lazo[1].y - lazo[0].y) * escala < 8 * densidad) return null
        val herramienta = if (figura == TipoFigura.LINEA_DISCONTINUA || figuraDiscontinua) Herramienta.LINEA_DISCONTINUA else Herramienta.FIGURA
        val ejes = if (figura == TipoFigura.EJES_3D) ejes3D else ejes2D
        return Geometria.trazoFigura(herramienta, color, grosor, Geometria.parametros(figura, lazo[0].x, lazo[0].y, lazo[1].x, lazo[1].y, ejes))
    }

    /** El rectángulo de selección se convierte en un lazo de cuatro esquinas */
    private fun poligonoSeleccion(): List<PointF> {
        if (!seleccionRectangular || lazo.size < 2) return lazo
        val (a, b) = lazo
        return listOf(PointF(a.x, a.y), PointF(b.x, a.y), PointF(b.x, b.y), PointF(a.x, b.y))
    }

    private fun terminarLapiz() {
        when (accion) {
            AccionLapiz.DIBUJAR -> if (puntos.tamano >= 4) {
                val trazo = trazoEnCurso()
                val pagina = documento.paginas[paginaActiva]
                // Con "ajustar al texto", el subrayado a mano se sustituye por bandas rectas sobre las líneas
                // de texto que tiene debajo; si no encuentra texto se queda tal cual se dibujó
                val nuevos = (if (trazo.herramienta == Herramienta.RESALTADOR && resaltadorTexto)
                    runCatching { Subrayador.ajustar(render, documento, paginaActiva, trazo, escala) }.getOrNull() else null)
                    ?.takeIf { it.isNotEmpty() } ?: listOf(trazo)
                val cacheAlDia = cacheValida && cache != null && cacheTransformacion[0] == escala &&
                    cacheTransformacion[1] == despX && cacheTransformacion[2] == despY
                val numPaginas = documento.paginas.size
                confirmar(conPagina(documento, paginaActiva, pagina.copy(trazos = pagina.trazos + nuevos)))
                // Pintar solo el trazo nuevo sobre la caché evita redibujar la página entera tras cada trazo
                if (cacheAlDia && numPaginas == documento.paginas.size && trazo.herramienta != Herramienta.RESALTADOR) {
                    val canvas = Canvas(cache!!)
                    canvas.translate(despX, despY)
                    canvas.scale(escala, escala)
                    canvas.translate(documento.izquierda(paginaActiva), documento.arriba(paginaActiva))
                    if (!documento.esPizarra) canvas.clipRect(0f, 0f, documento.anchoDe(pagina), documento.altoDe(pagina))
                    render.dibujarTrazo(canvas, trazo, papelOscuro)
                    cacheValida = true
                }
            }
            AccionLapiz.FIGURA -> figuraEnCurso()?.let { trazo ->
                val pagina = documento.paginas[paginaActiva]
                confirmar(conPagina(documento, paginaActiva, pagina.copy(trazos = pagina.trazos + trazo)))
            }
            AccionLapiz.BORRAR, AccionLapiz.RELLENAR -> confirmarGesto()
            AccionLapiz.BOTON -> soltarBoton(posBoton.x, posBoton.y)
            AccionLapiz.LAZO -> terminarLazo()
            AccionLapiz.MOVER -> {
                // Un toque (sin arrastrar) dentro de lo seleccionado con el lazo elige solo el elemento tocado
                if (utensilio == Utensilio.LAZO && hypot(movDx, movDy) * escala < 4 * densidad) {
                    movDx = 0f; movDy = 0f
                    seleccionarEn(agarreX, agarreY, soloSiHay = true)
                } else aplicarTransformacionSeleccion()
            }
            AccionLapiz.ESCALAR, AccionLapiz.ESCALAR_ANCHO -> aplicarTransformacionSeleccion()
            AccionLapiz.VERTICE -> aplicarEdicionFigura()
            AccionLapiz.MOVER_FIJADA, AccionLapiz.ESCALAR_FIJADA -> soltarArrastreFijada()
            AccionLapiz.NINGUNA -> Unit
        }
        accion = AccionLapiz.NINGUNA
        lazo.clear()
        puntos.limpiar()
        posBorrador = null
        invalidate()
    }

    private fun cancelarLapiz() {
        if (accion == AccionLapiz.BORRAR || accion == AccionLapiz.RELLENAR) revertirGesto()
        botonPulsado = null
        fijadaAntes?.let {
            fijada = it
            fijadaAntes = null
            mostrarSoltar(false)
        }
        asaArrastrada = -1; figuraEditada = null
        movDx = 0f; movDy = 0f; movFactor = 1f; movAnchoExtra = 0f
        accion = AccionLapiz.NINGUNA
        lazo.clear()
        puntos.limpiar()
        posBorrador = null
        notificarSeleccion()
        invalidate()
    }

    // endregion

    // region Borrado

    private fun borrarEn(sx: Float, sy: Float) {
        posBorrador = PointF(sx, sy)
        if (enFijada(sx, sy)) return
        val my = mundoY(sy)
        val indice = paginaEn(my)
        val lx = mundoX(sx) - documento.izquierda(indice)
        val ly = my - documento.arriba(indice)
        val r = radioBorrador * densidad / escala
        val pagina = documento.paginas[indice]
        val zona = RectF(lx - r, ly - r, lx + r, ly + r)
        var cambiado = false
        val trazos = ArrayList<Trazo>(pagina.trazos.size)
        for (t in pagina.trazos) {
            if ((borrarSoloLapiz && t.herramienta != Herramienta.LAPIZ) || !RectF.intersects(t.limites, zona)) {
                trazos.add(t)
                continue
            }
            val alcance = r + t.anchoMaximo / 2
            if (borradoParcial) {
                val partes = Geometria.partir(t, lx, ly, alcance)
                if (partes == null) trazos.add(t) else {
                    trazos.addAll(partes)
                    cambiado = true
                }
            } else if (Geometria.toca(t, lx, ly, alcance)) cambiado = true
            else trazos.add(t)
        }
        val textos = pagina.textos.filterNot { !borrarSoloLapiz && RectF.intersects(render.limitesTexto(it), zona) }
        if (textos.size != pagina.textos.size) cambiado = true
        val imagenes = pagina.imagenes.filterNot { !borrarSoloLapiz && it.matematica && RectF.intersects(RectF(it.x, it.y, it.x + it.ancho, it.y + it.alto), zona) }
        if (imagenes.size != pagina.imagenes.size) cambiado = true
        // La goma no se come la tabla, solo lo rellenado en ella
        val tablas = if (borrarSoloLapiz) pagina.tablas else pagina.tablas.map { t ->
            val (f, c) = t.celdaEn(lx, ly) ?: return@map t
            if (t.rellenable(f, c) && t.valor(f, c).isNotEmpty()) t.conValor(f, c, "").also { cambiado = true } else t
        }
        if (cambiado) {
            documento = conPagina(documento, indice, pagina.copy(trazos = trazos, textos = textos, imagenes = imagenes, tablas = tablas))
            invalidarCache()
        }
    }

    // endregion

    // region Lazo y matemáticas

    /** Si el lazo apenas se ha movido del sitio donde empezó, es un toque y no un lazo */
    private fun esToque(): Boolean {
        if (lazo.isEmpty()) return false
        val inicio = lazo[0]
        return lazo.all { hypot(it.x - inicio.x, it.y - inicio.y) * escala < 10 * densidad }
    }

    private fun seleccionarEn(lx: Float, ly: Float, soloSiHay: Boolean = false) {
        val elemento = elementoEn(paginaActiva, lx, ly)
        if (elemento != null) seleccionar(paginaActiva, elemento)
        else if (!soloSiHay) soltarSeleccion()
    }

    // El cuadrado marca también la zona de la hoja, para poder fijarla aunque solo tenga fondo
    private fun elegirArea(a: PointF, b: PointF) {
        val area = RectF(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))
        if (!documento.esPizarra) {
            val pagina = documento.paginas[paginaActiva]
            if (!area.intersect(0f, 0f, documento.anchoDe(pagina), documento.altoDe(pagina))) return
        }
        if (min(area.width(), area.height()) * escala < 16 * densidad) return
        areaElegida = paginaActiva to area
        notificarSeleccion()
    }

    private fun seleccionarConLazo() {
        val poligono = poligonoSeleccion()
        if (poligono.size < 3) return
        val pagina = documento.paginas[paginaActiva]
        seleccionar(
            paginaActiva,
            Contenido(
                pagina.trazos.filter { Geometria.dentroDelLazo(it, poligono) },
                pagina.textos.filter { render.limitesTexto(it).let { r -> Geometria.dentro(r.centerX(), r.centerY(), poligono) } },
                pagina.imagenes.filter { Geometria.dentro(it.x + it.ancho / 2, it.y + it.alto / 2, poligono) },
                pagina.tablas.filter { Geometria.dentro(it.x + it.ancho / 2, it.y + it.alto / 2, poligono) },
            ),
        )
        if (seleccionRectangular) elegirArea(poligono[0], poligono[2])
    }

    // endregion

    // region Dibujo

    private fun invalidarCache() {
        cacheValida = false
        invalidate()
    }

    private fun ocultos(): Set<Any> = seleccion?.let { (it.trazos + it.textos + it.imagenes + it.tablas).toSet() } ?: emptySet()

    private fun dibujarContenido(canvas: Canvas) {
        val ocultos = ocultos()
        canvas.save()
        canvas.translate(despX, despY)
        canvas.scale(escala, escala)
        val arriba = mundoY(0f)
        val abajo = mundoY(height.toFloat())
        pintura.style = Paint.Style.FILL
        if (documento.esPizarra) {
            val visible = RectF(mundoX(0f), arriba, mundoX(width.toFloat()), abajo)
            val pagina = documento.paginas[paginaActiva.coerceIn(0, documento.paginas.lastIndex)]
            render.dibujarPagina(canvas, pagina, documento, papelOscuro, ocultos, visible, escala, sincrono = false)
        } else documento.paginas.forEachIndexed { i, pagina ->
            val y = documento.arriba(i)
            if (y > abajo || y + documento.altoDe(pagina) < arriba) return@forEachIndexed
            canvas.save()
            val izquierda = documento.izquierda(i)
            canvas.translate(izquierda, y)
            pintura.color = 0x1F000000
            canvas.drawRect(-3f, -2f, documento.anchoDe(pagina) + 3f, documento.altoDe(pagina) + 5f, pintura)
            val visible = RectF(mundoX(0f) - izquierda, arriba - y, mundoX(width.toFloat()) - izquierda, abajo - y)
            render.dibujarPagina(canvas, pagina, documento, papelOscuro, ocultos, visible, escala, sincrono = false)
            canvas.restore()
        }
        canvas.restore()
    }

    private fun asegurarCache() {
        val actual = cache
        if (actual == null || actual.width != width || actual.height != height) {
            actual?.recycle()
            cache = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            cacheValida = false
        }
        if (cacheValida && cacheTransformacion[0] == escala && cacheTransformacion[1] == despX && cacheTransformacion[2] == despY) return
        val canvas = Canvas(cache!!)
        canvas.drawColor(colorMesa, PorterDuff.Mode.SRC)
        dibujarContenido(canvas)
        cacheTransformacion[0] = escala; cacheTransformacion[1] = despX; cacheTransformacion[2] = despY
        cacheValida = true
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0 || escala == 0f) return
        // Mientras cambia la vista o se borra, se pinta en vectorial (acelerado) en vez de rehacer la caché
        if (gesto == GestoDedos.VISTA || accion == AccionLapiz.BORRAR) {
            canvas.drawColor(colorMesa)
            dibujarContenido(canvas)
        } else {
            asegurarCache()
            canvas.drawBitmap(cache!!, 0f, 0f, null)
        }

        canvas.save()
        canvas.translate(despX, despY)
        canvas.scale(escala, escala)

        seleccion?.let { sel ->
            val o = sel.limites
            canvas.save()
            canvas.translate(documento.izquierda(sel.pagina), documento.arriba(sel.pagina))
            canvas.translate(o.left + movDx, o.top + movDy)
            canvas.scale(movFactor, movFactor)
            canvas.translate(-o.left, -o.top)
            sel.contenido.imagenes.forEach { render.dibujarImagen(canvas, it, escala * movFactor, sincrono = false, oscuro = papelOscuro) }
            sel.tablas.forEach { render.dibujarTabla(canvas, it, papelOscuro) }
            val trazos = figuraEditada?.let { listOf(it) } ?: sel.trazos
            trazos.filter { it.herramienta == Herramienta.RESALTADOR }.forEach { render.dibujarTrazo(canvas, it, papelOscuro) }
            trazos.filter { it.herramienta != Herramienta.RESALTADOR }.forEach { render.dibujarTrazo(canvas, it, papelOscuro, cachear = it !== figuraEditada) }
            sel.textos.forEach {
                val texto = if (movAnchoExtra != 0f) it.copy(ancho = (it.ancho + movAnchoExtra).coerceAtLeast(anchoMinimoTexto(it))) else it
                render.dibujarTexto(canvas, texto, papelOscuro)
            }
            canvas.restore()
        }

        if (accion == AccionLapiz.DIBUJAR && puntos.tamano >= 4) {
            canvas.save()
            canvas.translate(documento.izquierda(paginaActiva), documento.arriba(paginaActiva))
            render.dibujarTrazo(canvas, trazoEnCurso(), papelOscuro, cachear = false)
            canvas.restore()
        }

        if (accion == AccionLapiz.FIGURA) figuraEnCurso()?.let {
            canvas.save()
            canvas.translate(documento.izquierda(paginaActiva), documento.arriba(paginaActiva))
            render.dibujarTrazo(canvas, it, papelOscuro, cachear = false)
            canvas.restore()
        }

        if ((accion == AccionLapiz.LAZO || gesto == GestoDedos.LAZO) && lazo.size > 1) {
            val camino = Path()
            val poligono = poligonoSeleccion()
            val izquierda = documento.izquierda(paginaActiva)
            camino.moveTo(poligono[0].x + izquierda, poligono[0].y + documento.arriba(paginaActiva))
            poligono.forEach { camino.lineTo(it.x + izquierda, it.y + documento.arriba(paginaActiva)) }
            if (poligono !== lazo) camino.close()
            pintura.style = Paint.Style.STROKE
            pintura.strokeWidth = 2.5f * densidad / escala
            pintura.color = 0xFF8A8F98.toInt()
            pintura.pathEffect = DashPathEffect(floatArrayOf(10 * densidad / escala, 7 * densidad / escala), 0f)
            canvas.drawPath(camino, pintura)
            pintura.pathEffect = null
        }

        if (seleccion == null) areaElegida?.let { (pagina, r) ->
            pintura.style = Paint.Style.STROKE
            pintura.strokeWidth = 1.5f * densidad / escala
            pintura.color = colorAcento
            pintura.pathEffect = DashPathEffect(floatArrayOf(8 * densidad / escala, 6 * densidad / escala), 0f)
            canvas.drawRect(RectF(r).apply { offset(documento.izquierda(pagina), documento.arriba(pagina)) }, pintura)
            pintura.pathEffect = null
        }

        resaltado?.let { (pagina, r) ->
            pintura.style = Paint.Style.FILL
            pintura.color = (colorAcento and 0x00FFFFFF) or 0x2E000000
            val rect = RectF(r).apply {
                offset(documento.izquierda(pagina), documento.arriba(pagina))
                inset(-10f, -10f)
            }
            canvas.drawRoundRect(rect, 14f, 14f, pintura)
        }
        canvas.restore()

        rectSeleccionMundo()?.let { r ->
            val rect = RectF(r.left * escala + despX, r.top * escala + despY, r.right * escala + despX, r.bottom * escala + despY)
            val margen = margenSeleccion()
            rect.inset(-margen, -margen)
            pintura.style = Paint.Style.STROKE
            pintura.strokeWidth = 1.5f * densidad
            pintura.color = colorAcento
            pintura.pathEffect = DashPathEffect(floatArrayOf(8 * densidad, 6 * densidad), 0f)
            canvas.drawRoundRect(rect, 8 * densidad, 8 * densidad, pintura)
            pintura.pathEffect = null
            pintura.style = Paint.Style.FILL
            canvas.drawCircle(rect.right, rect.bottom, 9 * densidad, pintura)
            pintura.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(rect.right, rect.bottom, 4 * densidad, pintura)
            if (textoUnicoSeleccionado() != null) {
                pintura.color = colorAcento
                canvas.drawCircle(rect.right, rect.centerY(), 9 * densidad, pintura)
                pintura.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(rect.right, rect.centerY(), 4 * densidad, pintura)
            }
            asasEnPantalla().forEachIndexed { i, p ->
                pintura.style = Paint.Style.FILL
                pintura.color = if (i == asaArrastrada) colorAcento else 0xFFFFFFFF.toInt()
                canvas.drawCircle(p.x, p.y, 7 * densidad, pintura)
                pintura.style = Paint.Style.STROKE
                pintura.strokeWidth = 2 * densidad
                pintura.color = colorAcento
                canvas.drawCircle(p.x, p.y, 7 * densidad, pintura)
            }
        }

        dibujarBotonesTablas(canvas)
        dibujarFijada(canvas)

        posBorrador?.let {
            pintura.style = Paint.Style.STROKE
            pintura.strokeWidth = 1.5f * densidad
            pintura.color = 0x99888888.toInt()
            canvas.drawCircle(it.x, it.y, radioBorrador * densidad, pintura)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        render.adjuntos.alCargar = { post { paginaPintada = null; invalidarCache() } }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        render.adjuntos.alCargar = null
        cache?.recycle()
        cache = null
    }

    // endregion
}

class ListaFloat(capacidad: Int = 1024) {
    private var datos = FloatArray(capacidad)
    var tamano = 0
        private set

    operator fun get(i: Int) = datos[i]

    fun anadir(vararg valores: Float) {
        if (tamano + valores.size > datos.size) datos = datos.copyOf(datos.size * 2)
        valores.copyInto(datos, tamano)
        tamano += valores.size
    }

    fun limpiar() {
        tamano = 0
    }

    fun copia(): FloatArray = datos.copyOf(tamano)
}
