package es.darioerades.notas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.delay
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.darioerades.notas.ui.NotasTema
import es.darioerades.notas.ui.PantallaAcceso
import es.darioerades.notas.ui.PantallaAjustes
import es.darioerades.notas.ui.PantallaBiblioteca
import es.darioerades.notas.ui.PantallaEditor

class MainActivity : ComponentActivity() {
    // Al cerrar la app o mandarla a segundo plano se sube siempre lo pendiente
    override fun onStop() {
        super.onStop()
        (application as Aplicacion).takeIf { it.usuario.value != null }?.sincronizador?.subirPendientes()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as Aplicacion
        setContent {
            val preferencias by app.ajustes.preferencias.collectAsStateWithLifecycle()
            val usuario by app.usuario.collectAsStateWithLifecycle()
            NotasTema(preferencias) {
                val actual = usuario
                if (actual == null) {
                    PantallaAcceso(app)
                    return@NotasTema
                }
                key(actual.id) {
                    var notaAbierta by rememberSaveable { mutableStateOf<String?>(null) }
                    var enAjustes by rememberSaveable { mutableStateOf(false) }
                    var carpetaActual by rememberSaveable { mutableStateOf<String?>(null) }
                    val nota = notaAbierta
                    // Al abrir una nota y al salir de ella se sube siempre lo pendiente, con cualquier intervalo
                    LaunchedEffect(nota) {
                        delay(800)
                        app.sincronizador.subirPendientes()
                    }
                    when {
                        nota != null -> key(nota) {
                            BackHandler { notaAbierta = null }
                            PantallaEditor(app, nota) { notaAbierta = null }
                        }
                        enAjustes -> {
                            BackHandler { enAjustes = false }
                            PantallaAjustes(app) { enAjustes = false }
                        }
                        else -> PantallaBiblioteca(
                            app = app,
                            carpetaActual = carpetaActual,
                            alCambiarCarpeta = { carpetaActual = it },
                            alAbrirNota = { notaAbierta = it },
                            alAbrirAjustes = { enAjustes = true },
                        )
                    }
                }
            }
        }
    }
}
