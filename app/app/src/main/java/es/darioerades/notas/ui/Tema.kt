package es.darioerades.notas.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import es.darioerades.notas.R
import es.darioerades.notas.datos.Preferencias
import es.darioerades.notas.datos.Tema

fun familiaManuscrita(nombre: String) = FontFamily(
    Font(
        when (nombre) {
            "kalam" -> R.font.kalam
            "patrick_hand" -> R.font.patrick_hand
            else -> R.font.caveat
        }
    )
)

@Composable
fun esOscuro(preferencias: Preferencias) = when (preferencias.tema) {
    Tema.SISTEMA -> isSystemInDarkTheme()
    Tema.CLARO -> false
    Tema.OSCURO -> true
}

@Composable
fun NotasTema(preferencias: Preferencias, contenido: @Composable () -> Unit) {
    val acento = Color(preferencias.acento)
    val esquema = if (esOscuro(preferencias)) {
        val primario = lerp(acento, Color.White, 0.25f)
        darkColorScheme(
            primary = primario,
            onPrimary = Color(0xFF0E1330),
            primaryContainer = lerp(acento, Color.Black, 0.55f),
            onPrimaryContainer = lerp(acento, Color.White, 0.85f),
            secondaryContainer = lerp(acento, Color(0xFF1B1B1F), 0.75f),
            onSecondaryContainer = lerp(acento, Color.White, 0.85f),
            background = Color(0xFF121214),
            surface = Color(0xFF17171A),
            surfaceContainerLowest = Color(0xFF0E0E10),
            surfaceContainerLow = Color(0xFF1B1B1E),
            surfaceContainer = Color(0xFF202024),
            surfaceContainerHigh = Color(0xFF26262B),
            surfaceContainerHighest = Color(0xFF2D2D33),
        )
    } else {
        lightColorScheme(
            primary = acento,
            onPrimary = Color.White,
            primaryContainer = lerp(acento, Color.White, 0.82f),
            onPrimaryContainer = lerp(acento, Color.Black, 0.6f),
            secondaryContainer = lerp(acento, Color.White, 0.88f),
            onSecondaryContainer = lerp(acento, Color.Black, 0.6f),
            background = Color(0xFFF6F5F2),
            surface = Color(0xFFFBFAF8),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF4F3EF),
            surfaceContainer = Color(0xFFEFEDE8),
            surfaceContainerHigh = Color(0xFFE9E7E1),
            surfaceContainerHighest = Color(0xFFE3E1DA),
        )
    }
    // Las pantallas no van dentro de un Surface/Scaffold: sin esto el texto suelto sale negro en tema oscuro
    MaterialTheme(colorScheme = esquema) {
        CompositionLocalProvider(LocalContentColor provides esquema.onBackground, content = contenido)
    }
}
