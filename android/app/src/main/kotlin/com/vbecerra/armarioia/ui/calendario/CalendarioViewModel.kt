package com.vbecerra.armarioia.ui.calendario

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.PlaneadaCal
import com.vbecerra.armarioia.datos.Preferencias
import com.vbecerra.armarioia.datos.Clima
import com.vbecerra.armarioia.datos.ReglasCalendario
import com.vbecerra.armarioia.datos.RepositorioCalendario
import com.vbecerra.armarioia.datos.EventoGoogle
import com.vbecerra.armarioia.datos.TokenGoogleVencido
import com.vbecerra.armarioia.datos.UsoCal
import com.vbecerra.armarioia.datos.hoyBogota
import com.vbecerra.armarioia.datos.traducir
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoCalendario(
    val hoy: String = "",
    val mes: YearMonth = YearMonth.now(),
    val elegido: String = "",
    val cargando: Boolean = true,
    val planeadas: List<PlaneadaCal> = emptyList(),
    val usadas: List<UsoCal> = emptyList(),
    val eventosGoogle: List<EventoGoogle> = emptyList(),
    val pronosticos: List<Clima> = emptyList(),
    val cargandoPronostico: Boolean = true,
    val errorPronostico: String? = null,
    val googleConectado: Boolean = false,
    val verificandoGoogle: Boolean = true,
    val cargandoGoogle: Boolean = false,
    val errorGoogle: String? = null,
    val urls: Map<String, String> = emptyMap(),
    val mensaje: String? = null,
    val ocupado: Boolean = false,
    val quitando: PlaneadaCal? = null,
) {
    val dias get() = ReglasCalendario.dias(mes)
    fun planeadasDe(f: String) = planeadas.filter { it.fecha == f }
    fun usadasDe(f: String) = usadas.filter { it.fecha == f }
    val futuro get() = elegido >= hoy

    /**
     * Miniatura del día: la imagen de IA de la primera pinta planeada, o la primera foto de sus prendas.
     * Si ese día no había nada planeado, la de la última pinta que te pusiste (antes esos días solo
     * tenían un punto de 6 dp y parecía que "Me la pongo hoy" no había quedado en el calendario).
     */
    fun miniatura(f: String): String? {
        val o = planeadasDe(f).firstNotNullOfOrNull { it.outfits } ?: usadasDe(f).lastOrNull { it.outfits != null }?.outfits ?: return null
        return o.vistaPath?.let { urls[it] } ?: o.prendas.firstNotNullOfOrNull { p -> p.fotoPath?.let { urls[it] } }
    }
}

