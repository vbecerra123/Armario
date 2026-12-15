package com.vbecerra.armarioia.datos

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.storage.storage
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Prenda como la devuelve la función `armar` (v_prendas + puntaje + marca de combinación). */
@Serializable
data class PrendaArmar(
    val id: String,
    val nombre: String,
    val categoria: String = "",
    val grupo: String = "",
    val colores: List<String> = emptyList(),
    val estampado: String = "liso",
    val formalidad: Int = 2,
    val calidez: Int = 3,
    @SerialName("apta_lluvia") val aptaLluvia: Boolean = false,
    val favorita: Boolean = false,
    @SerialName("foto_path") val fotoPath: String? = null,
    val puntaje: Double = 0.0,
    val combina: Boolean = false,
)

/** Para qué día y evento se arma (cuando se abre desde el calendario). */
data class ParaDia(val fecha: String? = null, val momento: String? = null, val evento: String? = null, val plan: String? = null)

// ------------------------------------------------------------------ Mis pintas
@Serializable data class FechaUso(val fecha: String)
@Serializable data class EstadoSugerencia(val estado: String)
@Serializable data class CategoriaGrupo(val nombre: String = "", val grupo: String = "")

@Serializable
data class PrendaDePinta(
    val id: String,
    val nombre: String,
    val colores: List<String> = emptyList(),
    val formalidad: Int = 2,
    @SerialName("foto_path") val fotoPath: String? = null,
    val estado: String? = null,
    val categorias: CategoriaGrupo? = null,
)

@Serializable data class CapaPrenda(val capa: String = "base", val prendas: PrendaDePinta? = null)

@Serializable
data class Pinta(
    val id: String,
    val nombre: String = "",
    val origen: String = "manual",
    val favorito: Boolean = false,
    val creado: String = "",
    @SerialName("vista_path") val vistaPath: String? = null,
    val usos: List<FechaUso> = emptyList(),
    val sugerencias: List<EstadoSugerencia> = emptyList(),
    @SerialName("outfit_prendas") val outfitPrendas: List<CapaPrenda> = emptyList(),
) {
    private val ordenCapa get() = mapOf("base" to 0, "abrigo" to 1, "calzado" to 2, "accesorio" to 3)
    /** Prendas en orden de capas (base, abrigo, calzado, accesorios). */
    val prendas: List<PrendaDePinta>
        get() = outfitPrendas.filter { it.prendas != null }.sortedBy { ordenCapa[it.capa] ?: 9 }.map { it.prendas!! }
}

