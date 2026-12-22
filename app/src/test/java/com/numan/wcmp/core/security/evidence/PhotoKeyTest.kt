package com.numan.wcmp.core.security.evidence

import android.app.Application
import android.graphics.Bitmap
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.domain.evidence.EvidenceRecord
import com.numan.wcmp.domain.evidence.EvidenceType
import com.numan.wcmp.ui.components.PhotoResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Whatever the phone's key store does, photos that were saved before must open again after. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PhotoKeyTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val repository = mock<SecurityRepository>()

    @Before
    fun installKeyStore() = FakeAndroidKeyStore.install()

    @After
    fun removeKeyStore() = FakeAndroidKeyStore.remove()

    @Test
    fun `an error while saving a photo does not cost the older ones`() = runBlocking {
        assertTrue(save("old"))

        FakeAndroidKeyStore.hasError = true
        save("during")
        FakeAndroidKeyStore.hasError = false

        assertTrue(save("new"))
        assertOpens("old")
        assertOpens("new")
    }

    @Test
    fun `photos open again after the phone lost sight of their key for a while`() = runBlocking {
        assertTrue(save("old"))
        // Before Android 12, a key store with a problem says that the key does not exist
        val lost = HashMap(FakeAndroidKeyStore.keys)
        FakeAndroidKeyStore.keys.clear()

        assertTrue("New photos get a key of their own", save("new"))
        assertOpens("new")
        assertEquals(PhotoResult.KeyUnavailable, open("old"))

        FakeAndroidKeyStore.keys += lost
        assertTrue(save("newer"))
        listOf("old", "new", "newer").forEach { assertOpens(it) }
    }

    @Test
    fun `an error is not reported as a damaged photo`() = runBlocking {
        save("old")
        FakeAndroidKeyStore.hasError = true
        assertEquals(PhotoResult.KeyUnavailable, open("old"))
        assertEquals(PhotoResult.Unreadable, open("never-saved"))
    }

    @Test
    fun `an error leaves no half saved photo and no readable copy`() = runBlocking {
        FakeAndroidKeyStore.hasError = true
        assertFalse(save("during"))
        assertEquals(emptyList<File>(), folder.root.walk().filter { it.isFile }.toList())
    }

    @Test
    fun `photos saved by older versions of WCMP still open`() = runBlocking {
        save("first")
        // The older file has no key number: version, IV length, IV, photo
        val file = File(folder.root, "evidence/evidence_first.enc")
        val now = file.readBytes()
        assertEquals(listOf(2, 1), now.take(2).map { it.toInt() })
        file.writeBytes(byteArrayOf(1) + now.drop(2))

        assertOpens("first")
        assertEquals(1, EvidenceCrypto.newestKeyNumber(file.parentFile))
        assertTrue(save("second"))
        assertEquals("No second key is needed", 1, FakeAndroidKeyStore.keys.size)
    }

    /** Whether the photo could be saved. */
    private suspend fun save(id: String): Boolean {
        val photo = File(folder.root, "intruder_$id.jpg")
        photo.outputStream().use {
            Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        val record = EvidenceRecord(id, EvidenceType.FRONT_CAMERA_PHOTO, "file://${photo.path}", 1L, false, photo.length())
        return runCatching {
            EncryptedEvidenceStorage(folder.root, repository).saveEvidenceRecord(record, null, "", "", null)
        }.isSuccess
    }

    private suspend fun open(id: String) = PhotoStore(folder.root, repository).load(id, 100)

    private suspend fun assertOpens(id: String) {
        val result = open(id)
        assertTrue("$id: $result", result is PhotoResult.Ready)
    }
}
