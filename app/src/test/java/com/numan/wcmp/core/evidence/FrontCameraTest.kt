package com.numan.wcmp.core.evidence

import android.Manifest
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.domain.evidence.EvidenceCaptureRequest
import com.numan.wcmp.domain.evidence.EvidenceCaptureResult
import com.numan.wcmp.domain.evidence.EvidenceTrigger
import com.numan.wcmp.domain.evidence.EvidenceType
import com.numan.wcmp.domain.evidence.PhotoProblem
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
        assertTrue(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("intruder_") })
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
