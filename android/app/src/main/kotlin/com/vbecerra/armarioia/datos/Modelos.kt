package com.vbecerra.armarioia.datos

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Fila de `categorias` (41, catálogo fijo). */
@Serializable
data class Categoria(
    val id: Int,
    val nombre: String,
    val grupo: String,
)

/** Fila de `ocasiones` (12, catálogo fijo). */
@Serializable
data class Ocasion(
    val id: Int,
    val nombre: String,
)

/** Fila de la vista `v_prendas` (prenda + categoría + grupo + nombres de ocasiones). */
@Serializable
data class Prenda(
    val id: String,
    val nombre: String,
    @SerialName("categoria_id") val categoriaId: Int,
    val categoria: String,
    val grupo: String,
    val colores: List<String> = emptyList(),
    val estampado: String = "liso",
    val material: String? = null,
    val formalidad: Int = 2,
    val calidez: Int = 3,
    @SerialName("apta_lluvia") val aptaLluvia: Boolean = false,
    val favorita: Boolean = false,
    val estado: String = "disponible",
    val notas: String? = null,
    @SerialName("foto_path") val fotoPath: String? = null,
    val ocasiones: List<String> = emptyList(),
    @SerialName("veces_usada") val vecesUsada: Int = 0,
    /** Fase 12: precio en pesos (opcional) y fecha de compra (AAAA-MM-DD, opcional). */
    val precio: Long? = null,
    @SerialName("fecha_compra") val fechaCompra: String? = null,
    @SerialName("ultimo_uso") val ultimoUso: String? = null,
    /** Fase 14: desde cuándo está en su estado (p. ej. en lavandería). */
    @SerialName("estado_desde") val estadoDesde: String? = null,
    /** Fase 18: por qué se archivó (donada, vendida, regalada u otro) y cuándo. */
    @SerialName("motivo_archivo") val motivoArchivo: String? = null,
    @SerialName("archivada_en") val archivadaEn: String? = null,
)

/** Columnas que se leen de `v_prendas` (las mismas que usa docs/armario.js, más `material` y las de las Fases 12 a 18). */
val COLUMNAS_PRENDA = listOf(
    "id", "nombre", "categoria_id", "categoria", "grupo", "colores", "estampado", "material", "formalidad", "calidez",
    "apta_lluvia", "favorita", "estado", "notas", "foto_path", "ocasiones", "veces_usada",
    "precio", "fecha_compra", "ultimo_uso", "estado_desde", "motivo_archivo", "archivada_en",
)

/** Lo que se escribe en `prendas` al guardar el formulario. */
data class DatosPrenda(
    val nombre: String,
    val categoriaId: Int,
    val colores: List<String>,
    val estampado: String,
    val material: String?,
    val formalidad: Int,
    val calidez: Int,
    val aptaLluvia: Boolean,
    val favorita: Boolean,
    val estado: String,
    val notas: String?,
    val ocasionIds: Set<Int>,
    val precio: Long? = null,
    val fechaCompra: String? = null,
)
