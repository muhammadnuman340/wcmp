package com.numan.wcmp.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** NumanX signboard yellow. A fill only: text on it is always [SignInk]. */
val Sign = Color(0xFFFFC414)
val SignInk = Color(0xFF111111)

/** Colours the Material scheme has no slot for. */
@Immutable
data class WcmpColors(
    val sign: Color,
    val onSign: Color,
    /** Ground of the full-screen lock. Yellow by day, navy at night so it does not glare. */
    val lockGround: Color,
    val onLockGround: Color,
    val lockTitle: Color
)

val LightWcmpColors = WcmpColors(
    sign = Sign,
    onSign = SignInk,
    lockGround = Sign,
    onLockGround = SignInk,
    lockTitle = SignInk
)

private val Midnight = Color(0xFF020B20)

val DarkWcmpColors = WcmpColors(
    sign = Sign,
    onSign = SignInk,
    lockGround = Midnight,
    onLockGround = Color(0xFFF5F9FF),
    lockTitle = Sign
)

val WcmpLightColorScheme: ColorScheme = lightColorScheme(
    primary = SignInk,
    onPrimary = Color.White,
    primaryContainer = Sign,
    onPrimaryContainer = SignInk,
    secondary = SignInk,
    onSecondary = Color.White,
    secondaryContainer = Sign,
    onSecondaryContainer = SignInk,
    background = Color.White,
    onBackground = SignInk,
    surface = Color.White,
    onSurface = SignInk,
    surfaceVariant = Color(0xFFF4F4F1),
    onSurfaceVariant = Color(0xFF5C5C5C),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFAF8),
    surfaceContainer = Color(0xFFFAFAF8),
    surfaceContainerHigh = Color(0xFFF4F4F1),
    surfaceContainerHighest = Color(0xFFECECEA),
    outline = Color(0xFF8A8A86),
    outlineVariant = Color(0xFFE2E2DF),
    inverseSurface = SignInk,
    inverseOnSurface = Color.White,
    inversePrimary = Sign,
    error = Color(0xFFC4281D),
    onError = Color.White
)

val WcmpDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Sign,
    onPrimary = SignInk,
    primaryContainer = Sign,
    onPrimaryContainer = SignInk,
    secondary = Sign,
    onSecondary = SignInk,
    secondaryContainer = Sign,
    onSecondaryContainer = SignInk,
    background = Midnight,
    onBackground = Color(0xFFF5F9FF),
    surface = Midnight,
    onSurface = Color(0xFFF5F9FF),
    surfaceVariant = Color(0xFF0E1D3F),
    onSurfaceVariant = Color(0xFFB0C0D0),
    surfaceContainerLowest = Midnight,
    surfaceContainerLow = Color(0xFF07122A),
    surfaceContainer = Color(0xFF07122A),
    surfaceContainerHigh = Color(0xFF0E1D3F),
    surfaceContainerHighest = Color(0xFF16284F),
    outline = Color(0xFF7288A8),
    outlineVariant = Color(0xFF1C2F58),
    inverseSurface = Color(0xFFF5F9FF),
    inverseOnSurface = SignInk,
    inversePrimary = SignInk,
    error = Color(0xFFFF9A8F),
    onError = Color(0xFF3B0500)
)
