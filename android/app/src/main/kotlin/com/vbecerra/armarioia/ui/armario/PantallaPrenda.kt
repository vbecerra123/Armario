package com.vbecerra.armarioia.ui.armario

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import com.vbecerra.armarioia.ui.componentes.Mensaje
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.ui.text.input.KeyboardType
import com.vbecerra.armarioia.datos.ReglasCompra
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.vbecerra.armarioia.R
import com.vbecerra.armarioia.datos.Catalogos
import com.vbecerra.armarioia.datos.Categoria
import com.vbecerra.armarioia.datos.Ocasion
import com.vbecerra.armarioia.ui.componentes.MarcaElegido
import com.vbecerra.armarioia.ui.componentes.BotonDegradado
import com.vbecerra.armarioia.ui.componentes.FotoPrenda
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme
import com.vbecerra.armarioia.ui.theme.Degradado
import java.io.File


/** Acciones del formulario (para poder mostrarlo en Previews sin ViewModel). */
class AccionesPrenda(
    val nombre: (String) -> Unit = {},
    val categoria: (Int) -> Unit = {},
    val crearCategoria: (String, String) -> Unit = { _, _ -> },
    val alternarColor: (String) -> Unit = {},
    val otroColor: (String) -> Unit = {},
    val agregarOtroColor: () -> Unit = {},
    val estampado: (String) -> Unit = {},
    val material: (String) -> Unit = {},
    val formalidad: (Int) -> Unit = {},
    val calidez: (Int) -> Unit = {},
    val aptaLluvia: (Boolean) -> Unit = {},
    val favorita: (Boolean) -> Unit = {},
    val alternarOcasion: (Int) -> Unit = {},
    val estado: (String) -> Unit = {},
    val notas: (String) -> Unit = {},
    val precio: (String) -> Unit = {},
    val fechaCompra: (String?) -> Unit = {},
    val tomarFoto: () -> Unit = {},
    val elegirFoto: () -> Unit = {},
    val mejorar: () -> Unit = {},
    val planchar: () -> Unit = {},
    val rellenar: () -> Unit = {},
    val colorIA: () -> Unit = {},
    val usarColoresIA: () -> Unit = {},
    val usarVersion: (Boolean) -> Unit = {},
    val autoMejorar: (Boolean) -> Unit = {},
    val guardar: () -> Unit = {},
    val eliminar: () -> Unit = {},
    val cerrar: () -> Unit = {},
)

@Composable
fun PantallaPrenda(prendaId: String?, onCerrar: () -> Unit) {
    val vm: PrendaViewModel = viewModel(key = "prenda-${prendaId ?: "nueva"}", factory = PrendaViewModel.fabrica(prendaId))
    val estado by vm.estado.collectAsStateWithLifecycle()
    val contexto = LocalContext.current

    LaunchedEffect(estado.cerrar) { if (estado.cerrar) onCerrar() }

    // Galería: Photo Picker del sistema (no pide permisos).
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::usarFoto) }
    // Cámara: la foto queda en un archivo propio (caché) que se comparte por FileProvider.
    var uriCamara by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = uriCamara
        if (ok && uri != null) vm.usarFoto(uri)
    }

    FormularioPrenda(
        estado = estado,
        acciones = AccionesPrenda(
            nombre = vm::nombre, categoria = vm::categoria, crearCategoria = vm::crearCategoria,
            alternarColor = vm::alternarColor, otroColor = vm::otroColor,
            agregarOtroColor = vm::agregarOtroColor, estampado = vm::estampado, material = vm::material,
            formalidad = vm::formalidad, calidez = vm::calidez, aptaLluvia = vm::aptaLluvia, favorita = vm::favorita,
            alternarOcasion = vm::alternarOcasion, estado = vm::estadoPrenda, notas = vm::notas,
            precio = vm::precio, fechaCompra = vm::fechaCompra,
            tomarFoto = {
                val uri = nuevoArchivoCamara(contexto)
                uriCamara = uri
                camara.launch(uri)
            },
            elegirFoto = { galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            mejorar = vm::mejorarFoto, planchar = vm::plancharConIA, rellenar = vm::rellenarConIA,
            colorIA = vm::colorConIA, usarColoresIA = vm::usarColoresIA,
            usarVersion = vm::usarVersion, autoMejorar = vm::cambiarAutoMejorar,
            guardar = vm::guardar, eliminar = vm::eliminar, cerrar = onCerrar,
        ),
    )
}

