package com.vbecerra.armarioia.ui.armario

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.Catalogos
import com.vbecerra.armarioia.datos.Categoria
import com.vbecerra.armarioia.datos.DatosPrenda
import com.vbecerra.armarioia.datos.MejoradorFotos
import com.vbecerra.armarioia.datos.Ocasion
import com.vbecerra.armarioia.datos.PreferenciasFoto
import com.vbecerra.armarioia.datos.ProcesadorFotos
import com.vbecerra.armarioia.datos.ReglasArmario
import com.vbecerra.armarioia.datos.ReglasCompra
import com.vbecerra.armarioia.datos.RepositorioArmario
import com.vbecerra.armarioia.datos.ResultadoMejora
import com.vbecerra.armarioia.datos.ServicioIA
import com.vbecerra.armarioia.datos.SugerenciaIA
import com.vbecerra.armarioia.datos.traducir
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Foto en memoria (JPEG). `version` cambia con cada foto, para refrescar la vista. */
class FotoNueva(val jpeg: ByteArray, val version: Long = System.nanoTime())

/** Operaciones de fotos que necesita el formulario (interfaz para probarlo sin Android). */
interface FotosPrenda {
    /** Foto de la cámara o la galería → JPEG de máx. 1280 px. */
    suspend fun desdeUri(uri: Uri): ByteArray
    /** JPEG → JPEG más pequeño (768 px para la IA, 1024 y 500 px para planchar). */
    suspend fun reducir(jpeg: ByteArray, lado: Int): ByteArray
    /** Quita el fondo en el teléfono y centra la prenda sin ajustar sus colores. */
    suspend fun mejorar(jpeg: ByteArray): ResultadoMejora
}

data class EstadoPrenda(
    val cargando: Boolean = true,
    val esNueva: Boolean = true,
    val categorias: List<Categoria> = emptyList(),
    val creandoCategoria: Boolean = false,
    val ocasiones: List<Ocasion> = emptyList(),
    // campos del formulario (mismos que docs/armario.html, más material)
    val nombre: String = "",
    val categoriaId: Int? = null,
    val colores: List<String> = emptyList(),
    val otroColor: String = "",
    val estampado: String = "liso",
    val material: String = "",
    val formalidad: Int = 2,
    val calidez: Int = 3,
    val aptaLluvia: Boolean = false,
    val favorita: Boolean = false,
    val ocasionIds: Set<Int> = emptySet(),
    val estado: String = "disponible",
    val notas: String = "",
    // Fase 12: compra (opcional)
    val precio: String = "",
    val fechaCompra: String? = null,
    val vecesUsada: Int = 0,
    // foto guardada
    val fotoPath: String? = null,
    val fotoUrl: String? = null,
    // foto en edición: la original (elegida, o la guardada si se mejora) y la mejorada/planchada
    val fotoOriginal: FotoNueva? = null,
    val origenGuardado: Boolean = false,
    val fotoMejorada: FotoNueva? = null,
    val usarMejorada: Boolean = true,
    val autoMejorar: Boolean = true,
    val preparandoFoto: Boolean = false,
    val mejorando: Boolean = false,
    val planchando: Boolean = false,
    val estadoFoto: String? = null,
    // "Llenar datos con IA"
    val analizando: Boolean = false,
    val estadoIA: String? = null,
    val iaOk: Boolean = false,
    // "¿De qué color es?": los colores que ve la IA, escritos (para comparar con los marcados)
    val coloresIA: List<String> = emptyList(),
    // envío
    val guardando: Boolean = false,
    val eliminando: Boolean = false,
    val aviso: String? = null,
    val cerrar: Boolean = false,
) {
    val titulo get() = if (esNueva) "Agregar prenda" else "Editar prenda"
    val ocupado get() = guardando || eliminando
    val trabajandoFoto get() = preparandoFoto || mejorando || planchando
    /** Hay Antes/Después para elegir. */
    val comparar get() = fotoOriginal != null && fotoMejorada != null
    val hayFoto get() = fotoOriginal != null || fotoPath != null

    /** Lo que se sube al guardar (null = no cambiar la foto), igual que elegirVersion() en docs/armario.js. */
    val fotoParaGuardar: ByteArray?
        get() = when {
            usarMejorada && fotoMejorada != null -> fotoMejorada.jpeg
            origenGuardado -> null // "original" es la que ya estaba guardada
            else -> fotoOriginal?.jpeg
        }
}

