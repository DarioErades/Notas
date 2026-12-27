package es.darioerades.notas.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.text.input.KeyboardType
import es.darioerades.notas.datos.Documento
import es.darioerades.notas.datos.Fondo
import es.darioerades.notas.datos.Preferencias
import es.darioerades.notas.datos.TAMANOS_PAGINA
import es.darioerades.notas.datos.TipoDocumento
import es.darioerades.notas.datos.UNIDADES_POR_MM
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.darioerades.notas.datos.Biblioteca
import es.darioerades.notas.datos.COLORES_CARPETA

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Muestra(
    color: Int,
    seleccionada: Boolean,
    tamano: Dp = 30.dp,
    alPulsar: () -> Unit,
    alMantener: (() -> Unit)? = null,
) {
    val c = Color(color)
    Box(
        Modifier
            .size(tamano)
            .clip(CircleShape)
            .combinedClickable(onClick = alPulsar, onLongClick = alMantener)
            .border(if (seleccionada) 3.dp else 1.dp, if (seleccionada) MaterialTheme.colorScheme.primary else Color(0x33000000), CircleShape)
            .padding(if (seleccionada) 5.dp else 2.dp)
            .background(c, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (seleccionada && tamano >= 28.dp) {
            Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), tint = if (c.luminance() > 0.5f) Color.Black else Color.White)
        }
    }
}

@Composable
fun DialogoTexto(titulo: String, inicial: String, confirmar: String, alConfirmar: (String) -> Unit, alCerrar: () -> Unit) {
    var valor by remember { mutableStateOf(TextFieldValue(inicial, TextRange(0, inicial.length))) }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(titulo) },
        text = {
            OutlinedTextField(valor, { valor = it }, singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(foco))
        },
        confirmButton = {
            TextButton(onClick = { if (valor.text.isNotBlank()) alConfirmar(valor.text.trim()) }) { Text(confirmar) }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}

@Composable
fun DialogoConfirmar(titulo: String, texto: String, confirmar: String, alConfirmar: () -> Unit, alCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(titulo) },
        text = { Text(texto) },
        confirmButton = { TextButton(onClick = alConfirmar) { Text(confirmar, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}

private val PRESETS = listOf(
    0xFF1D1D1F, 0xFF5B5B60, 0xFFA1A1A6, 0xFFFFFFFF, 0xFF6B4F3A, 0xFFB45309,
    0xFFE5484D, 0xFFF97316, 0xFFF5A524, 0xFFFFE066, 0xFF84CC16, 0xFF2BB673,
    0xFF14B8A6, 0xFF0EA5E9, 0xFF4F6BED, 0xFF6366F1, 0xFF8E4EC6, 0xFFEC4899,
    // Saturación y brillo al máximo: para cuando los de arriba (tonos "Tailwind", más apagados) se
    // quedan cortos, sobre todo para subrayar con el resaltador
    0xFFFFF200, 0xFFFF6D00, 0xFFFF0090, 0xFFE500FF, 0xFF00E5FF, 0xFF00FF66,
).map { it.toInt() }

@Composable
fun DialogoColor(inicial: Int, alElegir: (Int) -> Unit, alCerrar: () -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(inicial, it) } }
    var tono by remember { mutableFloatStateOf(hsv[0]) }
    var saturacion by remember { mutableFloatStateOf(hsv[1]) }
    var brillo by remember { mutableFloatStateOf(hsv[2]) }
    val color = android.graphics.Color.HSVToColor(floatArrayOf(tono, saturacion, brillo))
    fun fijar(c: Int) {
        android.graphics.Color.colorToHSV(c, hsv)
        tono = hsv[0]; saturacion = hsv[1]; brillo = hsv[2]
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Elegir color") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PRESETS.chunked(6).forEach { fila ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        fila.forEach { Muestra(it, it == color, 34.dp, alPulsar = { fijar(it) }) }
                    }
                }
                Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp)).background(Color(color)))
                DeslizadorColor("Tono", tono, 0f..360f, Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) })) { tono = it }
                DeslizadorColor(
                    "Saturación", saturacion, 0f..1f,
                    Brush.horizontalGradient(listOf(Color.hsv(tono, 0f, brillo), Color.hsv(tono, 1f, brillo))),
                ) { saturacion = it }
                DeslizadorColor(
                    "Brillo", brillo, 0f..1f,
                    Brush.horizontalGradient(listOf(Color.Black, Color.hsv(tono, saturacion, 1f))),
                ) { brillo = it }
            }
        },
        confirmButton = { TextButton(onClick = { alElegir(color) }) { Text("Usar") } },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}