private fun nuevoArchivoCamara(contexto: Context): Uri {
    val carpeta = File(contexto.cacheDir, "fotos").apply { mkdirs() }
    val archivo = File.createTempFile("camara-", ".jpg", carpeta)
    return FileProvider.getUriForFile(contexto, "${contexto.packageName}.fotos", archivo)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FormularioPrenda(estado: EstadoPrenda, acciones: AccionesPrenda) {
    var confirmarEliminar by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(estado.titulo) },
                navigationIcon = {
                    IconButton(onClick = acciones.cerrar) {
                        Icon(painterResource(R.drawable.ic_atras), contentDescription = "Cerrar")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { relleno ->
        if (estado.cargando) {
            Box(Modifier.fillMaxSize().padding(relleno), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(relleno)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CampoFoto(estado, acciones)

            OutlinedTextField(
                value = estado.nombre, onValueChange = acciones.nombre,
                label = { Text("Nombre") }, placeholder = { Text("Ej. Jean azul clásico…") },
                singleLine = true, shape = MaterialTheme.shapes.small, colors = bordeSuave(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )

            SelectorCategoria(
                estado.categorias, estado.categoriaId, estado.creandoCategoria, estado.aviso,
                acciones.categoria, acciones.crearCategoria,
            )

            Seccion("Colores", "(el primero que marques es el principal)") {
                val extras = estado.colores.filter { Catalogos.muestra(it) == null }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (Catalogos.COLORES.map { it.first } + extras).forEach { color ->
                        val indice = estado.colores.indexOf(color)
                        ChipColor(color, Catalogos.muestra(color), indice >= 0, principal = indice == 0) { acciones.alternarColor(color) }
                    }
                }
                OutlinedTextField(
                    value = estado.otroColor, onValueChange = acciones.otroColor,
                    placeholder = { Text("Otro color (escríbelo y pulsa Enter)…") },
                    singleLine = true, shape = MaterialTheme.shapes.small, colors = bordeSuave(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { acciones.agregarOtroColor() }),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                ColoresDeLaIA(estado, acciones.usarColoresIA)
            }

            Desplegable("Estampado", estado.estampado, Catalogos.ESTAMPADOS.map { it to it }, acciones.estampado)

            OutlinedTextField(
                value = estado.material, onValueChange = acciones.material,
                label = { Text("Material") }, placeholder = { Text("Opcional… (algodón, lana, cuero)") },
                singleLine = true, shape = MaterialTheme.shapes.small, colors = bordeSuave(),
                modifier = Modifier.fillMaxWidth(),
            )

            Deslizador("Formalidad", estado.formalidad, Catalogos.FORMALIDAD, acciones.formalidad)
            Deslizador("Abriga", estado.calidez, Catalogos.CALIDEZ, acciones.calidez)

            Casilla("Sirve para lluvia", estado.aptaLluvia, acciones.aptaLluvia)
            Casilla("Favorita", estado.favorita, acciones.favorita)

            Seccion("¿Para qué ocasiones?") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    estado.ocasiones.forEach { o ->
                        FilterChip(
                            selected = o.id in estado.ocasionIds,
                            onClick = { acciones.alternarOcasion(o.id) },
                            label = { Text(o.nombre) },
                            shape = MaterialTheme.shapes.extraLarge,
                            colors = coloresChip(),
                        )
                    }
                }
            }

            if (!estado.esNueva) Desplegable("Estado", estado.estado, Catalogos.ESTADOS, acciones.estado)

            OutlinedTextField(
                value = estado.notas, onValueChange = acciones.notas,
                label = { Text("Notas") }, placeholder = { Text("Opcional…") },
                shape = MaterialTheme.shapes.small, colors = bordeSuave(),
                modifier = Modifier.fillMaxWidth(),
            )

            SeccionCompra(estado, acciones)

            estado.aviso?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = acciones.cerrar, enabled = !estado.ocupado,
                    shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) { Text("Cancelar") }
                BotonDegradado(
                    texto = if (estado.guardando) "Guardando…" else "Guardar",
                    cargando = estado.guardando,
                    habilitado = !estado.ocupado && !estado.trabajandoFoto,
                    onClick = acciones.guardar,
                    modifier = Modifier.weight(1f),
                )
            }
            if (!estado.esNueva) {
                TextButton(
                    onClick = { confirmarEliminar = true }, enabled = !estado.ocupado,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) { Text(if (estado.eliminando) "Eliminando…" else "Eliminar prenda", color = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.heightIn(min = 24.dp))
        }
    }

    if (confirmarEliminar) {
        AlertDialog(
            onDismissRequest = { confirmarEliminar = false },
            title = { Text("¿Eliminar \"${estado.nombre}\"?") },
            text = { Text("Esto no se puede deshacer.\n\nSi solo ya no la usas, mejor cambia su estado a \"Archivada\".") },
            confirmButton = {
                TextButton(onClick = { confirmarEliminar = false; acciones.eliminar() }) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmarEliminar = false }) { Text("Cancelar") } },
        )
    }
}

