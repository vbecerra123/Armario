package com.vbecerra.armarioia.ui.armario

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.Categoria
import com.vbecerra.armarioia.datos.DatosPrenda
import com.vbecerra.armarioia.datos.Ocasion
import com.vbecerra.armarioia.datos.ProcesadorFotos
import com.vbecerra.armarioia.datos.ReglasArmario
import com.vbecerra.armarioia.datos.RepositorioArmario
import com.vbecerra.armarioia.datos.traducir
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Foto elegida y ya preparada (JPEG). `version` cambia con cada foto, para refrescar la vista. */
class FotoNueva(val jpeg: ByteArray, val version: Long = System.nanoTime())

data class EstadoPrenda(
    val cargando: Boolean = true,
    val esNueva: Boolean = true,
    val categorias: List<Categoria> = emptyList(),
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
    // foto
    val fotoPath: String? = null,
    val fotoUrl: String? = null,
    val fotoNueva: FotoNueva? = null,
    val preparandoFoto: Boolean = false,
    // envío
    val guardando: Boolean = false,
    val eliminando: Boolean = false,
    val aviso: String? = null,
    val cerrar: Boolean = false,
) {
    val titulo get() = if (esNueva) "Agregar prenda" else "Editar prenda"
    val ocupado get() = guardando || eliminando
}

class PrendaViewModel(
    private val repo: RepositorioArmario,
    private val prendaId: String?,
    private val prepararFoto: suspend (Uri) -> ByteArray,
) : ViewModel() {

    private val _estado = MutableStateFlow(EstadoPrenda(esNueva = prendaId == null))
    val estado: StateFlow<EstadoPrenda> = _estado.asStateFlow()
    private var trabajoFoto: Job? = null

    init {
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
                            fotoPath = p.fotoPath, fotoUrl = p.fotoPath?.let { repo.armario.value.urls[it] },
                        )
                    }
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

    /** Foto de la cámara o la galería: se reduce y se pasa a JPEG fuera del hilo principal. */
    fun usarFoto(uri: Uri) {
        trabajoFoto?.cancel()
        _estado.update { it.copy(preparandoFoto = true, aviso = null) }
        trabajoFoto = viewModelScope.launch {
            try {
                val jpeg = prepararFoto(uri)
                _estado.update { it.copy(fotoNueva = FotoNueva(jpeg), preparandoFoto = false) }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _estado.update {
                    it.copy(preparandoFoto = false,
                        aviso = "No pude leer esa imagen. Usa una foto JPG o PNG, o tómala con \"Tomar foto\".")
                }
            }
        }
    }

    fun guardar() {
        val e = _estado.value
        if (e.ocupado || e.cargando) return
        if (e.preparandoFoto) return _estado.update { it.copy(aviso = "Espera a que termine de preparar la foto.") }
        ReglasArmario.validar(e.nombre, e.categoriaId, e.colores)?.let { msg -> return _estado.update { it.copy(aviso = msg) } }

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
                    ),
                    fotoJpeg = e.fotoNueva?.jpeg,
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
                PrendaViewModel(app.contenedor.armario, prendaId) { uri ->
                    try {
                        ProcesadorFotos.prepararJpeg(app, uri)
                    } finally {
                        // La foto de la cámara es temporal: ya no se necesita.
                        if (uri.authority == "${app.packageName}.fotos") runCatching { app.contentResolver.delete(uri, null, null) }
                    }
                }
            }
        }
    }
}
