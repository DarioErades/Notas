package es.darioerades.notas.importar

import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.OpenableColumns
import es.darioerades.notas.Aplicacion
import es.darioerades.notas.datos.COLORES_CARPETA
import es.darioerades.notas.datos.Documento
import es.darioerades.notas.datos.Fondo
import es.darioerades.notas.datos.Pagina
import es.darioerades.notas.datos.Repositorio
import es.darioerades.notas.datos.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

data class ProgresoImportacion(
    val fase: String,
    val hecho: Long,
    val total: Long,
    val terminado: Boolean = false,
    val error: String? = null,
)

class ImportadorSquid(private val app: Aplicacion) {
    private val _progreso = MutableStateFlow<ProgresoImportacion?>(null)
    val progreso: StateFlow<ProgresoImportacion?> = _progreso

    private data class CarpetaSquid(val nombre: String, val padre: String?, val creada: Long)
    private data class NotaSquid(val id: String, val nombre: String, val padre: String?, val creada: Long, val modificada: Long)
    private data class PaginaBase(val nota: String, val numero: Int, val documento: String?)
    private class Base(val carpetas: Map<String, CarpetaSquid>, val notas: Map<String, NotaSquid>, val paginas: Map<String, PaginaBase>)

    private class Contador(entrada: InputStream, private val alLeer: (Long) -> Unit) : FilterInputStream(entrada) {
        private var leidos = 0L
        override fun read(): Int = super.read().also { if (it >= 0) alLeer(++leidos) }
        override fun read(b: ByteArray, desde: Int, largo: Int): Int =
            super.read(b, desde, largo).also { if (it > 0) { leidos += it; alLeer(leidos) } }
    }

    val importando get() = _progreso.value?.terminado == false

    fun importar(uri: Uri, subirALaNube: Boolean) {
        if (importando) return
        val repositorio = app.repositorio
        _progreso.value = ProgresoImportacion("Preparando", 0, 0)
        app.alcance.launch {
            val temporal = File(app.cacheDir, "squid").apply { deleteRecursively(); mkdirs() }
            try {
                ejecutar(uri, repositorio, temporal, subirALaNube)
            } catch (e: Exception) {
                _progreso.value = ProgresoImportacion("Error", 0, 0, terminado = true, error = e.message ?: e.toString())
            } finally {
                temporal.deleteRecursively()
            }
        }
    }

