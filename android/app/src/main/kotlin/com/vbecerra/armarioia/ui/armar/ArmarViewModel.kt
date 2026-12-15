package com.vbecerra.armarioia.ui.armar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.ParaDia
import com.vbecerra.armarioia.datos.PrendaArmar
import com.vbecerra.armarioia.datos.RepositorioPintas
import com.vbecerra.armarioia.datos.traducir
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Un paso de "Armar mi pinta" (PASOS en docs/armar.js; solo textos y grupos, las reglas están en `armar`). */
data class Paso(
    val id: String,
    val titulo: String,
    val pregunta: String,
    val grupo: String,
    val opcional: String? = null,
    val multiple: Boolean = false,
)

object PasosArmar {
    val TODOS = listOf(
        Paso("superior", "Arriba", "¿Qué te pones arriba?", "superior"),
        Paso("inferior", "Abajo", "¿Y abajo?", "inferior"),
        Paso("abrigo", "Abrigo", "¿Algo para abrigarte?", "abrigo", opcional = "Sin abrigo"),
        Paso("calzado", "Zapatos", "¿Qué zapatos?", "calzado", opcional = "Sin zapatos"),
        Paso("accesorio", "Accesorios", "¿Algún accesorio? (puedes elegir varios)", "accesorio", opcional = "Sin accesorios", multiple = true),
    )
    /** ETIQUETA en docs/armar.js. */
    val ETIQUETA = mapOf(
        "superior" to "Arriba", "completo" to "Vestido / enterizo", "inferior" to "Abajo",
        "abrigo" to "Abrigo", "calzado" to "Zapatos", "accesorio" to "Accesorio",
    )

    /** Con vestido o enterizo no hay paso "Abajo". */
    fun activos(esCompleto: Boolean) = TODOS.filter { !(it.id == "inferior" && esCompleto) }
}

/** Lo elegido en cada paso. `superior` puede ser un vestido o enterizo (grupo "completo"). */
data class Eleccion(
    val superior: PrendaArmar? = null,
    val inferior: PrendaArmar? = null,
    val abrigo: PrendaArmar? = null,
    val calzado: PrendaArmar? = null,
    val accesorios: List<PrendaArmar> = emptyList(),
) {
    val esCompleto get() = superior?.grupo == "completo"
    /** elegidas() de la web, en orden de capas. */
    val prendas get() = listOfNotNull(superior, if (esCompleto) null else inferior, abrigo, calzado) + accesorios
    val puedeResumen get() = superior != null && (esCompleto || inferior != null)
    fun hecho(id: String) = when (id) {
        "superior" -> superior != null
        "inferior" -> inferior != null
        "abrigo" -> abrigo != null
        "calzado" -> calzado != null
        "accesorio" -> accesorios.isNotEmpty()
        else -> false
    }
}

data class EstadoArmar(
    val para: ParaDia = ParaDia(),
    val hoy: String = "",
    val paso: Int = 0,
    val verAlterno: Boolean = false,
    val hayAlterno: Boolean = false,
    val eleccion: Eleccion = Eleccion(),
    val opciones: List<PrendaArmar> = emptyList(),
    val cargandoOpciones: Boolean = true,
    val urls: Map<String, String> = emptyMap(),
    val error: String? = null,
    // resumen
    val notas: List<String> = emptyList(),
    val analizando: Boolean = false,
    val opinion: String? = null,
    val opinando: Boolean = false,
    val errorOpinion: String? = null,
    val fechaPlan: String = "",
    val outfitId: String? = null,
    val guardando: Boolean = false,
    val puesta: Boolean = false,
    val favorita: Boolean = false,
    val planeadaPara: String? = null,
    val mensaje: String? = null,
    val mensajeOk: Boolean = false,
) {
    val pasos get() = PasosArmar.activos(eleccion.esCompleto)
    val enResumen get() = paso >= pasos.size
    val pasoActual get() = pasos.getOrNull(paso)
    /** El grupo que se muestra en el paso actual (en "Arriba" puede ser vestidos/enterizos). */
    val grupoActual get() = pasoActual?.let { if (it.id == "superior" && verAlterno) "completo" else it.grupo }
    /** Viene del calendario a planear otro día: "Guardar para …" es el botón principal. */
    val planearOtroDia get() = para.fecha != null && para.fecha != hoy
}

class ArmarViewModel(private val repo: RepositorioPintas, para: ParaDia) : ViewModel() {

