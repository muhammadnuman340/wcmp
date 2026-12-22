package com.numan.wcmp.domain.evidence

sealed class EvidenceCaptureResult {
    data class Success(val evidenceRecord: EvidenceRecord) : EvidenceCaptureResult()
    data class Failure(val problem: PhotoProblem, val reason: String) : EvidenceCaptureResult()
    object RejectedByPolicy : EvidenceCaptureResult()
    object CapabilityUnavailable : EvidenceCaptureResult()

    /** Null when there is a photo. */
    fun photoProblem(): PhotoProblem? = when (this) {
        is Success -> null
        is Failure -> problem
        RejectedByPolicy -> PhotoProblem.SWITCHED_OFF
        CapabilityUnavailable -> PhotoProblem.NOT_ALLOWED
    }
}
