package com.vbecerra.armarioia.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Colores de la web: Armario/docs/estilos.css (:root y tema oscuro). Acento "aurora".
val Morado = Color(0xFF7C3AED)   // --a1, color de la marca
val Rosa = Color(0xFFEC4899)     // --a2
val Naranja = Color(0xFFF97316)  // --a3

/** Fondo de la foto de catálogo (Fase 4). */
val FondoCatalogo = Color(0xFFF4F1EC)

/** --degradado: linear-gradient(135deg, a1, a2 55%, a3). */
val Degradado = Brush.linearGradient(0f to Morado, 0.55f to Rosa, 1f to Naranja)

// Claro
val FondoClaro = Color(0xFFF6F4FF)        // --fondo
val Fondo2Claro = Color(0xFFEDE9FE)       // --fondo-2
val TarjetaClaro = Color(0xFFFFFFFF)      // --tarjeta-solida
val TextoClaro = Color(0xFF1C1530)        // --texto
val SuaveClaro = Color(0xFF6B6585)        // --suave
val BordeClaro = Color(0x247C3AED)        // --borde rgba(124,58,237,.14)
val OkClaro = Color(0xFF059669)           // --ok
val ErrorClaro = Color(0xFFE11D48)        // --error

// Oscuro
val FondoOscuro = Color(0xFF0D0A1A)
val Fondo2Oscuro = Color(0xFF181232)
val TarjetaOscuro = Color(0xFF1C1634)
val TextoOscuro = Color(0xFFF4F1FF)
val SuaveOscuro = Color(0xFFA8A1C7)
val BordeOscuro = Color(0x24C4B5FD)       // rgba(196,181,253,.14)
val OkOscuro = Color(0xFF34D399)
val ErrorOscuro = Color(0xFFFB7185)
