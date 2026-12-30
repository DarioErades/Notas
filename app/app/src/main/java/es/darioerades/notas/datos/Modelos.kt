package es.darioerades.notas.datos

import android.graphics.RectF
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

const val ANCHO_PAGINA = 1240f
const val ALTO_PAGINA = 1754f
const val SEPARACION_PAGINAS = 48f

@Serializable
// DISCONTINUO: trazo a mano alzada con guiones (las figuras discontinuas usan LINEA_DISCONTINUA)
enum class Herramienta { PLUMA, BOLIGRAFO, LAPIZ, RESALTADOR, FIGURA, LINEA_DISCONTINUA, DISCONTINUO }

/** Gris grafito con el que pinta siempre el lápiz */
const val COLOR_LAPIZ = 0xFF4A4A4A.toInt()

@Serializable
enum class Fondo { BLANCO, RAYAS, CUADRICULA, PUNTOS }

// Los puntos ocupan mucho en JSON; se guardan como float32 en Base64
object SerializadorPuntos : KSerializer<FloatArray> {
    override val descriptor = PrimitiveSerialDescriptor("Puntos", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: FloatArray) {
        val bytes = ByteBuffer.allocate(value.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        bytes.asFloatBuffer().put(value)
        encoder.encodeString(Base64.getEncoder().encodeToString(bytes.array()))
    }

    override fun deserialize(decoder: Decoder): FloatArray {
        val bytes = ByteBuffer.wrap(Base64.getDecoder().decode(decoder.decodeString())).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(bytes.remaining() / 4).also { bytes.asFloatBuffer().get(it) }
    }
}

/** Lo que define una figura, para poder rehacerla al arrastrar sus vértices: p = x0, y0, x1, y1 o, en los
 * ejes, el origen seguido de la longitud de cada semieje (ver Geometria.DIRECCIONES_EJES) */
@Serializable
data class ParamFigura(val tipo: TipoFigura, val p: List<Float>, val ejes: OpcionesEjes? = null) {
    val esEjes get() = tipo == TipoFigura.EJES_2D || tipo == TipoFigura.EJES_3D

