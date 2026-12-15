package com.vbecerra.armarioia.ui.hoy

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import com.vbecerra.armarioia.datos.ReglasCompra
import com.vbecerra.armarioia.ui.componentes.HojaLavanderia
import com.vbecerra.armarioia.ui.componentes.ReglasLavanderia
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vbecerra.armarioia.datos.Candidato
import com.vbecerra.armarioia.datos.Clima
import com.vbecerra.armarioia.datos.Franja
import com.vbecerra.armarioia.datos.OutfitPlaneado
import com.vbecerra.armarioia.datos.PintaPlaneada
import com.vbecerra.armarioia.datos.PintaPuesta
import com.vbecerra.armarioia.datos.PrendaCandidata
import com.vbecerra.armarioia.datos.PrendaDeOutfit
import com.vbecerra.armarioia.datos.PrendaPinta
import com.vbecerra.armarioia.datos.ReglasHoy
import com.vbecerra.armarioia.datos.UbicacionActual
import com.vbecerra.armarioia.ui.componentes.BotonDegradado
import com.vbecerra.armarioia.ui.componentes.Chip
import com.vbecerra.armarioia.ui.componentes.FotoPrenda
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme
import kotlinx.coroutines.launch

/** Acciones de la pantalla (para mostrarla en Previews sin ViewModel). */
class AccionesHoy(
    val animo: (String) -> Unit = {},
    val plan: (String) -> Unit = {},
    val noche: (Boolean) -> Unit = {},
    val otraCiudad: (Boolean) -> Unit = {},
    val ciudad: (String) -> Unit = {},
    val confirmarCiudad: () -> Unit = {},
    val actualizarClima: () -> Unit = {},
    val sugerirConOlvidada: () -> Unit = {},
    val mandarALavar: (Set<String>) -> Unit = {},
    val verRetos: () -> Unit = {},
    val cerrarLavanderia: () -> Unit = {},
    val posponerOlvidada: () -> Unit = {},
    val sugerir: () -> Unit = {},
    val aceptar: (Int) -> Unit = {},
    val otraOpcion: (Int) -> Unit = {},
    val noMeGusta: (Int) -> Unit = {},
    val alternarMotivo: (String) -> Unit = {},
    val otroMotivo: (String) -> Unit = {},
    val cancelarRechazo: () -> Unit = {},
    val guardarRechazo: () -> Unit = {},
    val meLaPongo: (String) -> Unit = {},
    val copiarMensaje: () -> Unit = {},
    val abrirClaude: () -> Unit = {},
    val preguntarAsistente: () -> Unit = {},
    val verCalendario: () -> Unit = {},
)

