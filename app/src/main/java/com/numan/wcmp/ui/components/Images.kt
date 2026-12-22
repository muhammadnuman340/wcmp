package com.numan.wcmp.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R

sealed interface PhotoResult {
    data object Loading : PhotoResult
    data class Ready(val image: ImageBitmap) : PhotoResult

    /** The file is gone or was changed. */
    data object Unreadable : PhotoResult

    /** The photo is still saved, but the phone doesn't give WCMP the key for it. */
    data object KeyUnavailable : PhotoResult
}

/** What to say in place of a photo that can't be shown. */
@Composable
fun PhotoResult.problem(): String = stringResource(
    if (this == PhotoResult.KeyUnavailable) R.string.photo_no_key else R.string.photo_unreadable
)

/** Where screens get pictures from. Tests swap in their own. */
interface ImageSource {
    suspend fun appIcon(packageName: String): ImageBitmap?
    suspend fun photo(photoId: String, maxSizePx: Int): PhotoResult
}

val LocalImageSource = staticCompositionLocalOf<ImageSource> {
    object : ImageSource {
        override suspend fun appIcon(packageName: String): ImageBitmap? = null
        override suspend fun photo(photoId: String, maxSizePx: Int): PhotoResult = PhotoResult.Unreadable
    }
}

@Composable
fun rememberPhoto(photoId: String, maxSizePx: Int): State<PhotoResult> {
    val source = LocalImageSource.current
    return produceState<PhotoResult>(PhotoResult.Loading, photoId, maxSizePx) {
        value = source.photo(photoId, maxSizePx)
    }
}

@Composable
fun AppIcon(
    packageName: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    showStandIn: Boolean = true
) {
    val source = LocalImageSource.current
    val icon = produceState<ImageBitmap?>(null, packageName) { value = source.appIcon(packageName) }.value
    if (icon != null) {
        Image(icon, contentDescription = null, modifier = modifier.size(size))
    } else if (showStandIn) {
        IconTile(R.drawable.ic_apps, modifier, size)
    } else {
        Box(modifier.size(size))
    }
}

/** Small square photo for lists. */
@Composable
fun PhotoThumbnail(photoId: String, modifier: Modifier = Modifier, size: Dp = 56.dp) {
    when (val photo = rememberPhoto(photoId, 256).value) {
        is PhotoResult.Ready -> Image(
            bitmap = photo.image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(MaterialTheme.shapes.medium)
        )
        PhotoResult.Loading -> Box(
            modifier
                .size(size)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        PhotoResult.Unreadable, PhotoResult.KeyUnavailable -> IconTile(R.drawable.ic_image_off, modifier, size)
    }
}

/** A photo that fills whatever space it is given. */
@Composable
fun GridPhoto(photoId: String, modifier: Modifier = Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        when (val photo = rememberPhoto(photoId, 256).value) {
            is PhotoResult.Ready -> Image(
                bitmap = photo.image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            PhotoResult.Loading -> Unit
            PhotoResult.Unreadable, PhotoResult.KeyUnavailable -> RowIcon(R.drawable.ic_image_off)
        }
    }
}

@Composable
fun IconTile(
    icon: Int,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(MaterialTheme.shapes.medium)
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        RowIcon(icon, tint = tint)
    }
}

@Composable
fun FullPhoto(photo: ImageBitmap, description: String, modifier: Modifier = Modifier) {
    Image(
        bitmap = photo,
        contentDescription = description,
        contentScale = ContentScale.Fit,
        modifier = modifier.fillMaxSize()
    )
}