class CalendarioViewModel(
    private val repo: RepositorioCalendario,
    private val preferencias: Preferencias,
    dia: String?,
    /** Cuántas veces cambió "lo de hoy" en otras pantallas (Contenedor.cambiosHoy). */
    private val cambios: StateFlow<Int> = MutableStateFlow(0),
) : ViewModel() {

    /** Se revisa al volver a la pantalla: si quedó abierta de un día para otro, "hoy" cambia. */
    private var hoy = hoyBogota()
    private var cambiosVistos = cambios.value
    private val elegidoInicial = dia?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess } ?: hoy
    private val _estado = MutableStateFlow(
        EstadoCalendario(hoy = hoy, elegido = elegidoInicial, mes = YearMonth.from(LocalDate.parse(elegidoInicial))),
    )
    val estado: StateFlow<EstadoCalendario> = _estado.asStateFlow()
    private var trabajo: Job? = null
    private var trabajoPronostico: Job? = null
    private var tokenGoogle: String? = null
    private var autorizacionGoogleEnCurso = false

    init {
        cargar()
        actualizarPronostico()
    }

    fun actualizarPronostico() {
        trabajoPronostico?.cancel()
        _estado.update { it.copy(cargandoPronostico = true, errorPronostico = null) }
        trabajoPronostico = viewModelScope.launch {
            try {
                val pronosticos = repo.pronosticoSemana()
                _estado.update { it.copy(pronosticos = pronosticos, cargandoPronostico = false) }
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                _estado.update {
                    it.copy(
                        pronosticos = emptyList(),
                        cargandoPronostico = false,
                        errorPronostico = traducir(err),
                    )
                }
            }
        }
    }

    fun cargar() {
        trabajo?.cancel() // descarta la respuesta de un mes anterior si se cambia rápido
        cambiosVistos = cambios.value
        val (desde, hasta) = ReglasCalendario.rango(_estado.value.mes)
        val token = tokenGoogle
        _estado.update {
            it.copy(cargando = true, mensaje = null, cargandoGoogle = token != null, errorGoogle = null)
        }
        trabajo = viewModelScope.launch {
            try {
                var eventos = emptyList<EventoGoogle>()
                var errorGoogle: String? = null
                if (token != null) {
                    try {
                        eventos = repo.eventosGoogle(token, desde.toString(), hasta.toString())
                    } catch (c: CancellationException) {
                        throw c
                    } catch (err: Exception) {
                        errorGoogle = err.message ?: "No se pudieron cargar los eventos de Google Calendar."
                        if (err is TokenGoogleVencido) tokenGoogle = null
                    }
                }
                val (planeadas, usadas) = repo.mes(desde.toString(), hasta.toString())
                val rutas = (planeadas.map { it.outfits } + usadas.map { it.outfits })
                    .flatMap { o -> listOfNotNull(o?.vistaPath) + o?.prendas.orEmpty().mapNotNull { it.fotoPath } }
                    .distinct().filter { it !in _estado.value.urls }
                val urls = if (rutas.isEmpty()) emptyMap() else runCatching { repo.firmar(rutas) }.getOrDefault(emptyMap())
                _estado.update {
                    it.copy(
                        cargando = false,
                        planeadas = planeadas,
                        usadas = usadas,
                        eventosGoogle = eventos,
                        googleConectado = tokenGoogle != null,
                        cargandoGoogle = false,
                        errorGoogle = errorGoogle,
                        urls = it.urls + urls,
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                val m = traducir(err)
                _estado.update {
                    it.copy(cargando = false,
                        cargandoGoogle = false,
                        mensaje = if ("pintas_planeadas" in m) "Falta actualizar la base de datos (migración del calendario)." else m)
                }
            }
        }
    }

    /**
     * Al volver a Calendario: reconecta Google en silencio solo si esta misma cuenta lo conectó antes en este
     * teléfono. Así, si otra persona entra con su cuenta en el mismo teléfono, no ve los eventos de la anterior.
     */
    fun alVolver(reconectar: () -> Unit) {
        // Pasó la medianoche con la pantalla abierta, o algo cambió en otra pantalla (Viajes, Mis pintas…).
        val ahora = hoyBogota()
        if (ahora != hoy) {
            val antes = hoy
            hoy = ahora
            _estado.update {
                if (it.elegido == antes) it.copy(hoy = ahora, elegido = ahora, mes = YearMonth.from(LocalDate.parse(ahora)))
                else it.copy(hoy = ahora)
            }
            cargar()
        } else if (cambios.value != cambiosVistos) {
            cargar()
        }
        viewModelScope.launch {
            val usuario = repo.usuarioId()
            if (usuario != null && preferencias.googleCalendarUsuario.first() == usuario) {
                reconectar()
            } else {
                if (tokenGoogle != null) desconectarGoogle()
                _estado.update { it.copy(verificandoGoogle = false) }
            }
        }
    }

    fun conectarGoogle(token: String) {
        if (token.isBlank()) return mostrarErrorGoogle("Google no entregó un token de acceso.")
        autorizacionGoogleEnCurso = false
        val mismoToken = token == tokenGoogle
        tokenGoogle = token
        _estado.update { it.copy(googleConectado = true, verificandoGoogle = false, errorGoogle = null) }
        viewModelScope.launch { repo.usuarioId()?.let { preferencias.cambiarGoogleCalendarUsuario(it) } }
        // Al volver a la pantalla Google suele devolver el mismo token: no hace falta recargar el mes.
        if (!mismoToken) cargar()
    }

    fun iniciarAutorizacionGoogle(): Boolean {
        if (autorizacionGoogleEnCurso) return false
        autorizacionGoogleEnCurso = true
        _estado.update { it.copy(verificandoGoogle = true, errorGoogle = null) }
        return true
    }

    fun desconectarGoogle() {
        autorizacionGoogleEnCurso = false
        trabajo?.cancel()
        tokenGoogle = null
        _estado.update {
            it.copy(
                eventosGoogle = emptyList(),
                googleConectado = false,
                verificandoGoogle = false,
                cargandoGoogle = false,
                errorGoogle = null,
            )
        }
    }

    fun mostrarErrorGoogle(mensaje: String) {
        autorizacionGoogleEnCurso = false
        _estado.update { it.copy(errorGoogle = mensaje, verificandoGoogle = false, cargandoGoogle = false) }
    }

    fun moverMes(n: Long) {
        _estado.update { it.copy(mes = it.mes.plusMonths(n)) }
        cargar()
    }

    fun elegir(f: String) {
        val mes = YearMonth.from(LocalDate.parse(f))
        val cambioMes = mes != _estado.value.mes
        _estado.update { it.copy(elegido = f, mes = mes) }
        if (cambioMes) cargar()
    }

    fun ponerHoy(outfitId: String) {
        if (_estado.value.ocupado) return
        _estado.update { it.copy(ocupado = true) }
        viewModelScope.launch {
            try {
                repo.ponerHoy(outfitId) // si ya estaba registrada hoy no se repite; al recargar sale "✓ Puesta hoy"
                cargar()
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                _estado.update { it.copy(mensaje = traducir(err)) }
            } finally {
                _estado.update { it.copy(ocupado = false) }
            }
        }
    }

    fun pedirQuitar(p: PlaneadaCal?) = _estado.update { it.copy(quitando = p) }

    fun quitar() {
        val p = _estado.value.quitando ?: return
        _estado.update { it.copy(quitando = null, ocupado = true) }
        viewModelScope.launch {
            try {
                repo.quitar(p.id)
                cargar()
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                _estado.update { it.copy(mensaje = traducir(err)) }
            } finally {
                _estado.update { it.copy(ocupado = false) }
            }
        }
    }

    fun vistaGenerada(ruta: String, url: String) = _estado.update { it.copy(urls = it.urls + (ruta to url)) }.also { cargar() }

    companion object {
        fun fabrica(dia: String?) = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ArmarioApp).contenedor
                CalendarioViewModel(c.calendario, c.preferencias, dia, c.cambiosHoy)
            }
        }
    }
}
