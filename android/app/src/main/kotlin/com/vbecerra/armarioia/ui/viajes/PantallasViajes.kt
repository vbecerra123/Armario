package com.vbecerra.armarioia.ui.viajes

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.Catalogos
import com.vbecerra.armarioia.datos.Prenda
import com.vbecerra.armarioia.datos.ReglasHoy
import com.vbecerra.armarioia.datos.ReglasViaje
import com.vbecerra.armarioia.datos.RepositorioViajes
import com.vbecerra.armarioia.datos.Viaje
import com.vbecerra.armarioia.datos.ViajePrenda
import com.vbecerra.armarioia.datos.traducir
import com.vbecerra.armarioia.ui.componentes.BotonDegradado
import com.vbecerra.armarioia.ui.componentes.Chip
import com.vbecerra.armarioia.ui.componentes.FotoPrenda
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val zona = ZoneId.of("America/Bogota")

// =====================================================================  Lista y "Planear un viaje"
data class EstadoViajes(
    val cargando: Boolean = true,
    val viajes: List<Viaje> = emptyList(),
    val creando: Boolean = false,
    val error: String? = null,
    val abrir: String? = null,
)

class ViajesViewModel(private val repo: RepositorioViajes) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoViajes())
    val estado: StateFlow<EstadoViajes> = _estado.asStateFlow()

    init { cargar() }

    fun cargar() = viewModelScope.launch {
        try {
            _estado.update { it.copy(cargando = false, viajes = repo.lista()) }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            _estado.update { it.copy(cargando = false, error = traducir(e)) }
        }
    }

    fun crear(ciudad: String, desde: String?, hasta: String?, plan: String, lavadora: Boolean, mano: Boolean) {
        ReglasViaje.validar(ciudad, desde, hasta, LocalDate.now(zona))?.let { m -> return _estado.update { it.copy(error = m) } }
        if (_estado.value.creando) return
        _estado.update { it.copy(creando = true, error = null) }
        viewModelScope.launch {
            try {
                val v = repo.crear(ciudad.trim(), desde!!, hasta!!, plan, lavadora, mano)
                _estado.update { it.copy(creando = false, abrir = v.id) }
                cargar()
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update { it.copy(creando = false, error = e.message?.takeIf { m -> m.isNotBlank() } ?: traducir(e)) }
            }
        }
    }

    fun abierto() = _estado.update { it.copy(abrir = null) }

    companion object {
        val Fabrica = viewModelFactory { initializer { ViajesViewModel((this[APPLICATION_KEY] as ArmarioApp).contenedor.viajes) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PantallaViajes(onAbrir: (String) -> Unit, modifier: Modifier = Modifier, vm: ViajesViewModel = viewModel(factory = ViajesViewModel.Fabrica)) {
    val e by vm.estado.collectAsStateWithLifecycle()
    var ciudad by rememberSaveable { mutableStateOf("") }
    var desde by rememberSaveable { mutableStateOf<String?>(null) }
    var hasta by rememberSaveable { mutableStateOf<String?>(null) }
    var plan by rememberSaveable { mutableStateOf("Día normal") }
    var lavadora by rememberSaveable { mutableStateOf(false) }
    var mano by rememberSaveable { mutableStateOf(false) }
    var verFechas by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(e.abrir) { e.abrir?.let { vm.abierto(); onAbrir(it) } }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column {
                Text("Viajes", style = MaterialTheme.typography.headlineMedium)
                Text("Te armo la maleta con lo mínimo que da para todos los días, según el clima del destino.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Tarjeta {
                Text("Planear un viaje", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(ciudad, { ciudad = it.take(80) }, label = { Text("Ciudad") }, placeholder = { Text("Ej. Cartagena") },
                    singleLine = true, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth())
                OutlinedButton({ verFechas = true }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                    Text(if (desde != null && hasta != null) ReglasViaje.rango(desde!!, hasta!!) else "Fechas de ida y regreso")
                }
                Text("Plan de los días", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ReglasHoy.PLANES.forEach { p -> Chip(p, p == plan, { plan = p }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(lavadora, { lavadora = it }); Text("Habrá lavadora") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(mano, { mano = it }); Text("Solo equipaje de mano") }
                BotonDegradado(if (e.creando) "Armando la maleta…" else "Armar mi maleta", { vm.crear(ciudad, desde, hasta, plan, lavadora, mano) },
                    Modifier.fillMaxWidth(), cargando = e.creando, habilitado = !e.creando)
                e.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
        if (e.viajes.isNotEmpty()) item { Text("Tus viajes", style = MaterialTheme.typography.titleLarge) }
        items(e.viajes, key = { it.id }) { v ->
            Tarjeta(Modifier.clickable { onAbrir(v.id) }) {
                Text("Viaje a ${v.ciudad.substringBefore(',')}", style = MaterialTheme.typography.titleMedium)
                Text(ReglasViaje.rango(v.desde, v.hasta), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (verFechas) {
        val estadoFechas = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { verFechas = false },
            confirmButton = {
                TextButton({
                    val a = estadoFechas.selectedStartDateMillis; val b = estadoFechas.selectedEndDateMillis ?: a
                    if (a != null && b != null) {
                        desde = Instant.ofEpochMilli(a).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        hasta = Instant.ofEpochMilli(b).atZone(ZoneOffset.UTC).toLocalDate().toString()
                    }
                    verFechas = false
                }) { Text("Listo") }
            },
            dismissButton = { TextButton({ verFechas = false }) { Text("Cancelar") } },
        ) { DateRangePicker(estadoFechas, modifier = Modifier.weight(1f)) }
    }
}

// =====================================================================  Un viaje: Empacar / Día a día
data class EstadoViaje(
    val cargando: Boolean = true,
    val viaje: Viaje? = null,
    val prendas: List<ViajePrenda> = emptyList(),
    val urls: Map<String, String> = emptyMap(),
    val ocupado: String? = null,
    val mensaje: String? = null,
    val eliminado: Boolean = false,
)

class ViajeViewModel(private val repo: RepositorioViajes, private val id: String) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoViaje())
    val estado: StateFlow<EstadoViaje> = _estado.asStateFlow()

    init { cargar() }

    fun cargar() = viewModelScope.launch {
        try {
            val (v, prendas) = repo.viaje(id)
            val rutas = prendas.mapNotNull { repo.prenda(it.prendaId)?.fotoPath }
            val urls = runCatching { repo.firmar(rutas) }.getOrDefault(emptyMap())
            _estado.update { it.copy(cargando = false, viaje = v, prendas = prendas, urls = it.urls + urls) }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            _estado.update { it.copy(cargando = false, mensaje = traducir(e)) }
        }
    }

    fun prenda(id: String): Prenda? = repo.prenda(id)
    fun disponibles() = repo.prendasDisponibles()

    /** Marcar "empacada": se ve al instante; si falla la red, vuelve a como estaba y avisa. */
    fun marcar(p: ViajePrenda, empacada: Boolean) {
        _estado.update { e -> e.copy(prendas = e.prendas.map { if (it.prendaId == p.prendaId) it.copy(empacada = empacada) else it }) }
        viewModelScope.launch {
            try {
                repo.marcar(id, p.prendaId, empacada)
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update { s -> s.copy(mensaje = "No pude guardar: ${traducir(e)}",
                    prendas = s.prendas.map { if (it.prendaId == p.prendaId) it.copy(empacada = !empacada) else it }) }
            }
        }
    }

    private fun hacer(etiqueta: String, trabajo: suspend () -> String?) {
        if (_estado.value.ocupado != null) return
        _estado.update { it.copy(ocupado = etiqueta, mensaje = null) }
        viewModelScope.launch {
            try {
                val m = trabajo()
                cargar()
                _estado.update { it.copy(mensaje = m) }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update { it.copy(mensaje = e.message?.takeIf { m -> m.isNotBlank() } ?: traducir(e)) }
            } finally {
                _estado.update { it.copy(ocupado = null) }
            }
        }
    }

    fun regenerar() = hacer("regenerar") { repo.regenerar(id); "Listo: la maleta se volvió a armar (lo que agregaste a mano se conserva)." }
    fun actualizarClima() = hacer("clima") { repo.actualizarClima(id); "Clima actualizado." }
    fun agregar(prendaId: String) = hacer("agregar") { repo.agregarAMano(id, prendaId); null }
    fun quitar(prendaId: String) = hacer("quitar") { repo.quitarPrenda(id, prendaId); null }
    fun planear() = hacer("planear") {
        val v = _estado.value.viaje ?: return@hacer null
        val n = repo.planearEnCalendario(v)
        "Listo: $n ${if (n == 1) "pinta quedó" else "pintas quedaron"} en tu calendario."
    }
    fun eliminar() = hacer("eliminar") { repo.eliminar(id); _estado.update { it.copy(eliminado = true) }; null }

    companion object {
        fun fabrica(id: String) = viewModelFactory {
            initializer { ViajeViewModel((this[APPLICATION_KEY] as ArmarioApp).contenedor.viajes, id) }
        }
    }
}

@Composable
fun PantallaViaje(id: String, onCerrar: () -> Unit, modifier: Modifier = Modifier) {
    val vm: ViajeViewModel = viewModel(key = "viaje-$id", factory = ViajeViewModel.fabrica(id))
    val e by vm.estado.collectAsStateWithLifecycle()
    var pestana by rememberSaveable { mutableIntStateOf(0) }
    var agregando by rememberSaveable { mutableStateOf(false) }
    var eliminando by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(e.eliminado) { if (e.eliminado) onCerrar() }

    val v = e.viaje
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column {
                Text(v?.let { "Viaje a ${it.ciudad.substringBefore(',')}" } ?: "Viaje", style = MaterialTheme.typography.headlineMedium)
                v?.let { Text("${ReglasViaje.rango(it.desde, it.hasta)} · ${ReglasViaje.progreso(e.prendas)}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (e.cargando) item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        e.mensaje?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
        if (v != null && v.avisos.isNotEmpty()) item {
            Tarjeta { v.avisos.forEach { Text("• $it") } }
        }
        if (v != null) item {
            SecondaryTabRow(selectedTabIndex = pestana) {
                Tab(pestana == 0, { pestana = 0 }, text = { Text("Empacar") })
                Tab(pestana == 1, { pestana = 1 }, text = { Text("Día a día") })
            }
        }
        if (v != null && pestana == 0) {
            val porGrupo = e.prendas.groupBy { vm.prenda(it.prendaId)?.grupo ?: "otro" }
            Catalogos.GRUPOS.drop(1).forEach { (g, nombre) ->
                val delGrupo = porGrupo[g].orEmpty()
                if (delGrupo.isNotEmpty()) {
                    item { Text(nombre, style = MaterialTheme.typography.titleMedium) }
                    items(delGrupo, key = { it.prendaId }) { vp -> FilaEmpacar(vp, vm.prenda(vp.prendaId), e, vm) }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ agregando = true }, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) { Text("Agregar algo") }
                    OutlinedButton(vm::regenerar, enabled = e.ocupado == null, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) {
                        Text(if (e.ocupado == "regenerar") "Armando…" else "Volver a armar")
                    }
                }
            }
        }
        if (v != null && pestana == 1) {
            items(v.plan, key = { it.fecha }) { d ->
                Tarjeta {
                    Text(ReglasViaje.tituloDia(d), fontWeight = FontWeight.SemiBold)
                    if (d.prendas.isEmpty()) Text("Sin pinta completa para este día.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(d.prendas) { pid ->
                            val p = vm.prenda(pid)
                            Column(Modifier.width(72.dp)) {
                                Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.extraSmall)) {
                                    FotoPrenda(p?.fotoPath, p?.fotoPath?.let { e.urls[it] }, p?.nombre.orEmpty(), p?.colores?.firstOrNull(), p?.categoria.orEmpty(), Modifier.fillMaxSize())
                                }
                                Text(p?.nombre.orEmpty(), style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            item {
                Text("Los días a más de una semana usan el clima típico de esa fecha; toca \"Actualizar clima\" cuando falten 7 días.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(vm::actualizarClima, enabled = e.ocupado == null, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) {
                        Text(if (e.ocupado == "clima") "Actualizando…" else "Actualizar clima")
                    }
                    OutlinedButton(vm::planear, enabled = e.ocupado == null, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) {
                        Text(if (e.ocupado == "planear") "Guardando…" else "Planear en el calendario")
                    }
                }
            }
        }
        if (v != null) item {
            TextButton({ eliminando = true }, modifier = Modifier.fillMaxWidth()) { Text("Eliminar este viaje", color = MaterialTheme.colorScheme.error) }
        }
    }

    if (agregando) {
        val yaVan = e.prendas.map { it.prendaId }.toSet()
        val opciones = vm.disponibles().filter { it.id !in yaVan }
        AlertDialog(
            onDismissRequest = { agregando = false },
            title = { Text("Agregar a la maleta") },
            text = {
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(opciones, key = { it.id }) { p ->
                        Text(p.nombre, Modifier.fillMaxWidth().clickable { vm.agregar(p.id); agregando = false }.padding8())
                    }
                }
            },
            confirmButton = { TextButton({ agregando = false }) { Text("Cerrar") } },
        )
    }
    if (eliminando) {
        AlertDialog(
            onDismissRequest = { eliminando = false },
            title = { Text("¿Eliminar este viaje?") },
            text = { Text("Se borra la maleta. Tus prendas y las pintas que ya planeaste en el calendario no se tocan.") },
            confirmButton = { TextButton({ eliminando = false; vm.eliminar() }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ eliminando = false }) { Text("Cancelar") } },
        )
    }
}

private fun Modifier.padding8() = this.padding(vertical = 10.dp)

@Composable
private fun FilaEmpacar(vp: ViajePrenda, p: Prenda?, e: EstadoViaje, vm: ViajeViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Checkbox(vp.empacada, { vm.marcar(vp, it) })
        Box(Modifier.size(40.dp, 52.dp).clip(MaterialTheme.shapes.extraSmall)) {
            FotoPrenda(p?.fotoPath, p?.fotoPath?.let { e.urls[it] }, p?.nombre.orEmpty(), p?.colores?.firstOrNull(), p?.categoria.orEmpty(), Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f)) {
            Text(p?.nombre ?: "Prenda", maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (vp.agregadaAMano) Text("Agregada a mano", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton({ vm.quitar(vp.prendaId) }, enabled = e.ocupado == null) { Text("Quitar") }
    }
}
