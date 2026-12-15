package com.vbecerra.armarioia.datos

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// ------------------------------------------------------------------ modelos (respuestas de `sugerir` y tablas)
@Serializable
data class Franja(
    val franja: String,
    @SerialName("temp_min") val tempMin: Double,
    @SerialName("temp_max") val tempMax: Double,
    @SerialName("lluvia_prob") val lluviaProb: Double = 0.0,
)

@Serializable
data class Clima(
    val ciudad: String,
    val fecha: String,
    @SerialName("temp_min") val tempMin: Double,
    @SerialName("temp_max") val tempMax: Double,
    @SerialName("lluvia_prob") val lluviaProb: Double = 0.0,
    val franjas: List<Franja> = emptyList(),
)

@Serializable
data class Dia(
    val id: String,
    val fecha: String,
    val animo: String? = null,
    val planes: String? = null,
    @SerialName("sale_de_noche") val saleDeNoche: Boolean = false,
    @SerialName("ciudad_destino") val ciudadDestino: String? = null,
)

@Serializable
data class PrendaCandidata(
    val id: String,
    val nombre: String,
    val categoria: String = "",
    val grupo: String = "",
    val colores: List<String> = emptyList(),
    @SerialName("foto_path") val fotoPath: String? = null,
)

@Serializable
data class Candidato(
    val puntaje: Double,
    val razones: List<String> = emptyList(),
    val prendas: List<PrendaCandidata> = emptyList(),
)

@Serializable
data class RespuestaSugerir(
    val dia: Dia? = null,
    val clima: Clima? = null,
    @SerialName("aviso_clima") val avisoClima: String? = null,
    val candidatos: List<Candidato> = emptyList(),
)

@Serializable data class NombreCategoria(val nombre: String = "", val grupo: String = "")

@Serializable
data class PrendaPinta(
    val id: String,
    val nombre: String,
    val colores: List<String> = emptyList(),
    @SerialName("foto_path") val fotoPath: String? = null,
    val categorias: NombreCategoria? = null,
)

@Serializable data class PrendaDeOutfit(val capa: String = "base", val prendas: PrendaPinta? = null)

@Serializable
data class OutfitPlaneado(
    val id: String,
    val nombre: String = "",
    @SerialName("vista_path") val vistaPath: String? = null,
    @SerialName("outfit_prendas") val prendas: List<PrendaDeOutfit> = emptyList(),
)

@Serializable
data class PintaPlaneada(
    val id: String,
    val momento: String? = null,
    val outfits: OutfitPlaneado? = null,
)

/** Una pinta que ya te pusiste hoy (fila de `usos` con su outfit). */
@Serializable
data class PintaPuesta(
    val id: String,
    val outfits: OutfitPlaneado? = null,
)

/**
 * Lo de hoy, igual para la pantalla Hoy y el widget: lo planeado en el calendario y lo que ya te pusiste,
 * venga de donde venga ("Me la pongo hoy" en Armar, Mis pintas, Calendario, Hoy, la web o Claude).
 */
data class LoDeHoy(
    val planeadas: List<PintaPlaneada> = emptyList(),
    val puestas: List<PintaPuesta> = emptyList(),
) {
    /** Ids de las pintas que ya te pusiste hoy. */
    val idsPuestas: Set<String> get() = puestas.mapNotNull { it.outfits?.id }.toSet()

    /** Lo que te pusiste hoy sin haberlo planeado (lo planeado ya dice "✓ Ya la registraste hoy"), sin repetir. */
    val puestasSinPlan: List<PintaPuesta>
        get() {
            val planeadas = planeadas.mapNotNull { it.outfits?.id }.toSet()
            return puestas.filter { it.outfits != null && it.outfits.id !in planeadas }.distinctBy { it.outfits?.id }
        }

    /** Fotos por firmar: la imagen de IA y las fotos de las prendas. */
    val rutas: List<String>
        get() = (planeadas.map { it.outfits } + puestas.map { it.outfits }).filterNotNull()
            .flatMap { o -> listOfNotNull(o.vistaPath) + o.prendas.mapNotNull { it.prendas?.fotoPath } }
            .distinct()
}

/** Fecha de hoy en Bogotá (como la web y la base), AAAA-MM-DD. */
internal fun hoyBogota(): String = LocalDate.now(ZoneId.of("America/Bogota")).toString()

