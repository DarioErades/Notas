package es.darioerades.notas.nube

import android.graphics.Color
import android.graphics.RectF
import es.darioerades.notas.Aplicacion
import es.darioerades.notas.datos.COLORES_CARPETA
import es.darioerades.notas.datos.COLORES_PROCESOS
import es.darioerades.notas.datos.Documento
import es.darioerades.notas.datos.Fondo
import es.darioerades.notas.datos.Herramienta
import es.darioerades.notas.datos.Imagen
import es.darioerades.notas.datos.Pagina
import es.darioerades.notas.datos.Repositorio
import es.darioerades.notas.datos.Tabla
import es.darioerades.notas.datos.Texto
import es.darioerades.notas.datos.TipoDocumento
import es.darioerades.notas.datos.Trazo
import es.darioerades.notas.datos.TipoFigura
import es.darioerades.notas.datos.TipoTabla
import es.darioerades.notas.lienzo.Geometria
import es.darioerades.notas.lienzo.Renderizador
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

sealed interface EstadoNube {
    data object Desactivada : EstadoNube
    data object AlDia : EstadoNube
    data object Subiendo : EstadoNube
    data class Error(val mensaje: String) : EstadoNube
}

sealed interface ContenidoAdicion {
    data class DeTexto(val texto: Texto) : ContenidoAdicion
    data class DeImagen(val imagen: Imagen, val tablas: List<Tabla> = emptyList()) : ContenidoAdicion
    data class DeTrazo(val trazo: Trazo) : ContenidoAdicion
    data class DeTabla(val tabla: Tabla) : ContenidoAdicion
}

private fun tablaPedida(p: TablaPedida, x: Float, y: Float, color: Int, renderizador: Renderizador): Tabla? {
    val columnas = p.celdas.maxOfOrNull { it.size } ?: return null
    if (columnas == 0) return null
    val celdas = p.celdas.map { fila -> List(columnas) { fila.getOrElse(it) { "" } } }
    val anchos = p.anchos?.takeIf { it.size == columnas } ?: List(columnas) { c ->
        val medido = celdas.maxOf { renderizador.medirAncho(it[c], p.altoFila * 0.5f, "sans") } + p.altoFila * 0.5f
        when (p.tipo) {
            TipoTabla.PROCESOS -> if (c < p.fijas) maxOf(p.altoFila * 1.44f, medido) else p.altoFila
            TipoTabla.VERDAD -> maxOf(if (c < p.fijas) p.altoFila * 1.4f else p.altoFila * 2.6f, medido)
            TipoTabla.LIBRE -> maxOf(p.anchoCelda ?: (p.altoFila * 2), medido)
        }
    }
    val colores = p.colores.mapIndexed { i, c -> colorDe(c) ?: COLORES_PROCESOS[i % COLORES_PROCESOS.size] }
    return Tabla(p.tipo, x, y, celdas, anchos, p.altoFila, color, fijas = p.fijas, cabecera = p.cabecera, colores = colores)
}

private fun colorDe(hex: String?) = hex?.let { runCatching { Color.parseColor(it) }.getOrNull() }

private const val TINTA_TABLA = 0xFF1D1D1F.toInt()

private fun colocar(c: TablaColocada, origenX: Float, origenY: Float, renderizador: Renderizador): Tabla? =
    tablaPedida(c.tabla, origenX + c.x, origenY + c.y, TINTA_TABLA, renderizador)?.let { it.transformado(it.x, it.y, c.ancho / it.ancho, 0f, 0f) }

/** Calcula el Texto, la Imagen o el Trazo de una adición: en la posición y el tamaño que se hayan
 * pedido, o si no debajo de lo último que haya en esa página; null si faltan datos. Lo usan tanto
 * la sincronización en segundo plano (documento en disco) como el editor si la nota está abierta
 * (documento en memoria), cada uno decide cómo aplicarlo (guardar en disco, o
 * lienzo.insertarTexto/insertarImagenEn/insertarTrazo para que entre en el historial de deshacer
 * y el autoguardado). */
