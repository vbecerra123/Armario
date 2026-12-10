package com.vbecerra.armarioia.datos

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Count
import io.github.jan.supabase.postgrest.query.Order
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import java.net.URLEncoder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@Serializable
data class Perfil(
    val apodo: String = "",
    val ciudad: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
    val estilo: String = "",
    @SerialName("colores_favoritos") val coloresFavoritos: List<String> = emptyList(),
    @SerialName("colores_evitar") val coloresEvitar: List<String> = emptyList(),
)

data class ResumenDatos(val prendas: Long, val usos: Long, val favoritas: Long)

@Serializable data class UsoHistorial(val id: String, val fecha: String, val outfits: OutfitCal? = null)

/** Ajustes (docs/ajustes.js) e Historial. */
class RepositorioAjustes(private val supabase: SupabaseClient, private val funciones: ClienteIA, private val armario: RepositorioArmario) {

    private val http by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                requestTimeoutMillis = 20_000
                connectTimeoutMillis = 10_000
            }
        }
    }
    private val json = Json { ignoreUnknownKeys = true }

    private fun yo() = supabase.auth.currentUserOrNull() ?: throw ErrorArmario("Tu sesión venció. Vuelve a entrar.")

    fun correo() = supabase.auth.currentUserOrNull()?.email.orEmpty()
    fun proveedor() = if (supabase.auth.currentUserOrNull()?.appMetadata?.get("provider")?.jsonPrimitive?.content == "google") "Google" else "Correo y contraseña"
    fun creado(): String? = supabase.auth.currentUserOrNull()?.createdAt?.toString()

    suspend fun perfil(): Perfil = supabase.from("perfiles")
        .select(Columns.list("apodo", "ciudad", "lat", "lon", "estilo", "colores_favoritos", "colores_evitar")) { filter { eq("id", yo().id) } }
        .decodeSingle<Perfil>()

    /** Geocodificación de Open-Meteo (gratis, sin llave), como geocodificar() de clima.ts. */
    suspend fun geocodificar(ciudad: String): Triple<String, Double, Double>? {
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(ciudad, "UTF-8")}&count=1&language=es&format=json"
        val respuesta = try { http.get(url) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { throw ErrorArmario(SIN_CONEXION) }
        if (!respuesta.status.isSuccess()) throw ErrorArmario("El servicio de ciudades no respondió. Intenta de nuevo en un momento.")
        val g = runCatching { json.parseToJsonElement(respuesta.bodyAsText()).jsonObject["results"]?.jsonArray?.firstOrNull()?.jsonObject }
            .getOrNull() ?: return null
        val nombre = g["name"]?.jsonPrimitive?.content ?: return null
        val lat = g["latitude"]?.jsonPrimitive?.doubleOrNull ?: return null
        val lon = g["longitude"]?.jsonPrimitive?.doubleOrNull ?: return null
        val pais = g["country"]?.jsonPrimitive?.content
        return Triple(if (pais != null) "$nombre, $pais" else nombre, lat, lon)
    }

    /** Guarda apodo, estilo y, si cambió, la ciudad con su latitud y longitud. */
    suspend fun guardarPerfil(apodo: String, ciudad: String, estilo: String, actual: Perfil): Perfil {
        val cambios = buildJsonObject {
            put("apodo", apodo.trim().take(40))
            put("estilo", estilo.trim().take(400))
            val c = ciudad.trim()
            if (c.isNotEmpty() && c != actual.ciudad) {
                val (nombre, lat, lon) = geocodificar(c) ?: throw ErrorArmario("No encontré la ciudad \"$c\". Prueba con otro nombre.")
                put("ciudad", nombre); put("lat", lat); put("lon", lon)
            }
        }
        return supabase.from("perfiles").update(cambios) { filter { eq("id", yo().id) }; select() }.decodeSingle<Perfil>()
    }

    suspend fun guardarColores(favoritos: List<String>, evitar: List<String>) {
        supabase.from("perfiles").update(buildJsonObject {
            put("colores_favoritos", JsonArray(favoritos.map { JsonPrimitive(it) }))
            put("colores_evitar", JsonArray(evitar.map { JsonPrimitive(it) }))
        }) { filter { eq("id", yo().id) } }
    }

    suspend fun cambiarContrasena(nueva: String) {
        supabase.auth.updateUser { password = nueva }
    }

    suspend fun resumen(): ResumenDatos {
        val prendas = supabase.from("prendas").select { count(Count.EXACT); filter { neq("estado", "archivada") }; limit(1) }.countOrNull() ?: 0
        val usos = supabase.from("usos").select { count(Count.EXACT); limit(1) }.countOrNull() ?: 0
        val favoritas = supabase.from("prendas").select { count(Count.EXACT); filter { eq("favorita", true) }; limit(1) }.countOrNull() ?: 0
        return ResumenDatos(prendas, usos, favoritas)
    }

    /** "Descargar mis datos (JSON)": lo mismo que exporta la web. */
    suspend fun exportar(): String {
        suspend fun leer(tabla: String): JsonElement = json.parseToJsonElement(supabase.from(tabla).select().data)
        val perfil = json.parseToJsonElement(supabase.from("perfiles").select { filter { eq("id", yo().id) } }.data)
        val datos = buildJsonObject {
            put("exportado", java.time.Instant.now().toString())
            put("perfil", perfil.jsonArray.firstOrNull() ?: JsonPrimitive(null as String?))
            for ((clave, tabla) in listOf("prendas" to "v_prendas", "outfits" to "outfits", "outfit_prendas" to "outfit_prendas",
                "dias" to "dias", "sugerencias" to "sugerencias", "usos" to "usos")) put(clave, leer(tabla))
        }
        return Json { prettyPrint = true }.encodeToString(JsonElement.serializer(), datos)
    }

    /** Borra la cuenta con la función eliminar-cuenta (fotos, datos y usuario). */
    suspend fun eliminarCuenta() {
        funciones.llamar("eliminar-cuenta", buildJsonObject { put("confirmar", "ELIMINAR") },
            falla = "No se pudo eliminar la cuenta. Intenta de nuevo.")
    }

    /** Historial: lo que se puso, por fecha (de usos con sus outfits). */
    suspend fun historial(): List<UsoHistorial> = supabase.from("usos").select(
        Columns.raw("id, fecha, outfits(id, nombre, vista_path, outfit_prendas(capa, prendas(id, nombre, colores, foto_path, categorias(nombre, grupo))))"),
    ) {
        order("fecha", Order.DESCENDING)
        limit(200)
    }.decodeList<UsoHistorial>()

    suspend fun firmar(rutas: List<String>) = armario.firmar(rutas)
}
