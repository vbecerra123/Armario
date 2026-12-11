package com.vbecerra.armarioia.datos

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Fila de `retos` (Fase 17). */
@Serializable
data class Reto(
    val id: String,
    val tipo: String,
    val inicio: String,
    val fin: String,
    val estado: String = "activo",
    val datos: JsonObject = JsonObject(emptyMap()),
)

/** Un día con lo que se puso (de `usos` con sus prendas). */
data class UsoReto(val fecha: LocalDate, val outfitId: String, val prendas: List<String>, val colores: List<String>)

data class TipoReto(val tipo: String, val titulo: String, val descripcion: String, val dias: Long)

data class ProgresoReto(val actual: Int, val meta: Int, val roto: Boolean, val texto: String) {
    val cumplido get() = !roto && actual >= meta
    val fraccion get() = if (meta == 0) 0f else (actual.toFloat() / meta).coerceIn(0f, 1f)
}

/** Racha y progreso de los retos (lógica pura, probada con pruebas unitarias). */
object ReglasRetos {
    val TIPOS = listOf(
        TipoReto("sin_repetir_30", "30 días sin repetir pinta", "Cada día que registres algo distinto suma. Repetir la misma pinta rompe el reto.", 30),
        TipoReto("rescatar_10", "Rescata 10 prendas olvidadas", "Usa este mes 10 prendas que llevabas tiempo sin ponerte.", 30),
        TipoReto("color_semana", "Un color nuevo por semana", "Durante 4 semanas, ponte cada semana un color principal que no usabas.", 28),
        TipoReto("capsula_15", "Una semana con solo 15 prendas", "Te elijo 15 prendas que combinan entre sí. Registra 5 días solo con ellas.", 7),
    )

    fun tipo(t: String) = TIPOS.firstOrNull { it.tipo == t }

    /** Días seguidos registrando lo que te pones, terminando hoy (o ayer, si hoy aún no registras). */
    fun racha(fechas: Set<LocalDate>, hoy: LocalDate): Int {
        var dia = if (hoy in fechas) hoy else hoy.minusDays(1)
        var n = 0
        while (dia in fechas) { n++; dia = dia.minusDays(1) }
        return n
    }

    fun textoRacha(n: Int): String = when (n) {
        0 -> "Registra hoy lo que te pones y empieza una racha."
        1 -> "🔥 1 día registrando lo que te pones"
        else -> "🔥 $n días seguidos registrando lo que te pones"
    }

    private fun lista(datos: JsonObject, clave: String): List<String> =
        datos[clave]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()

    fun progreso(r: Reto, usos: List<UsoReto>, hoy: LocalDate): ProgresoReto {
        val inicio = LocalDate.parse(r.inicio)
        val fin = LocalDate.parse(r.fin)
        val delReto = usos.filter { !it.fecha.isBefore(inicio) && !it.fecha.isAfter(fin) }
        return when (r.tipo) {
            "sin_repetir_30" -> {
                val claves = delReto.map { it.prendas.sorted().joinToString("+") }
                val roto = claves.size != claves.toSet().size
                val dias = delReto.map { it.fecha }.toSet().size
                ProgresoReto(dias, 30, roto, if (roto) "Repetiste una pinta: el reto se rompió. ¡Empecemos otra!" else "$dias de 30 días sin repetir")
            }
            "rescatar_10" -> {
                val olvidadas = lista(r.datos, "olvidadas").toSet()
                val meta = minOf(10, olvidadas.size).coerceAtLeast(1)
                val rescatadas = delReto.flatMap { it.prendas }.filter { it in olvidadas }.toSet().size
                ProgresoReto(rescatadas, meta, false, "$rescatadas de $meta prendas rescatadas")
            }
            "color_semana" -> {
                val previos = lista(r.datos, "colores_previos").toSet()
                val semanas = (0 until 4).count { i ->
                    val a = inicio.plusDays(7L * i); val b = a.plusDays(6)
                    delReto.any { u -> !u.fecha.isBefore(a) && !u.fecha.isAfter(b) && u.colores.any { it !in previos } }
                }
                ProgresoReto(semanas, 4, false, "$semanas de 4 semanas con un color nuevo")
            }
            "capsula_15" -> {
                val capsula = lista(r.datos, "prendas").toSet()
                val roto = delReto.any { u -> u.prendas.any { it !in capsula } }
                val dias = delReto.map { it.fecha }.toSet().size
                ProgresoReto(dias, 5, roto, if (roto) "Usaste una prenda fuera de tus 15: el reto se rompió." else "$dias de 5 días solo con tus 15 prendas")
            }
            else -> ProgresoReto(0, 1, false, "")
        }.let { p -> if (!p.cumplido && !p.roto && hoy.isAfter(fin)) p.copy(roto = true, texto = "Se acabó el tiempo: ${p.texto}.") else p }
    }

    /** Cápsula de 15: por grupo, las más usadas primero (las que más combinan contigo). */
    fun capsula(prendas: List<Prenda>): List<String> {
        val cupos = linkedMapOf("superior" to 5, "inferior" to 3, "calzado" to 2, "abrigo" to 2, "completo" to 1, "accesorio" to 2)
        val disponibles = prendas.filter { it.estado == "disponible" }.sortedByDescending { it.vecesUsada }
        val elegidas = cupos.flatMap { (g, n) -> disponibles.filter { it.grupo == g }.take(n) }.toMutableList()
        disponibles.filter { it !in elegidas && it.grupo in cupos.keys }.take(15 - elegidas.size).forEach { elegidas += it }
        return elegidas.take(15).map { it.id }
    }
}