fun construirContenidoAdicion(documento: Documento, indice: Int, adicion: Adicion, renderizador: Renderizador): ContenidoAdicion? {
    val pagina = documento.paginas[indice]
    val ancho = documento.anchoDe(pagina)
    val margen = ancho * 0.06f
    val limites = pagina.trazos.map { it.limites } +
        pagina.textos.map { renderizador.limitesTexto(it) } +
        pagina.imagenes.map { RectF(it.x, it.y, it.x + it.ancho, it.y + it.alto) } +
        pagina.tablas.map { it.limites }
    val yPorDefecto = (limites.maxOfOrNull { it.bottom } ?: 0f) + margen
    val x = adicion.x ?: margen
    val y = adicion.y ?: yPorDefecto
    val color = runCatching { Color.parseColor(adicion.color ?: "#000000") }.getOrDefault(Color.BLACK)
    return when (adicion.tipo) {
        "imagen" -> {
            val datos = adicion.datos ?: return null
            val bytes = Base64.getDecoder().decode(datos)
            val extension = if (adicion.mimeType == "image/jpeg") ".jpg" else ".png"
            val (archivo, tamanoPx) = renderizador.adjuntos.guardarBytes(bytes, extension)
            val (anchoImagen, altoImagen) = when {
                adicion.ancho != null && adicion.alto != null -> adicion.ancho to adicion.alto
                adicion.ancho != null -> adicion.ancho to adicion.ancho * tamanoPx.height / tamanoPx.width
                adicion.alto != null -> adicion.alto * tamanoPx.width / tamanoPx.height to adicion.alto
                else -> {
                    val anchoMaximo = ancho - margen * 2
                    val factor = if (tamanoPx.width > anchoMaximo) anchoMaximo / tamanoPx.width else 1f
                    tamanoPx.width * factor to tamanoPx.height * factor
                }
            }
            ContenidoAdicion.DeImagen(
                Imagen(archivo, x, y, anchoImagen, altoImagen, matematica = adicion.borrable),
                adicion.tablas.mapNotNull { colocar(it, x, y, renderizador) },
            )
        }
        "figura" -> {
            val tipo = adicion.figura?.let { nombre -> runCatching { TipoFigura.valueOf(nombre.uppercase()) }.getOrNull() } ?: return null
            val x1 = adicion.x1 ?: (x + ancho * 0.25f)
            val y1 = adicion.y1 ?: (y + ancho * 0.25f)
            val grosor = adicion.grosor ?: 6f
            ContenidoAdicion.DeTrazo(Geometria.trazoFigura(Herramienta.FIGURA, color, grosor, Geometria.parametros(tipo, x, y, x1, y1)))
        }
        "tabla" -> {
            val tabla = adicion.tabla?.let { tablaPedida(it, x, y, color, renderizador) } ?: return null
            ContenidoAdicion.DeTabla(if (documento.esPizarra) tabla else tabla.ajustada((ancho - x - margen / 2).coerceAtLeast(200f)))
        }
        "trazo" -> {
            val plano = adicion.puntos?.takeIf { it.size >= 4 && it.size % 2 == 0 } ?: return null
            val grosor = adicion.grosor ?: 6f
            val puntos = FloatArray(plano.size / 2 * 4)
            for (i in 0 until plano.size / 2) {
                puntos[i * 4] = plano[i * 2]
                puntos[i * 4 + 1] = plano[i * 2 + 1]
                puntos[i * 4 + 2] = 1f
            }
            ContenidoAdicion.DeTrazo(Trazo(Herramienta.FIGURA, color, grosor, puntos))
        }
        else -> {
            val contenido = adicion.contenido?.takeIf { it.isNotBlank() } ?: return null
            val tamanoPorDefecto = pagina.textos.map { it.tamano }.average().takeIf { !it.isNaN() }?.toFloat() ?: 35f
            val anchoTexto = adicion.ancho ?: (ancho - margen * 2).coerceAtLeast(200f)
            ContenidoAdicion.DeTexto(Texto(contenido, x, y, anchoTexto, adicion.tamano ?: tamanoPorDefecto, color, "sans"))
        }
    }
}

