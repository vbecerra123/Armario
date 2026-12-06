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

// h1 de la web: 800 de peso y letras un poco más juntas (-0.02em). Cuerpo: 16px/1.55.
val Typography = Typography(
    displayLarge = base.displayLarge.jakarta(FontWeight.ExtraBold),
    displayMedium = base.displayMedium.jakarta(FontWeight.ExtraBold),
    displaySmall = base.displaySmall.jakarta(FontWeight.ExtraBold),
    headlineLarge = base.headlineLarge.jakarta(FontWeight.ExtraBold).copy(letterSpacing = (-0.6).sp),
    headlineMedium = base.headlineMedium.jakarta(FontWeight.ExtraBold).copy(letterSpacing = (-0.5).sp),
    headlineSmall = base.headlineSmall.jakarta(FontWeight.ExtraBold).copy(letterSpacing = (-0.4).sp),
    titleLarge = base.titleLarge.jakarta(FontWeight.Bold).copy(letterSpacing = (-0.2).sp),
    titleMedium = base.titleMedium.jakarta(FontWeight.Bold),
    titleSmall = base.titleSmall.jakarta(FontWeight.SemiBold),
    bodyLarge = base.bodyLarge.jakarta().copy(fontSize = 16.sp, lineHeight = 25.sp, letterSpacing = 0.sp),
    bodyMedium = base.bodyMedium.jakarta().copy(letterSpacing = 0.sp),
    bodySmall = base.bodySmall.jakarta(),
    labelLarge = base.labelLarge.jakarta(FontWeight.Bold),
    labelMedium = base.labelMedium.jakarta(FontWeight.SemiBold),
    labelSmall = base.labelSmall.jakarta(FontWeight.SemiBold),
)
