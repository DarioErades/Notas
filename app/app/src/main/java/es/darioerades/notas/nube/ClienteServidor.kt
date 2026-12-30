package es.darioerades.notas.nube

import es.darioerades.notas.BuildConfig
import es.darioerades.notas.datos.Ajustes
import es.darioerades.notas.datos.TipoTabla
import es.darioerades.notas.datos.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit

@Serializable
data class ResultadoMatematico(
    val reconocido: Boolean,
    val latex: String,
    val leido: String = "",
    val anotacion: String,
    val pasos: List<String>,
    @SerialName("pasos_texto") val pasosTexto: List<String> = emptyList(),
    val motor: String = "",
    // LaTeX ya compilado por el servidor: PNG en base64, nulo si no compiló
    val imagenResultado: String? = null,
    val imagenLeido: String? = null,
    val imagenesPasos: List<String?> = emptyList(),
    val pxPorEx: Float = 36f,
    // La IA no sabe leer algo: pregunta esto, con estas respuestas posibles, en vez de resolver
    val duda: String = "",
    val opciones: List<String> = emptyList(),
)

@Serializable
data class ConstanteEnviada(val simbolo: String, val valor: String, val descripcion: String)

@Serializable
data class PeticionMatematicas(
    val imagen: String,
    val lineas: List<List<String>>,
    val color: String,
    val colorPasos: String,
    val motor: String,
    val formato: String,
    val constantes: List<ConstanteEnviada>,
    val preguntar: Boolean,
    val aclaracion: String,
)

@Serializable
data class PaginaMeta(val texto: String)

/** Algo pedido añadir a una nota desde fuera (por ejemplo, Claude por MCP) */
@Serializable
data class Adicion(
    val adicionId: String,
    val notaId: String,
    val pagina: Int? = null,
    // texto, imagen, figura, trazo, tabla o pagina (solo asegura que la pizarra llega hasta esa página)
    val tipo: String,
    val contenido: String? = null,
    val color: String? = null,
    val datos: String? = null,
    val mimeType: String? = null,
    // Posición y tamaño explícitos; si faltan, se coloca debajo de lo último que haya en la página
    val x: Float? = null,
    val y: Float? = null,
    val x1: Float? = null,
    val y1: Float? = null,
    val ancho: Float? = null,
    val alto: Float? = null,
    val tamano: Float? = null,
    val grosor: Float? = null,
    // Para tipo "figura": linea, linea_discontinua, flecha, rectangulo, elipse, triangulo, ejes_2d, ejes_3d, cruz, tick
    val figura: String? = null,
    // Para tipo "trazo": puntos [x0, y0, x1, y1, ...] de un trazo libre
    val puntos: List<Float>? = null,
    // Imagen que en realidad es texto (LaTeX renderizado en el servidor): la goma la borra como un trazo
    val borrable: Boolean = false,
    val tabla: TablaPedida? = null,
    // Tablas que van encima de la imagen (apuntes pegados en una pizarra), con x, y desde su esquina
    val tablas: List<TablaColocada> = emptyList(),
)

/** Tabla pedida por MCP (crear_tabla): el servidor manda las celdas ya hechas, con su cabecera */
@Serializable
data class TablaPedida(
    val tipo: TipoTabla,
    val celdas: List<List<String>>,
    val fijas: Int = 0,
    val cabecera: Boolean = true,
    val altoFila: Float = 50f,
    val anchoCelda: Float? = null,
    val anchos: List<Float>? = null,
    val colores: List<String?> = emptyList(),
)

/** Tabla interactiva de unos apuntes maquetados: el servidor le deja el hueco en la página y aquí se pone encima */
@Serializable
data class TablaColocada(val pagina: Int = 1, val x: Float, val y: Float, val ancho: Float, val tabla: TablaPedida)

/** Apuntes maquetados por Claude (MCP crear_apuntes): un PDF que se convierte en nota nueva, o en
 * páginas añadidas al final de notaId */
@Serializable
data class ApuntePendiente(
    val apunteId: String,
    val titulo: String = "",
    val carpeta: List<String> = emptyList(),
    val notaId: String? = null,
    val tablas: List<TablaColocada> = emptyList(),
)

/** Nota creada desde fuera (MCP crear_pizarra) con un id ya reservado en el servidor */
@Serializable
data class NotaNueva(
    val notaId: String,
    val titulo: String = "",
    val carpeta: List<String> = emptyList(),
    val tipo: String = "pizarra",
    val fondo: String? = null,
)

@Serializable
data class ErrorApunte(val error: String)

@Serializable
data class CambiosMeta(val titulo: String, val ruta: List<String>, val carpetaId: String?, val modificada: Long)

@Serializable
data class MetaNota(
    val titulo: String,
    val ruta: List<String>,
    val carpetaId: String?,
    val modificada: Long,
    val numPaginas: Int,
    val paginas: List<PaginaMeta>,
    val tipo: String,
)

/** Lo que hay de una nota en el servidor: para descargarla a una tablet nueva que no la tiene */
@Serializable
data class NotaNube(
    val id: String,
    val titulo: String = "",
    val ruta: List<String> = emptyList(),
    val modificada: Long = 0,
    val numPaginas: Int = 0,
)

