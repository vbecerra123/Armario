package com.vbecerra.armarioia.ui.compras

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil3.compose.AsyncImage
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.BorradorPrenda
import com.vbecerra.armarioia.datos.Candidato
import com.vbecerra.armarioia.datos.EvaluacionCompra
import com.vbecerra.armarioia.datos.ProcesadorFotos
import com.vbecerra.armarioia.datos.RepositorioArmario
import com.vbecerra.armarioia.datos.RepositorioDeseos
import com.vbecerra.armarioia.datos.ServicioIA
import com.vbecerra.armarioia.datos.SugerenciaIA
import com.vbecerra.armarioia.datos.traducir
import com.vbecerra.armarioia.ui.componentes.BotonDegradado
import com.vbecerra.armarioia.ui.componentes.FotoPrenda
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EstadoCompra(
    /** La foto de la tienda: solo en memoria (no se sube salvo que la agregues o la guardes como deseo). */
    val foto: ByteArray? = null,
    val paso: String? = null,
    val sugerencia: SugerenciaIA? = null,
    val evaluacion: EvaluacionCompra? = null,
    val urls: Map<String, String> = emptyMap(),
    val error: String? = null,
    val guardando: Boolean = false,
    val guardadoComoDeseo: Boolean = false,
    val irAAgregar: Boolean = false,
) {
    val trabajando get() = paso != null
}

/** Textos del veredicto (lógica pura). */
object ReglasCompraUi {
    fun veredicto(v: String): String = when (v) {
        "buena" -> "👍 Buena compra"
        "ya_tienes" -> "✋ Ya tienes algo así"
        else -> "🤔 Piénsalo"
    }
}

class MeLoComproViewModel(
    private val deseos: RepositorioDeseos,
    private val armario: RepositorioArmario,
    private val ia: ServicioIA,
    private val leerFoto: suspend (Uri) -> ByteArray,
) : ViewModel() {
    private val _estado = MutableStateFlow(EstadoCompra())
    val estado: StateFlow<EstadoCompra> = _estado.asStateFlow()
    private var trabajo: Job? = null

    fun usarFoto(uri: Uri) {
        trabajo?.cancel()
        _estado.value = EstadoCompra(paso = "Preparando la foto…")
        trabajo = viewModelScope.launch {
            try {
                val jpeg = leerFoto(uri)
                _estado.update { it.copy(foto = jpeg, paso = "Mirando la prenda…") }
                val s = ia.analizar(ProcesadorFotos.jpegReducido(jpeg, 768))
                _estado.update { it.copy(sugerencia = s, paso = "Comparando con tu armario…") }
                val ev = deseos.evaluar(s)
                val rutas = ev.parecidas.mapNotNull { it.fotoPath } + ev.mejores.flatMap { c -> c.prendas.mapNotNull { it.fotoPath } }
                val urls = runCatching { deseos.firmar(rutas) }.getOrDefault(emptyMap())
                _estado.update { it.copy(evaluacion = ev, urls = urls, paso = null) }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update { it.copy(paso = null, error = e.message?.takeIf { m -> m.isNotBlank() } ?: traducir(e)) }
            }
        }
    }

    /** "La compré: agregarla": abre Agregar prenda con la foto y los datos, sin volver a llamar a la IA. */
    fun agregarAlArmario() {
        val e = _estado.value
        val foto = e.foto ?: return
        val s = e.sugerencia ?: return
        armario.dejarBorrador(BorradorPrenda(foto, s))
        _estado.update { it.copy(irAAgregar = true) }
    }

    fun yaFueAAgregar() = _estado.update { it.copy(irAAgregar = false) }

    fun guardarComoDeseo() {
        val e = _estado.value
        val s = e.sugerencia ?: return
        if (e.guardando || e.guardadoComoDeseo) return
        _estado.update { it.copy(guardando = true, error = null) }
        viewModelScope.launch {
            try {
                deseos.agregar(
                    nombre = s.nombreSugerido.ifBlank { s.categoria }, origen = "compra", categoriaId = s.categoriaId,
                    colores = s.colores, estampado = s.estampado, formalidad = s.formalidad, calidez = s.calidez,
                    nota = e.evaluacion?.razones?.firstOrNull(),
                    foto = e.foto?.let { ProcesadorFotos.jpegReducido(it, 768) },
                )
                _estado.update { it.copy(guardando = false, guardadoComoDeseo = true) }
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                _estado.update { it.copy(guardando = false, error = traducir(err)) }
            }
        }
    }

    fun otraVez() { trabajo?.cancel(); _estado.value = EstadoCompra() }

    companion object {
        val Fabrica = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ArmarioApp
                val c = app.contenedor
                MeLoComproViewModel(c.deseos, c.armario, c.ia) { uri ->
                    try {
                        ProcesadorFotos.prepararJpeg(app, uri)
                    } finally {
                        if (uri.authority == "${app.packageName}.fotos") runCatching { app.contentResolver.delete(uri, null, null) }
                    }
                }
            }
        }
    }
}

