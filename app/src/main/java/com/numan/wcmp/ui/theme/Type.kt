package com.numan.wcmp.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.numan.wcmp.R

private val Archivo = FontFamily(
    Font(R.font.archivo_bold, FontWeight.Bold)
)

private val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_semibold, FontWeight.SemiBold)
)

private fun archivo(size: Int, line: Int, weight: FontWeight, tracking: Double) = TextStyle(
    fontFamily = Archivo,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.em,
    platformStyle = PlatformTextStyle(includeFontPadding = false)
)

private fun inter(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = Inter,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = 0.sp
)

/** Archivo speaks in titles and buttons, Inter does the explaining. Nothing is smaller than 14sp. */
val WcmpTypography = Typography(
    displayLarge = archivo(36, 40, FontWeight.Bold, -0.01),
    displayMedium = archivo(32, 36, FontWeight.Bold, -0.01),
    displaySmall = archivo(30, 34, FontWeight.Bold, -0.01),
    headlineLarge = archivo(30, 36, FontWeight.Bold, -0.01),
    headlineMedium = archivo(26, 32, FontWeight.Bold, -0.01),
    headlineSmall = archivo(22, 28, FontWeight.Bold, -0.01),
    titleLarge = archivo(20, 26, FontWeight.Bold, -0.005),
    titleMedium = inter(16, 24, FontWeight.SemiBold),
    titleSmall = inter(14, 20, FontWeight.SemiBold),
    bodyLarge = inter(16, 24),
    bodyMedium = inter(15, 22),
    bodySmall = inter(14, 20),
    labelLarge = archivo(16, 20, FontWeight.Bold, 0.0),
    labelMedium = inter(14, 18, FontWeight.SemiBold),
    labelSmall = inter(14, 18, FontWeight.SemiBold)
)

/** For centred text: lines of about the same length, instead of one word left over. */
val TextStyle.balanced: TextStyle
    get() = copy(lineBreak = LineBreak.Heading)
