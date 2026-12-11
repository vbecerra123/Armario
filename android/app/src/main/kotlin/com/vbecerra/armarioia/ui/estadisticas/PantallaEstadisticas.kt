package com.vbecerra.armarioia.ui.estadisticas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.vbecerra.armarioia.datos.Estadisticas
import com.vbecerra.armarioia.datos.Hueco
import com.vbecerra.armarioia.datos.PrendaCifra
import com.vbecerra.armarioia.datos.ReglasCompra
import com.vbecerra.armarioia.datos.RepositorioDeseos
import com.vbecerra.armarioia.datos.RepositorioEstadisticas
import com.vbecerra.armarioia.datos.traducir
import com.vbecerra.armarioia.ui.componentes.FotoPrenda
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoEstadisticas(
    val cargando: Boolean = true,
    val datos: Estadisticas? = null,
    val urls: Map<String, String> = emptyMap(),
    val huecos: List<Hueco> = emptyList(),
    val error: String? = null,
    val aviso: String? = null,
)

class EstadisticasViewModel(
    private val repo: RepositorioEstadisticas,
    private val deseos: RepositorioDeseos,
) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoEstadisticas())
    val estado: StateFlow<EstadoEstadisticas> = _estado.asStateFlow()

    init { cargar() }

    fun cargar() {
        _estado.update { it.copy(cargando = true, error = null) }
        viewModelScope.launch {
            try {
                val d = repo.estadisticas()
                val rutas = (d.masUsadas + d.menosUsadas + d.costoPorUso).mapNotNull { it.fotoPath }
                val urls = runCatching { repo.firmar(rutas) }.getOrDefault(emptyMap())
                _estado.update { it.copy(cargando = false, datos = d, urls = urls) }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update { it.copy(cargando = false, error = "No pude calcular tus cifras: ${traducir(e)}") }
            }
            // Los huecos los calcula la función `armar` (Fase 13); si falla, la pantalla igual muestra las cifras.
            runCatching { deseos.huecos() }.getOrNull()?.let { h -> _estado.update { it.copy(huecos = h) } }
        }
    }

    /** "Agregar a mi lista de deseos" desde un hueco. */
    fun desearHueco(h: Hueco) {
        viewModelScope.launch {
            val aviso = try {
                deseos.agregarDesdeHueco(h); "Listo: \"${h.sugerencia}\" quedó en tu lista de deseos."
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                traducir(e)
            }
            _estado.update { it.copy(aviso = aviso) }
        }
    }

    companion object {
        val Fabrica = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as ArmarioApp).contenedor
                EstadisticasViewModel(c.estadisticas, c.deseos)
            }
        }
    }
}

/** "Tu armario en números" (Fase 12), con lo que le falta al armario (Fase 13) y los accesos a deseos y soltar. */
@Composable
fun PantallaEstadisticas(
    onDeseos: () -> Unit,
    onSoltar: () -> Unit,
    modifier: Modifier = Modifier,
    vm: EstadisticasViewModel = viewModel(factory = EstadisticasViewModel.Fabrica),
) {
    val e by vm.estado.collectAsStateWithLifecycle()
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column {
                Text("Tu armario en números", style = MaterialTheme.typography.headlineMedium)
                Text("Lo que usas, lo que no y cuánto te cuesta cada uso.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (e.cargando && e.datos == null) item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        e.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        e.datos?.let { d ->
            item { Resumen(d) }
            if (d.masUsadas.isNotEmpty()) item { ListaPrendas("Las que más usas", d.masUsadas, e.urls) { "${it.vecesUsada} ${if (it.vecesUsada == 1) "vez" else "veces"}" } }
            if (d.menosUsadas.isNotEmpty()) item { ListaPrendas("Las que menos usas", d.menosUsadas, e.urls) { if (it.vecesUsada == 0) "Sin usar" else "${it.vecesUsada} veces" } }
            item { CostoPorUso(d, e.urls) }
            if (d.colores.isNotEmpty()) item { Colores(d) }
            if (d.porGrupo.isNotEmpty()) item { PorGrupo(d) }
        }
        item { Huecos(e.huecos, vm::desearHueco, e.aviso) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onDeseos, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) { Text("Mi lista de deseos") }
                OutlinedButton(onSoltar, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) { Text("¿Las sueltas?") }
            }
        }
    }
}

