package com.vbecerra.armarioia.datos

import android.content.Context
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Lo que muestran el widget de Hoy y el aviso de la mañana. Se guarda en un archivo de la app
 * (no en la base): el widget lo lee sin red y sin sesión.
 */
@Serializable
data class ResumenDia(
    val fecha: String,
    val conSesion: Boolean = true,
    val clima: Clima? = null,
    val consejo: String? = null,
    /** Nombre de la pinta de hoy: la última que te pusiste o, si aún no, la primera planeada. */
    val pinta: String? = null,
    val prendas: List<String> = emptyList(),
    /** Ya te la pusiste (quedó registrada en `usos`). */
    val puesta: Boolean = false,
    /** Cuántas pintas más hay hoy (planeadas o puestas), aparte de la que se muestra. */
    val otras: Int = 0,
)

/** La pinta que muestran el widget y el aviso de la mañana. */
data class PintaDelWidget(val nombre: String, val outfit: OutfitPlaneado, val puesta: Boolean, val otras: Int)

/** Textos y horas del widget y los avisos (lógica pura, probada con pruebas unitarias). */
object ReglasAviso {
    val HORA_MANANA: LocalTime = LocalTime.of(6, 30)
    val HORA_NOCHE: LocalTime = LocalTime.of(20, 0)
    private val formatoHora = DateTimeFormatter.ofPattern("h:mm a", Locale.forLanguageTag("es-CO"))

    /** Cuánto falta para la próxima vez que el reloj marque [hora] (si ya pasó hoy, es mañana). */
    fun retraso(ahora: LocalDateTime, hora: LocalTime): Duration {
        var proxima = ahora.toLocalDate().atTime(hora)
        if (!proxima.isAfter(ahora)) proxima = proxima.plusDays(1)
        return Duration.between(ahora, proxima)
    }

    /** Fase 14: cuánto falta para el próximo [dia] a la [hora] (si ya pasó esta semana, la siguiente). */
    fun retrasoSemanal(ahora: LocalDateTime, dia: java.time.DayOfWeek, hora: LocalTime): Duration {
        var proxima = ahora.toLocalDate().with(java.time.temporal.TemporalAdjusters.nextOrSame(dia)).atTime(hora)
        if (!proxima.isAfter(ahora)) proxima = proxima.plusWeeks(1)
        return Duration.between(ahora, proxima)
    }

    /** Fase 14: aviso de la lavandería, solo si hay prendas ahí hace 5 días o más. */
    fun avisoLavanderia(nombres: List<String>): Pair<String, String>? = if (nombres.isEmpty()) null else
        "¿Ya lavaste?" to "${listaPrendas(nombres, 3)} ${if (nombres.size == 1) "sigue" else "siguen"} en la lavandería. " +
            "Cuando las laves, toca \"Ya lavé todo\" en Armario."

    /** "06:30" → 6:30. Si el texto no sirve, la hora por defecto. */
    fun leerHora(texto: String?): LocalTime = runCatching { LocalTime.parse(texto) }.getOrDefault(HORA_MANANA)

    /** "6:30 a. m." */
    fun mostrarHora(hora: LocalTime): String = hora.format(formatoHora)

    /** "14°–22° · lluvia 60 %" */
    fun climaCorto(c: Clima): String =
        "${c.tempMin.roundToInt()}°–${c.tempMax.roundToInt()}° · lluvia ${c.lluviaProb.roundToInt()} %"

    /** "Jean azul, camisa blanca y tenis" */
    fun listaPrendas(prendas: List<String>, maximo: Int = 4): String {
        val nombres = prendas.filter { it.isNotBlank() }
        if (nombres.isEmpty()) return ""
        val visibles = nombres.take(maximo)
        val resto = nombres.size - visibles.size
        val texto = if (visibles.size == 1) visibles[0] else visibles.dropLast(1).joinToString(", ") + " y " + visibles.last()
        return if (resto > 0) "$texto (+$resto)" else texto
    }

    /**
     * Qué pinta muestra el widget: si ya registraste una hoy, la última que te pusiste ("✓ Puesta");
     * si no, la primera planeada. Antes solo miraba las planeadas: lo que te ponías desde Armar o
     * Mis pintas no salía, y con dos planeadas mostraba la que NO te pusiste.
     */
    fun pintaDelWidget(lo: LoDeHoy): PintaDelWidget? {
        val puesta = lo.puestas.lastOrNull { it.outfits != null }?.outfits
        val outfit = puesta ?: lo.planeadas.firstOrNull { it.outfits != null }?.outfits ?: return null
        val momento = lo.planeadas.firstOrNull { it.outfits?.id == outfit.id }?.momento?.takeIf { it.isNotBlank() }
        val todas = (lo.planeadas.mapNotNull { it.outfits?.id } + lo.puestas.mapNotNull { it.outfits?.id }).toSet()
        return PintaDelWidget(
            nombre = (momento ?: outfit.nombre).ifBlank { "Tu pinta" },
            outfit = outfit,
            puesta = puesta != null,
            otras = (todas.size - 1).coerceAtLeast(0),
        )
    }

