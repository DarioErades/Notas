package es.darioerades.notas.nube

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import es.darioerades.notas.BuildConfig
import es.darioerades.notas.datos.Ajustes
import es.darioerades.notas.datos.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class InfoVersion(val versionCode: Int = 0, val versionName: String = "", val notas: String = "")

sealed interface EstadoActualizacion {
    data object Comprobando : EstadoActualizacion
    data class AlDia(val version: String) : EstadoActualizacion
    data class Disponible(val info: InfoVersion) : EstadoActualizacion
    data class Descargando(val hecho: Long, val total: Long) : EstadoActualizacion
    data object ListaParaInstalar : EstadoActualizacion
    data class Error(val mensaje: String) : EstadoActualizacion
}

/** Comprueba si hay una versión más nueva publicada en el servidor y descarga/instala el APK, sin pasar por ninguna tienda. */
class Actualizador(private val ajustes: Ajustes) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val _estado = MutableStateFlow<EstadoActualizacion>(EstadoActualizacion.AlDia(BuildConfig.VERSION_NAME))
    val estado: StateFlow<EstadoActualizacion> = _estado

    val configurado get() = ajustes.actual.servidor.isNotBlank() && ajustes.actual.token.isNotBlank()

    private fun peticion(ruta: String) = Request.Builder()
        .url(ajustes.actual.servidor.trimEnd('/') + "/api/app/" + ruta)
        .header("Authorization", "Bearer ${ajustes.actual.token}")

    /** Llamar en un hilo de fondo */
    fun comprobar() {
        _estado.value = EstadoActualizacion.Comprobando
        try {
            val cuerpo = http.newCall(peticion("version").get().build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                r.body?.string().orEmpty()
            }
            val info = json.decodeFromString(InfoVersion.serializer(), cuerpo)
            _estado.value =
                if (info.versionCode > BuildConfig.VERSION_CODE) EstadoActualizacion.Disponible(info)
                else EstadoActualizacion.AlDia(BuildConfig.VERSION_NAME)
        } catch (e: Exception) {
            _estado.value = EstadoActualizacion.Error(e.message ?: "Sin conexión")
        }
    }

    /** Descarga el APK publicado y abre el instalador del sistema. Llamar en un hilo de fondo. */
    fun descargarEInstalar(contexto: Context) {
        val archivo = File(contexto.cacheDir, "actualizacion.apk")
        try {
            http.newCall(peticion("apk").get().build()).execute().use { respuesta ->
                if (!respuesta.isSuccessful) throw IOException("HTTP ${respuesta.code}")
                val cuerpo = respuesta.body ?: throw IOException("Sin contenido")
                val total = cuerpo.contentLength()
                cuerpo.byteStream().use { entrada ->
                    archivo.outputStream().use { salida ->
                        val buffer = ByteArray(64 * 1024)
                        var hecho = 0L
                        while (true) {
                            val leidos = entrada.read(buffer)
                            if (leidos < 0) break
                            salida.write(buffer, 0, leidos)
                            hecho += leidos
                            _estado.value = EstadoActualizacion.Descargando(hecho, total)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            _estado.value = EstadoActualizacion.Error(e.message ?: "Sin conexión")
            return
        }

        if (!contexto.packageManager.canRequestPackageInstalls()) {
            _estado.value = EstadoActualizacion.Error("Antes tienes que permitir instalar apps de origen desconocido para Notas")
            contexto.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${contexto.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }

        val uri = FileProvider.getUriForFile(contexto, "${contexto.packageName}.fileprovider", archivo)
        contexto.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        _estado.value = EstadoActualizacion.ListaParaInstalar
    }
}
