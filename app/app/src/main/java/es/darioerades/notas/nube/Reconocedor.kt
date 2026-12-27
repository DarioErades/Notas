package es.darioerades.notas.nube

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import es.darioerades.notas.datos.Ajustes
import es.darioerades.notas.datos.Herramienta
import es.darioerades.notas.datos.Trazo
import es.darioerades.notas.lienzo.Geometria
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

class Reconocedor(private val ajustes: Ajustes) {
    private val gestor = RemoteModelManager.getInstance()
    private val cerrojo = Mutex()
    private var idioma: String? = null
    private var cliente: DigitalInkRecognizer? = null
    private val _listo = MutableStateFlow(false)
    val listo: StateFlow<Boolean> = _listo

    fun prepararEnSegundoPlano() {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { preparar() }
    }

    private fun identificador(etiqueta: String) = runCatching {
        DigitalInkRecognitionModelIdentifier.fromLanguageTag(etiqueta)
            ?: DigitalInkRecognitionModelIdentifier.fromLanguageTag(etiqueta.substringBefore('-'))
    }.getOrNull()

    suspend fun preparar(): Boolean = cerrojo.withLock {
        val etiqueta = ajustes.actual.idiomaEscritura
        if (etiqueta == idioma && cliente != null) return@withLock true
        _listo.value = false
        val modelo = DigitalInkRecognitionModel.builder(identificador(etiqueta) ?: return@withLock false).build()
        val disponible = runCatching { gestor.isModelDownloaded(modelo).await() }.getOrDefault(false) ||
            runCatching { gestor.download(modelo, DownloadConditions.Builder().build()).await() }.isSuccess
        if (!disponible) return@withLock false
        cliente?.close()
        cliente = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(modelo).build())
        idioma = etiqueta
        _listo.value = true
        true
    }

    suspend fun reconocerLinea(linea: List<Trazo>): String? = candidatosLinea(linea)?.firstOrNull().orEmpty()

    /** Todas las lecturas posibles de una línea, de más a menos probable; null si no hay modelo */
    suspend fun candidatosLinea(linea: List<Trazo>): List<String>? {
        if (!preparar()) return null
        val tinta = Ink.builder()
        linea.forEach { t ->
            val trazo = Ink.Stroke.builder()
            for (i in 0 until t.numPuntos) trazo.addPoint(Ink.Point.create(t.x(i), t.y(i)))
            tinta.addStroke(trazo.build())
        }
        return runCatching {
            cliente!!.recognize(tinta.build()).await().candidates.map { it.text }
        }.getOrNull()
    }

    /** null si el modelo no está disponible */
    suspend fun reconocer(trazos: List<Trazo>): String? {
        val utiles = trazos.filter { it.herramienta != Herramienta.RESALTADOR }
        if (utiles.isEmpty()) return ""
        if (!preparar()) return null
        return Geometria.renglones(utiles)
            .mapNotNull { linea -> reconocerLinea(linea)?.takeIf { it.isNotBlank() } }
            .joinToString("\n")
    }
}
