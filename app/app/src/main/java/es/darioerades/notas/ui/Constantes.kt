package es.darioerades.notas.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.darioerades.notas.datos.Constante

private val GRIEGAS = "αβγδεζηθκλμνξπρστφχψωΓΔΘΛΞΠΣΦΨΩ".map { it.toString() }

/** Lista de constantes con botón para añadir; tocar una la edita */
@Composable
fun ListaConstantes(constantes: List<Constante>, alCambiar: (List<Constante>) -> Unit) {
    var editando by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        constantes.forEachIndexed { i, c ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { editando = i }.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(c.visible, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(64.dp))
                Column(Modifier.weight(1f)) {
                    Text("= ${c.valor}", style = MaterialTheme.typography.bodyLarge)
                    if (c.descripcion.isNotBlank()) {
                        Text(c.descripcion, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = { alCambiar(constantes.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Outlined.Delete, "Eliminar") }
            }
        }
        OutlinedButton(onClick = { editando = -1 }) { Text("Añadir constante") }
    }
    editando?.let { i ->
        DialogoConstante(
            inicial = constantes.getOrNull(i),
            alGuardar = { nueva -> alCambiar(if (i < 0) constantes + nueva else constantes.mapIndexed { j, c -> if (j == i) nueva else c }) },
            alCerrar = { editando = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogoConstante(inicial: Constante?, alGuardar: (Constante) -> Unit, alCerrar: () -> Unit) {
    var letra by remember { mutableStateOf(inicial?.letra ?: "") }
    var subindice by remember { mutableStateOf(inicial?.subindice ?: "") }
    var valor by remember { mutableStateOf(inicial?.valor ?: "") }
    var descripcion by remember { mutableStateOf(inicial?.descripcion ?: "") }
    val vista = Constante(letra, subindice, valor, descripcion)
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(if (inicial == null) "Nueva constante" else "Editar constante") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (letra.isBlank()) "—" else "${vista.visible} = ${valor.ifBlank { "?" }}",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(letra, { letra = it.take(3) }, Modifier.weight(1f), label = { Text("Letra") }, singleLine = true)
                    OutlinedTextField(subindice, { subindice = it.take(6) }, Modifier.weight(1f), label = { Text("Subíndice") }, singleLine = true)
                }
                Text("Letras griegas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    GRIEGAS.forEach { g ->
                        val elegida = g == letra
                        Text(
                            g,
                            fontSize = 20.sp,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    if (elegida) 2.dp else 1.dp,
                                    if (elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(8.dp),
                                )
                                .clickable { letra = g }
                                .padding(top = 2.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
                OutlinedTextField(
                    valor, { valor = it }, Modifier.fillMaxWidth(), label = { Text("Valor") }, singleLine = true,
                    placeholder = { Text("9·10^9, 8.85e-12…") },
                )
                OutlinedTextField(
                    descripcion, { descripcion = it }, Modifier.fillMaxWidth(), label = { Text("Descripción y unidades (opcional)") }, singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = letra.isNotBlank() && valor.isNotBlank(), onClick = {
                alGuardar(Constante(letra.trim(), subindice.trim(), valor.trim(), descripcion.trim()))
                alCerrar()
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}
