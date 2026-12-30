package es.darioerades.notas.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.RadioButton
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import es.darioerades.notas.datos.Imagen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.automirrored.outlined.ArrowRightAlt
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.ChangeHistory
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.PictureAsPdf
import es.darioerades.notas.datos.TipoFigura
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.IntSize
import es.darioerades.notas.datos.ModoEjes
import es.darioerades.notas.datos.OpcionesEjes
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CopyAll
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.HighlightAlt
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.darioerades.notas.Aplicacion
import es.darioerades.notas.datos.ConfigUtensilio
import es.darioerades.notas.datos.Documento
import es.darioerades.notas.datos.Fondo
import es.darioerades.notas.datos.Herramienta
import es.darioerades.notas.datos.Texto
import es.darioerades.notas.datos.Trazo
import es.darioerades.notas.datos.Utensilio
import es.darioerades.notas.lienzo.AreaFijada
import es.darioerades.notas.lienzo.Geometria
import es.darioerades.notas.lienzo.LienzoView
import es.darioerades.notas.lienzo.Vista
import es.darioerades.notas.nube.Adicion
import es.darioerades.notas.nube.ContenidoAdicion
import es.darioerades.notas.nube.ResultadoMatematico
import es.darioerades.notas.nube.construirContenidoAdicion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private sealed interface EstadoMatematicas {
    data object Resolviendo : EstadoMatematicas
    data class Resuelto(val resultado: ResultadoMatematico) : EstadoMatematicas
    data class Fallo(val mensaje: String) : EstadoMatematicas
    data class Duda(val pregunta: String, val opciones: List<String>, val responder: (String) -> Unit) : EstadoMatematicas
}

// No hay un icono de goma de borrar decente en material-icons-extended: se dibuja uno propio
// (un rectángulo inclinado con una raya, como una goma de verdad) en vez de reutilizar otro icono
private val IconoGoma: ImageVector by lazy {
    ImageVector.Builder(name = "Goma", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        group(rotate = -30f, pivotX = 12f, pivotY = 12f) {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(7f, 9f)
                lineTo(17f, 9f)
                lineTo(17f, 15f)
                lineTo(7f, 15f)
                close()
                moveTo(10.6f, 9f)
                lineTo(10.6f, 15f)
            }
        }
    }.build()
}

// Material no trae una línea discontinua; se dibuja igual que IconoGoma, a mano
private val IconoLineaDiscontinua: ImageVector by lazy {
    ImageVector.Builder(name = "LineaDiscontinua", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(2.5f, 12f); lineTo(6.5f, 12f)
            moveTo(10.5f, 12f); lineTo(14.5f, 12f)
            moveTo(18.5f, 12f); lineTo(21.5f, 12f)
        }
    }.build()
}

private val FIGURAS = listOf(
    TipoFigura.LINEA to Icons.Outlined.HorizontalRule,
    TipoFigura.LINEA_DISCONTINUA to IconoLineaDiscontinua,
    TipoFigura.FLECHA to Icons.AutoMirrored.Outlined.ArrowRightAlt,
    TipoFigura.RECTANGULO to Icons.Outlined.CropSquare,
    TipoFigura.ELIPSE to Icons.Outlined.Circle,
    TipoFigura.TRIANGULO to Icons.Outlined.ChangeHistory,
    TipoFigura.EJES_2D to Icons.AutoMirrored.Outlined.ShowChart,
    TipoFigura.EJES_3D to Icons.Outlined.ViewInAr,
)

// Lo que se dejó fijo arriba en cada nota, para reponerlo al volver a ella mientras la app siga abierta
private val areasFijadas = mutableMapOf<String, AreaFijada>()

