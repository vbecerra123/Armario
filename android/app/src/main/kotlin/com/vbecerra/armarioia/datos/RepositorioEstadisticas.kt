package com.vbecerra.armarioia.datos

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Una prenda dentro de las cifras ("más usadas", "costo por uso"…). */
@Serializable
data class PrendaCifra(
    val id: String,
    val nombre: String,
    @SerialName("foto_path") val fotoPath: String? = null,
    @SerialName("veces_usada") val vecesUsada: Int = 0,
    val precio: Long? = null,
    val costo: Long? = null,
)

@Serializable data class ColorCifra(val color: String, val n: Int)

/** Lo que devuelve la función SQL `estadisticas_armario()` (Fase 12). */
@Serializable
data class Estadisticas(
    val total: Int = 0,
    @SerialName("usadas_30") val usadas30: Int = 0,
    @SerialName("por_grupo") val porGrupo: Map<String, Int> = emptyMap(),
    val colores: List<ColorCifra> = emptyList(),
    @SerialName("mas_usadas") val masUsadas: List<PrendaCifra> = emptyList(),
    @SerialName("menos_usadas") val menosUsadas: List<PrendaCifra> = emptyList(),
    @SerialName("costo_por_uso") val costoPorUso: List<PrendaCifra> = emptyList(),
    @SerialName("valor_total") val valorTotal: Long = 0,
    @SerialName("con_precio") val conPrecio: Int = 0,
    @SerialName("soltadas_anio") val soltadasAnio: Int = 0,
)

/** Cifras del armario, prendas olvidadas y prendas para soltar (funciones SQL con RLS: cada quien ve lo suyo). */
class RepositorioEstadisticas(private val supabase: SupabaseClient, private val armario: RepositorioArmario) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun estadisticas(): Estadisticas =
        json.decodeFromString(Estadisticas.serializer(), supabase.postgrest.rpc("estadisticas_armario").data)

    /** Disponibles sin uso en [dias] días (o nunca usadas y agregadas hace más de 30). */
    suspend fun olvidadas(dias: Int = 60, limite: Int = 10): List<Prenda> {
        val r = supabase.postgrest.rpc("prendas_olvidadas", buildJsonObject { put("dias", dias); put("limite", limite) })
        return json.decodeFromString(ListSerializer(Prenda.serializer()), r.data)
    }

    /** "¿Las sueltas?" (Fase 18): sin uso en 6 meses, no favoritas y sin "me la quedo" vigente. */
    suspend fun paraSoltar(limite: Int = 20): List<Prenda> {
        val r = supabase.postgrest.rpc("prendas_para_soltar", buildJsonObject { put("limite", limite) })
        return json.decodeFromString(ListSerializer(Prenda.serializer()), r.data)
    }

    suspend fun firmar(rutas: List<String>) = armario.firmar(rutas)
}

/** Precio, costo por uso y fechas de compra (lógica pura, probada con pruebas unitarias). */
object ReglasCompra {
    const val PRECIO_MAX = 100_000_000L
    private val pesos = NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CO"))

    /** Lo que escribe la persona → solo dígitos, sin ceros a la izquierda, máx. 9 cifras. */
    fun limpiarPrecio(texto: String): String = texto.filter { it.isDigit() }.trimStart('0').take(9)

    /** "120000" → 120000 (o null si está vacío o se pasa del tope). */
    fun leerPrecio(texto: String): Long? = limpiarPrecio(texto).toLongOrNull()?.takeIf { it in 0..PRECIO_MAX }

    /** 120000 → "$ 120.000" */
    fun pesos(valor: Long): String = "$ " + pesos.format(valor).replace(',', '.').replace(' ', '.')

    /** Costo por uso: el precio dividido entre las veces usada (sin usar todavía = el precio completo). */
    fun costoPorUso(precio: Long?, vecesUsada: Int): Long? = precio?.let { Math.round(it.toDouble() / maxOf(vecesUsada, 1)) }

    fun textoCostoPorUso(precio: Long?, vecesUsada: Int): String? = when {
        precio == null -> null
        vecesUsada <= 0 -> "Sin usar todavía · ${pesos(precio)}"
        else -> "${pesos(costoPorUso(precio, vecesUsada)!!)} por uso · ${vecesUsada} ${if (vecesUsada == 1) "vez" else "veces"}"
    }

    /** "2026-03-05" → "5 mar 2026" */
    fun fechaCorta(fecha: String): String = runCatching {
        LocalDate.parse(fecha).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("es-CO"))).replace(".", "")
    }.getOrDefault(fecha)

    /** La fecha de compra no puede ser futura. */
    fun validarFechaCompra(fecha: String?, hoy: LocalDate): String? {
        if (fecha.isNullOrBlank()) return null
        val f = runCatching { LocalDate.parse(fecha) }.getOrNull() ?: return "La fecha de compra no es válida."
        return if (f.isAfter(hoy)) "La fecha de compra no puede ser futura." else null
    }

    /** "Usaste el 40 % de tu armario en los últimos 30 días." */
    fun porcentajeUso(e: Estadisticas): Int = if (e.total == 0) 0 else Math.round(e.usadas30 * 100.0 / e.total).toInt()
}
