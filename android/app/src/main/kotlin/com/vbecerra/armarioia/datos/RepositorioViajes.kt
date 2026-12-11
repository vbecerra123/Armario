package com.vbecerra.armarioia.datos

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Un día del viaje: su pinta (ids de prendas) y el clima (aproximado si está a más de 7 días). */
@Serializable
data class DiaMaleta(
    val fecha: String,
    val plan: String? = null,
    val prendas: List<String> = emptyList(),
    @SerialName("temp_min") val tempMin: Double? = null,
    @SerialName("temp_max") val tempMax: Double? = null,
    val lluvia: Double? = null,
    val aproximado: Boolean? = null,
)

/** Fila de `viajes` (Fase 16). */
@Serializable
data class Viaje(
    val id: String,
    val ciudad: String,
    val desde: String,
    val hasta: String,
    val opciones: JsonObject = JsonObject(emptyMap()),
    val plan: List<DiaMaleta> = emptyList(),
    val avisos: List<String> = emptyList(),
)

@Serializable
data class ViajePrenda(
    @SerialName("prenda_id") val prendaId: String,
    val empacada: Boolean = false,
    @SerialName("agregada_a_mano") val agregadaAMano: Boolean = false,
)

/** Maleta para viajes (Fase 16). Armarla lo hace la función `maleta` (reglas en _shared/maleta.ts). */
class RepositorioViajes(
    private val supabase: SupabaseClient,
    private val funciones: ClienteIA,
    private val armario: RepositorioArmario,
    private val alCambiarHoy: () -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun lista(): List<Viaje> = supabase.from("viajes")
        .select(Columns.list("id", "ciudad", "desde", "hasta", "opciones", "plan", "avisos")) { order("desde", Order.DESCENDING) }
        .decodeList<Viaje>()

    suspend fun viaje(id: String): Pair<Viaje, List<ViajePrenda>> {
        val v = supabase.from("viajes").select(Columns.list("id", "ciudad", "desde", "hasta", "opciones", "plan", "avisos")) {
            filter { eq("id", id) }
        }.decodeSingle<Viaje>()
        val prendas = supabase.from("viaje_prendas").select(Columns.list("prenda_id", "empacada", "agregada_a_mano")) {
            filter { eq("viaje_id", id) }
        }.decodeList<ViajePrenda>()
        if (armario.armario.value.prendas.isEmpty()) runCatching { armario.recargar() }
        return v to prendas
    }

    suspend fun crear(ciudad: String, desde: String, hasta: String, plan: String, lavadora: Boolean, mano: Boolean): Viaje {
        val r = funciones.llamar(
            "maleta",
            buildJsonObject {
                put("accion", "crear"); put("ciudad", ciudad); put("desde", desde); put("hasta", hasta)
                put("planes", plan); put("lavadora", lavadora); put("mano", mano)
            },
            falla = "No pude armar la maleta. Intenta de nuevo.",
        )
        return json.decodeFromJsonElement(Viaje.serializer(), r["viaje"] ?: throw ErrorIA("No pude armar la maleta."))
    }

    suspend fun regenerar(id: String) = accion(id, "regenerar")
    suspend fun actualizarClima(id: String) = accion(id, "clima")

    private suspend fun accion(id: String, accion: String): Viaje {
        val r = funciones.llamar("maleta", buildJsonObject { put("accion", accion); put("viaje_id", id) }, falla = "No pude actualizar la maleta.")
        return json.decodeFromJsonElement(Viaje.serializer(), r["viaje"] ?: throw ErrorIA("No pude actualizar la maleta."))
    }

    suspend fun marcar(viajeId: String, prendaId: String, empacada: Boolean) {
        supabase.from("viaje_prendas").update(buildJsonObject { put("empacada", empacada) }) {
            filter { eq("viaje_id", viajeId); eq("prenda_id", prendaId) }
        }
    }

    suspend fun agregarAMano(viajeId: String, prendaId: String) {
        supabase.from("viaje_prendas").upsert(buildJsonObject {
            put("viaje_id", viajeId); put("prenda_id", prendaId); put("agregada_a_mano", true)
        }) { onConflict = "viaje_id,prenda_id" }
    }

    suspend fun quitarPrenda(viajeId: String, prendaId: String) {
        supabase.from("viaje_prendas").delete { filter { eq("viaje_id", viajeId); eq("prenda_id", prendaId) } }
    }

    suspend fun eliminar(id: String) {
        supabase.from("viajes").delete { filter { eq("id", id) } }
    }

    /** "Planear en el calendario": cada día con pinta queda como pinta planeada con el momento "Viaje a …". */
    suspend fun planearEnCalendario(v: Viaje): Int {
        val usuario = supabase.auth.currentUserOrNull()?.id ?: throw ErrorArmario("Tu sesión venció. Vuelve a entrar.")
        val momento = "Viaje a ${v.ciudad.substringBefore(',')}".take(140)
        var n = 0
        for (d in v.plan.filter { it.prendas.isNotEmpty() }) {
            val outfit = UUID.randomUUID().toString()
            supabase.from("outfits").insert(buildJsonObject { put("id", outfit); put("origen", "manual"); put("nombre", momento.take(60)) })
            supabase.from("outfit_prendas").insert(d.prendas.map { id ->
                buildJsonObject {
                    put("outfit_id", outfit); put("prenda_id", id)
                    put("capa", ReglasHoy.capa(armario.prenda(id)?.grupo.orEmpty()))
                }
            })
            supabase.from("pintas_planeadas").upsert(buildJsonObject {
                put("usuario_id", usuario); put("fecha", d.fecha); put("outfit_id", outfit); put("momento", momento)
            }) { onConflict = "usuario_id,fecha,outfit_id" }
            n++
        }
        alCambiarHoy()
        return n
    }

    fun prenda(id: String) = armario.prenda(id)
    fun prendasDisponibles() = armario.armario.value.prendas.filter { it.estado == "disponible" }
    suspend fun firmar(rutas: List<String>) = armario.firmar(rutas)
}