@Composable
private fun Resumen(d: Estadisticas) {
    Tarjeta {
        Text("Resumen", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cifra("${d.total}", if (d.total == 1) "prenda" else "prendas", Modifier.weight(1f))
            Cifra("${ReglasCompra.porcentajeUso(d)} %", "usada en 30 días", Modifier.weight(1f))
        }
        BarraProgreso(ReglasCompra.porcentajeUso(d) / 100f, "Usaste ${d.usadas30} de ${d.total} prendas en los últimos 30 días")
        if (d.conPrecio > 0) {
            Text("Valor de lo que tiene precio (${d.conPrecio}): ${ReglasCompra.pesos(d.valorTotal)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (d.soltadasAnio > 0) Text("Este año soltaste ${d.soltadasAnio} ${if (d.soltadasAnio == 1) "prenda" else "prendas"}.", color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun Cifra(valor: String, etiqueta: String, modifier: Modifier) {
    Column(modifier) {
        Text(valor, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text(etiqueta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BarraProgreso(fraccion: Float, descripcion: String) {
    val fondo = MaterialTheme.colorScheme.surfaceVariant
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(10.dp).semantics { contentDescription = descripcion }) {
        drawRoundRect(fondo, cornerRadius = CornerRadius(size.height / 2))
        drawRoundRect(color, size = Size(size.width * fraccion.coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height / 2))
    }
}

@Composable
private fun ListaPrendas(titulo: String, prendas: List<PrendaCifra>, urls: Map<String, String>, detalle: (PrendaCifra) -> String) {
    Tarjeta {
        Text(titulo, style = MaterialTheme.typography.titleLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(prendas, key = { it.id }) { p ->
                Column(Modifier.width(96.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.small)) {
                        FotoPrenda(p.fotoPath, p.fotoPath?.let { urls[it] }, p.nombre, null, "", Modifier.fillMaxSize())
                    }
                    Text(p.nombre, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(detalle(p), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun CostoPorUso(d: Estadisticas, urls: Map<String, String>) {
    Tarjeta {
        Text("Costo por uso", style = MaterialTheme.typography.titleLarge)
        if (d.costoPorUso.isEmpty()) {
            Text(
                "Ponle precio a tus prendas (al editarlas, en \"Compra\") y aquí verás cuánto te cuesta cada vez que las usas.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            d.costoPorUso.take(10).forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(44.dp, 58.dp).clip(MaterialTheme.shapes.extraSmall)) {
                        FotoPrenda(p.fotoPath, p.fotoPath?.let { urls[it] }, p.nombre, null, "", Modifier.fillMaxSize())
                    }
                    Column(Modifier.weight(1f)) {
                        Text(p.nombre, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(ReglasCompra.textoCostoPorUso(p.precio, p.vecesUsada).orEmpty(), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text("Entre más la uses, menos te cuesta cada vez.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Colores(d: Estadisticas) {
    val total = d.colores.sumOf { it.n }.coerceAtLeast(1)
    Tarjeta {
        Text("Tus colores principales", style = MaterialTheme.typography.titleLarge)
        d.colores.forEach { c ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(16.dp).background(Catalogos.muestra(c.color) ?: Color.Gray, CircleShape)
                    .border(1.dp, Color.Black.copy(alpha = 0.2f), CircleShape))
                Text(c.color, Modifier.width(96.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.weight(1f)) { BarraProgreso(c.n.toFloat() / total, "${c.color}: ${c.n} prendas") }
                Text("${c.n}", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun PorGrupo(d: Estadisticas) {
    Tarjeta {
        Text("Por tipo", style = MaterialTheme.typography.titleLarge)
        Catalogos.GRUPOS.drop(1).forEach { (g, nombre) ->
            val n = d.porGrupo[g] ?: 0
            if (n > 0) {
                Row(Modifier.fillMaxWidth()) {
                    Text(nombre, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("$n", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun Huecos(huecos: List<Hueco>, onDesear: (Hueco) -> Unit, aviso: String?) {
    Tarjeta {
        Text("Lo que le falta a tu armario", style = MaterialTheme.typography.titleLarge)
        if (huecos.isEmpty()) {
            Text("Por ahora no vemos huecos importantes. ¡Bien!", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        huecos.forEach { h ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(h.titulo, fontWeight = FontWeight.SemiBold)
                Text(h.motivo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (h.desbloquea > 0) {
                    Text("Desbloquea unas ${h.desbloquea} combinaciones más.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                TextButton(onClick = { onDesear(h) }) { Text("Agregar a mi lista de deseos") }
            }
        }
        aviso?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    }
}
