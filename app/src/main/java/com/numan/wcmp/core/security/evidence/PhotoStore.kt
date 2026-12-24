package com.numan.wcmp.core.security.evidence

import android.content.ContentResolver
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import com.numan.wcmp.core.health.PhotoFault
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.ui.components.PhotoResult
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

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
        } catch (e: KeyUnavailableException) {
            Problems.note("Opening a photo", e)
            PhotoResult.KeyUnavailable
        } catch (_: Exception) {
            PhotoResult.Unreadable
        }
    }

    /** Reads the whole photo without showing or keeping it. Null when nothing is wrong with it. */
    suspend fun check(photoId: String): PhotoFault? = withContext(Dispatchers.IO) {
        val file = file(photoId)
        val fault = try {
            if (file.exists()) {
                EvidenceCrypto.validateIntegrity(keyManager.value, file)
                null
            } else PhotoFault.MISSING
        } catch (e: KeyUnavailableException) {
            Problems.note("Checking a photo", e)
            PhotoFault.NO_KEY
        } catch (_: EvidenceEncryptionException) {
            PhotoFault.DAMAGED
        } catch (e: IOException) {
            if (file.exists()) {
                Problems.note("Checking a photo", e)
                PhotoFault.DAMAGED
            } else PhotoFault.MISSING
        }
        // It may have been deleted while it was being read
        val isStillSaved = fault == null || securityRepository.getVaultEvidence(photoId).first() != null
        fault.takeIf { isStillSaved }
    }

    /**
     * Puts a normal, unencrypted copy in the phone's gallery. Only ever called after the owner has
     * been told that other apps can see it there.
     */
    suspend fun saveCopy(photoId: String, takenAt: Long, resolver: ContentResolver): Boolean =
        withContext(Dispatchers.IO) {
            val details = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "WCMP_$takenAt.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.DATE_TAKEN, takenAt)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/WCMP")
                // Hidden from other apps until it is complete
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            var target: Uri? = null
            try {
                val bytes = EvidenceCrypto.decryptToBytes(keyManager.value, file(photoId))
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, details)
                    ?: return@withContext false
                target = uri
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("No place to write to")
                bytes.fill(0)
                details.clear()
                details.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, details, null, null)
                true
            } catch (e: Exception) {
                Problems.note("Saving a copy of a photo", e)
                target?.let { resolver.delete(it, null, null) }
                false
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

    private fun file(photoId: String) = file(filesDir, photoId)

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

        fun folder(filesDir: File) = File(filesDir, DIRECTORY)

        fun file(filesDir: File, photoId: String) = File(folder(filesDir), "evidence_$photoId.enc")

        /** Largest power of two that still leaves the longer side at least [maxSizePx]. */
        internal fun sampleSize(width: Int, height: Int, maxSizePx: Int): Int {
            var sample = 1
            while (maxOf(width, height) / (sample * 2) >= maxSizePx) sample *= 2
            return sample
        }

        /** The only place where a photo is readable, for as long as it takes to encrypt it. */
        fun readableFolder(cacheDir: File) = File(cacheDir, "readable")

        /** Deletes readable photos left behind if the app was killed before it could encrypt them, [startedAt] or earlier. */
        fun deleteLeftovers(cacheDir: File, startedAt: Long) {
            val fromBefore = { file: File -> file.isFile && file.lastModified() <= startedAt }
            readableFolder(cacheDir).listFiles(fromBefore)?.forEach { EvidenceCrypto.secureDelete(it) }
            // Where they were up to test version 14: WCMP's own, and the camera library's copies
            val old = listOf("intruder_", "CameraX")
            cacheDir.listFiles { file -> fromBefore(file) && old.any { file.name.startsWith(it) } }
                ?.forEach { EvidenceCrypto.secureDelete(it) }
            File(cacheDir, "controlled_viewing").deleteRecursively()
        }
    }
}
