package com.vbecerra.armarioia.ui.compras

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.Deseo
import com.vbecerra.armarioia.datos.ReglasCompra
import com.vbecerra.armarioia.datos.RepositorioDeseos
import com.vbecerra.armarioia.datos.traducir
import com.vbecerra.armarioia.ui.componentes.BotonDegradado
import com.vbecerra.armarioia.ui.componentes.FotoPrenda
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoDeseos(
    val cargando: Boolean = true,
    val lista: List<Deseo> = emptyList(),
    val urls: Map<String, String> = emptyMap(),
    val mensaje: String? = null,
    val ocupado: Boolean = false,
)

class DeseosViewModel(private val repo: RepositorioDeseos) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoDeseos())
    val estado: StateFlow<EstadoDeseos> = _estado.asStateFlow()

    init { cargar() }

    fun cargar() = viewModelScope.launch {
        try {
            val l = repo.lista()
            val urls = runCatching { repo.firmar(l.mapNotNull { it.fotoPath }) }.getOrDefault(emptyMap())
            _estado.update { it.copy(cargando = false, lista = l, urls = urls) }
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
                _estado.update { it.copy(mensaje = traducir(e)) }
            } finally {
                _estado.update { it.copy(ocupado = false) }
            }
        }
    }

    fun agregar(nombre: String, nota: String, precio: String) =
        hacer { repo.agregar(nombre = nombre, origen = "manual", nota = nota, precioEsperado = ReglasCompra.leerPrecio(precio)) }

    fun quitar(d: Deseo) = hacer { repo.eliminar(d) }

    companion object {
        val Fabrica = viewModelFactory {
            initializer { DeseosViewModel((this[APPLICATION_KEY] as ArmarioApp).contenedor.deseos) }
        }
    }
}

/** Lista de deseos (Fase 13): lo que quieres comprar, de "¿Me lo compro?", de un hueco o a mano. */
@Composable
fun PantallaDeseos(
    onYaLaCompre: () -> Unit,
    onMeLoCompro: () -> Unit,
    modifier: Modifier = Modifier,
    vm: DeseosViewModel = viewModel(factory = DeseosViewModel.Fabrica),
) {
    val e by vm.estado.collectAsStateWithLifecycle()
    var nombre by rememberSaveable { mutableStateOf("") }
    var nota by rememberSaveable { mutableStateOf("") }
    var precio by rememberSaveable { mutableStateOf("") }
    var quitando by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column {
                Text("Mi lista de deseos", style = MaterialTheme.typography.headlineMedium)
                Text("Lo que quieres comprar, para no comprar por impulso.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { OutlinedButton(onMeLoCompro, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) { Text("¿Me lo compro? Probar con una foto") } }
        if (!e.cargando && e.lista.isEmpty()) item {
            Text("Tu lista está vacía. Agrega algo abajo, desde \"¿Me lo compro?\" o desde lo que le falta a tu armario.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(e.lista, key = { it.id }) { d ->
            Tarjeta {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (d.fotoPath != null) {
                        Box(Modifier.size(64.dp, 84.dp).clip(MaterialTheme.shapes.extraSmall)) {
                            FotoPrenda(d.fotoPath, e.urls[d.fotoPath], d.nombre, d.colores.firstOrNull(), "", Modifier.fillMaxSize())
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(d.nombre, fontWeight = FontWeight.SemiBold)
                        Text(
                            listOfNotNull(
                                when (d.origen) { "compra" -> "De ¿Me lo compro?"; "hueco" -> "Le falta a tu armario"; else -> null },
                                d.precioEsperado?.let { "Hasta ${ReglasCompra.pesos(it)}" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                        )
                        d.nota?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onYaLaCompre) { Text("Ya la compré: agregarla") }
                    TextButton({ quitando = d.id }, enabled = !e.ocupado) { Text("Quitar", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        item {
            Tarjeta {
                Text("Agregar a mano", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(nombre, { nombre = it.take(120) }, label = { Text("¿Qué quieres?") }, singleLine = true,
                    shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(precio, { precio = ReglasCompra.limpiarPrecio(it) }, label = { Text("Precio máximo (opcional)") },
                    prefix = { Text("$ ") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(nota, { nota = it.take(300) }, label = { Text("Nota (opcional)") },
                    shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth())
                BotonDegradado("Agregar a la lista", {
                    vm.agregar(nombre, nota, precio); nombre = ""; nota = ""; precio = ""
                }, Modifier.fillMaxWidth(), habilitado = nombre.isNotBlank() && !e.ocupado)
                e.mensaje?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    quitando?.let { id ->
        val d = e.lista.firstOrNull { it.id == id }
        AlertDialog(
            onDismissRequest = { quitando = null },
            title = { Text("¿Quitar \"${d?.nombre.orEmpty()}\" de tu lista?") },
            confirmButton = { TextButton({ d?.let(vm::quitar); quitando = null }) { Text("Quitar", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ quitando = null }) { Text("Cancelar") } },
        )
    }
}
