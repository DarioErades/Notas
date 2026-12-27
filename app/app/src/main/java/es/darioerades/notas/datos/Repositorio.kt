package es.darioerades.notas.datos

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

class Repositorio(contexto: Context, usuario: String) {
    private val dirUsuario = File(contexto.filesDir, "usuarios/$usuario").apply { mkdirs() }
    private val dirNotas = File(dirUsuario, "notas")
    private val archivoBiblioteca = File(dirUsuario, "biblioteca.json")

    init {
        // Las notas creadas antes de haber usuarios pasan al primero
        val antigua = File(contexto.filesDir, "biblioteca.json")
        if (usuario == USUARIOS.first().id && antigua.exists() && !archivoBiblioteca.exists()) {
            antigua.renameTo(archivoBiblioteca)
            File(contexto.filesDir, "notas").renameTo(dirNotas)
        }
        dirNotas.mkdirs()
    }

    private val _biblioteca = MutableStateFlow(cargar())
    val biblioteca: StateFlow<Biblioteca> = _biblioteca

    // Un solo hilo de fondo, para que las escrituras de biblioteca.json queden en el orden en que
    // se pidieron sin bloquear la UI: con una biblioteca grande (una importación de Squid grande,
    // por ejemplo) escribirla entera de golpe en el hilo principal en cada cambio de carpeta podía
    // colgar la app el tiempo suficiente para que Android (o el usuario) la matara a media escritura.
    private val escrituras = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    // Si biblioteca.json no se puede leer (archivo corrupto, escritura a medias…) se intenta con
    // la copia de seguridad de la versión anterior antes de rendirse y dar una biblioteca vacía:
    // sin esto, cualquier fallo de lectura hacía parecer que todas las notas habían desaparecido.
    private fun cargar() = runCatching {
        json.decodeFromString<Biblioteca>(archivoBiblioteca.readText())
    }.recoverCatching {
        json.decodeFromString<Biblioteca>(archivoRespaldo(archivoBiblioteca).readText())
    }.getOrDefault(Biblioteca())

    @Synchronized
    private fun actualizar(cambio: (Biblioteca) -> Biblioteca) {
        val nueva = cambio(_biblioteca.value)
        _biblioteca.value = nueva
        escrituras.launch { escribir(archivoBiblioteca, json.encodeToString(Biblioteca.serializer(), nueva)) }
    }

    private fun archivoRespaldo(archivo: File) = File(archivo.path + ".bak")

    // Antes de sobrescribir, guarda la versión anterior como copia de seguridad
    private fun escribir(archivo: File, contenido: String) {
        if (archivo.exists()) archivo.copyTo(archivoRespaldo(archivo), overwrite = true)
        val temporal = File(archivo.path + ".tmp")
        temporal.writeText(contenido)
        temporal.renameTo(archivo)
    }

    private fun nuevoId() = UUID.randomUUID().toString().replace("-", "").take(16)

    fun crearCarpeta(nombre: String, padreId: String?, color: Int) =
        Carpeta(nuevoId(), nombre, padreId, color, System.currentTimeMillis()).also { c ->
            actualizar { it.copy(carpetas = it.carpetas + c) }
        }

    private fun cambiarCarpeta(id: String, cambio: (Carpeta) -> Carpeta) =
        actualizar { b -> b.copy(carpetas = b.carpetas.map { if (it.id == id) cambio(it) else it }) }

    fun renombrarCarpeta(id: String, nombre: String) {
        cambiarCarpeta(id) { it.copy(nombre = nombre) }
        tocarNotasDe(descendientes(id) + id)
    }
    fun colorCarpeta(id: String, color: Int) = cambiarCarpeta(id) { it.copy(color = color) }

    fun moverCarpeta(id: String, padreId: String?) {
        if (padreId != null && padreId in descendientes(id) + id) return
        cambiarCarpeta(id) { it.copy(padreId = padreId) }
        tocarNotasDe(descendientes(id) + id)
    }

    fun descendientes(id: String): Set<String> {
        val carpetas = _biblioteca.value.carpetas
        val resultado = mutableSetOf<String>()
        var frontera = setOf(id)
        while (frontera.isNotEmpty()) {
            frontera = carpetas.filter { it.padreId in frontera && resultado.add(it.id) }.map { it.id }.toSet()
        }
        return resultado
    }

    /** Devuelve los ids de las notas eliminadas */
    fun borrarCarpeta(id: String): List<String> {
        val afectadas = descendientes(id) + id
        val notas = _biblioteca.value.notas.filter { it.carpetaId in afectadas }.map { it.id }
        notas.forEach { archivoDocumento(it).delete() }
        actualizar { b ->
            b.copy(carpetas = b.carpetas.filter { it.id !in afectadas }, notas = b.notas.filter { it.id !in notas })
        }
        return notas
    }

