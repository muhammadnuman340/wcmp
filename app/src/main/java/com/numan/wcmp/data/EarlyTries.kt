package com.numan.wcmp.data

import com.numan.wcmp.core.security.evidence.EvidenceCrypto
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.data.local.database.WcmpDatabase
import com.numan.wcmp.domain.evidence.PhotoProblem
import java.io.File
import kotlinx.coroutines.flow.first

/** Moves what was noted before the phone was unlocked to where everything else is. */
class EarlyTries(
    private val early: WcmpDatabase,
    private val earlyFiles: File,
    private val main: WcmpDatabase,
    private val mainFiles: File
) {
    /**
     * Can be repeated at any point, because something only goes away here once it is safely there. A try
     * whose photo is still being taken stays, for when that is done.
     *
     * @param processStartedAt photos that were being taken before this can't be any more.
     * @return how many tries came over with a photo, or with the reason for none.
     */
    suspend fun moveAll(processStartedAt: Long): Int {
        early.securityEventDao().markInterruptedPhotos(processStartedAt)
        for (photo in early.vaultEvidenceDao().observeAllEvidence().first()) {
            val file = PhotoStore.file(earlyFiles, photo.id)
            val target = PhotoStore.file(mainFiles, photo.id)
            target.parentFile?.mkdirs()
            // Android doesn't let a file move between the two parts of the storage
            if (file.exists()) file.copyTo(target, overwrite = true)
            main.vaultEvidenceDao().insertEvidence(photo)
            main.securityEventDao().setPhotoResult(photo.relatedEventId, 1, null)
            early.vaultEvidenceDao().deleteEvidence(photo.id)
            EvidenceCrypto.secureDelete(file)
        }

        var failed = 0
        var isWaiting = false
        for (event in early.securityEventDao().observeAllEvents().first()) {
            val events = main.securityEventDao()
            val here = events.observeEventById(event.id).first()
            val isPending = event.photoProblem == PhotoProblem.PENDING.name
            if (here == null) events.insertEvent(event)
            // It may have got more tries since it came over, so only its photo is news
            else if (here.photoProblem == PhotoProblem.PENDING.name && !isPending) {
                events.setPhotoResult(event.id, event.evidenceCount, event.photoProblem)
            }
            if (isPending) {
                isWaiting = true
                continue
            }
            early.securityEventDao().deleteEvent(event.id)
            if (event.evidenceCount > 0 || event.photoProblem != null) failed++
        }
        // Photos that were never written down, because WCMP was stopped just then
        if (!isWaiting) deletePhotos()
        return failed
    }

    /** For when the owner deletes everything and something could not be brought over. */
    suspend fun deleteAll() {
        early.securityEventDao().deleteAllEvents()
        early.vaultEvidenceDao().deleteAllEvidence()
        deletePhotos()
    }

    private fun deletePhotos() =
        PhotoStore.folder(earlyFiles).listFiles()?.forEach { EvidenceCrypto.secureDelete(it) }
}