@Composable
fun PantallaHoy(
    onAsistente: (String) -> Unit,
    onCalendario: () -> Unit,
    modifier: Modifier = Modifier,
    onRetos: () -> Unit = {},
    vm: HoyViewModel = viewModel(factory = HoyViewModel.Fabrica),
) {
    val estado by vm.estado.collectAsStateWithLifecycle()
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val pedirUbicacion = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permisos ->
        val concedido = permisos[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            permisos[Manifest.permission.ACCESS_FINE_LOCATION] == true
        alcance.launch { vm.actualizarUbicacion(if (concedido) UbicacionActual.obtener(contexto) else null) }
    }
    LaunchedEffect(Unit) {
        val concedido = ContextCompat.checkSelfPermission(contexto, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        when {
            concedido -> alcance.launch { vm.actualizarUbicacion(UbicacionActual.obtener(contexto)) }
            // Hoy se vuelve a componer cada vez que se abre: el permiso se pide una sola vez, no en cada visita.
            vm.pedirUbicacionPrimeraVez() ->
                pedirUbicacion.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
            else -> vm.climaSinUbicacion()
        }
    }
    // Al volver a Hoy (desde otra pestaña, o con la app que vuelve del fondo) lo de hoy pudo cambiar.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.alVolver() }
    ContenidoHoy(
        estado = estado,
        acciones = AccionesHoy(
            animo = vm::elegirAnimo, plan = vm::elegirPlan, noche = vm::saleDeNoche, otraCiudad = vm::enOtraCiudad,
            ciudad = vm::ciudad, confirmarCiudad = vm::confirmarCiudad, sugerir = vm::sugerir, aceptar = vm::aceptar,
            otraOpcion = vm::otraOpcion, noMeGusta = vm::abrirRechazo, alternarMotivo = vm::alternarMotivo,
            otroMotivo = vm::otroMotivo, cancelarRechazo = vm::cancelarRechazo, guardarRechazo = vm::guardarRechazo,
            meLaPongo = vm::meLaPongo,
            copiarMensaje = {
                copiar(contexto, estado.mensajeClaude)
                vm.mensajeCopiado()
            },
            abrirClaude = { contexto.startActivity(Intent(Intent.ACTION_VIEW, ReglasHoy.enlaceClaude(estado.mensajeClaude).toUri())) },
            // Al asistente de la app va sin "Usa mi conector Armario." (como btn-asistente en docs/hoy.js)
            preguntarAsistente = { onAsistente(estado.mensajeClaude.replace("Usa mi conector Armario. ", "")) },
            verCalendario = onCalendario,
            actualizarClima = vm::cargarClima,
            sugerirConOlvidada = vm::sugerirConOlvidada,
            mandarALavar = vm::mandarALavar,
            cerrarLavanderia = vm::cerrarLavanderia,
            posponerOlvidada = vm::posponerOlvidada,
            verRetos = onRetos,
        ),
        modifier = modifier,
    )
}

private fun copiar(contexto: Context, texto: String) {
    val portapapeles = contexto.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    portapapeles.setPrimaryClip(ClipData.newPlainText("Mensaje para Claude", texto))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContenidoHoy(estado: EstadoHoy, acciones: AccionesHoy, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column {
                if (estado.fecha.isNotEmpty()) {
                    Text(ReglasHoy.fechaLarga(estado.fecha), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
                Text(estado.saludo, style = MaterialTheme.typography.headlineMedium)
                Text("Vístete para sentirte tú.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { TarjetaClima(estado, acciones.actualizarClima) }
        if (estado.planeadas.isNotEmpty() || estado.puestasHoy.isNotEmpty()) item { TarjetaDeHoy(estado, acciones) }
        estado.olvidada?.let { p -> item { TarjetaOlvidada(p, estado, acciones) } }
        if (estado.racha > 0 || estado.textoReto != null) item {
            Tarjeta(Modifier.clickable(onClick = acciones.verRetos)) {
                if (estado.racha > 0) Text(com.vbecerra.armarioia.datos.ReglasRetos.textoRacha(estado.racha), color = MaterialTheme.colorScheme.primary)
                estado.textoReto?.let { Text("Tu reto: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        item { TarjetaDia(estado, acciones) }

        estado.sinCandidatos?.let { texto -> item { Tarjeta { Text(texto) } } }
        if (estado.visibles.isNotEmpty()) {
            item { Text("Te propongo", style = MaterialTheme.typography.titleLarge) }
            items(estado.visibles, key = { it.first }) { (i, c) -> TarjetaOutfit(i, c, estado, acciones) }
        }
        if (estado.yaSugirio) item { TarjetaClaude(estado, acciones) }
    }

    estado.rechazando?.let { DialogoMotivo(estado, acciones) }
    estado.paraLavar?.let { prendas ->
        HojaLavanderia(
            titulo = "¿Algo va para lavar?",
            texto = "Lo que marques pasa a la lavandería y no te lo sugiero hasta que lo laves.",
            boton = "Mandar a lavar",
            prendas = prendas,
            marcadas = ReglasLavanderia.marcadasPorDefecto(prendas),
            onListo = acciones.mandarALavar,
            onCerrar = acciones.cerrarLavanderia,
        )
    }
}

/** Fase 12: "¿Hoy le damos una oportunidad a…?" con una prenda que no usas hace tiempo. */
@Composable
private fun TarjetaOlvidada(p: com.vbecerra.armarioia.datos.Prenda, estado: EstadoHoy, acciones: AccionesHoy) {
    Tarjeta {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp, 84.dp).clip(MaterialTheme.shapes.extraSmall)) {
                FotoPrenda(p.fotoPath, p.fotoPath?.let { estado.urls[it] }, p.nombre, p.colores.firstOrNull(), p.categoria, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f)) {
                Text("¿Hoy le damos una oportunidad a tu ${p.nombre.replaceFirstChar { it.lowercase() }}?", style = MaterialTheme.typography.titleMedium)
                Text(
                    p.ultimoUso?.let { "La usaste por última vez el ${ReglasCompra.fechaCorta(it)}." } ?: "Todavía no la has usado.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(acciones.sugerirConOlvidada, enabled = !estado.sugiriendo, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) {
                Text("Sugerirme con ella")
            }
            TextButton(acciones.posponerOlvidada) { Text("Ahora no") }
        }
    }
}

/** Tarjeta de clima: franjas mañana, tarde y noche, y un consejo (cargarClima en docs/hoy.js). */
@Composable
private fun TarjetaClima(estado: EstadoHoy, actualizar: () -> Unit) {
    val clima = estado.clima
    if (clima == null) {
        Tarjeta {
            Text("Pronóstico de hoy", style = MaterialTheme.typography.titleLarge)
            if (estado.cargandoClima) {
                Text("Consultando el clima…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(estado.errorClima ?: "No hay datos del clima.", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = actualizar) { Text("Intentar de nuevo") }
            }
        }
        return
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("PRONÓSTICO DE HOY", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                Text(ReglasHoy.tituloClima(clima), style = MaterialTheme.typography.titleLarge)
                Text(ReglasHoy.fechaLarga(clima.fecha), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Text("${ReglasHoy.grados(clima.tempMin)}–${ReglasHoy.grados(clima.tempMax)}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        }
        if (clima.ciudad == "Tu ubicación actual") {
            Text("Ubicación usada solo para el clima; no se guarda.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            clima.franjas.forEach { f -> FranjaClima(f, Modifier.weight(1f)) }
        }
        Text(ReglasHoy.consejo(clima), color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (estado.cargandoClima) "Actualizando…" else "Pronóstico de Open-Meteo",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = actualizar, enabled = !estado.cargandoClima) { Text("Actualizar") }
        }
    }
}

@Composable
private fun FranjaClima(f: Franja, modifier: Modifier) {
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), MaterialTheme.shapes.small)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(f.franja, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Text(ReglasHoy.icono(f.lluviaProb), style = MaterialTheme.typography.titleLarge)
        Text("${ReglasHoy.grados(f.tempMin)}–${ReglasHoy.grados(f.tempMax)}", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
        Text("lluvia ${f.lluviaProb.toInt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
    }
}

/**
 * Lo de hoy: la pinta que dejó lista en el calendario (mostrarPlaneada en docs/hoy.js) y lo que ya se puso,
 * aunque lo haya marcado en Armar, Mis pintas, el Calendario o la web (antes eso no salía aquí).
 */
@Composable
private fun TarjetaDeHoy(estado: EstadoHoy, acciones: AccionesHoy) {
    Tarjeta {
        if (estado.planeadas.isNotEmpty()) {
            Text(
                if (estado.planeadas.size == 1) "Tu pinta lista para hoy" else "Tus pintas listas para hoy",
                style = MaterialTheme.typography.titleLarge,
            )
            estado.planeadas.forEach { p -> PintaDelDia(p, estado, acciones) }
        }
        if (estado.puestasHoy.isNotEmpty()) {
            Text(
                "Lo que te pusiste hoy",
                style = if (estado.planeadas.isEmpty()) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            )
            estado.puestasHoy.forEach { p -> PintaPuestaHoy(p, estado) }
        }
        TextButton(onClick = acciones.verCalendario) { Text("Ver en el calendario →") }
    }
}

/** Las prendas de una pinta guardada, en orden de capas, para las miniaturas. */
private fun OutfitPlaneado.piezas(): List<PrendaCandidata> {
    val orden = mapOf("base" to 0, "abrigo" to 1, "calzado" to 2, "accesorio" to 3)
    return prendas.sortedBy { orden[it.capa] ?: 9 }.mapNotNull { op ->
        op.prendas?.let { PrendaCandidata(it.id, it.nombre, it.categorias?.nombre.orEmpty(), it.categorias?.grupo.orEmpty(), it.colores, it.fotoPath) }
    }
}

@Composable
private fun PintaPuestaHoy(p: PintaPuesta, estado: EstadoHoy) {
    val o = p.outfits ?: return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        o.nombre.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        FotosOutfit(o.piezas(), estado.urls)
        Text("✓ Quedó en tu historial", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PintaDelDia(p: PintaPlaneada, estado: EstadoHoy, acciones: AccionesHoy) {
    val o = p.outfits ?: return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(p.momento?.takeIf { it.isNotBlank() } ?: o.nombre, style = MaterialTheme.typography.titleMedium)
        o.vistaPath?.let { ruta ->
            estado.urls[ruta]?.let { url ->
                FotoPrenda(ruta, url, "Cómo se ve la pinta", null, "", Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.small), ContentScale.Crop)
            }
        }
        FotosOutfit(o.piezas(), estado.urls)
        val ya = o.id in estado.puestas
        BotonDegradado(
            texto = when {
                o.id in estado.recienPuestas -> "✓ ¡Que te vaya bien!"
                ya -> "✓ Ya la registraste hoy"
                else -> "Me la pongo"
            },
            onClick = { acciones.meLaPongo(o.id) },
            habilitado = !ya && estado.registrando == null,
            cargando = estado.registrando == o.id,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** "¿Cómo va tu día?": ánimo, plan, noche, ciudad y "Sugerirme outfits". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TarjetaDia(estado: EstadoHoy, acciones: AccionesHoy) {
    Tarjeta {
        Text("¿Cómo va tu día?", style = MaterialTheme.typography.titleLarge)
        Etiqueta("¿Cómo te sientes?")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReglasHoy.ANIMOS.forEach { a -> Chip(a, estado.animo == a, { acciones.animo(a) }) }
            // Un ánimo escrito desde Claude (texto libre) también se muestra, marcado
            estado.animo?.takeIf { it !in ReglasHoy.ANIMOS }?.let { a -> Chip(a, true, { acciones.animo(a) }) }
        }
        Etiqueta("¿Qué vas a hacer?")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReglasHoy.PLANES.forEach { p -> Chip(p, estado.plan == p, { acciones.plan(p) }) }
            estado.plan?.takeIf { it !in ReglasHoy.PLANES }?.let { p -> Chip(p, true, { acciones.plan(p) }) }
        }
        Casilla("Salgo de noche", estado.saleDeNoche, acciones.noche)
        Casilla("Hoy estoy en otra ciudad", estado.enOtraCiudad, acciones.otraCiudad)
        if (estado.enOtraCiudad) {
            OutlinedTextField(
                value = estado.ciudad, onValueChange = acciones.ciudad,
                label = { Text("Ciudad") }, placeholder = { Text("Ej. Medellín…") },
                singleLine = true, shape = MaterialTheme.shapes.small,
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { acciones.confirmarCiudad() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused) acciones.confirmarCiudad() },
            )
        }
        estado.aviso?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        BotonDegradado(
            texto = if (estado.sugiriendo) "Pensando…" else "Sugerirme outfits",
            onClick = acciones.sugerir,
            cargando = estado.sugiriendo,
            habilitado = !estado.sugiriendo,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Cada propuesta: fotos, el porqué y Me lo pongo / Otra opción / No me gusta (tarjetaOutfit en docs/hoy.js). */
@Composable
private fun TarjetaOutfit(indice: Int, c: Candidato, estado: EstadoHoy, acciones: AccionesHoy) {
    Tarjeta {
        FotosOutfit(c.prendas, estado.urls)
        Text(ReglasHoy.porQue(c), style = MaterialTheme.typography.bodyMedium)
        com.vbecerra.armarioia.ui.componentes.BotonCompartir(
            titulo = estado.plan ?: "Mi pinta de hoy",
            piezas = c.prendas.map { com.vbecerra.armarioia.datos.PiezaPinta(it.grupo, it.nombre, it.colores, it.fotoPath) },
            urls = estado.urls, vistaUrl = null,
        )
        if (indice in estado.aceptados) {
            Text("¡Listo! Lo guardé en tu historial. Que te vaya bien hoy.", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        } else {
            val ocupado = estado.procesando != null
            BotonDegradado(
                "Me lo pongo", { acciones.aceptar(indice) }, Modifier.fillMaxWidth(),
                cargando = estado.procesando == indice && estado.rechazando == null, habilitado = !ocupado,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton({ acciones.otraOpcion(indice) }, Modifier.weight(1f), enabled = !ocupado, shape = MaterialTheme.shapes.small) {
                    Text("Otra opción")
                }
                OutlinedButton({ acciones.noMeGusta(indice) }, Modifier.weight(1f), enabled = !ocupado, shape = MaterialTheme.shapes.small) {
                    Text("No me gusta")
                }
            }
        }
    }
}

/** `.fotos-outfit` de la web: miniaturas 3:4 con el nombre debajo. */
@Composable
private fun FotosOutfit(prendas: List<PrendaCandidata>, urls: Map<String, String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        prendas.forEach { p ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.small)) {
                    FotoPrenda(p.fotoPath, p.fotoPath?.let { urls[it] }, p.nombre, p.colores.firstOrNull(), p.categoria, Modifier.fillMaxSize())
                }
                Text(
                    p.nombre, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** "¿Quieres afinarlo conversando?": asistente de la app, copiar el mensaje o abrirlo en Claude. */
@Composable
private fun TarjetaClaude(estado: EstadoHoy, acciones: AccionesHoy) {
    Tarjeta {
        Text("¿Quieres afinarlo conversando?", style = MaterialTheme.typography.titleLarge)
        Text(
            "Pregúntale al asistente con tu día ya escrito, aquí mismo. O ábrelo en Claude con tu conector Armario.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BotonDegradado("Preguntarle al asistente", acciones.preguntarAsistente, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(acciones.copiarMensaje, Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) { Text("Copiar mensaje") }
            OutlinedButton(acciones.abrirClaude, Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) { Text("Abrir en Claude") }
        }
        estado.avisoCopiar?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
    }
}

/** "¿Qué no te gustó?" con los motivos de docs/hoy.js y un campo "Otro". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogoMotivo(estado: EstadoHoy, acciones: AccionesHoy) {
    AlertDialog(
        onDismissRequest = acciones.cancelarRechazo,
        title = { Text("¿Qué no te gustó?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReglasHoy.MOTIVOS.forEach { m -> Chip(m, m in estado.motivos, { acciones.alternarMotivo(m) }) }
                }
                OutlinedTextField(
                    value = estado.otroMotivo, onValueChange = acciones.otroMotivo,
                    placeholder = { Text("Otro motivo (opcional)…") }, singleLine = true,
                    shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = acciones.guardarRechazo, enabled = estado.procesando == null) {
                if (estado.procesando != null) CircularProgressIndicator(Modifier.padding(end = 8.dp).heightIn(max = 16.dp), strokeWidth = 2.dp)
                Text("Guardar")
            }
        },
        dismissButton = { TextButton(onClick = acciones.cancelarRechazo) { Text("Cancelar") } },
    )
}

@Composable
private fun Etiqueta(texto: String) {
    Text(texto, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Casilla(texto: String, marcada: Boolean, onCambio: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = marcada, onCheckedChange = onCambio)
        Text(texto)
    }
}

private val climaEjemplo = Clima(
    "Bogotá, Colombia", "2026-12-08", 9.0, 19.0, 70.0,
    listOf(Franja("mañana", 9.0, 15.0, 20.0), Franja("tarde", 14.0, 19.0, 40.0), Franja("noche", 10.0, 12.0, 70.0)),
)
private val candidatoEjemplo = Candidato(
    3.7, listOf("colores que combinan", "abrigo adecuado para 9°C"),
    listOf(
        PrendaCandidata("1", "Camisa blanca", "camisa", "superior", listOf("blanco")),
        PrendaCandidata("2", "Jean azul", "jean", "inferior", listOf("azul")),
        PrendaCandidata("3", "Tenis", "tenis", "calzado", listOf("negro")),
    ),
)

@Preview(name = "Hoy · lo que te pusiste", showBackground = true, heightDp = 760)
@Composable
private fun HoyPuestaPreview() {
    ArmarioIATheme {
        ContenidoHoy(
            EstadoHoy(
                fecha = "2026-12-14", saludo = "Hola, Danny", clima = climaEjemplo, cargandoClima = false,
                puestasHoy = listOf(
                    PintaPuesta(
                        "u1",
                        OutfitPlaneado(
                            "o1", "Armada por mí",
                            prendas = listOf(
                                PrendaDeOutfit("base", PrendaPinta("1", "Camisa blanca", listOf("blanco"))),
                                PrendaDeOutfit("base", PrendaPinta("2", "Jean azul", listOf("azul"))),
                                PrendaDeOutfit("calzado", PrendaPinta("3", "Tenis", listOf("negro"))),
                            ),
                        ),
                    ),
                ),
            ),
            AccionesHoy(),
        )
    }
}

@Preview(name = "Hoy", showBackground = true, heightDp = 1400)
@Preview(name = "Hoy · oscuro", showBackground = true, heightDp = 1400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HoyPreview() {
    ArmarioIATheme {
        ContenidoHoy(
            EstadoHoy(
                fecha = "2026-12-08", saludo = "Hola, Danny", clima = climaEjemplo, cargandoClima = false,
                animo = "Tranqui", plan = "Universidad", yaSugirio = true, candidatos = listOf(candidatoEjemplo), diaId = "d",
            ),
            AccionesHoy(),
        )
    }
}
