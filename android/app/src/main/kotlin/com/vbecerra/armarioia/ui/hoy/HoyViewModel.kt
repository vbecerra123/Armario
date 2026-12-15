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
import com.vbecerra.armarioia.datos.PintaPuesta
import com.vbecerra.armarioia.datos.Prenda
import com.vbecerra.armarioia.ui.componentes.PrendaLavar
import com.vbecerra.armarioia.datos.Preferencias
import com.vbecerra.armarioia.datos.RepositorioEstadisticas
import com.vbecerra.armarioia.datos.RepositorioRetos
import kotlinx.coroutines.flow.first
import com.vbecerra.armarioia.datos.ReglasHoy
import com.vbecerra.armarioia.datos.RepositorioHoy
import com.vbecerra.armarioia.datos.traducir
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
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
    // lo de hoy: pintas planeadas en el calendario y lo que ya te pusiste (desde cualquier pantalla)
    val planeadas: List<PintaPlaneada> = emptyList(),
    /** Ids de las pintas que ya te pusiste hoy. */
    val puestas: Set<String> = emptySet(),
    /** Lo que te pusiste hoy sin haberlo planeado (desde Armar, Mis pintas, una sugerencia, la web…). */
    val puestasHoy: List<PintaPuesta> = emptyList(),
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
    // Fase 12: una prenda olvidada para darle una oportunidad
    val olvidada: Prenda? = null,
    val conOlvidada: String? = null,
    // Fase 14: "¿Algo va para lavar?" después de "Me lo pongo"
    val paraLavar: List<PrendaLavar>? = null,
    // Fase 17: racha y reto activo
    val racha: Int = 0,
    val textoReto: String? = null,
) {
    val visibles get() = ReglasHoy.visibles(candidatos, descartados)
    val ciudadDestino get() = if (enOtraCiudad) ciudad.trim().ifEmpty { null } else null
    val mensajeClaude get() = ReglasHoy.mensajeClaude(fecha, plan, animo, saleDeNoche, ciudadDestino, diaId)
}