    private fun tamano(uri: Uri) = app.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
        if (it.moveToFirst()) it.getLong(0) else 0L
    } ?: 0L

    private fun ejecutar(uri: Uri, repo: Repositorio, temporal: File, subir: Boolean) {
        val total = tamano(uri)
        var base: Base? = null
        val paginasPorNota = HashMap<String, MutableList<Pair<Int, File>>>()
        val adjuntos = app.renderizador.adjuntos
        var ultimoAviso = 0L

        val entrada = app.contentResolver.openInputStream(uri) ?: error("No se pudo abrir el archivo")
        ZipInputStream(Contador(entrada.buffered(1 shl 16)) { leidos ->
            if (leidos - ultimoAviso > 2_000_000) {
                ultimoAviso = leidos
                _progreso.value = ProgresoImportacion("Leyendo la copia", leidos, total)
            }
        }).use { zip ->
            while (true) {
                val archivo = zip.nextEntry ?: break
                if (archivo.isDirectory) continue
                val nombre = archivo.name
                val final = nombre.substringAfterLast('/')
                when {
                    nombre == "papyrus.db" -> {
                        val copia = File(temporal, "papyrus.db")
                        copia.outputStream().use { zip.copyTo(it) }
                        base = leerBase(copia)
                    }
                    nombre.startsWith("data/docs/") -> copiarAdjunto(zip, adjuntos.archivo("$final.pdf"))
                    nombre.startsWith("data/imgs/") -> copiarAdjunto(zip, adjuntos.archivo("$final.img"))
                    nombre.startsWith("data/pages/") && nombre.endsWith(".page") -> {
                        val datos = base ?: error("La copia no tiene la base de datos antes de las páginas")
                        val info = datos.paginas[final.removeSuffix(".page")] ?: continue
                        val convertida = ConversorSquid.pagina(zip.readBytes(), info.documento)
                        val destino = File(temporal, final)
                        destino.writeText(json.encodeToString(PaginaSquid.serializer(), convertida))
                        paginasPorNota.getOrPut(info.nota) { mutableListOf() }.add(info.numero to destino)
                    }
                }
            }
        }

        val datos = base ?: error("No es una copia de Squid: falta papyrus.db")
        val raiz = repo.carpetaHija("Squid", null) ?: repo.crearCarpeta("Squid", null, COLORES_CARPETA[3])
        val carpetas = HashMap<String, String>()
        fun carpetaDe(idSquid: String?, profundidad: Int = 0): String {
            val carpeta = idSquid?.let { datos.carpetas[it] }
            if (carpeta == null || profundidad > 30) return raiz.id
            carpetas[idSquid]?.let { return it }
            val padre = carpetaDe(carpeta.padre, profundidad + 1)
            val id = (repo.carpetaHija(carpeta.nombre, padre) ?: repo.crearCarpeta(carpeta.nombre, padre, raiz.color)).id
            carpetas[idSquid] = id
            return id
        }
        datos.carpetas.keys.forEach { carpetaDe(it) }

        val notas = datos.notas.values.filter { !repo.existeOrigen("squid:${it.id}") }
        var creadas = 0
        notas.forEachIndexed { i, nota ->
            _progreso.value = ProgresoImportacion("Creando notas", i.toLong(), notas.size.toLong())
            val archivos = paginasPorNota[nota.id].orEmpty().sortedBy { it.first }
            val paginas = archivos.map { json.decodeFromString(PaginaSquid.serializer(), it.second.readText()) }
            archivos.forEach { it.second.delete() }
            val primera = paginas.firstOrNull()?.pagina ?: Pagina()
            val documento = Documento(
                paginas = paginas.map { p ->
                    if (p.pagina.ancho == primera.ancho && p.pagina.alto == primera.alto) p.pagina.copy(ancho = 0f, alto = 0f) else p.pagina
                }.ifEmpty { listOf(Pagina()) },
                fondo = if (paginas.count { it.rayada } * 2 > paginas.size) Fondo.RAYAS else Fondo.BLANCO,
                ancho = primera.ancho.takeIf { it > 0f } ?: Documento().ancho,
                alto = primera.alto.takeIf { it > 0f } ?: Documento().alto,
            )
            repo.importarNota(
                carpetaDe(nota.padre), nota.nombre.ifBlank { "Sin título" }, raiz.color,
                nota.creada, nota.modificada, documento, "squid:${nota.id}", subir,
            )
            creadas++
        }
        _progreso.value = ProgresoImportacion(
            "Importadas $creadas notas" + if (notas.size < datos.notas.size) " (${datos.notas.size - notas.size} ya estaban)" else "",
            1, 1, terminado = true,
        )
    }

    private fun copiarAdjunto(zip: ZipInputStream, destino: File) {
        if (destino.exists() && destino.length() > 0) return
        val parcial = File(destino.path + ".parcial")
        parcial.outputStream().use { zip.copyTo(it) }
        parcial.renameTo(destino)
    }

    private fun leerBase(archivo: File): Base {
        val db = SQLiteDatabase.openDatabase(archivo.path, null, SQLiteDatabase.OPEN_READONLY)
        db.use {
            val vivo = "(trashed IS NULL OR trashed = 0)"
            val carpetas = HashMap<String, CarpetaSquid>()
            it.rawQuery("SELECT id, name, created, parentId FROM folder WHERE $vivo", null).use { c ->
                while (c.moveToNext()) carpetas[c.getString(0)] = CarpetaSquid(c.getString(1), c.getString(3), c.getLong(2))
            }
            val notas = HashMap<String, NotaSquid>()
            it.rawQuery("SELECT id, name, created, modified, parentId FROM note WHERE $vivo", null).use { c ->
                while (c.moveToNext()) notas[c.getString(0)] = NotaSquid(c.getString(0), c.getString(1), c.getString(4), c.getLong(2), c.getLong(3))
            }
            val paginas = HashMap<String, PaginaBase>()
            it.rawQuery("SELECT id, noteId, pageNum, documentId FROM page", null).use { c ->
                while (c.moveToNext()) {
                    if (c.getString(1) in notas) paginas[c.getString(0)] = PaginaBase(c.getString(1), c.getInt(2), c.getString(3))
                }
            }
            return Base(carpetas, notas, paginas)
        }
    }
}
