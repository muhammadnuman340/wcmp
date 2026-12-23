package com.numan.wcmp.data.local.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.numan.wcmp.domain.protection.RelockDelay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class WcmpPreferences(private val context: Context) {

    companion object {
        /** The first wrong try is too often the owner's. */
        const val DEFAULT_PHOTO_AFTER = 2

        val PROTECTION_MODE = stringPreferencesKey("protection_mode")
        val AUTO_PROTECTION = booleanPreferencesKey("auto_protection")
        val MOTION_DETECTION = booleanPreferencesKey("motion_detection")
        val WRONG_PIN = booleanPreferencesKey("wrong_pin")
        val APP_ACCESS = booleanPreferencesKey("app_access")
        val NOTIFICATION_ALERTS = booleanPreferencesKey("notification_alerts")
        val NOTIFIES_TRIES = booleanPreferencesKey("notifies_tries")
        val NOTIFIES_PROTECTION = booleanPreferencesKey("notifies_protection")
        val NOTIFIES_NEW_APPS = booleanPreferencesKey("notifies_new_apps")
        val PROTECTED_AT = longPreferencesKey("protected_at")
        val ANIMATIONS = booleanPreferencesKey("animations")
        val THEME = stringPreferencesKey("theme")
        val WELCOME_SEEN = booleanPreferencesKey("welcome_seen")
        val RELOCK_DELAY = stringPreferencesKey("relock_delay")
        val PHOTO_AFTER = intPreferencesKey("photo_after")
        val KEEP_ACTIVITY_DAYS = intPreferencesKey("keep_activity_days")
        val ACTIVITY_SEEN_AT = longPreferencesKey("activity_seen_at")
        val SAVED_SEARCHES = stringPreferencesKey("saved_searches")
        val START_COUNT = intPreferencesKey("start_count")
        val CAMERA_EVIDENCE = booleanPreferencesKey("camera_evidence")
        val AUDIO_EVIDENCE = booleanPreferencesKey("audio_evidence")
        val LOCATION_EVIDENCE = booleanPreferencesKey("location_evidence")
    }

    val protectionMode: Flow<String> = context.dataStore.data.map { it[PROTECTION_MODE] ?: "Quick Protect" }
    suspend fun setProtectionMode(mode: String) {
        context.dataStore.edit { it[PROTECTION_MODE] = mode }
    }

    val autoProtectionEnabled: Flow<Boolean> = context.dataStore.data.map { it[AUTO_PROTECTION] ?: true }
    suspend fun setAutoProtection(enabled: Boolean) {
        context.dataStore.edit { it[AUTO_PROTECTION] = enabled }
    }

    val motionDetectionEnabled: Flow<Boolean> = context.dataStore.data.map { it[MOTION_DETECTION] ?: false }
    suspend fun setMotionDetection(enabled: Boolean) {
        context.dataStore.edit { it[MOTION_DETECTION] = enabled }
    }

    val wrongPinEnabled: Flow<Boolean> = context.dataStore.data.map { it[WRONG_PIN] ?: false }
    suspend fun setWrongPin(enabled: Boolean) {
        context.dataStore.edit { it[WRONG_PIN] = enabled }
    }

    val appAccessEnabled: Flow<Boolean> = context.dataStore.data.map { it[APP_ACCESS] ?: false }
    suspend fun setAppAccess(enabled: Boolean) {
        context.dataStore.edit { it[APP_ACCESS] = enabled }
    }

    val notificationAlertsEnabled: Flow<Boolean> = context.dataStore.data.map { it[NOTIFICATION_ALERTS] ?: true }
    suspend fun setNotificationAlerts(enabled: Boolean) {
        context.dataStore.edit { it[NOTIFICATION_ALERTS] = enabled }
    }

    val animationsEnabled: Flow<Boolean> = context.dataStore.data.map { it[ANIMATIONS] ?: true }
    suspend fun setAnimations(enabled: Boolean) {
        context.dataStore.edit { it[ANIMATIONS] = enabled }
    }

    val cameraEvidenceEnabled: Flow<Boolean> = context.dataStore.data.map { it[CAMERA_EVIDENCE] ?: true }
    suspend fun setCameraEvidence(enabled: Boolean) {
        context.dataStore.edit { it[CAMERA_EVIDENCE] = enabled }
    }

    val audioEvidenceEnabled: Flow<Boolean> = context.dataStore.data.map { it[AUDIO_EVIDENCE] ?: true }
    suspend fun setAudioEvidence(enabled: Boolean) {
        context.dataStore.edit { it[AUDIO_EVIDENCE] = enabled }
    }

    val locationEvidenceEnabled: Flow<Boolean> = context.dataStore.data.map { it[LOCATION_EVIDENCE] ?: true }
    suspend fun setLocationEvidence(enabled: Boolean) {
        context.dataStore.edit { it[LOCATION_EVIDENCE] = enabled }
    }

    /** All off until the owner switches them on, which is also when Android asks for permission. */
    val notifiesTries: Flow<Boolean> = context.dataStore.data.map { it[NOTIFIES_TRIES] ?: false }
    suspend fun setNotifiesTries(on: Boolean) {
        context.dataStore.edit { it[NOTIFIES_TRIES] = on }
    }

    val notifiesProtection: Flow<Boolean> = context.dataStore.data.map { it[NOTIFIES_PROTECTION] ?: false }
    suspend fun setNotifiesProtection(on: Boolean) {
        context.dataStore.edit { it[NOTIFIES_PROTECTION] = on }
    }

    val notifiesNewApps: Flow<Boolean> = context.dataStore.data.map { it[NOTIFIES_NEW_APPS] ?: false }
    suspend fun setNotifiesNewApps(on: Boolean) {
        context.dataStore.edit { it[NOTIFIES_NEW_APPS] = on }
    }

    val protectedAt: Flow<Long> = context.dataStore.data.map { it[PROTECTED_AT] ?: 0L }
    suspend fun setProtectedAt(time: Long) {
        context.dataStore.edit { it[PROTECTED_AT] = time }
    }

    /** After how many wrong tries a photo is taken. */
    val photoAfter: Flow<Int> = context.dataStore.data.map { (it[PHOTO_AFTER] ?: DEFAULT_PHOTO_AFTER).coerceAtLeast(1) }
    suspend fun setPhotoAfter(tries: Int) {
        context.dataStore.edit { it[PHOTO_AFTER] = tries }
    }

    val relockDelay: Flow<RelockDelay> =
        context.dataStore.data.map { RelockDelay.fromKey(it[RELOCK_DELAY]) }
    suspend fun setRelockDelay(delay: RelockDelay) {
        context.dataStore.edit { it[RELOCK_DELAY] = delay.name }
    }

    /** 0 keeps activity until the owner deletes it. */
    val keepActivityDays: Flow<Int> = context.dataStore.data.map { it[KEEP_ACTIVITY_DAYS] ?: 0 }
    suspend fun setKeepActivityDays(days: Int) {
        context.dataStore.edit { it[KEEP_ACTIVITY_DAYS] = days }
    }

    val welcomeSeen: Flow<Boolean> = context.dataStore.data.map { it[WELCOME_SEEN] ?: false }
    suspend fun setWelcomeSeen(seen: Boolean) {
        context.dataStore.edit { it[WELCOME_SEEN] = seen }
    }

    /** When the owner last opened Activity. Anything after that is new to them. */
    val activitySeenAt: Flow<Long> = context.dataStore.data.map { it[ACTIVITY_SEEN_AT] ?: 0L }
    suspend fun setActivitySeenAt(time: Long) {
        context.dataStore.edit { it[ACTIVITY_SEEN_AT] = time }
    }

    /** Searches in Activity that the owner keeps, as SavedSearches writes them. */
    val savedSearches: Flow<String?> = context.dataStore.data.map { it[SAVED_SEARCHES] }
    suspend fun changeSavedSearches(edit: (String?) -> String) {
        context.dataStore.edit { it[SAVED_SEARCHES] = edit(it[SAVED_SEARCHES]) }
    }

    /** Keeps how often the phone was started, and gives back what was kept before. */
    suspend fun replaceStartCount(count: Int): Int {
        var before = 0
        context.dataStore.edit {
            before = it[START_COUNT] ?: 0
            it[START_COUNT] = count
        }
        return before
    }

    val theme: Flow<String> = context.dataStore.data.map { it[THEME] ?: "Dark" }
    suspend fun setTheme(theme: String) {
        context.dataStore.edit { it[THEME] = theme }
    }
}
