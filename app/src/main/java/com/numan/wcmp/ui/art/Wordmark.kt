package com.numan.wcmp.ui.art

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.numan.wcmp.R
import com.numan.wcmp.ui.theme.DeepNeon
import com.numan.wcmp.ui.theme.Lime

// Outlines of Kanit Black Italic, widened a little, 100 units high
private const val WCM = "M18.6 100 16.2 0H56.5L56 38.2L67.3 16.9L71.2 0H104.9L108.3 38.4L126.6 0H166.7L118 100H83.2L79.1 60.6L55.9 100ZM211.3 101.6Q194.4 101.6 182 97.2Q169.6 92.9 162.9 84.2Q156.1 75.6 156.1 62.9Q156.1 57 157.7 50Q163.6 24.5 184.1 11.5Q204.6 -1.6 235.2 -1.6Q245.8 -1.6 253.6 -0.2Q261.3 1.2 268.5 3.9L260.8 36.6Q246.6 30.1 230.4 30.1Q217.4 30.1 210 34.4Q202.6 38.7 199.8 50Q199.3 51.9 199.2 53.6Q199 55.3 199 56.8Q199 64.1 204.5 67Q210.1 69.9 221.5 69.9Q237.8 69.9 255 63.4L247.3 96.1Q239 98.6 230.4 100.1Q221.9 101.6 211.3 101.6ZM252.8 100 276 0H314.3L327.1 41.3L358.9 0H399.2L375.9 100H334.6L342.8 64.9L328.8 82.9H307.8L302.3 64.9L294.1 100Z"
private const val P = "M385.7 100 408.9 0H470.7Q482.2 0 489.6 3.8Q497 7.6 500.8 14.2Q504.6 20.8 504.6 29.2Q504.6 31.5 504.3 33.9Q504.1 36.3 503.4 39Q500.8 49.8 494.4 58.6Q488 67.4 477.5 72.5Q467 77.6 452 77.6H432.1L427 100ZM439 48.3H449.1Q454 48.3 457.2 45.8Q460.3 43.3 461.4 39Q461.9 37.1 461.9 35.7Q461.9 29.3 454.2 29.3H443.4Z"
private const val WIDTH = 500f

/** The name as artwork. [onDark] is off where it stands on a light background. */
@Composable
fun Wordmark(height: Dp, modifier: Modifier = Modifier, onDark: Boolean = true) {
    val wcm = remember { PathParser().parsePathString(WCM).toPath() }
    val p = remember { PathParser().parsePathString(P).toPath() }
    val name = stringResource(R.string.app_name)
    Canvas(
        modifier
            .height(height)
            .aspectRatio(WIDTH / 100f, matchHeightConstraintsFirst = true)
            .semantics { contentDescription = name }
    ) {
        scale(size.height / 100f, pivot = Offset.Zero) {
            val metal = if (onDark) listOf(Color.White, Color(0xFFB3BFB8)) else listOf(Color(0xFF07150B), Color(0xFF24382B))
            val green = if (onDark) listOf(Lime, DeepNeon) else listOf(Color(0xFF12962B), Color(0xFF0B7A22))
            drawPath(wcm, Brush.verticalGradient(metal, 0f, 100f))
            drawPath(p, Brush.verticalGradient(green, 0f, 100f))
        }
    }
}
