package com.numan.wcmp.feature.activity

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.core.view.WindowCompat
import com.numan.wcmp.R
import com.numan.wcmp.ui.components.PhotoResult
import com.numan.wcmp.ui.components.problem
import com.numan.wcmp.ui.components.rememberPhoto

/** How far a photo is zoomed in, and where it has been dragged to from the middle of the screen. */
internal data class Zoom(val scale: Float = 1f, val offset: Offset = Offset.Zero) {

    /** Zooms around [point], so whatever is under the fingers stays under them. */
    fun by(factor: Float, point: Offset, drag: Offset, screen: Size, photo: Size): Zoom {
        val next = (scale * factor).coerceIn(1f, MAX)
        val fromCentre = point - screen.center
        val moved = (offset - fromCentre) * (next / scale) + fromCentre + drag
        return Zoom(next, moved.limitedTo(next, screen, photo))
    }

    /** Keeps the photo from being dragged off the screen. */
    private fun Offset.limitedTo(scale: Float, screen: Size, photo: Size): Offset {
        if (screen.minDimension <= 0f || photo.minDimension <= 0f) return Offset.Zero
        val fit = minOf(screen.width / photo.width, screen.height / photo.height)
        val spareX = ((photo.width * fit * scale - screen.width) / 2).coerceAtLeast(0f)
        val spareY = ((photo.height * fit * scale - screen.height) / 2).coerceAtLeast(0f)
        return Offset(x.coerceIn(-spareX, spareX), y.coerceIn(-spareY, spareY))
    }

    companion object {
        const val MAX = 5f
        const val STEP = 2.5f
    }
}

/** One photo filling the screen. Pinch or double-tap to look closer. */
@Composable
fun PhotoViewer(photoId: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val photo by rememberPhoto(photoId, 1600)
    val image = (photo as? PhotoResult.Ready)?.image
    val photoSize = image?.let { Size(it.width.toFloat(), it.height.toFloat()) } ?: Size.Zero
    var screen by remember { mutableStateOf(Size.Zero) }
    var zoom by remember(photoId) { mutableStateOf(Zoom()) }

    fun toggleAt(point: Offset) {
        zoom = if (zoom.scale > 1f) Zoom() else zoom.by(Zoom.STEP, point, Offset.Zero, screen, photoSize)
    }

    LightStatusBarIcons()
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged {
                screen = it.toSize()
                zoom = Zoom()
            }
            .clipToBounds()
            .pointerInput(photoSize) {
                detectTapGestures(onDoubleTap = ::toggleAt)
            }
            .pointerInput(photoSize) {
                detectTransformGestures { point, drag, factor, _ ->
                    zoom = zoom.by(factor, point, drag, screen, photoSize)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        when {
            image != null -> {
                val zoomLabel = stringResource(
                    if (zoom.scale > 1f) R.string.photo_zoom_out else R.string.photo_zoom_in
                )
                Image(
                    bitmap = image,
                    contentDescription = stringResource(R.string.photo_description),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoom.scale
                            scaleY = zoom.scale
                            translationX = zoom.offset.x
                            translationY = zoom.offset.y
                        }
                        .semantics {
                            customActions = listOf(
                                CustomAccessibilityAction(zoomLabel) {
                                    toggleAt(screen.center)
                                    true
                                }
                            )
                        }
                )
            }
            photo != PhotoResult.Loading -> Text(
                photo.problem(),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(32.dp)
            )
            else -> CircularProgressIndicator(color = Color.White)
        }
        IconButton(
            onClick = onClose,
            shape = CircleShape,
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = Color.Black.copy(alpha = 0.65f),
                contentColor = Color.White
            ),
            modifier = Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .padding(8.dp)
        ) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close))
        }
    }
}

/** The clock and battery are drawn over the black background, so they have to be white here. */
@Composable
private fun LightStatusBarIcons() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val statusBefore = bars.isAppearanceLightStatusBars
        val navigationBefore = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = statusBefore
            bars.isAppearanceLightNavigationBars = navigationBefore
        }
    }
}