private fun nombreFigura(tipo: TipoFigura) = when (tipo) {
    TipoFigura.LINEA_DISCONTINUA -> "Línea discontinua"
    TipoFigura.EJES_2D -> "Ejes 2D"
    TipoFigura.EJES_3D -> "Ejes 3D"
    else -> tipo.name.lowercase().replaceFirstChar { it.uppercase() }
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PantallaEditor(app: Aplicacion, notaId: String, alSalir: () -> Unit) {
    val preferencias by app.ajustes.preferencias.collectAsStateWithLifecycle()
    val biblioteca by app.repositorio.biblioteca.collectAsStateWithLifecycle()
    val estadoNube by app.sincronizador.estado.collectAsStateWithLifecycle()
    val progresoNube by app.sincronizador.progreso.collectAsStateWithLifecycle()
    val nota = biblioteca.notas.find { it.id == notaId }
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val avisos = remember { SnackbarHostState() }
    val lienzo = remember { LienzoView(contexto, app.renderizador) }

    var puedeDeshacer by remember { mutableStateOf(false) }
    var puedeRehacer by remember { mutableStateOf(false) }
    var rectSeleccion by remember { mutableStateOf<RectF?>(null) }
    var rectSoltar by remember { mutableStateOf<RectF?>(null) }
    var tamanoTexto by remember { mutableStateOf<Float?>(null) }
    var fondo by remember { mutableStateOf(Fondo.RAYAS) }
    var documentoActual by remember { mutableStateOf<Documento?>(null) }
    var cambiandoTamano by remember { mutableStateOf(false) }
    var insertandoTabla by remember { mutableStateOf(false) }
    var paginaActual by remember { mutableStateOf(0) }
    var totalPaginas by remember { mutableStateOf(1) }
    var verPaginas by remember { mutableStateOf(false) }
    var zoomPorcentaje by remember { mutableStateOf(100) }
    var zoomBloqueado by remember { mutableStateOf(false) }
    var matematicas by remember { mutableStateOf<EstadoMatematicas?>(null) }
    var convirtiendo by remember { mutableStateOf(false) }
    var renombrando by remember { mutableStateOf(false) }
    var editandoColor by remember { mutableStateOf<Int?>(null) }
    var anadiendoColor by remember { mutableStateOf(false) }
    var imagenARecortar by remember { mutableStateOf<Imagen?>(null) }
    var eligiendoPaginasPdf by remember { mutableStateOf(false) }
    var paginasPdf by remember { mutableStateOf<List<Int>?>(null) }
    var progresoPdf by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    if (nota == null) {
        LaunchedEffect(Unit) { alSalir() }
        return
    }

    fun avisar(texto: String) = alcance.launch { avisos.showSnackbar(texto) }
    val colorTextoTarjeta = MaterialTheme.colorScheme.onSurface.toArgb()

    // Imagen copiada desde otra app (no el copia/pega interno del lienzo): solo se lee al pegar, nunca antes
    fun uriImagenPortapapelesSistema(): Uri? {
        val gestor = contexto.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = gestor?.primaryClip?.takeIf { it.itemCount > 0 } ?: return null
        if (clip.description?.hasMimeType("image/*") != true) return null
        return clip.getItemAt(0).uri
    }

    fun insertarImagenDe(uri: Uri) = alcance.launch {
        runCatching { withContext(Dispatchers.IO) { app.renderizador.adjuntos.guardarImagen(contexto, uri) } }
            .onSuccess { (archivo, tamano) -> lienzo.insertarImagen(archivo, tamano.width, tamano.height) }
            .onFailure { avisar("No se pudo insertar la imagen: ${it.message}") }
    }

    val elegirImagen = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(::insertarImagenDe)
    }

    fun insertarUltimaFoto() = alcance.launch {
        val uri = withContext(Dispatchers.IO) { runCatching { ultimaFotoGaleria(contexto) }.getOrNull() }
        if (uri == null) avisar("No he encontrado ninguna foto en la galería") else insertarImagenDe(uri)
    }

    val pedirPermisoFotos = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { concedidos ->
        if (concedidos.values.any { it }) insertarUltimaFoto() else avisar("Sin permiso para leer la galería")
    }

    fun ultimaFotoConPermiso() {
        val permisos = permisosGaleria()
        if (permisos.any { ContextCompat.checkSelfPermission(contexto, it) == PackageManager.PERMISSION_GRANTED }) insertarUltimaFoto()
        else pedirPermisoFotos.launch(permisos)
    }

    // Se pueden elegir varios PDF a la vez: entran en el orden en que los devuelve el selector
    val elegirPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        avisar(if (uris.size == 1) "Importando PDF…" else "Importando ${uris.size} PDF…")
        alcance.launch {
            val fallos = mutableListOf<String>()
            val paginas = withContext(Dispatchers.IO) {
                uris.flatMap { uri ->
                    runCatching { app.renderizador.adjuntos.importarPdf(contexto, uri) }
                        .getOrElse { fallos += it.message ?: "archivo no válido"; emptyList() }
                }
            }
            lienzo.insertarPdfs(paginas)
            if (fallos.isNotEmpty()) avisar("No se pudieron importar ${fallos.size} de ${uris.size} PDF: ${fallos.first()}")
            else avisar(if (uris.size == 1) "PDF insertado" else "${uris.size} PDF insertados")
        }
    }

    val exportarPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val doc = documentoActual ?: return@rememberLauncherForActivityResult
        val elegidas = paginasPdf
        progresoPdf = 0 to (elegidas?.size ?: doc.paginas.size)
        alcance.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    contexto.contentResolver.openOutputStream(uri, "wt")?.use { salida ->
                        app.renderizador.exportarComoPdf(doc, salida, preferencias.papelOscuro, elegidas) { hechas, total ->
                            alcance.launch { progresoPdf = hechas to total }
                        }
                    } ?: error("No se pudo abrir el destino")
                }
            }.onSuccess { avisar("PDF exportado") }
                .onFailure { avisar(if (it is OutOfMemoryError) "No hay memoria para exportar tantas p\u00e1ginas de golpe" else "No se pudo exportar: ${it.message}") }
            progresoPdf = null
        }
    }

    suspend fun resolverConLineas(pagina: Int, limites: RectF, png: ByteArray, lineas: List<List<String>>, aclaracion: String = "") {
        try {
            val preferencias = app.ajustes.actual
            val resultado = withContext(Dispatchers.IO) {
                app.sincronizador.cliente.resolver(png, lineas, preferencias.acento, colorTextoTarjeta, preguntar = true, aclaracion = aclaracion)
            }
            if (resultado.duda.isNotBlank()) {
                // Se pregunta en la tarjeta y se vuelve a pedir con la respuesta; el resaltado se queda mientras tanto
                val resaltado = lienzo.resaltado
                matematicas = EstadoMatematicas.Duda(resultado.duda, resultado.opciones) { respuesta ->
                    matematicas = EstadoMatematicas.Resolviendo
                    lienzo.resaltado = resaltado
                    alcance.launch { resolverConLineas(pagina, limites, png, lineas, "«${resultado.duda}» → $respuesta") }
                }
            } else if (!resultado.reconocido || resultado.anotacion.isBlank()) {
                matematicas = EstadoMatematicas.Fallo("No he reconocido ninguna expresión matemática")
            } else {
                val tamano = (limites.height() * 0.8f).coerceIn(40f, 120f) * preferencias.tamanoMatematicas
                val x = limites.right + tamano * 0.35f
                val imagen = resultado.imagenResultado?.let { base64 ->
                    withContext(Dispatchers.IO) { app.renderizador.adjuntos.guardarBytes(Base64.decode(base64, Base64.DEFAULT), ".img") }
                }
                if (imagen != null && imagen.second.width > 0) {
                    // Un "ex" de MathJax es la altura de la x: aproximadamente 0,45 del tamaño de letra
                    val escala = tamano * 0.45f / resultado.pxPorEx
                    val (archivo, px) = imagen
                    val alto = px.height * escala
                    lienzo.insertarImagenEn(pagina, Imagen(archivo, x, limites.centerY() - alto / 2f, px.width * escala, alto, matematica = true))
                } else {
                    val fuente = preferencias.fuente
                    val ancho = app.renderizador.medirAncho(resultado.anotacion, tamano, fuente) + tamano
                    val provisional = Texto(resultado.anotacion, 0f, 0f, ancho, tamano, 0, fuente)
                    val alto = app.renderizador.maqueta(provisional).height
                    lienzo.insertarTexto(pagina, provisional.copy(x = x, y = limites.centerY() - alto / 2f, color = preferencias.acento))
                }
                matematicas = EstadoMatematicas.Resuelto(resultado)
            }
        } catch (e: Exception) {
            matematicas = EstadoMatematicas.Fallo(e.message ?: "Error al resolver")
        } finally {
            lienzo.resaltado = null
        }
    }

    fun avisoNube(accion: String) =
        if (!app.ajustes.actual.nubeActiva) "Activa la nube en Ajustes para $accion" else "Configura el servidor en Ajustes para $accion"

    fun resolver(pagina: Int, trazos: List<Trazo>, limites: RectF) {
        if (!app.sincronizador.cliente.configurado) {
            lienzo.resaltado = null
            avisar(avisoNube("resolver fórmulas"))
            return
        }
        matematicas = EstadoMatematicas.Resolviendo
        alcance.launch {
            // La IA del servidor lee la imagen directamente (las lecturas de ML Kit solo la confundían)
            val png = withContext(Dispatchers.IO) { app.renderizador.recortePng(trazos, limites) }
            resolverConLineas(pagina, limites, png, emptyList())
        }
    }

    // Como resolver(), pero para una expresión ya pasada a limpio (sin trazos, solo texto):
    // no hace falta reconocer nada, se manda el texto directo y la IA lo resuelve sin imagen
    fun resolverTexto(pagina: Int, textos: List<Texto>, limites: RectF) {
        if (!app.sincronizador.cliente.configurado) {
            avisar(avisoNube("resolver fórmulas"))
            return
        }
        matematicas = EstadoMatematicas.Resolviendo
        alcance.launch { resolverConLineas(pagina, limites, ByteArray(0), textos.map { listOf(it.contenido) }) }
    }

    // Como resolver(), pero sin resolver: solo transcribe la expresión a números y símbolos
    // limpios (mejor que el reconocimiento de escritura normal para raíces, fracciones, potencias…)
    // y sustituye los trazos seleccionados, igual que convertirATexto().
    fun pasarMatesALimpio() {
        val seleccion = lienzo.seleccionActual() ?: return
        val trazos = seleccion.trazos.filter { it.herramienta != Herramienta.RESALTADOR }
        if (trazos.isEmpty()) return
        if (!app.sincronizador.cliente.configurado) {
            avisar(avisoNube("reconocer fórmulas"))
            return
        }
        val pagina = seleccion.pagina
        val limites = RectF().apply { trazos.forEach { union(it.limites) } }
        convirtiendo = true
        lienzo.quitarSeleccion()
        alcance.launch {
            try {
                val resultado = withContext(Dispatchers.IO) {
                    app.sincronizador.cliente.resolver(app.renderizador.recortePng(trazos, limites), emptyList(), preferencias.acento, colorTextoTarjeta)
                }
                if (!resultado.reconocido || resultado.leido.isBlank()) {
                    avisar("No he reconocido ninguna expresión matemática")
                } else {
                    val tamano = (limites.height() * 0.9f).coerceIn(24f, 90f)
                    val imagen = resultado.imagenLeido?.let { base64 ->
                        withContext(Dispatchers.IO) { app.renderizador.adjuntos.guardarBytes(Base64.decode(base64, Base64.DEFAULT), ".img") }
                    }
                    if (imagen != null && imagen.second.width > 0) {
                        // Tipografiado de verdad (fracciones, raíces…) en vez de texto plano
                        val escala = tamano * 0.45f / resultado.pxPorEx
                        val (archivo, px) = imagen
                        val alto = px.height * escala
                        val nueva = Imagen(archivo, limites.left, limites.centerY() - alto / 2f, px.width * escala, alto, matematica = true)
                        lienzo.reemplazarTrazosPorImagen(pagina, trazos, nueva)
                    } else {
                        val fuente = app.ajustes.actual.fuente
                        val ancho = app.renderizador.medirAncho(resultado.leido, tamano, fuente) + tamano * 0.5f
                        val provisional = Texto(resultado.leido, limites.left, 0f, ancho, tamano, trazos.first().color, fuente)
                        val alto = app.renderizador.maqueta(provisional).height
                        lienzo.reemplazarTrazosPorTextos(pagina, trazos, listOf(provisional.copy(y = limites.centerY() - alto / 2f)))
                    }
                }
            } catch (e: Exception) {
                avisar(e.message ?: "Error al reconocer")
            } finally {
                convirtiendo = false
            }
        }
    }

    // Separa la línea en tramos consecutivos (de izq. a der.) del mismo color, para que cada
    // parte escrita con un color distinto se reconozca y pinte por separado
    fun tramosPorColor(linea: List<Trazo>): List<List<Trazo>> {
        val ordenados = linea.sortedBy { it.limites.left }
        val tramos = mutableListOf<MutableList<Trazo>>()
        ordenados.forEach { t ->
            if (tramos.isNotEmpty() && tramos.last().last().color == t.color) tramos.last().add(t) else tramos.add(mutableListOf(t))
        }
        return tramos
    }

    fun convertirATexto() {
        val seleccion = lienzo.seleccionActual() ?: return
        val trazos = seleccion.trazos.filter { it.herramienta != Herramienta.RESALTADOR }
        if (trazos.isEmpty()) return
        val pagina = seleccion.pagina
        convirtiendo = true
        lienzo.quitarSeleccion()
        alcance.launch {
            try {
                if (!app.reconocedor.preparar()) {
                    avisar("No se pudo preparar el reconocimiento (la primera vez necesita internet)")
                    return@launch
                }
                val fuente = app.ajustes.actual.fuente
                val textos = Geometria.renglones(trazos).flatMap { linea ->
                    val caja = RectF().apply { linea.forEach { union(it.limites) } }
                    val tamano = (caja.height() * 0.4f).coerceIn(18f, 90f)
                    var x = caja.left
                    tramosPorColor(linea).mapNotNull { tramo ->
                        val contenido = app.reconocedor.reconocerLinea(tramo)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val ancho = app.renderizador.medirAncho(contenido, tamano, fuente) + tamano * 0.5f
                        val provisional = Texto(contenido, x, 0f, ancho, tamano, tramo.first().color, fuente)
                        x += ancho
                        provisional.copy(y = caja.centerY() - app.renderizador.maqueta(provisional).height / 2f)
                    }
                }
                if (textos.isEmpty()) avisar("No he reconocido texto") else lienzo.reemplazarTrazosPorTextos(pagina, trazos, textos)
            } finally {
                convirtiendo = false
            }
        }
    }

    // Aplica en el documento en memoria del editor (no en disco) lo que Claude añadió por MCP a
    // esta nota, para que aparezca al instante sin que el próximo autoguardado se lo lleve por
    // delante. Devuelve false solo cuando hace falta una página nueva en un bloc: eso se deja para cuando se
    // cierre la nota y lo aplique la sincronización normal.
    fun aplicarAdicionEnVivo(adicion: Adicion): Boolean {
        val abierto = documentoActual ?: return false
        val objetivo = (adicion.pagina ?: abierto.paginas.size).coerceAtLeast(1)
        if (abierto.esPizarra) lienzo.asegurarPaginasPizarra(objetivo)
        val doc = lienzo.documento
        if (objetivo > doc.paginas.size) return false
        if (adicion.tipo == "pagina") return true
        val indice = (objetivo - 1).coerceIn(0, doc.paginas.lastIndex)
        when (val contenido = construirContenidoAdicion(doc, indice, adicion, app.renderizador)) {
            is ContenidoAdicion.DeTexto -> lienzo.insertarTexto(indice, contenido.texto)
            is ContenidoAdicion.DeImagen -> lienzo.insertarImagenEn(indice, contenido.imagen, contenido.tablas)
            is ContenidoAdicion.DeTrazo -> lienzo.insertarTrazo(indice, contenido.trazo)
            is ContenidoAdicion.DeTabla -> lienzo.insertarTablaEn(indice, contenido.tabla)
            null -> Unit
        }
        return true
    }

    LaunchedEffect(notaId) {
        val documento = withContext(Dispatchers.IO) { app.leerDocumento(notaId) }
        val vista = nota.takeIf { it.zoom > 0f }?.let { Vista(it.zoom, it.scrollX, it.scrollY, it.pagina) }
        lienzo.cargar(documento, vista, areasFijadas[notaId])
        fondo = documento.fondo
        documentoActual = documento
    }

    // Recuerda el zoom y el scroll de esta nota para cuando se vuelva a abrir, y marca que esta
    // nota está abierta para que las correcciones que lleguen por MCP se pinten al instante
    // También al pasar la app a segundo plano: si Android la cierra con la nota abierta no llega a haber onDispose
    val ciclo = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(notaId) {
        app.sincronizador.notaAbierta = notaId
        fun guardarVista() {
            val vista = lienzo.vistaActual()
            // Antes de cargar el documento la vista no es la de esta nota: no se guarda encima de la buena
            if (vista.escala > 0f && documentoActual != null) app.repositorio.guardarVista(notaId, vista.escala, vista.despX, vista.despY, vista.pagina)
        }
        val observador = LifecycleEventObserver { _, evento -> if (evento == Lifecycle.Event.ON_STOP) guardarVista() }
        ciclo.addObserver(observador)
        onDispose {
            ciclo.removeObserver(observador)
            if (documentoActual != null) lienzo.fijada?.let { areasFijadas[notaId] = it } ?: areasFijadas.remove(notaId)
            if (app.sincronizador.notaAbierta == notaId) app.sincronizador.notaAbierta = null
            guardarVista()
        }
    }

    // Mientras esta nota está abierta, se comprueba cada pocos segundos si Claude (u otro origen
    // MCP) le ha añadido algo, y se pinta al momento en el documento en memoria del editor
    LaunchedEffect(notaId) {
        val cliente = app.sincronizador.cliente
        while (true) {
            delay(5000)
            if (!cliente.configurado) continue
            val adiciones = runCatching { withContext(Dispatchers.IO) { cliente.listarAdiciones() } }.getOrNull() ?: continue
            adiciones.filter { it.notaId == notaId }.forEach { adicion ->
                val aplicada = runCatching { aplicarAdicionEnVivo(adicion) }.getOrDefault(false)
                if (aplicada) runCatching { withContext(Dispatchers.IO) { cliente.confirmarAdicion(adicion.adicionId) } }
            }
        }
    }

    DisposableEffect(lienzo) {
        lienzo.oyente = object : LienzoView.Oyente {
            override fun alCambiarDocumento(documento: Documento) {
                app.guardar(notaId, documento)
                fondo = documento.fondo
                documentoActual = documento
            }

            override fun alCambiarHistorial(deshacer: Boolean, rehacer: Boolean) {
                puedeDeshacer = deshacer
                puedeRehacer = rehacer
            }

            override fun alCambiarSeleccion(rectPantalla: RectF?) {
                rectSeleccion = rectPantalla
                tamanoTexto = lienzo.seleccionActual()?.textos?.takeIf { it.isNotEmpty() }?.map { it.tamano }?.average()?.toFloat()
            }

            override fun alPedirSoltarFijada(rectPantalla: RectF?) {
                rectSoltar = rectPantalla
            }

            override fun alCambiarPagina(actual: Int, total: Int) {
                // Se guarda ya al cambiar de página, sin esperar a salir de la nota
                if (actual != paginaActual && documentoActual != null) {
                    val vista = lienzo.vistaActual()
                    app.repositorio.guardarVista(notaId, vista.escala, vista.despX, vista.despY, vista.pagina)
                }
                paginaActual = actual
                totalPaginas = total
            }

            override fun alCambiarZoom(porcentaje: Int, bloqueado: Boolean) {
                zoomPorcentaje = porcentaje
                zoomBloqueado = bloqueado
            }

            override fun alNoCaberTabla() {
                avisar("No cabe más en la hoja: haz la tabla más pequeña con el lazo")
            }
        }
        onDispose { lienzo.oyente = null }
    }

    val utensilio = preferencias.utensilio
    val config = preferencias.config(utensilio)
    fun cambiarConfig(cambio: (ConfigUtensilio) -> ConfigUtensilio) =
        app.ajustes.cambiar { it.copy(utensilios = it.utensilios + (utensilio to cambio(it.config(utensilio)))) }

    fun elegirColor(color: Int) {
        val actual = app.ajustes.actual.utensilio
        if (actual == Utensilio.LAZO && lienzo.seleccionActual() != null) {
            lienzo.colorearSeleccion(color)
            return
        }
        // El lápiz siempre pinta en grafito: elegir un color con él puesto pasa al bolígrafo
        val destino = if (actual == Utensilio.LAZO || actual == Utensilio.BORRADOR || actual == Utensilio.LAPIZ) Utensilio.PLUMA else actual
        app.ajustes.cambiar {
            it.copy(utensilio = destino, utensilios = it.utensilios + (destino to it.config(destino).copy(color = color)))
        }
        lienzo.utensilio = destino
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 2.dp) {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = alSalir) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                TextButton(onClick = { renombrando = true }, modifier = Modifier.widthIn(max = 220.dp)) {
                    Text(nota.titulo, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                VerticalDivider(Modifier.height(32.dp).padding(horizontal = 6.dp))

                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    BotonUtensilio(Utensilio.PLUMA, Icons.Outlined.Create, "Bolígrafo", preferencias.utensilio, app) {
                        val cfg = preferencias.config(Utensilio.PLUMA)
                        ColoresEnMenu(Utensilio.PLUMA, cfg.color, preferencias.paleta, app)
                        Text("Bolígrafo", style = MaterialTheme.typography.labelLarge)
                        SliderConNumero("Grosor", cfg.grosor, 1f..20f) { v -> cambiarConfigDe(Utensilio.PLUMA, app) { it.copy(grosor = v) } }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Detecta presión", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Switch(cfg.detectaPresion, { v -> cambiarConfigDe(Utensilio.PLUMA, app) { it.copy(detectaPresion = v) } })
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Trazo discontinuo", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Switch(preferencias.trazoDiscontinuo, { v -> app.ajustes.cambiar { it.copy(trazoDiscontinuo = v) } })
                        }
                    }
                    BotonUtensilio(Utensilio.LAPIZ, Icons.Outlined.Draw, "Lápiz", preferencias.utensilio, app) {
                        Text("Lápiz", style = MaterialTheme.typography.labelLarge)
                        SliderConNumero("Grosor", preferencias.config(Utensilio.LAPIZ).grosor, 1f..20f) { v ->
                            cambiarConfigDe(Utensilio.LAPIZ, app) { it.copy(grosor = v) }
                        }
                        Text(
                            "Con el lápiz elegido, borrar con el dedo solo quita lo pintado a lápiz",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BotonUtensilio(Utensilio.RESALTADOR, Icons.Outlined.Brush, "Resaltador", preferencias.utensilio, app) {
                        ColoresEnMenu(Utensilio.RESALTADOR, preferencias.config(Utensilio.RESALTADOR).color, preferencias.paleta, app)
                        Text("Resaltador", style = MaterialTheme.typography.labelLarge)
                        SliderConNumero("Grosor", preferencias.config(Utensilio.RESALTADOR).grosor, 1f..20f) { v ->
                            cambiarConfigDe(Utensilio.RESALTADOR, app) { it.copy(grosor = v) }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Ajustar al texto", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Detecta el texto de debajo (PDF, foto o escrito) y lo subraya recto",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(preferencias.resaltadorTexto, { v -> app.ajustes.cambiar { it.copy(resaltadorTexto = v) } })
                        }
                    }
                    BotonUtensilio(Utensilio.FIGURA, Icons.Outlined.Category, "Figuras", preferencias.utensilio, app) {
                        ColoresEnMenu(Utensilio.FIGURA, preferencias.config(Utensilio.FIGURA).color, preferencias.paleta, app)
                        Text("Figura", style = MaterialTheme.typography.labelLarge)
                        FIGURAS.forEach { (tipo, icono) ->
                            if (tipo == TipoFigura.EJES_2D || tipo == TipoFigura.EJES_3D) {
                                val es3D = tipo == TipoFigura.EJES_3D
                                ItemEjes(
                                    nombre = nombreFigura(tipo),
                                    icono = icono,
                                    elegido = tipo == preferencias.figura,
                                    opciones = if (es3D) preferencias.ejes3D else preferencias.ejes2D,
                                    es3D = es3D,
                                    alElegir = { app.ajustes.cambiar { it.copy(figura = tipo) } },
                                    alCambiar = { nuevas ->
                                        app.ajustes.cambiar { if (es3D) it.copy(figura = tipo, ejes3D = nuevas) else it.copy(figura = tipo, ejes2D = nuevas) }
                                    },
                                )
                            } else DropdownMenuItem(
                                text = { Text(nombreFigura(tipo)) },
                                leadingIcon = { Icon(icono, null) },
                                trailingIcon = { if (tipo == preferencias.figura) Icon(Icons.Outlined.Check, null) },
                                onClick = { app.ajustes.cambiar { it.copy(figura = tipo) } },
                                contentPadding = PaddingValues(horizontal = 0.dp),
                            )
                        }
                        Text(
                            "Mantén pulsados los ejes para ver sus opciones",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HorizontalDivider()
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Discontinua", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Switch(preferencias.figuraDiscontinua, { v -> app.ajustes.cambiar { it.copy(figuraDiscontinua = v) } })
                        }
                        SliderConNumero("Grosor", preferencias.config(Utensilio.FIGURA).grosor, 1f..20f) { v ->
                            cambiarConfigDe(Utensilio.FIGURA, app) { it.copy(grosor = v) }
                        }
                    }
                    BotonUtensilio(Utensilio.LAZO, Icons.Outlined.HighlightAlt, "Lazo", preferencias.utensilio, app) {
                        Text("Selección", style = MaterialTheme.typography.labelLarge)
                        DropdownMenuItem(
                            text = { Text("Libre") }, leadingIcon = { Icon(Icons.Outlined.Gesture, null) },
                            trailingIcon = { if (!preferencias.seleccionRectangular) Icon(Icons.Outlined.Check, null) },
                            onClick = { app.ajustes.cambiar { it.copy(seleccionRectangular = false) } },
                            contentPadding = PaddingValues(horizontal = 0.dp),
                        )
                        DropdownMenuItem(
                            text = { Text("Rectangular") }, leadingIcon = { Icon(Icons.Outlined.CropFree, null) },
                            trailingIcon = { if (preferencias.seleccionRectangular) Icon(Icons.Outlined.Check, null) },
                            onClick = { app.ajustes.cambiar { it.copy(seleccionRectangular = true) } },
                            contentPadding = PaddingValues(horizontal = 0.dp),
                        )
                    }
                    BotonUtensilio(Utensilio.BORRADOR, IconoGoma, "Borrador", preferencias.utensilio, app) {
                        Text("Borrador", style = MaterialTheme.typography.labelLarge)
                        DropdownMenuItem(
                            text = { Text("Borra solo lo que toco") },
                            trailingIcon = { if (preferencias.borradoParcial) Icon(Icons.Outlined.Check, null) },
                            onClick = { app.ajustes.cambiar { it.copy(borradoParcial = true) } },
                            contentPadding = PaddingValues(horizontal = 0.dp),
                        )
                        DropdownMenuItem(
                            text = { Text("Borra el trazo entero") },
                            trailingIcon = { if (!preferencias.borradoParcial) Icon(Icons.Outlined.Check, null) },
                            onClick = { app.ajustes.cambiar { it.copy(borradoParcial = false) } },
                            contentPadding = PaddingValues(horizontal = 0.dp),
                        )
                        HorizontalDivider()
                        SliderConNumero("Tamaño", preferencias.radioBorrador, 8f..60f) { v -> app.ajustes.cambiar { it.copy(radioBorrador = v) } }
                    }
                    // Tocar abre el selector; mantener pulsado (si está activado en Ajustes) mete directamente la última foto
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = { elegirImagen.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                onLongClick = if (preferencias.ultimaFotoAlMantener) ({ ultimaFotoConPermiso() }) else null,
                            ),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.AddPhotoAlternate, "Insertar imagen", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    VerticalDivider(Modifier.height(32.dp).padding(horizontal = 8.dp))

                    // Todos los colores a la vista: si no caben, solo la paleta se desplaza, no la barra entera
                    Row(
                        Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        preferencias.paleta.forEachIndexed { indiceReal, color ->
                            var verMenuColor by remember(indiceReal) { mutableStateOf(false) }
                            Box {
                                Muestra(
                                    color = color,
                                    seleccionada = utensilio != Utensilio.LAZO && utensilio != Utensilio.BORRADOR && utensilio != Utensilio.LAPIZ && color == config.color,
                                    tamano = 30.dp,
                                    alPulsar = { elegirColor(color) },
                                    alMantener = { verMenuColor = true },
                                )
                                DropdownMenu(expanded = verMenuColor, onDismissRequest = { verMenuColor = false }) {
                                    DropdownMenuItem(text = { Text("Editar") }, onClick = { editandoColor = indiceReal; verMenuColor = false })
                                    DropdownMenuItem(
                                        text = { Text("Eliminar") },
                                        enabled = preferencias.paleta.size > 1,
                                        onClick = {
                                            app.ajustes.cambiar { it.copy(paleta = it.paleta.filterIndexed { idx, _ -> idx != indiceReal }) }
                                            verMenuColor = false
                                        },
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { anadiendoColor = true }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Outlined.Add, "Añadir color")
                        }
                    }
                }

                run {
                    val esPizarra = documentoActual?.esPizarra == true
                    VerticalDivider(Modifier.height(32.dp).padding(horizontal = 6.dp))
                    ControlPaginas(
                        pagina = paginaActual,
                        total = totalPaginas,
                        onAnterior = { lienzo.irAPagina(paginaActual - 1) },
                        onSiguiente = {
                            if (paginaActual >= totalPaginas - 1) {
                                if (esPizarra) lienzo.insertarPaginaPizarra(despues = true) else lienzo.insertarPaginas(despues = true)
                            } else lienzo.irAPagina(paginaActual + 1)
                        },
                        onInsertarDetras = {
                            if (esPizarra) lienzo.insertarPaginaPizarra(despues = true) else lienzo.insertarPaginas(despues = true)
                        },
                        onAbrirGrid = { verPaginas = true },
                    )
                }
                VerticalDivider(Modifier.height(32.dp).padding(horizontal = 6.dp))
                IconButton(onClick = lienzo::deshacer, enabled = puedeDeshacer) {
                    Icon(Icons.AutoMirrored.Filled.Undo, "Deshacer")
                }
                IconButton(onClick = lienzo::rehacer, enabled = puedeRehacer) {
                    Icon(Icons.AutoMirrored.Filled.Redo, "Rehacer")
                }
                MenuFondo(fondo) { lienzo.cambiarFondo(it) }
                IconoNube(estadoNube, progresoNube) { app.sincronizador.subirPendientes() }
                MenuMas(
                    esPizarra = documentoActual?.esPizarra == true,
                    puedeBorrarPagina = (documentoActual?.paginas?.size ?: 0) > 1,
                    hayPortapapeles = lienzo.hayPortapapeles() || uriImagenPortapapelesSistema() != null,
                    papelOscuro = preferencias.papelOscuro,
                    alPegar = {
                        // Gana lo copiado más reciente: una imagen copiada en otra app tras copiar en el lienzo va primero
                        val uri = uriImagenPortapapelesSistema()
                        if (lienzo.hayPortapapeles() && (uri == null || !lienzo.sistemaCopiadoDespues())) {
                            app.ajustes.cambiar { it.copy(utensilio = Utensilio.LAZO) }
                            lienzo.utensilio = Utensilio.LAZO
                            lienzo.pegar()
                        } else {
                            if (uri != null) {
                                alcance.launch {
                                    runCatching { withContext(Dispatchers.IO) { app.renderizador.adjuntos.guardarImagen(contexto, uri) } }
                                        .onSuccess { (archivo, tamano) -> lienzo.insertarImagen(archivo, tamano.width, tamano.height) }
                                        .onFailure { avisar("No se pudo pegar la imagen: ${it.message}") }
                                }
                            }
                        }
                    },
                    alIrAlFinal = lienzo::ultimaPagina,
                    alAjustar = lienzo::ajustarAncho,
                    alBorrarPagina = lienzo::borrarPaginaVisible,
                    alCambiarTamano = { cambiandoTamano = true },
                    alAnadirPagina = { despues -> if (documentoActual?.esPizarra == true) lienzo.insertarPaginaPizarra(despues) else lienzo.insertarPaginas(despues) },
                    alInsertarPdf = { elegirPdf.launch(arrayOf("application/pdf")) },
                    alInsertarTabla = { insertandoTabla = true },
                    alCambiarPapel = { app.ajustes.cambiar { it.copy(papelOscuro = !it.papelOscuro) } },
                    alExportarPdf = {
                        if ((documentoActual?.paginas?.size ?: 0) > 1) eligiendoPaginasPdf = true
                        else { paginasPdf = null; exportarPdf.launch(nombrePdf(nota.titulo)) }
                    },
                )
            }
        }

        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(
                factory = { lienzo },
                modifier = Modifier.fillMaxSize(),
                update = { v ->
                    v.utensilio = preferencias.utensilio
                    v.color = config.color
                    v.grosor = config.grosor
                    v.detectaPresion = config.detectaPresion
                    v.papelOscuro = preferencias.papelOscuro
                    v.borradoParcial = preferencias.borradoParcial
                    v.radioBorrador = preferencias.radioBorrador
                    v.colorAcento = preferencias.acento
                    v.figura = preferencias.figura
                    v.ejes2D = preferencias.ejes2D
                    v.ejes3D = preferencias.ejes3D
                    v.seleccionRectangular = preferencias.seleccionRectangular
                    v.trazoDiscontinuo = preferencias.trazoDiscontinuo
                    v.figuraDiscontinua = preferencias.figuraDiscontinua
                    v.resaltadorTexto = preferencias.resaltadorTexto
                    v.accionDedo = preferencias.accionDedo
                },
            )

            if (zoomPorcentaje != 100 || zoomBloqueado) {
                IndicadorZoom(
                    porcentaje = zoomPorcentaje,
                    bloqueado = zoomBloqueado,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 20.dp),
                    onAlternarBloqueo = { lienzo.alternarBloqueoZoom() },
                    onRestablecer = { lienzo.restablecerZoom() },
                )
            }

            rectSoltar?.let { r ->
                val lado = 36.dp
                val x = with(LocalDensity.current) { (r.left - (lado + 4.dp).toPx()).coerceAtLeast(4.dp.toPx()) }
                Surface(
                    onClick = lienzo::quitarFijada,
                    shape = CircleShape,
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp,
                    modifier = Modifier.offset { IntOffset(x.roundToInt(), (r.top + 4.dp.toPx()).roundToInt()) }.size(lado),
                ) { Icon(Icons.Outlined.Close, "Dejar de fijar", Modifier.padding(8.dp)) }
            }

            rectSeleccion?.let { r ->
                // Con el cuadrado se puede marcar una zona sin nada seleccionable (el enunciado de un PDF): solo se puede fijar
                val soloArea = lienzo.seleccionActual() == null
                val densidad = LocalDensity.current
                val anchoBarra = with(densidad) { (if (soloArea) 220.dp else if (tamanoTexto != null) 580.dp else 440.dp).toPx() }
                val altoBarra = with(densidad) { 56.dp.toPx() }
                val maximoX = with(densidad) { maxWidth.toPx() } - anchoBarra
                val x = r.left.coerceIn(0f, max(0f, maximoX))
                val y = if (r.top > altoBarra + 24f) r.top - altoBarra - 20f else r.bottom + 20f
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 4.dp,
                    shadowElevation = 10.dp,
                    modifier = Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) },
                ) {
                    if (soloArea) Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = lienzo::fijarSeleccion) {
                            Icon(Icons.Outlined.PushPin, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Fijar arriba")
                        }
                        IconButton(onClick = lienzo::quitarSeleccion) { Icon(Icons.Outlined.Close, "Cerrar selección") }
                    } else Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = lienzo::fijarSeleccion) { Icon(Icons.Outlined.PushPin, "Fijar arriba") }
                        IconButton(onClick = lienzo::borrarSeleccion) { Icon(Icons.Outlined.Delete, "Borrar") }
                        IconButton(onClick = { lienzo.copiarSeleccion(); avisar("Copiado") }) { Icon(Icons.Outlined.ContentCopy, "Copiar") }
                        IconButton(onClick = lienzo::duplicarSeleccion) { Icon(Icons.Outlined.CopyAll, "Duplicar") }
                        IconButton(onClick = { anadiendoColor = true }) { Icon(Icons.Outlined.Palette, "Color") }
                        tamanoTexto?.let { tamano -> ControlTamanoTexto(tamano, lienzo::cambiarTamanoTextos) }
                        lienzo.seleccionActual()?.imagenes?.singleOrNull()?.let { imagen ->
                            IconButton(onClick = { imagenARecortar = imagen }) { Icon(Icons.Outlined.Crop, "Recortar") }
                        }
                        if (convirtiendo) {
                            CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                        } else {
                            IconButton(onClick = ::convertirATexto) { Icon(Icons.Outlined.TextFields, "Convertir a texto") }
                        }
                        IconButton(onClick = {
                            lienzo.seleccionActual()?.let { s ->
                                val trazos = s.trazos.filter { it.herramienta != Herramienta.RESALTADOR }
                                if (trazos.isNotEmpty()) {
                                    val limites = RectF().apply { trazos.forEach { union(it.limites) } }
                                    lienzo.quitarSeleccion()
                                    lienzo.resaltado = s.pagina to limites
                                    resolver(s.pagina, trazos, limites)
                                } else if (s.textos.isNotEmpty()) {
                                    val limites = RectF().apply { s.textos.forEach { union(app.renderizador.limitesTexto(it)) } }
                                    lienzo.quitarSeleccion()
                                    resolverTexto(s.pagina, s.textos, limites)
                                }
                            }
                        }) { Icon(Icons.Outlined.Functions, "Resolver") }
                        IconButton(onClick = ::pasarMatesALimpio) { Icon(Icons.Outlined.AutoFixHigh, "Pasar las matemáticas a limpio") }
                        IconButton(onClick = lienzo::quitarSeleccion) { Icon(Icons.Outlined.Close, "Cerrar selección") }
                    }
                }
            }

            matematicas?.let { estado ->
                TarjetaMatematicas(estado, Modifier.align(Alignment.BottomEnd).padding(20.dp)) { matematicas = null }
            }

            SnackbarHost(avisos, Modifier.align(Alignment.BottomCenter)) { Snackbar(it) }
        }
    }

    if (verPaginas) {
        documentoActual?.let { d ->
            DialogoPaginas(
                app = app, documento = d, paginaActual = paginaActual, oscuro = preferencias.papelOscuro,
                alElegir = { i -> lienzo.irAPagina(i) },
                alReordenar = { desde, hasta -> lienzo.reordenarPaginas(desde, hasta) },
                alBorrar = { i -> lienzo.borrarPagina(i) },
                alCerrar = { verPaginas = false },
            )
        }
    }
    if (eligiendoPaginasPdf) {
        documentoActual?.let { d ->
            // La hoja libre del final (en blanco) no cuenta como página a exportar
            val total = d.paginas.size - (if (!d.esPizarra && d.paginas.size > 1 && d.paginas.last().vacia) 1 else 0)
            DialogoExportarPdf(total, paginaActual.coerceIn(0, total - 1), { elegidas ->
                eligiendoPaginasPdf = false
                paginasPdf = elegidas
                exportarPdf.launch(nombrePdf(nota.titulo))
            }) { eligiendoPaginasPdf = false }
        }
    }
    progresoPdf?.let { (hechas, total) ->
        Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
            Surface(shape = RoundedCornerShape(24.dp), tonalElevation = 3.dp) {
                Column(Modifier.padding(24.dp).widthIn(min = 260.dp)) {
                    Text("Exportando a PDF", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(progress = { if (total > 0) hechas / total.toFloat() else 0f }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("Página ${minOf(hechas + 1, total)} de $total", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    imagenARecortar?.let { imagen ->
        DialogoRecorte(app, imagen, { nuevoRecorte ->
            lienzo.recortarImagenSeleccionada(nuevoRecorte)
            imagenARecortar = null
        }) { imagenARecortar = null }
    }
    if (insertandoTabla) {
        val cfg = preferencias.config(Utensilio.FIGURA)
        DialogoTabla(cfg.color, cfg.grosor, { tabla ->
            lienzo.insertarTabla(tabla)
            insertandoTabla = false
        }) { insertandoTabla = false }
    }
    if (cambiandoTamano) {
        documentoActual?.let { d ->
            DialogoTamano(d.ancho, d.alto, { a, h ->
                lienzo.cambiarTamano(a, h)
                cambiandoTamano = false
            }) { cambiandoTamano = false }
        }
    }
    if (renombrando) {
        DialogoTexto("Renombrar nota", nota.titulo, "Guardar", {
            app.repositorio.renombrarNota(notaId, it)
            renombrando = false
        }) { renombrando = false }
    }
    editandoColor?.let { indice ->
        DialogoColor(preferencias.paleta[indice], { nuevo ->
            app.ajustes.cambiar { p -> p.copy(paleta = p.paleta.toMutableList().also { it[indice] = nuevo }) }
            elegirColor(nuevo)
            editandoColor = null
        }) { editandoColor = null }
    }
    if (anadiendoColor) {
        DialogoColor(config.color, { nuevo ->
            app.ajustes.cambiar { it.copy(paleta = it.paleta + nuevo) }
            elegirColor(nuevo)
            anadiendoColor = false
        }) { anadiendoColor = false }
    }
}

private fun cambiarConfigDe(u: Utensilio, app: Aplicacion, cambio: (ConfigUtensilio) -> ConfigUtensilio) =
    app.ajustes.cambiar { it.copy(utensilios = it.utensilios + (u to cambio(it.config(u)))) }

/** Paleta dentro del desplegable del utensilio, para cuando la barra es tan estrecha que no caben los colores */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.ColoresEnMenu(u: Utensilio, actual: Int, paleta: List<Int>, app: Aplicacion) {
    Text("Color", style = MaterialTheme.typography.labelLarge)
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        paleta.forEach { c -> Muestra(c, c == actual, 30.dp, alPulsar = { cambiarConfigDe(u, app) { it.copy(color = c) } }) }
    }
    HorizontalDivider()
}

/** Botón de utensilio: un toque normal solo lo selecciona; mantener pulsado abre además su desplegable de opciones */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BotonUtensilio(
    u: Utensilio, icono: ImageVector, descripcion: String, actual: Utensilio, app: Aplicacion,
    opciones: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val elegido = u == actual
    var verMenu by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .padding(horizontal = 2.dp)
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (elegido) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                // Sin indicación de pulsado/hover: con el lápiz esa capa se quedaba puesta sobre el botón
                // anterior y parecía que seguía elegido; ya se marca el elegido con el fondo
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { app.ajustes.cambiar { it.copy(utensilio = u) } },
                    onLongClick = if (opciones != null) {
                        {
                            app.ajustes.cambiar { it.copy(utensilio = u) }
                            verMenu = true
                        }
                    } else null,
                ),
            contentAlignment = Alignment.Center,
        ) {
            val color = app.ajustes.actual.utensilios[u]?.color
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icono, descripcion, tint = if (elegido) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                if (color != null) {
                    Spacer(Modifier.height(2.dp))
                    Box(Modifier.width(16.dp).height(3.dp).clip(CircleShape).background(Color(color)))
                }
            }
        }
        if (opciones != null) {
            DropdownMenu(expanded = verMenu, onDismissRequest = { verMenu = false }) {
                Column(Modifier.width(260.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = opciones)
            }
        }
    }
}

/** Fila del menú de figuras para los ejes: tocar los elige; mantener pulsado abre además sus opciones
 * (qué semiejes se dibujan y si llevan flechas) */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemEjes(
    nombre: String,
    icono: ImageVector,
    elegido: Boolean,
    opciones: OpcionesEjes,
    es3D: Boolean,
    alElegir: () -> Unit,
    alCambiar: (OpcionesEjes) -> Unit,
) {
    var verOpciones by remember { mutableStateOf(false) }
    val modos = if (es3D) listOf(ModoEjes.COMPLETOS to "Con semiejes negativos", ModoEjes.POSITIVOS to "Solo semiejes positivos")
    else listOf(
        ModoEjes.COMPLETOS to "Ejes completos",
        ModoEjes.POSITIVOS to "Solo los ejes positivos",
        ModoEjes.SOLO_Y_POSITIVO to "Solo el eje Y positivo",
        ModoEjes.SOLO_X_POSITIVO to "Solo el eje X positivo",
    )
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(onClick = alElegir, onLongClick = { alElegir(); verOpciones = true }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icono, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(nombre, style = MaterialTheme.typography.bodyLarge)
                Text(
                    (modos.find { it.first == opciones.modo } ?: modos.last()).second + if (opciones.flechas) ", con flechas" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (elegido) Icon(Icons.Outlined.Check, null)
        }
        DropdownMenu(expanded = verOpciones, onDismissRequest = { verOpciones = false }) {
            Column(Modifier.width(250.dp).padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text(nombre, style = MaterialTheme.typography.labelLarge)
                modos.forEach { (modo, texto) ->
                    DropdownMenuItem(
                        text = { Text(texto) },
                        trailingIcon = { if (modo == opciones.modo) Icon(Icons.Outlined.Check, null) },
                        onClick = { alCambiar(opciones.copy(modo = modo)) },
                        contentPadding = PaddingValues(horizontal = 0.dp),
                    )
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Flechas en los ejes", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(opciones.flechas, { alCambiar(opciones.copy(flechas = it)) })
                }
            }
        }
    }
}

/** Deslizador con el número al lado, para poder teclear el valor exacto */
@Composable
private fun SliderConNumero(etiqueta: String, valor: Float, rango: ClosedFloatingPointRange<Float>, alCambiar: (Float) -> Unit) {
    var texto by remember(valor) { mutableStateOf("%.1f".format(valor)) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(etiqueta, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedTextField(
                value = texto,
                onValueChange = { nuevo ->
                    texto = nuevo
                    nuevo.replace(',', '.').toFloatOrNull()?.let { if (it in rango) alCambiar(it) }
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.width(64.dp),
            )
        }
        Slider(valor, alCambiar, valueRange = rango)
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableSimple(alPulsar: () -> Unit) = this.combinedClickable(onClick = alPulsar)

@Composable
private fun ControlTamanoTexto(tamano: Float, alCambiar: (Float) -> Unit) {
    var ver by remember { mutableStateOf(false) }
    var provisional by remember(tamano) { mutableStateOf(tamano) }
    VerticalDivider(Modifier.height(28.dp).padding(horizontal = 2.dp))
    TextButton(onClick = { alCambiar(tamano / 1.15f) }, modifier = Modifier.size(44.dp), contentPadding = PaddingValues(0.dp)) {
        Text("A−", style = MaterialTheme.typography.labelLarge)
    }
    Box {
        TextButton(onClick = { ver = true }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("${tamano.roundToInt()}") }
        DropdownMenu(expanded = ver, onDismissRequest = { ver = false }) {
            Column(Modifier.width(280.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Tamaño de letra: ${provisional.roundToInt()}", style = MaterialTheme.typography.labelLarge)
                Slider(provisional, { provisional = it }, valueRange = 16f..240f, onValueChangeFinished = { alCambiar(provisional) })
            }
        }
    }
    TextButton(onClick = { alCambiar(tamano * 1.15f) }, modifier = Modifier.size(44.dp), contentPadding = PaddingValues(0.dp)) {
        Text("A+", style = MaterialTheme.typography.titleMedium)
    }
    VerticalDivider(Modifier.height(28.dp).padding(horizontal = 2.dp))
}

@Composable
private fun MenuFondo(actual: Fondo, alElegir: (Fondo) -> Unit) {
    var ver by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { ver = true }) { Icon(Icons.Outlined.GridOn, "Fondo") }
        DropdownMenu(expanded = ver, onDismissRequest = { ver = false }) {
            listOf(Fondo.BLANCO to "Liso", Fondo.RAYAS to "Rayas", Fondo.CUADRICULA to "Cuadrícula", Fondo.PUNTOS to "Puntos").forEach { (f, nombre) ->
                DropdownMenuItem(
                    text = { Text(nombre) },
                    onClick = { alElegir(f); ver = false },
                    trailingIcon = { if (f == actual) Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)) },
                )
            }
        }
    }
}

@Composable
private fun MenuMas(
    esPizarra: Boolean,
    hayPortapapeles: Boolean,
    papelOscuro: Boolean,
    alPegar: () -> Unit,
    alIrAlFinal: () -> Unit,
    alAjustar: () -> Unit,
    alBorrarPagina: () -> Unit,
    alCambiarTamano: () -> Unit,
    puedeBorrarPagina: Boolean,
    alAnadirPagina: (Boolean) -> Unit,
    alInsertarPdf: () -> Unit,
    alInsertarTabla: () -> Unit,
    alCambiarPapel: () -> Unit,
    alExportarPdf: () -> Unit,
) {
    var ver by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { ver = true }) { Icon(Icons.Outlined.MoreVert, "Más") }
        DropdownMenu(expanded = ver, onDismissRequest = { ver = false }) {
            DropdownMenuItem(text = { Text("Pegar") }, leadingIcon = { Icon(Icons.Outlined.ContentPaste, null) }, enabled = hayPortapapeles, onClick = { ver = false; alPegar() })
            DropdownMenuItem(text = { Text("Insertar tabla…") }, leadingIcon = { Icon(Icons.Outlined.GridOn, null) }, onClick = { ver = false; alInsertarTabla() })
            DropdownMenuItem(text = { Text("Ir a la última página") }, onClick = { ver = false; alIrAlFinal() })
            if (!esPizarra) DropdownMenuItem(text = { Text("Tamaño de página…") }, onClick = { ver = false; alCambiarTamano() })
            HorizontalDivider()
            DropdownMenuItem(text = { Text(if (esPizarra) "Añadir pizarra antes" else "Añadir página antes") }, onClick = { ver = false; alAnadirPagina(false) })
            DropdownMenuItem(text = { Text(if (esPizarra) "Añadir pizarra después" else "Añadir página después") }, onClick = { ver = false; alAnadirPagina(true) })
            if (!esPizarra) {
                DropdownMenuItem(
                    text = { Text("Insertar PDF (uno o varios) después de esta página…") },
                    leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, null) },
                    onClick = { ver = false; alInsertarPdf() },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text(if (esPizarra) "Centrar en el contenido" else "Ajustar al ancho") }, onClick = { ver = false; alAjustar() })
            DropdownMenuItem(text = { Text(if (papelOscuro) "Papel claro" else "Papel oscuro") }, onClick = { ver = false; alCambiarPapel() })
            DropdownMenuItem(
                text = { Text("Exportar a PDF\u2026") },
                leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, null) },
                onClick = { ver = false; alExportarPdf() },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(if (esPizarra) "Borrar esta pizarra" else "Borrar página actual", color = MaterialTheme.colorScheme.error) },
                enabled = puedeBorrarPagina,
                onClick = { ver = false; alBorrarPagina() },
            )
        }
    }
}

