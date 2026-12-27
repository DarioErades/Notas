package es.darioerades.notas.ui

import android.provider.OpenableColumns
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import es.darioerades.notas.datos.Documento
import es.darioerades.notas.datos.Fondo
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PostAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.darioerades.notas.Aplicacion
import es.darioerades.notas.datos.Biblioteca
import es.darioerades.notas.datos.COLORES_CARPETA
import es.darioerades.notas.datos.Carpeta
import es.darioerades.notas.datos.NotaInfo
import es.darioerades.notas.datos.notasEnCarpeta
import es.darioerades.notas.nube.EstadoNube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

data class FilaArbol(val carpeta: Carpeta, val nivel: Int, val tieneHijos: Boolean)

fun aplanarArbol(b: Biblioteca, padre: String?, nivel: Int, expandidas: Collection<String>?): List<FilaArbol> =
    b.carpetas.filter { it.padreId == padre }.sortedBy { it.nombre.lowercase() }.flatMap { c ->
        val hijos = b.carpetas.any { it.padreId == c.id }
        listOf(FilaArbol(c, nivel, hijos)) +
            if (expandidas == null || c.id in expandidas) aplanarArbol(b, c.id, nivel + 1, expandidas) else emptyList()
    }

private sealed interface Dialogo {
    data object NuevaCarpeta : Dialogo
    data object NuevaNota : Dialogo
    data class RenombrarCarpeta(val carpeta: Carpeta) : Dialogo
    data class RenombrarNota(val nota: NotaInfo) : Dialogo
    data class ColorCarpeta(val carpeta: Carpeta) : Dialogo
    data class ColorNota(val nota: NotaInfo) : Dialogo
    data class MoverCarpeta(val carpeta: Carpeta) : Dialogo
    data class MoverNota(val nota: NotaInfo) : Dialogo
    data class BorrarCarpeta(val carpeta: Carpeta) : Dialogo
    data class BorrarNota(val nota: NotaInfo) : Dialogo
}

private val miniaturas = LruCache<String, ImageBitmap>(80)