class HoyViewModel(
    private val repo: RepositorioHoy,
    private val estadisticas: RepositorioEstadisticas? = null,
    private val preferencias: Preferencias? = null,
    private val retos: RepositorioRetos? = null,
    /** Cuántas veces cambió "lo de hoy" en otras pantallas (Contenedor.cambiosHoy). */
    private val cambios: StateFlow<Int> = MutableStateFlow(0),
) : ViewModel() {

    private val _estado = MutableStateFlow(EstadoHoy(fecha = repo.hoy()))
    val estado: StateFlow<EstadoHoy> = _estado.asStateFlow()
    private var trabajoClima: Job? = null
    private var trabajoHoy: Job? = null

    /**
     * Hoy queda siempre en la base de la navegación, así que este ViewModel vive toda la sesión.
     * Antes cargaba solo al crearse: lo que se marcaba en otras pantallas no aparecía hasta cerrar la app.
     */
    private var cambiosVistos = cambios.value
    private var primeraVuelta = true
    private var ubicacionPedida = false

    init { cargarDia() }

    /** Todo lo del día: lo que ya registró en `dias`, lo de hoy, la prenda olvidada y la racha. */
    private fun cargarDia() {
        viewModelScope.launch {
            val apodo = async { repo.apodo() }
            val dia = async { runCatching { repo.diaDeHoy() }.getOrNull() }
            // Si ya registró el día, se precargan sus valores (como la web).
            dia.await()?.let { d ->
                _estado.update {
                    it.copy(animo = d.animo, plan = d.planes, saleDeNoche = d.saleDeNoche, diaId = d.id,
                        enOtraCiudad = !d.ciudadDestino.isNullOrBlank(), ciudad = d.ciudadDestino.orEmpty())
                }
            }
            _estado.update { it.copy(saludo = "Hola, ${apodo.await()?.takeIf { a -> a.isNotBlank() } ?: "tú"}") }
        }
        cargarLoDeHoy()
        cargarOlvidada()
        cargarRetos()
    }

    /** Lo planeado para hoy y lo que ya te pusiste, venga de la pantalla que venga (o de la web, o de Claude). */
    private fun cargarLoDeHoy() {
        trabajoHoy?.cancel()
        trabajoHoy = viewModelScope.launch {
            try {
                val lo = repo.loDeHoy()
                // Se firman de nuevo: las URLs duran una hora y Hoy puede quedar abierta todo el día.
                val urls = runCatching { repo.firmar(lo.rutas) }.getOrDefault(emptyMap())
                ensureActive()
                _estado.update {
                    it.copy(planeadas = lo.planeadas, puestas = lo.idsPuestas, puestasHoy = lo.puestasSinPlan, urls = it.urls + urls)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                // Sin red: se queda lo que ya se mostraba.
            }
        }
    }

    /**
     * Cada vez que Hoy vuelve a verse (desde otra pestaña, o la app vuelve del fondo). Si pasó la medianoche,
     * empieza el día de cero; si no, trae lo de hoy, y la racha si algo cambió en otra pantalla.
     */
    fun alVolver() {
        if (repo.hoy() != _estado.value.fecha) return nuevoDia()
        if (primeraVuelta) {
            primeraVuelta = false // init acaba de cargarlo todo
            return
        }
        cargarLoDeHoy()
        if (cambios.value != cambiosVistos) {
            cambiosVistos = cambios.value
            cargarOlvidada()
            cargarRetos()
        }
    }

    /** La app quedó abierta de un día para otro: el ánimo, el plan y las sugerencias de ayer ya no sirven. */
    private fun nuevoDia() {
        val antes = _estado.value
        trabajoHoy?.cancel()
        _estado.value = EstadoHoy(fecha = repo.hoy(), saludo = antes.saludo, ubicacionActual = antes.ubicacionActual)
        primeraVuelta = false
        cambiosVistos = cambios.value
        cargarDia()
        cargarClima()
    }

    /** Después de registrar una pinta aquí: cambian lo de hoy, la racha y quizá la prenda olvidada. */
    private fun alRegistrarPuesta() {
        cambiosVistos = cambios.value
        cargarLoDeHoy()
        cargarOlvidada()
        cargarRetos()
    }

    /** El permiso de ubicación se pide una vez por sesión: si lo niega, no vuelve a salir cada vez que abre Hoy. */
    fun pedirUbicacionPrimeraVez(): Boolean {
        if (ubicacionPedida) return false
        ubicacionPedida = true
        return true
    }

    /** Sin permiso de ubicación: el clima de la ciudad del perfil, si todavía no se tiene. */
    fun climaSinUbicacion() {
        if (_estado.value.clima == null && trabajoClima?.isActive != true) cargarClima()
    }

    /** Fase 17: la racha y el reto activo, para la tarjeta pequeña de Hoy. */
    private fun cargarRetos() {
        val r = retos ?: return
        viewModelScope.launch {
            val resumen = runCatching { r.resumen() }.getOrNull() ?: return@launch
            _estado.update {
                it.copy(racha = resumen.racha,
                    textoReto = resumen.progreso?.takeIf { resumen.activo?.estado == "activo" }?.texto)
            }
        }
    }

    /** Fase 12: la prenda olvidada más antigua que no se pospuso con "Ahora no". */
    private fun cargarOlvidada() {
        val est = estadisticas ?: return
        viewModelScope.launch {
            val hoy = repo.hoy()
            val pospuestas = preferencias?.olvidadasPospuestas?.first().orEmpty().filterValues { it >= hoy }
            // Sin red se queda la que había; si ya no hay olvidadas (te la acabas de poner), la tarjeta se va.
            val olvidadas = runCatching { est.olvidadas(60, 10) }.getOrNull() ?: return@launch
            val p = olvidadas.firstOrNull { it.id !in pospuestas }
            val urls = p?.fotoPath?.let { ruta -> runCatching { repo.firmar(listOf(ruta)) }.getOrNull() }.orEmpty()
            _estado.update { it.copy(olvidada = p, urls = it.urls + urls) }
        }
    }

    /** "Ahora no": no se vuelve a ofrecer en 7 días. */
    fun posponerOlvidada() {
        val p = _estado.value.olvidada ?: return
        _estado.update { it.copy(olvidada = null) }
        val hoy = repo.hoy()
        viewModelScope.launch {
            preferencias?.posponerOlvidada(p.id, java.time.LocalDate.parse(hoy).plusDays(7).toString(), hoy)
        }
    }

    /** "Sugerirme con ella": las propuestas incluyen la prenda olvidada (si no eligió plan, se usa "Día normal"). */
    fun sugerirConOlvidada() {
        val p = _estado.value.olvidada ?: return
        if (_estado.value.plan == null) _estado.update { it.copy(plan = "Día normal") }
        sugerir(incluir = p.id)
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

    fun sugerir() = sugerir(incluir = null)

    private fun sugerir(incluir: String?) {
        val e = _estado.value
        if (e.sugiriendo) return
        if (e.plan == null) return _estado.update { it.copy(aviso = "Cuéntame qué vas a hacer hoy para elegir bien.") }
        _estado.update { it.copy(sugiriendo = true, aviso = null, sinCandidatos = null, conOlvidada = incluir) }
        viewModelScope.launch {
            try {
                val r = repo.sugerir(PedidoDia(e.fecha, e.animo, e.plan, e.saleDeNoche, e.ciudadDestino, e.ubicacionActual, incluir))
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
                _estado.update {
                    it.copy(procesando = null, aceptados = it.aceptados + indice,
                        paraLavar = c.prendas.map { p -> PrendaLavar(p.id, p.nombre, p.grupo) })
                }
                alRegistrarPuesta()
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
                // Si ya la habías registrado en otra pantalla, no se cuenta dos veces ni se pregunta por la lavandería.
                val nueva = repo.registrarUso(outfitId, _estado.value.diaId)
                val prendas = if (!nueva) emptyList() else _estado.value.planeadas.firstOrNull { it.outfits?.id == outfitId }
                    ?.outfits?.prendas.orEmpty().mapNotNull { it.prendas }
                    .map { PrendaLavar(it.id, it.nombre, it.categorias?.grupo?.ifBlank { null } ?: repo.grupoDe(it.id)) }
                _estado.update {
                    it.copy(registrando = null, puestas = it.puestas + outfitId,
                        recienPuestas = if (nueva) it.recienPuestas + outfitId else it.recienPuestas,
                        paraLavar = prendas.ifEmpty { null })
                }
                alRegistrarPuesta()
            } catch (cx: CancellationException) {
                throw cx
            } catch (err: Exception) {
                _estado.update { it.copy(registrando = null, aviso = traducir(err)) }
            }
        }
    }

    /** Fase 14: las prendas elegidas pasan a la lavandería (y salen de las sugerencias hasta "Ya lavé todo"). */
    fun mandarALavar(ids: Set<String>) {
        _estado.update { it.copy(paraLavar = null) }
        viewModelScope.launch {
            try {
                repo.mandarALavar(ids)
                _estado.update { it.copy(aviso = null) }
            } catch (cx: CancellationException) {
                throw cx
            } catch (err: Exception) {
                _estado.update { it.copy(aviso = traducir(err)) }
            }
        }
    }

    fun cerrarLavanderia() = _estado.update { it.copy(paraLavar = null) }

    fun mensajeCopiado() = _estado.update { it.copy(avisoCopiar = "Copiado. Pégalo en un chat de Claude con el conector Armario activo.") }

    companion object {
        val Fabrica = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ArmarioApp).contenedor
                HoyViewModel(c.hoy, c.estadisticas, c.preferencias, c.retos, c.cambiosHoy)
            }
        }
    }
}
