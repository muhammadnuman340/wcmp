package com.numan.wcmp.core.apps

import android.content.Context
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.ui.components.ImageSource
import com.numan.wcmp.ui.components.PhotoResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DeviceImageSource(
    private val context: Context,
    private val photoStore: PhotoStore
) : ImageSource {
    private val icons = LruCache<String, ImageBitmap>(150)
    private val iconSizePx = (48 * context.resources.displayMetrics.density).toInt()

    override suspend fun appIcon(packageName: String): ImageBitmap? {
        icons.get(packageName)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                context.packageManager.getApplicationIcon(packageName)
                    .toBitmap(iconSizePx, iconSizePx)
                    .asImageBitmap()
                    .also { icons.put(packageName, it) }
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }
    }

    override suspend fun photo(photoId: String, maxSizePx: Int): PhotoResult =
        photoStore.load(photoId, maxSizePx)
}