/**
 * "Me la pongo hoy" desde cualquier pantalla (Hoy, Armar, Mis pintas, Calendario): un solo lugar escribe en `usos`.
 * Si esa pinta ya quedó registrada hoy no se repite, porque cada fila suma `veces_usada` a sus prendas
 * (trigger `al_registrar_uso`). Devuelve false si ya estaba registrada.
 */
internal suspend fun SupabaseClient.registrarPuestaHoy(outfitId: String, diaId: String? = null): Boolean {
    val fecha = hoyBogota()
    val ya = from("usos").select(Columns.list("id")) {
        filter {
            eq("outfit_id", outfitId)
            eq("fecha", fecha)
        }
        limit(1)
    }.decodeList<FilaId>().isNotEmpty()
    if (ya) return false
    from("usos").insert(buildJsonObject {
        put("outfit_id", outfitId)
        put("fecha", fecha)
        diaId?.let { put("dia_id", it) }
    })
    return true
}

@Serializable private data class FilaId(val id: String)

/** Las columnas del outfit que muestran Hoy y el widget (el grupo sirve para "¿Algo va para lavar?"). */
private const val OUTFIT_HOY =
    "id, nombre, vista_path, outfit_prendas(capa, prendas(id, nombre, colores, foto_path, categorias(nombre, grupo)))"

/** Lo que el usuario pidió al pulsar "Sugerirme outfits". */
data class PedidoDia(
    val fecha: String,
    val animo: String?,
    val plan: String?,
    val saleDeNoche: Boolean,
    val ciudadDestino: String?,
    val ubicacionActual: CoordenadasActuales? = null,
    /** Fase 12: "Sugerirme con ella" (una prenda olvidada que debe ir en todas las propuestas). */
    val incluirPrendaId: String? = null,
)

data class CoordenadasActuales(val latitud: Double, val longitud: Double)