@Serializable private data class FilaUso(
    val fecha: String,
    @SerialName("outfit_id") val outfitId: String,
    val outfits: FilaOutfit? = null,
)
@Serializable private data class FilaOutfit(@SerialName("outfit_prendas") val prendas: List<FilaOP> = emptyList())
@Serializable private data class FilaOP(@SerialName("prenda_id") val prendaId: String, val prendas: FilaColores? = null)
@Serializable private data class FilaColores(val colores: List<String> = emptyList())

data class ResumenRetos(val racha: Int, val activo: Reto?, val progreso: ProgresoReto?, val cumplidos: List<Reto>)

/** Retos y rachas (Fase 17). El progreso se calcula con `usos`; en la base solo se guarda el reto. */
class RepositorioRetos(
    private val supabase: SupabaseClient,
    private val armario: RepositorioArmario,
    private val estadisticas: RepositorioEstadisticas,
) {
    private fun hoy() = LocalDate.now(ZoneId.of("America/Bogota"))

    private suspend fun usos(desde: LocalDate): List<UsoReto> = supabase.from("usos").select(
        Columns.raw("fecha, outfit_id, outfits(outfit_prendas(prenda_id, prendas(colores)))"),
    ) {
        filter { gte("fecha", desde.toString()) }
        order("fecha", Order.ASCENDING)
        limit(1000)
    }.decodeList<FilaUso>().map { u ->
        val ops = u.outfits?.prendas.orEmpty()
        UsoReto(LocalDate.parse(u.fecha), u.outfitId, ops.map { it.prendaId }, ops.mapNotNull { it.prendas?.colores?.firstOrNull() })
    }

    suspend fun resumen(): ResumenRetos {
        val hoy = hoy()
        val retos = supabase.from("retos").select(Columns.list("id", "tipo", "inicio", "fin", "estado", "datos")) {
            order("creado", Order.DESCENDING); limit(50)
        }.decodeList<Reto>()
        val activo = retos.firstOrNull { it.estado == "activo" }
        val desde = listOfNotNull(hoy.minusDays(400), activo?.let { LocalDate.parse(it.inicio) }).min()
        val usos = usos(desde)
        val racha = ReglasRetos.racha(usos.map { it.fecha }.toSet(), hoy)
        var progreso = activo?.let { ReglasRetos.progreso(it, usos, hoy) }
        var activoFinal = activo
        // Al cumplirlo queda guardado como cumplido (la insignia); si se rompió, se cierra como abandonado.
        if (activo != null && progreso != null && (progreso.cumplido || progreso.roto)) {
            val estado = if (progreso.cumplido) "cumplido" else "abandonado"
            runCatching { supabase.from("retos").update(buildJsonObject { put("estado", estado) }) { filter { eq("id", activo.id) } } }
            if (progreso.roto) { activoFinal = activo.copy(estado = estado) }
        }
        val cumplidos = retos.filter { it.estado == "cumplido" } +
            listOfNotNull(activo?.takeIf { progreso?.cumplido == true }?.copy(estado = "cumplido"))
        if (progreso?.cumplido == true) activoFinal = activo?.copy(estado = "cumplido")
        return ResumenRetos(racha, activoFinal, progreso, cumplidos.distinctBy { it.id })
    }

    /** Empieza un reto (cierra el que esté activo). Guarda lo que hace falta para medirlo después. */
    suspend fun empezar(tipo: String) {
        val t = ReglasRetos.tipo(tipo) ?: throw ErrorArmario("Ese reto no existe.")
        val hoy = hoy()
        supabase.from("retos").update(buildJsonObject { put("estado", "abandonado") }) { filter { eq("estado", "activo") } }
        if (armario.armario.value.prendas.isEmpty()) runCatching { armario.recargar() }
        val datos = buildJsonObject {
            when (tipo) {
                "rescatar_10" -> put("olvidadas", JsonArray(estadisticas.olvidadas(60, 50).map { JsonPrimitive(it.id) }))
                "color_semana" -> put("colores_previos", JsonArray(usos(hoy.minusDays(30)).flatMap { it.colores }.distinct().map { JsonPrimitive(it) }))
                "capsula_15" -> put("prendas", JsonArray(ReglasRetos.capsula(armario.armario.value.prendas).map { JsonPrimitive(it) }))
            }
        }
        if (tipo == "rescatar_10" && datos["olvidadas"]?.jsonArray.isNullOrEmpty()) throw ErrorArmario("No tienes prendas olvidadas: ¡usas todo tu armario!")
        if (tipo == "capsula_15" && (datos["prendas"]?.jsonArray?.size ?: 0) < 8) throw ErrorArmario("Necesitas al menos 8 prendas disponibles para armar la cápsula.")
        supabase.from("retos").insert(buildJsonObject {
            put("tipo", tipo); put("inicio", hoy.toString()); put("fin", hoy.plusDays(t.dias - 1).toString()); put("datos", datos)
        })
    }

    suspend fun abandonar(id: String) {
        supabase.from("retos").update(buildJsonObject { put("estado", "abandonado") }) { filter { eq("id", id) } }
    }

    fun nombre(id: String) = armario.prenda(id)?.nombre
}
