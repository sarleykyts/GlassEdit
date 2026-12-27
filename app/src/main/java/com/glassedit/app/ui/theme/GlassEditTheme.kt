package com.glassedit.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.glassedit.domain.model.GlassThemeMode

@Immutable
data class GlassPalette(
    val mode: GlassThemeMode,
    val background: Color,
    val surfaceTint: Color,
    val overlayTint: Color,
    val cardTint: Color,
    val edgeHighlight: Color,
    val divider: Color,
    val primaryInk: Color,
    val secondaryInk: Color,
    val accentSky: Color,
    val lemonHighlight: Color,
    val backdropEnabled: Boolean,
)

/**
 * Adaptive ink helper: computes readable content color from tint luminance.
 * Never hardcode Color.White inside glass components.
 */
fun adaptiveInkFor(tint: Color, fallbackDark: Color = Color(0xFF12161B), fallbackLight: Color = Color(0xFFF3F6FA)): Color =
    if (tint.luminance() > 0.5f) fallbackDark else fallbackLight

private val AmoledPalette = GlassPalette(
    mode = GlassThemeMode.AMOLED,
    background = Color(0xFF000000),
    surfaceTint = Color(0x28FFFFFF),
    overlayTint = Color(0xCC0C0E12),
    cardTint = Color(0x1CFFFFFF),
    edgeHighlight = Color(0x55FFFFFF), // Distinguishable edge highlight on pure black OLED
    divider = Color(0x28FFFFFF),
    primaryInk = Color(0xFFF4F7FA),
    secondaryInk = Color(0xFFB3BCC8),
    accentSky = Color(0xFF5EC2FF),
    lemonHighlight = Color(0x6EFFF176),
    backdropEnabled = false,
)

private val GlacierPalette = GlassPalette(
    mode = GlassThemeMode.GLACIER,
    background = Color(0xFFEEF2F6),
    surfaceTint = Color(0xB8FFFFFF),
    overlayTint = Color(0xDCF7FAFD),
    cardTint = Color(0xA6FFFFFF),
    edgeHighlight = Color(0xDDFFFFFF),
    divider = Color(0x22182230),
    primaryInk = Color(0xFF131922),
    secondaryInk = Color(0xFF4B5869),
    accentSky = Color(0xFF0B84D8),
    lemonHighlight = Color(0x78FFF176),
    backdropEnabled = false,
)

private val VintagePalette = GlassPalette(
    mode = GlassThemeMode.VINTAGE,
    background = Color(0xFFF3ECE0),
    surfaceTint = Color(0xBCFBF6EC),
    overlayTint = Color(0xE6F7F0E3),
    cardTint = Color(0xA8FBF5E8),
    edgeHighlight = Color(0xCCFFFBF2),
    divider = Color(0x2A4A3B2B),
    primaryInk = Color(0xFF2B2219),
    secondaryInk = Color(0xFF6B5946),
    accentSky = Color(0xFF2B7A8C),
    lemonHighlight = Color(0x70FFE082),
    backdropEnabled = false,
)

val LocalGlassPalette = staticCompositionLocalOf { GlacierPalette }

@Composable
fun GlassEditTheme(
    themeMode: GlassThemeMode,
    backdropEnabled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val base = when (themeMode) {
        GlassThemeMode.AMOLED -> AmoledPalette
        GlassThemeMode.GLACIER -> GlacierPalette
        GlassThemeMode.VINTAGE -> VintagePalette
    }
    val palette = base.copy(backdropEnabled = backdropEnabled)

    CompositionLocalProvider(LocalGlassPalette provides palette) {
        content()
    }
}
