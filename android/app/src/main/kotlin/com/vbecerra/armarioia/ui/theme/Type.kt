package com.vbecerra.armarioia.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vbecerra.armarioia.R

// La web usa 'Plus Jakarta Sans' (estilos.css). Va incluida en res/font (licencia OFL en assets/licencias).
private fun jakarta(peso: FontWeight) = Font(
    R.font.plus_jakarta_sans,
    weight = peso,
    variationSettings = FontVariation.Settings(FontVariation.weight(peso.weight)),
)

val PlusJakartaSans = FontFamily(
    jakarta(FontWeight.Normal),
    jakarta(FontWeight.Medium),
    jakarta(FontWeight.SemiBold),
    jakarta(FontWeight.Bold),
    jakarta(FontWeight.ExtraBold),
)

private val base = Typography()

private fun TextStyle.jakarta(peso: FontWeight? = null) =
    copy(fontFamily = PlusJakartaSans, fontWeight = peso ?: fontWeight)

private fun TextStyle.editorial(peso: FontWeight) =
    copy(fontFamily = FontFamily.Serif, fontWeight = peso, letterSpacing = (-0.25).sp)

// Titulares editoriales con cuerpo legible en la fuente de marca.
val Typography = Typography(
    displayLarge = base.displayLarge.editorial(FontWeight.Bold),
    displayMedium = base.displayMedium.editorial(FontWeight.Bold),
    displaySmall = base.displaySmall.editorial(FontWeight.Bold),
    headlineLarge = base.headlineLarge.editorial(FontWeight.Bold),
    headlineMedium = base.headlineMedium.editorial(FontWeight.Bold),
    headlineSmall = base.headlineSmall.editorial(FontWeight.Bold),
    titleLarge = base.titleLarge.editorial(FontWeight.Bold),
    titleMedium = base.titleMedium.jakarta(FontWeight.Bold),
    titleSmall = base.titleSmall.jakarta(FontWeight.SemiBold),
    bodyLarge = base.bodyLarge.jakarta().copy(fontSize = 16.sp, lineHeight = 25.sp, letterSpacing = 0.sp),
    bodyMedium = base.bodyMedium.jakarta().copy(letterSpacing = 0.sp),
    bodySmall = base.bodySmall.jakarta(),
    labelLarge = base.labelLarge.jakarta(FontWeight.Bold),
    labelMedium = base.labelMedium.jakarta(FontWeight.SemiBold),
    labelSmall = base.labelSmall.jakarta(FontWeight.SemiBold),
)