    fun ruta(carpetaId: String?): List<Carpeta> {
        val porId = _biblioteca.value.carpetas.associateBy { it.id }
        return generateSequence(carpetaId?.let { porId[it] }) { it.padreId?.let(porId::get) }.toList().reversed()
    }

    fun crearNota(carpetaId: String?, titulo: String, color: Int, documento: Documento): NotaInfo {
        val ahora = System.currentTimeMillis()
        val nota = NotaInfo(nuevoId(), titulo, carpetaId, color, ahora, ahora)
        escribir(archivoDocumento(nota.id), json.encodeToString(Documento.serializer(), documento))
        actualizar { it.copy(notas = it.notas + nota) }
        return nota
    }

    fun nota(id: String) = _biblioteca.value.notas.find { it.id == id }

    fun carpetaHija(nombre: String, padreId: String?) =
        _biblioteca.value.carpetas.find { it.nombre == nombre && it.padreId == padreId }

    fun existeOrigen(origen: String) = _biblioteca.value.notas.any { it.origen == origen }

    /** Sin subir, la nota se marca como sincronizada y solo se sube cuando se edite */
    fun importarNota(
        carpetaId: String?, titulo: String, color: Int, creada: Long, modificada: Long,
        documento: Documento, origen: String, subir: Boolean, id: String = nuevoId(),
    ): NotaInfo {
        val nota = NotaInfo(id, titulo, carpetaId, color, creada, modificada, if (subir) 0 else modificada, origen)
        escribir(archivoDocumento(nota.id), json.encodeToString(Documento.serializer(), documento))
        actualizar { it.copy(notas = it.notas + nota) }
        return nota
    }

    private fun cambiarNota(id: String, cambio: (NotaInfo) -> NotaInfo) =
        actualizar { b -> b.copy(notas = b.notas.map { if (it.id == id) cambio(it) else it }) }

    private fun tocarNotasDe(carpetas: Set<String>) {
        val ahora = System.currentTimeMillis()
        actualizar { b -> b.copy(notas = b.notas.map { if (it.carpetaId in carpetas) it.copy(metaModificada = ahora) else it }) }
    }

    // Renombrar o mover es solo un cambio de datos (la nota no cambia de sitio en el disco: los
    // archivos están todos en una carpeta y "carpetaId" es la única referencia), y no cuenta como
    // modificarla: no cambia su fecha ni obliga a subir sus páginas otra vez
    fun renombrarNota(id: String, titulo: String) = cambiarNota(id) { it.copy(titulo = titulo, metaModificada = System.currentTimeMillis()) }
    fun moverNota(id: String, carpetaId: String?) = cambiarNota(id) { it.copy(carpetaId = carpetaId, metaModificada = System.currentTimeMillis()) }
    fun colorNota(id: String, color: Int) = cambiarNota(id) { it.copy(color = color) }
    fun marcarSincronizada(id: String, instante: Long, meta: Long) =
        cambiarNota(id) { it.copy(sincronizada = instante, metaSincronizada = maxOf(it.metaSincronizada, meta)) }
    fun marcarMetaSincronizada(id: String, meta: Long) = cambiarNota(id) { it.copy(metaSincronizada = maxOf(it.metaSincronizada, meta)) }
    fun guardarVista(id: String, zoom: Float, scrollX: Float, scrollY: Float, pagina: Int) =
        cambiarNota(id) { it.copy(zoom = zoom, scrollX = scrollX, scrollY = scrollY, pagina = pagina) }

    fun borrarNota(id: String) {
        archivoDocumento(id).delete()
        actualizar { b -> b.copy(notas = b.notas.filter { it.id != id }) }
    }

    private fun archivoDocumento(id: String) = File(dirNotas, "$id.json")

    // Misma protección que en cargar(): si el archivo de la nota no se puede leer, se prueba con
    // la copia de seguridad antes de devolver una nota en blanco (que además, si se guarda encima,
    // se comería el contenido real sin darse cuenta)
    fun leerDocumento(id: String): Documento = runCatching {
        json.decodeFromString<Documento>(archivoDocumento(id).readText())
    }.recoverCatching {
        json.decodeFromString<Documento>(archivoRespaldo(archivoDocumento(id)).readText())
    }.getOrDefault(Documento())

    @Synchronized
    fun guardarDocumento(id: String, documento: Documento) {
        escribir(archivoDocumento(id), json.encodeToString(Documento.serializer(), documento))
        cambiarNota(id) { it.copy(modificada = System.currentTimeMillis()) }
    }
}
