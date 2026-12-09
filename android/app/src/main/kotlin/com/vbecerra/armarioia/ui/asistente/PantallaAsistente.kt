package com.vbecerra.armarioia.ui.asistente

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.MensajeChat
import com.vbecerra.armarioia.datos.ReglasAsistente
import com.vbecerra.armarioia.datos.traducir
import com.vbecerra.armarioia.ui.armar.ReglasArmar
import com.vbecerra.armarioia.ui.componentes.BotonDegradado
import com.vbecerra.armarioia.ui.componentes.FotoPrenda
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Chat con el asistente (docs/asistente.html). [pregunta]: si viene de Hoy, la pregunta queda escrita
 * para que la persona la revise y la envíe; nunca se envía sola.
 */
@Composable
fun PantallaAsistente(pregunta: String?, modifier: Modifier = Modifier) {
    val contenedor = (LocalContext.current.applicationContext as ArmarioApp).contenedor
    val repo = contenedor.asistente
    val mensajes by repo.mensajes.collectAsStateWithLifecycle()
    var entrada by rememberSaveable { mutableStateOf(pregunta?.take(2000).orEmpty()) }
    var avance by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val alcance = rememberCoroutineScope()
    val lista = rememberLazyListState()
    var urls by remember { mutableStateOf(mapOf<String, String>()) }

    LaunchedEffect(mensajes.size, avance) { if (mensajes.isNotEmpty()) lista.animateScrollToItem(mensajes.size + 1) }
    // Firma las fotos de los outfits que el asistente propuso
    LaunchedEffect(mensajes) {
        val rutas = mensajes.flatMap { m -> m.outfits.flatMap { o -> o.prendas.mapNotNull { it.fotoPath } } }.filter { it !in urls }.distinct()
        if (rutas.isNotEmpty()) urls = urls + runCatching { repo.firmar(rutas) }.getOrDefault(emptyMap())
    }

    fun enviar(texto: String) {
        val t = texto.trim()
        if (t.isEmpty() || avance != null) return
        entrada = ""; error = null
        repo.agregar(MensajeChat(true, t))
        avance = "Pensando…"
        alcance.launch {
            try {
                val detalle = contenedor.preferencias.detalle.first()
                repo.agregar(repo.preguntar(detalle) { avance = it })
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                repo.quitarUltimo() // la pregunta no se respondió: se puede reintentar
                entrada = t
                error = traducir(e)
            } finally {
                avance = null
            }
        }
    }

    Column(modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = lista,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Asistente", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    if (mensajes.isNotEmpty()) TextButton({ repo.limpiar(); error = null }) { Text("Nueva conversación") }
                }
            }
            if (mensajes.isEmpty()) {
                item { Text("¿En qué te ayudo? Pregúntame por tu ropa, el clima o qué ponerte.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(ReglasAsistente.RAPIDAS) { (titulo, detalle, texto) ->
                    Tarjeta(Modifier.clickable { enviar(texto) }) {
                        Text(titulo, fontWeight = FontWeight.Bold)
                        Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            items(mensajes) { m -> Burbuja(m, urls) }
            item {
                avance?.let { a ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(a, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = entrada, onValueChange = { entrada = it.take(2000) },
                placeholder = { Text("Escribe tu pregunta…") },
                maxLines = 5, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f),
            )
            BotonDegradado("Enviar", { enviar(entrada) }, habilitado = avance == null && entrada.isNotBlank())
        }
    }
}

@Composable
private fun Burbuja(m: MensajeChat, urls: Map<String, String>) {
    val forma = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (m.deMi) Alignment.End else Alignment.Start) {
        Box(
            Modifier
                .widthIn(max = 320.dp)
                .clip(forma)
                .then(
                    if (m.deMi) Modifier.background(MaterialTheme.colorScheme.primary)
                    else Modifier.background(MaterialTheme.colorScheme.surfaceContainer)
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(if (m.deMi) m.texto else ReglasArmar.textoPlano(m.texto), color = if (m.deMi) Color.White else MaterialTheme.colorScheme.onSurface)
        }
        val usadas = ReglasAsistente.nombres(m.herramientas)
        if (usadas.isNotEmpty()) {
            Text(usadas.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, start = 6.dp))
        }
        m.outfits.forEach { o ->
            Tarjeta(Modifier.padding(top = 8.dp)) {
                Text(o.titulo, style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    o.prendas.take(5).forEach { p ->
                        Column(Modifier.weight(1f)) {
                            Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.extraSmall)) {
                                FotoPrenda(p.fotoPath, p.fotoPath?.let { urls[it] }, p.nombre, null, p.categoria, Modifier.fillMaxSize())
                            }
                            Text(p.nombre, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
