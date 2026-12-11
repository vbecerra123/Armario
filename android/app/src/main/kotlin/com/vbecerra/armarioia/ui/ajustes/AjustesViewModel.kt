package com.vbecerra.armarioia.ui.ajustes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.Perfil
import com.vbecerra.armarioia.datos.Preferencias
import com.vbecerra.armarioia.datos.RepositorioAjustes
import com.vbecerra.armarioia.datos.RepositorioAsistente
import com.vbecerra.armarioia.datos.ResumenDatos
import com.vbecerra.armarioia.datos.Sesion
import com.vbecerra.armarioia.datos.traducir
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoAjustes(
    val cargando: Boolean = true,
    val correo: String = "",
    val proveedor: String = "",
    val desde: String = "",
    val perfil: Perfil = Perfil(),
    val apodo: String = "",
    val ciudad: String = "",
    val estilo: String = "",
    val favoritos: Set<String> = emptySet(),
    val evitar: Set<String> = emptySet(),
    val tema: String = "sistema",
    val paleta: String = "lino",
    val detalle: String = "breve",
    val avisoManana: Boolean = false,
    val horaAviso: String = "06:30",
    val avisoNoche: Boolean = false,
    val avisoLavanderia: Boolean = false,
    val estadoAsistente: String = "Comprobando…",
    val resumen: ResumenDatos? = null,
    val clave: String = "",
    val confirmarEliminar: String = "",
    val ocupado: String? = null, // qué tarjeta está guardando
    val avisos: Map<String, Pair<String, Boolean>> = emptyMap(), // tarjeta → (texto, ok)
) {
    val nombre get() = apodo.ifBlank { correo.substringBefore('@') }
}

