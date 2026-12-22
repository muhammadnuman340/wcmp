package com.numan.wcmp.ui.art

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.ui.theme.Ground
import com.numan.wcmp.ui.theme.Neon

/** One line of the circuit, in dp from the top left corner, ending in a dot. */
private class Trace(val brightness: Float, vararg val points: Pair<Int, Int>)

private val Traces = listOf(
    Trace(0.9f, 34 to 0, 34 to 58, 50 to 74, 50 to 112),
    Trace(0.75f, 96 to 0, 96 to 30, 70 to 56, 70 to 140),
    Trace(0.35f, 122 to 0, 122 to 20, 108 to 34, 108 to 86),
    Trace(0.7f, 0 to 96, 14 to 110, 14 to 186, 34 to 206, 34 to 252),
    Trace(0.3f, 0 to 160, 6 to 166, 6 to 262, 22 to 278, 22 to 330)
)

/** The dark ground of the full-screen pages: circuits in the corners and, if asked for, the horizon. */
@Composable
fun Backdrop(
    modifier: Modifier = Modifier,
    showHorizon: Boolean = false,
    /** How bright the circuits are, from 0 to 1. */
    circuits: Float = 1f,
    content: @Composable BoxScope.() -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize().background(Ground)) {
        // Sideways there is no room for it, and the circuits would run behind the text
        val isUpright = maxHeight > maxWidth
        val brightness = if (isUpright) circuits else circuits * 0.35f
        if (showHorizon && isUpright) {
            Image(
                painterResource(R.drawable.horizon),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // High enough to rise above the buttons on a phone, never narrower than the screen
                modifier = Modifier
                    .fillMaxWidth()
                    .height(maxOf(maxHeight * 0.335f, maxWidth * 0.444f))
                    .align(Alignment.BottomCenter)
            )
        }
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val lines = Traces.map { trace ->
                    trace to Path().apply {
                        trace.points.forEachIndexed { index, (x, y) ->
                            if (index == 0) moveTo(x.dp.toPx(), y.dp.toPx()) else lineTo(x.dp.toPx(), y.dp.toPx())
                        }
                    }
                }
                onDrawBehind {
                    for (side in listOf(1f, -1f)) {
                        scale(side, 1f) {
                            lines.forEach { (trace, line) ->
                                val light = trace.brightness * brightness
                                glow(line, Neon, light * 0.7f, 9.dp.toPx())
                                drawPath(
                                    line,
                                    Neon.copy(alpha = light * 0.75f),
                                    style = Stroke(1.2.dp.toPx(), join = StrokeJoin.Round)
                                )
                                val (x, y) = trace.points.last()
                                val end = Offset(x.dp.toPx(), y.dp.toPx())
                                drawCircle(Neon.copy(alpha = light * 0.25f), 7.dp.toPx(), end)
                                drawCircle(Neon.copy(alpha = light), 3.2.dp.toPx(), end)
                            }
                        }
                    }
                }
            }
        )
        content()
    }
}