    private val hoy = LocalDate.now(ZoneId.of("America/Bogota")).toString()
    private val _estado = MutableStateFlow(
        EstadoArmar(
            para = para.copy(fecha = para.fecha?.takeIf { it >= hoy }), hoy = hoy,
            fechaPlan = para.fecha?.takeIf { it >= hoy } ?: LocalDate.parse(hoy).plusDays(1).toString(),
        ),
    )
    val estado: StateFlow<EstadoArmar> = _estado.asStateFlow()
    private var trabajoOpciones: Job? = null
    private var trabajoResumen: Job? = null

    init {
        // ¿Tiene vestidos o enterizos? (para ofrecer "Vestido o enterizo" en el primer paso)
        viewModelScope.launch {
            val completos = runCatching { repo.paso("completo", emptyList(), _estado.value.para) }.getOrDefault(emptyList())
            _estado.update { it.copy(hayAlterno = completos.isNotEmpty()) }
        }
        cargarOpciones()
    }

    private fun cargarOpciones() {
        val e = _estado.value
        val grupo = e.grupoActual ?: return
        trabajoOpciones?.cancel()
        _estado.update { it.copy(cargandoOpciones = true, error = null) }
        trabajoOpciones = viewModelScope.launch {
            try {
                val opciones = repo.paso(grupo, e.eleccion.prendas.map { it.id }, e.para)
                val faltan = opciones.mapNotNull { it.fotoPath }.filter { it !in _estado.value.urls }
                val urls = if (faltan.isEmpty()) emptyMap() else runCatching { repo.firmar(faltan) }.getOrDefault(emptyMap())
                _estado.update { it.copy(opciones = opciones, cargandoOpciones = false, urls = it.urls + urls) }
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                _estado.update { it.copy(cargandoOpciones = false, opciones = emptyList(), error = traducir(err)) }
            }
        }
    }

    /** irA() de la web: cualquier paso, o el resumen (índice = número de pasos) si ya hay base. */
    fun irA(i: Int) {
        val e = _estado.value
        val destino = i.coerceIn(0, e.pasos.size)
        if (destino == e.pasos.size && !e.eleccion.puedeResumen) return
        _estado.update { it.copy(paso = destino, mensaje = null) }
        if (destino < e.pasos.size) cargarOpciones() else cargarResumen()
    }

    fun siguiente() = irA(_estado.value.paso + 1)

    fun verAlterno(v: Boolean) {
        _estado.update { it.copy(verAlterno = v) }
        cargarOpciones()
    }

    /** Elegir una prenda: las de un solo valor avanzan solas; los accesorios se marcan y desmarcan. */
    fun elegir(p: PrendaArmar) {
        val e = _estado.value
        val paso = e.pasoActual ?: return
        val el = e.eleccion
        val nueva = when (paso.id) {
            "superior" -> el.copy(superior = p, inferior = if (p.grupo == "completo") null else el.inferior)
            "inferior" -> el.copy(inferior = p)
            "abrigo" -> el.copy(abrigo = p)
            "calzado" -> el.copy(calzado = p)
            else -> el.copy(accesorios = if (el.accesorios.any { it.id == p.id }) el.accesorios.filterNot { it.id == p.id } else el.accesorios + p)
        }
        _estado.update { it.copy(eleccion = nueva, outfitId = null, puesta = false, favorita = false, planeadaPara = null) }
        if (paso.multiple) cargarOpciones() else siguiente()
    }

    /** "Sin abrigo", "Sin zapatos", "Sin accesorios". */
    fun omitir() {
        val paso = _estado.value.pasoActual ?: return
        _estado.update {
            val el = it.eleccion
            it.copy(
                eleccion = when (paso.id) {
                    "abrigo" -> el.copy(abrigo = null)
                    "calzado" -> el.copy(calzado = null)
                    "accesorio" -> el.copy(accesorios = emptyList())
                    else -> el
                },
                outfitId = null,
            )
        }
        siguiente()
    }

    fun reiniciar() {
        _estado.update { it.copy(eleccion = Eleccion(), verAlterno = false, outfitId = null, puesta = false, favorita = false, planeadaPara = null, paso = 0) }
        cargarOpciones()
    }

    // ------------------------------------------------------------------ resumen
    private fun cargarResumen() {
        trabajoResumen?.cancel()
        _estado.update { it.copy(notas = emptyList(), analizando = true, opinion = null, errorOpinion = null) }
        trabajoResumen = viewModelScope.launch {
            try {
                val e = _estado.value
                val (notas, pregunta) = repo.analisis(e.eleccion.prendas.map { it.id }, e.para)
                _estado.update { it.copy(notas = notas, analizando = false) }
                opinar(pregunta)
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                _estado.update { it.copy(analizando = false, notas = listOf(traducir(err))) }
            }
        }
    }

    private var ultimaPregunta = ""

