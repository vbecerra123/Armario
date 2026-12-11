package com.vbecerra.armarioia.ui.vista

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.vbecerra.armarioia.ui.componentes.BotonCompartir
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.Collage
import com.vbecerra.armarioia.datos.PiezaPinta
import com.vbecerra.armarioia.ui.componentes.Chip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Prenda tal como la conoce cada pantalla (Armar, Mis pintas, Calendario). */
data class PiezaVista(val grupo: String, val nombre: String, val colores: List<String>, val fotoPath: String?, val categoria: String = "")

/**
 * Bloque "Ver cómo se ve" (montarVista en docs/lib/vista.js): la imagen hecha con IA (si ya existe, sin volver a generarla),
 * el modo (En maniquí, Puesta · mujer, Puesta · hombre, Juntas) y el botón "Ver cómo se ve junta" / "Generar otra vez".
 * [asegurarOutfit] crea la pinta si aún no está guardada (en Armar) y devuelve su id.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VistaPinta(
    piezas: List<PiezaVista>,
    urls: Map<String, String>,
    vistaUrlInicial: String?,
    asegurarOutfit: suspend () -> String,
    alGenerar: (ruta: String, url: String) -> Unit = { _, _ -> },
    /** Nombre de la pinta para la imagen que se comparte (Fase 15). */
    titulo: String = "Mi pinta",
) {
    if (piezas.size < 2) return
    val contenedor = (LocalContext.current.applicationContext as ArmarioApp).contenedor
    val alcance = rememberCoroutineScope()
    val modo by contenedor.preferencias.modoVista.collectAsState(initial = "maniqui")
    var url by rememberSaveable(vistaUrlInicial) { mutableStateOf(vistaUrlInicial) }
    var generando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        url?.let { u ->
            AsyncImage(
                model = u, contentDescription = "Cómo se ve la pinta (imagen hecha con IA)",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Text("Imagen hecha con IA: es una aproximación.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Collage.MODOS.forEach { (id, texto) ->
                Chip(texto, id == modo, { alcance.launch { contenedor.preferencias.cambiarModoVista(id) } })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                enabled = !generando, shape = MaterialTheme.shapes.small,
                onClick = {
                    generando = true; error = null
                    alcance.launch {
                        try {
                            val id = asegurarOutfit()
                            val (ruta, nueva) = contenedor.vista.generar(
                                id, piezas.map { PiezaPinta(it.grupo, it.nombre, it.colores, it.fotoPath) }, urls, modo,
                            )
                            url = nueva
                            alGenerar(ruta, nueva)
                        } catch (c: CancellationException) {
                            throw c
                        } catch (e: Exception) {
                            error = e.message ?: "La IA no pudo armar la imagen."
                        } finally {
                            generando = false
                        }
                    }
                },
            ) { Text(if (url != null) "Generar otra vez" else "Ver cómo se ve junta") }
            if (generando) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            BotonCompartir(titulo, piezas.map { PiezaPinta(it.grupo, it.nombre, it.colores, it.fotoPath) }, urls, url)
        }
        if (generando) Text("La IA está juntando tu pinta… (unos 20 segundos)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}
