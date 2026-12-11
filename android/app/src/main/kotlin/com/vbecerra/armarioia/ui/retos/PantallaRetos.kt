package com.vbecerra.armarioia.ui.retos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.ReglasRetos
import com.vbecerra.armarioia.datos.RepositorioRetos
import com.vbecerra.armarioia.datos.ResumenRetos
import com.vbecerra.armarioia.datos.traducir
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoRetos(val cargando: Boolean = true, val resumen: ResumenRetos? = null, val ocupado: Boolean = false, val mensaje: String? = null)

class RetosViewModel(private val repo: RepositorioRetos) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoRetos())
    val estado: StateFlow<EstadoRetos> = _estado.asStateFlow()

    init { cargar() }

    fun cargar() = viewModelScope.launch {
        try {
            _estado.update { it.copy(cargando = false, resumen = repo.resumen()) }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            _estado.update { it.copy(cargando = false, mensaje = traducir(e)) }
        }
    }

    private fun hacer(trabajo: suspend () -> Unit) {
        if (_estado.value.ocupado) return
        _estado.update { it.copy(ocupado = true, mensaje = null) }
        viewModelScope.launch {
            try {
                trabajo(); cargar()
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update { it.copy(mensaje = e.message?.takeIf { m -> m.isNotBlank() } ?: traducir(e)) }
            } finally {
                _estado.update { it.copy(ocupado = false) }
            }
        }
    }

    fun empezar(tipo: String) = hacer { repo.empezar(tipo) }
    fun abandonar(id: String) = hacer { repo.abandonar(id) }

    companion object {
        val Fabrica = viewModelFactory { initializer { RetosViewModel((this[APPLICATION_KEY] as ArmarioApp).contenedor.retos) } }
    }
}

/** Retos y rachas (Fase 17): opcionales, sin regaños si se rompen. */
@Composable
fun PantallaRetos(modifier: Modifier = Modifier, vm: RetosViewModel = viewModel(factory = RetosViewModel.Fabrica)) {
    val e by vm.estado.collectAsStateWithLifecycle()
    val r = e.resumen
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column {
                Text("Retos", style = MaterialTheme.typography.headlineMedium)
                Text("Pequeños juegos para sacarle más provecho a tu armario. Opcionales y sin presión.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (r != null) item {
            Tarjeta {
                Text("Tu racha", style = MaterialTheme.typography.titleLarge)
                Text(ReglasRetos.textoRacha(r.racha), color = MaterialTheme.colorScheme.primary)
                Text("Cuenta los días seguidos en que tocas \"Me lo pongo\".", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val activo = r?.activo
        val progreso = r?.progreso
        if (activo != null && progreso != null) item {
            Tarjeta {
                Text(ReglasRetos.tipo(activo.tipo)?.titulo.orEmpty(), style = MaterialTheme.typography.titleLarge)
                LinearProgressIndicator(progress = { progreso.fraccion }, modifier = Modifier.fillMaxWidth())
                Text(progreso.texto, color = if (progreso.roto) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                when {
                    progreso.cumplido -> Text("🎉 ¡Lo lograste! Quedó en tus insignias.", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    progreso.roto -> OutlinedButton({ vm.empezar(activo.tipo) }, enabled = !e.ocupado, shape = MaterialTheme.shapes.small) { Text("Empezar otra vez") }
                    else -> {
                        Text("Termina el ${activo.fin}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton({ vm.abandonar(activo.id) }, enabled = !e.ocupado) { Text("Dejar este reto") }
                    }
                }
            }
        }
        item { Text(if (activo?.estado == "activo") "Otros retos" else "Elige un reto", style = MaterialTheme.typography.titleLarge) }
        items(ReglasRetos.TIPOS.filter { it.tipo != activo?.tipo || activo.estado != "activo" }) { t ->
            Tarjeta {
                Text(t.titulo, style = MaterialTheme.typography.titleMedium)
                Text(t.descripcion, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton({ vm.empezar(t.tipo) }, enabled = !e.ocupado, shape = MaterialTheme.shapes.small) {
                    Text(if (activo?.estado == "activo") "Cambiar a este reto" else "Empezar")
                }
            }
        }
        e.mensaje?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (r != null && r.cumplidos.isNotEmpty()) item {
            Tarjeta {
                Text("Tus insignias", style = MaterialTheme.typography.titleLarge)
                r.cumplidos.forEach { c -> Text("🏅 ${ReglasRetos.tipo(c.tipo)?.titulo.orEmpty()} · ${c.fin}") }
            }
        }
    }
}
