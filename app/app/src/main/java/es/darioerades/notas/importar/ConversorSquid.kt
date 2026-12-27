package es.darioerades.notas.importar

import android.graphics.RectF
import es.darioerades.notas.datos.ALTO_PAGINA
import es.darioerades.notas.datos.ANCHO_PAGINA
import es.darioerades.notas.datos.FondoPdf
import es.darioerades.notas.datos.Herramienta
import es.darioerades.notas.datos.Imagen
import es.darioerades.notas.datos.Pagina
import es.darioerades.notas.datos.Texto
import es.darioerades.notas.datos.Trazo
import es.darioerades.notas.lienzo.ListaFloat
import kotlinx.serialization.Serializable
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// Squid mide en centímetros
private const val POR_CM = ANCHO_PAGINA / 21f
private const val CM_POR_PUNTO = 2.54f / 72f

/** Lector mínimo de protobuf: recorre los campos de un mensaje sin esquema */
class Proto(private val b: ByteArray, private var i: Int = 0, private val fin: Int = b.size) {
    var campo = 0
        private set
    var entero = 0L
        private set
    private var desde = 0
    private var hasta = 0

    fun siguiente(): Boolean {
        if (i >= fin) return false
        val clave = varint()
        campo = (clave ushr 3).toInt()
        when ((clave and 7).toInt()) {
            0 -> entero = varint()
            1 -> { desde = i; i += 8 }
            2 -> {
                val largo = varint().toInt()
                desde = i
                hasta = i + largo
                i = hasta
            }
            5 -> { desde = i; i += 4 }
            else -> throw IllegalStateException("Formato de página desconocido")
        }
        return true
    }

    private fun varint(): Long {
        var resultado = 0L
        var desplazamiento = 0
        while (true) {
            val byte = b[i++].toInt() and 0xFF
            resultado = resultado or ((byte and 0x7F).toLong() shl desplazamiento)
            if (byte < 0x80) return resultado
            desplazamiento += 7
        }
    }

    fun f32() = Float.fromBits(
        (b[desde].toInt() and 0xFF) or ((b[desde + 1].toInt() and 0xFF) shl 8) or
            ((b[desde + 2].toInt() and 0xFF) shl 16) or ((b[desde + 3].toInt() and 0xFF) shl 24)
    )

    fun mensaje() = Proto(b, desde, hasta)
    fun texto() = String(b, desde, hasta - desde, Charsets.UTF_8)
}

@Serializable
data class PaginaSquid(val pagina: Pagina, val rayada: Boolean)

object ConversorSquid {

    /** Squid guarda los rectángulos como izquierda, derecha, arriba, abajo */
    private fun rect(m: Proto): RectF {
        val r = RectF()
        while (m.siguiente()) when (m.campo) {
            1 -> r.left = m.f32()
            2 -> r.right = m.f32()
            3 -> r.top = m.f32()
            4 -> r.bottom = m.f32()
        }
        return r
    }

    fun pagina(bytes: ByteArray, documentoPdf: String?): PaginaSquid {
        var anchoCm = 0f
        var altoCm = 0f
        var rayada = false
        var indicePdf = 0
        val trazos = ArrayList<Trazo>()
        val textos = ArrayList<Texto>()
        val imagenes = ArrayList<Imagen>()

        val raiz = Proto(bytes)
        while (raiz.siguiente()) when (raiz.campo) {
            1 -> {
                val cabecera = raiz.mensaje()
                while (cabecera.siguiente()) when (cabecera.campo) {
                    4 -> anchoCm = cabecera.f32()
                    5 -> altoCm = cabecera.f32()
                    1000 -> rayada = true
                    1003 -> {
                        val pdf = cabecera.mensaje()
                        while (pdf.siguiente()) if (pdf.campo == 3) indicePdf = pdf.entero.toInt()
                    }
                }
            }
            3 -> {
                val capa = raiz.mensaje()
                while (capa.siguiente()) {
                    if (capa.campo != 1) continue
                    val elemento = capa.mensaje()
                    while (elemento.siguiente()) when (elemento.campo) {
                        1000 -> trazo(elemento.mensaje())?.let(trazos::add)
                        1001 -> forma(elemento.mensaje())?.let(trazos::add)
                        1002 -> texto(elemento.mensaje())?.let(textos::add)
                        1003 -> imagen(elemento.mensaje())?.let(imagenes::add)
                    }
                }
            }
        }

        var ancho = anchoCm * POR_CM
        var alto = altoCm * POR_CM
        // Las páginas sin tamaño en Squid crecen con el contenido
        if (ancho <= 0f || alto <= 0f) {
            val contenido = RectF()
            trazos.forEach { contenido.union(it.limites) }
            textos.forEach { contenido.union(it.x, it.y, it.x + it.ancho, it.y + it.tamano * 2) }
            imagenes.forEach { contenido.union(it.x, it.y, it.x + it.ancho, it.y + it.alto) }
            ancho = max(ANCHO_PAGINA, contenido.right + 40f)
            alto = max(ALTO_PAGINA, contenido.bottom + 60f)
        }
        val pdf = documentoPdf?.let { FondoPdf("$it.pdf", indicePdf) }
        return PaginaSquid(Pagina(trazos, textos, imagenes, pdf, ancho, alto), rayada)
    }

