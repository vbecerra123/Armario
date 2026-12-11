package com.vbecerra.armarioia.ui.armario

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.vbecerra.armarioia.ui.componentes.HojaLavanderia
import com.vbecerra.armarioia.ui.componentes.PrendaLavar
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vbecerra.armarioia.datos.Catalogos
import com.vbecerra.armarioia.datos.Prenda
import com.vbecerra.armarioia.ui.componentes.FotoPrendaLlena
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme

@Composable
fun PantallaArmario(
    onAgregar: () -> Unit,
    onEditar: (Prenda) -> Unit,
    modifier: Modifier = Modifier,
    onEstadisticas: () -> Unit = {},
    onMeLoCompro: () -> Unit = {},
    onDeseos: () -> Unit = {},
    vm: ArmarioViewModel = viewModel(factory = ArmarioViewModel.Fabrica),
) {
    val estado by vm.estado.collectAsStateWithLifecycle()
    var verLavado by rememberSaveable { mutableStateOf(false) }
    ContenidoArmario(
        estado, vm::elegirGrupo, vm::refrescar, onAgregar, onEditar, modifier,
        accesos = Accesos(onEstadisticas, onMeLoCompro, onDeseos, onYaLave = { verLavado = true }),
    )
    if (verLavado && estado.enLavanderia.isNotEmpty()) {
        val prendas = estado.enLavanderia.map { PrendaLavar(it.id, it.nombre, it.grupo) }
        HojaLavanderia(
            titulo = "Ya lavé todo",
            texto = "Las que marques vuelven a estar disponibles para tus sugerencias.",
            boton = "Volver a disponibles",
            prendas = prendas,
            marcadas = prendas.map { it.id }.toSet(),
            onListo = { vm.yaLaveTodo(it); verLavado = false },
            onCerrar = { verLavado = false },
        )
    }
}

/** Accesos de la parte de arriba del armario (Fases 12 a 14). */
class Accesos(
    val estadisticas: () -> Unit = {},
    val meLoCompro: () -> Unit = {},
    val deseos: () -> Unit = {},
    val onYaLave: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContenidoArmario(
    estado: EstadoArmario,
    onGrupo: (String) -> Unit,
    onRefrescar: () -> Unit,
    onAgregar: () -> Unit,
    onEditar: (Prenda) -> Unit,
    modifier: Modifier = Modifier,
    accesos: Accesos = Accesos(),
) {
    Box(modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing = estado.refrescando, onRefresh = onRefrescar, modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Text("Mi armario", style = MaterialTheme.typography.headlineMedium)
                        Text(estado.subtitulo, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { AssistChip(onClick = accesos.estadisticas, label = { Text("Tu armario en números") }, shape = MaterialTheme.shapes.extraLarge) }
                        item { AssistChip(onClick = accesos.meLoCompro, label = { Text("¿Me lo compro?") }, shape = MaterialTheme.shapes.extraLarge) }
                        item { AssistChip(onClick = accesos.deseos, label = { Text("Lista de deseos") }, shape = MaterialTheme.shapes.extraLarge) }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { Filtros(estado.grupo, estado.enLavanderia.size, onGrupo) }
                if (estado.grupo == ArmarioViewModel.FILTRO_LAVANDERIA && estado.enLavanderia.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        OutlinedButton(accesos.onYaLave, enabled = !estado.lavando, shape = MaterialTheme.shapes.small) {
                            Text(if (estado.lavando) "Actualizando…" else "Ya lavé todo")
                        }
                    }
                }
                estado.error?.let { error ->
                    item(span = { GridItemSpan(maxLineSpan) }) { Text(error, color = MaterialTheme.colorScheme.error) }
                }
                if (!estado.cargando && estado.visibles.isEmpty() && estado.error == null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        if (estado.todas.isEmpty()) {
                            Tarjeta {
                                Text("Tu armario empieza aquí", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "Guarda algunas prendas y te ayudamos a combinarlas para tus planes.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text("Toca “Agregar prenda” cuando quieras empezar.", color = MaterialTheme.colorScheme.primary)
                            }
                        } else {
                            Text("No hay prendas de este tipo.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
                        }
                    }
                }
                items(estado.visibles, key = { it.id }) { p -> TarjetaPrenda(p, estado.urls[p.fotoPath], onEditar) }
            }
        }
        ExtendedFloatingActionButton(
            onClick = onAgregar,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Text("+ Agregar prenda", fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun Filtros(grupo: String, enLavanderia: Int, onGrupo: (String) -> Unit) {
    val opciones = Catalogos.GRUPOS + if (enLavanderia > 0) listOf(ArmarioViewModel.FILTRO_LAVANDERIA to "En lavandería ($enLavanderia)") else emptyList()
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(opciones) { (valor, texto) ->
            FilterChip(
                selected = valor == grupo,
                onClick = { onGrupo(valor) },
                label = { Text(texto) },
                shape = MaterialTheme.shapes.extraLarge,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }
}

/** `.tarjeta-prenda` de la web: foto 3:4, etiqueta de estado, ★ si es favorita, nombre y "categoría · colores". */
@Composable
private fun TarjetaPrenda(p: Prenda, url: String?, onEditar: (Prenda) -> Unit) {
    Column(
        Modifier
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .clickable(onClickLabel = "Editar ${p.nombre}", role = Role.Button) { onEditar(p) },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f)) {
            FotoPrendaLlena(p.fotoPath, url, p.nombre, p.colores.firstOrNull(), p.categoria)
            Catalogos.etiquetaEstado(p.estado)?.let { etiqueta ->
                Text(
                    etiqueta,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.55f), MaterialTheme.shapes.extraLarge)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
            if (p.favorita) {
                Text(
                    "★",
                    color = Color(0xFFF59E0B),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                )
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(p.nombre, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(p.categoria, p.colores.joinToString(", ")).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val ejemplo = listOf(
    Prenda("1", "Jean azul clásico", 9, "jean", "inferior", listOf("azul")),
    Prenda("2", "Camisa blanca", 2, "camisa", "superior", listOf("blanco"), favorita = true),
    Prenda("3", "Tenis blancos", 26, "tenis", "calzado", listOf("blanco", "gris"), estado = "lavanderia"),
)

@Preview(name = "Mi armario", showBackground = true, heightDp = 700)
@Preview(name = "Mi armario · oscuro", showBackground = true, heightDp = 700, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ArmarioPreview() {
    ArmarioIATheme {
        ContenidoArmario(
            EstadoArmario(cargando = false, todas = ejemplo, visibles = ejemplo, subtitulo = "Hola, Ana · 3 prendas"),
            onGrupo = {}, onRefrescar = {}, onAgregar = {}, onEditar = {},
        )
    }
}

@Preview(name = "Vacío", showBackground = true)
@Composable
private fun ArmarioVacioPreview() {
    ArmarioIATheme {
        ContenidoArmario(EstadoArmario(cargando = false, subtitulo = "Hola, Ana · 0 prendas"), {}, {}, {}, {})
    }
}