@Composable
private fun DeslizadorColor(etiqueta: String, valor: Float, rango: ClosedFloatingPointRange<Float>, degradado: Brush, alCambiar: (Float) -> Unit) {
    Column {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium)
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(10.dp).clip(CircleShape).background(degradado))
            Slider(valor, alCambiar, valueRange = rango)
        }
    }
}

@Composable
fun DialogoColorRapido(titulo: String, actual: Int, alElegir: (Int) -> Unit, alCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(titulo) },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                COLORES_CARPETA.forEach { Muestra(it, it == actual, 36.dp, alPulsar = { alElegir(it) }) }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}

@Composable
fun DialogoMover(biblioteca: Biblioteca, excluir: Set<String>, alElegir: (String?) -> Unit, alCerrar: () -> Unit) {
    val filas = remember(biblioteca) { aplanarArbol(biblioteca, null, 0, expandidas = null) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Mover a…") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item {
                    FilaDestino(0, "Inicio", null, habilitada = true) { alElegir(null) }
                }
                items(filas, key = { it.carpeta.id }) { fila ->
                    FilaDestino(fila.nivel + 1, fila.carpeta.nombre, fila.carpeta.color, fila.carpeta.id !in excluir) { alElegir(fila.carpeta.id) }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}

@Composable
private fun FilaDestino(nivel: Int, nombre: String, color: Int?, habilitada: Boolean, alPulsar: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = habilitada, onClick = alPulsar)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width((nivel * 18).dp))
        Icon(
            if (color == null) Icons.Outlined.Home else Icons.Filled.Folder, null,
            tint = if (color == null) MaterialTheme.colorScheme.onSurfaceVariant else Color(color).copy(alpha = if (habilitada) 1f else 0.35f),
        )
        Spacer(Modifier.width(10.dp))
        Text(nombre, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (habilitada) 1f else 0.4f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SelectorTamano(ancho: Float, alto: Float, alCambiar: (Float, Float) -> Unit) {
    val preset = TAMANOS_PAGINA.find { it.ancho == ancho && it.alto == alto }
    var personalizado by remember { mutableStateOf(preset == null) }
    var textoAncho by remember { mutableStateOf((ancho / UNIDADES_POR_MM).roundToInt().toString()) }
    var textoAlto by remember { mutableStateOf((alto / UNIDADES_POR_MM).roundToInt().toString()) }
    fun aplicarPersonalizado() {
        val a = textoAncho.toFloatOrNull()?.coerceIn(50f, 1000f) ?: return
        val h = textoAlto.toFloatOrNull()?.coerceIn(50f, 1000f) ?: return
        alCambiar(a * UNIDADES_POR_MM, h * UNIDADES_POR_MM)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TAMANOS_PAGINA.forEach { t ->
                FilterChip(
                    selected = !personalizado && t == preset,
                    onClick = {
                        personalizado = false
                        textoAncho = (t.ancho / UNIDADES_POR_MM).roundToInt().toString()
                        textoAlto = (t.alto / UNIDADES_POR_MM).roundToInt().toString()
                        alCambiar(t.ancho, t.alto)
                    },
                    label = { Text(t.nombre) },
                )
            }
            FilterChip(selected = personalizado, onClick = { personalizado = true }, label = { Text("Personalizado") })
        }
        if (personalizado) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    textoAncho, { textoAncho = it; aplicarPersonalizado() },
                    label = { Text("Ancho (mm)") }, singleLine = true, modifier = Modifier.width(130.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Text("×")
                OutlinedTextField(
                    textoAlto, { textoAlto = it; aplicarPersonalizado() },
                    label = { Text("Alto (mm)") }, singleLine = true, modifier = Modifier.width(130.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        }
    }
}

@Composable
fun DialogoTamano(ancho: Float, alto: Float, alElegir: (Float, Float) -> Unit, alCerrar: () -> Unit) {
    var a by remember { mutableFloatStateOf(ancho) }
    var h by remember { mutableFloatStateOf(alto) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Tamaño de página") },
        text = { SelectorTamano(a, h) { na, nh -> a = na; h = nh } },
        confirmButton = { TextButton(onClick = { alElegir(a, h) }) { Text("Aplicar") } },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DialogoNuevaNota(preferencias: Preferencias, alCrear: (String, Documento) -> Unit, alCerrar: () -> Unit) {
    val tituloInicial = remember { "Nota " + SimpleDateFormat("d MMM, HH:mm", Locale("es", "ES")).format(Date()) }
    var titulo by remember { mutableStateOf(tituloInicial) }
    var tipo by remember { mutableStateOf(preferencias.tipoPorDefecto) }
    var ancho by remember { mutableFloatStateOf(preferencias.anchoPagina) }
    var alto by remember { mutableFloatStateOf(preferencias.altoPagina) }
    var fondo by remember { mutableStateOf(preferencias.fondoPorDefecto) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Nueva nota") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(titulo, { titulo = it }, label = { Text("Título") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(TipoDocumento.BLOC to "Bloc de páginas", TipoDocumento.PIZARRA to "Pizarra infinita").forEachIndexed { i, (t, nombre) ->
                        SegmentedButton(selected = tipo == t, onClick = { tipo = t }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(nombre) }
                    }
                }
                if (tipo == TipoDocumento.BLOC) {
                    Text("Tamaño de página", style = MaterialTheme.typography.labelLarge)
                    SelectorTamano(ancho, alto) { a, h -> ancho = a; alto = h }
                }
                Text("Fondo", style = MaterialTheme.typography.labelLarge)
                val fondos = listOf(Fondo.BLANCO to "Liso", Fondo.RAYAS to "Rayas", Fondo.CUADRICULA to "Cuadrícula", Fondo.PUNTOS to "Puntos")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    fondos.forEachIndexed { i, (f, nombre) ->
                        SegmentedButton(selected = fondo == f, onClick = { fondo = f }, shape = SegmentedButtonDefaults.itemShape(i, fondos.size)) { Text(nombre) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                alCrear(titulo.ifBlank { tituloInicial }.trim(), Documento(fondo = fondo, tipo = tipo, ancho = ancho, alto = alto))
            }) { Text("Crear") }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}


@Composable
fun DialogoTabla(anchoPagina: Float?, alInsertar: (Int, Int, Float, Float) -> Unit, alCerrar: () -> Unit) {
    var filas by remember { mutableStateOf("3") }
    var columnas by remember { mutableStateOf("4") }
    var ancho by remember { mutableStateOf("120") }
    var alto by remember { mutableStateOf("60") }
    val f = filas.toIntOrNull()?.takeIf { it in 1..100 }
    val c = columnas.toIntOrNull()?.takeIf { it in 1..100 }
    val a = ancho.replace(',', '.').toFloatOrNull()?.takeIf { it in 10f..2000f }
    val h = alto.replace(',', '.').toFloatOrNull()?.takeIf { it in 10f..2000f }
    val valida = f != null && c != null && a != null && h != null
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Insertar tabla") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val teclado = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(filas, { filas = it.filter(Char::isDigit) }, label = { Text("Filas") }, singleLine = true, isError = f == null,
                        keyboardOptions = teclado, modifier = Modifier.weight(1f))
                    OutlinedTextField(columnas, { columnas = it.filter(Char::isDigit) }, label = { Text("Columnas") }, singleLine = true, isError = c == null,
                        keyboardOptions = teclado, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(ancho, { ancho = it }, label = { Text("Ancho de celda") }, singleLine = true, isError = a == null,
                        keyboardOptions = teclado, modifier = Modifier.weight(1f))
                    OutlinedTextField(alto, { alto = it }, label = { Text("Alto de celda") }, singleLine = true, isError = h == null,
                        keyboardOptions = teclado, modifier = Modifier.weight(1f))
                }
                if (valida) {
                    val total = c!! * a!!
                    Text("Tamaño total: ${total.toInt()} × ${(f!! * h!!).toInt()}", style = MaterialTheme.typography.bodyMedium)
                    if (anchoPagina != null && total > anchoPagina) {
                        Text("Es más ancha que la página (${anchoPagina.toInt()}): se saldrá por la derecha", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                } else Text("Filas y columnas de 1 a 100; celdas de 10 a 2000", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(enabled = valida, onClick = { alInsertar(f!!, c!!, a!!, h!!) }) { Text("Insertar") } },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}