    private suspend fun opinar(pregunta: String) {
        ultimaPregunta = pregunta
        _estado.update { it.copy(opinando = true, errorOpinion = null, opinion = null) }
        try {
            val r = repo.opinionIA(pregunta)
            _estado.update { it.copy(opinando = false, opinion = r) }
        } catch (c: CancellationException) {
            throw c
        } catch (err: Exception) {
            _estado.update { it.copy(opinando = false, errorOpinion = "${err.message ?: "La IA no pudo opinar esta vez."} El análisis de arriba sigue siendo válido.") }
        }
    }

    fun reintentarOpinion() {
        if (ultimaPregunta.isBlank()) return cargarResumen()
        trabajoResumen = viewModelScope.launch { opinar(ultimaPregunta) }
    }

    /** "Ver cómo se ve" necesita la pinta guardada: se crea si aún no existe. */
    suspend fun outfitParaVista(): String = asegurarOutfit()

    private suspend fun asegurarOutfit(): String {
        _estado.value.outfitId?.let { return it }
        val e = _estado.value
        return repo.crearOutfit(e.eleccion.prendas, e.para).also { id -> _estado.update { it.copy(outfitId = id) } }
    }

    private fun accion(trabajo: suspend () -> Unit) {
        if (_estado.value.guardando) return
        _estado.update { it.copy(guardando = true, mensaje = null) }
        viewModelScope.launch {
            try {
                trabajo()
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                _estado.update { it.copy(mensaje = traducir(err), mensajeOk = false) }
            } finally {
                _estado.update { it.copy(guardando = false) }
            }
        }
    }

    fun ponerHoy() = accion {
        val nueva = repo.ponerHoy(asegurarOutfit())
        val texto = if (nueva) "¡Listo! Quedó en tu historial y en Mis pintas. Que te vaya bien hoy." else "Ya la tenías registrada hoy."
        _estado.update { it.copy(puesta = true, mensaje = texto, mensajeOk = true) }
    }

    fun guardarFavorita() = accion {
        repo.favorita(asegurarOutfit(), true)
        _estado.update { it.copy(favorita = true, mensaje = "Guardada en tus favoritas. La encuentras en Mis pintas.", mensajeOk = true) }
    }

    fun fechaPlan(fecha: String) = _estado.update { it.copy(fechaPlan = fecha) }

    /** "Guardar en el calendario" (planear() en docs/armar.js). */
    fun planear() {
        val e = _estado.value
        if (e.fechaPlan < hoy) return _estado.update { it.copy(mensaje = "Elige una fecha de hoy en adelante.", mensajeOk = false) }
        accion {
            val id = asegurarOutfit()
            val mismoDia = e.fechaPlan == e.para.fecha
            repo.planear(e.fechaPlan, id, if (mismoDia) e.para.momento else null, if (mismoDia) e.para.evento else null)
            val cuando = if (e.fechaPlan == hoy) "hoy" else "el ${ReglasArmar.fechaLarga(e.fechaPlan)}"
            _estado.update { it.copy(planeadaPara = e.fechaPlan, mensaje = "Guardada en tu calendario para $cuando.", mensajeOk = true) }
        }
    }

    companion object {
        fun fabrica(para: ParaDia) = viewModelFactory {
            initializer { ArmarViewModel((this[APPLICATION_KEY] as ArmarioApp).contenedor.pintas, para) }
        }
    }
}

object ReglasArmar {
    private val es = java.util.Locale.forLanguageTag("es-CO")

    /** "martes, 8 de diciembre" */
    fun fechaLarga(fecha: String): String =
        LocalDate.parse(fecha).format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", es))

    /** nombreDia de docs/armar.js: "hoy" o "el martes, 8 dic". */
    fun nombreDia(fecha: String, hoy: String): String =
        if (fecha == hoy) "hoy"
        else "el " + LocalDate.parse(fecha).format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMM", es)).replace(".", "")

    /** "📅 Para hoy · Reunión · 9:00 (oficina)" */
    fun textoPara(para: ParaDia, hoy: String): String? {
        val fecha = para.fecha ?: return null
        return "📅 Para ${nombreDia(fecha, hoy)}" + (para.momento?.let { " · $it" } ?: "") + (para.plan?.let { " (${it.lowercase(es)})" } ?: "")
    }

    /** Quita el formato markdown simple (negritas, viñetas) de la respuesta de la IA para mostrarla como texto. */
    fun textoPlano(md: String): String = md
        .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
        .replace(Regex("(?m)^\\s*[-*]\\s+"), "• ")
        .replace(Regex("(?m)^#+\\s*"), "")
        .trim()
}