@Composable
fun PantallaBiblioteca(
    app: Aplicacion,
    carpetaActual: String?,
    alCambiarCarpeta: (String?) -> Unit,
    alAbrirNota: (String) -> Unit,
    alAbrirAjustes: () -> Unit,
) {
    val biblioteca by app.repositorio.biblioteca.collectAsStateWithLifecycle()
    val preferencias by app.ajustes.preferencias.collectAsStateWithLifecycle()
    val estadoNube by app.sincronizador.estado.collectAsStateWithLifecycle()
    val progresoNube by app.sincronizador.progreso.collectAsStateWithLifecycle()
    var sincronizando by remember { mutableStateOf(false) }
    var busqueda by remember { mutableStateOf("") }
    var dialogo by remember { mutableStateOf<Dialogo?>(null) }
    val expandidas = remember { mutableStateListOf<String>() }
    val repo = app.repositorio
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var importandoPdf by remember { mutableStateOf(false) }
    val elegirPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        importandoPdf = true
        alcance.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val paginas = app.renderizador.adjuntos.importarPdf(contexto, uri)
                    val nombre = contexto.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }?.substringBeforeLast('.') ?: "PDF"
                    val primera = paginas.first()
                    val documento = Documento(
                        paginas = paginas.map { if (it.ancho == primera.ancho && it.alto == primera.alto) it.copy(ancho = 0f, alto = 0f) else it },
                        fondo = Fondo.BLANCO,
                        ancho = primera.ancho,
                        alto = primera.alto,
                    )
                    repo.crearNota(carpetaActual, nombre, COLORES_CARPETA[2], documento)
                }
            }.onSuccess { alAbrirNota(it.id) }
            importandoPdf = false
        }
    }

    // Al volver a la biblioteca (abrir la app, salir de una nota, volver de segundo plano) se
    // comprueba si hay borrados o contenido pendiente de otros orígenes (visor web, MCP)
    LifecycleResumeEffect(Unit) {
        app.sincronizador.comprobarNovedades()
        onPauseOrDispose {}
    }

    val carpeta = biblioteca.carpetas.find { it.id == carpetaActual }
    if (carpetaActual != null && carpeta == null) alCambiarCarpeta(null)
    BackHandler(enabled = carpeta != null) { alCambiarCarpeta(carpeta?.padreId) }

    Row(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.width(290.dp).fillMaxHeight(),
        ) {
            val filas = aplanarArbol(biblioteca, null, 0, expandidas)
            LazyColumn(contentPadding = PaddingValues(12.dp)) {
                item {
                    CabeceraUsuario(app, preferencias.fuente)
                }
                item {
                    FilaCarpeta(
                        nombre = "Inicio", color = null, nivel = 0, seleccionada = carpetaActual == null,
                        tieneHijos = false, expandida = false, alExpandir = {},
                    ) { alCambiarCarpeta(null) }
                }
                items(filas, key = { it.carpeta.id }) { fila ->
                    FilaCarpeta(
                        nombre = fila.carpeta.nombre, color = fila.carpeta.color, nivel = fila.nivel,
                        seleccionada = fila.carpeta.id == carpetaActual, tieneHijos = fila.tieneHijos,
                        expandida = fila.carpeta.id in expandidas,
                        alExpandir = { if (!expandidas.remove(fila.carpeta.id)) expandidas.add(fila.carpeta.id) },
                    ) {
                        alCambiarCarpeta(fila.carpeta.id)
                        if (fila.tieneHijos && fila.carpeta.id !in expandidas) expandidas.add(fila.carpeta.id)
                    }
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 28.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        val ruta = repo.ruta(carpetaActual)
                        Text(
                            "Inicio",
                            style = MaterialTheme.typography.headlineSmall,
                            color = if (ruta.isEmpty()) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { alCambiarCarpeta(null) }.padding(4.dp),
                        )
                        ruta.forEachIndexed { i, c ->
                            Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                c.nombre,
                                style = MaterialTheme.typography.headlineSmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (i == ruta.lastIndex) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { alCambiarCarpeta(c.id) }.padding(4.dp),
                            )
                        }
                    }
                    TextField(
                        value = busqueda,
                        onValueChange = { busqueda = it },
                        placeholder = { Text("Buscar") },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        singleLine = true,
                        shape = CircleShape,
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                        modifier = Modifier.width(280.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    if (sincronizando) {
                        CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = {
                            sincronizando = true
                            alcance.launch {
                                app.sincronizador.sincronizarAhora()
                                sincronizando = false
                            }
                        }) { Icon(Icons.Outlined.Sync, "Sincronizar ahora") }
                    }
                    IconoNube(estadoNube, progresoNube) { app.sincronizador.subirPendientes() }
                    IconButton(onClick = alAbrirAjustes) { Icon(Icons.Outlined.Settings, "Ajustes") }
                }

                val consulta = busqueda.trim().lowercase()
                val subcarpetas: List<Carpeta>
                val notas: List<NotaInfo>
                if (consulta.isEmpty()) {
                    subcarpetas = biblioteca.carpetas.filter { it.padreId == carpetaActual }.sortedBy { it.nombre.lowercase() }
                    notas = biblioteca.notas.filter { it.carpetaId == carpetaActual }.sortedByDescending { it.modificada }
                } else {
                    subcarpetas = biblioteca.carpetas.filter { consulta in it.nombre.lowercase() }
                    notas = biblioteca.notas.filter { consulta in it.titulo.lowercase() }.sortedByDescending { it.modificada }
                }

                if (subcarpetas.isEmpty() && notas.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                if (consulta.isEmpty()) "Aquí todavía no hay nada" else "Sin resultados",
                                style = MaterialTheme.typography.headlineMedium,
                                fontFamily = familiaManuscrita(preferencias.fuente),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (consulta.isEmpty()) Text("Crea una nota o una carpeta con los botones de abajo", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(190.dp),
                        contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        if (subcarpetas.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) { Encabezado("Carpetas") }
                            items(subcarpetas, key = { "c" + it.id }) { c ->
                                TarjetaCarpeta(
                                    carpeta = c,
                                    notas = biblioteca.notasEnCarpeta(c.id),
                                    subcarpetas = biblioteca.carpetas.count { it.padreId == c.id },
                                    alAbrir = { alCambiarCarpeta(c.id) },
                                    alRenombrar = { dialogo = Dialogo.RenombrarCarpeta(c) },
                                    alColorear = { dialogo = Dialogo.ColorCarpeta(c) },
                                    alMover = { dialogo = Dialogo.MoverCarpeta(c) },
                                    alBorrar = { dialogo = Dialogo.BorrarCarpeta(c) },
                                )
                            }
                        }
                        if (notas.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) { Encabezado("Notas") }
                            items(notas, key = { "n" + it.id }) { n ->
                                TarjetaNota(
                                    app = app,
                                    nota = n,
                                    oscuro = preferencias.papelOscuro,
                                    alAbrir = { alAbrirNota(n.id) },
                                    alRenombrar = { dialogo = Dialogo.RenombrarNota(n) },
                                    alColorear = { dialogo = Dialogo.ColorNota(n) },
                                    alMover = { dialogo = Dialogo.MoverNota(n) },
                                    alBorrar = { dialogo = Dialogo.BorrarNota(n) },
                                )
                            }
                        }
                    }
                }
            }

            Column(
                Modifier.align(Alignment.BottomEnd).padding(28.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                FloatingActionButton(
                    onClick = { if (!importandoPdf) elegirPdf.launch(arrayOf("application/pdf")) },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    if (importandoPdf) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Outlined.PictureAsPdf, "Importar PDF")
                }
                FloatingActionButton(
                    onClick = { dialogo = Dialogo.NuevaCarpeta },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                ) { Icon(Icons.Outlined.CreateNewFolder, "Nueva carpeta") }
                ExtendedFloatingActionButton(
                    onClick = { dialogo = Dialogo.NuevaNota },
                    icon = { Icon(Icons.Outlined.PostAdd, null) },
                    text = { Text("Nueva nota") },
                )
            }
        }
    }

    when (val d = dialogo) {
        null -> Unit
        Dialogo.NuevaNota -> DialogoNuevaNota(preferencias, { titulo, documento ->
            app.ajustes.cambiar {
                it.copy(tipoPorDefecto = documento.tipo, fondoPorDefecto = documento.fondo, anchoPagina = documento.ancho, altoPagina = documento.alto)
            }
            val nota = repo.crearNota(carpetaActual, titulo, carpeta?.color ?: COLORES_CARPETA[0], documento)
            dialogo = null
            alAbrirNota(nota.id)
        }) { dialogo = null }
        Dialogo.NuevaCarpeta -> DialogoTexto("Nueva carpeta", "", "Crear", {
            repo.crearCarpeta(it, carpetaActual, carpeta?.color ?: COLORES_CARPETA[biblioteca.carpetas.size % COLORES_CARPETA.size])
            carpetaActual?.let { id -> if (id !in expandidas) expandidas.add(id) }
            dialogo = null
        }) { dialogo = null }
        is Dialogo.RenombrarCarpeta -> DialogoTexto("Renombrar carpeta", d.carpeta.nombre, "Guardar", {
            repo.renombrarCarpeta(d.carpeta.id, it); dialogo = null
        }) { dialogo = null }
        is Dialogo.RenombrarNota -> DialogoTexto("Renombrar nota", d.nota.titulo, "Guardar", {
            repo.renombrarNota(d.nota.id, it); dialogo = null
        }) { dialogo = null }
        is Dialogo.ColorCarpeta -> DialogoColorRapido("Color de la carpeta", d.carpeta.color, {
            repo.colorCarpeta(d.carpeta.id, it); dialogo = null
        }) { dialogo = null }
        is Dialogo.ColorNota -> DialogoColorRapido("Color de la nota", d.nota.color, {
            repo.colorNota(d.nota.id, it); dialogo = null
        }) { dialogo = null }
        is Dialogo.MoverCarpeta -> DialogoMover(biblioteca, repo.descendientes(d.carpeta.id) + d.carpeta.id, {
            repo.moverCarpeta(d.carpeta.id, it); dialogo = null
        }) { dialogo = null }
        is Dialogo.MoverNota -> DialogoMover(biblioteca, emptySet(), {
            repo.moverNota(d.nota.id, it); dialogo = null
        }) { dialogo = null }
        is Dialogo.BorrarCarpeta -> DialogoConfirmar(
            "¿Eliminar «${d.carpeta.nombre}»?",
            "Se borrarán también todas sus subcarpetas y notas, en la tablet y en la nube.",
            "Eliminar",
            {
                app.sincronizador.borrar(repo.borrarCarpeta(d.carpeta.id))
                dialogo = null
            },
        ) { dialogo = null }
        is Dialogo.BorrarNota -> DialogoConfirmar("¿Eliminar «${d.nota.titulo}»?", "No se puede deshacer.", "Eliminar", {
            repo.borrarNota(d.nota.id)
            app.sincronizador.borrar(listOf(d.nota.id))
            dialogo = null
        }) { dialogo = null }
    }
}

