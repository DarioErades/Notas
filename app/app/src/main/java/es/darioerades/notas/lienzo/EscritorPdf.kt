package es.darioerades.notas.lienzo

import android.graphics.Bitmap
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/**
 * PDF que se escribe al destino página a página. PdfDocument de Android guarda todas las páginas en memoria
 * (con una copia sin comprimir de cada imagen) hasta el final, y con notas grandes la app se quedaba sin memoria.
 * Cada página son una o dos imágenes: el fondo (papel, PDF, fotos) en JPEG y la tinta encima sin pérdida y con
 * transparencia, para que los trazos salgan nítidos.
 */
class EscritorPdf(destino: OutputStream) {
    private val salida = Contador(BufferedOutputStream(destino, 1 shl 16))
    private val posiciones = ArrayList<Long>()
    private val paginas = ArrayList<Int>()

    init {
        escribir("%PDF-1.4\n")
        salida.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))
        reservar() // 1: catálogo
        reservar() // 2: árbol de páginas
    }

    /** ancho y alto en puntos; capas de abajo arriba, cada una ocupa la página entera */
    fun pagina(ancho: Float, alto: Float, capas: List<Capa>) {
        val nombres = capas.mapIndexed { i, capa -> "I$i" to imagen(capa) }
        val contenido = buildString {
            nombres.forEach { (nombre, _) -> append("q ${n(ancho)} 0 0 ${n(alto)} 0 0 cm /$nombre Do Q\n") }
        }.toByteArray()
        val idContenido = objeto("<< /Length ${contenido.size} >>", contenido)
        val recursos = nombres.joinToString(" ") { (nombre, id) -> "/$nombre $id 0 R" }
        paginas += objeto("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${n(ancho)} ${n(alto)}] /Resources << /XObject << $recursos >> >> /Contents $idContenido 0 R >>")
    }

    fun cerrar() {
        objeto(2, "<< /Type /Pages /Kids [${paginas.joinToString(" ") { "$it 0 R" }}] /Count ${paginas.size} >>")
        objeto(1, "<< /Type /Catalog /Pages 2 0 R >>")
        val inicioXref = salida.cuenta
        escribir("xref\n0 ${posiciones.size + 1}\n0000000000 65535 f \n")
        posiciones.forEach { escribir(String.format(Locale.US, "%010d 00000 n \n", it)) }
        escribir("trailer\n<< /Size ${posiciones.size + 1} /Root 1 0 R >>\nstartxref\n$inicioXref\n%%EOF\n")
        salida.flush()
    }

    sealed class Capa {
        /** Opaca, con pérdida: fotos y fondos de PDF */
        class Jpeg(val bitmap: Bitmap, val calidad: Int = 88) : Capa()
        /** Sin pérdida; con transparencia si [alfa] */
        class SinPerdida(val bitmap: Bitmap, val alfa: Boolean) : Capa()
    }

    private fun imagen(capa: Capa): Int {
        val bitmap = when (capa) { is Capa.Jpeg -> capa.bitmap; is Capa.SinPerdida -> capa.bitmap }
        val base = "/Type /XObject /Subtype /Image /Width ${bitmap.width} /Height ${bitmap.height} /BitsPerComponent 8"
        return when (capa) {
            is Capa.Jpeg -> {
                val datos = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, capa.calidad, it) }.toByteArray()
                objeto("<< $base /ColorSpace /DeviceRGB /Filter /DCTDecode /Length ${datos.size} >>", datos)
            }
            is Capa.SinPerdida -> {
                val (rgb, alfa) = comprimir(bitmap, capa.alfa)
                val mascara = alfa?.let { objeto("<< /Type /XObject /Subtype /Image /Width ${bitmap.width} /Height ${bitmap.height} /BitsPerComponent 8 /ColorSpace /DeviceGray /Filter /FlateDecode /Length ${it.size} >>", it) }
                objeto("<< $base /ColorSpace /DeviceRGB /Filter /FlateDecode${mascara?.let { " /SMask $it 0 R" } ?: ""} /Length ${rgb.size} >>", rgb)
            }
        }
    }

    /** Fila a fila, para no duplicar en memoria la imagen entera */
    private fun comprimir(bitmap: Bitmap, conAlfa: Boolean): Pair<ByteArray, ByteArray?> {
        val ancho = bitmap.width
        val pixeles = IntArray(ancho)
        val fila = ByteArray(ancho * 3)
        val filaAlfa = ByteArray(ancho)
        val rgb = ByteArrayOutputStream()
        val alfa = ByteArrayOutputStream()
        val deflaterRgb = Deflater(6)
        val deflaterAlfa = Deflater(6)
        try {
            val zRgb = DeflaterOutputStream(rgb, deflaterRgb, 1 shl 16)
            val zAlfa = DeflaterOutputStream(alfa, deflaterAlfa, 1 shl 16)
            for (y in 0 until bitmap.height) {
                // getPixels devuelve ARGB sin premultiplicar, que es lo que espera la SMask
                bitmap.getPixels(pixeles, 0, ancho, 0, y, ancho, 1)
                for (x in 0 until ancho) {
                    val p = pixeles[x]
                    fila[x * 3] = (p shr 16).toByte()
                    fila[x * 3 + 1] = (p shr 8).toByte()
                    fila[x * 3 + 2] = p.toByte()
                    filaAlfa[x] = (p ushr 24).toByte()
                }
                zRgb.write(fila)
                if (conAlfa) zAlfa.write(filaAlfa)
            }
            zRgb.finish()
            zAlfa.finish()
        } finally {
            deflaterRgb.end()
            deflaterAlfa.end()
        }
        return rgb.toByteArray() to if (conAlfa) alfa.toByteArray() else null
    }

    private fun reservar(): Int {
        posiciones += -1L
        return posiciones.size
    }

    private fun objeto(diccionario: String, flujo: ByteArray? = null) = objeto(reservar(), diccionario, flujo)

    private fun objeto(id: Int, diccionario: String, flujo: ByteArray? = null): Int {
        posiciones[id - 1] = salida.cuenta
        escribir("$id 0 obj\n$diccionario\n")
        if (flujo != null) {
            escribir("stream\n")
            salida.write(flujo)
            escribir("\nendstream\n")
        }
        escribir("endobj\n")
        return id
    }

    private fun escribir(texto: String) = salida.write(texto.toByteArray(Charsets.ISO_8859_1))

    private fun n(v: Float) = String.format(Locale.US, "%.2f", v)

    private class Contador(private val destino: OutputStream) : OutputStream() {
        var cuenta = 0L
            private set

        override fun write(b: Int) { destino.write(b); cuenta++ }
        override fun write(b: ByteArray, off: Int, len: Int) { destino.write(b, off, len); cuenta += len }
        override fun flush() = destino.flush()
    }
}