class Sincronizador(private val app: Aplicacion, private val repositorio: Repositorio, usuario: String) {
    val cliente = ClienteServidor(app.ajustes, usuario)
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val enEspera = ConcurrentHashMap<String, Job>()
    private val primeraEspera = ConcurrentHashMap<String, Long>()
    private val cerrojos = ConcurrentHashMap<String, Mutex>()
    private val huellasSubidas = ConcurrentHashMap<String, List<Int>>()
    private val textosReconocidos = ConcurrentHashMap<Int, String>()
    private val activos = AtomicInteger(0)
    private val _estado = MutableStateFlow<EstadoNube>(if (cliente.configurado) EstadoNube.AlDia else EstadoNube.Desactivada)
    val estado: StateFlow<EstadoNube> = _estado
    private var trabajoPeriodico: Job? = null
    private var trabajoSubida: Job? = null

    // Como mucho 3 notas subiendo a la vez: sin este límite, una importación grande (por ejemplo
    // de Squid) lanzaba una subida por cada nota a la vez —cientos a la vez—, cada una reconociendo
    // escritura y renderizando páginas, y eso es lo que iba "fatal" (se ralentizaba o se colgaba)
    private val cupoSubida = Semaphore(3)

    /** Notas ya sincronizadas y total, para mostrar el progreso al importar o subir todo de golpe */
    val progreso: StateFlow<Pair<Int, Int>> = repositorio.biblioteca
        .map { b -> b.notas.count { !it.pendiente } to b.notas.size }
        .stateIn(alcance, SharingStarted.Eagerly, 0 to 0)

    // Id de la nota abierta en el editor ahora mismo, si hay una: mientras lo esté, las adiciones
    // que le lleguen no se aplican aquí (se perderían al siguiente autoguardado del editor), las
    // recoge y pinta el propio editor en vivo. Lo fija/limpia PantallaEditor.
    var notaAbierta: String? = null

    fun sincronizarPendientes() {
        comprobarNovedades()
        reprogramarPeriodico()
        reprogramarSubida()
        alcance.launch {
            repositorio.biblioteca.collect { biblioteca ->
                if (app.ajustes.actual.intervaloSubidaMin == 0) {
                    biblioteca.notas.filter { it.pendiente }.forEach { programar(it.id) }
                }
            }
        }
    }

    /** Ajustes → nube activada o desactivada: al desactivarla se cancela lo que esperaba para subirse y al activarla se pone al día */
    fun alCambiarNube() {
        if (cliente.configurado) {
            _estado.value = EstadoNube.AlDia
            comprobarNovedades()
            subirPendientes()
        } else {
            enEspera.values.forEach { it.cancel() }
            enEspera.clear()
            primeraEspera.clear()
            _estado.value = EstadoNube.Desactivada
        }
    }

    /** Sube ya todo lo que falta (botón de la nube, salir de una nota, cerrar la app…) sea cual sea el intervalo elegido */
    fun subirPendientes() {
        repositorio.biblioteca.value.notas.filter { it.pendiente }.forEach { programar(it.id, 0) }
    }

    /** Ajustes → intervalo de subida cambiado: con "al momento" sube lo pendiente y si no reprograma el temporizador */
    fun reprogramarSubida() {
        trabajoSubida?.cancel()
        val minutos = app.ajustes.actual.intervaloSubidaMin
        if (minutos == 0) subirPendientes()
        if (minutos <= 0) return
        trabajoSubida = alcance.launch {
            while (true) {
                delay(minutos * 60_000L)
                subirPendientes()
            }
        }
    }

    /** Ajustes → intervalo de sincronización cambiado: reprograma el temporizador con el nuevo valor */
    fun reprogramarPeriodico() {
        trabajoPeriodico?.cancel()
        val minutos = app.ajustes.actual.intervaloSincronizacionMin
        if (minutos <= 0) return
        trabajoPeriodico = alcance.launch {
            while (true) {
                delay(minutos * 60_000L)
                comprobarNovedades()
            }
        }
    }