class AjustesViewModel(
    private val repo: RepositorioAjustes,
    private val asistente: RepositorioAsistente,
    private val preferencias: Preferencias,
    private val sesion: Sesion,
) : ViewModel() {

    private val _estado = MutableStateFlow(EstadoAjustes())
    val estado: StateFlow<EstadoAjustes> = _estado.asStateFlow()

    init {
        _estado.update { it.copy(correo = repo.correo(), proveedor = repo.proveedor(), desde = ReglasAjustes.miembroDesde(repo.creado())) }
        viewModelScope.launch { preferencias.tema.collect { t -> _estado.update { it.copy(tema = t) } } }
        viewModelScope.launch { preferencias.paleta.collect { p -> _estado.update { it.copy(paleta = p) } } }
        viewModelScope.launch { preferencias.detalle.collect { d -> _estado.update { it.copy(detalle = d) } } }
        viewModelScope.launch { preferencias.avisoManana.collect { v -> _estado.update { it.copy(avisoManana = v) } } }
        viewModelScope.launch { preferencias.horaAviso.collect { v -> _estado.update { it.copy(horaAviso = v) } } }
        viewModelScope.launch { preferencias.avisoNoche.collect { v -> _estado.update { it.copy(avisoNoche = v) } } }
        viewModelScope.launch { preferencias.avisoLavanderia.collect { v -> _estado.update { it.copy(avisoLavanderia = v) } } }
        viewModelScope.launch {
            try {
                val p = repo.perfil()
                _estado.update {
                    it.copy(cargando = false, perfil = p, apodo = p.apodo, ciudad = p.ciudad, estilo = p.estilo,
                        favoritos = p.coloresFavoritos.toSet(), evitar = p.coloresEvitar.toSet())
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update { it.copy(cargando = false, avisos = it.avisos + ("perfil" to (traducir(e) to false))) }
            }
        }
        viewModelScope.launch { runCatching { repo.resumen() }.getOrNull()?.let { r -> _estado.update { it.copy(resumen = r) } } }
        viewModelScope.launch { val s = asistente.estado(); _estado.update { it.copy(estadoAsistente = s) } }
    }

    fun apodo(v: String) = _estado.update { it.copy(apodo = v.take(40)) }
    fun ciudad(v: String) = _estado.update { it.copy(ciudad = v.take(80)) }
    fun estilo(v: String) = _estado.update { it.copy(estilo = v.take(400)) }
    fun clave(v: String) = _estado.update { it.copy(clave = v) }
    fun confirmarEliminar(v: String) = _estado.update { it.copy(confirmarEliminar = v) }

    /** Un color no puede estar en las dos listas (pintarColores en docs/ajustes.js). */
    fun alternarFavorito(c: String) = _estado.update {
        if (c in it.favoritos) it.copy(favoritos = it.favoritos - c) else it.copy(favoritos = it.favoritos + c, evitar = it.evitar - c)
    }
    fun alternarEvitar(c: String) = _estado.update {
        if (c in it.evitar) it.copy(evitar = it.evitar - c) else it.copy(evitar = it.evitar + c, favoritos = it.favoritos - c)
    }

    fun tema(t: String) = viewModelScope.launch { preferencias.cambiarTema(t) }
    fun paleta(p: String) = viewModelScope.launch { preferencias.cambiarPaleta(p) }
    fun detalle(d: String) = viewModelScope.launch { preferencias.cambiarDetalle(d) }

    // Avisos: al guardarse, ArmarioApp los vuelve a programar en WorkManager.
    fun avisoManana(v: Boolean) = viewModelScope.launch { preferencias.cambiarAvisoManana(v) }
    fun horaAviso(hora: Int, minuto: Int) = viewModelScope.launch {
        preferencias.cambiarHoraAviso("%02d:%02d".format(java.util.Locale.ROOT, hora, minuto))
    }
    fun avisoNoche(v: Boolean) = viewModelScope.launch { preferencias.cambiarAvisoNoche(v) }
    fun avisoLavanderia(v: Boolean) = viewModelScope.launch { preferencias.cambiarAvisoLavanderia(v) }

    /** "Desconectar Google Calendar": la app deja de reconectarse sola al abrir Calendario. */
    fun olvidarGoogleCalendar() = viewModelScope.launch { preferencias.cambiarGoogleCalendarUsuario(null) }

    private fun guardar(tarjeta: String, exito: String, trabajo: suspend () -> Unit) {
        if (_estado.value.ocupado != null) return
        _estado.update { it.copy(ocupado = tarjeta, avisos = it.avisos - tarjeta) }
        viewModelScope.launch {
            val aviso = try {
                trabajo(); exito to true
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                traducir(e) to false
            }
            _estado.update { it.copy(ocupado = null, avisos = it.avisos + (tarjeta to aviso)) }
        }
    }

    fun guardarPerfil() = guardar("perfil", "Perfil guardado") {
        val e = _estado.value
        val p = repo.guardarPerfil(e.apodo, e.ciudad, e.estilo, e.perfil)
        _estado.update { it.copy(perfil = p, apodo = p.apodo, ciudad = p.ciudad, estilo = p.estilo) }
    }

    fun guardarColores() = guardar("colores", "Colores guardados") {
        val e = _estado.value
        repo.guardarColores(e.favoritos.toList(), e.evitar.toList())
    }

    fun cambiarClave() {
        if (_estado.value.clave.length < 8) {
            return _estado.update { it.copy(avisos = it.avisos + ("clave" to ("La contraseña debe tener al menos 8 caracteres." to false))) }
        }
        guardar("clave", "Contraseña actualizada") {
            repo.cambiarContrasena(_estado.value.clave)
            _estado.update { it.copy(clave = "") }
        }
    }

    fun salir() = viewModelScope.launch { sesion.salir() }

    /** JSON con todos los datos, para guardarlo donde la persona elija. */
    suspend fun exportar(): String = repo.exportar()

    fun eliminarCuenta() {
        if (_estado.value.confirmarEliminar.trim() != "ELIMINAR") {
            return _estado.update { it.copy(avisos = it.avisos + ("eliminar" to ("Escribe ELIMINAR, en mayúsculas, para confirmar." to false))) }
        }
        guardar("eliminar", "Tu cuenta y todos tus datos fueron eliminados.") {
            repo.eliminarCuenta()
            sesion.salir() // vuelve al login
        }
    }

    companion object {
        val Fabrica = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ArmarioApp).contenedor
                AjustesViewModel(c.ajustes, c.asistente, c.preferencias, c.sesion)
            }
        }
    }
}

object ReglasAjustes {
    const val URL_MCP_RUTA = "/functions/v1/mcp"

    /** "Miembro desde diciembre de 2026". */
    fun miembroDesde(creado: String?): String = runCatching {
        java.time.Instant.parse(creado).atZone(java.time.ZoneId.of("America/Bogota"))
            .format(java.time.format.DateTimeFormatter.ofPattern("MMMM 'de' yyyy", java.util.Locale.forLanguageTag("es-CO")))
    }.getOrDefault("")
}
