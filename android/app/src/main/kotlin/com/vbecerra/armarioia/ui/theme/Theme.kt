package com.vbecerra.armarioia.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val EsquemaClaro = esquema("lino", oscuro = false)
private val EsquemaOscuro = esquema("lino", oscuro = true)

/** Colores de la app para una paleta (Ajustes › Apariencia). También los usa el widget de Hoy. */
internal fun esquema(paleta: String, oscuro: Boolean): ColorScheme {
    val colores = when (paleta) {
        "rosa" -> if (oscuro) {
            darkColorScheme(
                primary = Color(0xFFE6B5C2), onPrimary = Color(0xFF41212A),
                primaryContainer = Color(0xFF4A2C36), onPrimaryContainer = Color(0xFFF5DCE2),
                secondary = Color(0xFFF0ADB2), onSecondary = Color(0xFF3E1F22),
                tertiary = Color(0xFFDBC093), onTertiary = Color(0xFF342815),
                background = Color(0xFF21191D), onBackground = Color(0xFFF3E9EC),
                surface = Color(0xFF292127), onSurface = Color(0xFFF3E9EC),
                surfaceVariant = Color(0xFF35282E), onSurfaceVariant = Color(0xFFBFAFB5),
                surfaceContainerLowest = Color(0xFF292127), surfaceContainerLow = Color(0xFF292127),
                surfaceContainer = Color(0xFF292127), surfaceContainerHigh = Color(0xFF35282E),
                surfaceContainerHighest = Color(0xFF35282E), secondaryContainer = Color(0xFF35282E),
                onSecondaryContainer = Color(0xFFF3E9EC), outline = Color(0xFFBFAFB5),
                outlineVariant = Color(0xFF4A3A41), error = ErrorOscuro, onError = Color(0xFF1C1530),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF8C5264), onPrimary = Color.White,
                primaryContainer = Color(0xFFF4E0E7), onPrimaryContainer = Color(0xFF4A2631),
                secondary = Color(0xFFA35F64), onSecondary = Color.White,
                tertiary = Color(0xFFA27A48), onTertiary = Color.White,
                background = Color(0xFFFFF7F7), onBackground = Color(0xFF302629),
                surface = Color(0xFFFFFEFE), onSurface = Color(0xFF302629),
                surfaceVariant = Color(0xFFF5E9EC), onSurfaceVariant = Color(0xFF75636A),
                surfaceContainerLowest = Color(0xFFFFFEFE), surfaceContainerLow = Color(0xFFFFFEFE),
                surfaceContainer = Color(0xFFFFFEFE), surfaceContainerHigh = Color(0xFFF5E9EC),
                surfaceContainerHighest = Color(0xFFF5E9EC), secondaryContainer = Color(0xFFF5E9EC),
                onSecondaryContainer = Color(0xFF302629), outline = Color(0xFF75636A),
                outlineVariant = Color(0xFFE2D3D8), error = ErrorClaro, onError = Color.White,
            )
        }
        "cielo" -> if (oscuro) {
            darkColorScheme(
                primary = Color(0xFFA9CFE3), onPrimary = Color(0xFF183240),
                primaryContainer = Color(0xFF284454), onPrimaryContainer = Color(0xFFD5EAF4),
                secondary = Color(0xFFA5D3D8), onSecondary = Color(0xFF183134),
                tertiary = Color(0xFFE5C58F), onTertiary = Color(0xFF392A14),
                background = Color(0xFF151E24), onBackground = Color(0xFFE8F0F4),
                surface = Color(0xFF202B33), onSurface = Color(0xFFE8F0F4),
                surfaceVariant = Color(0xFF293943), onSurfaceVariant = Color(0xFFA8BAC3),
                surfaceContainerLowest = Color(0xFF202B33), surfaceContainerLow = Color(0xFF202B33),
                surfaceContainer = Color(0xFF202B33), surfaceContainerHigh = Color(0xFF293943),
                surfaceContainerHighest = Color(0xFF293943), secondaryContainer = Color(0xFF293943),
                onSecondaryContainer = Color(0xFFE8F0F4), outline = Color(0xFFA8BAC3),
                outlineVariant = Color(0xFF3C4B54), error = ErrorOscuro, onError = Color(0xFF1C1530),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF426C86), onPrimary = Color.White,
                primaryContainer = Color(0xFFDDEBF3), onPrimaryContainer = Color(0xFF203D50),
                secondary = Color(0xFF4F8193), onSecondary = Color.White,
                tertiary = Color(0xFFA77D46), onTertiary = Color.White,
                background = Color(0xFFF1F7FB), onBackground = Color(0xFF24313A),
                surface = Color(0xFFF8FCFF), onSurface = Color(0xFF24313A),
                surfaceVariant = Color(0xFFE1EDF4), onSurfaceVariant = Color(0xFF60717D),
                surfaceContainerLowest = Color(0xFFF8FCFF), surfaceContainerLow = Color(0xFFF8FCFF),
                surfaceContainer = Color(0xFFF8FCFF), surfaceContainerHigh = Color(0xFFE1EDF4),
                surfaceContainerHighest = Color(0xFFE1EDF4), secondaryContainer = Color(0xFFE1EDF4),
                onSecondaryContainer = Color(0xFF24313A), outline = Color(0xFF60717D),
                outlineVariant = Color(0xFFD1E0E9), error = ErrorClaro, onError = Color.White,
            )
        }
        "lavanda" -> if (oscuro) {
            darkColorScheme(
                primary = Color(0xFFC7B6E3), onPrimary = Color(0xFF2F2440),
                primaryContainer = Color(0xFF3A304A), onPrimaryContainer = Color(0xFFE6DDF4),
                secondary = Color(0xFFD4B9D7), onSecondary = Color(0xFF34263A),
                tertiary = Color(0xFFE0BE9B), onTertiary = Color(0xFF392717),
                background = Color(0xFF1D1A24), onBackground = Color(0xFFEEEAF4),
                surface = Color(0xFF272330), onSurface = Color(0xFFEEEAF4),
                surfaceVariant = Color(0xFF342F3E), onSurfaceVariant = Color(0xFFBDB5C9),
                surfaceContainerLowest = Color(0xFF272330), surfaceContainerLow = Color(0xFF272330),
                surfaceContainer = Color(0xFF272330), surfaceContainerHigh = Color(0xFF342F3E),
                surfaceContainerHighest = Color(0xFF342F3E), secondaryContainer = Color(0xFF342F3E),
                onSecondaryContainer = Color(0xFFEEEAF4), outline = Color(0xFFBDB5C9),
                outlineVariant = Color(0xFF494253), error = ErrorOscuro, onError = Color(0xFF1C1530),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF6B5D8C), onPrimary = Color.White,
                primaryContainer = Color(0xFFE9E2F3), onPrimaryContainer = Color(0xFF352B4C),
                secondary = Color(0xFF80628F), onSecondary = Color.White,
                tertiary = Color(0xFFA07650), onTertiary = Color.White,
                background = Color(0xFFF7F4FC), onBackground = Color(0xFF2E2937),
                surface = Color(0xFFFEFCFF), onSurface = Color(0xFF2E2937),
                surfaceVariant = Color(0xFFECE6F5), onSurfaceVariant = Color(0xFF70697B),
                surfaceContainerLowest = Color(0xFFFEFCFF), surfaceContainerLow = Color(0xFFFEFCFF),
                surfaceContainer = Color(0xFFFEFCFF), surfaceContainerHigh = Color(0xFFECE6F5),
                surfaceContainerHighest = Color(0xFFECE6F5), secondaryContainer = Color(0xFFECE6F5),
                onSecondaryContainer = Color(0xFF2E2937), outline = Color(0xFF70697B),
                outlineVariant = Color(0xFFDED7E8), error = ErrorClaro, onError = Color.White,
            )
        }
        else -> if (oscuro) {
            darkColorScheme(
                primary = Color(0xFFB7C7A5), onPrimary = Color(0xFF20251C),
                primaryContainer = Fondo2Oscuro, onPrimaryContainer = TextoOscuro,
                secondary = Color(0xFFE0A18A), onSecondary = Color(0xFF352018),
                tertiary = Color(0xFFD5B77E), onTertiary = Color(0xFF2E2414),
                background = FondoOscuro, onBackground = TextoOscuro,
                surface = FondoOscuro, onSurface = TextoOscuro,
                surfaceVariant = Fondo2Oscuro, onSurfaceVariant = SuaveOscuro,
                surfaceContainerLowest = TarjetaOscuro, surfaceContainerLow = TarjetaOscuro,
                surfaceContainer = TarjetaOscuro, surfaceContainerHigh = Fondo2Oscuro,
                surfaceContainerHighest = Fondo2Oscuro, secondaryContainer = Fondo2Oscuro,
                onSecondaryContainer = TextoOscuro, outline = SuaveOscuro,
                outlineVariant = BordeOscuro, error = ErrorOscuro, onError = Color(0xFF1C1530),
            )
        } else {
            lightColorScheme(
                primary = Oliva, onPrimary = Color.White,
                primaryContainer = Fondo2Claro, onPrimaryContainer = Oliva,
                secondary = Terracota, onSecondary = Color.White,
                tertiary = Ocre, onTertiary = Color.White,
                background = FondoClaro, onBackground = TextoClaro,
                surface = FondoClaro, onSurface = TextoClaro,
                surfaceVariant = Fondo2Claro, onSurfaceVariant = SuaveClaro,
                surfaceContainerLowest = TarjetaClaro, surfaceContainerLow = TarjetaClaro,
                surfaceContainer = TarjetaClaro, surfaceContainerHigh = Fondo2Claro,
                surfaceContainerHighest = Fondo2Claro, secondaryContainer = Fondo2Claro,
                onSecondaryContainer = TextoClaro, outline = SuaveClaro,
                outlineVariant = BordeClaro, error = ErrorClaro, onError = Color.White,
            )
        }
    }
    return colores
}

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
    paleta: String = "lino",
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (paleta == "lino") {
            if (darkTheme) EsquemaOscuro else EsquemaClaro
        } else {
            esquema(paleta, darkTheme)
        },
        typography = Typography,
        shapes = FormasArmario,
        content = content,
    )
}
