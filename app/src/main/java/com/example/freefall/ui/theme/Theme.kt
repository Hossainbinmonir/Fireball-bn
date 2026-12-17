package com.example.freefall.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.freefall.R

object FreefallColors {
    val Canopy = Color(0xFFFF6233)
    val CanopyHi = Color(0xFFFF8F61)
    val CanopyDeep = Color(0xFFE34A1C)
    val CanopyDarkMode = Color(0xFFFF7246)

    val Sky = Color(0xFF5E9BFF)
    val SkyDarkMode = Color(0xFF7EAFFF)

    val Hold = Color(0xFFF2A600)
    val HoldDarkMode = Color(0xFFFFBB2E)

    val Cutaway = Color(0xFFE3365A)
    val CutawayDarkMode = Color(0xFFFF5577)

    val Landed = Color(0xFF1FA971)
    val LandedDarkMode = Color(0xFF38C98B)

    val InkLight = Color(0xFF15171C)
    val InkMutedLight = Color(0xFF5A6070)
    val SurfaceLight = Color(0xFFFFFFFF)
    val SurfaceSunkenLight = Color(0xFFF2F3F5)
    val BorderLight = Color(0xFFE1E4EA)

    val InkDark = Color(0xFFF3F4F7)
    val InkMutedDark = Color(0xFFA0A7B8)
    val SurfaceDark = Color(0xFF1D1F26)
    val SurfaceSunkenDark = Color(0xFF15171C)
    val BorderDark = Color(0xFF2D313D)
}

val PlusJakartaFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold),
    Font(R.font.noto_sans_bengali, FontWeight.Normal),
    Font(R.font.noto_sans_bengali, FontWeight.Medium),
    Font(R.font.noto_sans_bengali, FontWeight.SemiBold),
    Font(R.font.noto_sans_bengali, FontWeight.Bold)
)

val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium)
)

private val FreefallLightScheme = lightColorScheme(
    primary = FreefallColors.Canopy,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5DC),
    onPrimaryContainer = FreefallColors.CanopyDeep,
    secondary = FreefallColors.Sky,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3EEFF),
    onSecondaryContainer = Color(0xFF174591),
    tertiary = FreefallColors.Hold,
    onTertiary = FreefallColors.InkLight,
    tertiaryContainer = Color(0xFFFFF1CC),
    onTertiaryContainer = Color(0xFF694400),
    error = FreefallColors.Cutaway,
    onError = Color.White,
    errorContainer = Color(0xFFFFE4EA),
    onErrorContainer = Color(0xFF8C142F),
    background = FreefallColors.SurfaceSunkenLight,
    onBackground = FreefallColors.InkLight,
    surface = FreefallColors.SurfaceLight,
    onSurface = FreefallColors.InkLight,
    surfaceVariant = FreefallColors.SurfaceSunkenLight,
    onSurfaceVariant = FreefallColors.InkMutedLight,
    outline = FreefallColors.BorderLight,
    outlineVariant = Color(0xFFECEEF3)
)

private val FreefallDarkScheme = darkColorScheme(
    primary = FreefallColors.CanopyDarkMode,
    onPrimary = Color(0xFF240800),
    primaryContainer = Color(0xFF5A1D0A),
    onPrimaryContainer = Color(0xFFFFD8CC),
    secondary = FreefallColors.SkyDarkMode,
    onSecondary = Color(0xFF07214D),
    secondaryContainer = Color(0xFF1A3463),
    onSecondaryContainer = Color(0xFFD6E5FF),
    tertiary = FreefallColors.HoldDarkMode,
    onTertiary = Color(0xFF291A00),
    tertiaryContainer = Color(0xFF4D3400),
    onTertiaryContainer = Color(0xFFFFE7AD),
    error = FreefallColors.CutawayDarkMode,
    onError = Color(0xFF3D0011),
    errorContainer = Color(0xFF5C1124),
    onErrorContainer = Color(0xFFFFD8E0),
    background = FreefallColors.SurfaceSunkenDark,
    onBackground = FreefallColors.InkDark,
    surface = FreefallColors.SurfaceDark,
    onSurface = FreefallColors.InkDark,
    surfaceVariant = Color(0xFF242731),
    onSurfaceVariant = FreefallColors.InkMutedDark,
    outline = FreefallColors.BorderDark,
    outlineVariant = Color(0xFF262A34)
)

val FreefallTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

val FreefallShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun FreefallTheme(
    darkTheme: Boolean = androidx.compose.foundation.isSystemInDarkTheme(),
    highContrast: Boolean = false,
    content: @Composable () -> Unit
) {
    val baseScheme: ColorScheme = if (darkTheme) FreefallDarkScheme else FreefallLightScheme
    val scheme = if (highContrast) {
        if (darkTheme) {
            baseScheme.copy(
                background = Color.Black,
                surface = Color(0xFF0E1015),
                outline = Color(0xFF6B7387)
            )
        } else {
            baseScheme.copy(
                background = Color(0xFFFDFDFE),
                surface = Color.White,
                outline = FreefallColors.InkLight
            )
        }
    } else {
        baseScheme
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = FreefallTypography,
        shapes = FreefallShapes,
        content = content
    )
}
