package com.vbecerra.armarioia.ui.hoy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.Candidato
import com.vbecerra.armarioia.datos.Clima
import com.vbecerra.armarioia.datos.CoordenadasActuales
import com.vbecerra.armarioia.datos.PedidoDia
import com.vbecerra.armarioia.datos.PintaPlaneada
import com.vbecerra.armarioia.datos.ReglasHoy
import com.vbecerra.armarioia.datos.RepositorioHoy
import com.vbecerra.armarioia.datos.traducir
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoHoy(
    val fecha: String = "",
    val saludo: String = "Hoy",
    // clima
    val clima: Clima? = null,
    val cargandoClima: Boolean = true,
    val errorClima: String? = null,
    val ubicacionActual: CoordenadasActuales? = null,
    // pinta planeada en el calendario
    val planeadas: List<PintaPlaneada> = emptyList(),
    val puestas: Set<String> = emptySet(),
    val recienPuestas: Set<String> = emptySet(),
    val registrando: String? = null,
    // "¿Cómo va tu día?"
    val animo: String? = null,
    val plan: String? = null,
    val saleDeNoche: Boolean = false,
    val enOtraCiudad: Boolean = false,
    val ciudad: String = "",
    val aviso: String? = null,
    // sugerencias
    val sugiriendo: Boolean = false,
    val yaSugirio: Boolean = false,
    val diaId: String? = null,
    val candidatos: List<Candidato> = emptyList(),
    val descartados: Set<Int> = emptySet(),
    val aceptados: Set<Int> = emptySet(),
    val procesando: Int? = null,
    val sinCandidatos: String? = null,
    val urls: Map<String, String> = emptyMap(),
    // "No me gusta"
    val rechazando: Int? = null,
    val motivos: Set<String> = emptySet(),
    val otroMotivo: String = "",
    val avisoCopiar: String? = null,
) {
    val visibles get() = ReglasHoy.visibles(candidatos, descartados)
    val ciudadDestino get() = if (enOtraCiudad) ciudad.trim().ifEmpty { null } else null
    val mensajeClaude get() = ReglasHoy.mensajeClaude(fecha, plan, animo, saleDeNoche, ciudadDestino, diaId)
}

class HoyViewModel(private val repo: RepositorioHoy) : ViewModel() {

    private val _estado = MutableStateFlow(EstadoHoy(fecha = repo.hoy()))
    val estado: StateFlow<EstadoHoy> = _estado.asStateFlow()
    private var trabajoClima: Job? = null

    init {
        viewModelScope.launch {
            val apodo = async { repo.apodo() }
            val dia = async { runCatching { repo.diaDeHoy() }.getOrNull() }
            val planeadas = async { runCatching { repo.planeadasDeHoy() }.getOrNull() }
            // Si ya registró el día, se precargan sus valores (como la web).
            dia.await()?.let { d ->
                _estado.update {
                    it.copy(animo = d.animo, plan = d.planes, saleDeNoche = d.saleDeNoche, diaId = d.id,
                        enOtraCiudad = !d.ciudadDestino.isNullOrBlank(), ciudad = d.ciudadDestino.orEmpty())
                }
            }
            _estado.update { it.copy(saludo = "Hola, ${apodo.await()?.takeIf { a -> a.isNotBlank() } ?: "tú"}") }
            planeadas.await()?.let { (pintas, puestas) ->
                val rutas = pintas.flatMap { p ->
                    listOfNotNull(p.outfits?.vistaPath) + p.outfits?.prendas.orEmpty().mapNotNull { it.prendas?.fotoPath }
                }
                val urls = runCatching { repo.firmar(rutas) }.getOrDefault(emptyMap())
                _estado.update { it.copy(planeadas = pintas, puestas = puestas, urls = it.urls + urls) }
            }
        }
    }

    fun cargarClima() {
        trabajoClima?.cancel()
        _estado.update { it.copy(cargandoClima = true, errorClima = null) }
        trabajoClima = viewModelScope.launch {
            try {
                val clima = repo.clima(_estado.value.ciudadDestino, _estado.value.ubicacionActual)
                _estado.update { it.copy(clima = clima, cargandoClima = false) }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update {
                    it.copy(clima = null, cargandoClima = false,
                        errorClima = "No pude consultar el clima (${traducir(e)}). Igual puedo sugerirte outfits.")
                }
            }
        }
    }

    fun actualizarUbicacion(ubicacion: CoordenadasActuales?) {
        _estado.update { it.copy(ubicacionActual = ubicacion) }
        cargarClima()
    }

    private fun cambiar(f: (EstadoHoy) -> EstadoHoy) = _estado.update { f(it).copy(aviso = null) }

    /** Chips de selección única: tocar el elegido lo quita. */
    fun elegirAnimo(v: String) = cambiar { it.copy(animo = if (it.animo == v) null else v) }
    fun elegirPlan(v: String) = cambiar { it.copy(plan = if (it.plan == v) null else v) }
    fun saleDeNoche(v: Boolean) = cambiar { it.copy(saleDeNoche = v) }
    fun enOtraCiudad(v: Boolean) {
        val cambia = _estado.value.ciudadDestino != null
        cambiar { it.copy(enOtraCiudad = v) }
        if (!v && cambia) cargarClima()
    }
    fun ciudad(v: String) = cambiar { it.copy(ciudad = v.take(80)) }
    /** Al terminar de escribir la ciudad, el clima se consulta allá. */
    fun confirmarCiudad() { if (_estado.value.ciudadDestino != null) cargarClima() }