    fun transformado(origenX: Float, origenY: Float, factor: Float, dx: Float, dy: Float) = copy(
        p = p.mapIndexed { i, v ->
            when {
                esEjes && i >= 2 -> v * factor
                i % 2 == 0 -> (v - origenX) * factor + origenX + dx
                else -> (v - origenY) * factor + origenY + dy
            }
        },
    )
}

/** puntos: x, y, presión, milisegundos desde el inicio del trazo (coordenadas locales de la página) */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
class Trazo(
    val herramienta: Herramienta,
    val color: Int,
    val grosor: Float,
    @Serializable(with = SerializadorPuntos::class) val puntos: FloatArray,
    // Solo en las figuras: no se guarda cuando es null para no engordar el JSON de cada trazo a mano
    @EncodeDefault(EncodeDefault.Mode.NEVER) val figura: ParamFigura? = null,
) {
    val numPuntos get() = puntos.size / 4
    fun x(i: Int) = puntos[i * 4]
    fun y(i: Int) = puntos[i * 4 + 1]
    fun presion(i: Int) = puntos[i * 4 + 2]

    val anchoMaximo get() = when (herramienta) {
        Herramienta.RESALTADOR -> grosor * 4f
        else -> grosor
    }

    val limites: RectF by lazy {
        val r = RectF(x(0), y(0), x(0), y(0))
        for (i in 1 until numPuntos) r.union(x(i), y(i))
        r.inset(-anchoMaximo / 2, -anchoMaximo / 2)
        r
    }

    fun transformado(origenX: Float, origenY: Float, factor: Float, dx: Float, dy: Float): Trazo {
        val nuevos = puntos.copyOf()
        for (i in 0 until numPuntos) {
            nuevos[i * 4] = (x(i) - origenX) * factor + origenX + dx
            nuevos[i * 4 + 1] = (y(i) - origenY) * factor + origenY + dy
        }
        return Trazo(herramienta, color, grosor * factor, nuevos, figura?.transformado(origenX, origenY, factor, dx, dy))
    }

    fun conColor(nuevo: Int) = Trazo(herramienta, nuevo, grosor, puntos, figura)

    fun huella(): Int = 31 * (31 * herramienta.hashCode() + color) + puntos.contentHashCode()
}

@Serializable
data class Texto(
    val contenido: String,
    val x: Float,
    val y: Float,
    val ancho: Float,
    val tamano: Float,
    val color: Int,
    val fuente: String,
) {
    fun transformado(origenX: Float, origenY: Float, factor: Float, dx: Float, dy: Float) = copy(
        x = (x - origenX) * factor + origenX + dx,
        y = (y - origenY) * factor + origenY + dy,
        ancho = ancho * factor,
        tamano = tamano * factor,
    )
}

/** Página de un PDF guardado en los adjuntos, usada como fondo */
@Serializable
data class FondoPdf(val archivo: String, val indice: Int)

/**
 * recorte: izquierda, arriba, derecha, abajo en píxeles de la imagen original.
 * matematica: resultado o expresión tipografiada por el resolvedor; el borrador la quita como si fuera un trazo.
 */
@Serializable
data class Imagen(
    val archivo: String,
    val x: Float,
    val y: Float,
    val ancho: Float,
    val alto: Float,
    val recorte: List<Int>? = null,
    val matematica: Boolean = false,
) {
    fun transformado(origenX: Float, origenY: Float, factor: Float, dx: Float, dy: Float) = copy(
        x = (x - origenX) * factor + origenX + dx,
        y = (y - origenY) * factor + origenY + dy,
        ancho = ancho * factor,
        alto = alto * factor,
    )
}

/** Un grupo de elementos de una página: lo seleccionado, lo copiado o lo que se sustituye */
data class Contenido(
    val trazos: List<Trazo> = emptyList(),
    val textos: List<Texto> = emptyList(),
    val imagenes: List<Imagen> = emptyList(),
    val tablas: List<Tabla> = emptyList(),
) {
    val vacio get() = trazos.isEmpty() && textos.isEmpty() && imagenes.isEmpty() && tablas.isEmpty()

    fun transformado(origenX: Float, origenY: Float, factor: Float, dx: Float, dy: Float) = Contenido(
        trazos.map { it.transformado(origenX, origenY, factor, dx, dy) },
        textos.map { it.transformado(origenX, origenY, factor, dx, dy) },
        imagenes.map { it.transformado(origenX, origenY, factor, dx, dy) },
        tablas.map { it.transformado(origenX, origenY, factor, dx, dy) },
    )
}

@Serializable
data class Pagina(
    val trazos: List<Trazo> = emptyList(),
    val textos: List<Texto> = emptyList(),
    val imagenes: List<Imagen> = emptyList(),
    val pdf: FondoPdf? = null,
    // 0 = el tamaño del documento
    val ancho: Float = 0f,
    val alto: Float = 0f,
    val tablas: List<Tabla> = emptyList(),
) {
    val vacia get() = trazos.isEmpty() && textos.isEmpty() && imagenes.isEmpty() && tablas.isEmpty() && pdf == null
    val tieneAdjuntos get() = pdf != null || imagenes.isNotEmpty()
    fun huella(): Int = trazos.fold(31 * textos.hashCode() + 17 * imagenes.hashCode() + 13 * tablas.hashCode() + pdf.hashCode()) { h, t -> 31 * h + t.huella() }
}

@Serializable
enum class TipoDocumento { BLOC, PIZARRA }

data class TamanoPagina(val nombre: String, val ancho: Float, val alto: Float)

const val UNIDADES_POR_MM = ANCHO_PAGINA / 210f

val TAMANOS_PAGINA = listOf(
    TamanoPagina("A4 vertical", 1240f, 1754f),
    TamanoPagina("A4 horizontal", 1754f, 1240f),
    TamanoPagina("A5", 874f, 1240f),
    TamanoPagina("Carta", 1276f, 1651f),
    TamanoPagina("Cuadrado", 1400f, 1400f),
    TamanoPagina("Panorámico", 1920f, 1200f),
)

@Serializable
data class Documento(
    val paginas: List<Pagina> = listOf(Pagina()),
    val fondo: Fondo = Fondo.RAYAS,
    val tipo: TipoDocumento = TipoDocumento.BLOC,
    val ancho: Float = ANCHO_PAGINA,
    val alto: Float = ALTO_PAGINA,
) {
    val esPizarra get() = tipo == TipoDocumento.PIZARRA

    fun anchoDe(pagina: Pagina) = if (pagina.ancho > 0f) pagina.ancho else ancho
    fun altoDe(pagina: Pagina) = if (pagina.alto > 0f) pagina.alto else alto
    val anchoMaximo: Float by lazy { paginas.maxOfOrNull { anchoDe(it) } ?: ancho }

    /** Las páginas más estrechas que la más ancha (por ejemplo un PDF de otro tamaño) se centran */
    fun izquierda(indice: Int) =
        if (esPizarra || paginas.isEmpty()) 0f else (anchoMaximo - anchoDe(paginas[indice.coerceIn(0, paginas.lastIndex)])) / 2

    private val arribas: FloatArray by lazy {
        var y = 0f
        FloatArray(paginas.size + 1) { i -> y.also { if (i < paginas.size) y += altoDe(paginas[i]) + SEPARACION_PAGINAS } }
    }

    fun arriba(indice: Int) = if (esPizarra) 0f else arribas[indice.coerceIn(0, paginas.size)]
    val altoTotal get() = arriba(paginas.size) - SEPARACION_PAGINAS

    fun indiceEn(y: Float): Int {
        if (esPizarra) return 0
        val i = arribas.indexOfFirst { it > y } - 1
        return (if (i < 0) paginas.lastIndex else i).coerceIn(0, paginas.lastIndex)
    }
}

@Serializable
data class Carpeta(
    val id: String,
    val nombre: String,
    val padreId: String?,
    val color: Int,
    val creada: Long,
)

@Serializable
data class NotaInfo(
    val id: String,
    val titulo: String,
    val carpetaId: String?,
    val color: Int,
    val creada: Long,
    val modificada: Long,
    val sincronizada: Long = 0,
    val origen: String? = null,
    // Cambios de título, carpeta o nombre de carpeta: no tocan el contenido, así que se suben aparte y
    // sin volver a dibujar las páginas (mover una carpeta con cientos de notas no las vuelve a subir enteras)
    val metaModificada: Long = 0,
    val metaSincronizada: Long = 0,
    // Zoom y desplazamiento de la vista, para recordarlos al volver a abrir la nota
    val zoom: Float = 0f,
    val scrollX: Float = 0f,
    val scrollY: Float = 0f,
    // Página (u hoja de la pizarra) que se estaba viendo
    val pagina: Int = 0,
) {
    val pendiente get() = modificada > sincronizada || metaModificada > metaSincronizada
}

@Serializable
data class Biblioteca(
    val carpetas: List<Carpeta> = emptyList(),
    val notas: List<NotaInfo> = emptyList(),
)

/** Notas dentro de esta carpeta, contando también las de sus subcarpetas (a cualquier profundidad) */
fun Biblioteca.notasEnCarpeta(carpetaId: String): Int =
    notas.count { it.carpetaId == carpetaId } + carpetas.filter { it.padreId == carpetaId }.sumOf { notasEnCarpeta(it.id) }

