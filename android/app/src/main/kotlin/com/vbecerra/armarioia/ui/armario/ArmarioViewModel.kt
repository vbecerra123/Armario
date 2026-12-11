package com.vbecerra.armarioia.ui.armario

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.Prenda
import com.vbecerra.armarioia.datos.ReglasArmario
import com.vbecerra.armarioia.datos.RepositorioArmario
import com.vbecerra.armarioia.datos.traducir
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoArmario(
    val cargando: Boolean = true,
    val refrescando: Boolean = false,
    val grupo: String = "todo",
    val todas: List<Prenda> = emptyList(),
    val visibles: List<Prenda> = emptyList(),
    val urls: Map<String, String> = emptyMap(),
    val subtitulo: String = "Cargando…",
    val error: String? = null,
    val lavando: Boolean = false,
) {
    /** Fase 14: prendas en la lavandería (para el filtro y "Ya lavé todo"). */
    val enLavanderia get() = todas.filter { it.estado == "lavanderia" }
}

private data class Control(
    val cargando: Boolean = true, val refrescando: Boolean = false, val grupo: String = "todo", val error: String? = null,
    val lavando: Boolean = false,
)

class ArmarioViewModel(private val repo: RepositorioArmario, private val correo: () -> String?) : ViewModel() {

    private val control = MutableStateFlow(Control())

    val estado: StateFlow<EstadoArmario> = combine(repo.armario, control) { a, c ->
        EstadoArmario(
            cargando = c.cargando && a.prendas.isEmpty(),
            refrescando = c.refrescando,
            grupo = c.grupo,
            todas = a.prendas,
            visibles = if (c.grupo == FILTRO_LAVANDERIA) a.prendas.filter { it.estado == "lavanderia" } else ReglasArmario.filtrar(a.prendas, c.grupo),
            lavando = c.lavando,
            urls = a.urls,
            subtitulo = if (c.cargando && a.prendas.isEmpty()) "Cargando…" else ReglasArmario.subtitulo(a.apodo, a.prendas.size, correo()),
            error = c.error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EstadoArmario())

    init { cargar(refrescando = false) }

    fun elegirGrupo(grupo: String) = control.update { it.copy(grupo = grupo) }

    /** "Ya lavé todo": las elegidas vuelven a estar disponibles. */
    fun yaLaveTodo(ids: Set<String>) {
        control.update { it.copy(lavando = true, error = null) }
        viewModelScope.launch {
            val error = try {
                repo.cambiarEstado(ids, "disponible"); null
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                "No pude actualizar tus prendas: ${traducir(e)}"
            }
            control.update { it.copy(lavando = false, error = error, grupo = if (error == null) "todo" else it.grupo) }
        }
    }

    /** También renueva las URLs firmadas (vencen en 1 hora). */
    fun refrescar() = cargar(refrescando = true)

    private fun cargar(refrescando: Boolean) {
        control.update { it.copy(refrescando = refrescando, error = null) }
        viewModelScope.launch {
            val error = try {
                repo.recargar(); null
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                "No se pudieron cargar tus prendas: ${traducir(e)}"
            }
            control.update { it.copy(cargando = false, refrescando = false, error = error) }
        }
    }

    companion object {
        const val FILTRO_LAVANDERIA = "lavanderia"
        val Fabrica = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ArmarioApp).contenedor
                ArmarioViewModel(c.armario) { c.supabase.auth.currentUserOrNull()?.email }
            }
        }
    }
}
