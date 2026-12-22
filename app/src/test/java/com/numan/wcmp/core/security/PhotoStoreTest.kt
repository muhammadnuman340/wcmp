package com.numan.wcmp.core.security

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.core.security.evidence.EvidenceCrypto
import com.numan.wcmp.core.security.evidence.EvidenceKeyManager
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.ui.components.PhotoResult
import kotlinx.coroutines.runBlocking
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PhotoStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val keys = object : EvidenceKeyManager {
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        override fun getOrCreateKey() = key
        override fun getExistingKey() = key
    }
    private lateinit var store: PhotoStore
    private val encrypted get() = File(folder.root, "evidence/evidence_p1.enc")

    @Before
    fun saveSidewaysPhoto() {
        val photo = folder.newFile("intruder_1.jpg")
        photo.outputStream().use {
            Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        ExifInterface(photo).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        File(folder.root, "evidence").mkdirs()
        EvidenceCrypto.encryptFile(keys, photo, encrypted)
        store = PhotoStore(folder.root, mock<SecurityRepository>(), lazyOf(keys))
    }

    @Test
    fun `opens a photo the right way up`() = runBlocking {
        val result = store.load("p1", 1600) as PhotoResult.Ready
        assertEquals(300, result.image.width)
        assertEquals(400, result.image.height)
    }

    @Test
    fun `never leaves a readable copy on the phone`() = runBlocking {
        store.load("p1", 1600)
        val readable = folder.root.walk().filter { it.isFile }
            .filter { BitmapFactory.decodeFile(it.path) != null }.toList()
        assertEquals(emptyList<File>(), readable)
    }

    @Test
    fun `refuses a photo that was changed`() = runBlocking {
        val bytes = encrypted.readBytes()
        bytes[bytes.size / 2] = (bytes[bytes.size / 2] + 1).toByte()
        encrypted.writeBytes(bytes)
        assertEquals(PhotoResult.Unreadable, store.load("p1", 1600))
    }

    @Test
    fun `says so when a photo is missing`() = runBlocking {
        assertEquals(PhotoResult.Unreadable, store.load("nope", 1600))
    }

    @Test
    fun `a deleted photo cannot be opened again`() = runBlocking {
        store.load("p1", 1600)
        store.delete("p1")
        assertFalse(encrypted.exists())
        assertEquals(PhotoResult.Unreadable, store.load("p1", 1600))
    }

    @Test
    fun `a saved copy is the whole photo and says when it was taken`() = runBlocking {
        val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver
        val copy = ByteArrayOutputStream()
        shadowOf(resolver).registerOutputStream(Uri.parse("content://media/external/images/media/1"), copy)

        assertTrue(store.saveCopy("p1", 1234L, resolver))

        val image = BitmapFactory.decodeByteArray(copy.toByteArray(), 0, copy.size())
        assertEquals(400, image.width)
        val inserted = shadowOf(resolver).insertStatements.single().contentValues
        assertEquals("WCMP_1234.jpg", inserted.getAsString("_display_name"))
        assertTrue("The original stays encrypted in WCMP", encrypted.exists())
    }

    @Test
    fun `a copy that fails leaves nothing half written in the gallery`() = runBlocking {
        val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver
        assertFalse(store.saveCopy("nope", 1L, resolver))
        assertEquals(shadowOf(resolver).insertStatements.size, shadowOf(resolver).deleteStatements.size)
    }

    @Test
    fun `removes readable photos left by a crash and nothing else`() {
        val left = folder.newFile("intruder_9.jpg").apply { writeText("photo") }
        val other = folder.newFile("other.tmp").apply { writeText("keep") }
        PhotoStore.deleteLeftovers(folder.root)
        assertFalse(left.exists())
        assertTrue(other.exists())
    }
}
