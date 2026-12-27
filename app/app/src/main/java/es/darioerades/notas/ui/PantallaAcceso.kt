package es.darioerades.notas.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.darioerades.notas.Aplicacion
import es.darioerades.notas.datos.USUARIOS
import es.darioerades.notas.datos.Usuario
import kotlin.math.roundToInt

private const val LARGO_PIN = 4

@Composable
fun Avatar(usuario: Usuario, tamano: Dp, fuente: String) {
    Box(
        Modifier.size(tamano).clip(CircleShape).background(Color(usuario.color)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            usuario.nombre.take(1),
            color = Color.White,
            fontFamily = familiaManuscrita(fuente),
            fontSize = (tamano.value * 0.55f).sp,
        )
    }
}

@Composable
fun PantallaAcceso(app: Aplicacion) {
    val preferencias by app.ajustes.preferencias.collectAsStateWithLifecycle()
    var elegido by remember { mutableStateOf<Usuario?>(null) }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        val usuario = elegido
        if (usuario == null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("¿Quién eres?", style = MaterialTheme.typography.displaySmall, fontFamily = familiaManuscrita(preferencias.fuente))
                Spacer(Modifier.height(40.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    USUARIOS.forEach { u ->
                        ElevatedCard(
                            shape = RoundedCornerShape(28.dp),
                            modifier = Modifier.width(220.dp).clip(RoundedCornerShape(28.dp)).clickable { elegido = u },
                        ) {
                            Column(Modifier.padding(32.dp).width(156.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Avatar(u, 110.dp, preferencias.fuente)
                                Spacer(Modifier.height(18.dp))
                                Text(u.nombre, style = MaterialTheme.typography.headlineSmall)
                            }
                        }
                    }
                }
            }
        } else {
            TecladoPin(usuario, preferencias.fuente, alVolver = { elegido = null }) { pin -> app.iniciarSesion(usuario, pin) }
        }
    }
}

@Composable
private fun TecladoPin(usuario: Usuario, fuente: String, alVolver: () -> Unit, alComprobar: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val temblor = remember { Animatable(0f) }

    LaunchedEffect(error) {
        if (!error) return@LaunchedEffect
        repeat(3) {
            temblor.animateTo(18f)
            temblor.animateTo(-18f)
        }
        temblor.animateTo(0f)
        pin = ""
        error = false
    }

    fun pulsar(digito: String) {
        if (error || pin.length >= LARGO_PIN) return
        pin += digito
        if (pin.length == LARGO_PIN && !alComprobar(pin)) error = true
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = alVolver) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
            Spacer(Modifier.width(8.dp))
            Avatar(usuario, 56.dp, fuente)
            Spacer(Modifier.width(14.dp))
            Text(usuario.nombre, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(56.dp))
        }
        Spacer(Modifier.height(28.dp))
        Text(
            if (error) "PIN incorrecto" else "Introduce tu PIN",
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))
        Row(Modifier.offset(x = temblor.value.roundToInt().dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            repeat(LARGO_PIN) { i ->
                val lleno = i < pin.length
                Box(
                    Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (lleno) (if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) else Color.Transparent)
                        .border(2.dp, if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, CircleShape),
                )
            }
        }
        Spacer(Modifier.height(36.dp))
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "⌫")).forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                fila.forEach { tecla ->
                    when (tecla) {
                        "" -> Spacer(Modifier.size(80.dp))
                        "⌫" -> Box(
                            Modifier.size(80.dp).clip(CircleShape).clickable { if (!error) pin = pin.dropLast(1) },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.AutoMirrored.Outlined.Backspace, "Borrar") }
                        else -> Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.size(80.dp).clip(CircleShape).clickable { pulsar(tecla) },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(tecla, fontSize = 30.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}
