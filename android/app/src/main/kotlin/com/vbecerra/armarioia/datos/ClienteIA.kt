package com.vbecerra.armarioia.datos

import com.vbecerra.armarioia.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.utils.io.readUTF8Line
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Lo que devuelve `analizar-prenda` en `sugerencia` (ver el encabezado de su index.ts). */
@Serializable
data class SugerenciaIA(
    @SerialName("categoria_id") val categoriaId: Int,
    val categoria: String,
    val colores: List<String> = emptyList(),
    val estampado: String = "liso",
    val formalidad: Int = 2,
    val calidez: Int = 3,
    @SerialName("apta_lluvia") val aptaLluvia: Boolean = false,
    val ocasiones: List<Ocasion> = emptyList(),
    @SerialName("nombre_sugerido") val nombreSugerido: String = "",
    val confianza: Double = 1.0,
)

/** Error de una función de IA, con el mensaje en español listo para mostrar. */
class ErrorIA(mensaje: String) : Exception(mensaje)

/** Lo que la app usa de las funciones de IA (interfaz para poder probar el formulario sin red). */
interface ServicioIA {
    /** "Llenar datos con IA": JPEG de ~768 px → sugerencia. No guarda nada. */
    suspend fun analizar(jpeg768: ByteArray): SugerenciaIA
    /** "Mejorar foto" manual: JPEGs de ~1024 px y máx. 500 px → prenda reconstruida y fondo limpio. */
    suspend fun mejorar(jpeg1024: ByteArray, jpeg500: ByteArray): ByteArray
    /** "Planchar con IA": JPEG de ~1024 px y otro de máx. 500 px → imagen (bytes). No guarda nada. */
    suspend fun planchar(jpeg1024: ByteArray, jpeg500: ByteArray): ByteArray
    /** Descarga una foto ya guardada (URL firmada), para mejorarla o analizarla. */
    suspend fun descargar(url: String): ByteArray
}

/**
 * Llama a las Edge Functions de IA con la sesión de la persona. Usa su propio cliente HTTP con 150 s de espera,
 * porque estas funciones pueden tardar hasta ~2 minutos (el resto de la app usa tiempos cortos).
 */
class ClienteIA(private val supabase: SupabaseClient) : ServicioIA {

    private val http = HttpClient(OkHttp) {
        expectSuccess = false
        install(HttpTimeout) {
            requestTimeoutMillis = 150_000
            socketTimeoutMillis = 150_000
            connectTimeoutMillis = 20_000
        }
    }
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun analizar(jpeg768: ByteArray): SugerenciaIA {
        val r = llamar(
            "analizar-prenda",
            buildJsonObject { put("imagen_base64", dataUrl(jpeg768)) },
            sinRed = "No pude conectarme con la IA. Llena los datos a mano.",
            falla = "La IA no pudo analizar la foto. Llena los datos a mano.",
        )
        val s = r["sugerencia"] ?: throw ErrorIA("La IA no pudo analizar la foto. Llena los datos a mano.")
        return json.decodeFromJsonElement(SugerenciaIA.serializer(), s)
    }

    override suspend fun mejorar(jpeg1024: ByteArray, jpeg500: ByteArray): ByteArray =
        editarFoto(jpeg1024, jpeg500, "mejorar")

    override suspend fun planchar(jpeg1024: ByteArray, jpeg500: ByteArray): ByteArray =
        editarFoto(jpeg1024, jpeg500, "planchar")

    private suspend fun editarFoto(jpeg1024: ByteArray, jpeg500: ByteArray, modo: String): ByteArray {
        val accion = if (modo == "mejorar") "mejorar" else "planchar"
        val r = llamar(
            "planchar-prenda",
            buildJsonObject {
                put("modo", modo)
                put("imagen", dataUrl(jpeg1024))
                put("imagen_pequena", dataUrl(jpeg500)) // Cloudflare pide una entrada menor de 512×512
            },
            sinRed = "No pude conectarme con la IA para $accion la foto. Intenta de nuevo.",
            falla = "La IA no pudo $accion la foto. Intenta de nuevo.",
        )
        val imagen = r["imagen"]?.jsonPrimitive?.content ?: throw ErrorIA("La IA no pudo $accion la foto. Intenta de nuevo.")
        return Base64.getDecoder().decode(imagen)
    }

    override suspend fun descargar(url: String): ByteArray = try {
        val r = http.get(url)
        if (!r.status.isSuccess()) throw ErrorIA("No pude leer la foto guardada. Intenta de nuevo.")
        r.readRawBytes()
    } catch (e: CancellationException) {
        throw e
    } catch (e: ErrorIA) {
        throw e
    } catch (e: Exception) {
        throw ErrorIA(SIN_CONEXION)
    }

    /** Llama a cualquier Edge Function con la sesión de la persona. Errores → [ErrorIA] con el mensaje en español. */
    suspend fun llamar(funcion: String, cuerpo: JsonObject, sinRed: String = SIN_CONEXION, falla: String = ALGO_SALIO_MAL): JsonObject {
        val token = supabase.auth.currentAccessTokenOrNull() ?: throw ErrorIA("Tu sesión venció. Vuelve a entrar.")
        val respuesta = try {
            http.post("${BuildConfig.SUPABASE_URL}/functions/v1/$funcion") {
                header(HttpHeaders.Authorization, "Bearer $token")
                header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                contentType(ContentType.Application.Json)
                setBody(cuerpo.toString())
            }
        } catch (e: HttpRequestTimeoutException) {
            throw ErrorIA("La IA tardó demasiado. Intenta de nuevo.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw ErrorIA(sinRed)
        }
        val texto = respuesta.bodyAsText()
        val objeto = runCatching { json.parseToJsonElement(texto).jsonObject }.getOrNull()
        if (!respuesta.status.isSuccess() || objeto == null) {
            // Las funciones responden { error, codigo } con el mensaje ya en español (tope diario, IA ocupada, etc.)
            throw ErrorIA(objeto?.get("error")?.jsonPrimitive?.content ?: falla)
        }
        return objeto
    }

    /**
     * Llama a una función que responde en NDJSON (una línea JSON por evento, como `asistente` con stream: true)
     * y entrega cada línea a [alEvento] a medida que llega.
     */
    suspend fun flujo(funcion: String, cuerpo: JsonObject, sinRed: String, alEvento: suspend (JsonObject) -> Unit) {
        val token = supabase.auth.currentAccessTokenOrNull() ?: throw ErrorIA("Tu sesión venció. Vuelve a entrar.")
        try {
            http.preparePost("${BuildConfig.SUPABASE_URL}/functions/v1/$funcion") {
                header(HttpHeaders.Authorization, "Bearer $token")
                header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                contentType(ContentType.Application.Json)
                setBody(cuerpo.toString())
            }.execute { respuesta ->
                if (!respuesta.status.isSuccess()) {
                    val objeto = runCatching { json.parseToJsonElement(respuesta.bodyAsText()).jsonObject }.getOrNull()
                    throw ErrorIA(objeto?.get("error")?.jsonPrimitive?.content ?: sinRed)
                }
                val canal = respuesta.bodyAsChannel()
                while (true) {
                    val linea = canal.readUTF8Line() ?: break
                    if (linea.isBlank()) continue
                    val evento = runCatching { json.parseToJsonElement(linea).jsonObject }.getOrNull() ?: continue
                    alEvento(evento)
                }
            }
        } catch (e: HttpRequestTimeoutException) {
            throw ErrorIA("El asistente tardó demasiado. Intenta de nuevo.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw ErrorIA(sinRed)
        }
    }

    private fun dataUrl(jpeg: ByteArray) = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg)
}
