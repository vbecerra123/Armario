package com.vbecerra.armarioia.ui.sesion

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.EstadoSesion
import com.vbecerra.armarioia.datos.Sesion
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Estado global de la sesión: decide si se muestra el login o la app, y sostiene la pantalla de inicio. */
class SesionViewModel(private val sesion: Sesion) : ViewModel() {

    val estado: StateFlow<EstadoSesion> =
        sesion.estado.stateIn(viewModelScope, SharingStarted.Eagerly, EstadoSesion.Cargando)

    fun salir() {
        viewModelScope.launch { sesion.salir() }
    }

    companion object {
        val Fabrica = viewModelFactory {
            initializer { SesionViewModel((this[APPLICATION_KEY] as ArmarioApp).contenedor.sesion) }
        }
    }
}
