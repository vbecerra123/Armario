package com.vbecerra.armarioia.ui.soltar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.vbecerra.armarioia.datos.Prenda
import com.vbecerra.armarioia.datos.ReglasCompra
import com.vbecerra.armarioia.datos.RepositorioArmario
import com.vbecerra.armarioia.datos.RepositorioEstadisticas
import com.vbecerra.armarioia.datos.traducir
import com.vbecerra.armarioia.ui.componentes.Chip
import com.vbecerra.armarioia.ui.componentes.FotoPrenda
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoSoltar(
    val cargando: Boolean = true,
    val lista: List<Prenda> = emptyList(),
    val urls: Map<String, String> = emptyMap(),
    val ocupado: String? = null,
    val mensaje: String? = null,
)

class SoltarViewModel(
    private val estadisticas: RepositorioEstadisticas,
    private val armario: RepositorioArmario,
) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoSoltar())
    val estado: StateFlow<EstadoSoltar> = _estado.asStateFlow()

    init { cargar() }

    fun cargar() = viewModelScope.launch {
        try {
            val lista = estadisticas.paraSoltar(20)
            val urls = runCatching { estadisticas.firmar(lista.mapNotNull { it.fotoPath }) }.getOrDefault(emptyMap())
            _estado.update { it.copy(cargando = false, lista = lista, urls = urls) }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            _estado.update { it.copy(cargando = false, mensaje = traducir(e)) }
        }
    }

    fun soltar(prendaId: String, motivo: String) {
        if (_estado.value.ocupado != null) return
        _estado.update { it.copy(ocupado = prendaId, mensaje = null) }
        viewModelScope.launch {
            try {
                armario.soltarPrenda(prendaId, motivo)
                _estado.update { e ->
                    e.copy(ocupado = null, lista = e.lista.filter { it.id != prendaId }, mensaje = "Prenda archivada.")
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update { it.copy(ocupado = null, mensaje = traducir(e)) }
            }
        }
    }

    fun quedarse(prendaId: String) {
        if (_estado.value.ocupado != null) return
        _estado.update { it.copy(ocupado = prendaId, mensaje = null) }
        viewModelScope.launch {
            try {
                armario.quedarsePrenda(prendaId, 90)
                _estado.update { e ->
                    e.copy(ocupado = null, lista = e.lista.filter { it.id != prendaId }, mensaje = "No te la volveremos a sugerir por 3 meses.")
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update { it.copy(ocupado = null, mensaje = traducir(e)) }
            }
        }
    }

    companion object {
        val Fabrica = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ArmarioApp).contenedor
                SoltarViewModel(c.estadisticas, c.armario)
            }
        }
    }
}

/** Fase 18: "¿Las sueltas?" - prendas sin usar en más de 6 meses para regalar, vender o donar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PantallaSoltar(
    modifier: Modifier = Modifier,
    vm: SoltarViewModel = viewModel(factory = SoltarViewModel.Fabrica),
) {
    val e by vm.estado.collectAsStateWithLifecycle()
    var eligiendoMotivoPara by rememberSaveable { mutableStateOf<Prenda?>(null) }
    var motivoElegido by rememberSaveable { mutableStateOf("donada") }

    val MOTIVOS = listOf(
        "donada" to "Donar",
        "vendida" to "Vender",
        "regalada" to "Regalar",
        "otro" to "Otro motivo",
    )

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column {
                Text("¿Las sueltas?", style = MaterialTheme.typography.headlineMedium)
                Text("Prendas que no usas hace más de 6 meses. Liberar espacio te ayuda a vestir mejor con lo que sí usas.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (e.cargando) item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        e.mensaje?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }

        if (!e.cargando && e.lista.isEmpty()) item {
            Tarjeta {
                Text("¡Todo al día!", style = MaterialTheme.typography.titleMedium)
                Text("No tienes prendas olvidadas hace más de 6 meses. Tu armario está bien aprovechado.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        items(e.lista, key = { it.id }) { p ->
            Tarjeta {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.fillMaxWidth(0.25f).aspectRatio(3f / 4f).clip(MaterialTheme.shapes.extraSmall)) {
                        FotoPrenda(p.fotoPath, e.urls[p.fotoPath], p.nombre, p.colores.firstOrNull(), p.categoria, Modifier.fillMaxSize())
                    }
                    Column(Modifier.weight(1f)) {
                        Text(p.nombre, fontWeight = FontWeight.Bold)
                        Text("${p.categoria} · ${p.colores.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            p.ultimoUso?.let { "Sin usar desde ${ReglasCompra.fechaCorta(it)}" } ?: "Sin uso registrado",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            motivoElegido = "donada"
                            eligiendoMotivoPara = p
                        },
                        enabled = e.ocupado == null,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Soltar")
                    }
                    TextButton(
                        onClick = { vm.quedarse(p.id) },
                        enabled = e.ocupado == null,
                    ) {
                        Text("Me la quedo")
                    }
                }
            }
        }
    }

    eligiendoMotivoPara?.let { p ->
        AlertDialog(
            onDismissRequest = { eligiendoMotivoPara = null },
            title = { Text("¿Qué harás con \"${p.nombre}\"?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Pasa a prendas archivadas y se guarda el motivo para tus estadísticas.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MOTIVOS.forEach { (valor, texto) ->
                            Chip(texto, valor == motivoElegido, { motivoElegido = valor })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.soltar(p.id, motivoElegido)
                    eligiendoMotivoPara = null
                }) {
                    Text("Confirmar")
                }
            },
            dismissButton = {
                TextButton(onClick = { eligiendoMotivoPara = null }) {
                    Text("Cancelar")
                }
            },
        )
    }
}
