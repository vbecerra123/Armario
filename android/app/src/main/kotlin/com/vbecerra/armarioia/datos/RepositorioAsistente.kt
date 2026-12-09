package com.vbecerra.armarioia.datos

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Un outfit que el asistente propuso: título y prendas (con nombre y foto, ya cargadas con RLS). */
data class OutfitChat(val titulo: String, val prendas: List<PrendaChat>)

@Serializable
data class PrendaChat(
    val id: String,
    val nombre: String,
    val categoria: String = "",
    @SerialName("foto_path") val fotoPath: String? = null,
)

data class MensajeChat(
    val deMi: Boolean,
    val texto: String,
    val herramientas: List<String> = emptyList(),
    val outfits: List<OutfitChat> = emptyList(),
)

/**
 * Chat con el asistente (docs/asistente.js). La conversación vive en memoria mientras la app está abierta
 * (como el sessionStorage de la web) y se borra al cerrar sesión.
 */
class RepositorioAsistente(
    private val supabase: SupabaseClient,
    private val funciones: ClienteIA,
    private val armario: RepositorioArmario,
) {
    private val _mensajes = MutableStateFlow<List<MensajeChat>>(emptyList())
    val mensajes: StateFlow<List<MensajeChat>> = _mensajes.asStateFlow()

    fun agregar(m: MensajeChat) = _mensajes.update { (it + m).takeLast(30) }
    fun quitarUltimo() = _mensajes.update { it.dropLast(1) }
    fun limpiar() { _mensajes.value = emptyList() }

    /**
     * Manda la conversación con stream: true y va avisando el avance ("Pensando…", herramientas en uso).
     * Mismo formato y límite que la web: los últimos 12 mensajes (MAX_MENSAJES en la función).
     */
    suspend fun preguntar(detalle: String, alAvanzar: (String) -> Unit): MensajeChat {
        val historial = _mensajes.value.takeLast(12)
        var vueltas = 0
        var fin: MensajeChat? = null
        var error: String? = null
        funciones.flujo(
            "asistente",
            buildJsonObject {
                put("mensajes", buildJsonArray {
                    historial.forEach { m -> add(buildJsonObject { put("role", if (m.deMi) "user" else "assistant"); put("content", m.texto) }) }
                })
                put("detalle", detalle)
                put("stream", true)
            },
            sinRed = "No pude conectarme con el asistente. Revisa tu internet e intenta de nuevo.",
        ) { e ->
            when (e["tipo"]?.jsonPrimitive?.content) {
                "pensando" -> alAvanzar(if (vueltas++ > 0) "Preparando tu respuesta…" else "Pensando…")
                "herramientas" -> alAvanzar(ReglasAsistente.avance(e["nombres"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.content))
                "error" -> error = e["error"]?.jsonPrimitive?.content ?: "El asistente tuvo un problema. Intenta de nuevo."
                "fin" -> {
                    val herramientas = e["herramientas"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()
                    val outfits = e["outfits"]?.jsonArray?.map { o ->
                        val obj = o.jsonObject
                        (obj["titulo"]?.jsonPrimitive?.content ?: "Outfit") to
                            obj["prenda_ids"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
                    }.orEmpty()
                    fin = MensajeChat(false, e["respuesta"]?.jsonPrimitive?.content ?: "", herramientas, completarOutfits(outfits))
                }
            }
        }
        error?.let { throw ErrorIA(it) }
        return fin ?: throw ErrorIA("Se cortó la conexión con el asistente. Intenta de nuevo.")
    }

    /** Trae nombre y foto de las prendas de los outfits propuestos (ids que no son del armario se descartan, por RLS). */
    private suspend fun completarOutfits(outfits: List<Pair<String, List<String>>>): List<OutfitChat> {
        val ids = outfits.flatMap { it.second }.distinct()
        if (ids.isEmpty()) return emptyList()
        val prendas = runCatching {
            supabase.from("v_prendas").select(Columns.list("id", "nombre", "categoria", "foto_path")) { filter { isIn("id", ids) } }
                .decodeList<PrendaChat>()
        }.getOrDefault(emptyList()).associateBy { it.id }
        return outfits.map { (titulo, lista) -> OutfitChat(titulo, lista.mapNotNull { prendas[it] }) }.filter { it.prendas.isNotEmpty() }
    }

    suspend fun firmar(rutas: List<String>) = armario.firmar(rutas)

    /** Ajustes › Asistente: una pregunta vacía no gasta cupo (la función responde antes de llamar al modelo). */
    suspend fun estado(): String = try {
        funciones.llamar("asistente", buildJsonObject { put("mensajes", buildJsonArray { }) })
        "Listo"
    } catch (e: ErrorIA) {
        when {
            e.message?.contains("Escribe una pregunta") == true -> "Listo"
            e.message?.contains("no está configurado") == true -> "Falta configurar"
            else -> "No disponible"
        }
    }
}

/** Textos del chat (docs/asistente.js). */
object ReglasAsistente {
    /** RAPIDAS: título, detalle y la pregunta que se envía. */
    val RAPIDAS = listOf(
        Triple("👗 ¿Qué me pongo hoy?", "según el clima y mis planes", "¿Qué me pongo hoy? Revisa el clima y propónme 2 o 3 outfits con mi ropa."),
        Triple("🌧️ ¿Va a llover hoy?", "clima por mañana, tarde y noche", "¿Cómo está el clima hoy en mi ciudad? ¿Necesito algo para la lluvia?"),
        Triple("🧺 Resumen de mi armario", "qué tengo y qué me falta", "Dame un resumen de mi armario y dime qué prendas me harían falta."),
        Triple("🔁 Lo que no he usado", "prendas olvidadas", "¿Qué prendas no he usado últimamente? Propónme cómo combinarlas."),
    )

    /** NOMBRES: cómo se muestran las herramientas que usó. */
    private val NOMBRES = mapOf(
        "mi_perfil" to "perfil", "actualizar_perfil" to "perfil", "ver_catalogos" to "catálogos", "agregar_prenda" to "agregó prenda",
        "listar_prendas" to "armario", "editar_prenda" to "editó prenda", "resumen_armario" to "resumen", "clima" to "clima",
        "registrar_dia" to "tu día", "generar_combinaciones" to "combinaciones", "proponer_outfit" to "guardó outfit",
        "responder_sugerencia" to "tu respuesta", "registrar_uso" to "historial", "historial" to "historial",
    )
    fun nombres(herramientas: List<String>) = herramientas.map { NOMBRES[it] ?: it }.distinct()

    /** AVANCE: qué se muestra mientras usa cada herramienta. */
    private val AVANCE = mapOf(
        "clima" to "Mirando el clima…", "registrar_dia" to "Anotando tu día…", "listar_prendas" to "Revisando tu armario…",
        "resumen_armario" to "Resumiendo tu armario…", "generar_combinaciones" to "Armando combinaciones…", "historial" to "Revisando tu historial…",
        "proponer_outfit" to "Guardando el outfit…", "ver_catalogos" to "Revisando los catálogos…", "agregar_prenda" to "Agregando la prenda…",
        "editar_prenda" to "Actualizando la prenda…", "registrar_uso" to "Guardando en tu historial…", "responder_sugerencia" to "Guardando tu respuesta…",
        "actualizar_perfil" to "Actualizando tu perfil…",
    )
    fun avance(herramienta: String?) = AVANCE[herramienta] ?: "Consultando tu armario…"
}
