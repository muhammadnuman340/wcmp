package com.numan.wcmp.core.security.evidence

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.LruCache
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.ui.components.PhotoResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File

/** Opens and deletes the encrypted photos. */
class PhotoStore(
    private val filesDir: File,
    private val securityRepository: SecurityRepository,
    private val keyManager: Lazy<EvidenceKeyManager> = lazy { DefaultEvidenceKeyManager() }
) {
    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    suspend fun load(photoId: String, maxSizePx: Int): PhotoResult = withContext(Dispatchers.IO) {
        val key = "$photoId@$maxSizePx"
        cache.get(key)?.let { return@withContext PhotoResult.Ready(it.asImageBitmap()) }
        try {
            val bytes = EvidenceCrypto.decryptToBytes(keyManager.value, file(photoId))
            val bitmap = decode(bytes, maxSizePx).also { bytes.fill(0) }
                ?: return@withContext PhotoResult.Unreadable
            cache.put(key, bitmap)
            PhotoResult.Ready(bitmap.asImageBitmap())
        } catch (_: Exception) {
            PhotoResult.Unreadable
        }
    }

    suspend fun delete(photoId: String) = withContext(Dispatchers.IO) {
        EvidenceCrypto.secureDelete(file(photoId))
        securityRepository.deleteVaultEvidence(photoId)
        cache.evictAll()
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        securityRepository.observeVaultEvidence().first().forEach { delete(it.id) }
        // Also covers a photo whose database entry was never written
        File(filesDir, DIRECTORY).listFiles()?.forEach { EvidenceCrypto.secureDelete(it) }
    }

    /** Drops decrypted photos from memory. Called when WCMP locks. */
    fun forgetOpenPhotos() = cache.evictAll()

    private fun file(photoId: String) = File(filesDir, "$DIRECTORY/evidence_$photoId.enc")

    private fun decode(bytes: ByteArray, maxSizePx: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null

        options.inSampleSize = sampleSize(options.outWidth, options.outHeight, maxSizePx)
        options.inJustDecodeBounds = false
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null

        // The camera saves photos sideways and notes the rotation in the file
        val degrees = when (
            ExifInterface(ByteArrayInputStream(bytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        ) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        return Bitmap.createBitmap(
            bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true
        )
    }

    companion object {
        private const val DIRECTORY = "evidence"

        /** Largest power of two that still leaves the longer side at least [maxSizePx]. */
        internal fun sampleSize(width: Int, height: Int, maxSizePx: Int): Int {
            var sample = 1
            while (maxOf(width, height) / (sample * 2) >= maxSizePx) sample *= 2
            return sample
        }

        /** Deletes readable photos left behind if the app was killed before it could encrypt them. */
        fun deleteLeftovers(cacheDir: File) {
            cacheDir.listFiles { file -> file.name.startsWith("intruder_") }
                ?.forEach { EvidenceCrypto.secureDelete(it) }
            File(cacheDir, "controlled_viewing").deleteRecursively()
        }
    }
}
