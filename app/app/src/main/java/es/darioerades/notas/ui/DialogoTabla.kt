package es.darioerades.notas.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.darioerades.notas.datos.MAX_VARIABLES
import es.darioerades.notas.datos.Proceso
import es.darioerades.notas.datos.Tabla
import es.darioerades.notas.datos.TipoTabla

/** "p, q, r", "p q r" o "pqr" */
fun variablesDe(texto: String): List<String> {
    val partes = texto.split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }
    return (partes.singleOrNull()?.map { it.toString() } ?: partes).distinct()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DialogoTabla(color: Int, grosor: Float, alInsertar: (Tabla) -> Unit, alCerrar: () -> Unit) {
    var tipo by remember { mutableStateOf(TipoTabla.LIBRE) }

    var filas by remember { mutableStateOf("3") }
    var columnas by remember { mutableStateOf("4") }
    var ancho by remember { mutableStateOf("120") }
    var alto by remember { mutableStateOf("60") }

    var variables by remember { mutableStateOf("p, q, r") }
    var formulas by remember { mutableStateOf("") }

    val procesos = remember { mutableStateListOf(Proceso("A"), Proceso("B"), Proceso("C")) }
    var instantes by remember { mutableStateOf("") }
    val automaticos = Tabla.duracion(procesos).takeIf { it > 0 } ?: 20

    val tabla: Tabla? = when (tipo) {
        TipoTabla.LIBRE -> {
            val f = filas.toIntOrNull()?.takeIf { it in 1..100 }
            val c = columnas.toIntOrNull()?.takeIf { it in 1..100 }
            val a = ancho.replace(',', '.').toFloatOrNull()?.takeIf { it in 10f..2000f }
            val h = alto.replace(',', '.').toFloatOrNull()?.takeIf { it in 10f..2000f }
            if (f != null && c != null && a != null && h != null) Tabla.libre(f, c, a, h, color, grosor) else null
        }
        TipoTabla.VERDAD -> variablesDe(variables).takeIf { it.size in 1..MAX_VARIABLES }
            ?.let { v -> Tabla.verdad(v, formulas.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }) }
        TipoTabla.PROCESOS -> (if (instantes.isBlank()) automaticos else instantes.toIntOrNull())?.takeIf { it in 1..100 }
            ?.let { n -> Tabla.procesos(procesos.mapIndexed { i, p -> if (p.nombre.isBlank()) p.copy(nombre = "P${i + 1}") else p }, n) }
    }

    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Insertar tabla") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val tipos = listOf(TipoTabla.LIBRE to "En blanco", TipoTabla.VERDAD to "Verdad", TipoTabla.PROCESOS to "Procesos")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    tipos.forEachIndexed { i, (t, nombre) ->
                        SegmentedButton(tipo == t, { tipo = t }, SegmentedButtonDefaults.itemShape(i, tipos.size), icon = {}) { Text(nombre, maxLines = 1) }
                    }
                }
                when (tipo) {
                    TipoTabla.LIBRE -> {
                        Fila {
                            Numero("Filas", filas) { filas = it }
                            Numero("Columnas", columnas) { columnas = it }
                        }
                        Fila {
                            Numero("Ancho de celda", ancho) { ancho = it }
                            Numero("Alto de celda", alto) { alto = it }
                        }
                        if (tabla == null) Aviso("Filas y columnas de 1 a 100; celdas de 10 a 2000")
                    }
                    TipoTabla.VERDAD -> {
                        OutlinedTextField(variables, { variables = it }, label = { Text("Variables (máximo $MAX_VARIABLES)") }, singleLine = true,
                            isError = tabla == null, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(formulas, { formulas = it }, label = { Text("Fórmulas, separadas por comas (opcional)") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth())
                        if (tabla == null) Aviso("Pon entre 1 y $MAX_VARIABLES variables")
                        else Pista("${tabla.filas - 1} combinaciones. Toca una celda del resultado para poner V o F.")
                    }
                    TipoTabla.PROCESOS -> {
                        procesos.forEachIndexed { i, p ->
                            Fila {
                                OutlinedTextField(p.nombre, { procesos[i] = p.copy(nombre = it.take(4)) }, label = { Text("Proc.") }, singleLine = true, modifier = Modifier.weight(1f))
                                Numero("Llegada", p.llegada) { procesos[i] = p.copy(llegada = it) }
                                Numero("Ráfaga", p.rafaga) { procesos[i] = p.copy(rafaga = it) }
                                Numero("Prior.", p.prioridad) { procesos[i] = p.copy(prioridad = it) }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(enabled = procesos.size < 12, onClick = { procesos.add(Proceso(Tabla.nombreProceso(procesos.map { it.nombre }))) }) { Text("Añadir proceso") }
                            TextButton(enabled = procesos.size > 1, onClick = { procesos.removeAt(procesos.lastIndex) }) { Text("Quitar") }
                        }
                        OutlinedTextField(instantes, { v -> instantes = v.filter(Char::isDigit) }, label = { Text("Unidades de tiempo") }, placeholder = { Text("$automaticos") },
                            singleLine = true, isError = tabla == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                        if (tabla == null) Aviso("Entre 1 y 100 unidades de tiempo")
                        else Pista("Con E/S, pon la ráfaga como 3,2,4 (CPU, E/S, CPU).\nToca una casilla: ejecuta, espera, E/S, vacía. Arrastra para rellenar varias.")
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = tabla != null, onClick = { tabla?.let(alInsertar) }) { Text("Insertar") } },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}

@Composable
private fun Fila(contenido: @Composable RowScope.() -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = contenido)

@Composable
private fun RowScope.Numero(etiqueta: String, valor: String, alCambiar: (String) -> Unit) = OutlinedTextField(
    valor, { v -> alCambiar(v.filter { it.isDigit() || it == ',' || it == '.' }) }, label = { Text(etiqueta, maxLines = 1) }, singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
)

@Composable
private fun Aviso(texto: String) = Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)

@Composable
private fun Pista(texto: String) = Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
