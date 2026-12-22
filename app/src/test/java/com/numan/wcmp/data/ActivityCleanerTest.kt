package com.numan.wcmp.data

import com.numan.wcmp.data.local.database.dao.WatchDao
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.feature.vault.model.VaultCategory
import com.numan.wcmp.feature.vault.model.VaultEvidence
import com.numan.wcmp.feature.vault.model.VaultEvidenceType
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions

class ActivityCleanerTest {

    private val day = 86_400_000L
    private val now = 100 * day
    private val deleted = mutableListOf<String>()
    private val watches = mock<WatchDao>()

    private fun photo(id: String, time: String) =
        VaultEvidence(id, "", VaultEvidenceType.PHOTO, "", time, "", VaultCategory.PHOTOS)

    private fun repository(keepDays: Int, vararg photos: VaultEvidence) = mock<SecurityRepository> {
        on { keepActivityDays } doReturn flowOf(keepDays)
        on { observeVaultEvidence() } doReturn flowOf(photos.toList())
    }

    @Test
    fun `keeps everything unless the owner chose otherwise`() = runBlocking<Unit> {
        val security = repository(keepDays = 0, photo("old", "1"))
        ActivityCleaner(security, { deleted += it }, watches) { now }.clean()
        verify(security, never()).deleteSecurityEventsBefore(any())
        verifyNoInteractions(watches)
        assertEquals(emptyList<String>(), deleted)
    }

    @Test
    fun `deletes only what is older than the limit`() = runBlocking<Unit> {
        val security = repository(
            keepDays = 30,
            photo("old", "${70 * day - 1}"),
            photo("just in time", "${70 * day}"),
            photo("no date", "")
        )
        ActivityCleaner(security, { deleted += it }, watches) { now }.clean()

        assertEquals(listOf("old"), deleted)
        verify(security).deleteSecurityEventsBefore(70 * day)
        verify(watches).deleteEndedBefore(70 * day)
    }
}
