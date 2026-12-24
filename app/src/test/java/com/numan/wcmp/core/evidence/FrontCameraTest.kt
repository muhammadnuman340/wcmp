package com.numan.wcmp.core.evidence

import android.Manifest
import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.domain.evidence.EvidenceCaptureRequest
import com.numan.wcmp.domain.evidence.EvidenceCaptureResult
import com.numan.wcmp.domain.evidence.EvidenceTrigger
import com.numan.wcmp.domain.evidence.EvidenceType
import com.numan.wcmp.domain.evidence.PhotoProblem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** When the camera may be used. Real photos need a real phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FrontCameraTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val camera = AndroidCameraCaptureStrategy(context)
    private val request =
        EvidenceCaptureRequest(EvidenceTrigger.AUTHENTICATION_FAILED, EvidenceType.FRONT_CAMERA_PHOTO)

    @Test
    fun `without permission it does not try`() = runBlocking {
        assertEquals(PhotoProblem.NOT_ALLOWED, camera.capture(request).photoProblem())
    }

    @Test
    fun `with no WCMP screen showing it does not try, and says why`() = runBlocking {
        shadowOf(context).grantPermissions(Manifest.permission.CAMERA)
        assertEquals(PhotoProblem.SCREEN_GONE, camera.capture(request).photoProblem())
        assertFalse(CameraScreen.isTakingPhoto.value)
        assertEquals(emptyList<String>(), PhotoStore.readableFolder(context.cacheDir).list().orEmpty().toList())
    }

    /** The camera library makes copies of its own, and leaves them behind when something goes wrong. */
    @Test
    fun `no readable photo stays behind when the camera fails`() = runBlocking {
        shadowOf(context).grantPermissions(Manifest.permission.CAMERA)
        val screen = Robolectric.buildActivity(ComponentActivity::class.java)
        CameraScreen.add(screen.get())
        screen.create().start()
        val folder = PhotoStore.readableFolder(context.cacheDir).apply { mkdirs() }
        File(folder, "CameraX1.jpg").writeText("photo")
        val temporaryFolder = System.getProperty("java.io.tmpdir")

        // The camera needs the main thread, which is this one
        val capture = async(Dispatchers.Default) { camera.capture(request) }
        while (capture.isActive) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(10)
        }
        assertEquals(PhotoProblem.CAMERA_FAILED, capture.await().photoProblem())
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
        assertEquals("Everything else goes on using its own", temporaryFolder, System.getProperty("java.io.tmpdir"))
        screen.stop()
        Unit
    }

    @Test
    fun `only a screen that is showing counts`() = runBlocking {
        val screen = Robolectric.buildActivity(ComponentActivity::class.java)
        CameraScreen.add(screen.get())
        assertEquals(null, CameraScreen.await(10))

        screen.create().start()
        assertEquals(Lifecycle.State.STARTED, CameraScreen.await(10)?.lifecycle?.currentState)
        val next = Robolectric.buildActivity(ComponentActivity::class.java)
        CameraScreen.add(next.get())
        next.create().start()
        screen.stop()
        assertTrue("The next screen took over", CameraScreen.isShowing(next.get()))

        next.stop()
        assertEquals(null, CameraScreen.await(10))
    }
}
