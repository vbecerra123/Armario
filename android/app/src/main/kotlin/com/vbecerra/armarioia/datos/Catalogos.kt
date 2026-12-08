package com.vbecerra.armarioia.datos

import androidx.compose.ui.graphics.Color

/**
 * Datos de interfaz copiados de la web. Si cambian allá, cámbialos aquí.
 * (Las reglas de outfits NO se copian: viven en las Edge Functions.)
 */
object Catalogos {

    /** Colores de ropa con su muestra. De `COLORES` en Armario/docs/app.js (mismo orden). */
    val COLORES: List<Pair<String, Color>> = listOf(
        "negro" to Color(0xFF1D1D1D), "blanco" to Color(0xFFFFFFFF), "gris" to Color(0xFF9A9A9A),
        "beige" to Color(0xFFD9C7A7), "crema" to Color(0xFFF2E8D0), "hueso" to Color(0xFFECE4D4),
        "camel" to Color(0xFFB8864F), "café" to Color(0xFF6B4426), "kaki" to Color(0xFFA39A6B),
        "azul marino" to Color(0xFF1F2D52), "azul" to Color(0xFF2F6FD1), "denim" to Color(0xFF4A6A93),
        "celeste" to Color(0xFF9CC8EC), "verde" to Color(0xFF2F8A4B), "verde oliva" to Color(0xFF6B6B2F),
        "rojo" to Color(0xFFC62828), "vinotinto" to Color(0xFF6D1A2A), "rosado" to Color(0xFFF2A7BF),
        "lila" to Color(0xFFC3A6E0), "morado" to Color(0xFF6A3D9A), "amarillo" to Color(0xFFF3D33B),
        "mostaza" to Color(0xFFC9A227), "naranja" to Color(0xFFEF7D22), "terracota" to Color(0xFFC0603D),
        "dorado" to Color(0xFFC9A64B), "plateado" to Color(0xFFC4C7CC),
    )
    private val mapaColores = COLORES.toMap()
    fun muestra(color: String?): Color? = color?.let { mapaColores[it] }

    /** Estampados del formulario. De `<select name="estampado">` en Armario/docs/armario.html. */
    val ESTAMPADOS = listOf("liso", "rayas", "cuadros", "flores", "puntos", "animal print", "gráfico", "otro")

    /** Textos de formalidad 1-5. De `FORMALIDAD` en Armario/docs/armario.js. */
    val FORMALIDAD = listOf("", "Muy casual (casa, deporte)", "Casual", "Smart casual", "Formal (oficina)", "Gala")

    /** Textos de calidez 1-5 ("Abriga"). De `CALIDEZ` en Armario/docs/armario.js. */
    val CALIDEZ = listOf("", "Muy fresca", "Fresca", "Normal", "Abriga", "Muy abrigada")

    /** Filtros por grupo: valor en la base → texto. De `GRUPOS` en Armario/docs/armario.js. */
    val GRUPOS: List<Pair<String, String>> = listOf(
        "todo" to "Todo", "superior" to "Arriba", "inferior" to "Abajo", "completo" to "Vestidos y enterizos",
        "abrigo" to "Abrigos", "calzado" to "Calzado", "accesorio" to "Accesorios", "pijama" to "Pijamas", "deporte" to "Deporte",
    )

    /** Estados de una prenda. De `<select name="estado">` en Armario/docs/armario.html. */
    val ESTADOS: List<Pair<String, String>> = listOf(
        "disponible" to "Disponible", "lavanderia" to "En lavandería",
        "prestada" to "Prestada", "archivada" to "Archivada (ya no la uso)",
    )

    /** Etiqueta corta sobre la foto (pintarGrilla en armario.js). */
    fun etiquetaEstado(estado: String): String? = when (estado) {
        "disponible" -> null
        "lavanderia" -> "Lavandería"
        "prestada" -> "Prestada"
        else -> estado
    }
}
