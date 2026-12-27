package es.darioerades.notas.lienzo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.util.Size
import es.darioerades.notas.datos.ANCHO_PAGINA
import es.darioerades.notas.datos.FondoPdf
import es.darioerades.notas.datos.Pagina
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** PDFs e imágenes de las páginas: se guardan por hash en adjuntos/ y se rasterizan con caché */
class Adjuntos(contexto: Context) {
    val directorio = File(contexto.filesDir, "adjuntos").apply { mkdirs() }

    /** Se llama (desde otro hilo) cuando termina de cargarse algo pedido en modo asíncrono */
    @Volatile
    var alCargar: (() -> Unit)? = null

    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 3).toInt()) {
        override fun sizeOf(clave: String, valor: Bitmap) = valor.byteCount
    }
    private val pendientes = ConcurrentHashMap.newKeySet<String>()
    private val hilo = Executors.newSingleThreadExecutor()
    private val renderizadores = LinkedHashMap<String, PdfRenderer>(4, 0.75f, true)
    private val anchos = ConcurrentHashMap<String, Int>()

    companion object {
        private val RESOLUCIONES = listOf(600, 1240, 2200)
        fun resolucion(anchoPantalla: Float) = RESOLUCIONES.firstOrNull { anchoPantalla <= it * 1.15f } ?: RESOLUCIONES.last()
    }

    fun archivo(nombre: String) = File(directorio, nombre)

    /** Copia un archivo a adjuntos con su hash como nombre; si ya estaba, no lo duplica */
    fun guardar(contexto: Context, uri: Uri, extension: String): String {
        val temporal = File(directorio, "entrada-${System.nanoTime()}.parcial")
        val resumen = MessageDigest.getInstance("SHA-1")
        contexto.contentResolver.openInputStream(uri).use { entrada ->
            requireNotNull(entrada) { "No se pudo abrir el archivo" }
            temporal.outputStream().use { salida ->
                val bufer = ByteArray(1 shl 16)
                while (true) {
                    val leidos = entrada.read(bufer)
                    if (leidos < 0) break
                    resumen.update(bufer, 0, leidos)
                    salida.write(bufer, 0, leidos)
                }
            }
        }
        val nombre = resumen.digest().joinToString("") { "%02x".format(it) } + extension
        if (archivo(nombre).exists()) temporal.delete() else temporal.renameTo(archivo(nombre))
        return nombre
    }

    fun guardarBytes(datos: ByteArray, extension: String): Pair<String, Size> {
        val nombre = MessageDigest.getInstance("SHA-1").digest(datos).joinToString("") { "%02x".format(it) } + extension
        if (!archivo(nombre).exists()) archivo(nombre).writeBytes(datos)
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(datos, 0, datos.size, it) }
        return nombre to Size(limites.outWidth, limites.outHeight)
    }

    /** Guarda una foto ya girada según su EXIF, para no depender de la orientación al dibujarla */
    fun guardarImagen(contexto: Context, uri: Uri): Pair<String, Size> {
        val nombre = guardar(contexto, uri, ".img")
        val ruta = archivo(nombre).path
        val grados = when (ExifInterface(ruta).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (grados != 0f) {
            val original = decodificar(nombre, 2400) ?: error("Imagen no válida")
            val girada = Bitmap.createBitmap(original, 0, 0, original.width, original.height, Matrix().apply { postRotate(grados) }, true)
            archivo(nombre).outputStream().use { girada.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            anchos.remove(nombre)
        }
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(ruta, it) }
        return nombre to Size(limites.outWidth, limites.outHeight)
    }

    /** Una página con el PDF de fondo por cada página del archivo, a escala real (A4 = ancho estándar) */
    fun importarPdf(contexto: Context, uri: Uri): List<Pagina> = paginasDePdf(guardar(contexto, uri, ".pdf"))

    fun importarPdf(datos: ByteArray): List<Pagina> = paginasDePdf(guardarBytes(datos, ".pdf").first)

    private fun paginasDePdf(nombre: String): List<Pagina> {
        val porPunto = ANCHO_PAGINA / 595.28f
        return tamanosPdf(nombre).mapIndexed { i, (ancho, alto) ->
            Pagina(pdf = FondoPdf(nombre, i), ancho = ancho * porPunto, alto = alto * porPunto)
        }
    }

    /** Tamaño de cada página en puntos PDF (1/72 de pulgada) */
    fun tamanosPdf(nombre: String): List<Pair<Float, Float>> = synchronized(renderizadores) {
        PdfRenderer(ParcelFileDescriptor.open(archivo(nombre), ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            (0 until pdf.pageCount).map { i -> pdf.openPage(i).use { it.width.toFloat() to it.height.toFloat() } }
        }
    }

    fun paginaPdf(pdf: FondoPdf, anchoPx: Int, sincrono: Boolean) =
        obtener("pdf:${pdf.archivo}#${pdf.indice}", anchoPx, sincrono) { renderizarPdf(pdf, anchoPx) }

    fun imagen(nombre: String, anchoPx: Int, sincrono: Boolean) =
        obtener("img:$nombre", anchoPx, sincrono) { decodificar(nombre, anchoPx) }

    fun anchoOriginal(nombre: String) = anchos.getOrPut(nombre) {
        BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(archivo(nombre).path, it) }.outWidth
    }.coerceAtLeast(1)

    private val tamanos = ConcurrentHashMap<String, Size>()

    /** Ancho y alto reales del archivo, para editar su recorte en las coordenadas de la foto original */
    fun tamanoOriginal(nombre: String): Size = tamanos.getOrPut(nombre) {
        val opciones = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(archivo(nombre).path, opciones)
        Size(opciones.outWidth.coerceAtLeast(1), opciones.outHeight.coerceAtLeast(1))
    }

    private fun obtener(base: String, anchoPx: Int, sincrono: Boolean, crear: () -> Bitmap?): Bitmap? {
        val clave = "$base@$anchoPx"
        cache.get(clave)?.let { return it }
        if (sincrono) return runCatching(crear).getOrNull()?.also { cache.put(clave, it) }
        if (pendientes.add(clave)) {
            hilo.execute {
                runCatching(crear).getOrNull()?.let { cache.put(clave, it) }
                pendientes.remove(clave)
                alCargar?.invoke()
            }
        }
        // Mientras llega la versión nítida se usa cualquier otra resolución ya cargada
        return RESOLUCIONES.firstNotNullOfOrNull { cache.get("$base@$it") }
    }

    private fun renderizarPdf(pdf: FondoPdf, anchoPx: Int): Bitmap? = synchronized(renderizadores) {
        val renderizador = renderizadores.getOrPut(pdf.archivo) {
            PdfRenderer(ParcelFileDescriptor.open(archivo(pdf.archivo), ParcelFileDescriptor.MODE_READ_ONLY))
        }
        while (renderizadores.size > 3) {
            val antiguo = renderizadores.entries.first()
            antiguo.value.close()
            renderizadores.remove(antiguo.key)
        }
        if (pdf.indice !in 0 until renderizador.pageCount) return null
        renderizador.openPage(pdf.indice).use { pagina ->
            val alto = (anchoPx.toLong() * pagina.height / pagina.width).toInt().coerceAtLeast(1)
            Bitmap.createBitmap(anchoPx, alto, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
                pagina.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
    }

    private fun decodificar(nombre: String, anchoPx: Int): Bitmap? {
        val ruta = archivo(nombre).path
        val original = anchoOriginal(nombre)
        var muestra = 1
        while (original / (muestra * 2) >= anchoPx) muestra *= 2
        return BitmapFactory.decodeFile(ruta, BitmapFactory.Options().apply { inSampleSize = muestra })
    }
}
