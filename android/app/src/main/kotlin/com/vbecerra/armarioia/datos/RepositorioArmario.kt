package com.vbecerra.armarioia.datos

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

const val BUCKET = "prendas"

/** Lo que muestra "Mi armario": prendas no archivadas y sus fotos firmadas (ruta → URL, válidas 1 hora). */
data class Armario(
    val prendas: List<Prenda> = emptyList(),
    val urls: Map<String, String> = emptyMap(),
    val apodo: String? = null,
)

/** Error con un mensaje ya listo para mostrar. */
class ErrorArmario(mensaje: String) : Exception(mensaje)

/**
 * Lee y guarda prendas y fotos con la sesión de la persona (RLS: solo ve lo suyo).
 * Mantiene en memoria la última lista, para que el formulario y la grilla compartan los datos.
 */
class RepositorioArmario(private val supabase: SupabaseClient) {

    private val _armario = MutableStateFlow(Armario())
    val armario: StateFlow<Armario> = _armario.asStateFlow()

    private var categorias: List<Categoria>? = null

    /** "La compré: agregarla" (Fase 13): foto y datos para abrir Agregar prenda ya lleno. Se usa una sola vez. */
    private var borrador: BorradorPrenda? = null
    fun dejarBorrador(b: BorradorPrenda) { borrador = b }
    fun tomarBorrador(): BorradorPrenda? = borrador.also { borrador = null }
    private var ocasiones: List<Ocasion>? = null

    suspend fun categorias(): List<Categoria> = categorias ?: supabase.from("categorias")
        .select(Columns.list("id", "nombre", "grupo")) { order("orden", Order.ASCENDING) }
        .decodeList<Categoria>().also { categorias = it }

    suspend fun crearCategoria(nombre: String, grupo: String): Categoria {
        val limpio = nombre.trim().replace(Regex("\\s+"), " ")
        if (limpio.isBlank()) throw ErrorArmario("Escribe un nombre para la categoría.")
        if (limpio.length > 40) throw ErrorArmario("El nombre no puede superar 40 caracteres.")
        if (Catalogos.GRUPOS.drop(1).none { it.first == grupo }) {
            throw ErrorArmario("Elige un grupo válido para la categoría.")
        }
        val usuarioId = supabase.auth.currentUserOrNull()?.id
            ?: throw ErrorArmario("Tu sesión venció. Vuelve a entrar.")
        val actuales = categorias()
        if (actuales.any { claveCategoria(it.nombre) == claveCategoria(limpio) }) {
            throw ErrorArmario("Ya existe una categoría con ese nombre.")
        }

        val categoria = supabase.from("categorias").insert(buildJsonObject {
            put("nombre", limpio)
            put("grupo", grupo)
            put("orden", 1000)
            put("usuario_id", usuarioId)
        }) {
            select(Columns.list("id", "nombre", "grupo"))
        }.decodeSingle<Categoria>()
        categorias = actuales + categoria
        return categoria
    }

    suspend fun ocasiones(): List<Ocasion> = ocasiones ?: supabase.from("ocasiones")
        .select(Columns.list("id", "nombre")) { order("orden", Order.ASCENDING) }
        .decodeList<Ocasion>().also { ocasiones = it }

    fun prenda(id: String): Prenda? = _armario.value.prendas.firstOrNull { it.id == id }

    /** Recarga las prendas (sin archivadas, como la web) y firma sus fotos en un solo pedido. */
    suspend fun recargar() {
        val usuarioId = supabase.auth.currentUserOrNull()?.id
        val prendas = supabase.from("v_prendas").select(Columns.list(COLUMNAS_PRENDA)) {
            filter { neq("estado", "archivada") }
            order("grupo", Order.ASCENDING)
            order("nombre", Order.ASCENDING)
        }.decodeList<Prenda>()
        val apodo = _armario.value.apodo ?: usuarioId?.let { id ->
            runCatching {
                supabase.from("perfiles").select(Columns.list("apodo")) { filter { eq("id", id) } }
                    .decodeSingleOrNull<Perfil>()?.apodo
            }.getOrNull()
        }
        _armario.value = Armario(prendas, firmar(prendas.mapNotNull { it.fotoPath }), apodo)
    }