/** Muestra el PNG de LaTeX a un tamaño de letra fijo (dp por "ex"), o el texto si no hay imagen */
@Composable
private fun ImagenLatex(base64: String?, pxPorEx: Float, dpPorEx: Float, alternativa: @Composable () -> Unit) {
    val bitmap = remember(base64) {
        base64?.let { runCatching { Base64.decode(it, Base64.DEFAULT).let { b -> BitmapFactory.decodeByteArray(b, 0, b.size) } }.getOrNull() }
    }
    if (bitmap == null) return alternativa()
    val escala = dpPorEx / pxPorEx
    Image(
        bitmap.asImageBitmap(), null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .widthIn(max = 330.dp)
            .aspectRatio(bitmap.width.toFloat() / bitmap.height)
            .width((bitmap.width * escala).dp),
    )
}

@Composable
private fun TarjetaMatematicas(estado: EstadoMatematicas, modifier: Modifier, alCerrar: () -> Unit) {
    Card(
        modifier = modifier.width(380.dp),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Functions, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    when (estado) {
                        EstadoMatematicas.Resolviendo -> "Resolviendo…"
                        is EstadoMatematicas.Resuelto -> "Resultado"
                        is EstadoMatematicas.Fallo -> "No se pudo resolver"
                        is EstadoMatematicas.Duda -> "Una duda"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = alCerrar, modifier = Modifier.size(32.dp)) { Icon(Icons.Outlined.Close, "Cerrar") }
            }
            when (estado) {
                EstadoMatematicas.Resolviendo -> CircularProgressIndicator(Modifier.size(28.dp).align(Alignment.CenterHorizontally))
                is EstadoMatematicas.Fallo -> Text(estado.mensaje, color = MaterialTheme.colorScheme.error)
                is EstadoMatematicas.Duda -> RespuestaDuda(estado)
                is EstadoMatematicas.Resuelto -> {
                    val r = estado.resultado
                    if (r.leido.isNotBlank()) {
                        Text(
                            "He leído: ${r.leido}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ImagenLatex(r.imagenResultado, r.pxPorEx, 22f) {
                        Text(r.anotacion, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    r.pasos.forEachIndexed { i, paso ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}.  ", style = MaterialTheme.typography.bodyMedium)
                            ImagenLatex(r.imagenesPasos.getOrNull(i), r.pxPorEx, 7f) {
                                Text(r.pasosTexto.getOrNull(i) ?: paso, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RespuestaDuda(duda: EstadoMatematicas.Duda) {
    var otra by remember(duda) { mutableStateOf("") }
    Text(duda.pregunta, style = MaterialTheme.typography.bodyLarge)
    duda.opciones.forEach { opcion ->
        OutlinedButton(onClick = { duda.responder(opcion) }, modifier = Modifier.fillMaxWidth()) { Text(opcion) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(otra, { otra = it }, Modifier.weight(1f), placeholder = { Text("Otra respuesta") }, singleLine = true)
        TextButton(enabled = otra.isNotBlank(), onClick = { duda.responder(otra.trim()) }) { Text("Enviar") }
    }
}

private fun permisosGaleria(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/** La foto añadida más recientemente a la galería (cámara, capturas, descargas…) */
private fun ultimaFotoGaleria(contexto: Context): Uri? {
    val coleccion = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    contexto.contentResolver.query(
        coleccion, arrayOf(MediaStore.Images.Media._ID), null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC",
    )?.use { c -> if (c.moveToFirst()) return ContentUris.withAppendedId(coleccion, c.getLong(0)) }
    return null
}

/** Convierte "1-3, 5" en los índices 0, 1, 2, 4 (ignora lo que no entienda o se salga de rango) */
private fun leerRango(texto: String, total: Int): Set<Int> =
    texto.replace(" ", "").split(',', ';').filter { it.isNotBlank() }.flatMap { parte ->
        val extremos = parte.split('-').map { it.toIntOrNull() }
        val a = extremos.getOrNull(0)
        val b = extremos.getOrNull(1) ?: a
        if (a == null || b == null) emptyList() else (min(a, b)..max(a, b)).map { it - 1 }
    }.filter { it in 0 until total }.toSet()

private fun textoRango(paginas: Set<Int>): String {
    val orden = paginas.sorted()
    val tramos = ArrayList<String>()
    var i = 0
    while (i < orden.size) {
        var j = i
        while (j + 1 < orden.size && orden[j + 1] == orden[j] + 1) j++
        tramos += if (j == i) "${orden[i] + 1}" else "${orden[i] + 1}-${orden[j] + 1}"
        i = j + 1
    }
    return tramos.joinToString(", ")
}

/** Qué páginas exportar: todas, la actual o las que se marquen (tocando sus números o escribiendo "1-3, 5") */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogoExportarPdf(total: Int, actual: Int, alExportar: (List<Int>) -> Unit, alCerrar: () -> Unit) {
    var modo by remember { mutableStateOf(0) }
    var elegidas by remember { mutableStateOf(setOf(actual)) }
    var rango by remember { mutableStateOf(textoRango(setOf(actual))) }
    val resultado = when (modo) {
        0 -> (0 until total).toList()
        1 -> listOf(actual)
        else -> elegidas.sorted()
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Exportar a PDF") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Todas las páginas ($total)", "Solo la página actual (${actual + 1})", "Elegir páginas").forEachIndexed { i, texto ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { modo = i }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(modo == i, { modo = i })
                        Text(texto)
                    }
                }
                if (modo == 2) {
                    OutlinedTextField(
                        rango,
                        { nuevo -> rango = nuevo; elegidas = leerRango(nuevo, total) },
                        label = { Text("Páginas, p. ej. 1-3, 5") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(
                        Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        (0 until total).forEach { i ->
                            FilterChip(
                                selected = i in elegidas,
                                onClick = {
                                    elegidas = if (i in elegidas) elegidas - i else elegidas + i
                                    rango = textoRango(elegidas)
                                },
                                label = { Text("${i + 1}") },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { elegidas = (0 until total).toSet(); rango = textoRango(elegidas) }) { Text("Todas") }
                        TextButton(onClick = { elegidas = emptySet(); rango = "" }) { Text("Ninguna") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = resultado.isNotEmpty(), onClick = { alExportar(resultado) }) {
                Text(if (resultado.size == 1) "Exportar 1 página" else "Exportar ${resultado.size} páginas")
            }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}

private fun nombrePdf(titulo: String) = (titulo.ifBlank { "Nota" }).replace(Regex("[\\\\/:*?\"<>|]"), "_") + ".pdf"

@Composable
private fun IndicadorZoom(
    porcentaje: Int,
    bloqueado: Boolean,
    modifier: Modifier = Modifier,
    onAlternarBloqueo: () -> Unit,
    onRestablecer: () -> Unit,
) {
    Surface(modifier = modifier, shape = RoundedCornerShape(20.dp), tonalElevation = 4.dp, shadowElevation = 8.dp) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onAlternarBloqueo) {
                Icon(
                    if (bloqueado) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    if (bloqueado) "Desbloquear zoom" else "Bloquear zoom",
                    tint = if (bloqueado) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onRestablecer) { Text("$porcentaje%") }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ControlPaginas(
    pagina: Int,
    total: Int,
    onAnterior: () -> Unit,
    onSiguiente: () -> Unit,
    onInsertarDetras: () -> Unit,
    onAbrirGrid: () -> Unit,
) {
    val esUltima = pagina >= total - 1
    IconButton(onClick = onAnterior, enabled = pagina > 0) { Icon(Icons.Outlined.ChevronLeft, "P\u00e1gina anterior") }
    TextButton(onClick = onAbrirGrid, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("${pagina + 1} / $total") }
    // Mantener pulsado mete una página en blanco justo detrás de la actual
    Box(
        Modifier.size(48.dp).clip(CircleShape).combinedClickable(onClick = onSiguiente, onLongClick = onInsertarDetras),
        contentAlignment = Alignment.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.ChevronRight, if (esUltima) "A\u00f1adir p\u00e1gina" else "P\u00e1gina siguiente")
            if (esUltima) {
                Box(
                    Modifier.align(Alignment.TopEnd).size(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Add, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(10.dp))
                }
            }
        }
    }
}

@Composable
private fun DialogoPaginas(
    app: Aplicacion,
    documento: Documento,
    paginaActual: Int,
    oscuro: Boolean,
    alElegir: (Int) -> Unit,
    alReordenar: (Int, Int) -> Unit,
    alBorrar: (Int) -> Unit,
    alCerrar: () -> Unit,
) {
    var borrando by remember { mutableStateOf<Int?>(null) }
    // Página que se arrastra, dónde está el dedo y entre qué páginas caería (posición de inserción 0..n)
    var arrastrada by remember { mutableStateOf<Int?>(null) }
    var tamanoArrastrada by remember { mutableStateOf(IntSize.Zero) }
    var dedo by remember { mutableStateOf(Offset.Zero) }
    var destino by remember { mutableStateOf<Int?>(null) }
    // Miniatura junto a la que se pinta la marca, y si va a su derecha (true) o a su izquierda
    var marca by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    val reordenar by rememberUpdatedState(alReordenar)
    val vibracion = LocalHapticFeedback.current
    val densidad = LocalDensity.current
    // Se abre ya en la página en la que estás, no al principio
    val cuadricula = rememberLazyGridState(initialFirstVisibleItemIndex = paginaActual.coerceIn(0, documento.paginas.lastIndex))

    fun actualizarDestino() {
        val elementos = cuadricula.layoutInfo.visibleItemsInfo
        val item = elementos.firstOrNull {
            dedo.x >= it.offset.x && dedo.x < it.offset.x + it.size.width && dedo.y >= it.offset.y && dedo.y < it.offset.y + it.size.height
        } ?: elementos.minByOrNull {
            (Offset(it.offset.x + it.size.width / 2f, it.offset.y + it.size.height / 2f) - dedo).getDistance()
        } ?: return
        val derecha = dedo.x > item.offset.x + item.size.width / 2f
        marca = item.index to derecha
        destino = item.index + if (derecha) 1 else 0
    }

    fun soltar() {
        val desde = arrastrada
        val hueco = destino
        arrastrada = null
        destino = null
        marca = null
        if (desde == null || hueco == null) return
        // Se inserta en el hueco marcado: si queda detrás de su sitio actual, al quitarla de donde estaba se corre uno
        val hasta = if (hueco > desde) hueco - 1 else hueco
        if (hasta != desde) reordenar(desde, hasta)
    }

    // Al llevar la página al borde de arriba o de abajo, la rejilla se desplaza sola
    LaunchedEffect(arrastrada != null) {
        if (arrastrada == null) return@LaunchedEffect
        val borde = with(densidad) { 90.dp.toPx() }
        while (true) {
            val alto = cuadricula.layoutInfo.viewportSize.height
            val velocidad = when {
                dedo.y < borde -> -(borde - dedo.y) / 5f
                dedo.y > alto - borde -> (dedo.y - (alto - borde)) / 5f
                else -> 0f
            }
            if (velocidad != 0f) {
                cuadricula.scrollBy(velocidad)
                actualizarDestino()
            }
            delay(16)
        }
    }

    Dialog(onDismissRequest = alCerrar, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), tonalElevation = 3.dp) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("P\u00e1ginas", style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (arrastrada != null) "Suelta la p\u00e1gina donde est\u00e1 la marca"
                            else "Mant\u00e9n pulsada una p\u00e1gina y arr\u00e1strala para moverla de sitio",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = alCerrar) { Icon(Icons.Outlined.Close, "Cerrar") }
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        state = cuadricula,
                        columns = GridCells.Adaptive(160.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        // Se escucha en la pasada inicial (antes que la propia rejilla y las miniaturas): una vez
                        // recogida la página, el arrastre se consume para que la rejilla no lo tome como scroll
                        // ni la miniatura como un toque
                        modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                            awaitEachGesture {
                                val abajo = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                val interrumpido = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                    while (true) {
                                        val evento = awaitPointerEvent(PointerEventPass.Initial)
                                        val c = evento.changes.firstOrNull { it.id == abajo.id } ?: return@withTimeoutOrNull true
                                        if (!c.pressed || evento.changes.count { it.pressed } > 1) return@withTimeoutOrNull true
                                        if ((c.position - abajo.position).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull true
                                    }
                                    @Suppress("UNREACHABLE_CODE") true
                                }
                                if (interrumpido != null) return@awaitEachGesture
                                val item = cuadricula.layoutInfo.visibleItemsInfo.firstOrNull {
                                    abajo.position.x >= it.offset.x && abajo.position.x < it.offset.x + it.size.width &&
                                        abajo.position.y >= it.offset.y && abajo.position.y < it.offset.y + it.size.height
                                } ?: return@awaitEachGesture
                                vibracion.performHapticFeedback(HapticFeedbackType.LongPress)
                                arrastrada = item.index
                                tamanoArrastrada = item.size
                                dedo = abajo.position
                                actualizarDestino()
                                while (true) {
                                    val evento = awaitPointerEvent(PointerEventPass.Initial)
                                    val c = evento.changes.firstOrNull { it.id == abajo.id }
                                    if (c == null) break
                                    c.consume()
                                    if (!c.pressed) return@awaitEachGesture soltar()
                                    dedo = c.position
                                    actualizarDestino()
                                }
                                arrastrada = null; destino = null; marca = null
                            }
                        },
                    ) {
                        itemsIndexed(documento.paginas, key = { i, _ -> i }) { i, _ ->
                            MiniaturaPagina(
                                app = app, documento = documento, indice = i, oscuro = oscuro,
                                seleccionada = i == paginaActual,
                                atenuada = i == arrastrada,
                                marcaIzquierda = marca == (i to false),
                                marcaDerecha = marca == (i to true),
                                // Al soltar tras mantener pulsado, el toque no debe abrir la página
                                onClick = { if (arrastrada == null) { alElegir(i); alCerrar() } },
                                onBorrar = { borrando = i }.takeIf { documento.paginas.size > 1 },
                            )
                        }
                    }
                    arrastrada?.let { i ->
                        val ancho = with(densidad) { tamanoArrastrada.width.toDp() }
                        val alto = with(densidad) { tamanoArrastrada.height.toDp() }
                        Box(
                            Modifier
                                .offset { IntOffset((dedo.x - tamanoArrastrada.width / 2f).roundToInt(), (dedo.y - tamanoArrastrada.height / 2f).roundToInt()) }
                                .size(ancho, alto)
                                .graphicsLayer { scaleX = 1.06f; scaleY = 1.06f; alpha = 0.92f; shadowElevation = 16f }
                                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)),
                        ) {
                            MiniaturaPagina(
                                app = app, documento = documento, indice = i, oscuro = oscuro,
                                seleccionada = true, atenuada = false, marcaIzquierda = false, marcaDerecha = false,
                                onClick = {}, onBorrar = null,
                            )
                        }
                    }
                }
            }
        }
    }
    borrando?.let { i ->
        DialogoConfirmar(
            "\u00bfEliminar la p\u00e1gina ${i + 1}?", "No se puede deshacer.", "Eliminar",
            { alBorrar(i); borrando = null },
        ) { borrando = null }
    }
}

@Composable
private fun MiniaturaPagina(
    app: Aplicacion,
    documento: Documento,
    indice: Int,
    oscuro: Boolean,
    seleccionada: Boolean,
    atenuada: Boolean,
    marcaIzquierda: Boolean,
    marcaDerecha: Boolean,
    onClick: () -> Unit,
    onBorrar: (() -> Unit)?,
) {
    val pagina = documento.paginas[indice]
    val imagen by produceState<ImageBitmap?>(null, pagina.huella(), oscuro, indice) {
        value = withContext(Dispatchers.IO) { app.renderizador.miniatura(documento, 240, oscuro, indice).asImageBitmap() }
    }
    Box {
        Column(
            Modifier
                .alpha(if (atenuada) 0.3f else 1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .border(
                    if (seleccionada) 2.dp else 1.dp,
                    if (seleccionada) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(12.dp),
                )
                .padding(6.dp),
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(0.75f), contentAlignment = Alignment.Center) {
                imagen?.let { Image(it, null, Modifier.fillMaxSize()) } ?: CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            Text(
                "${indice + 1}",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        // La marca de dónde caerá la página arrastrada va en el hueco entre miniaturas
        if (marcaIzquierda || marcaDerecha) {
            Box(
                Modifier
                    .align(if (marcaIzquierda) Alignment.CenterStart else Alignment.CenterEnd)
                    .offset(x = if (marcaIzquierda) (-9).dp else 9.dp)
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        if (onBorrar != null) {
            IconButton(
                onClick = onBorrar,
                modifier = Modifier.align(Alignment.TopEnd).size(30.dp)
                    .background(MaterialTheme.colorScheme.surface, CircleShape),
            ) {
                Icon(Icons.Outlined.Delete, "Eliminar p\u00e1gina", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun DialogoRecorte(app: Aplicacion, imagen: Imagen, alConfirmar: (List<Int>) -> Unit, alCerrar: () -> Unit) {
    val adjuntos = app.renderizador.adjuntos
    val original = remember(imagen.archivo) {
        adjuntos.tamanoOriginal(imagen.archivo).let { Size(it.width.toFloat(), it.height.toFloat()) }
    }
    var bitmap by remember(imagen.archivo) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(imagen.archivo) {
        bitmap = withContext(Dispatchers.IO) {
            adjuntos.imagen(imagen.archivo, min(original.width.toInt(), 1400), true)?.asImageBitmap()
        }
    }
    var recorte by remember(imagen.archivo) {
        mutableStateOf(
            imagen.recorte?.takeIf { it.size == 4 }?.let { Rect(it[0].toFloat(), it[1].toFloat(), it[2].toFloat(), it[3].toFloat()) }
                ?: Rect(0f, 0f, original.width, original.height)
        )
    }
    Dialog(onDismissRequest = alCerrar) {
        Surface(shape = RoundedCornerShape(24.dp), tonalElevation = 3.dp) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Recortar imagen", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = alCerrar) { Icon(Icons.Outlined.Close, "Cerrar") }
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.widthIn(max = 420.dp).heightIn(max = 480.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val bmp = bitmap
                    if (bmp == null) CircularProgressIndicator()
                    else EditorRecorte(bmp, original, recorte, { recorte = it }, Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { recorte = Rect(0f, 0f, original.width, original.height) }) { Text("Restablecer") }
                    Spacer(Modifier.width(4.dp))
                    TextButton(onClick = alCerrar) { Text("Cancelar") }
                    Spacer(Modifier.width(4.dp))
                    Button(onClick = {
                        alConfirmar(listOf(recorte.left.roundToInt(), recorte.top.roundToInt(), recorte.right.roundToInt(), recorte.bottom.roundToInt()))
                    }) { Text("Aplicar") }
                }
            }
        }
    }
}

/** Recorte interactivo: arrastra una esquina para cambiar el tamaño, o el centro para desplazarlo */
@Composable
private fun EditorRecorte(
    bitmap: ImageBitmap,
    tamanoOriginal: Size,
    recorte: Rect,
    onCambiar: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val densidad = LocalDensity.current
    // Antes el detector de gestos se reiniciaba con cada cambio del recorte (era su clave), así que el arrastre
    // se cortaba a cada paso; ahora se lee el valor vigente y la esquina se coloca respecto a donde empezó
    val recorteActual by rememberUpdatedState(recorte)
    val cambiar by rememberUpdatedState(onCambiar)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        // Margen alrededor de la imagen para poder agarrar las esquinas aunque estén en el borde
        val margen = with(densidad) { 18.dp.toPx() }
        val disponibleW = with(densidad) { maxWidth.toPx() } - margen * 2
        val disponibleH = with(densidad) { maxHeight.toPx() } - margen * 2
        val escala = min(disponibleW / tamanoOriginal.width, disponibleH / tamanoOriginal.height)
        val anchoDp = with(densidad) { (tamanoOriginal.width * escala).toDp() }
        val altoDp = with(densidad) { (tamanoOriginal.height * escala).toDp() }
        val margenDp = with(densidad) { margen.toDp() }
        val radioAsa = with(densidad) { 32.dp.toPx() }

        Box(
            Modifier
                .size(anchoDp + margenDp * 2, altoDp + margenDp * 2)
                .pointerInput(escala, tamanoOriginal) {
                    awaitEachGesture {
                        val abajo = awaitFirstDown(requireUnconsumed = false)
                        val inicio = recorteActual
                        val pos = abajo.position - Offset(margen, margen)
                        val r = Rect(inicio.left * escala, inicio.top * escala, inicio.right * escala, inicio.bottom * escala)
                        val esquinas = listOf(
                            "ai" to Offset(r.left, r.top), "ad" to Offset(r.right, r.top),
                            "bi" to Offset(r.left, r.bottom), "bd" to Offset(r.right, r.bottom),
                        )
                        val cercana = esquinas.minBy { (pos - it.second).getDistance() }
                        val modo = when {
                            (pos - cercana.second).getDistance() < radioAsa -> cercana.first
                            r.contains(pos) -> "mover"
                            else -> return@awaitEachGesture
                        }
                        abajo.consume()
                        val minimo = 24f
                        val anchoMax = tamanoOriginal.width
                        val altoMax = tamanoOriginal.height
                        while (true) {
                            val evento = awaitPointerEvent()
                            val cambio = evento.changes.firstOrNull { it.id == abajo.id } ?: break
                            if (!cambio.pressed) break
                            cambio.consume()
                            val dx = (cambio.position.x - abajo.position.x) / escala
                            val dy = (cambio.position.y - abajo.position.y) / escala
                            var l = inicio.left; var t = inicio.top; var rr = inicio.right; var b = inicio.bottom
                            when (modo) {
                                "mover" -> {
                                    l = (l + dx).coerceIn(0f, anchoMax - inicio.width)
                                    t = (t + dy).coerceIn(0f, altoMax - inicio.height)
                                    rr = l + inicio.width; b = t + inicio.height
                                }
                                "ai" -> { l = (l + dx).coerceIn(0f, rr - minimo); t = (t + dy).coerceIn(0f, b - minimo) }
                                "ad" -> { rr = (rr + dx).coerceIn(l + minimo, anchoMax); t = (t + dy).coerceIn(0f, b - minimo) }
                                "bi" -> { l = (l + dx).coerceIn(0f, rr - minimo); b = (b + dy).coerceIn(t + minimo, altoMax) }
                                "bd" -> { rr = (rr + dx).coerceIn(l + minimo, anchoMax); b = (b + dy).coerceIn(t + minimo, altoMax) }
                            }
                            cambiar(Rect(l, t, rr, b))
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
        Box(Modifier.size(anchoDp, altoDp)) {
            Image(bitmap, null, Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                val r = Rect(recorte.left * escala, recorte.top * escala, recorte.right * escala, recorte.bottom * escala)
                val oscuro = Color.Black.copy(alpha = 0.55f)
                drawRect(oscuro, topLeft = Offset.Zero, size = Size(size.width, r.top))
                drawRect(oscuro, topLeft = Offset(0f, r.bottom), size = Size(size.width, size.height - r.bottom))
                drawRect(oscuro, topLeft = Offset(0f, r.top), size = Size(r.left, r.height))
                drawRect(oscuro, topLeft = Offset(r.right, r.top), size = Size(size.width - r.right, r.height))
                drawRect(Color.White, topLeft = Offset(r.left, r.top), size = Size(r.width, r.height), style = Stroke(3.dp.toPx()))
                listOf(Offset(r.left, r.top), Offset(r.right, r.top), Offset(r.left, r.bottom), Offset(r.right, r.bottom)).forEach { esquina ->
                    drawCircle(Color.White, radius = 9.dp.toPx(), center = esquina)
                    drawCircle(Color(0xFF4F6BED), radius = 9.dp.toPx(), center = esquina, style = Stroke(2.dp.toPx()))
                }
            }
        }
        }
    }
}
