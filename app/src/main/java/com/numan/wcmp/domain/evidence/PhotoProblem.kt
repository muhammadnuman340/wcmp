package com.numan.wcmp.domain.evidence

/** Why a try has no photo. Saved with the try by name, so don't rename these. */
enum class PhotoProblem {
    /** The photo is being taken. Stays like this if WCMP is stopped, until it starts again. */
    PENDING,

    /** WCMP was stopped before the photo was done. */
    INTERRUPTED,

    /** The owner switched photos off. */
    SWITCHED_OFF,

    /** Android doesn't allow WCMP to use the camera. */
    NOT_ALLOWED,

    /** The lock screen was gone before the camera was done. Android then stops the camera. */
    SCREEN_GONE,

    /** Android didn't open the screen that takes the photo. Only for the phone's own lock. */
    NO_SCREEN,
    /** The camera gave an error or took too long, for example because another app was using it. */
    CAMERA_FAILED,

    /** The photo was taken, but it couldn't be encrypted. It was deleted rather than kept readable. */
    NOT_SAVED
}
