package com.numan.wcmp.data

import android.content.Context
import android.os.UserManager
import androidx.core.content.edit
import java.io.File

/**
 * After a restart, Android keeps WCMP's files locked until the phone is unlocked for the first time.
 * Wrong PINs before that can only be noted in the part of the storage that is open from the start.
 * This is that part, with the few things WCMP has to know by then.
 */
class BeforeUnlock(context: Context) {

    /** Gives files and databases that can be opened before the first unlock. */
    val storage: Context = context.applicationContext.createDeviceProtectedStorageContext()

    private val notes = storage.getSharedPreferences("before_unlock", Context.MODE_PRIVATE)

    val filesDir: File get() = storage.filesDir

    /** After how many wrong tries a photo is taken. Never, for as long as nobody has noted what the owner wants. */
    val photoAfter: Int get() = notes.getInt(PHOTO_AFTER, Int.MAX_VALUE)
    val takesPhotos: Boolean get() = notes.getBoolean(TAKES_PHOTOS, false)

    fun noteSettings(photoAfter: Int, takesPhotos: Boolean) = notes.edit {
        putInt(PHOTO_AFTER, photoAfter)
        putBoolean(TAKES_PHOTOS, takesPhotos)
    }

    /** The highest key number that a saved photo needs. The photos themselves can't be looked at yet. */
    var newestKey: Int
        get() = notes.getInt(NEWEST_KEY, 0)
        set(value) = notes.edit { putInt(NEWEST_KEY, value) }

    companion object {
        private const val PHOTO_AFTER = "photo_after"
        private const val TAKES_PHOTOS = "takes_photos"
        private const val NEWEST_KEY = "newest_key"

        /** Whether the phone has been unlocked since it was started. */
        fun isOver(context: Context): Boolean = context.getSystemService(UserManager::class.java).isUserUnlocked
    }
}
