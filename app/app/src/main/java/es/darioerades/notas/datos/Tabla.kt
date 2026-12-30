package es.darioerades.notas.datos

import android.graphics.RectF
import kotlinx.serialization.Serializable

/** LIBRE: se escribe a mano. VERDAD y PROCESOS (planificación de CPU): además sus celdas se rellenan tocándolas */
@Serializable
enum class TipoTabla { LIBRE, VERDAD, PROCESOS }

const val ESPERA = "–"
const val ENTRADA_SALIDA = "E/S"

/** Un color por proceso, en orden; los mismos que src/tablas.js */
val COLORES_PROCESOS = listOf(0x3B6FE0, 0xE0663B, 0x2E9E6B, 0xD6457F, 0x7C5CD6, 0x1594A8, 0xC98A12, 0x6B7280).map { it or 0xFF000000.toInt() }
const val MAX_VARIABLES = 4

/** celdas incluye la fila de cabecera; fijas = columnas de datos a la izquierda, que no se rellenan tocando */
@Serializable
data class Tabla(
    val tipo: TipoTabla,
    val x: Float,
    val y: Float,
    val celdas: List<List<String>>,
    val anchos: List<Float>,
    val altoFila: Float,
    val color: Int = 0xFF1D1D1F.toInt(),
    val grosor: Float = 2f,
    val fijas: Int = 0,
    val cabecera: Boolean = tipo != TipoTabla.LIBRE,
    // El de cada proceso, si no son los de siempre
    val colores: List<Int> = emptyList(),
) {
    val filas get() = celdas.size
    val columnas get() = anchos.size
    val ancho get() = anchos.sum()
    val alto get() = filas * altoFila
    val limites get() = RectF(x, y, x + ancho, y + alto)

    fun valor(fila: Int, columna: Int) = celdas.getOrNull(fila)?.getOrNull(columna).orEmpty()

    fun celdaEn(px: Float, py: Float): Pair<Int, Int>? {
        if (px < x || py < y) return null
        val fila = ((py - y) / altoFila).toInt()
        var borde = x
        val columna = anchos.indexOfFirst { borde += it; px < borde }
        return if (columna < 0 || fila >= filas) null else fila to columna
    }

    fun rellenable(fila: Int, columna: Int) = tipo != TipoTabla.LIBRE && fila > 0 && columna >= fijas

    /** Lo que va saliendo en una celda al tocarla */
    fun ciclo(fila: Int) = when (tipo) {
        TipoTabla.LIBRE -> listOf("")
        TipoTabla.VERDAD -> listOf("", "V", "F")
        TipoTabla.PROCESOS -> listOf("", valor(fila, 0).ifBlank { "X" }, ESPERA, ENTRADA_SALIDA)
    }

    fun colorProceso(fila: Int) = colores.getOrNull(fila - 1) ?: COLORES_PROCESOS[(fila - 1).coerceAtLeast(0) % COLORES_PROCESOS.size]

    fun siguiente(fila: Int, columna: Int) = ciclo(fila).let { it[(it.indexOf(valor(fila, columna)) + 1) % it.size] }

    fun conValor(fila: Int, columna: Int, valor: String) =
        copy(celdas = celdas.mapIndexed { f, c -> if (f == fila) c.mapIndexed { i, v -> if (i == columna) valor else v } else c })

    val puedeCrecerFilas get() = tipo != TipoTabla.VERDAD

    fun conFila(): Tabla {
        val nueva = MutableList(columnas) { "" }
        if (tipo == TipoTabla.PROCESOS) nueva[0] = nombreProceso(celdas.drop(1).map { it[0] })
        return copy(celdas = celdas + listOf(nueva))
    }

    fun conColumna(): Tabla {
        val titulo = if (tipo == TipoTabla.PROCESOS) (valor(0, columnas - 1).toIntOrNull()?.plus(1) ?: 1).toString() else ""
        return copy(
            celdas = celdas.mapIndexed { f, c -> c + if (f == 0) titulo else "" },
            anchos = anchos + anchos.last(),
        )
    }

    /** Para que Claude lea sin ambigüedad lo rellenado (va con el texto reconocido de la página) */
    fun comoTexto(): String {
        if (celdas.all { fila -> fila.all { it.isBlank() } }) return ""
        val nombre = when (tipo) {
            TipoTabla.LIBRE -> "[Tabla]"
            TipoTabla.VERDAD -> "[Tabla de la verdad]"
            TipoTabla.PROCESOS -> "[Planificación de procesos: letra = ejecuta, $ESPERA = espera, $ENTRADA_SALIDA = entrada/salida]"
        }
        return nombre + celdas.joinToString("") { fila -> "\n| " + fila.joinToString(" | ") { it.ifBlank { " " } } + " |" }
    }

    fun transformado(origenX: Float, origenY: Float, factor: Float, dx: Float, dy: Float) = copy(
        x = (x - origenX) * factor + origenX + dx,
        y = (y - origenY) * factor + origenY + dy,
        anchos = anchos.map { it * factor },
        altoFila = altoFila * factor,
        grosor = grosor * factor,
    )

    /** Más pequeña si no cabe a lo ancho */
    fun ajustada(anchoMaximo: Float) = if (ancho > anchoMaximo) transformado(x, y, anchoMaximo / ancho, 0f, 0f) else this

    companion object {
        private const val ALTO = 50f

        fun libre(filas: Int, columnas: Int, anchoCelda: Float, altoCelda: Float, color: Int, grosor: Float) =
            Tabla(TipoTabla.LIBRE, 0f, 0f, List(filas) { List(columnas) { "" } }, List(columnas) { anchoCelda }, altoCelda, color, grosor)

        /** Todas las combinaciones, de VVV a FFF. Sin fórmulas queda una columna en blanco para el resultado */
        fun verdad(variables: List<String>, formulas: List<String>): Tabla {
            val v = variables.take(MAX_VARIABLES)
            val resultados = formulas.ifEmpty { listOf("") }
            val filas = List(1 shl v.size) { i -> v.indices.map { j -> if (i shr (v.size - 1 - j) and 1 == 0) "V" else "F" } + resultados.map { "" } }
            return Tabla(TipoTabla.VERDAD, 0f, 0f, listOf(v + resultados) + filas, v.map { 70f } + resultados.map { anchoFormula(it) }, ALTO, fijas = v.size)
        }

        fun anchoFormula(formula: String) = (formula.length * 15f + 40f).coerceIn(130f, 420f)

        fun procesos(procesos: List<Proceso>, instantes: Int): Tabla {
            val prioridad = procesos.any { it.prioridad.isNotBlank() }
            val datos = listOfNotNull("Proc.", "Lleg.", if (procesos.any { it.fases.size > 1 }) "CPU-E/S" else "Ráf.", "Prior.".takeIf { prioridad })
            val filas = procesos.map { p -> listOfNotNull(p.nombre, p.llegada, p.fases.joinToString("-"), p.prioridad.takeIf { prioridad }) + List(instantes) { "" } }
            return Tabla(
                TipoTabla.PROCESOS, 0f, 0f, listOf(datos + List(instantes) { "${it + 1}" }) + filas,
                datos.map { if (it == "CPU-E/S") 110f else 72f } + List(instantes) { ALTO }, ALTO, fijas = datos.size,
            )
        }

        fun nombreProceso(usados: List<String>) =
            generateSequence(0) { it + 1 }.map { if (it < 26) "${'A' + it}" else "P$it" }.first { it !in usados }

        /** Unidades de tiempo hasta que acaban todos: es el mismo con cualquier algoritmo que no deje la CPU parada.
         * Con E/S depende del algoritmo, así que se deja sitio de sobra */
        fun duracion(procesos: List<Proceso>): Int = procesos
            .map { (it.llegada.toIntOrNull() ?: 0) to it.fases.sum() }
            .sortedBy { it.first }
            .fold(0) { t, (llegada, total) -> maxOf(t, llegada) + total }
            .coerceAtMost(100)
    }
}

data class Proceso(val nombre: String, val llegada: String = "", val rafaga: String = "", val prioridad: String = "") {
    /** "3,2,4" = 3 de CPU, 2 de E/S y 4 de CPU */
    val fases get() = rafaga.split(',', '.', '-').mapNotNull { it.toIntOrNull() }
}