/** Armar mi pinta y Mis pintas. Las reglas (orden, "Combina", análisis, estilo) las calcula la función `armar`. */
class RepositorioPintas(
    private val supabase: SupabaseClient,
    private val funciones: ClienteIA,
    private val armario: RepositorioArmario,
    /** Avisa que cambió "lo de hoy" (pinta puesta, planeada o borrada), para refrescar el widget. */
    private val alCambiarHoy: () -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true }
    private fun hoy() = java.time.LocalDate.now(java.time.ZoneId.of("America/Bogota")).toString()

    private fun base(accion: String, elegidas: List<String>, para: ParaDia) = buildJsonObject {
        put("accion", accion)
        put("elegidas", JsonArray(elegidas.map { JsonPrimitive(it) }))
        para.fecha?.let { put("fecha", it) }
        para.plan?.let { put("plan", it) }
        para.momento?.let { put("momento", it) }
    }

    /** Opciones de un grupo, ordenadas por lo bien que combinan con lo ya elegido. */
    suspend fun paso(grupo: String, elegidas: List<String>, para: ParaDia): List<PrendaArmar> {
        val cuerpo = buildJsonObject {
            base("paso", elegidas, para).forEach { (k, v) -> put(k, v) }
            put("grupo", grupo)
        }
        val r = funciones.llamar("armar", cuerpo, falla = "No pude cargar tus prendas. Intenta de nuevo.")
        return r["prendas"]?.jsonArray?.map { json.decodeFromJsonElement(PrendaArmar.serializer(), it) }.orEmpty()
    }

    /** Análisis con reglas y la pregunta para "Lo que dice la IA". */
    suspend fun analisis(elegidas: List<String>, para: ParaDia): Pair<List<String>, String> {
        val r = funciones.llamar("armar", base("analisis", elegidas, para), falla = "No pude analizar la pinta.")
        val notas = r["notas"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        return notas to (r["pregunta_ia"]?.jsonPrimitive?.content ?: "")
    }

    /** "Lo que he aprendido de tu estilo" (describirEstilo en la web). Vacío si aún no hay historial. */
    suspend fun estilo(): String {
        val r = funciones.llamar("armar", buildJsonObject { put("accion", "estilo") })
        return r["texto"]?.jsonPrimitive?.content.orEmpty()
    }

    /** "Lo que dice la IA": una pregunta al asistente (cuenta como 1 mensaje del tope diario). */
    suspend fun opinionIA(pregunta: String): String {
        val r = funciones.llamar(
            "asistente",
            buildJsonObject {
                put("mensajes", buildJsonArray { add(buildJsonObject { put("role", "user"); put("content", pregunta) }) })
                put("detalle", "breve")
            },
            sinRed = "No pude conectarme con la IA.",
            falla = "La IA no pudo opinar esta vez.",
        )
        return r["respuesta"]?.jsonPrimitive?.content ?: throw ErrorIA("La IA no pudo opinar esta vez.")
    }

    suspend fun firmar(rutas: List<String>) = armario.firmar(rutas)

    // ------------------------------------------------------------------ guardar
    /** crearOutfit() de docs/armar.js: origen 'manual', nombre "Armada por mí" o "Para <momento>". */
    suspend fun crearOutfit(prendas: List<PrendaArmar>, para: ParaDia): String {
        val id = UUID.randomUUID().toString()
        val nombre = para.momento?.let { "Para ${it.substringBefore(" · ")}".take(60) } ?: "Armada por mí"
        supabase.from("outfits").insert(buildJsonObject {
            put("id", id); put("origen", "manual"); put("nombre", nombre)
        })
        supabase.from("outfit_prendas").insert(prendas.map {
            buildJsonObject { put("outfit_id", id); put("prenda_id", it.id); put("capa", ReglasHoy.capa(it.grupo)) }
        })
        return id
    }

    /** "Me la pongo hoy". False si esa pinta ya estaba registrada hoy (no se cuenta dos veces). */
    suspend fun ponerHoy(outfitId: String): Boolean = supabase.registrarPuestaHoy(outfitId).also { alCambiarHoy() }

    suspend fun favorita(outfitId: String, valor: Boolean) {
        supabase.from("outfits").update(buildJsonObject { put("favorito", valor) }) { filter { eq("id", outfitId) } }
    }

    suspend fun renombrar(outfitId: String, nombre: String) {
        supabase.from("outfits").update(buildJsonObject { put("nombre", nombre.trim().take(60)) }) { filter { eq("id", outfitId) } }
    }

    /** planearPinta() de docs/lib/calendario.js: guarda (o actualiza) la pinta para una fecha. */
    suspend fun planear(fecha: String, outfitId: String, momento: String? = null, eventoId: String? = null) {
        val usuarioId = supabase.auth.currentUserOrNull()?.id ?: throw ErrorArmario("Tu sesión venció. Vuelve a entrar.")
        supabase.from("pintas_planeadas").upsert(buildJsonObject {
            put("usuario_id", usuarioId); put("fecha", fecha); put("outfit_id", outfitId)
            put("momento", momento?.take(140)?.ifBlank { null }); put("evento_id", eventoId)
        }) { onConflict = "usuario_id,fecha,outfit_id" }
        if (fecha == hoy()) alCambiarHoy()
    }

    // ------------------------------------------------------------------ Mis pintas
    /** Las últimas 300 pintas con sus prendas, usos y sugerencias (cargar() en docs/pintas.js). */
    suspend fun pintas(): List<Pinta> = supabase.from("outfits").select(
        Columns.raw(
            "id, nombre, origen, favorito, creado, vista_path, usos(fecha), sugerencias(estado), " +
                "outfit_prendas(capa, prendas(id, nombre, colores, formalidad, foto_path, estado, categorias(nombre, grupo)))",
        ),
    ) {
        order("creado", Order.DESCENDING)
        limit(300)
    }.decodeList<Pinta>()

    /** Borra la pinta (y su historial de uso, por la base) y su imagen de IA. Las prendas no se tocan. */
    suspend fun eliminar(p: Pinta) {
        supabase.from("outfits").delete { filter { eq("id", p.id) } }
        p.vistaPath?.let { runCatching { supabase.storage.from(BUCKET).delete(it) } }
        alCambiarHoy()
    }
}

/** Reglas de interfaz de Mis pintas (pintas.js), probadas con pruebas unitarias. */
object ReglasPintas {
    /** Se listan las "tuyas": armadas por ti, favoritas o usadas (no las sugerencias rechazadas). */
    fun tuyas(todas: List<Pinta>) = todas.filter { it.prendas.isNotEmpty() && (it.origen == "manual" || it.favorito || it.usos.isNotEmpty()) }

    val FILTROS = listOf("todas" to "Todas", "favoritas" to "★ Favoritas", "manual" to "Armadas por mí", "usadas" to "Ya usadas")

    fun filtrar(pintas: List<Pinta>, filtro: String) = when (filtro) {
        "favoritas" -> pintas.filter { it.favorito }
        "manual" -> pintas.filter { it.origen == "manual" }
        "usadas" -> pintas.filter { it.usos.isNotEmpty() }
        else -> pintas
    }

    fun subtitulo(n: Int) = if (n == 0) "Aún no tienes pintas guardadas" else "$n ${if (n == 1) "pinta guardada" else "pintas guardadas"}"

    private val zona = java.time.ZoneId.of("America/Bogota")
    private val es = java.util.Locale.forLanguageTag("es-CO")

    /** "Armada por ti · 8 dic 2026 · Usada 2 veces (última: 8 dic)" */
    fun meta(p: Pinta): String {
        val creada = runCatching {
            java.time.OffsetDateTime.parse(p.creado).atZoneSameInstant(zona)
                .format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", es)).replace(".", "")
        }.getOrDefault("")
        val origen = if (p.origen == "manual") "Armada por ti · $creada" else "Sugerida por la IA · $creada"
        val n = p.usos.size
        val usos = if (n == 0) "Aún no la has usado" else {
            val ultima = java.time.LocalDate.parse(p.usos.maxOf { it.fecha })
                .format(java.time.format.DateTimeFormatter.ofPattern("d MMM", es)).replace(".", "")
            "Usada $n ${if (n == 1) "vez" else "veces"} (última: $ultima)"
        }
        return "$origen · $usos"
    }

    /** "⚠️ No disponible ahora: Jean (lavanderia)." o null. */
    fun avisoNoDisponibles(p: Pinta): String? {
        val fuera = p.prendas.filter { it.estado != null && it.estado != "disponible" }
        return if (fuera.isEmpty()) null else "⚠️ No disponible ahora: ${fuera.joinToString(", ") { "${it.nombre} (${it.estado})" }}."
    }
}
