package es.darioerades.notas.importar

import es.darioerades.notas.Aplicacion
import es.darioerades.notas.datos.ANCHO_PAGINA
import es.darioerades.notas.datos.COLORES_CARPETA
import es.darioerades.notas.datos.Documento
import es.darioerades.notas.datos.Imagen
import es.darioerades.notas.datos.Pagina
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.max

/** Trae a esta tablet las notas que ya están en el servidor pero no aquí: para una tablet nueva, o
 * una a la que le falten notas de otra. Como el servidor solo guarda las páginas ya dibujadas (PNG)
 * y no los trazos originales, cada página baja como una imagen de fondo: se puede seguir escribiendo
 * encima, pero lo que ya estaba dibujado deja de ser trazo editable (igual que insertar una foto o un PDF). */
class ImportadorNube(private val app: Aplicacion) {
    private val _progreso = MutableStateFlow<ProgresoImportacion?>(null)
    val progreso: StateFlow<ProgresoImportacion?> = _progreso

    val importando get() = _progreso.value?.terminado == false

    fun importar() {
        if (importando) return
        val repo = app.repositorio
        val cliente = app.sincronizador.cliente
        _progreso.value = ProgresoImportacion("Conectando con el servidor", 0, 0)
        app.alcance.launch {
            try {
                val notas = cliente.listarNotas().filter { !repo.existeOrigen("nube:${it.id}") }
                if (notas.isEmpty()) {
                    _progreso.value = ProgresoImportacion("No hay notas nuevas que descargar", 1, 1, terminado = true)
                    return@launch
                }
                val raiz = repo.carpetaHija("Descargadas de la nube", null)
                    ?: repo.crearCarpeta("Descargadas de la nube", null, COLORES_CARPETA[5])
                fun carpetaDe(ruta: List<String>): String? {
                    var actual = raiz.id
                    for (nombre in ruta) actual = (repo.carpetaHija(nombre, actual) ?: repo.crearCarpeta(nombre, actual, raiz.color)).id
                    return actual
                }
                notas.forEachIndexed { i, nota ->
                    _progreso.value = ProgresoImportacion("Descargando «${nota.titulo}»", i.toLong(), notas.size.toLong())
                    val paginas = (1..nota.numPaginas).map { n ->
                        val bytes = cliente.descargarPagina(nota.id, n)
                        val (archivo, tamano) = app.renderizador.adjuntos.guardarBytes(bytes, ".img")
                        val alto = ANCHO_PAGINA * tamano.height / max(1, tamano.width)
                        Pagina(imagenes = listOf(Imagen(archivo, 0f, 0f, ANCHO_PAGINA, alto)), ancho = ANCHO_PAGINA, alto = alto)
                    }
                    val documento = Documento(paginas = paginas.ifEmpty { listOf(Pagina()) })
                    repo.importarNota(
                        carpetaDe(nota.ruta), nota.titulo.ifBlank { "Sin título" }, raiz.color,
                        nota.modificada, nota.modificada, documento, "nube:${nota.id}", subir = false,
                    )
                }
                _progreso.value = ProgresoImportacion("Descargadas ${notas.size} notas", 1, 1, terminado = true)
            } catch (e: Exception) {
                _progreso.value = ProgresoImportacion("Error", 0, 0, terminado = true, error = e.message ?: e.toString())
            }
        }
    }
}