@Composable
private fun CabeceraUsuario(app: Aplicacion, fuente: String) {
    val usuario by app.usuario.collectAsStateWithLifecycle()
    val u = usuario ?: return
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.padding(bottom = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { menu = true }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(u, 40.dp, fuente)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Notas de ${u.nombre}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Cambiar de usuario", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Outlined.ExpandMore, null)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Cerrar sesión de ${u.nombre}") }, onClick = { menu = false; app.cerrarSesion() })
        }
    }
}

@Composable
private fun Encabezado(texto: String) {
    Text(
        texto.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
fun IconoNube(estado: EstadoNube, progreso: Pair<Int, Int> = 0 to 0, alSubir: () -> Unit = {}) {
    val pendientes = progreso.second - progreso.first
    val (icono, color, texto) = when (estado) {
        EstadoNube.AlDia ->
            if (pendientes > 0) Triple(Icons.Outlined.CloudQueue, MaterialTheme.colorScheme.onSurfaceVariant, "$pendientes ${if (pendientes == 1) "nota pendiente" else "notas pendientes"} de subir")
            else Triple(Icons.Outlined.CloudDone, MaterialTheme.colorScheme.primary, "Sincronizado")
        EstadoNube.Subiendo -> Triple(Icons.Outlined.CloudUpload, MaterialTheme.colorScheme.primary, "Subiendo…")
        EstadoNube.Desactivada -> Triple(Icons.Outlined.CloudOff, MaterialTheme.colorScheme.onSurfaceVariant, "Nube desactivada o sin configurar")
        is EstadoNube.Error -> Triple(Icons.Outlined.ErrorOutline, MaterialTheme.colorScheme.error, "Error: ${estado.mensaje}")
    }
    val (hechas, total) = progreso
    var ver by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { alSubir(); ver = true }) { Icon(icono, texto, tint = color) }
        DropdownMenu(expanded = ver, onDismissRequest = { ver = false }) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).width(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(texto)
                if (estado == EstadoNube.Subiendo && total > 0) {
                    val fraccion = hechas.toFloat() / total
                    Text(
                        "$hechas de $total notas (${(fraccion * 100).toInt()} %)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(progress = { fraccion }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun FilaCarpeta(
    nombre: String,
    color: Int?,
    nivel: Int,
    seleccionada: Boolean,
    tieneHijos: Boolean,
    expandida: Boolean,
    alExpandir: () -> Unit,
    alPulsar: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (seleccionada) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = alPulsar)
            .padding(start = (8 + nivel * 16).dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp).clip(CircleShape).clickable(enabled = tieneHijos, onClick = alExpandir), contentAlignment = Alignment.Center) {
            if (tieneHijos) {
                Icon(if (expandida) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight, null, Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            if (color == null) Icons.Outlined.Home else Icons.Filled.Folder, null,
            tint = color?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            nombre, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (seleccionada) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun MenuContextual(
    ver: Boolean,
    alCerrar: () -> Unit,
    alRenombrar: () -> Unit,
    alColorear: () -> Unit,
    alMover: () -> Unit,
    alBorrar: () -> Unit,
) {
    DropdownMenu(expanded = ver, onDismissRequest = alCerrar) {
        DropdownMenuItem(text = { Text("Renombrar") }, onClick = { alCerrar(); alRenombrar() })
        DropdownMenuItem(text = { Text("Cambiar color") }, onClick = { alCerrar(); alColorear() })
        DropdownMenuItem(text = { Text("Mover a…") }, onClick = { alCerrar(); alMover() })
        HorizontalDivider()
        DropdownMenuItem(text = { Text("Eliminar", color = MaterialTheme.colorScheme.error) }, onClick = { alCerrar(); alBorrar() })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TarjetaCarpeta(
    carpeta: Carpeta,
    notas: Int,
    subcarpetas: Int,
    alAbrir: () -> Unit,
    alRenombrar: () -> Unit,
    alColorear: () -> Unit,
    alMover: () -> Unit,
    alBorrar: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        ElevatedCard(
            Modifier.fillMaxWidth().clip(CardDefaultsForma).combinedClickable(onClick = alAbrir, onLongClick = { menu = true }),
            shape = CardDefaultsForma,
        ) {
            Column(Modifier.padding(18.dp)) {
                Icon(Icons.Filled.Folder, null, tint = Color(carpeta.color), modifier = Modifier.size(52.dp))
                Spacer(Modifier.height(10.dp))
                Text(carpeta.nombre, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        "$notas ${if (notas == 1) "nota" else "notas"}",
                        subcarpetas.takeIf { it > 0 }?.let { "$it ${if (it == 1) "carpeta" else "carpetas"}" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        MenuContextual(menu, { menu = false }, alRenombrar, alColorear, alMover, alBorrar)
    }
}

private val CardDefaultsForma = RoundedCornerShape(20.dp)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TarjetaNota(
    app: Aplicacion,
    nota: NotaInfo,
    oscuro: Boolean,
    alAbrir: () -> Unit,
    alRenombrar: () -> Unit,
    alColorear: () -> Unit,
    alMover: () -> Unit,
    alBorrar: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val clave = "${nota.id}-${nota.modificada}-$oscuro"
    val imagen by produceState(miniaturas.get(clave), clave) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                app.renderizador.miniatura(app.leerDocumento(nota.id), 380, oscuro).asImageBitmap()
            }.also { miniaturas.put(clave, it) }
        }
    }
    Box {
        Column(
            Modifier.fillMaxWidth().clip(CardDefaultsForma).combinedClickable(onClick = alAbrir, onLongClick = { menu = true }),
        ) {
            ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().aspectRatio(1240f / 1754f)) {
                imagen?.let { Image(it, null, Modifier.fillMaxSize()) }
            }
            Row(Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(Color(nota.color)))
                Spacer(Modifier.width(8.dp))
                Text(nota.titulo, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(nota.modificada)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 22.dp),
            )
        }
        MenuContextual(menu, { menu = false }, alRenombrar, alColorear, alMover, alBorrar)
    }
}
