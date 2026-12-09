package com.vbecerra.armarioia.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Paleta cálida inspirada en lino, oliva y arcilla.
val Oliva = Color(0xFF5C6B4F)
val Terracota = Color(0xFF95583F)
val Ocre = Color(0xFFA7834F)

/** Fondo de la foto de catálogo (Fase 4). */
val FondoCatalogo = Color(0xFFF3F0E7)

/** Degradado suave para elementos ilustrativos secundarios. */
val Degradado = Brush.linearGradient(0f to Oliva, 1f to Color(0xFF718064))

data class OpcionPaleta(val id: String, val nombre: String, val muestra: Color)

val PALETAS_FONDO = listOf(
    OpcionPaleta("lino", "Lino", Oliva),
    OpcionPaleta("rosa", "Rosa cálido", Color(0xFF95586A)),
    OpcionPaleta("cielo", "Cielo", Color(0xFF426C86)),
    OpcionPaleta("lavanda", "Lavanda", Color(0xFF6B5D8C)),
)

// Claro
val FondoClaro = Color(0xFFF6F4ED)
val Fondo2Claro = Color(0xFFECEADF)
val TarjetaClaro = Color(0xFFFFFEFA)
val TextoClaro = Color(0xFF292D26)
val SuaveClaro = Color(0xFF6E7167)
val BordeClaro = Color(0xFFDCDDCF)
val OkClaro = Color(0xFF497455)
val ErrorClaro = Color(0xFFB3443D)

// Oscuro
val FondoOscuro = Color(0xFF191B17)
val Fondo2Oscuro = Color(0xFF262920)
val TarjetaOscuro = Color(0xFF22251F)
val TextoOscuro = Color(0xFFF1F0E8)
val SuaveOscuro = Color(0xFFB1B4A7)
val BordeOscuro = Color(0xFF3B4036)
val OkOscuro = Color(0xFF9AC29A)
val ErrorOscuro = Color(0xFFFFB4A9)
