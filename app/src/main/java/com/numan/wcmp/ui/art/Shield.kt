package com.numan.wcmp.ui.art

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import com.numan.wcmp.ui.theme.DeepNeon
import com.numan.wcmp.ui.theme.Lime
import com.numan.wcmp.ui.theme.Neon
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Everything here is drawn in a space 240 wide and 220 high. The app icon uses the same shapes.
private const val WIDTH = 240f
private const val HEIGHT = 220f
private val Middle = Offset(120f, 116f)
private val RingMiddle = Offset(120f, 130f)

private fun shape(data: String): Path = PathParser().parsePathString(data).toPath()

private class ShieldShapes {
    val edge = shape("M120,28C104,44 82,54 56,56L56,112C56,152 82,180 120,202C158,180 184,152 184,112L184,56C158,54 136,44 120,28Z")
    val gap = shape("M120,39C106.1,53 86.9,61.7 64.3,63.4L64.3,112.1C64.3,146.9 86.9,171.3 120,190.4C153.1,171.3 175.7,146.9 175.7,112.1L175.7,63.4C153.1,61.7 133.9,53 120,39Z")
    val line = shape("M120,45.8C107.4,58.5 90,66.4 69.4,68L69.4,112.2C69.4,143.8 90,165.9 120,183.3C150,165.9 170.6,143.8 170.6,112.2L170.6,68C150,66.4 132.6,58.5 120,45.8Z")
    val inside = shape("M120,49.2C108,61.2 91.5,68.8 72,70.2L72,112.2C72,142.2 91.5,163.2 120,179.8C148.5,163.2 168,142.2 168,112.2L168,70.2C148.5,68.8 132,61.2 120,49.2Z")
    val lock = shape("M103,108h34a6,6 0 0 1 6,6v24a6,6 0 0 1 -6,6h-34a6,6 0 0 1 -6,-6v-24a6,6 0 0 1 6,-6z")
    val keyhole = shape("M120,117.5a5,5 0 0 1 2.6,9.2l2,8.3h-9.2l2,-8.3a5,5 0 0 1 2.6,-9.2z")
    val shut = shape("M107,109V97a13,13 0 0 1 26,0v12")
    val open = shape("M107,109V88a13,13 0 0 1 26,0v5")
}

/**
 * WCMP's shield. It only glows and has its ring while [isOn], so it never says "protected" when
 * apps are not being locked. Turning on sends the ring around it once.
 */
@Composable
fun Shield(
    modifier: Modifier = Modifier,
    isOn: Boolean = true,
    drawsIn: Boolean = false,
    /** Off leaves the middle free, for the icon of the app being guarded. */
    showsLock: Boolean = true
) {
    val shapes = remember { ShieldShapes() }
    var hasStarted by remember { mutableStateOf(!drawsIn) }
    LaunchedEffect(Unit) { hasStarted = true }
    val power by animateFloatAsState(
        if (isOn && hasStarted) 1f else 0f,
        tween(if (drawsIn) 1100 else 900, easing = FastOutSlowInEasing),
        label = "shield"
    )

    Canvas(modifier.aspectRatio(WIDTH / HEIGHT)) {
        scale(size.width / WIDTH, pivot = Offset.Zero) {
            // The glow stays inside the picture, or its edge would show
            drawCircle(
                Brush.radialGradient(
                    0f to Neon.copy(alpha = 0.42f * power),
                    0.5f to DeepNeon.copy(alpha = 0.17f * power),
                    1f to Color.Transparent,
                    center = Middle,
                    radius = 112f
                ),
                radius = 112f,
                center = Middle
            )
            drawRing(isBack = true, progress = power)
            drawShield(shapes, power, isOn, showsLock)
            drawRing(isBack = false, progress = power)
        }
    }
}