    /** URLs firmadas de 1 hora, pedidas en lote con createSignedUrls. */
    suspend fun firmar(rutas: List<String>): Map<String, String> {
        val unicas = rutas.distinct()
        if (unicas.isEmpty()) return emptyMap()
        return supabase.storage.from(BUCKET).createSignedUrls(1.hours, unicas)
            .filter { it.signedURL.isNotBlank() }
            .associate { it.path to it.signedURL }
    }

    /**
     * Guarda una prenda nueva (id = null) o los cambios de una existente, igual que guardar() en docs/armario.js:
     * 1) sube la foto nueva, 2) inserta o actualiza la prenda, 3) reemplaza sus ocasiones, 4) borra la foto vieja.
     * Si falla antes de que la prenda apunte a la foto nueva, borra la foto que alcanzó a subir.
     */
    suspend fun guardar(id: String?, datos: DatosPrenda, fotoJpeg: ByteArray?) {
        val usuarioId = supabase.auth.currentUserOrNull()?.id ?: throw ErrorArmario("Tu sesión venció. Vuelve a entrar.")
        val prendaId = id ?: UUID.randomUUID().toString()
        val anterior = id?.let { prenda(it) }
        if (fotoJpeg != null && fotoJpeg.size > ProcesadorFotos.MAX_BYTES) throw ErrorArmario("La foto pesa más de 5 MB. Elige otra.")

        var rutaNueva: String? = null
        var prendaGuardada = false
        try {
            if (fotoJpeg != null) {
                rutaNueva = "$usuarioId/$prendaId-${System.currentTimeMillis()}.jpg"
                supabase.storage.from(BUCKET).upload(rutaNueva, fotoJpeg) { contentType = ContentType.Image.JPEG }
            }
            val fila = buildJsonObject {
                put("nombre", datos.nombre)
                put("categoria_id", datos.categoriaId)
                put("colores", JsonArray(datos.colores.map { JsonPrimitive(it) }))
                put("estampado", datos.estampado)
                put("material", datos.material)
                put("formalidad", datos.formalidad)
                put("calidez", datos.calidez)
                put("apta_lluvia", datos.aptaLluvia)
                put("favorita", datos.favorita)
                put("notas", datos.notas)
                put("precio", datos.precio)
                put("fecha_compra", datos.fechaCompra)
                if (rutaNueva != null) put("foto_path", rutaNueva)
                if (id != null) put("estado", datos.estado) else put("id", prendaId)
            }
            if (id != null) {
                supabase.from("prendas").update(fila) { filter { eq("id", id) } }
            } else {
                supabase.from("prendas").insert(fila)
            }
            prendaGuardada = true

            if (id != null) supabase.from("prenda_ocasiones").delete { filter { eq("prenda_id", id) } }
            if (datos.ocasionIds.isNotEmpty()) {
                supabase.from("prenda_ocasiones").insert(datos.ocasionIds.map { PrendaOcasion(prendaId, it) })
            }
            // La foto anterior ya no se usa.
            if (rutaNueva != null && anterior?.fotoPath != null) {
                runCatching { supabase.storage.from(BUCKET).delete(anterior.fotoPath) }
            }
        } catch (e: Exception) {
            if (rutaNueva != null && !prendaGuardada) runCatching { supabase.storage.from(BUCKET).delete(rutaNueva) }
            throw e
        } finally {
            runCatching { recargar() }
        }
    }

    /**
     * Cambia el estado de varias prendas de una vez (Fase 14: "¿Algo va para lavar?" y "Ya lavé todo").
     * Las sugerencias ya dejan fuera lo que no está disponible, así que no proponen ropa sucia.
     */
    suspend fun cambiarEstado(ids: Collection<String>, estado: String) {
        require(estado in setOf("disponible", "lavanderia", "prestada", "archivada"))
        if (ids.isEmpty()) return
        supabase.from("prendas").update(buildJsonObject { put("estado", estado) }) { filter { isIn("id", ids.toList()) } }
        runCatching { recargar() }
    }