    /** Borrados y contenido añadido desde fuera (visor web, MCP): se puede llamar varias veces,
     * por ejemplo cada vez que se vuelve a la biblioteca, sin suscribirse otra vez a nada */
    fun comprobarNovedades() {
        alcance.launch { comprobarBorradas() }
        // Primero las notas nuevas: lo añadido o pegado en ellas no se puede aplicar hasta que existen
        alcance.launch {
            comprobarNuevas()
            launch { comprobarAdiciones() }
            launch { comprobarApuntes() }
        }
    }

    /** Para el botón de sincronizar a mano: igual que comprobarNovedades() pero esperando el resultado */
    suspend fun sincronizarAhora() {
        comprobarBorradas()
        comprobarNuevas()
        comprobarAdiciones()
        comprobarApuntes()
    }

    // Notas eliminadas desde el visor web (u otro dispositivo): se borran también aquí al abrir la app
    private suspend fun comprobarBorradas() {
        if (!cliente.configurado) return
        val borradas = runCatching { cliente.listarBorradas() }.getOrNull() ?: return
        borradas.forEach { id ->
            enEspera.remove(id)?.cancel()
            if (repositorio.nota(id) != null) repositorio.borrarNota(id)
        }
    }

    // Contenido pedido añadir a una nota desde fuera (por ejemplo, Claude por MCP): se pinta
    // debajo de lo último que haya en la página indicada la próxima vez que se abre la app. La
    // nota abierta ahora mismo (si hay una) se salta: la aplica en vivo el propio editor.
    private suspend fun comprobarAdiciones() {
        if (!cliente.configurado) return
        val adiciones = runCatching { cliente.listarAdiciones() }.getOrNull() ?: return
        adiciones.filter { it.notaId != notaAbierta }.forEach { adicion ->
            runCatching { aplicarAdicion(adicion) }
            runCatching { cliente.confirmarAdicion(adicion.adicionId) }
        }
    }

    private fun aplicarAdicion(adicion: Adicion) {
        if (repositorio.nota(adicion.notaId) == null) return
        val documento = repositorio.leerDocumento(adicion.notaId)
        var paginas = documento.paginas
        val objetivo = (adicion.pagina ?: paginas.size).coerceAtLeast(1)
        while (paginas.size < objetivo) paginas = paginas + if (documento.esPizarra) Pagina() else Pagina(ancho = documento.ancho, alto = documento.alto)
        val indice = (objetivo - 1).coerceIn(0, paginas.lastIndex)
        val doc = documento.copy(paginas = paginas)
        // Página en blanco (MCP crear_paginas_pizarra): basta con que exista
        if (adicion.tipo == "pagina") {
            if (paginas.size > documento.paginas.size) repositorio.guardarDocumento(adicion.notaId, doc)
            return
        }
        val contenido = construirContenidoAdicion(doc, indice, adicion, app.renderizador) ?: return
        val pagina = paginas[indice]
        val nueva = when (contenido) {
            is ContenidoAdicion.DeTexto -> pagina.copy(textos = pagina.textos + contenido.texto)
            is ContenidoAdicion.DeImagen -> pagina.copy(imagenes = pagina.imagenes + contenido.imagen, tablas = pagina.tablas + contenido.tablas)
            is ContenidoAdicion.DeTrazo -> pagina.copy(trazos = pagina.trazos + contenido.trazo)
            is ContenidoAdicion.DeTabla -> pagina.copy(tablas = pagina.tablas + contenido.tabla)
        }
        val nuevoDocumento = doc.copy(paginas = paginas.toMutableList().apply { set(indice, nueva) })
        repositorio.guardarDocumento(adicion.notaId, nuevoDocumento)
    }

    // Apuntes maquetados por Claude (MCP crear_apuntes): llegan como PDF y se crean como una nota con
    // el PDF de fondo para escribir encima, o se añaden al final de la nota indicada si no está
    // abierta (si lo está, esperan a la próxima comprobación). Con cerrojo y origen "apunte:<id>" para
    // no crear la misma nota dos veces si se comprueba a la vez desde dos sitios.
    private val cerrojoApuntes = Mutex()

