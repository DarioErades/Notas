package es.darioerades.notas.datos

import es.darioerades.notas.BuildConfig
import java.security.MessageDigest

data class Usuario(val id: String, val nombre: String, val color: Int, private val hashPin: String) {
    fun pinCorrecto(pin: String) = hashPin(id, pin) == hashPin
}

private fun hashPin(id: String, pin: String) = MessageDigest.getInstance("SHA-256")
    .digest("notas:$id:$pin".toByteArray())
    .joinToString("") { "%02x".format(it) }

// Vienen de "usuarios" en notas.properties: id:Nombre:RRGGBB:hash, separados por comas
val USUARIOS = BuildConfig.USUARIOS.split(",").map { linea ->
    val (id, nombre, color, hash) = linea.trim().split(":")
    Usuario(id, nombre, 0xFF000000.toInt() or color.toInt(16), hash)
}