/** Datos de la pantalla Hoy. Las reglas de outfits y el clima los calcula la Edge Function `sugerir`. */
class RepositorioHoy(
    private val supabase: SupabaseClient,
    private val funciones: ClienteIA,
    private val armario: RepositorioArmario,
    /** Avisa que cambió "lo de hoy" (pinta puesta o planeada), para refrescar el widget. */
    private val alCambiarHoy: () -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Fecha de hoy en Bogotá (como la web), AAAA-MM-DD. */
    fun hoy(): String = hoyBogota()

    suspend fun apodo(): String? {
        val id = supabase.auth.currentUserOrNull()?.id ?: return null
        return runCatching {
            supabase.from("perfiles").select(Columns.list("apodo")) { filter { eq("id", id) } }
                .decodeSingleOrNull<Apodo>()?.apodo
        }.getOrNull()
    }

    /** Si ya registró el día, para precargar ánimo, plan, noche y ciudad. */
    suspend fun diaDeHoy(): Dia? = supabase.from("dias")
        .select(Columns.list("id", "fecha", "animo", "planes", "sale_de_noche", "ciudad_destino")) { filter { eq("fecha", hoy()) } }
        .decodeSingleOrNull<Dia>()

    /** Tarjeta de clima: `sugerir` con `solo_clima` (no escribe nada). */
    suspend fun clima(ciudadDestino: String?, ubicacionActual: CoordenadasActuales?): Clima {
        val r = funciones.llamar(
            "sugerir",
            buildJsonObject {
                put("solo_clima", true)
                put("fecha", hoy())
                ciudadDestino?.let { put("ciudad_destino", it) }
                ubicacionActual?.let {
                    put("latitud", it.latitud)
                    put("longitud", it.longitud)
                }
            },
            falla = "No pude consultar el clima.",
        )
        return json.decodeFromJsonElement(Clima.serializer(), r["clima"] ?: throw ErrorIA("No pude consultar el clima."))
    }

    /** "Sugerirme outfits": registra el día y trae 9 candidatos (las mismas reglas que la web). */
    suspend fun sugerir(p: PedidoDia): RespuestaSugerir {
        val r = funciones.llamar(
            "sugerir",
            buildJsonObject {
                put("fecha", p.fecha)
                put("animo", p.animo)
                put("plan", p.plan)
                put("sale_de_noche", p.saleDeNoche)
                put("ciudad_destino", p.ciudadDestino)
                p.ubicacionActual?.let {
                    put("latitud", it.latitud)
                    put("longitud", it.longitud)
                }
                put("cantidad", 9)
                p.incluirPrendaId?.let { put("incluir_prenda_id", it) }
            },
            falla = "No pude armar sugerencias. Intenta de nuevo.",
        )
        return json.decodeFromJsonElement(RespuestaSugerir.serializer(), r)
    }

    suspend fun firmar(rutas: List<String>): Map<String, String> = armario.firmar(rutas)

    /** Fase 14: grupo de una prenda (para no marcar calzado ni accesorios al mandar a lavar). */
    fun grupoDe(id: String): String = armario.prenda(id)?.grupo.orEmpty()

    /** Fase 14: "¿Algo va para lavar?" → esas prendas pasan a la lavandería. */
    suspend fun mandarALavar(ids: Set<String>) = armario.cambiarEstado(ids, "lavanderia")

    /** Cuántas prendas tiene (para el mensaje de armario vacío). */
    suspend fun totalPrendas(): Int {
        if (armario.armario.value.prendas.isEmpty()) runCatching { armario.recargar() }
        return armario.armario.value.prendas.size
    }

    /**
     * Lo planeado para hoy en el calendario y lo que ya te pusiste. Antes solo se leían las planeadas,
     * así que una pinta puesta desde Armar o Mis pintas (sin planear) no salía en Hoy ni en el widget.
     */
    suspend fun loDeHoy(): LoDeHoy = coroutineScope {
        val hoy = hoy()
        val planeadas = async {
            supabase.from("pintas_planeadas").select(Columns.raw("id, momento, outfits($OUTFIT_HOY)")) {
                filter { eq("fecha", hoy) }
                order("creado", Order.ASCENDING)
            }.decodeList<PintaPlaneada>()
        }
        val puestas = async {
            supabase.from("usos").select(Columns.raw("id, outfits($OUTFIT_HOY)")) {
                filter { eq("fecha", hoy) }
                order("creado", Order.ASCENDING)
            }.decodeList<PintaPuesta>()
        }
        LoDeHoy(planeadas.await(), puestas.await())
    }

    /** "Me la pongo" de una pinta ya guardada (planeada). False si ya estaba registrada hoy. */
    suspend fun registrarUso(outfitId: String, diaId: String?): Boolean =
        supabase.registrarPuestaHoy(outfitId, diaId).also { alCambiarHoy() }

    /** ¿Hay alguna pinta planeada para [fecha]? (aviso de la noche). */
    suspend fun hayPlaneadaPara(fecha: String): Boolean =
        supabase.from("pintas_planeadas").select(Columns.list("id")) {
            filter { eq("fecha", fecha) }
            limit(1)
        }.decodeList<SoloId>().isNotEmpty()

    /** Crea el outfit con sus prendas, como crearOutfit() de docs/hoy.js. */
    private suspend fun crearOutfit(c: Candidato, plan: String?): String {
        val id = UUID.randomUUID().toString()
        supabase.from("outfits").insert(buildJsonObject {
            put("id", id)
            put("origen", "ia")
            put("nombre", plan ?: "")
        })
        supabase.from("outfit_prendas").insert(c.prendas.map {
            buildJsonObject {
                put("outfit_id", id)
                put("prenda_id", it.id)
                put("capa", ReglasHoy.capa(it.grupo))
            }
        })
        return id
    }

    /** "Me lo pongo": outfit + sugerencia aceptada + uso (el trigger suma veces_usada). */
    suspend fun aceptar(c: Candidato, diaId: String, plan: String?) {
        val outfitId = crearOutfit(c, plan)
        supabase.from("sugerencias").insert(buildJsonObject {
            put("outfit_id", outfitId)
            put("dia_id", diaId)
            put("puntaje", c.puntaje)
            put("explicacion", c.razones.joinToString(", "))
            put("estado", "aceptada")
        })
        registrarUso(outfitId, diaId)
    }

    /** "No me gusta": outfit + sugerencia rechazada con el motivo (así aprende el estilo). */
    suspend fun rechazar(c: Candidato, diaId: String, plan: String?, motivos: List<String>) {
        val outfitId = crearOutfit(c, plan)
        supabase.from("sugerencias").insert(buildJsonObject {
            put("outfit_id", outfitId)
            put("dia_id", diaId)
            put("puntaje", c.puntaje)
            put("explicacion", c.razones.joinToString(", "))
            put("estado", "rechazada")
            put("motivo_rechazo", motivos.joinToString("; ").ifBlank { null })
        })
    }

    @Serializable private data class Apodo(val apodo: String? = null)
    @Serializable private data class SoloId(val id: String)
}