/** "¿Me lo compro?" (Fase 13): foto de una prenda en la tienda → con cuántas cosas tuyas combina y si ya tienes algo así. */
@Composable
fun PantallaMeLoCompro(
    onAgregarPrenda: () -> Unit,
    onDeseos: () -> Unit,
    modifier: Modifier = Modifier,
    vm: MeLoComproViewModel = viewModel(factory = MeLoComproViewModel.Fabrica),
) {
    val e by vm.estado.collectAsStateWithLifecycle()
    val contexto = LocalContext.current
    LaunchedEffect(e.irAAgregar) { if (e.irAAgregar) { vm.yaFueAAgregar(); onAgregarPrenda() } }

    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::usarFoto) }
    var uriCamara by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> uriCamara?.takeIf { ok }?.let(vm::usarFoto) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column {
                Text("¿Me lo compro?", style = MaterialTheme.typography.headlineMedium)
                Text("Tómale una foto a la prenda en la tienda (o a una captura de la tienda en línea) y te digo cómo va con tu armario.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Tarjeta {
                e.foto?.let {
                    AsyncImage(it, "Prenda de la tienda", contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(MaterialTheme.shapes.small))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton({ val u = archivoCamara(contexto); uriCamara = u; camara.launch(u) }, enabled = !e.trabajando,
                        shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) { Text("Tomar foto") }
                    OutlinedButton({ galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        enabled = !e.trabajando, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) { Text("Elegir foto") }
                }
                Text("La foto se usa solo para este análisis (cuenta como 1 del tope diario de la IA). No se guarda salvo que la agregues o la guardes en tu lista de deseos.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                e.paso?.let {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.padding(2.dp).heightIn(max = 18.dp), strokeWidth = 2.dp)
                        Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
                e.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
        e.evaluacion?.let { ev ->
            item { Resultado(ev, e) }
            if (ev.mejores.isNotEmpty()) item {
                Tarjeta {
                    Text("Así la combinarías", style = MaterialTheme.typography.titleLarge)
                    ev.mejores.forEach { c -> FilaPinta(c, e) }
                }
            }
            if (ev.parecidas.isNotEmpty()) item {
                Tarjeta {
                    Text("Lo que ya tienes parecido", style = MaterialTheme.typography.titleLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ev.parecidas.take(4).forEach { p ->
                            Column(Modifier.weight(1f)) {
                                Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.extraSmall)) {
                                    FotoPrenda(p.fotoPath, p.fotoPath?.let { e.urls[it] }, p.nombre, p.colores.firstOrNull(), p.categoria, Modifier.fillMaxSize())
                                }
                                Text(p.nombre, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotonDegradado("La compré: agregarla", vm::agregarAlArmario, Modifier.fillMaxWidth())
                    OutlinedButton(vm::guardarComoDeseo, enabled = !e.guardando && !e.guardadoComoDeseo,
                        shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                        Text(if (e.guardadoComoDeseo) "✓ Guardada en tu lista de deseos" else if (e.guardando) "Guardando…" else "Guardar en mi lista de deseos")
                    }
                    if (e.guardadoComoDeseo) TextButton(onDeseos) { Text("Ver mi lista de deseos") }
                    TextButton(vm::otraVez, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("No, gracias · probar con otra") }
                }
            }
        }
    }
}

@Composable
private fun Resultado(ev: EvaluacionCompra, e: EstadoCompra) {
    Tarjeta {
        Text(ReglasCompraUi.veredicto(ev.veredicto), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        e.sugerencia?.let { s ->
            Text("${s.nombreSugerido.ifBlank { s.categoria }} · ${s.colores.joinToString(", ")}", fontWeight = FontWeight.SemiBold)
        }
        if (ev.posibles > 0) Text("Combina con ${ev.combinaCon} de ${ev.posibles} prendas tuyas que podrían acompañarla.")
        ev.razones.forEach { Text("• $it", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Una pinta propuesta: la prenda de la tienda (foto en memoria) junto a las tuyas. */
@Composable
private fun FilaPinta(c: Candidato, e: EstadoCompra) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        c.prendas.take(5).forEach { p ->
            Column(Modifier.weight(1f)) {
                Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.extraSmall)
                    .background(MaterialTheme.colorScheme.surfaceVariant)) {
                    if (p.id == "candidata" && e.foto != null) {
                        AsyncImage(e.foto, "La prenda nueva", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        FotoPrenda(p.fotoPath, p.fotoPath?.let { e.urls[it] }, p.nombre, p.colores.firstOrNull(), p.categoria, Modifier.fillMaxSize())
                    }
                }
                Text(if (p.id == "candidata") "La nueva" else p.nombre, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun archivoCamara(contexto: Context): Uri {
    val carpeta = File(contexto.cacheDir, "fotos").apply { mkdirs() }
    val archivo = File.createTempFile("tienda-", ".jpg", carpeta)
    return FileProvider.getUriForFile(contexto, "${contexto.packageName}.fotos", archivo)
}
