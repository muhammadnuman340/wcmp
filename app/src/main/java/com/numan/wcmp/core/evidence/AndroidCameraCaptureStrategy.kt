package com.numan.wcmp.core.evidence

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.core.security.evidence.EvidenceCrypto
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.domain.evidence.EvidenceCaptureRequest
import com.numan.wcmp.domain.evidence.EvidenceCaptureResult
import com.numan.wcmp.domain.evidence.EvidenceCaptureStrategy
import com.numan.wcmp.domain.evidence.EvidenceRecord
import com.numan.wcmp.domain.evidence.EvidenceType
import com.numan.wcmp.domain.evidence.PhotoProblem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Takes one photo with the front camera, from the WCMP screen that is showing. */
class AndroidCameraCaptureStrategy(
    private val context: Context
) : EvidenceCaptureStrategy {

    override fun isCapabilityAvailable(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    override suspend fun capture(request: EvidenceCaptureRequest): EvidenceCaptureResult = oneAtATime.withLock {
        if (!isCapabilityAvailable()) return EvidenceCaptureResult.CapabilityUnavailable
        val screen = CameraScreen.await(SCREEN_WAIT_MILLIS)
            ?: return EvidenceCaptureResult.Failure(PhotoProblem.SCREEN_GONE, "No WCMP screen is showing")

        val folder = PhotoStore.readableFolder(context.cacheDir)
        folder.mkdirs()
        val file = File(folder, "${UUID.randomUUID()}.jpg")
        val error = try {
            val isDone = CameraScreen.whileTakingPhoto {
                withTemporaryFilesIn(folder) {
                    withTimeoutOrNull(MAX_PHOTO_MILLIS) {
                        withContext(Dispatchers.Main) { takePhoto(screen, file) }
                    }
                }
            }
            when {
                isDone == null -> "The camera took too long"
                file.length() == 0L -> "The photo is empty"
                else -> null
            }
        } catch (e: CancellationException) {
            file.delete()
            throw e
        } catch (e: Exception) {
            Problems.describe(e)
        } finally {
            // The camera library's own copies. It doesn't delete them when something goes wrong
            folder.listFiles { other -> other != file }?.forEach { EvidenceCrypto.secureDelete(it) }
        }

        if (error != null) {
            file.delete()
            val problem = if (CameraScreen.isShowing(screen)) PhotoProblem.CAMERA_FAILED else PhotoProblem.SCREEN_GONE
            return EvidenceCaptureResult.Failure(problem, error)
        }
        return EvidenceCaptureResult.Success(
            EvidenceRecord(
                id = UUID.randomUUID().toString(),
                type = EvidenceType.FRONT_CAMERA_PHOTO,
                localUri = "file://${file.absolutePath}",
                capturedAtTimestamp = System.currentTimeMillis(),
                isEncrypted = false,
                fileSizeInBytes = file.length()
            )
        )
    }

    /**
     * The camera library copies the photo once more to note which way up it is. Without this the copy goes to
     * a folder that is still locked before the first unlock after a restart, and then there is no photo.
     */
    private inline fun <T> withTemporaryFilesIn(folder: File, block: () -> T): T {
        val before = System.getProperty(TEMPORARY_FOLDER)
        System.setProperty(TEMPORARY_FOLDER, folder.path)
        try {
            return block()
        } finally {
            if (before == null) System.clearProperty(TEMPORARY_FOLDER) else System.setProperty(TEMPORARY_FOLDER, before)
        }
    }

    /** Must run on the main thread. Lets go of the camera however it ends. */
    private suspend fun takePhoto(screen: LifecycleOwner, file: File) {
        val camera = openCamera()
        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
        try {
            camera.unbindAll()
            camera.bindToLifecycle(screen, CameraSelector.DEFAULT_FRONT_CAMERA, capture)
            // Gives the camera a moment to get the brightness right
            delay(350L)
            capture.saveTo(file)
        } finally {
            camera.unbindAll()
        }
    }

    private suspend fun openCamera(): ProcessCameraProvider = suspendCancellableCoroutine { continuation ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (continuation.isActive) {
                runCatching { future.get() }.fold(continuation::resume, continuation::resumeWithException)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private suspend fun ImageCapture.saveTo(file: File) = suspendCancellableCoroutine { continuation ->
        takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                    // Nobody is waiting for it any more, and it can still be read
                    if (continuation.isActive) continuation.resume(Unit) else file.delete()
                }

                override fun onError(e: ImageCaptureException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }
            }
        )
    }

    companion object {
        private const val TEMPORARY_FOLDER = "java.io.tmpdir"
        private val oneAtATime = Mutex()

        private const val SCREEN_WAIT_MILLIS = 1_000L
        private const val MAX_PHOTO_MILLIS = 4_000L

        /** The longest that taking and saving one photo can keep the lock screen up. */
        const val LONGEST_WAIT_MILLIS = SCREEN_WAIT_MILLIS + MAX_PHOTO_MILLIS + 1_000L
    }
}