/**
 * `.foto-campo` de la web: la foto (nueva o guardada) o Antes/Después para elegir cuál guardar,
 * los botones de IA y los de cámara y galería.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CampoFoto(estado: EstadoPrenda, acciones: AccionesPrenda) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (estado.comparar) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OpcionFoto("Antes · usar original", estado.fotoOriginal!!, !estado.usarMejorada, Modifier.weight(1f)) {
                    acciones.usarVersion(false)
                }
                OpcionFoto("Después · usar mejorada", estado.fotoMejorada!!, estado.usarMejorada, Modifier.weight(1f)) {
                    acciones.usarVersion(true)
                }
            }
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .aspectRatio(3f / 4f, matchHeightConstraintsFirst = true)
                    .align(Alignment.CenterHorizontally)
                    .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) {
                val original = estado.fotoOriginal
                when {
                    original != null -> AsyncImage(
                        model = original.jpeg, contentDescription = "Foto nueva",
                        contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                    )
                    estado.fotoPath != null -> FotoPrenda(
                        estado.fotoPath, estado.fotoUrl, "Foto guardada", null, "",
                        Modifier.fillMaxSize(), ContentScale.Fit,
                    )
                    else -> Text("Sin foto", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (estado.trabajandoFoto) CircularProgressIndicator()
            }
        }

        val textoFoto = if (estado.preparandoFoto) "Preparando la foto…" else estado.estadoFoto
        textoFoto?.let { Ayuda(it) }

        if (estado.hayFoto) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val libre = !estado.ocupado && !estado.trabajandoFoto
                OutlinedButton(onClick = acciones.mejorar, enabled = libre, shape = MaterialTheme.shapes.small) { Text("Mejorar con IA") }
                OutlinedButton(onClick = acciones.planchar, enabled = libre, shape = MaterialTheme.shapes.small) { Text("👔 Planchar con IA") }
                OutlinedButton(
                    onClick = acciones.rellenar, enabled = !estado.ocupado && !estado.analizando && !estado.preparandoFoto,
                    shape = MaterialTheme.shapes.small,
                ) { Text("🪄 Llenar datos con IA") }
                OutlinedButton(
                    onClick = acciones.colorIA, enabled = !estado.ocupado && !estado.analizando && !estado.preparandoFoto,
                    shape = MaterialTheme.shapes.small,
                ) { Text("🎨 Que la IA me diga el color") }
            }
        }
        estado.estadoIA?.let { texto ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (estado.analizando) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Ayuda(texto, color = if (estado.iaOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = acciones.tomarFoto, enabled = !estado.ocupado, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) {
                Text("Tomar foto")
            }
            OutlinedButton(onClick = acciones.elegirFoto, enabled = !estado.ocupado, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) {
                Text("Elegir de la galería")
            }
        }
        if (estado.hayFoto) {
            Ayuda("La mejora automática solo quita el fondo en este teléfono. Los botones de IA envían la foto al proveedor configurado.")
        }
        Casilla("Quitar fondo automáticamente en este teléfono", estado.autoMejorar, acciones.autoMejorar)
    }
}

/** `.opcion-foto` de la web: miniatura 3:4 que se marca con el borde de la marca. */
@Composable
private fun OpcionFoto(texto: String, foto: FotoNueva, elegida: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .border(
                if (elegida) 2.5.dp else 1.dp,
                if (elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                MaterialTheme.shapes.small,
            )
            .clickable(role = Role.RadioButton, onClickLabel = texto, onClick = onClick)
            .semantics { selected = elegida }
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AsyncImage(
            model = foto.jpeg, contentDescription = texto, contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .background(MaterialTheme.colorScheme.background, MaterialTheme.shapes.extraSmall),
        )
        Text(
            texto, style = MaterialTheme.typography.labelMedium,
            fontWeight = if (elegida) FontWeight.Bold else FontWeight.Normal,
            color = if (elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Ayuda(texto: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        texto, style = MaterialTheme.typography.bodySmall, color = color,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SelectorCategoria(
    categorias: List<Categoria>,
    elegida: Int?,
    creando: Boolean,
    aviso: String?,
    onElegir: (Int) -> Unit,
    onCrear: (String, String) -> Unit,
) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    var dialogoCrear by rememberSaveable { mutableStateOf(false) }
    var nombreNuevo by rememberSaveable { mutableStateOf("") }
    var grupoNuevo by rememberSaveable { mutableStateOf("") }
    var categoriaAnterior by rememberSaveable { mutableStateOf<Int?>(null) }
    fun cerrarDialogo() {
        if (creando) return
        dialogoCrear = false
        nombreNuevo = ""
        grupoNuevo = ""
    }
    LaunchedEffect(elegida, creando) {
        if (dialogoCrear && !creando && elegida != null && elegida != categoriaAnterior) {
            cerrarDialogo()
        }
    }
    val texto = categorias.firstOrNull { it.id == elegida }?.nombre ?: "Elige…"
    ExposedDropdownMenuBox(expanded = abierto, onExpandedChange = { abierto = it }) {
        OutlinedTextField(
            value = texto, onValueChange = {}, readOnly = true,
            label = { Text("Tipo de prenda") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = abierto) },
            shape = MaterialTheme.shapes.small, colors = bordeSuave(),
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            // Agrupadas como los <optgroup> de la web
            Catalogos.GRUPOS.drop(1).forEachIndexed { i, (grupo, nombreGrupo) ->
                val delGrupo = categorias.filter { it.grupo == grupo }
                if (delGrupo.isEmpty()) return@forEachIndexed
                if (i > 0) HorizontalDivider()
                Text(
                    nombreGrupo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                delGrupo.forEach { c ->
                    DropdownMenuItem(text = { Text(c.nombre) }, onClick = { onElegir(c.id); abierto = false })
                }
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("+ Crear categoría", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold) },
                onClick = { abierto = false; dialogoCrear = true },
            )
        }
    }
    if (dialogoCrear) {
        val duplicada = nombreNuevo.isNotBlank() && categorias.any {
            it.nombre.trim().equals(nombreNuevo.trim(), ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { cerrarDialogo() },
            title = { Text("Nueva categoría") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = nombreNuevo,
                        onValueChange = { nombreNuevo = it.take(40) },
                        label = { Text("Nombre") },
                        placeholder = { Text("Ej. Cárdigan largo") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done,
                        ),
                        shape = MaterialTheme.shapes.small,
                    )
                    Text("¿En qué grupo aparece?", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Catalogos.GRUPOS.drop(1).forEach { (grupo, etiqueta) ->
                            FilterChip(
                                selected = grupoNuevo == grupo,
                                onClick = { grupoNuevo = grupo },
                                label = { Text(etiqueta) },
                                shape = MaterialTheme.shapes.extraLarge,
                                colors = coloresChip(),
                            )
                        }
                    }
                    Text(
                        "El grupo define cómo se combina la prenda.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (duplicada) {
                        Text("Ya tienes una categoría con ese nombre.", color = MaterialTheme.colorScheme.error)
                    } else if (aviso != null && !creando) {
                        Text(aviso, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        categoriaAnterior = elegida
                        onCrear(nombreNuevo.trim(), grupoNuevo)
                    },
                    enabled = nombreNuevo.isNotBlank() && grupoNuevo.isNotBlank() && !duplicada && !creando,
                ) { Text(if (creando) "Creando…" else "Crear") }
            },
            dismissButton = {
                TextButton(onClick = { cerrarDialogo() }, enabled = !creando) { Text("Cancelar") }
            },
        )
    }
}

/** Fase 12: "Compra" plegable (precio y fecha), con el costo por uso si ya tiene precio. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeccionCompra(estado: EstadoPrenda, acciones: AccionesPrenda) {
    var abierta by rememberSaveable { mutableStateOf(estado.precio.isNotEmpty() || estado.fechaCompra != null) }
    var verCalendario by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { abierta = !abierta }) {
            Text(if (abierta) "Compra (opcional) ▴" else "Compra (opcional) ▾")
        }
        if (abierta) {
            OutlinedTextField(
                value = estado.precio, onValueChange = acciones.precio,
                label = { Text("Precio") }, placeholder = { Text("Ej. 120000") },
                prefix = { Text("$ ") }, singleLine = true, shape = MaterialTheme.shapes.small, colors = bordeSuave(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                supportingText = {
                    val valor = ReglasCompra.leerPrecio(estado.precio)
                    Text(ReglasCompra.textoCostoPorUso(valor, estado.vecesUsada) ?: "Sirve para calcular cuánto te cuesta cada uso.")
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { verCalendario = true }, shape = MaterialTheme.shapes.small) {
                    Text(estado.fechaCompra?.let { "Comprada el ${ReglasCompra.fechaCorta(it)}" } ?: "Fecha de compra")
                }
                if (estado.fechaCompra != null) TextButton(onClick = { acciones.fechaCompra(null) }) { Text("Quitar") }
            }
        }
    }
    if (verCalendario) {
        val inicial = estado.fechaCompra?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
            ?.atStartOfDay(java.time.ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        val estadoFecha = rememberDatePickerState(initialSelectedDateMillis = inicial)
        DatePickerDialog(
            onDismissRequest = { verCalendario = false },
            confirmButton = {
                TextButton(onClick = {
                    estadoFecha.selectedDateMillis?.let {
                        acciones.fechaCompra(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString())
                    }
                    verCalendario = false
                }) { Text("Listo") }
            },
            dismissButton = { TextButton(onClick = { verCalendario = false }) { Text("Cancelar") } },
        ) { DatePicker(estadoFecha) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Desplegable(etiqueta: String, valor: String, opciones: List<Pair<String, String>>, onElegir: (String) -> Unit) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = abierto, onExpandedChange = { abierto = it }) {
        OutlinedTextField(
            value = opciones.firstOrNull { it.first == valor }?.second ?: valor, onValueChange = {}, readOnly = true,
            label = { Text(etiqueta) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = abierto) },
            shape = MaterialTheme.shapes.small, colors = bordeSuave(),
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            opciones.forEach { (v, texto) -> DropdownMenuItem(text = { Text(texto) }, onClick = { onElegir(v); abierto = false }) }
        }
    }
}

@Composable
private fun Deslizador(etiqueta: String, valor: Int, textos: List<String>, onCambio: (Int) -> Unit) {
    Column {
        Text(
            buildString { append("$etiqueta: ") }, style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(textos.getOrElse(valor) { "" }, fontWeight = FontWeight.Bold)
        Slider(
            value = valor.toFloat(), onValueChange = { onCambio(Math.round(it)) },
            valueRange = 1f..5f, steps = 3,
        )
    }
}

@Composable
private fun Casilla(texto: String, marcada: Boolean, onCambio: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = marcada, onCheckedChange = onCambio)
        Text(texto)
    }
}

@Composable
private fun Seccion(titulo: String, ayuda: String? = null, contenido: @Composable () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(titulo, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ayuda?.let {
                Text(" $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.heightIn(min = 8.dp))
        contenido()
    }
}

/** Los colores que ve la IA, escritos, y un aviso si no coinciden con el principal marcado. */
@Composable
private fun ColoresDeLaIA(estado: EstadoPrenda, usar: () -> Unit) {
    if (estado.coloresIA.isEmpty()) return
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "🎨 La IA ve: ${ReglasIA.textoColores(estado.coloresIA)}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        ReglasIA.avisoColor(estado.colores, estado.coloresIA)?.let { Mensaje(it, ok = false) }
        if (estado.colores != estado.coloresIA) {
            TextButton(onClick = usar, contentPadding = PaddingValues(0.dp)) { Text("Marcar estos colores") }
        }
    }
}

/** `.chip.color` de la web: muestra redonda y nombre; el primero marcado dice "principal". */
@Composable
private fun ChipColor(nombre: String, muestra: Color?, marcado: Boolean, principal: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = marcado,
        onClick = onClick,
        label = { Text(if (principal) "$nombre · principal" else nombre) },
        // ✓ además del color de fondo: el estado marcado no depende solo del color
        leadingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (marcado) MarcaElegido()
                muestra?.let {
                    Box(
                        Modifier.size(16.dp).background(it, CircleShape)
                            .border(1.dp, Color.Black.copy(alpha = 0.2f), CircleShape),
                    )
                }
            }
        },
        shape = MaterialTheme.shapes.extraLarge,
        colors = coloresChip(),
    )
}

@Composable
private fun coloresChip() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primary,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
)

@Composable
private fun bordeSuave() = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant)

private val categoriasEjemplo = listOf(Categoria(9, "jean", "inferior"), Categoria(2, "camisa", "superior"))
private val ocasionesEjemplo = listOf(Ocasion(1, "diario"), Ocasion(2, "oficina"), Ocasion(3, "universidad"), Ocasion(4, "cita"))

@Preview(name = "Agregar prenda", showSystemUi = true)
@Composable
private fun FormularioPreview() {
    ArmarioIATheme {
        FormularioPrenda(
            EstadoPrenda(
                cargando = false, categorias = categoriasEjemplo, ocasiones = ocasionesEjemplo,
                nombre = "Jean azul clásico", categoriaId = 9, colores = listOf("azul", "negro"), ocasionIds = setOf(1, 3),
            ),
            AccionesPrenda(),
        )
    }
}