    /**
     * Fase 18: "¿Las sueltas?": archivar con motivo (donada, vendida, regalada, otro).
     * El trigger `marcar_cambio_estado` en la base pone `archivada_en = hoy`.
     */
    suspend fun soltarPrenda(id: String, motivo: String) {
        require(motivo in setOf("donada", "vendida", "regalada", "otro"))
        supabase.from("prendas").update(buildJsonObject {
            put("estado", "archivada")
            put("motivo_archivo", motivo)
        }) { filter { eq("id", id) } }
        runCatching { recargar() }
    }

    /**
     * Fase 18: "Me la quedo": no se vuelve a sugerir para soltar durante [dias] días (90 por defecto).
     */
    suspend fun quedarsePrenda(id: String, dias: Int = 90) {
        val revisar = java.time.LocalDate.now(java.time.ZoneId.of("America/Bogota")).plusDays(dias.toLong()).toString()
        supabase.from("prendas").update(buildJsonObject {
            put("revisar_despues", revisar)
        }) { filter { eq("id", id) } }
        runCatching { recargar() }
    }

    /** Borra la prenda y su foto (eliminar() en docs/armario.js). */
    suspend fun eliminar(id: String) {
        val foto = prenda(id)?.fotoPath
        supabase.from("prendas").delete { filter { eq("id", id) } }
        if (foto != null) runCatching { supabase.storage.from(BUCKET).delete(foto) }
        _armario.update { a -> a.copy(prendas = a.prendas.filterNot { it.id == id }) }
    }

    /** Al cerrar sesión: que la próxima cuenta no vea nada de esta. */
    fun limpiar() {
        _armario.value = Armario()
        borrador = null
        categorias = null
        ocasiones = null
    }

    @Serializable private data class Perfil(val apodo: String? = null)

    @Serializable private data class PrendaOcasion(
        @kotlinx.serialization.SerialName("prenda_id") val prendaId: String,
        @kotlinx.serialization.SerialName("ocasion_id") val ocasionId: Int,
    )

    private fun claveCategoria(valor: String): String =
        Normalizer.normalize(valor.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace("\\p{M}+".toRegex(), "")
            .replace("\\s+".toRegex(), " ")
            .trim()
}

/** Lógica pura del armario (probada con pruebas unitarias). */
object ReglasArmario {
    /** Filtro por grupo: "todo" muestra todas. */
    fun filtrar(prendas: List<Prenda>, grupo: String): List<Prenda> =
        if (grupo == "todo") prendas else prendas.filter { it.grupo == grupo }

    /** Validación de guardar() en docs/armario.js, con los mismos textos. */
    fun validar(nombre: String, categoriaId: Int?, colores: List<String>): String? = when {
        nombre.isBlank() -> "Ponle un nombre a la prenda."
        categoriaId == null -> "Elige el tipo de prenda."
        colores.isEmpty() -> "Marca al menos un color."
        else -> null
    }

    /** Marcar o desmarcar un color: el primero que se marca es el principal. */
    fun alternarColor(colores: List<String>, color: String): List<String> =
        if (color in colores) colores - color else colores + color

    /** "Otro color": se agrega en minúsculas si no estaba. */
    fun agregarOtroColor(colores: List<String>, texto: String): List<String> {
        val c = texto.trim().lowercase()
        return if (c.isEmpty() || c in colores) colores else colores + c
    }

    /** "Hola, Ana · 3 prendas" */
    fun subtitulo(apodo: String?, total: Int, correo: String?): String =
        "Hola, ${apodo?.takeIf { it.isNotBlank() } ?: correo ?: "tú"} · $total prenda${if (total == 1) "" else "s"}"
}
