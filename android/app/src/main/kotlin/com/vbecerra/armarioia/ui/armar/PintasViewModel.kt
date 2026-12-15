package com.vbecerra.armarioia.ui.armar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.FechaUso
import com.vbecerra.armarioia.datos.Pinta
import com.vbecerra.armarioia.datos.ReglasPintas
import com.vbecerra.armarioia.datos.RepositorioPintas
import com.vbecerra.armarioia.datos.traducir
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoPintas(
    val cargando: Boolean = true,
    val hoy: String = "",
    /** Si viene del calendario a elegir una pinta para ese día. */
    val paraFecha: String? = null,
    val pintas: List<Pinta> = emptyList(),
    val filtro: String = "todas",
    val estilo: String = "",
    val urls: Map<String, String> = emptyMap(),
    val ocupada: String? = null,
    val mensaje: String? = null,
    val mensajeOk: Boolean = false,
    val renombrando: Pinta? = null,
    val eliminando: Pinta? = null,
    /** Se eligió la pinta para `paraFecha`: la pantalla vuelve al calendario. */
    val planeadaPara: String? = null,
) {
    val visibles get() = ReglasPintas.filtrar(pintas, filtro)
    val subtitulo get() = if (cargando) "Cargando…" else ReglasPintas.subtitulo(pintas.size)
}

class PintasViewModel(private val repo: RepositorioPintas, paraFecha: String?) : ViewModel() {

    private val hoy = LocalDate.now(ZoneId.of("America/Bogota")).toString()
    private val _estado = MutableStateFlow(EstadoPintas(hoy = hoy, paraFecha = paraFecha?.takeIf { it >= hoy }))
    val estado: StateFlow<EstadoPintas> = _estado.asStateFlow()

    init { cargar() }

    fun cargar() {
        viewModelScope.launch {
            try {
                val estilo = async { runCatching { repo.estilo() }.getOrDefault("") }
                val pintas = ReglasPintas.tuyas(repo.pintas())
                val rutas = pintas.flatMap { p -> listOfNotNull(p.vistaPath) + p.prendas.mapNotNull { it.fotoPath } }.distinct()
                val urls = runCatching { repo.firmar(rutas) }.getOrDefault(emptyMap())
                _estado.update { it.copy(cargando = false, pintas = pintas, urls = it.urls + urls, estilo = estilo.await()) }
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                _estado.update { it.copy(cargando = false, mensaje = traducir(err), mensajeOk = false) }
            }
        }
    }

    fun filtro(f: String) = _estado.update { it.copy(filtro = f) }

    private fun cambiar(id: String, f: (Pinta) -> Pinta) =
        _estado.update { e -> e.copy(pintas = e.pintas.map { if (it.id == id) f(it) else it }) }

    private fun accion(p: Pinta, trabajo: suspend () -> Unit) {
        if (_estado.value.ocupada != null) return
        _estado.update { it.copy(ocupada = p.id, mensaje = null) }
        viewModelScope.launch {
            try {
                trabajo()
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                _estado.update { it.copy(mensaje = traducir(err), mensajeOk = false) }
            } finally {
                _estado.update { it.copy(ocupada = null) }
            }
        }
    }

    fun alternarFavorita(p: Pinta) = accion(p) {
        repo.favorita(p.id, !p.favorito)
        cambiar(p.id) { it.copy(favorito = !p.favorito) }
    }

    fun ponerHoy(p: Pinta) = accion(p) {
        // Si ya la habías registrado hoy (en Hoy o en el calendario), no se cuenta dos veces.
        val nueva = repo.ponerHoy(p.id)
        cambiar(p.id) { if (it.usos.any { u -> u.fecha == hoy }) it else it.copy(usos = it.usos + FechaUso(hoy)) }
        val texto = if (nueva) "¡Listo! Quedó en tu historial. Que te vaya bien hoy." else "Ya la tenías registrada hoy."
        _estado.update { it.copy(mensaje = texto, mensajeOk = true) }
    }

    fun pedirRenombrar(p: Pinta?) = _estado.update { it.copy(renombrando = p) }
    fun renombrar(nombre: String) {
        val p = _estado.value.renombrando ?: return
        val limpio = nombre.trim().take(60)
        _estado.update { it.copy(renombrando = null) }
        if (limpio.isEmpty() || limpio == p.nombre) return
        accion(p) {
            repo.renombrar(p.id, limpio)
            cambiar(p.id) { it.copy(nombre = limpio) }
        }
    }

    fun pedirEliminar(p: Pinta?) = _estado.update { it.copy(eliminando = p) }
    fun eliminar() {
        val p = _estado.value.eliminando ?: return
        _estado.update { it.copy(eliminando = null) }
        accion(p) {
            repo.eliminar(p)
            _estado.update { e -> e.copy(pintas = e.pintas.filterNot { it.id == p.id }) }
        }
    }

    /** "📅 Usar para …" (viene del calendario). */
    fun usarPara(p: Pinta) {
        val fecha = _estado.value.paraFecha ?: return
        accion(p) {
            repo.planear(fecha, p.id)
            _estado.update { it.copy(planeadaPara = fecha) }
        }
    }

    /** La imagen "Ver cómo se ve" se generó: se guarda su ruta y URL para mostrarla sin recargar. */
    fun vistaGenerada(id: String, ruta: String, url: String) {
        cambiar(id) { it.copy(vistaPath = ruta) }
        _estado.update { it.copy(urls = it.urls + (ruta to url)) }
    }

    companion object {
        fun fabrica(paraFecha: String?) = viewModelFactory {
            initializer { PintasViewModel((this[APPLICATION_KEY] as ArmarioApp).contenedor.pintas, paraFecha) }
        }
    }
}
