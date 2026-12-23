package com.numan.wcmp.core.health

/** What is wrong with a saved photo. */
enum class PhotoFault {
    /** Its file is gone. */
    MISSING,

    /** Its file was cut off or changed. */
    DAMAGED,

    /** The phone doesn't give the key that opens it. That can pass. */
    NO_KEY
}

/** Opening every saved photo, to find out whether they all still can be. */
sealed interface PhotoCheck {
    data object NotDone : PhotoCheck
    data class Running(val done: Int, val total: Int) : PhotoCheck

    /**
     * @param checked the ids of the photos that were read.
     * @param faults what is wrong, by the id of the photo.
     */
    data class Done(val checked: Set<String>, val faults: Map<String, PhotoFault>) : PhotoCheck
}
