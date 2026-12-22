package com.numan.wcmp.data.repository

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.data.local.apps.InstalledAppDataSource
import com.numan.wcmp.data.local.database.WcmpDatabase
import com.numan.wcmp.data.local.database.dao.ProtectedAppDao
import com.numan.wcmp.data.local.database.entity.ProtectedAppEntity
import com.numan.wcmp.feature.protectedapps.model.ProtectedApp
import com.numan.wcmp.feature.protectedapps.model.ProtectedAppCategory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProtectedAppsRepositoryTest {

    private lateinit var database: WcmpDatabase
    private lateinit var dao: ProtectedAppDao

    @Before
    fun openDatabase() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Application>(),
            WcmpDatabase::class.java
        ).allowMainThreadQueries().build()
        dao = database.protectedAppDao()
    }

    @After
    fun closeDatabase() = database.close()

    @Test
    fun `refreshing apps merges correctly and preserves existing protection`() = runBlocking {
        val appList = mutableListOf<ProtectedApp>()
        val dataSource = mock<InstalledAppDataSource> {
            on { getInstalledApps() } doReturn appList
        }
        val repository = DefaultProtectedAppsRepository(dataSource, dao)

        // Seed DB with an existing protected app
        dao.insertApp(ProtectedAppEntity(
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            isSystemApp = false,
            category = "COMMUNICATION",
            isProtected = true,
            versionName = null,
            versionCode = null,
            createdAt = 1234,
            updatedAt = 1234
        ))

        // DataSource returns same app but natively it's unprotected by default
        appList.add(ProtectedApp(
            packageName = "com.whatsapp",
            name = "WhatsApp",
            isSystemApp = false,
            isProtected = false, // Freshly discovered apps default to false
            category = ProtectedAppCategory.COMMUNICATION
        ))
        
        // Also a brand new app
        appList.add(ProtectedApp(
            packageName = "com.newapp",
            name = "New App",
            isSystemApp = false,
            isProtected = false,
            category = ProtectedAppCategory.OTHER
        ))

        repository.refreshInstalledApps()

        val whatsapp = dao.observeAppByPackageNameSync("com.whatsapp")
        val newapp = dao.observeAppByPackageNameSync("com.newapp")

        // Assertion: Preserved protection
        assertTrue("Existing protected app should remain protected", whatsapp!!.isProtected)
        // Assertion: Defaults
        assertFalse("New app should default to unprotected", newapp!!.isProtected)
    }

    @Test
    fun `bulk protection sets status on multiple packages`() = runBlocking {
        val dataSource = mock<InstalledAppDataSource> {
            on { getInstalledApps() } doReturn emptyList()
        }
        val repository = DefaultProtectedAppsRepository(dataSource, dao)

        dao.insertApp(ProtectedAppEntity(
            packageName = "com.app1",
            appName = "App 1",
            isSystemApp = false,
            category = "OTHER",
            isProtected = false,
            createdAt = 0,
            updatedAt = 0
        ))
        
        dao.insertApp(ProtectedAppEntity(
            packageName = "com.app2",
            appName = "App 2",
            isSystemApp = false,
            category = "OTHER",
            isProtected = false,
            createdAt = 0,
            updatedAt = 0
        ))

        repository.setProtected(listOf("com.app1", "com.app2"), true)

        assertTrue(dao.observeAppByPackageNameSync("com.app1")!!.isProtected)
        assertTrue(dao.observeAppByPackageNameSync("com.app2")!!.isProtected)
    }

    @Test
    fun `removed apps leave the list unless they are locked`() = runBlocking {
        val installed = mutableListOf(app("com.stays"), app("com.goes"), app("com.locked"))
        val dataSource = mock<InstalledAppDataSource> { on { getInstalledApps() } doReturn installed }
        val repository = DefaultProtectedAppsRepository(dataSource, dao)
        repository.refreshInstalledApps()
        repository.setProtected("com.locked", true)

        installed.removeAll { it.packageName != "com.stays" }
        repository.refreshInstalledApps()

        assertEquals(setOf("com.stays", "com.locked"), dao.allApps().map { it.packageName }.toSet())
    }

    private fun app(packageName: String) = ProtectedApp(packageName = packageName, name = packageName)
}
