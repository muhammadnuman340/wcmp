package com.numan.wcmp.data.local

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.data.local.database.WcmpDatabase
import com.numan.wcmp.data.local.database.WcmpDatabaseProvider
import com.numan.wcmp.data.local.database.entity.WatchEntity
import com.numan.wcmp.data.local.database.entity.WatchMomentEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Someone who already has WCMP must keep their locked apps and activity when it updates. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DatabaseUpgradeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `version 6 becomes the newest version with everything still in it`() = runBlocking {
        createVersion6("upgrade-test").use { old ->
            old.execSQL(
                "INSERT INTO protected_apps (packageName, appName, isSystemApp, category, isProtected, createdAt, updatedAt) " +
                    "VALUES ('com.chat', 'Messages', 0, 'COMMUNICATION', 1, 1, 1)"
            )
            old.execSQL(
                "INSERT INTO security_events (id, type, severity, title, description, `trigger`, timestamp, evidenceCount, duration) " +
                    "VALUES ('e1', 'AUTHENTICATION_FAILED', 'HIGH', '', '', '', 5, 0, 0)"
            )
        }

        // Room itself checks here that the upgraded tables are exactly what it expects
        val database = Room.databaseBuilder(context, WcmpDatabase::class.java, "upgrade-test")
            .addMigrations(*WcmpDatabaseProvider.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            assertTrue(database.protectedAppDao().observeAppByPackageNameSync("com.chat")!!.isProtected)
            assertEquals(listOf("e1"), database.securityEventDao().observeAllEvents().first().map { it.id })

            val events = database.securityEventDao()
            assertEquals(1, events.setPhotoResult("e1", 0, "SCREEN_GONE"))
            assertEquals("SCREEN_GONE", events.observeEventById("e1").first()!!.photoProblem)

            val watches = database.watchDao()
            val id = watches.insert(WatchEntity(startedAt = 1))
            watches.insert(WatchMomentEntity(watchId = id, kind = "APP", startedAt = 2))
            assertEquals(1, watches.observeAll().first().single().moments.size)
        } finally {
            database.close()
        }
    }

    private fun createVersion6(name: String): SupportSQLiteDatabase {
        val schema = JSONObject(File("schemas/com.numan.wcmp.data.local.database.WcmpDatabase/6.json").readText())
            .getJSONObject("database")
        val callback = object : SupportSQLiteOpenHelper.Callback(6) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                val tables = schema.getJSONArray("entities")
                for (i in 0 until tables.length()) {
                    val table = tables.getJSONObject(i)
                    fun create(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", table.getString("tableName")))
                    create(table.getString("createSql"))
                    val indices = table.optJSONArray("indices") ?: continue
                    for (j in 0 until indices.length()) create(indices.getJSONObject(j).getString("createSql"))
                }
                val setup = schema.getJSONArray("setupQueries")
                for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        return FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build()
        ).writableDatabase
    }
}