    private suspend fun comprobarApuntes() = cerrojoApuntes.withLock {
        if (!cliente.configurado) return@withLock
        val apuntes = runCatching { cliente.listarApuntes() }.getOrNull() ?: return@withLock
        apuntes.filter { it.notaId == null || it.notaId != notaAbierta }.forEach { apunte ->
            runCatching { aplicarApunte(apunte) }
                .onSuccess { runCatching { cliente.confirmarApunte(apunte.apunteId) } }
                .onFailure { e -> runCatching { cliente.informarErrorApunte(apunte.apunteId, e.toString()) } }
        }
    }

    private fun aplicarApunte(apunte: ApuntePendiente) {
        val origen = "apunte:${apunte.apunteId}"
        if (repositorio.existeOrigen(origen)) return
        val paginas = app.renderizador.adjuntos.importarPdf(cliente.descargarApunte(apunte.apunteId)).mapIndexed { i, pagina ->
            pagina.copy(tablas = apunte.tablas.filter { it.pagina == i + 1 }.mapNotNull { colocar(it, 0f, 0f, app.renderizador) })
        }
        if (paginas.isEmpty()) return
        val destino = apunte.notaId?.let { repositorio.nota(it) }?.let { repositorio.leerDocumento(it.id) }
        if (apunte.notaId != null && destino != null && !destino.esPizarra) {
            val previas = destino.paginas.let { if (it.size > 1 && it.last().vacia) it.dropLast(1) else it }
            repositorio.guardarDocumento(apunte.notaId, destino.copy(paginas = previas + paginas))
            return
        }
        val carpetaId = carpetaDeRuta(apunte.carpeta)
        val primera = paginas.first()
        val documento = Documento(
            paginas = paginas.map { if (it.ancho == primera.ancho && it.alto == primera.alto) it.copy(ancho = 0f, alto = 0f) else it },
            fondo = Fondo.BLANCO,
            ancho = primera.ancho,
            alto = primera.alto,
        )
        val ahora = System.currentTimeMillis()
        repositorio.importarNota(carpetaId, apunte.titulo.ifBlank { "Apuntes" }, COLORES_CARPETA[2], ahora, ahora, documento, origen, subir = true)
    }

    private fun carpetaDeRuta(ruta: List<String>): String? {
        var carpetaId: String? = null
        for (nombre in ruta) {
            carpetaId = (repositorio.carpetaHija(nombre, carpetaId) ?: repositorio.crearCarpeta(nombre, carpetaId, COLORES_CARPETA[2])).id
        }
        return carpetaId
    }

    // Pizarras creadas por Claude (MCP crear_pizarra): el servidor ya ha reservado el id, que Claude
    // puede haber usado para añadirles contenido, así que se crean con ese mismo id
    private val cerrojoNuevas = Mutex()

    private suspend fun comprobarNuevas() = cerrojoNuevas.withLock {
        if (!cliente.configurado) return@withLock
        val nuevas = runCatching { cliente.listarNuevas() }.getOrNull() ?: return@withLock
        nuevas.forEach { nueva ->
            runCatching {
                if (repositorio.nota(nueva.notaId) == null) {
                    val tipo = if (nueva.tipo == "bloc") TipoDocumento.BLOC else TipoDocumento.PIZARRA
                    val fondo = Fondo.entries.find { it.name.equals(nueva.fondo, ignoreCase = true) } ?: Fondo.BLANCO
                    val ahora = System.currentTimeMillis()
                    repositorio.importarNota(
                        carpetaDeRuta(nueva.carpeta), nueva.titulo.ifBlank { "Pizarra" }, COLORES_CARPETA[2], ahora, ahora,
                        Documento(fondo = fondo, tipo = tipo), "mcp:${nueva.notaId}", subir = true, id = nueva.notaId,
                    )
                }
            }.onSuccess { runCatching { cliente.confirmarNueva(nueva.notaId) } }
        }
    }

    fun detener() = alcance.cancel()

    fun subirTodo() {
        huellasSubidas.clear()
        repositorio.biblioteca.value.notas.forEach { programar(it.id, 0) }
    }