private fun DrawScope.drawShield(shapes: ShieldShapes, power: Float, isOn: Boolean, showsLock: Boolean) {
    glow(shapes.edge, Neon, power, 30f)
    drawPath(
        shapes.edge,
        Brush.linearGradient(
            0f to Color(0xFFFFFFFF),
            0.45f to Color(0xFF8F9A94),
            0.6f to Color(0xFFEFF4F0),
            1f to Color(0xFF6D7972),
            start = Offset(56f, 28f),
            end = Offset(184f, 202f)
        )
    )
    drawPath(shapes.gap, Color(0xFF030A05))
    drawPath(shapes.inside, Color(0xFF06120A))
    // Lit from the left, like two folded halves
    clipRect(right = 120f) {
        drawPath(
            shapes.inside,
            Brush.linearGradient(
                0f to lerp(Color(0xFF47514B), Color(0xFF2BC21C), power),
                0.55f to lerp(Color(0xFF222A25), Color(0xFF0B5A16), power),
                1f to Color(0xFF052A0E).copy(alpha = 0.6f),
                start = Offset(72f, 50f),
                end = Offset(120f, 180f)
            )
        )
    }
    val line = lerp(Color(0xFF7C8A82), Neon, power)
    glow(shapes.line, Neon, power, 12f)
    drawPath(shapes.line, line, style = Stroke(2.6f, join = StrokeJoin.Round))

    if (!showsLock) return
    val metal = Brush.verticalGradient(
        0f to Color.White,
        1f to Color(0xFFC3CEC7),
        startY = 84f,
        endY = 144f
    )
    drawPath(if (isOn) shapes.shut else shapes.open, metal, style = Stroke(8f, cap = StrokeCap.Butt))
    drawPath(shapes.lock, metal)
    drawPath(shapes.keyhole, Color(0xFF030A05))
}

/** The ring starts at the left, passes in front of the shield and closes behind it. */
private fun DrawScope.drawRing(isBack: Boolean, progress: Float) {
    val drawn = ((if (isBack) progress - 0.5f else progress) * 2f).coerceIn(0f, 1f)
    if (drawn == 0f) return
    rotate(-16f, RingMiddle) {
        if (!isBack) {
            for (step in 1..12) {
                drawArc(
                    Neon.copy(alpha = 0.028f),
                    startAngle = 180f,
                    sweepAngle = -180f * drawn,
                    useCenter = false,
                    topLeft = RingMiddle - Offset(108f, 34f),
                    size = Size(216f, 68f),
                    style = Stroke(26f * step / 12, cap = StrokeCap.Round)
                )
            }
        }
        // Many short pieces, so it can get thicker and brighter towards the viewer
        val pieces = 72
        fun point(piece: Int): Offset {
            // Left to right in front, right to left behind
            val angle = PI * piece / pieces + if (isBack) PI else 0.0
            return RingMiddle + Offset(-108f * cos(angle).toFloat(), 34f * sin(angle).toFloat())
        }
        for (piece in 0 until (pieces * drawn).toInt()) {
            val nearness = if (isBack) 0f else sin(PI * (piece + 0.5) / pieces).toFloat()
            drawLine(
                lerp(DeepNeon, Lime, nearness),
                point(piece),
                point(piece + 1),
                strokeWidth = 2.2f + 8.5f * nearness,
                cap = StrokeCap.Round
            )
        }
    }
    rotate(-21f, RingMiddle) {
        drawArc(
            Lime.copy(alpha = if (isBack) 0.45f else 0.8f),
            startAngle = if (isBack) 0f else 180f,
            sweepAngle = -180f * drawn,
            useCenter = false,
            topLeft = RingMiddle - Offset(112f, 43f),
            size = Size(224f, 86f),
            style = Stroke(1.2f)
        )
    }
}

/** Soft light around a shape, made of wide faint lines so that it looks the same on every phone. */
internal fun DrawScope.glow(shape: Path, color: Color, power: Float, width: Float) {
    if (power == 0f) return
    val steps = 14
    for (step in 1..steps) {
        drawPath(
            shape,
            color.copy(alpha = 0.03f * power),
            style = Stroke(width * step / steps, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
