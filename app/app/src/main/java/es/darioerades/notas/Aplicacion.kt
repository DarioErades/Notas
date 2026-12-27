package es.darioerades.notas

import android.app.Application
import es.darioerades.notas.datos.Ajustes
import es.darioerades.notas.datos.Documento
import es.darioerades.notas.datos.Repositorio
import es.darioerades.notas.datos.USUARIOS
import es.darioerades.notas.datos.Usuario
import es.darioerades.notas.importar.ImportadorNube
import es.darioerades.notas.importar.ImportadorSquid
import es.darioerades.notas.lienzo.Adjuntos
import es.darioerades.notas.lienzo.Renderizador
import es.darioerades.notas.nube.Actualizador
import es.darioerades.notas.nube.Reconocedor
import es.darioerades.notas.nube.Sincronizador
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class Aplicacion : Application() {
    lateinit var ajustes: Ajustes
    lateinit var renderizador: Renderizador
    lateinit var reconocedor: Reconocedor
    lateinit var actualizador: Actualizador

    // Dependen del usuario con sesión abierta
    lateinit var repositorio: Repositorio
    lateinit var sincronizador: Sincronizador

    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val importador by lazy { ImportadorSquid(this) }
    val importadorNube by lazy { ImportadorNube(this) }
    private val porGuardar = ConcurrentHashMap<String, Documento>()
    private val sesion by lazy { getSharedPreferences("sesion", MODE_PRIVATE) }
    private val _usuario = MutableStateFlow<Usuario?>(null)
    val usuario: StateFlow<Usuario?> = _usuario

    override fun onCreate() {
        super.onCreate()
        ajustes = Ajustes(this)
        renderizador = Renderizador(this, Adjuntos(this))
        reconocedor = Reconocedor(ajustes)
        actualizador = Actualizador(ajustes)
        USUARIOS.find { it.id == sesion.getString("usuario", null) }?.let(::abrirSesion)
        reconocedor.prepararEnSegundoPlano()
    }

    fun iniciarSesion(usuario: Usuario, pin: String): Boolean {
        if (!usuario.pinCorrecto(pin)) return false
        sesion.edit().putString("usuario", usuario.id).apply()
        abrirSesion(usuario)
        return true
    }

    fun cerrarSesion() {
        sesion.edit().remove("usuario").apply()
        _usuario.value = null
    }

    private fun abrirSesion(usuario: Usuario) {
        if (::sincronizador.isInitialized) sincronizador.detener()
        repositorio = Repositorio(this, usuario.id)
        sincronizador = Sincronizador(this, repositorio, usuario.id)
        sincronizador.sincronizarPendientes()
        _usuario.value = usuario
    }

    // Agrupa los guardados seguidos; sobrevive a salir del editor
    fun guardar(id: String, documento: Documento) {
        val repo = repositorio
        if (porGuardar.put(id, documento) != null) return
        alcance.launch {
            delay(300)
            porGuardar.remove(id)?.let { repo.guardarDocumento(id, it) }
        }
    }

    fun leerDocumento(id: String, repo: Repositorio = repositorio) = porGuardar[id] ?: repo.leerDocumento(id)
}