/** Textos de la maleta (lógica pura, probada con pruebas unitarias). */
object ReglasViaje {
    private val es = Locale.forLanguageTag("es-CO")
    const val MAX_DIAS = 14

    fun dias(desde: String, hasta: String): Int = runCatching {
        (LocalDate.parse(hasta).toEpochDay() - LocalDate.parse(desde).toEpochDay()).toInt() + 1
    }.getOrDefault(0)

    /** Validación antes de llamar a la función (los mismos textos que el servidor). */
    fun validar(ciudad: String, desde: String?, hasta: String?, hoy: LocalDate): String? = when {
        ciudad.isBlank() -> "Escribe la ciudad del viaje."
        desde == null || hasta == null -> "Elige la fecha de ida y la de regreso."
        hasta < desde -> "El regreso no puede ser antes de la ida."
        LocalDate.parse(desde).isBefore(hoy) -> "El viaje no puede empezar en el pasado."
        dias(desde, hasta) > MAX_DIAS -> "El viaje puede durar máximo 14 días."
        else -> null
    }

    /** "20 – 24 dic · 5 días" */
    fun rango(desde: String, hasta: String): String {
        val a = LocalDate.parse(desde); val b = LocalDate.parse(hasta)
        val f = DateTimeFormatter.ofPattern("d MMM", es)
        val ini = if (a.month == b.month) a.dayOfMonth.toString() else a.format(f).replace(".", "")
        val n = dias(desde, hasta)
        return "$ini – ${b.format(f).replace(".", "")} · $n ${if (n == 1) "día" else "días"}"
    }

    /** "Sáb 20 · 18°–26° · lluvia 60 % (aprox.)" */
    fun tituloDia(d: DiaMaleta): String {
        val dia = LocalDate.parse(d.fecha).format(DateTimeFormatter.ofPattern("EEE d", es)).replace(".", "").replaceFirstChar { it.titlecase(es) }
        val clima = if (d.tempMin != null && d.tempMax != null) " · ${Math.round(d.tempMin)}°–${Math.round(d.tempMax)}°" else ""
        val lluvia = d.lluvia?.let { " · lluvia ${Math.round(it)} %" }.orEmpty()
        val aprox = if (d.aproximado == true && clima.isNotEmpty()) " (aprox.)" else ""
        return "$dia$clima$lluvia$aprox" + (d.plan?.let { " · $it" } ?: "")
    }

    fun progreso(prendas: List<ViajePrenda>): String {
        val listas = prendas.count { it.empacada }
        return if (prendas.isEmpty()) "Sin prendas todavía" else "$listas de ${prendas.size} empacadas"
    }
}