/** Lógica pura del formulario con IA (probada con pruebas unitarias). */
object ReglasIA {
    /** La IA rellena datos, pero conserva el nombre y la categoría que la persona ya corrigió. */
    fun aplicar(e: EstadoPrenda, s: SugerenciaIA): EstadoPrenda = e.copy(
        nombre = e.nombre.ifBlank { s.nombreSugerido },
        categoriaId = e.categoriaId ?: if (e.categorias.isEmpty() || e.categorias.any { it.id == s.categoriaId }) s.categoriaId else null,
        colores = s.colores.map { it.lowercase(Locale.ROOT) }.distinct().ifEmpty { e.colores },
        estampado = if (s.estampado in Catalogos.ESTAMPADOS) s.estampado else e.estampado,
        formalidad = s.formalidad.coerceIn(1, 5),
        calidez = s.calidez.coerceIn(1, 5),
        aptaLluvia = s.aptaLluvia,
        ocasionIds = s.ocasiones.map { it.id }.toSet(),
    )

    /** "verde oliva", "verde oliva y café", "negro, gris y blanco". */
    fun textoColores(colores: List<String>): String = when (colores.size) {
        0 -> ""
        1 -> colores[0]
        else -> colores.dropLast(1).joinToString(", ") + " y " + colores.last()
    }

    fun normalizarColores(colores: List<String>): List<String> =
        colores.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.distinct()

    /**
     * Aviso si el color principal marcado no está entre los que ve la IA (útil con daltonismo).
     * null si no hay nada que comparar o si coincide.
     */
    fun avisoColor(marcados: List<String>, ia: List<String>): String? {
        val principal = marcados.firstOrNull()?.trim()?.lowercase(Locale.ROOT) ?: return null
        val vistos = normalizarColores(ia)
        if (vistos.isEmpty() || principal in vistos) return null
        return "Marcaste $principal como color principal, pero la IA ve ${textoColores(vistos)}. Revísalo antes de guardar."
    }

    fun textoListo(s: SugerenciaIA): String =
        "Datos sugeridos${if (s.confianza < 0.6) " con baja confianza" else ""}: " +
            "${s.categoria} · ${s.colores.joinToString(", ")} · ${s.estampado}. Revísalos abajo antes de guardar."
}