class ClienteServidor(private val ajustes: Ajustes, private val usuario: String) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
    private val tipoJson = "application/json".toMediaType()
    private val tipoPng = "image/png".toMediaType()
    private val tipoJpeg = "image/jpeg".toMediaType()

    val configurado get() = ajustes.actual.nubeActiva && ajustes.actual.servidor.isNotBlank() && ajustes.actual.token.isNotBlank()

    private fun peticion(ruta: String) = Request.Builder()
        .url(ajustes.actual.servidor.trimEnd('/') + "/api/" + ruta)
        .header("Authorization", "Bearer ${ajustes.actual.token}")
        .header("X-Usuario", usuario)
        .header("X-Version", BuildConfig.VERSION_CODE.toString())

    private fun ejecutar(peticion: Request): String = http.newCall(peticion).execute().use { respuesta ->
        val cuerpo = respuesta.body?.string().orEmpty()
        if (!respuesta.isSuccessful) {
            val mensaje = Regex("\"error\"\\s*:\\s*\"([^\"]*)\"").find(cuerpo)?.groupValues?.get(1) ?: cuerpo.take(200)
            throw IOException("HTTP ${respuesta.code}: $mensaje")
        }
        cuerpo
    }

    private fun ejecutarBytes(peticion: Request): ByteArray = http.newCall(peticion).execute().use { respuesta ->
        if (!respuesta.isSuccessful) throw IOException("HTTP ${respuesta.code}")
        respuesta.body?.bytes() ?: throw IOException("Sin contenido")
    }

    fun estado() = ejecutar(peticion("estado").get().build())

    /** Todas las notas de este usuario en el servidor, para descargarlas a una tablet nueva */
    fun listarNotas(): List<NotaNube> = json.decodeFromString(ejecutar(peticion("notas").get().build()))

    fun descargarPagina(id: String, numero: Int): ByteArray = ejecutarBytes(peticion("notas/$id/paginas/$numero.png").get().build())

    fun subirMeta(id: String, meta: MetaNota) =
        ejecutar(peticion("notas/$id").put(json.encodeToString(MetaNota.serializer(), meta).toRequestBody(tipoJson)).build())

    /** Solo título, carpeta y ruta; false si la nota no está en el servidor (habrá que subirla entera) */
    fun actualizarMeta(id: String, cambios: CambiosMeta): Boolean = try {
        ejecutar(peticion("notas/$id").patch(json.encodeToString(CambiosMeta.serializer(), cambios).toRequestBody(tipoJson)).build())
        true
    } catch (e: IOException) {
        if (e.message?.startsWith("HTTP 404") == true) false else throw e
    }

    fun subirPagina(id: String, numero: Int, imagen: ByteArray, jpeg: Boolean) =
        ejecutar(peticion("notas/$id/paginas/$numero").put(imagen.toRequestBody(if (jpeg) tipoJpeg else tipoPng)).build())

    fun borrar(id: String) = ejecutar(peticion("notas/$id").delete().build())

    /** Ids borrados desde el visor web (u otra sesión), para reflejarlo también aquí */
    fun listarBorradas(): List<String> = json.decodeFromString(ejecutar(peticion("notas/borradas").get().build()))

    /** Contenido pedido añadir a notas desde fuera (por ejemplo, Claude por MCP) */
    fun listarAdiciones(): List<Adicion> = json.decodeFromString(ejecutar(peticion("notas/adiciones").get().build()))

    fun confirmarAdicion(adicionId: String) = ejecutar(peticion("notas/adiciones/$adicionId").delete().build())

    fun listarNuevas(): List<NotaNueva> = json.decodeFromString(ejecutar(peticion("notas/nuevas").get().build()))

    fun confirmarNueva(notaId: String) = ejecutar(peticion("notas/nuevas/$notaId").delete().build())

    fun listarApuntes(): List<ApuntePendiente> = json.decodeFromString(ejecutar(peticion("apuntes").get().build()))

    fun descargarApunte(apunteId: String): ByteArray = ejecutarBytes(peticion("apuntes/$apunteId.pdf").get().build())

    fun confirmarApunte(apunteId: String) = ejecutar(peticion("apuntes/$apunteId").delete().build())

    /** Para que se vea desde el servidor (MCP estado_apuntes) por qué un apunte no llega */
    fun informarErrorApunte(apunteId: String, error: String) {
        val cuerpo = json.encodeToString(ErrorApunte.serializer(), ErrorApunte(error))
        ejecutar(peticion("apuntes/$apunteId/error").post(cuerpo.toRequestBody(tipoJson)).build())
    }

    /** lineas: la expresión ya en texto cuando no hay imagen (una fórmula pasada a limpio) */
    fun resolver(
        png: ByteArray, lineas: List<List<String>>, color: Int, colorPasos: Int,
        preguntar: Boolean = false, aclaracion: String = "",
    ): ResultadoMatematico {
        val hex = { c: Int -> "#%06X".format(c and 0xFFFFFF) }
        val p = ajustes.actual
        val peticion = PeticionMatematicas(
            Base64.getEncoder().encodeToString(png), lineas, hex(color), hex(colorPasos), p.motorIA, p.formatoResultado,
            p.constantes.map { ConstanteEnviada(it.simbolo, it.valor, it.descripcion) }, preguntar && p.preguntarDudas, aclaracion,
        )
        val cuerpo = json.encodeToString(PeticionMatematicas.serializer(), peticion)
        return json.decodeFromString(ejecutar(peticion("matematicas").post(cuerpo.toRequestBody(tipoJson)).build()))
    }
}
