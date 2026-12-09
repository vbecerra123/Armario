package com.vbecerra.armarioia.ui.armar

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vbecerra.armarioia.datos.Pinta
import com.vbecerra.armarioia.datos.PrendaDePinta
import com.vbecerra.armarioia.datos.ReglasPintas
import com.vbecerra.armarioia.ui.componentes.BotonDegradado
import com.vbecerra.armarioia.ui.componentes.Chip
import com.vbecerra.armarioia.ui.componentes.FotoPrenda
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import com.vbecerra.armarioia.ui.vista.PiezaVista
import com.vbecerra.armarioia.ui.vista.VistaPinta

@Composable
fun ContenidoPintas(vm: PintasViewModel, onVerCalendario: (String) -> Unit, irAArmar: () -> Unit) {
    val e by vm.estado.collectAsStateWithLifecycle()
    // Si se eligió la pinta para un día del calendario, se vuelve a ese día.
    LaunchedEffect(e.planeadaPara) { e.planeadaPara?.let(onVerCalendario) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Text(e.subtitulo, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        e.paraFecha?.let { f ->
            item {
                Text("📅 Elige la pinta para ${ReglasArmar.nombreDia(f, e.hoy)}", color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleMedium)
            }
        }
        if (e.estilo.isNotBlank()) {
            item {
                Tarjeta {
                    Text("Lo que he aprendido de tu estilo", style = MaterialTheme.typography.titleLarge)
                    Text("${e.estilo} Lo tengo en cuenta al sugerirte pintas en Hoy y al ordenar las prendas en Armar.")
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ReglasPintas.FILTROS) { (id, texto) -> Chip(texto, e.filtro == id, { vm.filtro(id) }) }
            }
        }
        e.mensaje?.let { m -> item { Text(m, color = if (e.mensajeOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) } }
        when {
            e.cargando -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            e.visibles.isEmpty() -> item {
                if (e.pintas.isEmpty()) {
                    Column {
                        Text("Cuando armes una pinta y la guardes (o te pongas una sugerida en Hoy), aparecerá aquí.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(irAArmar) { Text("Armar mi primera pinta") }
                    }
                } else {
                    Text("No hay pintas con este filtro.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            else -> items(e.visibles, key = { it.id }) { p -> TarjetaPinta(p, e, vm) }
        }
    }

    e.renombrando?.let { p ->
        var nombre by rememberSaveable(p.id) { mutableStateOf(p.nombre) }
        AlertDialog(
            onDismissRequest = { vm.pedirRenombrar(null) },
            title = { Text("Nombre de la pinta") },
            text = { OutlinedTextField(nombre, { nombre = it.take(60) }, singleLine = true, shape = MaterialTheme.shapes.small) },
            confirmButton = { TextButton({ vm.renombrar(nombre) }) { Text("Guardar") } },
            dismissButton = { TextButton({ vm.pedirRenombrar(null) }) { Text("Cancelar") } },
        )
    }
    e.eliminando?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.pedirEliminar(null) },
            title = { Text("¿Eliminar \"${p.nombre.ifBlank { "esta pinta" }}\"?") },
            text = { Text("Se borra también su historial de uso. Las prendas no se tocan.") },
            confirmButton = { TextButton(vm::eliminar) { Text("Eliminar", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ vm.pedirEliminar(null) }) { Text("Cancelar") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TarjetaPinta(p: Pinta, e: EstadoPintas, vm: PintasViewModel) {
    val ocupada = e.ocupada == p.id
    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.nombre.ifBlank { "Pinta sin nombre" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { vm.alternarFavorita(p) }, enabled = !ocupada) {
                Text(if (p.favorito) "★" else "☆", fontSize = 24.sp,
                    color = if (p.favorito) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(ReglasPintas.meta(p), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        VistaPinta(
            piezas = p.prendas.map { PiezaVista(it.categorias?.grupo.orEmpty(), it.nombre, it.colores, it.fotoPath, it.categorias?.nombre.orEmpty()) },
            urls = e.urls,
            vistaUrlInicial = p.vistaPath?.let { e.urls[it] },
            asegurarOutfit = { p.id },
            alGenerar = { ruta, url -> vm.vistaGenerada(p.id, ruta, url) },
        )
        FotosPinta(p.prendas, e.urls)
        ReglasPintas.avisoNoDisponibles(p)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        val yaHoy = p.usos.any { it.fecha == e.hoy }
        e.paraFecha?.let { f ->
            BotonDegradado("Usar para ${ReglasArmar.nombreDia(f, e.hoy)}", { vm.usarPara(p) }, Modifier.fillMaxWidth(),
                cargando = ocupada, habilitado = !ocupada)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (e.paraFecha == null) {
                BotonDegradado(if (yaHoy) "✓ Puesta hoy" else "Me la pongo hoy", { vm.ponerHoy(p) }, habilitado = !yaHoy && !ocupada)
            } else {
                OutlinedButton({ vm.ponerHoy(p) }, enabled = !yaHoy && !ocupada, shape = MaterialTheme.shapes.small) {
                    Text(if (yaHoy) "✓ Puesta hoy" else "Me la pongo hoy")
                }
            }
            OutlinedButton({ vm.pedirRenombrar(p) }, enabled = !ocupada, shape = MaterialTheme.shapes.small) { Text("Renombrar") }
            TextButton({ vm.pedirEliminar(p) }, enabled = !ocupada) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
fun FotosPinta(prendas: List<PrendaDePinta>, urls: Map<String, String>) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(prendas.take(6), key = { it.id }) { q ->
            Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.extraSmall)) {
                    FotoPrenda(q.fotoPath, q.fotoPath?.let { urls[it] }, q.nombre, q.colores.firstOrNull(), q.categorias?.nombre.orEmpty(), Modifier.fillMaxSize())
                }
                Text(q.nombre, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}