    fun sugerir() {
        val e = _estado.value
        if (e.sugiriendo) return
        if (e.plan == null) return _estado.update { it.copy(aviso = "Cuéntame qué vas a hacer hoy para elegir bien.") }
        _estado.update { it.copy(sugiriendo = true, aviso = null, sinCandidatos = null) }
        viewModelScope.launch {
            try {
                val r = repo.sugerir(PedidoDia(e.fecha, e.animo, e.plan, e.saleDeNoche, e.ciudadDestino, e.ubicacionActual))
                val urls = runCatching { repo.firmar(r.candidatos.flatMap { c -> c.prendas.mapNotNull { it.fotoPath } }) }
                    .getOrDefault(emptyMap())
                val sin = when {
                    r.candidatos.isNotEmpty() -> null
                    repo.totalPrendas() == 0 -> "Tu armario está vacío. Agrega algunas prendas en Armario y vuelve aquí."
                    else -> "No encontré combinaciones completas con tu ropa disponible. Necesito al menos una prenda de arriba " +
                        "+ una de abajo (o un vestido) y un calzado. Revisa tu armario."
                }
                _estado.update {
                    it.copy(
                        sugiriendo = false, yaSugirio = true, diaId = r.dia?.id ?: it.diaId,
                        clima = r.clima ?: it.clima, candidatos = r.candidatos, descartados = emptySet(), aceptados = emptySet(),
                        urls = it.urls + urls, sinCandidatos = sin,
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                _estado.update { it.copy(sugiriendo = false, aviso = traducir(err)) }
            }
        }
    }

    /** "Otra opción": se descarta y entra la siguiente. */
    fun otraOpcion(indice: Int) = _estado.update { it.copy(descartados = it.descartados + indice) }

    /** "Me lo pongo": outfit + sugerencia aceptada + uso. */
    fun aceptar(indice: Int) {
        val e = _estado.value
        val c = e.candidatos.getOrNull(indice) ?: return
        val diaId = e.diaId ?: return
        if (e.procesando != null) return
        _estado.update { it.copy(procesando = indice, aviso = null) }
        viewModelScope.launch {
            try {
                repo.aceptar(c, diaId, e.plan)
                _estado.update { it.copy(procesando = null, aceptados = it.aceptados + indice) }
            } catch (cx: CancellationException) {
                throw cx
            } catch (err: Exception) {
                _estado.update { it.copy(procesando = null, aviso = traducir(err)) }
            }
        }
    }

    // ------------------------------------------------------------------ "No me gusta"
    fun abrirRechazo(indice: Int) = _estado.update { it.copy(rechazando = indice, motivos = emptySet(), otroMotivo = "") }
    fun cancelarRechazo() = _estado.update { it.copy(rechazando = null) }
    fun alternarMotivo(m: String) = _estado.update { it.copy(motivos = if (m in it.motivos) it.motivos - m else it.motivos + m) }
    fun otroMotivo(v: String) = _estado.update { it.copy(otroMotivo = v.take(200)) }

    fun guardarRechazo() {
        val e = _estado.value
        val indice = e.rechazando ?: return
        val c = e.candidatos.getOrNull(indice) ?: return
        val diaId = e.diaId ?: return
        // Los motivos en el orden de la lista, y luego "Otro" (como guardarRechazo en docs/hoy.js)
        val motivos = ReglasHoy.MOTIVOS.filter { it in e.motivos } + listOfNotNull(e.otroMotivo.trim().ifEmpty { null })
        _estado.update { it.copy(procesando = indice) }
        viewModelScope.launch {
            try {
                repo.rechazar(c, diaId, e.plan, motivos)
                _estado.update { it.copy(procesando = null, rechazando = null, descartados = it.descartados + indice) }
            } catch (cx: CancellationException) {
                throw cx
            } catch (err: Exception) {
                _estado.update { it.copy(procesando = null, rechazando = null, aviso = traducir(err)) }
            }
        }
    }

    // ------------------------------------------------------------------ pinta planeada
    fun meLaPongo(outfitId: String) {
        if (_estado.value.registrando != null) return
        _estado.update { it.copy(registrando = outfitId, aviso = null) }
        viewModelScope.launch {
            try {
                repo.registrarUso(outfitId, _estado.value.diaId)
                _estado.update { it.copy(registrando = null, puestas = it.puestas + outfitId, recienPuestas = it.recienPuestas + outfitId) }
            } catch (cx: CancellationException) {
                throw cx
            } catch (err: Exception) {
                _estado.update { it.copy(registrando = null, aviso = traducir(err)) }
            }
        }
    }

    fun mensajeCopiado() = _estado.update { it.copy(avisoCopiar = "Copiado. Pégalo en un chat de Claude con el conector Armario activo.") }

    companion object {
        val Fabrica = viewModelFactory {
            initializer { HoyViewModel((this[APPLICATION_KEY] as ArmarioApp).contenedor.hoy) }
        }
    }
}
