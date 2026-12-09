package com.vbecerra.armarioia.ui.ajustes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.ReglasCalendario
import com.vbecerra.armarioia.datos.UsoHistorial
import com.vbecerra.armarioia.datos.traducir
import com.vbecerra.armarioia.ui.armar.FotosPinta
import com.vbecerra.armarioia.ui.componentes.Tarjeta

/** Historial: lo que te pusiste, por fecha (usos con sus outfits). */
@Composable
fun PantallaHistorial(modifier: Modifier = Modifier) {
    val repo = (LocalContext.current.applicationContext as ArmarioApp).contenedor.ajustes
    var usos by remember { mutableStateOf<List<UsoHistorial>?>(null) }
    var urls by remember { mutableStateOf(mapOf<String, String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    val hoy = remember { java.time.LocalDate.now(java.time.ZoneId.of("America/Bogota")).toString() }

    LaunchedEffect(Unit) {
        try {
            val lista = repo.historial()
            usos = lista
            val rutas = lista.flatMap { u -> listOfNotNull(u.outfits?.vistaPath) + u.outfits?.prendas.orEmpty().mapNotNull { it.fotoPath } }.distinct()
            urls = runCatching { repo.firmar(rutas) }.getOrDefault(emptyMap())
        } catch (e: Exception) {
            error = traducir(e); usos = emptyList()
        }
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Historial", style = MaterialTheme.typography.headlineMedium) }
        error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        val lista = usos
        when {
            lista == null -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            lista.isEmpty() -> item { Text("Aún no has registrado pintas. Cuando toques \"Me lo pongo\", aparecerán aquí.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else -> items(lista, key = { it.id }) { u ->
                Tarjeta {
                    Column {
                        Text(ReglasCalendario.tituloDia(u.fecha, hoy).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleMedium)
                        u.outfits?.nombre?.takeIf { it.isNotBlank() }?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    u.outfits?.let { FotosPinta(it.prendas, urls) }
                }
            }
        }
    }
}
