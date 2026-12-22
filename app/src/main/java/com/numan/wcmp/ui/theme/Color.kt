package com.numan.wcmp.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** WCMP's green, from its brightest to its deepest. */
val Lime = Color(0xFFA6FF3D)
val Neon = Color(0xFF4CF02A)
val DeepNeon = Color(0xFF1FC414)

/** Text and icons on neon. */
val NeonInk = Color(0xFF031006)

/** Nearly black, with a trace of green. Matches the bottom edge of drawable-nodpi/horizon.webp. */
val Ground = Color(0xFF020604)

/** Colours the Material scheme has no slot for. */
@Immutable
data class WcmpColors(
    /** The status panel on Home. Dark in both looks, because the shield only glows on black. */
    val panel: Color,
    val onPanel: Color,
    val onPanelQuiet: Color,
    // What an icon is about. Always next to words, never the only sign.
    val good: Color,
    val warning: Color,
    val bad: Color,
    val info: Color,
    val other: Color
)

private val PanelText = Color(0xFFF3FFF5)
private val PanelQuiet = Color(0xFFB4C9BA)

val DarkWcmpColors = WcmpColors(
    panel = Color(0xFF040C07),
    onPanel = PanelText,
    onPanelQuiet = PanelQuiet,
    good = Neon,
    warning = Color(0xFFFFB020),
    bad = Color(0xFFFF6B61),
    info = Color(0xFF4DB5FF),
    other = Color(0xFFB98CFF)
)

val LightWcmpColors = WcmpColors(
    panel = Color(0xFF040C07),
    onPanel = PanelText,
    onPanelQuiet = PanelQuiet,
    good = Color(0xFF0B7A22),
    warning = Color(0xFF965A00),
    bad = Color(0xFFC0271C),
    info = Color(0xFF0B62B0),
    other = Color(0xFF6B3FC0)
)

val WcmpDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Neon,
    onPrimary = NeonInk,
    primaryContainer = Color(0xFF0E3B16),
    onPrimaryContainer = Neon,
    secondary = Neon,
    onSecondary = NeonInk,
    secondaryContainer = Color(0xFF0E3B16),
    onSecondaryContainer = Neon,
    background = Ground,
    onBackground = PanelText,
    surface = Ground,
    onSurface = PanelText,
    surfaceVariant = Color(0xFF10201A),
    onSurfaceVariant = PanelQuiet,
    surfaceContainerLowest = Ground,
    surfaceContainerLow = Color(0xFF07100C),
    surfaceContainer = Color(0xFF0A1511),
    surfaceContainerHigh = Color(0xFF0E1C16),
    surfaceContainerHighest = Color(0xFF15281F),
    outline = Color(0xFF6C8A76),
    outlineVariant = Color(0xFF1B3525),
    inverseSurface = Color(0xFF15281F),
    inverseOnSurface = PanelText,
    inversePrimary = Neon,
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0500)
)

val WcmpLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF0B7A22),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3F7D6),
    onPrimaryContainer = Color(0xFF075A18),
    secondary = Color(0xFF0B7A22),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3F7D6),
    onSecondaryContainer = Color(0xFF075A18),
    background = Color(0xFFF1F7F2),
    onBackground = Color(0xFF07150B),
    surface = Color(0xFFF1F7F2),
    onSurface = Color(0xFF07150B),
    surfaceVariant = Color(0xFFE2EDE4),
    onSurfaceVariant = Color(0xFF47594C),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE2EDE4),
    outline = Color(0xFF6F8375),
    outlineVariant = Color(0xFFD3E2D6),
    inverseSurface = Color(0xFF0E1C16),
    inverseOnSurface = PanelText,
    inversePrimary = Neon,
    error = Color(0xFFC0271C),
    onError = Color.White
)
