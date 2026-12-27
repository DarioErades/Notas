package es.darioerades.notas.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.darioerades.notas.Aplicacion
import es.darioerades.notas.BuildConfig
import es.darioerades.notas.datos.AccionDedo
import es.darioerades.notas.datos.FUENTES
import es.darioerades.notas.datos.Fondo
import es.darioerades.notas.datos.PALETA_INICIAL
import es.darioerades.notas.datos.Preferencias
import es.darioerades.notas.datos.Tema
import es.darioerades.notas.nube.EstadoActualizacion
import es.darioerades.notas.nube.EstadoNube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val ACENTOS = listOf(
    0xFF4F6BED, 0xFF6366F1, 0xFF8E4EC6, 0xFFEC4899, 0xFFE5484D, 0xFFF97316, 0xFF2BB673, 0xFF0EA5E9, 0xFF1D1D1F,
).map { it.toInt() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaAjustes(app: Aplicacion, alSalir: () -> Unit) {
    val p by app.ajustes.preferencias.collectAsStateWithLifecycle()
    val modeloListo by app.reconocedor.listo.collectAsStateWithLifecycle()
    val alcance = rememberCoroutineScope()
    var resultadoPrueba by remember { mutableStateOf<String?>(null) }
    var preparandoModelo by remember { mutableStateOf(false) }
    fun cambiar(cambio: (Preferencias) -> Preferencias) = app.ajustes.cambiar(cambio)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        TopAppBar(
            title = { Text("Ajustes") },
            navigationIcon = { IconButton(onClick = alSalir) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
        )
        LazyColumn(
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                val estadoActualizacion by app.actualizador.estado.collectAsStateWithLifecycle()
                val contexto = LocalContext.current
                Seccion("Actualizaciones") {
                    Text("Versión instalada: ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            enabled = app.actualizador.configurado &&
                                estadoActualizacion !is EstadoActualizacion.Comprobando &&
                                estadoActualizacion !is EstadoActualizacion.Descargando,
                            onClick = { alcance.launch { withContext(Dispatchers.IO) { app.actualizador.comprobar() } } },
                        ) { Text("Buscar actualización") }
                        if (!app.actualizador.configurado) {
                            Text("Configura el servidor en «Nube» primero.", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    when (val e = estadoActualizacion) {
                        is EstadoActualizacion.Comprobando -> Text("Comprobando…")
                        is EstadoActualizacion.AlDia -> Text("Ya tienes la última versión (${e.version}).", color = MaterialTheme.colorScheme.primary)
                        is EstadoActualizacion.Disponible -> {
                            Text("Hay una nueva versión: ${e.info.versionName}", style = MaterialTheme.typography.bodyLarge)
                            if (e.info.notas.isNotBlank()) Text(e.info.notas, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(onClick = { alcance.launch { withContext(Dispatchers.IO) { app.actualizador.descargarEInstalar(contexto) } } }) {
                                Text("Descargar e instalar")
                            }
                        }
                        is EstadoActualizacion.Descargando -> {
                            Text("Descargando…")
                            if (e.total > 0) LinearProgressIndicator(progress = { e.hecho.toFloat() / e.total }, modifier = Modifier.fillMaxWidth())
                            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        is EstadoActualizacion.ListaParaInstalar -> Text("Sigue los pasos del instalador del sistema para terminar de actualizar.")
                        is EstadoActualizacion.Error -> Text("Error: ${e.mensaje}", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            item {
                Seccion("Apariencia") {
                    Etiqueta("Tema")
                    Segmentos(listOf(Tema.SISTEMA to "Sistema", Tema.CLARO to "Claro", Tema.OSCURO to "Oscuro"), p.tema) { t -> cambiar { it.copy(tema = t) } }
                    Etiqueta("Color de acento")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ACENTOS.forEach { c -> Muestra(c, c == p.acento, 38.dp, alPulsar = { cambiar { it.copy(acento = c) } }) }
                    }
                    Interruptor("Papel oscuro", "Las páginas se muestran oscuras y la tinta negra se aclara", p.papelOscuro) { v -> cambiar { it.copy(papelOscuro = v) } }
                    Etiqueta("Fondo para notas nuevas")
                    Segmentos(
                        listOf(Fondo.BLANCO to "Liso", Fondo.RAYAS to "Rayas", Fondo.CUADRICULA to "Cuadrícula", Fondo.PUNTOS to "Puntos"),
                        p.fondoPorDefecto,
                    ) { f -> cambiar { it.copy(fondoPorDefecto = f) } }
                    OutlinedButton(onClick = { cambiar { it.copy(paleta = PALETA_INICIAL) } }) { Text("Restablecer paleta de colores") }
                }
            }
            item {
                Seccion("Escritura a texto") {
                    Etiqueta("Letra manuscrita para el texto convertido y los resultados")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FUENTES.forEach { (clave, nombre) ->
                            val elegida = clave == p.fuente
                            Column(
                                Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(if (elegida) 2.dp else 1.dp, if (elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                                    .clickable { cambiar { it.copy(fuente = clave) } }
                                    .padding(horizontal = 18.dp, vertical = 12.dp),
                            ) {
                                Text("Hola, x² + 3 = 7", fontFamily = familiaManuscrita(clave), style = MaterialTheme.typography.headlineSmall)
                                Text(nombre, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Etiqueta("Tamaño de los resultados matemáticos: ${(p.tamanoMatematicas * 100).toInt()} %")
                    Slider(
                        p.tamanoMatematicas, { v -> cambiar { it.copy(tamanoMatematicas = (v * 20).roundToInt() / 20f) } },
                        valueRange = 0.5f..2.5f,
                    )
                    Etiqueta("IA que reconoce y resuelve las matemáticas")
                    Segmentos(listOf("gemini" to "Gemini", "groq" to "Groq"), p.motorIA) { m -> cambiar { it.copy(motorIA = m) } }
                    Etiqueta("Resultados numéricos")
                    Segmentos(listOf("decimal" to "Decimal (3 cifras)", "exacto" to "Fracción exacta"), p.formatoResultado) { f ->
                        cambiar { it.copy(formatoResultado = f) }
                    }
                    Interruptor(
                        "Preguntar si la IA duda",
                        "Si no está segura de cómo leer un símbolo, te pregunta antes de resolver",
                        p.preguntarDudas,
                    ) { v -> cambiar { it.copy(preguntarDudas = v) } }
                    Etiqueta("Constantes: si aparecen en una fórmula, la IA usa su valor")
                    ListaConstantes(p.constantes) { lista -> cambiar { it.copy(constantes = lista) } }
                    Etiqueta("Idioma de reconocimiento")
                    Segmentos(listOf("es-ES" to "Español", "en-US" to "Inglés", "ca-ES" to "Catalán"), p.idiomaEscritura) { i ->
                        cambiar { it.copy(idiomaEscritura = i) }
                        app.reconocedor.prepararEnSegundoPlano()
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (modeloListo) "Modelo de escritura descargado" else "Modelo de escritura no disponible todavía",
                            color = if (modeloListo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (!modeloListo) {
                            OutlinedButton(enabled = !preparandoModelo, onClick = {
                                preparandoModelo = true
                                alcance.launch { app.reconocedor.preparar(); preparandoModelo = false }
                            }) { Text(if (preparandoModelo) "Descargando…" else "Descargar") }
                        }
                    }
                    Interruptor(
                        "Transcribir al sincronizar",
                        "Envía también el texto reconocido de cada página a la nube (útil para buscar y para que Claude lo lea)",
                        p.reconocerAlSincronizar,
                    ) { v -> cambiar { it.copy(reconocerAlSincronizar = v) } }
                }
            }
            item {
                Seccion("Un dedo") {
                    Etiqueta("Al arrastrar un solo dedo sobre la nota")
                    Segmentos(
                        listOf(AccionDedo.BORRAR to "Borra", AccionDedo.SELECCIONAR to "Selecciona", AccionDedo.NADA to "Nada"),
                        p.accionDedo,
                    ) { a -> cambiar { it.copy(accionDedo = a) } }
                    Text(
                        when (p.accionDedo) {
                            AccionDedo.BORRAR -> "Borra por donde pasa, como la goma."
                            AccionDedo.SELECCIONAR -> "Funciona como el lazo: rodea para seleccionar o toca un elemento para elegirlo."
                            AccionDedo.NADA -> "Un dedo no hace nada (salvo mover lo que ya esté seleccionado); dos dedos siguen desplazando."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (p.accionDedo == AccionDedo.BORRAR) {
                        Interruptor("Borrar solo lo que tocas", "Si lo desactivas, se borra el trazo entero", p.borradoParcial) { v -> cambiar { it.copy(borradoParcial = v) } }
                        Etiqueta("Tamaño: ${p.radioBorrador.toInt()} dp")
                        Slider(p.radioBorrador, { v -> cambiar { it.copy(radioBorrador = v) } }, valueRange = 8f..60f)
                    }
                }
            }
            item {
                Seccion("Imágenes") {
                    Interruptor(
                        "Mantener pulsado inserta la última foto",
                        "Mantener pulsado el botón de imagen mete directamente la foto más reciente de la galería, sin abrir el selector. " +
                            "La primera vez pide permiso para leer las fotos.",
                        p.ultimaFotoAlMantener,
                    ) { v -> cambiar { it.copy(ultimaFotoAlMantener = v) } }
                }
            }
            item {
                Seccion("Nube") {
                    Interruptor("Usar la nube", "Desactivada, la app funciona 100 % en local: no sube ni consulta nada del servidor", p.nubeActiva) { v ->
                        cambiar { it.copy(nubeActiva = v) }
                        app.sincronizador.alCambiarNube()
                    }
                    if (!p.nubeActiva) return@Seccion
                    OutlinedTextField(
                        p.servidor, { v -> cambiar { it.copy(servidor = v.trim()) } },
                        label = { Text("Servidor") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    OutlinedTextField(
                        p.token, { v -> cambiar { it.copy(token = v.trim()) } },
                        label = { Text("Token") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    Etiqueta("Subir mis notas a la nube (al salir de una nota, al abrir una y al cerrar la app se sube siempre)")
                    Segmentos(
                        listOf(0 to "Al momento", 1 to "Cada minuto", 5 to "Cada 5 min", 15 to "Cada 15 min", -1 to "Solo con el botón"),
                        p.intervaloSubidaMin,
                    ) { m ->
                        cambiar { it.copy(intervaloSubidaMin = m) }
                        app.sincronizador.reprogramarSubida()
                    }
                    Etiqueta("Comprobar cambios automáticamente (borrados, lo que añade Claude…)")
                    Segmentos(
                        listOf(0 to "Solo al abrir", 1 to "Cada minuto", 5 to "Cada 5 min", 15 to "Cada 15 min"),
                        p.intervaloSincronizacionMin,
                    ) { m ->
                        cambiar { it.copy(intervaloSincronizacionMin = m) }
                        app.sincronizador.reprogramarPeriodico()
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            resultadoPrueba = "Probando…"
                            alcance.launch {
                                resultadoPrueba = withContext(Dispatchers.IO) {
                                    runCatching { app.sincronizador.cliente.estado() }
                                        .fold({ "Conectado: $it" }, { "Error: ${it.message}" })
                                }
                            }
                        }) { Text("Probar conexión") }
                        OutlinedButton(onClick = { app.sincronizador.subirTodo(); resultadoPrueba = "Subiendo todas las notas…" }) { Text("Volver a subir todo") }
                    }
                    resultadoPrueba?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            item {
                val progresoNube by app.importadorNube.progreso.collectAsStateWithLifecycle()
                val vista = LocalView.current
                DisposableEffect(progresoNube?.terminado) {
                    vista.keepScreenOn = progresoNube?.terminado == false
                    onDispose { vista.keepScreenOn = false }
                }
                Seccion("Descargar notas de la nube") {
                    Text(
                        "Para una tablet nueva (o a la que le falten notas): trae aquí las que ya están en el servidor, dentro de una " +
                            "carpeta «Descargadas de la nube». Como el servidor solo guarda las páginas ya dibujadas, cada una entra como una " +
                            "imagen de fondo: se puede seguir escribiendo encima, pero lo que ya estaba dibujado deja de poder borrarse trazo a " +
                            "trazo. Las que ya se hayan descargado antes se saltan.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(enabled = !app.importadorNube.importando && app.sincronizador.cliente.configurado, onClick = { app.importadorNube.importar() }) {
                        Text("Descargar de la nube")
                    }
                    if (!app.sincronizador.cliente.configurado) {
                        Text("Activa la nube y configura el servidor arriba primero.", color = MaterialTheme.colorScheme.error)
                    }
                    progresoNube?.let { p ->
                        if (!p.terminado) {
                            if (p.total > 0) LinearProgressIndicator(progress = { p.hecho.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
                            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Text(
                            p.error?.let { "Error: $it" } ?: p.fase,
                            color = if (p.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            item {
                val progreso by app.importador.progreso.collectAsStateWithLifecycle()
                val usuario by app.usuario.collectAsStateWithLifecycle()
                var subirImportadas by remember { mutableStateOf(false) }
                val elegirArchivo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    uri?.let { app.importador.importar(it, subirImportadas) }
                }
                val vista = LocalView.current
                DisposableEffect(progreso?.terminado) {
                    vista.keepScreenOn = progreso?.terminado == false
                    onDispose { vista.keepScreenOn = false }
                }
                Seccion("Importar desde Squid") {
                    Text(
                        "Elige un archivo .bak de Squid. Se importan carpetas, notas, trazos, PDFs e imágenes dentro de una carpeta «Squid» " +
                            "de ${usuario?.nombre ?: "este usuario"}. Si repites la importación, las notas que ya estaban se saltan. " +
                            "Con copias grandes tarda varios minutos: deja la app abierta.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Interruptor(
                        "Subir las notas importadas a la nube",
                        "Con muchas páginas puede tardar horas y ocupar gigas. Si lo dejas desactivado, cada nota se sube cuando la edites.",
                        subirImportadas,
                    ) { subirImportadas = it }
                    Button(enabled = !app.importador.importando, onClick = { elegirArchivo.launch(arrayOf("*/*")) }) {
                        Text("Elegir copia .bak")
                    }
                    progreso?.let { p ->
                        if (!p.terminado) {
                            if (p.total > 0) LinearProgressIndicator(progress = { p.hecho.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
                            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        val detalle = when {
                            p.error != null -> "Error: ${p.error}"
                            p.terminado -> p.fase
                            p.fase == "Leyendo la copia" && p.total > 0 -> "${p.fase}: ${p.hecho / 1_000_000} de ${p.total / 1_000_000} MB"
                            p.total > 0 -> "${p.fase}: ${p.hecho} de ${p.total}"
                            else -> p.fase
                        }
                        Text(detalle, color = if (p.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    }
                    val estadoNube by app.sincronizador.estado.collectAsStateWithLifecycle()
                    val (hechas, total) = app.sincronizador.progreso.collectAsStateWithLifecycle().value
                    // La importación en sí (arriba) puede terminar antes de que se acabe de subir todo a la nube
                    if (estadoNube == EstadoNube.Subiendo && total > 0) {
                        HorizontalDivider()
                        val fraccion = hechas.toFloat() / total
                        Text("Subiendo a la nube: $hechas de $total notas (${(fraccion * 100).toInt()} %)")
                        LinearProgressIndicator(progress = { fraccion }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            item {
                Seccion("Gestos") {
                    listOf(
                        "Lápiz" to "Escribe, dibuja figuras y selecciona con el lazo (libre o rectangular). Arrastra la selección para moverla o su esquina para escalarla.",
                        "Un dedo (arrastrar)" to when (p.accionDedo) {
                            AccionDedo.BORRAR -> "Borra. Mientras el lápiz está cerca de la pantalla se ignora la palma."
                            AccionDedo.SELECCIONAR -> "Selecciona como el lazo. Mientras el lápiz está cerca de la pantalla se ignora la palma."
                            AccionDedo.NADA -> "Nada (se cambia arriba, en «Un dedo»)."
                        },
                        "Un dedo (toque)" to if (p.accionDedo == AccionDedo.SELECCIONAR) "Selecciona el trazo, texto o imagen tocado." else "Mueve lo que haya seleccionado.",
                        "Dos dedos" to "Desplazan y hacen zoom a la vez.",
                        "Botón del lápiz + tocar" to "Selecciona la línea de esa fórmula (la acción se elige luego en la barra: resolver, pasar a limpio…).",
                        "Botón del lápiz + rodear" to "Selecciona lo que rodees, en cuadrado o libre según el modo activo.",
                        "Goma del lápiz" to "Si tu lápiz tiene goma trasera, borra directamente.",
                    ).forEachIndexed { i, (titulo, texto) ->
                        if (i > 0) HorizontalDivider()
                        Row(Modifier.padding(vertical = 6.dp)) {
                            Text(titulo, style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(200.dp))
                            Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Seccion(titulo: String, contenido: @Composable () -> Unit) {
    ElevatedCard(Modifier.widthIn(max = 820.dp).fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleLarge)
            contenido()
        }
    }
}

@Composable
private fun Etiqueta(texto: String) =
    Text(texto, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Interruptor(titulo: String, descripcion: String, valor: Boolean, alCambiar: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.bodyLarge)
            Text(descripcion, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Switch(valor, alCambiar)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Segmentos(opciones: List<Pair<T, String>>, actual: T, alElegir: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow {
        opciones.forEachIndexed { i, (valor, nombre) ->
            SegmentedButton(
                selected = valor == actual,
                onClick = { alElegir(valor) },
                shape = SegmentedButtonDefaults.itemShape(i, opciones.size),
            ) { Text(nombre) }
        }
    }
}

