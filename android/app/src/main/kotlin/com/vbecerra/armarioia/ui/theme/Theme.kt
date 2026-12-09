package com.vbecerra.armarioia.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val EsquemaClaro = lightColorScheme(
    primary = Oliva,
    onPrimary = Color.White,
    primaryContainer = Fondo2Claro,
    onPrimaryContainer = Oliva,
    secondary = Terracota,
    onSecondary = Color.White,
    tertiary = Ocre,
    onTertiary = Color.White,
    background = FondoClaro,
    onBackground = TextoClaro,
    surface = FondoClaro,
    onSurface = TextoClaro,
    surfaceVariant = Fondo2Claro,
    onSurfaceVariant = SuaveClaro,
    surfaceContainerLowest = TarjetaClaro,
    surfaceContainerLow = TarjetaClaro,
    surfaceContainer = TarjetaClaro,
    surfaceContainerHigh = Fondo2Claro,
    surfaceContainerHighest = Fondo2Claro,
    secondaryContainer = Fondo2Claro,
    onSecondaryContainer = TextoClaro,
    outline = SuaveClaro,
    outlineVariant = BordeClaro,
    error = ErrorClaro,
    onError = Color.White,
)

private val EsquemaOscuro = darkColorScheme(
    primary = Color(0xFFB7C7A5),
    onPrimary = Color(0xFF20251C),
    primaryContainer = Fondo2Oscuro,
    onPrimaryContainer = TextoOscuro,
    secondary = Color(0xFFE0A18A),
    onSecondary = Color(0xFF352018),
    tertiary = Color(0xFFD5B77E),
    onTertiary = Color(0xFF2E2414),
    background = FondoOscuro,
    onBackground = TextoOscuro,
    surface = FondoOscuro,
    onSurface = TextoOscuro,
    surfaceVariant = Fondo2Oscuro,
    onSurfaceVariant = SuaveOscuro,
    surfaceContainerLowest = TarjetaOscuro,
    surfaceContainerLow = TarjetaOscuro,
    surfaceContainer = TarjetaOscuro,
    surfaceContainerHigh = Fondo2Oscuro,
    surfaceContainerHighest = Fondo2Oscuro,
    secondaryContainer = Fondo2Oscuro,
    onSecondaryContainer = TextoOscuro,
    outline = SuaveOscuro,
    outlineVariant = BordeOscuro,
    error = ErrorOscuro,
    onError = Color(0xFF1C1530),
)

/** Radios suaves para campos, tarjetas y diálogos. */
val FormasArmario = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun ArmarioIATheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) EsquemaOscuro else EsquemaClaro,
        typography = Typography,
        shapes = FormasArmario,
        content = content,
    )
}