    /** Título y texto del aviso de la mañana. */
    fun avisoManana(r: ResumenDia): Pair<String, String> {
        val clima = r.clima?.let { "${it.ciudad.substringBefore(',')}: ${climaCorto(it)}." }
        return if (r.pinta != null) {
            val prendas = listaPrendas(r.prendas)
            val titulo = if (r.puesta) "Ya registraste tu pinta de hoy" else "Tu pinta lista para hoy"
            titulo to listOfNotNull(clima, if (prendas.isBlank()) r.pinta else "${r.pinta}: $prendas.").joinToString(" ")
        } else {
            "¿Qué te pones hoy?" to listOfNotNull(clima, r.consejo, "Toca para ver sugerencias.").joinToString(" ")
        }
    }

    /** Aviso de la noche: solo si no hay nada planeado para mañana. */
    fun avisoNoche(hayPintaManana: Boolean): Pair<String, String>? =
        if (hayPintaManana) null
        else "¿Dejamos lista la pinta de mañana?" to "Ármala en un minuto y mañana sales sin pensarlo."

    /** El resumen es viejo si es de otro día. */
    fun vencido(r: ResumenDia?, hoy: String): Boolean = r == null || r.fecha != hoy
}

/**
 * Arma el resumen del día con la sesión guardada en el teléfono y lo deja en `files/widget/`.
 * Usa `sugerir` con `solo_clima` (no escribe en la base) y lo de hoy: lo planeado y lo que ya te pusiste.
 */
class ServicioResumenDia(
    contexto: Context,
    private val hoy: RepositorioHoy,
    private val sesion: Sesion,
    private val ia: ServicioIA,
) {
    private val carpeta = File(contexto.filesDir, "widget")
    private val archivo get() = File(carpeta, "resumen.json")
    private val json = Json { ignoreUnknownKeys = true }

    /** Miniatura de la pinta de hoy (JPEG pequeño), o un archivo que no existe si no hay. */
    val foto: File get() = File(carpeta, "pinta.jpg")

    fun leer(): ResumenDia? = runCatching { json.decodeFromString(ResumenDia.serializer(), archivo.readText()) }.getOrNull()

    fun hoy(): String = hoy.hoy()

    /** ¿Hay alguna pinta planeada para mañana? (para el aviso de la noche). Null si no se pudo saber. */
    suspend fun hayPintaManana(): Boolean? = try {
        hoy.hayPlaneadaPara(java.time.LocalDate.parse(hoy.hoy()).plusDays(1).toString())
    } catch (c: CancellationException) {
        throw c
    } catch (e: Exception) {
        null
    }

    suspend fun conSesion(): Boolean = sesion.estado.first { it != EstadoSesion.Cargando } is EstadoSesion.Dentro

    /**
     * Consulta y guarda el resumen. Si no hay red para nada, lanza [IOException] y deja el resumen anterior
     * (así el widget no se vacía por una mala señal).
     */
    suspend fun actualizar(): ResumenDia {
        carpeta.mkdirs()
        val fecha = hoy.hoy()
        if (!conSesion()) {
            foto.delete()
            return ResumenDia(fecha = fecha, conSesion = false).also(::guardar)
        }
        val clima = intentar { hoy.clima(null, null) }
        val loDeHoy = intentar { hoy.loDeHoy() }
        if (clima == null && loDeHoy == null) throw IOException("Sin conexión para actualizar el resumen del día.")

        val elegida = loDeHoy?.let { ReglasAviso.pintaDelWidget(it) }
        val outfit = elegida?.outfit
        val ordenCapa = mapOf("base" to 0, "abrigo" to 1, "calzado" to 2, "accesorio" to 3)
        val prendas = outfit?.prendas.orEmpty().filter { it.prendas != null }.sortedBy { ordenCapa[it.capa] ?: 9 }.map { it.prendas!! }

        // Miniatura: la imagen de "Ver cómo se ve" si existe; si no, la foto de la primera prenda.
        val ruta = outfit?.vistaPath ?: prendas.firstNotNullOfOrNull { it.fotoPath }
        val guardoFoto = ruta != null && intentar {
            val url = hoy.firmar(listOf(ruta))[ruta] ?: return@intentar false
            val pequena = ProcesadorFotos.jpegReducido(ia.descargar(url), 360)
            val temporal = File(carpeta, "pinta.tmp")
            temporal.writeBytes(pequena)
            temporal.renameTo(foto) || run { foto.delete(); temporal.renameTo(foto) }
        } == true
        if (!guardoFoto) foto.delete()

        val resumen = ResumenDia(
            fecha = fecha,
            clima = clima,
            consejo = clima?.let { ReglasHoy.consejo(it) },
            pinta = elegida?.nombre,
            prendas = prendas.map { it.nombre },
            puesta = elegida?.puesta == true,
            otras = elegida?.otras ?: 0,
        )
        guardar(resumen)
        return resumen
    }

    /** Escribe el archivo de una sola vez (primero a un temporal), para que el widget nunca lea medio archivo. */
    private fun guardar(r: ResumenDia) {
        carpeta.mkdirs()
        val temporal = File(carpeta, "resumen.tmp")
        temporal.writeText(json.encodeToString(ResumenDia.serializer(), r))
        if (!temporal.renameTo(archivo)) {
            archivo.delete()
            temporal.renameTo(archivo)
        }
    }

    private suspend fun <T> intentar(bloque: suspend () -> T): T? = try {
        bloque()
    } catch (c: CancellationException) {
        throw c
    } catch (e: Exception) {
        null
    }
}