class PrendaViewModel(
    private val repo: RepositorioArmario,
    private val prendaId: String?,
    private val fotos: FotosPrenda,
    private val ia: ServicioIA,
    private val preferencias: PreferenciasFoto,
) : ViewModel() {

    private val _estado = MutableStateFlow(EstadoPrenda(esNueva = prendaId == null))
    val estado: StateFlow<EstadoPrenda> = _estado.asStateFlow()

    private var trabajoFoto: Job? = null
    private var trabajoMejora: Job? = null
    private var trabajoPlancha: Job? = null
    private var trabajoIA: Job? = null

    init {
        viewModelScope.launch { preferencias.autoMejorar.collect { v -> _estado.update { it.copy(autoMejorar = v) } } }
        viewModelScope.launch {
            try {
                val categorias = repo.categorias()
                val ocasiones = repo.ocasiones()
                val p = prendaId?.let { repo.prenda(it) }
                _estado.update { e ->
                    if (p == null) {
                        e.copy(cargando = false, categorias = categorias, ocasiones = ocasiones,
                            aviso = if (prendaId != null) "No encontré esa prenda. Vuelve a la lista." else null)
                    } else {
                        val porNombre = ocasiones.associateBy({ it.nombre }, { it.id })
                        e.copy(
                            cargando = false, categorias = categorias, ocasiones = ocasiones,
                            nombre = p.nombre, categoriaId = p.categoriaId, colores = p.colores, estampado = p.estampado,
                            material = p.material.orEmpty(), formalidad = p.formalidad, calidez = p.calidez,
                            aptaLluvia = p.aptaLluvia, favorita = p.favorita,
                            ocasionIds = p.ocasiones.mapNotNull { porNombre[it] }.toSet(),
                            estado = p.estado, notas = p.notas.orEmpty(),
                            precio = p.precio?.toString().orEmpty(), fechaCompra = p.fechaCompra, vecesUsada = p.vecesUsada,
                            fotoPath = p.fotoPath, fotoUrl = p.fotoPath?.let { repo.armario.value.urls[it] },
                        )
                    }
                }
                // "La compré: agregarla" desde ¿Me lo compro?: foto y datos ya listos, sin volver a llamar a la IA.
                if (prendaId == null) repo.tomarBorrador()?.let { b ->
                    _estado.update {
                        ReglasIA.aplicar(it.copy(fotoOriginal = FotoNueva(b.jpeg), usarMejorada = false), b.sugerencia)
                            .copy(estadoIA = ReglasIA.textoListo(b.sugerencia), iaOk = true,
                                coloresIA = ReglasIA.normalizarColores(b.sugerencia.colores))
                    }
                    if (_estado.value.autoMejorar) mejorarFotoLocal()
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update { it.copy(cargando = false, aviso = "No se pudo cargar el catálogo: ${traducir(e)}") }
            }
        }
    }

    private fun cambiar(f: (EstadoPrenda) -> EstadoPrenda) = _estado.update { f(it).copy(aviso = null) }

    fun nombre(v: String) = cambiar { it.copy(nombre = v.take(120)) }
    fun categoria(id: Int) = cambiar { it.copy(categoriaId = id) }
    fun crearCategoria(nombre: String, grupo: String) {
        if (_estado.value.creandoCategoria) return
        _estado.update { it.copy(creandoCategoria = true, aviso = null) }
        viewModelScope.launch {
            try {
                val categoria = repo.crearCategoria(nombre, grupo)
                _estado.update { e ->
                    e.copy(
                        categorias = e.categorias.filterNot { it.id == categoria.id } + categoria,
                        categoriaId = categoria.id,
                        creandoCategoria = false,
                    )
                }
            } catch (c: CancellationException) {
                _estado.update { it.copy(creandoCategoria = false) }
                throw c
            } catch (e: Exception) {
                _estado.update {
                    it.copy(creandoCategoria = false, aviso = "No se pudo crear la categoría: ${traducir(e)}")
                }
            }
        }
    }
    fun alternarColor(c: String) = cambiar { it.copy(colores = ReglasArmario.alternarColor(it.colores, c)) }
    fun otroColor(v: String) = cambiar { it.copy(otroColor = v) }
    fun agregarOtroColor() = cambiar { it.copy(colores = ReglasArmario.agregarOtroColor(it.colores, it.otroColor), otroColor = "") }
    fun estampado(v: String) = cambiar { it.copy(estampado = v) }
    fun material(v: String) = cambiar { it.copy(material = v.take(60)) }
    fun formalidad(v: Int) = cambiar { it.copy(formalidad = v.coerceIn(1, 5)) }
    fun calidez(v: Int) = cambiar { it.copy(calidez = v.coerceIn(1, 5)) }
    fun aptaLluvia(v: Boolean) = cambiar { it.copy(aptaLluvia = v) }
    fun favorita(v: Boolean) = cambiar { it.copy(favorita = v) }
    fun alternarOcasion(id: Int) = cambiar { it.copy(ocasionIds = if (id in it.ocasionIds) it.ocasionIds - id else it.ocasionIds + id) }
    fun estadoPrenda(v: String) = cambiar { it.copy(estado = v) }
    fun notas(v: String) = cambiar { it.copy(notas = v.take(300)) }
    fun precio(v: String) = cambiar { it.copy(precio = ReglasCompra.limpiarPrecio(v)) }
    fun fechaCompra(v: String?) = cambiar { it.copy(fechaCompra = v) }

    fun cambiarAutoMejorar(v: Boolean) {
        _estado.update { it.copy(autoMejorar = v) }
        viewModelScope.launch { preferencias.cambiarAutoMejorar(v) }
    }

    /** Antes/Después: qué versión se guarda. */
    fun usarVersion(mejorada: Boolean) = _estado.update { it.copy(usarMejorada = mejorada) }

    // ------------------------------------------------------------------ foto
    /** Foto nueva (cámara o galería): se prepara, y si la prenda es nueva se piden los datos a la IA; luego se mejora si está activado. */
    fun usarFoto(uri: Uri) {
        listOf(trabajoFoto, trabajoMejora, trabajoPlancha, trabajoIA).forEach { it?.cancel() }
        _estado.update {
            it.copy(fotoOriginal = null, fotoMejorada = null, origenGuardado = false, usarMejorada = true,
                preparandoFoto = true, mejorando = false, planchando = false, analizando = false,
                estadoFoto = null, estadoIA = null, iaOk = false, coloresIA = emptyList(), aviso = null)
        }
        trabajoFoto = viewModelScope.launch {
            val jpeg = try {
                fotos.desdeUri(uri)
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update {
                    it.copy(preparandoFoto = false,
                        aviso = "No pude leer esa imagen. Usa una foto JPG o PNG, o tómala con \"Tomar foto\".")
                }
                return@launch
            }
            _estado.update { it.copy(fotoOriginal = FotoNueva(jpeg), usarMejorada = false, preparandoFoto = false) }
            if (_estado.value.esNueva) rellenarConIA() // prenda nueva: sugerir los datos de una vez
            if (_estado.value.autoMejorar) mejorarFotoLocal()
        }
    }

    /** Si se va a mejorar, planchar o analizar la foto ya guardada, primero se descarga. */
    private suspend fun asegurarOriginal(): ByteArray? {
        _estado.value.fotoOriginal?.let { return it.jpeg }
        val url = _estado.value.fotoUrl ?: return null
        val bytes = ia.descargar(url)
        _estado.update { it.copy(fotoOriginal = FotoNueva(bytes), origenGuardado = true, usarMejorada = false) }
        return bytes
    }

    /** Mejora generativa manual. La mejora automática sigue siendo local. */
    fun mejorarFoto() = ejecutarMejora(conIA = true)

    private fun mejorarFotoLocal() = ejecutarMejora(conIA = false)

    private fun ejecutarMejora(conIA: Boolean) {
        if (_estado.value.mejorando || _estado.value.planchando) return
        _estado.update {
            it.copy(
                mejorando = true,
                estadoFoto = if (conIA) "Analizando la prenda y completando con cuidado las partes cortadas…" else
                    "Quitando el fondo en este teléfono, sin alterar el color…",
            )
        }
        trabajoMejora = viewModelScope.launch {
            try {
                val original = asegurarOriginal() ?: return@launch _estado.update { it.copy(mejorando = false, estadoFoto = null) }
                val inicio = System.currentTimeMillis()
                val r = if (conIA) {
                    val grande = fotos.reducir(original, 1024)
                    val pequena = fotos.reducir(original, 500)
                    ResultadoMejora(
                        fotos.reducir(ia.mejorar(grande, pequena), ProcesadorFotos.LADO_MAX),
                        null,
                        System.currentTimeMillis() - inicio,
                    )
                } else {
                    fotos.mejorar(original)
                }
                val segundos = String.format(Locale.ROOT, "%.1f", r.ms / 1000.0).replace('.', ',')
                _estado.update {
                    it.copy(fotoMejorada = FotoNueva(r.jpeg), usarMejorada = true, mejorando = false,
                        estadoFoto = r.aviso ?: if (conIA) {
                            "Lista. Revisa la prenda y las partes inferidas antes de elegir cuál guardar."
                        } else {
                            "Listo ($segundos s). Elige cuál guardar."
                        })
                }
            } catch (c: CancellationException) {
                _estado.update { it.copy(mejorando = false) }
                throw c
            } catch (e: Exception) {
                _estado.update { it.copy(mejorando = false, estadoFoto = e.message ?: "No pude mejorar la foto. Puedes guardar la original.") }
            }
        }
    }

    /** "👔 Planchar con IA" (planchar-prenda). Queda como "Después"; la original sigue disponible en "Antes". */
    fun plancharConIA() {
        if (_estado.value.mejorando) return _estado.update { it.copy(aviso = "Espera a que termine de mejorar la foto.") }
        if (_estado.value.planchando) return
        _estado.update { it.copy(planchando = true, estadoFoto = "👔 Analizando la prenda y quitando arrugas con IA…") }
        trabajoPlancha = viewModelScope.launch {
            try {
                val original = asegurarOriginal() ?: return@launch _estado.update { it.copy(planchando = false, estadoFoto = null) }
                val grande = fotos.reducir(original, 1024)
                val pequena = fotos.reducir(original, 500)
                val resultado = fotos.reducir(ia.planchar(grande, pequena), ProcesadorFotos.LADO_MAX)
                _estado.update {
                    it.copy(fotoMejorada = FotoNueva(resultado), usarMejorada = true, planchando = false,
                        estadoFoto = "👔 Lista. Revisa el color, las mangas y los detalles antes de elegir cuál guardar.")
                }
            } catch (c: CancellationException) {
                _estado.update { it.copy(planchando = false) }
                throw c
            } catch (e: Exception) {
                _estado.update { it.copy(planchando = false, estadoFoto = e.message ?: "La IA no pudo planchar la foto. Intenta de nuevo.") }
            }
        }
    }

    /** "🪄 Llenar datos con IA" (analizar-prenda): precarga el formulario. No guarda nada hasta Guardar. */
    fun rellenarConIA() = analizarConIA(soloColor = false)

    /** "Que la IA me diga el color": solo dice los colores que ve, sin cambiar lo que la persona marcó. */
    fun colorConIA() = analizarConIA(soloColor = true)

    /** Marca los colores que vio la IA (el primero queda como principal). */
    fun usarColoresIA() = cambiar { if (it.coloresIA.isEmpty()) it else it.copy(colores = it.coloresIA) }

    private fun analizarConIA(soloColor: Boolean) {
        if (_estado.value.analizando) return
        _estado.update {
            it.copy(analizando = true, iaOk = false,
                estadoIA = if (soloColor) "Mirando de qué color es…" else "Mirando la prenda…")
        }
        trabajoIA = viewModelScope.launch {
            try {
                val fuente = asegurarOriginal() ?: return@launch _estado.update { it.copy(analizando = false, estadoIA = null) }
                val s = ia.analizar(fotos.reducir(fuente, 768))
                val vistos = ReglasIA.normalizarColores(s.colores)
                _estado.update {
                    if (soloColor) it.copy(analizando = false, coloresIA = vistos, iaOk = true, estadoIA = null)
                    else ReglasIA.aplicar(it, s).copy(analizando = false, estadoIA = ReglasIA.textoListo(s), iaOk = true, coloresIA = vistos)
                }
            } catch (c: CancellationException) {
                _estado.update { it.copy(analizando = false) }
                throw c
            } catch (e: Exception) {
                _estado.update {
                    it.copy(analizando = false, iaOk = false,
                        estadoIA = e.message ?: "La IA no pudo analizar la foto. Llena los datos a mano.")
                }
            }
        }
    }

    // ------------------------------------------------------------------ guardar / eliminar
    fun guardar() {
        val e = _estado.value
        if (e.ocupado || e.cargando) return
        if (e.trabajandoFoto) return _estado.update { it.copy(aviso = "Espera a que termine de preparar la foto.") }
        ReglasArmario.validar(e.nombre, e.categoriaId, e.colores)?.let { msg -> return _estado.update { it.copy(aviso = msg) } }
        ReglasCompra.validarFechaCompra(e.fechaCompra, java.time.LocalDate.now(java.time.ZoneId.of("America/Bogota")))
            ?.let { msg -> return _estado.update { it.copy(aviso = msg) } }

        _estado.update { it.copy(guardando = true, aviso = null) }
        viewModelScope.launch {
            try {
                repo.guardar(
                    id = prendaId,
                    datos = DatosPrenda(
                        nombre = e.nombre.trim(), categoriaId = e.categoriaId!!, colores = e.colores,
                        estampado = e.estampado, material = e.material.trim().ifEmpty { null },
                        formalidad = e.formalidad, calidez = e.calidez, aptaLluvia = e.aptaLluvia, favorita = e.favorita,
                        estado = e.estado, notas = e.notas.trim().ifEmpty { null }, ocasionIds = e.ocasionIds,
                        precio = ReglasCompra.leerPrecio(e.precio), fechaCompra = e.fechaCompra,
                    ),
                    fotoJpeg = e.fotoParaGuardar,
                )
                _estado.update { it.copy(guardando = false, cerrar = true) }
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                _estado.update { it.copy(guardando = false, aviso = traducir(err)) }
            }
        }
    }

    fun eliminar() {
        val id = prendaId ?: return
        if (_estado.value.ocupado) return
        _estado.update { it.copy(eliminando = true, aviso = null) }
        viewModelScope.launch {
            try {
                repo.eliminar(id)
                _estado.update { it.copy(eliminando = false, cerrar = true) }
            } catch (c: CancellationException) {
                throw c
            } catch (err: Exception) {
                _estado.update { it.copy(eliminando = false, aviso = traducir(err)) }
            }
        }
    }

    companion object {
        fun fabrica(prendaId: String?) = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ArmarioApp
                val fotos = object : FotosPrenda {
                    override suspend fun desdeUri(uri: Uri): ByteArray = try {
                        ProcesadorFotos.prepararJpeg(app, uri)
                    } finally {
                        // La foto de la cámara es temporal: ya no se necesita.
                        if (uri.authority == "${app.packageName}.fotos") runCatching { app.contentResolver.delete(uri, null, null) }
                    }
                    override suspend fun reducir(jpeg: ByteArray, lado: Int) = ProcesadorFotos.jpegReducido(jpeg, lado)
                    override suspend fun mejorar(jpeg: ByteArray) = MejoradorFotos.mejorar(jpeg)
                }
                PrendaViewModel(app.contenedor.armario, prendaId, fotos, app.contenedor.ia, app.contenedor.preferencias)
            }
        }
    }
}