    private fun trazo(m: Proto): Trazo? {
        var color = 0xFF000000.toInt()
        var grosor = 0.04f
        var inicioX = 0f
        var inicioY = 0f
        var herramienta = 1
        var conPresion = false
        val deltas = ListaFloat(96)
        while (m.siguiente()) when (m.campo) {
            1 -> color = m.entero.toInt()
            2 -> grosor = m.f32()
            3 -> {
                val p = m.mensaje()
                while (p.siguiente()) when (p.campo) {
                    1 -> inicioX = p.f32()
                    2 -> inicioY = p.f32()
                }
            }
            4 -> {
                var dx = 0f
                var dy = 0f
                var presion = 0f
                val p = m.mensaje()
                while (p.siguiente()) when (p.campo) {
                    1 -> dx = p.f32()
                    2 -> dy = p.f32()
                    3 -> { presion = p.f32(); conPresion = true }
                }
                deltas.anadir(dx, dy, presion)
            }
            6 -> herramienta = m.entero.toInt()
        }
        val n = deltas.tamano / 3
        val puntos = FloatArray(max(n, 1) * 4)
        if (n == 0) {
            puntos[0] = inicioX * POR_CM; puntos[1] = inicioY * POR_CM; puntos[2] = 1f
        }
        // Cada desplazamiento es relativo al punto inicial, no al anterior
        for (i in 0 until n) {
            puntos[i * 4] = (inicioX + deltas[i * 3]) * POR_CM
            puntos[i * 4 + 1] = (inicioY + deltas[i * 3 + 1]) * POR_CM
            puntos[i * 4 + 2] = if (conPresion) deltas[i * 3 + 2] else 1f
        }
        val ancho = grosor * POR_CM
        return when {
            herramienta == 3 -> Trazo(Herramienta.RESALTADOR, color or 0xFF000000.toInt(), ancho / 4f, puntos)
            conPresion -> Trazo(Herramienta.PLUMA, color, ancho * 1.3f, puntos)
            else -> Trazo(Herramienta.BOLIGRAFO, color, ancho / 0.75f, puntos)
        }
    }

    private fun forma(m: Proto): Trazo? {
        var datos: Proto? = null
        while (m.siguiente()) if (m.campo == 1000) datos = m.mensaje()
        val d = datos ?: return null
        var color = 0xFF000000.toInt()
        var grosor = 0.04f
        var cx = 0f
        var cy = 0f
        var rx = 0f
        var ry = 0f
        var inicio = 0f
        var barrido = 360f
        while (d.siguiente()) when (d.campo) {
            1 -> color = d.entero.toInt()
            2 -> grosor = d.f32()
            3 -> cx = d.f32()
            4 -> cy = d.f32()
            5 -> rx = d.f32()
            6 -> ry = d.f32()
            9 -> inicio = d.f32()
            10 -> barrido = d.f32()
        }
        val segmentos = 72
        val puntos = FloatArray((segmentos + 1) * 4)
        for (i in 0..segmentos) {
            val angulo = Math.toRadians((inicio + barrido * i / segmentos).toDouble())
            puntos[i * 4] = (cx + rx * cos(angulo).toFloat()) * POR_CM
            puntos[i * 4 + 1] = (cy + ry * sin(angulo).toFloat()) * POR_CM
            puntos[i * 4 + 2] = 1f
        }
        return Trazo(Herramienta.FIGURA, color, grosor * POR_CM / 0.75f, puntos)
    }

    private fun texto(m: Proto): Texto? {
        var contenido = ""
        var color = 0xFF000000.toInt()
        var puntos = 12f
        var caja = RectF()
        while (m.siguiente()) when (m.campo) {
            1 -> contenido = m.texto()
            2 -> color = m.entero.toInt()
            3 -> puntos = m.f32()
            4 -> caja = rect(m.mensaje())
        }
        if (contenido.isBlank()) return null
        return Texto(
            contenido, caja.left * POR_CM, caja.top * POR_CM, max(caja.width(), 1f) * POR_CM,
            puntos * CM_POR_PUNTO * POR_CM, color, "sans",
        )
    }

    private fun imagen(m: Proto): Imagen? {
        var archivo = ""
        var caja = RectF()
        var recorte: List<Int>? = null
        while (m.siguiente()) when (m.campo) {
            2 -> archivo = m.texto()
            3 -> caja = rect(m.mensaje())
            6 -> {
                val r = IntArray(5)
                val c = m.mensaje()
                while (c.siguiente()) if (c.campo in 1..4) r[c.campo] = c.entero.toInt()
                // Mismo orden que los rectángulos: izquierda, derecha, arriba, abajo
                if (r[2] > r[1] && r[4] > r[3]) recorte = listOf(r[1], r[3], r[2], r[4])
            }
        }
        if (archivo.isBlank() || caja.width() <= 0f) return null
        return Imagen("$archivo.img", caja.left * POR_CM, caja.top * POR_CM, caja.width() * POR_CM, caja.height() * POR_CM, recorte)
    }
}
