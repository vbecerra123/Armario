package com.vbecerra.armarioia.datos

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put

/** La prenda modelo de un hueco o la prenda de la tienda (como `Candidata` en _shared/compras.ts). */
@Serializable
data class Candidata(
    val nombre: String? = null,
    val categoria: String,
    val grupo: String? = null,
    val colores: List<String> = emptyList(),
    val estampado: String? = null,
    val formalidad: Int? = null,
    val calidez: Int? = null,
    @SerialName("apta_lluvia") val aptaLluvia: Boolean = false,
)

/** Lo que le falta al armario (accion 'huecos' de la función `armar`). */
@Serializable
data class Hueco(
    val id: String,
    val titulo: String,
    val motivo: String,
    val sugerencia: String,
    val modelo: Candidata,
    val desbloquea: Int = 0,
)

@Serializable
data class PrendaParecida(
    val id: String,
    val nombre: String,
    val categoria: String = "",
    val colores: List<String> = emptyList(),
    @SerialName("foto_path") val fotoPath: String? = null,
)

/** Respuesta de "¿Me lo compro?" (accion 'comprar' de `armar`). */
@Serializable
data class EvaluacionCompra(
    @SerialName("combina_con") val combinaCon: Int = 0,
    val posibles: Int = 0,
    val mejores: List<Candidato> = emptyList(),
    val parecidas: List<PrendaParecida> = emptyList(),
    val veredicto: String = "piensalo",
    val razones: List<String> = emptyList(),
)

/** Fila de `deseos`. */
@Serializable
data class Deseo(
    val id: String,
    val nombre: String,
    @SerialName("categoria_id") val categoriaId: Int? = null,
    val colores: List<String> = emptyList(),
    val estampado: String? = null,
    @SerialName("precio_esperado") val precioEsperado: Long? = null,
    val nota: String? = null,
    @SerialName("foto_path") val fotoPath: String? = null,
    val origen: String = "manual",
    val creado: String = "",
)

/** Foto y datos de la prenda de la tienda, para abrir "Agregar prenda" ya lleno sin volver a llamar a la IA. */
class BorradorPrenda(val jpeg: ByteArray, val sugerencia: SugerenciaIA)

/** "¿Me lo compro?", huecos del armario y lista de deseos (Fase 13). */
class RepositorioDeseos(
    private val supabase: SupabaseClient,
    private val funciones: ClienteIA,
    private val armario: RepositorioArmario,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun huecos(): List<Hueco> {
        val r = funciones.llamar("armar", buildJsonObject { put("accion", "huecos") }, falla = "No pude revisar qué le falta a tu armario.")
        return r["huecos"]?.jsonArray?.map { json.decodeFromJsonElement(Hueco.serializer(), it) }.orEmpty()
    }

    /** Evalúa la prenda de la tienda con los datos que dio analizar-prenda. La foto no viaja a esta función. */
    suspend fun evaluar(s: SugerenciaIA): EvaluacionCompra {
        val r = funciones.llamar(
            "armar",
            buildJsonObject {
                put("accion", "comprar")
                put("candidata", buildJsonObject {
                    put("nombre", s.nombreSugerido)
                    put("categoria", s.categoria)
                    put("colores", JsonArray(s.colores.map { JsonPrimitive(it) }))
                    put("estampado", s.estampado)
                    put("formalidad", s.formalidad)
                    put("calidez", s.calidez)
                    put("apta_lluvia", s.aptaLluvia)
                })
            },
            falla = "No pude comparar la prenda con tu armario.",
        )
        return json.decodeFromJsonElement(EvaluacionCompra.serializer(), r)
    }

    suspend fun lista(): List<Deseo> = supabase.from("deseos").select(
        Columns.list("id", "nombre", "categoria_id", "colores", "estampado", "precio_esperado", "nota", "foto_path", "origen", "creado"),
    ) { order("creado", Order.DESCENDING) }.decodeList<Deseo>()

    /** Guarda un deseo. Si trae foto, la sube a `<usuario>/deseos/<id>.jpg` (si falla el guardado, la borra). */
    suspend fun agregar(
        nombre: String, origen: String, categoriaId: Int? = null, colores: List<String> = emptyList(),
        estampado: String? = null, formalidad: Int? = null, calidez: Int? = null,
        nota: String? = null, precioEsperado: Long? = null, foto: ByteArray? = null,
    ) {
        val usuario = supabase.auth.currentUserOrNull()?.id ?: throw ErrorArmario("Tu sesión venció. Vuelve a entrar.")
        val id = UUID.randomUUID().toString()
        val ruta = foto?.let { "$usuario/deseos/$id.jpg" }
        if (ruta != null) supabase.storage.from(BUCKET).upload(ruta, foto) { contentType = ContentType.Image.JPEG }
        try {
            supabase.from("deseos").insert(buildJsonObject {
                put("id", id)
                put("nombre", nombre.trim().take(120).ifBlank { "Prenda" })
                put("origen", origen)
                put("categoria_id", categoriaId)
                put("colores", JsonArray(colores.take(10).map { JsonPrimitive(it) }))
                put("estampado", estampado?.take(40))
                formalidad?.let { put("formalidad", it.coerceIn(1, 5)) }
                calidez?.let { put("calidez", it.coerceIn(1, 5)) }
                put("nota", nota?.trim()?.take(300)?.ifBlank { null })
                put("precio_esperado", precioEsperado)
                put("foto_path", ruta)
            })
        } catch (e: Exception) {
            ruta?.let { runCatching { supabase.storage.from(BUCKET).delete(it) } }
            throw e
        }
    }

    suspend fun agregarDesdeHueco(h: Hueco) {
        val categoria = armario.categorias().firstOrNull { it.nombre.equals(h.modelo.categoria, ignoreCase = true) }
        agregar(
            nombre = h.sugerencia, origen = "hueco", categoriaId = categoria?.id, colores = h.modelo.colores,
            estampado = h.modelo.estampado, formalidad = h.modelo.formalidad, calidez = h.modelo.calidez, nota = h.motivo,
        )
    }

    suspend fun eliminar(d: Deseo) {
        supabase.from("deseos").delete { filter { eq("id", d.id) } }
        d.fotoPath?.let { runCatching { supabase.storage.from(BUCKET).delete(it) } }
    }

    suspend fun firmar(rutas: List<String>) = armario.firmar(rutas)
}
