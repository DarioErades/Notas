package es.darioerades.notas.datos

import android.content.Context
import es.darioerades.notas.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

@Serializable
enum class Tema { SISTEMA, CLARO, OSCURO }

@Serializable
enum class Utensilio { PLUMA, BOLIGRAFO, LAPIZ, RESALTADOR, FIGURA, LAZO, BORRADOR }

@Serializable
enum class TipoFigura { LINEA, LINEA_DISCONTINUA, FLECHA, RECTANGULO, ELIPSE, TRIANGULO, EJES_2D, EJES_3D, CRUZ, TICK }

/** Qué semiejes se dibujan: en 3D solo se usan COMPLETOS y POSITIVOS */
@Serializable
enum class ModoEjes { COMPLETOS, POSITIVOS, SOLO_Y_POSITIVO, SOLO_X_POSITIVO }

@Serializable
data class OpcionesEjes(val modo: ModoEjes = ModoEjes.COMPLETOS, val flechas: Boolean = false)

/** Qué hace arrastrar un solo dedo sobre el lienzo */
@Serializable
enum class AccionDedo { BORRAR, SELECCIONAR, NADA }

/** Constante del usuario (K = 9·10⁹, ε₀ = 8,85·10⁻¹²…) que la IA sustituye al resolver */
@Serializable
data class Constante(val letra: String, val subindice: String = "", val valor: String, val descripcion: String = "") {
    /** Como se le nombra a la IA: "K", "ε_{0}" */
    val simbolo get() = if (subindice.isBlank()) letra.trim() else "${letra.trim()}_{${subindice.trim()}}"
    /** Para mostrarla en pantalla: "K", "ε₀" */
    val visible: String get() {
        val sub = subindice.trim()
        return letra.trim() + when {
            sub.isEmpty() -> ""
            sub.all { it in SUBINDICES } -> sub.map { SUBINDICES.getValue(it) }.joinToString("")
            else -> "_$sub"
        }
    }
}

private val SUBINDICES = "0123456789".zip("₀₁₂₃₄₅₆₇₈₉").toMap()

val CONSTANTES_INICIALES = listOf(
    Constante("K", "", "9·10^9", "constante de Coulomb, N·m²/C²"),
    Constante("ε", "0", "8.85·10^-12", "permitividad del vacío, C²/(N·m²)"),
)

@Serializable
data class ConfigUtensilio(val color: Int, val grosor: Float, val detectaPresion: Boolean = true)

val PALETA_INICIAL = listOf(0xFF1D1D1F, 0xFF4F6BED, 0xFFE5484D).map { it.toInt() }

val COLORES_CARPETA = listOf(
    0xFF4F6BED, 0xFFE5484D, 0xFF2BB673, 0xFFF5A524, 0xFF8E4EC6, 0xFF0EA5E9, 0xFFEC4899, 0xFF64748B,
).map { it.toInt() }

val FUENTES = listOf("caveat" to "Caveat", "kalam" to "Kalam", "patrick_hand" to "Patrick Hand")

@Serializable
data class Preferencias(
    val tema: Tema = Tema.SISTEMA,
    val acento: Int = 0xFF4F6BED.toInt(),
    val papelOscuro: Boolean = false,
    val fondoPorDefecto: Fondo = Fondo.RAYAS,
    val tipoPorDefecto: TipoDocumento = TipoDocumento.BLOC,
    val anchoPagina: Float = ANCHO_PAGINA,
    val altoPagina: Float = ALTO_PAGINA,
    val fuente: String = "caveat",
    val tamanoMatematicas: Float = 1f,
    // Motor de IA que reconoce y resuelve las matemáticas: "gemini" o "groq"
    val motorIA: String = "gemini",
    // Cómo salen los resultados numéricos: "decimal" (3 cifras significativas) o "exacto" (fracciones, raíces…)
    val formatoResultado: String = "decimal",
    val constantes: List<Constante> = CONSTANTES_INICIALES,
    // Si la IA no está segura de cómo leer un símbolo, pregunta en la tarjeta del resultado antes de resolver
    val preguntarDudas: Boolean = true,
    val idiomaEscritura: String = "es-ES",
    val reconocerAlSincronizar: Boolean = true,
    val borradoParcial: Boolean = true,
    val radioBorrador: Float = 22f,
    val paleta: List<Int> = PALETA_INICIAL,
    // Con la nube desactivada la app funciona 100 % en local: no sube, no baja ni consulta nada del servidor
    val nubeActiva: Boolean = true,
    val servidor: String = BuildConfig.SERVIDOR,
    val token: String = BuildConfig.TOKEN,
    // Minutos entre comprobaciones automáticas de cambios en el servidor (borrados, MCP…); 0 = solo a mano y al volver a la app
    val intervaloSincronizacionMin: Int = 5,
    // Cada cuánto se suben los cambios a la nube: 0 = al momento, N = cada N minutos, -1 = solo con el botón de la nube.
    // Al salir de una nota, al abrir una y al cerrar la app se sube siempre.
    val intervaloSubidaMin: Int = 0,
    val utensilio: Utensilio = Utensilio.PLUMA,
    val figura: TipoFigura = TipoFigura.RECTANGULO,
    val ejes2D: OpcionesEjes = OpcionesEjes(),
    val ejes3D: OpcionesEjes = OpcionesEjes(ModoEjes.POSITIVOS),
    val seleccionRectangular: Boolean = false,
    val trazoDiscontinuo: Boolean = false,
    val figuraDiscontinua: Boolean = false,
    // El resaltador busca el texto que hay debajo (PDF, imagen o escrito) y lo subraya en línea recta
    val resaltadorTexto: Boolean = false,
    val accionDedo: AccionDedo = AccionDedo.BORRAR,
    // Mantener pulsado el botón de imagen inserta la última foto de la galería sin abrir el selector
    val ultimaFotoAlMantener: Boolean = true,
    val utensilios: Map<Utensilio, ConfigUtensilio> = mapOf(
        Utensilio.PLUMA to ConfigUtensilio(PALETA_INICIAL[0], 5f),
        Utensilio.BOLIGRAFO to ConfigUtensilio(PALETA_INICIAL[1], 3.5f),
        Utensilio.LAPIZ to ConfigUtensilio(0xFF4A4A4A.toInt(), 3f),
        Utensilio.RESALTADOR to ConfigUtensilio(0xFFFFF200.toInt(), 6f),
        Utensilio.FIGURA to ConfigUtensilio(PALETA_INICIAL[0], 4f),
    ),
) {
    fun config(u: Utensilio) = utensilios[u] ?: ConfigUtensilio(paleta.first(), 4f)
}

class Ajustes(contexto: Context) {
    private val prefs = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    private val _preferencias = MutableStateFlow(
        runCatching { json.decodeFromString<Preferencias>(prefs.getString("json", null)!!) }.getOrDefault(Preferencias())
    )
    val preferencias: StateFlow<Preferencias> = _preferencias
    val actual get() = _preferencias.value

    fun cambiar(cambio: (Preferencias) -> Preferencias) {
        val nuevas = cambio(_preferencias.value)
        _preferencias.value = nuevas
        prefs.edit().putString("json", json.encodeToString(Preferencias.serializer(), nuevas)).apply()
    }
}
