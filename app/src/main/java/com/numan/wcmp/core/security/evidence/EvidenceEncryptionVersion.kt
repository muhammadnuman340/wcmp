package com.numan.wcmp.core.security.evidence

/** How an encrypted photo's file begins. */
object EvidenceEncryptionVersion {
    /** Version, IV length, IV. Always made with key 1. */
    const val V1 = 1

    /** Version, key number, IV length, IV. */
    const val V2 = 2
}

open class EvidenceEncryptionException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The photo may be fine, but the phone can't give its key. Not the same as a photo that was changed. */
class KeyUnavailableException(message: String, cause: Throwable? = null) : EvidenceEncryptionException(message, cause)