    private fun programar(id: String, retraso: Long = 900) {
        if (!cliente.configurado) {
            _estado.value = EstadoNube.Desactivada
            return
        }
        val ahora = System.currentTimeMillis()
        // Si se escribe sin pausa, se sube igualmente cada pocos segundos
        val espera = if (ahora - primeraEspera.getOrPut(id) { ahora } > 4000) 0 else retraso
        enEspera.remove(id)?.cancel()
        enEspera[id] = alcance.launch {
            delay(espera)
            enEspera.remove(id)
            primeraEspera.remove(id)
            subirConReintentos(id)
        }
    }

    fun borrar(ids: List<String>) {
        if (!cliente.configurado) return
        ids.forEach { id ->
            enEspera.remove(id)?.cancel()
            alcance.launch { reintentar { cliente.borrar(id) } }
        }
    }

    private suspend fun reintentar(accion: suspend () -> Unit) {
        var pausa = 3000L
        while (true) {
            if (!cliente.configurado) return
            try {
                accion()
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _estado.value = EstadoNube.Error(e.message ?: "Sin conexión")
                delay(pausa)
                pausa = min(pausa * 2, 120_000)
            }
        }
    }

    private suspend fun subirConReintentos(id: String) = cupoSubida.withPermit {
        reintentar {
            activos.incrementAndGet()
            _estado.value = EstadoNube.Subiendo
            try {
                subir(id)
            } finally {
                if (activos.decrementAndGet() == 0 && _estado.value == EstadoNube.Subiendo) _estado.value = EstadoNube.AlDia
            }
        }
    }

    private suspend fun subir(id: String) = cerrojos.getOrPut(id) { Mutex() }.withLock {
        val nota = repositorio.nota(id) ?: return@withLock
        // Solo ha cambiado el título o la carpeta: se actualiza ese dato sin volver a dibujar ni subir las páginas
        if (nota.sincronizada > 0 && nota.sincronizada >= nota.modificada) {
            val ruta = repositorio.ruta(nota.carpetaId).map { it.nombre }
            if (cliente.actualizarMeta(id, CambiosMeta(nota.titulo, ruta, nota.carpetaId, maxOf(nota.modificada, nota.metaModificada)))) {
                repositorio.marcarMetaSincronizada(id, nota.metaModificada)
                return@withLock
            }
        }
        val documento = app.leerDocumento(id, repositorio)
        // La hoja libre del final solo se añade sola en los blocs: en una pizarra, una página vacía es a propósito
        val paginas = documento.paginas.let { if (!documento.esPizarra && it.size > 1 && it.last().vacia) it.dropLast(1) else it }
        val huellas = paginas.map { 31 * (31 * it.huella() + documento.ancho.hashCode()) + documento.alto.hashCode() + documento.fondo.ordinal }
        val anteriores = huellasSubidas[id].orEmpty()
        paginas.indices.forEach { i ->
            if (anteriores.getOrNull(i) != huellas[i]) {
                val (imagen, jpeg) = app.renderizador.exportarPagina(documento, i)
                cliente.subirPagina(id, i + 1, imagen, jpeg)
            }
        }
        val textos = paginas.mapIndexed { i, pagina ->
            textosReconocidos[huellas[i]] ?: run {
                val manuscrito = if (app.ajustes.actual.reconocerAlSincronizar) app.reconocedor.reconocer(pagina.trazos) else ""
                val texto = (listOfNotNull(manuscrito) + pagina.textos.map { it.contenido } + pagina.tablas.map { it.comoTexto() }).filter { it.isNotBlank() }.joinToString("\n")
                if (manuscrito != null) textosReconocidos[huellas[i]] = texto
                texto
            }
        }
        val ruta = repositorio.ruta(nota.carpetaId).map { it.nombre }
        cliente.subirMeta(id, MetaNota(nota.titulo, ruta, nota.carpetaId, nota.modificada, paginas.size, textos.map(::PaginaMeta), documento.tipo.name.lowercase()))
        huellasSubidas[id] = huellas
        repositorio.marcarSincronizada(id, nota.modificada, nota.metaModificada)
    }
}
